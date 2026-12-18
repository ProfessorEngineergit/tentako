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
import kotlinx.serialization.json.longOrNull

data class UserStatus(val emoji: String?, val message: String?, val busy: Boolean, val expiresAt: Long?)

data class AccountRef(val login: String, val avatarUrl: String?, val name: String? = null, val description: String? = null)

data class RepoSummary(
    val fullName: String,
    val description: String?,
    val language: String?,
    val languageColor: String?,
    val stars: Int,
    val forks: Int,
    val isPrivate: Boolean = false,
    val isFork: Boolean = false,
    val isArchived: Boolean = false,
    val updatedAt: Long? = null,
) {
    val url get() = "https://github.com/$fullName"
}

data class PinnedItem(
    val title: String,
    val description: String?,
    val url: String,
    val language: String?,
    val languageColor: String?,
    val stars: Int,
    val isGist: Boolean,
)

/** A user or an organisation, as its profile page shows it. */
data class Profile(
    val login: String,
    val name: String?,
    val avatarUrl: String?,
    val bio: String?,
    val pronouns: String? = null,
    val company: String? = null,
    val location: String? = null,
    val websiteUrl: String? = null,
    val twitter: String? = null,
    val email: String? = null,
    val hireable: Boolean = false,
    val followers: Int = 0,
    val following: Int = 0,
    val status: UserStatus? = null,
    val isOrganization: Boolean = false,
    val isViewer: Boolean = false,
    val viewerIsFollowing: Boolean = false,
    val viewerCanFollow: Boolean = false,
    val organizations: List<AccountRef> = emptyList(),
    val pinned: List<PinnedItem> = emptyList(),
    val popular: List<RepoSummary> = emptyList(),
    val repositoryCount: Int = 0,
    val createdAt: Long? = null,
) {
    val url get() = if (isOrganization) "https://github.com/orgs/$login" else "https://github.com/$login"
}

data class GistFile(
    val filename: String,
    val language: String?,
    val size: Int,
    val content: String?,
    val truncated: Boolean = false,
    val rawUrl: String? = null,
) {
    val isMarkdown get() = language.equals("Markdown", true) || filename.endsWith(".md", true) || filename.endsWith(".markdown", true)
}

data class Gist(
    val id: String,
    val description: String?,
    val public: Boolean,
    val owner: String?,
    val files: List<GistFile>,
    val createdAt: Long,
    val updatedAt: Long,
    val comments: Int = 0,
    val forkOf: String? = null,
) {
    val url get() = if (owner != null) "https://gist.github.com/$owner/$id" else "https://gist.github.com/$id"
    val title get() = description?.takeIf { it.isNotBlank() } ?: files.firstOrNull()?.filename ?: id
}

data class GistComment(val id: Long, val author: String, val body: String, val createdAt: Long)

data class GistRevision(val version: String, val committedAt: Long, val additions: Int, val deletions: Int, val user: String?)

data class DiscussionCategory(val id: String, val name: String, val emoji: String?, val answerable: Boolean)

data class DiscussionSummary(
    val repository: String,
    val number: Int,
    val title: String,
    val author: String,
    val updatedAt: Long,
    val comments: Int,
    val upvotes: Int,
    val answered: Boolean,
    val category: String?,
    val categoryEmoji: String?,
    /** Name and hex colour of each label. */
    val labels: List<Pair<String, String>> = emptyList(),
)

data class Reaction(val emoji: String, val count: Int)

data class Poll(val question: String, val options: List<Pair<String, Int>>, val total: Int)

data class DiscussionComment(
    val id: String,
    val author: String,
    val body: String,
    val createdAt: Long,
    val isAnswer: Boolean = false,
    val upvotes: Int = 0,
    val viewerHasUpvoted: Boolean = false,
    val viewerCanUpvote: Boolean = false,
    val viewerCanMarkAsAnswer: Boolean = false,
    val viewerCanUnmarkAsAnswer: Boolean = false,
    val reactions: List<Reaction> = emptyList(),
    val replies: List<DiscussionComment> = emptyList(),
)

data class Discussion(
    val id: String,
    val repository: String,
    val number: Int,
    val title: String,
    val body: String,
    val author: String,
    val createdAt: Long,
    val upvotes: Int,
    val viewerHasUpvoted: Boolean,
    val viewerCanUpvote: Boolean,
    val category: String?,
    val categoryEmoji: String?,
    val answerable: Boolean,
    val answered: Boolean,
    val locked: Boolean,
    val reactions: List<Reaction>,
    val comments: List<DiscussionComment>,
    val poll: Poll?,
    val labels: List<Pair<String, String>> = emptyList(),
) {
    val url get() = "https://github.com/$repository/discussions/$number"
}

