package io.github.professorengineergit.tentako.features.people

import io.github.professorengineergit.tentako.features.issues.Reaction
import io.github.professorengineergit.tentako.features.issues.Reactions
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
import kotlinx.serialization.json.longOrNull

data class UserStatus(val emoji: String?, val message: String?, val busy: Boolean, val expiresAt: Long?)

data class AccountRef(val login: String, val avatarUrl: String?, val name: String? = null, val description: String? = null, val isOrganization: Boolean = false)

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
    val url get() = "${Hosts.web}/$fullName"
}

/** [last]: GitHub sent less than a full page, whatever could be read of it */
data class ListPage<T>(val items: List<T>, val last: Boolean)

/** [dir]: folder the file sits in, relative links start there */
data class ProfileReadme(val text: String, val dir: String)

data class SocialAccount(val provider: String, val url: String, val label: String)

data class PinnedItem(
    val title: String,
    val description: String?,
    val url: String,
    val language: String?,
    val languageColor: String?,
    val stars: Int,
    val isGist: Boolean,
)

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
    /** only organizations, following them asks for it */
    val id: String? = null,
    val viewerIsFollowing: Boolean = false,
    val viewerCanFollow: Boolean = false,
    val organizations: List<AccountRef> = emptyList(),
    val pinned: List<PinnedItem> = emptyList(),
    val popular: List<RepoSummary> = emptyList(),
    val repositoryCount: Int = 0,
    val createdAt: Long? = null,
    val social: List<SocialAccount> = emptyList(),
    val viewerIsMember: Boolean = false,
    // null = GitHub did not say
    val starredCount: Int? = null,
    val gistCount: Int? = null,
) {
    val url get() = if (isOrganization) "${Hosts.web}/orgs/$login" else "${Hosts.web}/$login"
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

data class DiscussionCategory(val id: String, val name: String, val emoji: String?, val answerable: Boolean, val slug: String = name.lowercase())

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
    /** name -> hex colour */
    val labels: List<Pair<String, String>> = emptyList(),
    /** the two colors a pinned one has on the website, hex */
    val gradient: List<String> = emptyList(),
)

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
    val reactions: Reactions = Reactions(),
    val replies: List<DiscussionComment> = emptyList(),
    /** replies that were not loaded */
    val moreReplies: Int = 0,
    val url: String? = null,
    val edited: Boolean = false,
    /** why it was hidden, null = it is not */
    val hidden: String? = null,
    val association: String = "",
    val viewerCanReact: Boolean = false,
    val viewerCanUpdate: Boolean = false,
    val viewerCanDelete: Boolean = false,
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
    val reactions: Reactions,
    val comments: List<DiscussionComment>,
    val poll: Poll?,
    val labels: List<Pair<String, String>> = emptyList(),
    /** [missing] comments were not loaded, they belong before [comments] at [gap] */
    val gap: Int = 0,
    val missing: Int = 0,
    val viewerCanReact: Boolean = false,
    val edited: Boolean = false,
    /** may write although it is locked */
    val canWrite: Boolean = false,
    val closed: Boolean = false,
    /** RESOLVED, OUTDATED or DUPLICATE */
    val closeReason: String? = null,
    val viewerCanUpdate: Boolean = false,
    val viewerCanClose: Boolean = false,
    val viewerCanReopen: Boolean = false,
    val viewerCanDelete: Boolean = false,
) {
    val url get() = "${Hosts.web}/$repository/discussions/$number"
}

