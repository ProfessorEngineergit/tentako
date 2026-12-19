package io.github.professorengineergit.tentako.features.pulls

import io.github.professorengineergit.tentako.core.GitHubApi
import io.github.professorengineergit.tentako.core.GitHubException
import io.github.professorengineergit.tentako.core.GitHubLinks
import io.github.professorengineergit.tentako.core.Loaded
import io.github.professorengineergit.tentako.data.AppGraph
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope

// demo answers from [PullsDemo], otherwise GitHub via the shared cache
object PullsData {
    private val api: GitHubApi get() = AppGraph.api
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
        else api.readAll("/repos/${repo(repository)}/pulls/$number/reviews?per_page=100", refresh, 3, parse = PullParse::reviews)

    /** check runs + commit statuses merged */
    suspend fun checks(repository: String, sha: String, refresh: Boolean): Loaded<List<CheckItem>> {
        if (demo) return now(PullsDemo.checks())
        repo(repository)
        sha(sha)
        return coroutineScope {
            val runs = async { api.readAll("/repos/$repository/commits/$sha/check-runs?per_page=100", refresh, 3) { PullParse.checkRuns(it) } }
            val statuses = async { api.read("/repos/$repository/commits/$sha/status?per_page=100", refresh) { PullParse.statuses(it) } }
            val r = runs.await()
            val s = statuses.await()
            Loaded(r.value + s.value, minOf(r.fetchedAt, s.fetchedAt), r.stale ?: s.stale)
        }
    }

    /** GitHub lists at most 3000 */
    suspend fun files(repository: String, number: Int, refresh: Boolean): Loaded<List<FileChange>> =
        if (demo) now(PullsDemo.files())
        else api.readAll("/repos/${repo(repository)}/pulls/$number/files?per_page=100", refresh, 30, parse = PullParse::files)

    suspend fun comments(repository: String, number: Int, refresh: Boolean): Loaded<List<ReviewComment>> =
        if (demo) now(PullsDemo.comments())
        else api.readAll("/repos/${repo(repository)}/pulls/$number/comments?per_page=100", refresh, 10, parse = PullParse::comments)

    /** thread resolution + viewed files. null without GraphQL (token, network) */
    suspend fun meta(repository: String, number: Int): Loaded<PullMeta>? {
        if (demo) return now(PullsDemo.meta())
        return quietly {
            val answer = api.query(PullsQueries.META, PullsQueries.variables(repo(repository), number), "pulls:meta:$repository#$number")
            Loaded(PullParse.meta(answer.value), answer.fetchedAt, answer.stale)
        }
    }

    suspend fun commits(repository: String, number: Int, refresh: Boolean): Loaded<List<CommitInfo>> {
        if (demo) return now(PullsDemo.commits())
        val list = api.readAll("/repos/${repo(repository)}/pulls/$number/commits?per_page=100", refresh, 3, parse = PullParse::commits)
        // one GraphQL request for every commit's check state; list works without it
        val states = quietly {
            PullParse.rollup(api.query(PullsQueries.ROLLUP, PullsQueries.variables(repository, number), "pulls:rollup:$repository#$number").value)
        }.orEmpty()
        return list.copy(value = list.value.map { it.copy(state = states[it.sha]) })
    }

    suspend fun commit(repository: String, sha: String, refresh: Boolean): Loaded<CommitDetail> =
        if (demo) now(PullsDemo.commit(sha))
        else api.read("/repos/${repo(repository)}/commits/${sha(sha)}", refresh, parse = PullParse::commitDetail)

    suspend fun compare(repository: String, base: String, head: String, refresh: Boolean): Loaded<Comparison> {
        if (demo) return now(PullsDemo.compare())
        require(PullsRoutes.isBranch(base) && PullsRoutes.isBranch(head)) { "Not a branch" }
        val range = "${PullsRoutes.encodeRef(base)}...${PullsRoutes.encodeRef(head)}"
        return api.read("/repos/${repo(repository)}/compare/$range?per_page=100", refresh, parse = PullParse::compare)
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
        for (path in listOf(".github/pull_request_template.md", ".github/PULL_REQUEST_TEMPLATE.md", "pull_request_template.md", "docs/pull_request_template.md")) {
            try {
                return api.read("/repos/${repo(repository)}/contents/$path", false, GitHubApi.RAW) { it }.value
            } catch (e: GitHubException) {
                if (e.code != 404) return null
            }
        }
        return null
    }

    suspend fun findPull(repository: String, base: String, head: String): Int? {
        val owner = if (':' in head) head.substringBefore(':') else repository.substringBefore('/')
        val branch = head.substringAfter(':')
        val path = "/repos/${repo(repository)}/pulls?state=open&head=${PullsRoutes.encodeRef("$owner:$branch")}&base=${PullsRoutes.encodeRef(base)}"
        return api.read(path, true, parse = PullParse::pullNumbers).value.firstOrNull()
    }

    suspend fun viewer(): String? = if (demo) "you" else quietly { api.viewer() }

    private suspend fun <T> quietly(block: suspend () -> T): T? = try {
        block()
    } catch (e: CancellationException) {
        throw e
    } catch (_: Exception) {
        null
    }
}