/** Parsing of GitHub's answers. Lenient: a missing field never breaks a whole screen. */
object PeopleParse {
    private fun JsonElement?.o(): JsonObject? = this as? JsonObject
    private fun JsonElement?.a(): List<JsonElement> = (this as? JsonArray).orEmpty()
    private fun JsonElement?.s(): String? = (this as? JsonPrimitive)?.takeIf { it !is JsonNull }?.contentOrNull
    private fun JsonElement?.i(): Int = (this as? JsonPrimitive)?.intOrNull ?: 0
    private fun JsonElement?.b(): Boolean = (this as? JsonPrimitive)?.booleanOrNull ?: false
    private fun JsonObject?.at(vararg keys: String): JsonElement? {
        var e: JsonElement? = this
        for (k in keys) e = e.o()?.get(k)
        return e
    }
    private fun time(iso: String?): Long? = iso?.let { runCatching { GitHubApi.time(it) }.getOrNull() }
    private fun root(body: String): JsonObject = GitHubApi.decoder.parseToJsonElement(body).o() ?: JsonObject(emptyMap())

    // GraphQL

    /** `{ data: { viewer | user | repositoryOwner } }` with the profile fragments. */
    fun profile(body: String): Profile? {
        val data = root(body).at("data").o() ?: return null
        val node = (data["repositoryOwner"] ?: data["viewer"] ?: data["user"] ?: data["organization"]).o() ?: return null
        val isOrg = node.at("__typename").s() == "Organization"
        val status = node.at("status").o()?.let {
            UserStatus(it.at("emoji").s(), it.at("message").s(), it.at("indicatesLimitedAvailability").b(), time(it.at("expiresAt").s()))
        }
        return Profile(
            login = node.at("login").s() ?: return null,
            name = node.at("name").s()?.takeIf { it.isNotBlank() },
            avatarUrl = node.at("avatarUrl").s(),
            bio = (node.at("bio") ?: node.at("description")).s()?.takeIf { it.isNotBlank() },
            pronouns = node.at("pronouns").s()?.takeIf { it.isNotBlank() },
            company = node.at("company").s()?.takeIf { it.isNotBlank() },
            location = node.at("location").s()?.takeIf { it.isNotBlank() },
            websiteUrl = node.at("websiteUrl").s()?.takeIf { it.isNotBlank() },
            twitter = node.at("twitterUsername").s()?.takeIf { it.isNotBlank() },
            email = node.at("email").s()?.takeIf { it.isNotBlank() },
            hireable = node.at("isHireable").b(),
            followers = node.at("followers", "totalCount").i(),
            following = node.at("following", "totalCount").i(),
            status = status?.takeIf { it.emoji != null || !it.message.isNullOrBlank() || it.busy },
            isOrganization = isOrg,
            isViewer = node.at("isViewer").b(),
            viewerIsFollowing = node.at("viewerIsFollowing").b(),
            viewerCanFollow = node.at("viewerCanFollow").b(),
            organizations = node.at("organizations", "nodes").a().mapNotNull { it.o() }.mapNotNull {
                AccountRef(it.at("login").s() ?: return@mapNotNull null, it.at("avatarUrl").s(), it.at("name").s())
            },
            pinned = node.at("pinnedItems", "nodes").a().mapNotNull { pinned(it.o()) },
            popular = node.at("repositories", "nodes").a().mapNotNull { graphRepo(it.o()) },
            repositoryCount = node.at("repositories", "totalCount").i(),
            createdAt = time(node.at("createdAt").s()),
        )
    }

    private fun pinned(node: JsonObject?): PinnedItem? {
        node ?: return null
        return if (node.at("__typename").s() == "Gist") {
            val file = node.at("files").a().firstOrNull().o()
            PinnedItem(
                title = file?.at("name").s() ?: node.at("name").s() ?: return null,
                description = node.at("description").s()?.takeIf { it.isNotBlank() },
                url = node.at("url").s() ?: return null,
                language = file?.at("language", "name").s(),
                languageColor = file?.at("language", "color").s(),
                stars = node.at("stargazerCount").i(),
                isGist = true,
            )
        } else {
            val name = node.at("nameWithOwner").s() ?: return null
            PinnedItem(
                name, node.at("description").s(), node.at("url").s() ?: "https://github.com/$name",
                node.at("primaryLanguage", "name").s(), node.at("primaryLanguage", "color").s(), node.at("stargazerCount").i(), false,
            )
        }
    }

