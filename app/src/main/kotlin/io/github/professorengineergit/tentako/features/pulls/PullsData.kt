package io.github.professorengineergit.tentako.features.pulls

import io.github.professorengineergit.tentako.core.CheckState
import io.github.professorengineergit.tentako.core.GitHubApi
import io.github.professorengineergit.tentako.core.GitHubException
import io.github.professorengineergit.tentako.core.GitHubLinks
import io.github.professorengineergit.tentako.core.Loaded
import io.github.professorengineergit.tentako.data.AppGraph
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

// demo answers from [PullsDemo], otherwise GitHub via the shared cache
object PullsData {
    private val api: GitHubApi get() = AppGraph.api
    /** for screens that follow their own changes themselves */
    val quiet = setOf("pulls:none")
    val demo: Boolean get() = AppGraph.session.demo

    private fun <T> now(value: T) = Loaded(value, System.currentTimeMillis(), null)

    private fun repo(repository: String) = repository.also { require(GitHubLinks.isRepository(it)) { "Not a repository: $it" } }
    private fun sha(sha: String) = sha.also { require(PullsRoutes.isSha(it)) { "Not a commit: $it" } }

    suspend fun pull(repository: String, number: Int, refresh: Boolean): Loaded<PullInfo> =
        if (demo) now(PullsDemo.pull(repository, number))
        else api.read("/repos/${repo(repository)}/pulls/$number", refresh, parse = PullParse::pull)

    suspend fun repository(repository: String, refresh: Boolean): Loaded<RepoInfo> =
        if (demo) now(PullsDemo.repo(repository))
        else api.read("/repos/${repo(repository)}", refresh, parse = PullParse::repo)

    suspend fun reviews(repository: String, number: Int, refresh: Boolean): Loaded<List<ReviewInfo>> =
        if (demo) now(PullsDemo.reviews())
        else api.readAll("/repos/${repo(repository)}/pulls/$number/reviews?per_page=100", refresh, 10, parse = PullParse::reviews)

    /** check runs + commit statuses merged */
    suspend fun checks(repository: String, sha: String, refresh: Boolean): Loaded<List<CheckItem>> {
        if (demo) return now(PullsDemo.checks())
        repo(repository)
        sha(sha)
        return coroutineScope {
            val runs = async { api.readAll("/repos/$repository/commits/$sha/check-runs?per_page=100", refresh, 10) { PullParse.checkRuns(it) } }
            val statuses = async { api.read("/repos/$repository/commits/$sha/status?per_page=100", refresh) { PullParse.statuses(it) } }
            val r = runs.await()
            val s = statuses.await()
            Loaded((r.value + s.value).distinctBy { it.name to it.url }, minOf(r.fetchedAt, s.fetchedAt), r.stale ?: s.stale)
        }
    }

    /** GitHub lists at most 3000 */
    suspend fun files(repository: String, number: Int, refresh: Boolean): Loaded<List<FileChange>> =
        if (demo) now(PullsDemo.files())
        else api.readAll("/repos/${repo(repository)}/pulls/$number/files?per_page=100", refresh, 30, parse = PullParse::files).let { l -> l.copy(value = l.value.distinctBy { it.filename }) }

    suspend fun comments(repository: String, number: Int, refresh: Boolean): Loaded<List<ReviewComment>> =
        if (demo) now(PullsDemo.comments())
        else api.readAll("/repos/${repo(repository)}/pulls/$number/comments?per_page=100", refresh, 10, parse = PullParse::comments)

    /** thread resolution + viewed files. null without GraphQL (token, network) */
    suspend fun meta(repository: String, number: Int): Loaded<PullMeta>? {
        if (demo) return now(PullsDemo.meta())
        return quietly {
            var threads: String? = null
            var files: String? = null
            var all = PullMeta(emptyList(), emptyMap())
            var first: Loaded<String>? = null
            // 100 of each at a time; a list that is done starts over, the maps don't care
            for (page in 0 until 30) {
                val variables = JsonObject(PullsQueries.variables(repo(repository), number) + mapOf("threads" to JsonPrimitive(threads), "files" to JsonPrimitive(files)))
                val answer = api.query(PullsQueries.META, variables, "pulls:meta:$repository#$number:${threads.orEmpty()}:${files.orEmpty()}")
                if (first == null) first = answer
                val next = PullParse.metaPage(answer.value)
                all += next.meta
                threads = next.nextThreads ?: threads
                files = next.nextFiles ?: files
                if (next.nextThreads == null && next.nextFiles == null) break
            }
            Loaded(all.copy(threads = all.threads.distinctBy { it.id }), first!!.fetchedAt, first.stale)
        }
    }

    /** GitHub lists at most 250 */
    suspend fun commits(repository: String, number: Int, refresh: Boolean): Loaded<List<CommitInfo>> =
        if (demo) now(PullsDemo.commits())
        else api.readAll("/repos/${repo(repository)}/pulls/$number/commits?per_page=100", refresh, 3, parse = PullParse::commits)

    /** one GraphQL request for every commit's check state; the list works without it */
    suspend fun commitStates(repository: String, number: Int): Map<String, CheckState> = if (demo) emptyMap() else quietly {
        PullParse.rollup(api.query(PullsQueries.ROLLUP, PullsQueries.variables(repository, number), "pulls:rollup:$repository#$number").value)
    }.orEmpty()

