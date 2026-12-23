package io.github.professorengineergit.tentako.features.people

import io.github.professorengineergit.tentako.data.shortened
import io.github.professorengineergit.tentako.data.plainText
import io.github.professorengineergit.tentako.core.Hosts
import io.github.professorengineergit.tentako.core.GitHubApi
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull

/** the screen turns it into a sentence */
enum class FeedKind {
    STARRED, FORKED, CREATED_REPO, CREATED_BRANCH, CREATED_TAG, DELETED_BRANCH, DELETED_TAG, PUSHED,
    OPENED_ISSUE, CLOSED_ISSUE, REOPENED_ISSUE, COMMENTED_ISSUE, COMMENTED_PULL,
    OPENED_PULL, CLOSED_PULL, MERGED_PULL, REOPENED_PULL, REVIEWED_PULL,
    RELEASED, MADE_PUBLIC, ADDED_MEMBER, EDITED_WIKI, COMMENTED_COMMIT, SPONSORED, OTHER,
}

enum class FeedFilter(val kinds: Set<FeedKind>?) {
    ALL(null),
    STARS(setOf(FeedKind.STARRED, FeedKind.FORKED, FeedKind.CREATED_REPO, FeedKind.MADE_PUBLIC)),
    CODE(setOf(FeedKind.PUSHED, FeedKind.CREATED_BRANCH, FeedKind.CREATED_TAG, FeedKind.DELETED_BRANCH, FeedKind.DELETED_TAG, FeedKind.RELEASED, FeedKind.COMMENTED_COMMIT)),
    ISSUES(setOf(
        FeedKind.OPENED_ISSUE, FeedKind.CLOSED_ISSUE, FeedKind.REOPENED_ISSUE, FeedKind.COMMENTED_ISSUE, FeedKind.COMMENTED_PULL,
        FeedKind.OPENED_PULL, FeedKind.CLOSED_PULL, FeedKind.MERGED_PULL, FeedKind.REOPENED_PULL, FeedKind.REVIEWED_PULL,
    )),
    ;

    fun shows(event: FeedEvent) = kinds == null || event.kind in kinds
}

/** [target]: branch/tag/fork/member it was about. [excerpt]: start of a comment */
data class FeedEvent(
    val id: String,
    val kind: FeedKind,
    val actor: String,
    val actorAvatar: String?,
    val repo: String,
    val createdAt: Long,
    val url: String,
    val number: Int? = null,
    val title: String? = null,
    val target: String? = null,
    val excerpt: String? = null,
    val count: Int = 0,
) {
    val ref get() = number?.let { "$repo#$it" }
}

/** GitHub keeps trimming these payloads, so anything past actor/repo/type is optional */
object FeedParse {
    private fun JsonElement?.o(): JsonObject? = this as? JsonObject
    private fun JsonElement?.s(): String? = (this as? JsonPrimitive)?.takeIf { it !is JsonNull }?.contentOrNull
    private fun JsonElement?.i(): Int? = (this as? JsonPrimitive)?.intOrNull
    private fun JsonElement?.b(): Boolean = (this as? JsonPrimitive)?.booleanOrNull ?: false
    private fun JsonObject?.at(vararg keys: String): JsonElement? {
        var e: JsonElement? = this
        for (k in keys) e = e.o()?.get(k)
        return e
    }

    fun events(body: String): List<FeedEvent> {
        val array = GitHubApi.decoder.parseToJsonElement(body) as? JsonArray ?: return emptyList()
        return array.mapNotNull { event(it.o() ?: return@mapNotNull null) }
    }

    private const val EXCERPT = 140

    fun excerpt(text: String?): String? = text?.let { plainText(it, EXCERPT) }?.ifEmpty { null }

    /** release notes begin with headings and "What's changed", the first real line says more */
    fun notes(text: String?): String? {
        val lines = text?.lineSequence()?.map { it.trim() }?.filter { it.isNotEmpty() && !it.startsWith("#") && !it.startsWith("<") && !it.startsWith("![") } ?: return null
        return excerpt(lines.firstOrNull())
    }

    private fun branch(ref: String?) = ref?.removePrefix("refs/heads/")?.removePrefix("refs/tags/")