    private fun graphRepo(node: JsonObject?): RepoSummary? {
        node ?: return null
        return RepoSummary(
            fullName = node.at("nameWithOwner").s() ?: return null,
            description = node.at("description").s()?.takeIf { it.isNotBlank() },
            language = node.at("primaryLanguage", "name").s(),
            languageColor = node.at("primaryLanguage", "color").s(),
            stars = node.at("stargazerCount").i(),
            forks = node.at("forkCount").i(),
            isPrivate = node.at("isPrivate").b(),
            isFork = node.at("isFork").b(),
            isArchived = node.at("isArchived").b(),
            updatedAt = time(node.at("updatedAt").s()),
        )
    }

    fun categories(body: String): List<DiscussionCategory> =
        root(body).at("data", "repository", "discussionCategories", "nodes").a().mapNotNull { it.o() }.mapNotNull {
            DiscussionCategory(it.at("id").s() ?: return@mapNotNull null, it.at("name").s().orEmpty(), it.at("emoji").s(), it.at("isAnswerable").b())
        }

    fun repositoryId(body: String): String? = root(body).at("data", "repository", "id").s()

    /** A repository's discussion list, or the search for discussions you are in. */
    fun discussions(body: String, repository: String?): List<DiscussionSummary> {
        val data = root(body).at("data").o()
        val nodes = data.at("repository", "discussions", "nodes").a().ifEmpty { data.at("search", "nodes").a() }
        return nodes.mapNotNull { it.o() }.mapNotNull { n ->
            DiscussionSummary(
                repository = n.at("repository", "nameWithOwner").s() ?: repository ?: return@mapNotNull null,
                number = n.at("number").i().takeIf { it > 0 } ?: return@mapNotNull null,
                title = n.at("title").s().orEmpty(),
                author = n.at("author", "login").s() ?: "ghost",
                updatedAt = time(n.at("updatedAt").s()) ?: 0,
                comments = n.at("comments", "totalCount").i(),
                upvotes = n.at("upvoteCount").i(),
                answered = n.at("isAnswered").b(),
                category = n.at("category", "name").s(),
                categoryEmoji = n.at("category", "emoji").s(),
                labels = labels(n),
            )
        }
    }

    private fun reactions(node: JsonObject?): List<Reaction> = node.at("reactionGroups").a().mapNotNull { it.o() }.mapNotNull {
        val count = it.at("reactors", "totalCount").i()
        val emoji = reactionEmoji[it.at("content").s()] ?: return@mapNotNull null
        if (count > 0) Reaction(emoji, count) else null
    }

    private fun comment(n: JsonObject): DiscussionComment? = DiscussionComment(
        id = n.at("id").s() ?: return null,
        author = n.at("author", "login").s() ?: "ghost",
        body = n.at("body").s().orEmpty(),
        createdAt = time(n.at("createdAt").s()) ?: 0,
        isAnswer = n.at("isAnswer").b(),
        upvotes = n.at("upvoteCount").i(),
        viewerHasUpvoted = n.at("viewerHasUpvoted").b(),
        viewerCanUpvote = n.at("viewerCanUpvote").b(),
        viewerCanMarkAsAnswer = n.at("viewerCanMarkAsAnswer").b(),
        viewerCanUnmarkAsAnswer = n.at("viewerCanUnmarkAsAnswer").b(),
        reactions = reactions(n),
        replies = n.at("replies", "nodes").a().mapNotNull { it.o()?.let(::comment) },
    )

    fun discussion(body: String, repository: String): Discussion? {
        val d = root(body).at("data", "repository", "discussion").o() ?: return null
        val poll = d.at("poll").o()?.let { p ->
            Poll(
                p.at("question").s().orEmpty(),
                p.at("options", "nodes").a().mapNotNull { it.o() }.map { it.at("option").s().orEmpty() to it.at("totalVoteCount").i() },
                p.at("totalVoteCount").i(),
            )
        }
        return Discussion(
            id = d.at("id").s() ?: return null,
            repository = repository,
            number = d.at("number").i(),
            title = d.at("title").s().orEmpty(),
            body = d.at("body").s().orEmpty(),
            author = d.at("author", "login").s() ?: "ghost",
            createdAt = time(d.at("createdAt").s()) ?: 0,
            upvotes = d.at("upvoteCount").i(),
            viewerHasUpvoted = d.at("viewerHasUpvoted").b(),
            viewerCanUpvote = d.at("viewerCanUpvote").b(),
            category = d.at("category", "name").s(),
            categoryEmoji = d.at("category", "emoji").s(),
            answerable = d.at("category", "isAnswerable").b(),
            answered = d.at("isAnswered").b(),
            locked = d.at("locked").b(),
            reactions = reactions(d),
            comments = d.at("comments", "nodes").a().mapNotNull { it.o()?.let(::comment) },
            poll = poll,
            labels = labels(d),
        )
    }