    /** files come 300 at a time, 3000 at most */
    suspend fun commit(repository: String, sha: String, refresh: Boolean): Loaded<CommitDetail> {
        if (demo) return now(PullsDemo.commit(sha))
        val pages = api.readAll("/repos/${repo(repository)}/commits/${sha(sha)}?per_page=100", refresh, 30) { listOf(PullParse.commitDetail(it)) }
        return Loaded(pages.value.first().let { c -> c.copy(files = pages.value.flatMap { it.files }.distinctBy { it.filename }) }, pages.fetchedAt, pages.stale)
    }

    /** [headRepo]: name of the head's repository where its owner has both, see [CreateLogic.headRepo] */
    suspend fun compare(repository: String, base: String, head: String, refresh: Boolean, headRepo: String? = null): Loaded<Comparison> {
        if (demo) return now(PullsDemo.compare())
        require(PullsRoutes.isBranch(base) && PullsRoutes.isBranch(head)) { "Not a branch" }
        val from = if (headRepo == null) head else "${head.substringBefore(':')}:$headRepo:${head.substringAfter(':')}"
        val range = "${PullsRoutes.encodeRef(base)}...${PullsRoutes.encodeRef(from)}"
        return api.read("/repos/${repo(repository)}/compare/$range", refresh, parse = PullParse::compare)
    }

    suspend fun branches(repository: String, refresh: Boolean): Loaded<List<String>> =
        if (demo) now(PullsDemo.branches())
        else api.readAll("/repos/${repo(repository)}/branches?per_page=100", refresh, 5, parse = PullParse::branches)

    suspend fun labels(repository: String, refresh: Boolean): Loaded<List<LabelInfo>> =
        if (demo) now(PullsDemo.labels())
        else api.readAll("/repos/${repo(repository)}/labels?per_page=100", refresh, 3, parse = PullParse::labels)

    /** needs push access, null when GitHub refuses */
    suspend fun collaborators(repository: String): List<String>? =
        if (demo) PullsDemo.collaborators()
        else quietly { api.readAll("/repos/${repo(repository)}/collaborators?per_page=100", false, 3, parse = PullParse::logins).value }

    suspend fun teams(repository: String): List<String> =
        if (demo) PullsDemo.teams()
        else quietly { api.readAll("/repos/${repo(repository)}/teams?per_page=100", false, 2, parse = PullParse::teams).value }.orEmpty()

    /** null if not in one of the usual places */
    suspend fun template(repository: String): String? {
        if (demo) return PullsDemo.TEMPLATE
        quietly {
            val answer = api.query(PullsQueries.TEMPLATES, PullsQueries.variables(repo(repository), null), "pulls:templates:$repository").value
            return PullParse.template(answer)
        }
        // no GraphQL without a token
        for (path in listOf(".github/pull_request_template.md", ".github/PULL_REQUEST_TEMPLATE.md", "pull_request_template.md", "docs/pull_request_template.md")) {
            try {
                return api.read("/repos/${repo(repository)}/contents/$path", false, GitHubApi.RAW) { it }.value
            } catch (e: GitHubException) {
                if (e.code != 404) return null
            }
        }
        return null
    }

    /** newest first, for these branches */
    suspend fun recentPulls(repository: String, base: String, head: String): List<PullStub> {
        val from = if (':' in head) head else "${repository.substringBefore('/')}:$head"
        val path = "/repos/${repo(repository)}/pulls?state=all&sort=created&direction=desc&head=${PullsRoutes.encodeRef(from)}&base=${PullsRoutes.encodeRef(base)}"
        return api.read(path, true, parse = PullParse::pullStubs).let { l -> l.stale?.let { throw io.github.professorengineergit.tentako.core.OfflineException() } ?: l.value }
    }

    suspend fun access(repository: String, number: Int): PullAccess? = if (demo) null else quietly {
        PullParse.access(api.query(PullsQueries.ACCESS, PullsQueries.variables(repo(repository), number), "pulls:access:$repository#$number").value)
    }

    /** by method, empty when GitHub doesn't say */
    suspend fun mergeTexts(repository: String, pull: PullInfo): Map<MergeMethod, MergeText> {
        if (demo) return mapOf(
            MergeMethod.MERGE to MergeText("Merge pull request #${pull.number} from ${pull.headLabel.replace(':', '/')}", pull.title),
            MergeMethod.SQUASH to MergeText("${pull.title} (#${pull.number})", ""),
        )
        return quietly {
            PullParse.mergeTexts(api.query(PullsQueries.MERGE_TEXTS, PullsQueries.variables(repo(repository), pull.number), "pulls:mergeTexts:$repository#${pull.number}").value)
        }.orEmpty()
    }

    /** asked separately, older servers don't know the field */
    suspend fun hasQueue(repository: String, branch: String): Boolean = !demo && quietly {
        val variables = JsonObject(PullsQueries.variables(repo(repository), null) + ("branch" to JsonPrimitive(branch)))
        "\"mergeQueue\":{" in api.query(PullsQueries.QUEUE, variables, "pulls:queue:$repository:$branch").value
    } == true

    suspend fun viewer(): String? = if (demo) "you" else quietly { api.viewer() }

    /** null instead of an exception, but never swallows a cancellation */
    suspend inline fun <T> quietly(block: () -> T): T? = try {
        block()
    } catch (e: CancellationException) {
        throw e
    } catch (_: Exception) {
        null
    }
}