    fun event(e: JsonObject): FeedEvent? {
        val id = e.at("id").s() ?: return null
        val type = e.at("type").s() ?: return null
        // the display name of bots leaves out what makes them bots
        val login = e.at("actor", "login").s()
        val actor = login?.takeIf { it.endsWith("[bot]") } ?: e.at("actor", "display_login").s() ?: login ?: return null
        val repo = e.at("repo", "name").s() ?: return null
        val created = e.at("created_at").s()?.let { runCatching { GitHubApi.time(it) }.getOrNull() } ?: return null
        val p = e.at("payload").o()
        val action = p.at("action").s()
        val web = "${Hosts.web}/$repo"
        fun make(kind: FeedKind, url: String = web, number: Int? = null, title: String? = null, target: String? = null, excerpt: String? = null, count: Int = 0) =
            FeedEvent(id, kind, actor, e.at("actor", "avatar_url").s(), repo, created, url, number, title, target, excerpt, count)

        return when (type) {
            "WatchEvent" -> make(FeedKind.STARRED)
            "ForkEvent" -> {
                val fork = p.at("forkee", "full_name").s()
                make(FeedKind.FORKED, fork?.let { "${Hosts.web}/$it" } ?: web, target = fork)
            }
            "CreateEvent" -> when (p.at("ref_type").s()) {
                "repository" -> make(FeedKind.CREATED_REPO, excerpt = p.at("description").s()?.takeIf { it.isNotBlank() })
                "tag" -> make(FeedKind.CREATED_TAG, "$web/releases/tag/${p.at("ref").s().orEmpty()}", target = p.at("ref").s())
                else -> make(FeedKind.CREATED_BRANCH, "$web/tree/${p.at("ref").s().orEmpty()}", target = p.at("ref").s())
            }
            "DeleteEvent" -> make(if (p.at("ref_type").s() == "tag") FeedKind.DELETED_TAG else FeedKind.DELETED_BRANCH, target = p.at("ref").s())
            "PushEvent" -> {
                val ref = branch(p.at("ref").s())
                val head = p.at("head").s()
                val commits = (p.at("commits") as? JsonArray).orEmpty()
                // 0 = GitHub did not say
                val count = p.at("size").i() ?: p.at("distinct_size").i() ?: commits.size
                // only zeros: the branch is new, there is nothing to compare with
                val before = p.at("before").s()?.takeIf { b -> b.any { it != '0' } }
                val message = commits.lastOrNull().o().at("message").s()
                val url = when {
                    count == 1 && head != null -> "$web/commit/$head"
                    before != null && head != null -> "$web/compare/${before.take(12)}...${head.take(12)}"
                    head != null -> "$web/commit/$head"
                    ref != null -> "$web/commits/$ref"
                    else -> web
                }
                make(FeedKind.PUSHED, url, target = ref, excerpt = message?.substringBefore('\n')?.trim()?.ifEmpty { null }?.let { shortened(it, EXCERPT) }, count = count)
            }
            "IssuesEvent" -> {
                val issue = p.at("issue").o()
                val kind = when (action) {
                    "closed" -> FeedKind.CLOSED_ISSUE
                    "reopened" -> FeedKind.REOPENED_ISSUE
                    "opened" -> FeedKind.OPENED_ISSUE
                    else -> return null
                }
                val number = issue.at("number").i()
                make(kind, number?.let { "$web/issues/$it" } ?: web, number, issue.at("title").s())
            }
            "IssueCommentEvent" -> {
                if (action != null && action != "created") return null
                val issue = p.at("issue").o()
                val number = issue.at("number").i()
                val isPull = issue.at("pull_request") != null
                val url = p.at("comment", "html_url").s() ?: number?.let { "$web/${if (isPull) "pull" else "issues"}/$it" } ?: web
                make(if (isPull) FeedKind.COMMENTED_PULL else FeedKind.COMMENTED_ISSUE, url, number, issue.at("title").s(), excerpt = excerpt(p.at("comment", "body").s()))
            }
            "PullRequestEvent" -> {
                val pull = p.at("pull_request").o()
                val number = p.at("number").i() ?: pull.at("number").i()
                val kind = when (action) {
                    "opened" -> FeedKind.OPENED_PULL
                    "reopened" -> FeedKind.REOPENED_PULL
                    "closed" -> if (pull.at("merged").b() || pull.at("merged_at").s() != null) FeedKind.MERGED_PULL else FeedKind.CLOSED_PULL
                    "merged" -> FeedKind.MERGED_PULL
                    else -> return null
                }
                make(kind, number?.let { "$web/pull/$it" } ?: web, number, pull.at("title").s())
            }
            "PullRequestReviewEvent" -> {
                val pull = p.at("pull_request").o()
                val number = pull.at("number").i()
                val url = p.at("review", "html_url").s() ?: number?.let { "$web/pull/$it" } ?: web
                make(FeedKind.REVIEWED_PULL, url, number, pull.at("title").s(), target = p.at("review", "state").s()?.lowercase(), excerpt = excerpt(p.at("review", "body").s()))
            }
            "PullRequestReviewCommentEvent" -> {
                val pull = p.at("pull_request").o()
                val number = pull.at("number").i()
                val url = p.at("comment", "html_url").s() ?: number?.let { "$web/pull/$it" } ?: web
                make(FeedKind.COMMENTED_PULL, url, number, pull.at("title").s(), excerpt = excerpt(p.at("comment", "body").s()))
            }
            "ReleaseEvent" -> {
                if (action != null && action != "published") return null
                val release = p.at("release").o()
                val tag = release.at("tag_name").s()
                val url = release.at("html_url").s() ?: tag?.let { "$web/releases/tag/$it" } ?: "$web/releases"
                make(FeedKind.RELEASED, url, title = release.at("name").s()?.takeIf { it.isNotBlank() } ?: tag, target = tag, excerpt = notes(release.at("body").s()))
            }
            "PublicEvent" -> make(FeedKind.MADE_PUBLIC)
            "MemberEvent" -> {
                val member = p.at("member", "login").s()
                make(FeedKind.ADDED_MEMBER, member?.let { "${Hosts.web}/$it" } ?: web, target = member)
            }
            "GollumEvent" -> {
                val page = (p.at("pages") as? JsonArray)?.firstOrNull().o()
                make(FeedKind.EDITED_WIKI, page.at("html_url").s() ?: "$web/wiki", title = page.at("title").s())
            }
            "CommitCommentEvent" -> make(
                FeedKind.COMMENTED_COMMIT, p.at("comment", "html_url").s() ?: web,
                target = p.at("comment", "commit_id").s()?.take(7), excerpt = excerpt(p.at("comment", "body").s()),
            )
            "SponsorshipEvent" -> make(FeedKind.SPONSORED, "${Hosts.web}/sponsors/${repo.substringBefore('/')}")
            else -> null
        }
    }