    private fun labels(node: JsonObject?): List<Pair<String, String>> =
        node.at("labels", "nodes").a().mapNotNull { it.o() }.mapNotNull { l -> (l.at("name").s() ?: return@mapNotNull null) to (l.at("color").s() ?: "888888") }

    private val reactionEmoji = mapOf(
        "THUMBS_UP" to "👍", "THUMBS_DOWN" to "👎", "LAUGH" to "😄", "HOORAY" to "🎉",
        "CONFUSED" to "😕", "HEART" to "❤️", "ROCKET" to "🚀", "EYES" to "👀",
    )

    // REST

    fun repos(body: String): List<RepoSummary> = GitHubApi.decoder.parseToJsonElement(body).a().mapNotNull { it.o() }.mapNotNull {
        RepoSummary(
            fullName = it.at("full_name").s() ?: return@mapNotNull null,
            description = it.at("description").s()?.takeIf { d -> d.isNotBlank() },
            language = it.at("language").s(),
            languageColor = null,
            stars = it.at("stargazers_count").i(),
            forks = it.at("forks_count").i(),
            isPrivate = it.at("private").b(),
            isFork = it.at("fork").b(),
            isArchived = it.at("archived").b(),
            updatedAt = time(it.at("pushed_at").s() ?: it.at("updated_at").s()),
        )
    }

    fun accounts(body: String): List<AccountRef> = GitHubApi.decoder.parseToJsonElement(body).a().mapNotNull { it.o() }.mapNotNull {
        AccountRef(it.at("login").s() ?: return@mapNotNull null, it.at("avatar_url").s(), null, it.at("description").s()?.takeIf { d -> d.isNotBlank() })
    }

    fun gists(body: String): List<Gist> = GitHubApi.decoder.parseToJsonElement(body).a().mapNotNull { gist(it.o()) }

    fun gist(body: String): Gist? = gist(root(body))

    private fun gist(n: JsonObject?): Gist? {
        n ?: return null
        val files = n.at("files").o()?.values?.mapNotNull { it.o() }?.map {
            GistFile(
                filename = it.at("filename").s().orEmpty(),
                language = it.at("language").s(),
                size = it.at("size").i(),
                content = it.at("content").s(),
                truncated = it.at("truncated").b(),
                rawUrl = it.at("raw_url").s(),
            )
        }.orEmpty()
        return Gist(
            id = n.at("id").s() ?: return null,
            description = n.at("description").s(),
            public = n.at("public").b(),
            owner = n.at("owner", "login").s(),
            files = files,
            createdAt = time(n.at("created_at").s()) ?: 0,
            updatedAt = time(n.at("updated_at").s()) ?: 0,
            comments = n.at("comments").i(),
            forkOf = n.at("fork_of", "id").s(),
        )
    }

    fun revisions(body: String): List<GistRevision> = GitHubApi.decoder.parseToJsonElement(body).a().mapNotNull { it.o() }.mapNotNull {
        GistRevision(
            version = it.at("version").s() ?: return@mapNotNull null,
            committedAt = time(it.at("committed_at").s()) ?: 0,
            additions = it.at("change_status", "additions").i(),
            deletions = it.at("change_status", "deletions").i(),
            user = it.at("user", "login").s(),
        )
    }

    fun gistComments(body: String): List<GistComment> = GitHubApi.decoder.parseToJsonElement(body).a().mapNotNull { it.o() }.mapNotNull {
        GistComment(
            id = (it["id"] as? JsonPrimitive)?.longOrNull ?: return@mapNotNull null,
            author = it.at("user", "login").s() ?: "ghost",
            body = it.at("body").s().orEmpty(),
            createdAt = time(it.at("created_at").s()) ?: 0,
        )
    }

    /** The README of `login/login`, decoded from the contents API. */
    fun readme(body: String): String? {
        val content = root(body).at("content").s() ?: return null
        return runCatching { String(java.util.Base64.getMimeDecoder().decode(content), Charsets.UTF_8) }.getOrNull()
    }
}
