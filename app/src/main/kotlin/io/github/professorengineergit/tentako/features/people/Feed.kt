package io.github.professorengineergit.tentako.features.people

import io.github.professorengineergit.tentako.core.GitHubApi
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull

/** What happened in one feed entry. The screen turns it into a sentence. */
enum class FeedKind {
    STARRED, FORKED, CREATED_REPO, CREATED_BRANCH, CREATED_TAG, DELETED_BRANCH, DELETED_TAG, PUSHED,
    OPENED_ISSUE, CLOSED_ISSUE, REOPENED_ISSUE, COMMENTED_ISSUE, COMMENTED_PULL,
    OPENED_PULL, CLOSED_PULL, MERGED_PULL, REOPENED_PULL, REVIEWED_PULL,
    RELEASED, MADE_PUBLIC, ADDED_MEMBER, EDITED_WIKI, COMMENTED_COMMIT, SPONSORED, OTHER,
}

/** Which entries a feed filter shows. */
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

/**
 * One entry of the activity feed: [actor] did [kind] in [repo]. [target] is the branch, tag,
 * fork or member the action was about, [title] the issue, pull request or release name and
 * [excerpt] the start of a comment. [url] opens it, natively where the app can.
 */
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
)

/**
 * Reads GitHub's events (`/users/{login}/received_events`, `/users/{login}/events`). GitHub has
 * trimmed these payloads over time, so every field beyond actor, repository and type is optional.
 */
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

    /** The first line of a comment, shortened for a list row. */
    fun excerpt(text: String?): String? {
        val line = text?.lineSequence()?.map { it.trim() }
            ?.firstOrNull { it.isNotEmpty() && !it.startsWith(">") && !it.startsWith("<!--") } ?: return null
        return if (line.length > 140) line.take(139).trimEnd() + "…" else line
    }

    private fun branch(ref: String?) = ref?.removePrefix("refs/heads/")?.removePrefix("refs/tags/")

    fun event(e: JsonObject): FeedEvent? {
        val id = e.at("id").s() ?: return null
        val type = e.at("type").s() ?: return null
        val actor = e.at("actor", "display_login").s() ?: e.at("actor", "login").s() ?: return null
        val repo = e.at("repo", "name").s() ?: return null
        val created = e.at("created_at").s()?.let { runCatching { GitHubApi.time(it) }.getOrNull() } ?: return null
        val p = e.at("payload").o()
        val action = p.at("action").s()
        val web = "https://github.com/$repo"
        fun make(kind: FeedKind, url: String = web, number: Int? = null, title: String? = null, target: String? = null, excerpt: String? = null, count: Int = 0) =
            FeedEvent(id, kind, actor, e.at("actor", "avatar_url").s(), repo, created, url, number, title, target, excerpt, count)

        return when (type) {
            "WatchEvent" -> make(FeedKind.STARRED)
            "ForkEvent" -> {
                val fork = p.at("forkee", "full_name").s()
                make(FeedKind.FORKED, fork?.let { "https://github.com/$it" } ?: web, target = fork)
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
                val count = p.at("size").i() ?: p.at("distinct_size").i() ?: commits.size
                val message = commits.lastOrNull().o().at("message").s()
                val url = when {
                    count == 1 && head != null -> "$web/commit/$head"
                    p.at("before").s() != null && head != null -> "$web/compare/${p.at("before").s()!!.take(12)}...${head.take(12)}"
                    ref != null -> "$web/commits/$ref"
                    else -> web
                }
                make(FeedKind.PUSHED, url, target = ref, excerpt = excerpt(message), count = count)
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
                make(FeedKind.RELEASED, url, title = release.at("name").s()?.takeIf { it.isNotBlank() } ?: tag, target = tag)
            }
            "PublicEvent" -> make(FeedKind.MADE_PUBLIC)
            "MemberEvent" -> {
                val member = p.at("member", "login").s()
                make(FeedKind.ADDED_MEMBER, member?.let { "https://github.com/$it" } ?: web, target = member)
            }
            "GollumEvent" -> {
                val page = (p.at("pages") as? JsonArray)?.firstOrNull().o()
                make(FeedKind.EDITED_WIKI, page.at("html_url").s() ?: "$web/wiki", title = page.at("title").s())
            }
            "CommitCommentEvent" -> make(
                FeedKind.COMMENTED_COMMIT, p.at("comment", "html_url").s() ?: web,
                target = p.at("comment", "commit_id").s()?.take(7), excerpt = excerpt(p.at("comment", "body").s()),
            )
            "SponsorshipEvent" -> make(FeedKind.SPONSORED, "https://github.com/sponsors/${repo.substringBefore('/')}")
            else -> null
        }
    }

    /**
     * Several stars or branch pushes in a row by the same person are one entry: what matters is
     * that coral starred five repositories, not five rows saying so.
     */
    fun group(events: List<FeedEvent>): List<FeedGroup> {
        val out = mutableListOf<FeedGroup>()
        for (event in events) {
            val last = out.lastOrNull()
            val joins = last != null && last.first.actor == event.actor && last.first.kind == event.kind &&
                event.kind in GROUPED && (event.kind != FeedKind.PUSHED || last.first.repo == event.repo) &&
                last.events.last().createdAt - event.createdAt < GROUP_WINDOW
            if (joins) out[out.lastIndex] = last!!.copy(events = last.events + event) else out += FeedGroup(listOf(event))
        }
        return out
    }

    private val GROUPED = setOf(FeedKind.STARRED, FeedKind.FORKED, FeedKind.PUSHED)
    private const val GROUP_WINDOW = 6 * 3_600_000L
}

/** One row of the feed: an event, or several alike in a row. */
data class FeedGroup(val events: List<FeedEvent>) {
    val first get() = events.first()
    val key get() = first.id
}