/** lenient: a missing field never breaks a screen */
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
            id = node.at("id").s(),
            viewerIsFollowing = node.at("viewerIsFollowing").b(),
            viewerCanFollow = node.at("viewerCanFollow").b(),
            organizations = node.at("organizations", "nodes").a().mapNotNull { it.o() }.mapNotNull {
                AccountRef(it.at("login").s() ?: return@mapNotNull null, it.at("avatarUrl").s(), it.at("name").s())
            },
            pinned = node.at("pinnedItems", "nodes").a().mapNotNull { pinned(it.o()) },
            popular = (node.at("popular") ?: node.at("repositories")).o().at("nodes").a().mapNotNull { graphRepo(it.o()) },
            repositoryCount = node.at("repositories", "totalCount").i(),
            createdAt = time(node.at("createdAt").s()),
            social = node.at("socialAccounts", "nodes").a().mapNotNull { it.o() }.mapNotNull {
                val url = it.at("url").s()?.takeIf { u -> u.startsWith("https://") || u.startsWith("http://") } ?: return@mapNotNull null
                SocialAccount(it.at("provider").s().orEmpty(), url, it.at("displayName").s()?.takeIf { d -> d.isNotBlank() } ?: url)
            },
            viewerIsMember = node.at("viewerIsAMember").b(),
            starredCount = count(node, "starredRepositories"),
            gistCount = count(node, "gists"),
        )
    }

    private fun count(node: JsonObject, key: String): Int? = (node.at(key, "totalCount") as? JsonPrimitive)?.intOrNull

    /** [own] decides who is in the list, [named] fills the display names in */
    fun mergeAccounts(own: List<AccountRef>, named: List<AccountRef>): List<AccountRef> {
        val names = named.associateBy { it.login.lowercase() }
        val known = own.map { it.login.lowercase() }.toSet()
        return own.map { it.copy(name = names[it.login.lowercase()]?.name ?: it.name) } + named.filter { it.login.lowercase() !in known }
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
                name, node.at("description").s(), node.at("url").s() ?: "${Hosts.web}/$name",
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
            DiscussionCategory(it.at("id").s() ?: return@mapNotNull null, it.at("name").s().orEmpty(), it.at("emoji").s(), it.at("isAnswerable").b(), it.at("slug").s().orEmpty())
        }

    fun repositoryId(body: String): String? = root(body).at("data", "repository", "id").s()

    /** discussion list, or search for ones you're in */
    /** cursor of the next page, null at the end */
    fun nextDiscussions(body: String): String? {
        val data = root(body).at("data").o()
        val info = (data.at("repository", "discussions", "pageInfo") ?: data.at("search", "pageInfo")).o()
        return info.at("endCursor").s().takeIf { info.at("hasNextPage").b() }
    }

    fun discussions(body: String, repository: String?): List<DiscussionSummary> {
        val data = root(body).at("data").o()
        val nodes = data.at("repository", "discussions", "nodes").a().ifEmpty { data.at("search", "nodes").a() }
        return summaries(nodes.mapNotNull { it.o() }, repository)
    }

    fun pinnedDiscussions(body: String, repository: String): List<DiscussionSummary> =
        root(body).at("data", "repository", "pinnedDiscussions", "nodes").a().mapNotNull { it.o() }.flatMap { pin ->
            val gradient = pin.at("gradientStopColors").a().mapNotNull { it.s() }
            summaries(listOfNotNull(pin.at("discussion").o()), repository).map { it.copy(gradient = gradient) }
        }

    private fun summaries(nodes: List<JsonObject>, repository: String?): List<DiscussionSummary> {
        return nodes.mapNotNull { n ->
            DiscussionSummary(
                repository = n.at("repository", "nameWithOwner").s() ?: repository ?: return@mapNotNull null,
                number = n.at("number").i().takeIf { it > 0 } ?: return@mapNotNull null,
                title = n.at("title").s().orEmpty(),
                author = author(n),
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

    /** a bot's own address has the suffix, the query leaves it out */
    private fun author(node: JsonObject): String {
        val login = node.at("author", "login").s() ?: return "ghost"
        return if (node.at("author", "__typename").s() == "Bot" && !login.endsWith("[bot]")) "$login[bot]" else login
    }

    private fun reactions(node: JsonObject?): Reactions {
        val groups = node.at("reactionGroups").a().mapNotNull { it.o() }.mapNotNull { g -> Reaction.entries.firstOrNull { it.name == g.at("content").s() }?.let { it to g } }
        return Reactions(
            groups.associate { (r, g) -> r to g.at("reactors", "totalCount").i() }.filterValues { it > 0 },
            groups.filter { (_, g) -> g.at("viewerHasReacted").b() }.map { it.first }.toSet(),
        )
    }

    private fun comment(n: JsonObject): DiscussionComment? = DiscussionComment(
        id = n.at("id").s() ?: return null,
        author = author(n),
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
        moreReplies = (n.at("replies", "totalCount").i() - n.at("replies", "nodes").a().size).coerceAtLeast(0),
        url = n.at("url").s(),
        edited = n.at("lastEditedAt").s() != null,
        hidden = if (n.at("isMinimized").b()) n.at("minimizedReason").s().orEmpty() else null,
        association = n.at("authorAssociation").s().orEmpty(),
        viewerCanReact = n.at("viewerCanReact").b(),
        viewerCanUpdate = n.at("viewerCanUpdate").b(),
        viewerCanDelete = n.at("viewerCanDelete").b(),
    )

    fun followed(body: String, logins: List<String>): Map<String, Boolean> {
        val data = root(body).at("data").o()
        return logins.withIndex().mapNotNull { (i, login) ->
            val user = data.at("u$i").o()?.takeIf { it.at("viewerCanFollow").b() || it.at("viewerIsFollowing").b() } ?: return@mapNotNull null
            login to user.at("viewerIsFollowing").b()
        }.toMap()
    }

    fun discussion(body: String, repository: String): Discussion? {
        val d = root(body).at("data", "repository", "discussion").o() ?: return null
        val poll = d.at("poll").o()?.let { p ->
            Poll(
                p.at("question").s().orEmpty(),
                p.at("options", "nodes").a().mapNotNull { it.o() }.map { it.at("option").s().orEmpty() to it.at("totalVoteCount").i() },
                p.at("totalVoteCount").i(),
            )
        }
        fun list(name: String) = d.at(name, "nodes").a().mapNotNull { it.o()?.let(::comment) }
        val (comments, gap, missing) = joinEnds(list("comments"), list("newest"), d.at("comments", "totalCount").i())
        return Discussion(
            id = d.at("id").s() ?: return null,
            repository = repository,
            number = d.at("number").i(),
            title = d.at("title").s().orEmpty(),
            body = d.at("body").s().orEmpty(),
            author = author(d),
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
            comments = comments,
            poll = poll,
            labels = labels(d),
            gap = gap,
            missing = missing,
            viewerCanReact = d.at("viewerCanReact").b(),
            edited = d.at("lastEditedAt").s() != null,
            closed = d.at("closed").b(),
            closeReason = d.at("stateReason").s(),
            viewerCanUpdate = d.at("viewerCanUpdate").b(),
            viewerCanClose = d.at("viewerCanClose").b(),
            viewerCanReopen = d.at("viewerCanReopen").b(),
            viewerCanDelete = d.at("viewerCanDelete").b(),
            canWrite = root(body).at("data", "repository", "viewerPermission").s() in setOf("ADMIN", "MAINTAIN", "WRITE"),
        )
    }

    private fun labels(node: JsonObject?): List<Pair<String, String>> =
        node.at("labels", "nodes").a().mapNotNull { it.o() }.mapNotNull { l -> (l.at("name").s() ?: return@mapNotNull null) to (l.at("color").s() ?: "888888") }

    /** answers to t0, t1, ... in the order of [refs] */
    fun titles(body: String, refs: List<String>): Map<String, String> {
        val data = root(body).at("data").o()
        return refs.mapIndexedNotNull { i, ref -> data.at("t$i", "issueOrPullRequest", "title").s()?.let { ref to it } }.toMap()
    }

    /** answers to r0, r1, ... in the order of [repos], and which of them have our star. Gone or renamed ones are left out */
    fun repoCards(body: String, repos: List<String>): Pair<Map<String, RepoSummary>, Set<String>> {
        val data = root(body).at("data").o()
        val starred = mutableSetOf<String>()
        val cards = repos.mapIndexedNotNull { i, repo ->
            val n = data.at("r$i").o() ?: return@mapIndexedNotNull null
            if (n.at("viewerHasStarred").b()) starred += repo
            repo to RepoSummary(
                n.at("nameWithOwner").s() ?: repo, n.at("description").s()?.takeIf { it.isNotBlank() },
                n.at("primaryLanguage", "name").s(), n.at("primaryLanguage", "color").s(), n.at("stargazerCount").i(), n.at("forkCount").i(),
                n.at("isPrivate").b(), n.at("isFork").b(), n.at("isArchived").b(),
            )
        }
        return cards.toMap() to starred
    }

    // REST

    fun count(body: String): Int = GitHubApi.decoder.parseToJsonElement(body).a().size

    fun isOrganization(body: String): Boolean = root(body).at("type").s() == "Organization"

    /** /users/{login}, for people without an account */
    fun publicProfile(body: String): Profile? {
        val n = root(body)
        fun text(key: String) = n.at(key).s()?.takeIf { it.isNotBlank() }
        return Profile(
            login = text("login") ?: return null, name = text("name"), avatarUrl = text("avatar_url"), bio = text("bio") ?: text("description"),
            company = text("company"), location = text("location"), websiteUrl = text("blog"), twitter = text("twitter_username"), email = text("email"),
            hireable = n.at("hireable").b(), followers = n.at("followers").i(), following = n.at("following").i(),
            isOrganization = n.at("type").s() == "Organization", repositoryCount = n.at("public_repos").i(),
            createdAt = time(n.at("created_at").s()), gistCount = n.at("public_gists").i(),
        )
    }

    fun foundRepos(body: String): List<RepoSummary> = repos(root(body).at("items").a())

    fun repos(body: String): List<RepoSummary> = repos(GitHubApi.decoder.parseToJsonElement(body).a())

    private fun repos(all: List<JsonElement>): List<RepoSummary> = all.mapNotNull { it.o() }.mapNotNull {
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
        AccountRef(it.at("login").s() ?: return@mapNotNull null, it.at("avatar_url").s(), null, it.at("description").s()?.takeIf { d -> d.isNotBlank() }, it.at("type").s() == "Organization")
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

    /** README of `login/login` */
    fun readme(body: String): ProfileReadme? {
        val root = root(body)
        val content = root.at("content").s() ?: return null
        val text = runCatching { String(java.util.Base64.getMimeDecoder().decode(content), Charsets.UTF_8) }.getOrNull() ?: return null
        return ProfileReadme(text, root.at("path").s().orEmpty().substringBeforeLast('/', ""))
    }
}