    /**
     * One entry instead of many: what one person starred or forked in one go, several people starring the same
     * repository, pushes to one branch, talk on one issue or pull request
     */
    fun group(events: List<FeedEvent>): List<FeedGroup> {
        val out = mutableListOf<FeedGroup>()
        for (event in events) {
            // someone else's push in between doesn't tear a story apart, but it stays close to where it began
            val from = if (event.kind in LIKES) maxOf(0, out.size - NEAR) else maxOf(0, out.size - 1)
            val at = (out.lastIndex downTo from).firstOrNull { joins(out[it], event) }
            if (at != null) out[at] = out[at].copy(events = out[at].events + event) else out += FeedGroup(listOf(event))
        }
        return out
    }

    private fun joins(group: FeedGroup, event: FeedEvent): Boolean {
        val first = group.first
        if (group.events.last().createdAt - event.createdAt >= GROUP_WINDOW) return false
        val onePerson = group.events.all { it.actor == event.actor }
        val oneRepo = group.events.all { it.repo == event.repo }
        return when {
            event.kind in LIKES -> first.kind == event.kind && (onePerson || oneRepo)
            event.kind == FeedKind.PUSHED -> first.kind == event.kind && onePerson && oneRepo && first.target == event.target
            event.kind in TALK -> first.kind in TALK && onePerson && oneRepo && event.number != null && first.number == event.number
            else -> false
        }
    }

    private val LIKES = setOf(FeedKind.STARRED, FeedKind.FORKED)
    private val TALK = setOf(FeedKind.COMMENTED_ISSUE, FeedKind.COMMENTED_PULL, FeedKind.REVIEWED_PULL)
    private const val GROUP_WINDOW = 6 * 3_600_000L
    private const val NEAR = 6
}

data class FeedGroup(val events: List<FeedEvent>) {
    val first get() = events.first()
    /** the one worth telling: a verdict counts more than the comments around it */
    val lead get() = events.firstOrNull { it.kind == FeedKind.REVIEWED_PULL && (it.target == "approved" || it.target == "changes_requested") } ?: first
    // the last one: newer events join at the front, the row stays the same
    val key get() = events.last().id
    val commits get() = if (events.all { it.count > 0 }) events.sumOf { it.count } else 0
    val repos get() = events.map { it.repo }.distinct()
    val people get() = events.map { it.actor }.distinct()
    val accounts get() = events.distinctBy { it.actor }.map { AccountRef(it.actor, it.actorAvatar) }

    /** one person, several repositories */
    val isMany get() = repos.size > 1

    /** entries that are about the repository itself, worth a look at it */
    val showsRepos get() = first.kind in setOf(FeedKind.STARRED, FeedKind.FORKED, FeedKind.CREATED_REPO, FeedKind.MADE_PUBLIC)
}
