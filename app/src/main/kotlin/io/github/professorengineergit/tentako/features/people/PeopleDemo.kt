package io.github.professorengineergit.tentako.features.people

import io.github.professorengineergit.tentako.background.WatchedRelease
import io.github.professorengineergit.tentako.features.issues.Reaction
import io.github.professorengineergit.tentako.features.issues.Reactions
import io.github.professorengineergit.tentako.core.Hosts
/** demo data, never talks to GitHub */
object PeopleDemo {
    private const val HOUR = 3_600_000L
    private fun ago(hours: Int) = System.currentTimeMillis() - hours * HOUR

    const val ME = "you"

    /** received events = others', otherwise the user's own */
    fun feed(path: String): List<FeedEvent> {
        var n = 0
        fun e(kind: FeedKind, actor: String, repo: String, hours: Int, number: Int? = null, title: String? = null, target: String? = null, excerpt: String? = null, count: Int = 0) =
            FeedEvent("demo-${n++}", kind, actor, null, repo, ago(hours), "${Hosts.web}/$repo" + (number?.let { "/issues/$it" } ?: ""), number, title, target, excerpt, count)
        if (path.startsWith(FeedOwn.PREFIX)) return listOf(
            e(FeedKind.STARRED, "coral", "you/tidepool", 2),
            e(FeedKind.STARRED, "drift", "you/tidepool", 3),
            e(FeedKind.STARRED, "mira", "you/tidepool", 4),
            e(FeedKind.FORKED, "kelp-bot", "you/tidepool", 5, target = "kelp-bot/tidepool"),
            e(FeedKind.STARRED, "urchin", "you/kelp-notes", 30),
        )
        if (!path.endsWith("received_events")) return listOf(
            e(FeedKind.PUSHED, ME, "you/tidepool", 1, target = "main", excerpt = "Sync lists through plain text files", count = 3),
            e(FeedKind.OPENED_PULL, ME, "example/ink", 3, 42, "Render SVG images in markdown"),
            e(FeedKind.STARRED, ME, "example/kelp", 20),
            e(FeedKind.COMMENTED_ISSUE, ME, "example/reef", 26, 17, "Swipe gestures feel too sensitive", excerpt = "A threshold of 35% feels right on my phone."),
            e(FeedKind.CREATED_REPO, ME, "you/kelp-notes", 70, excerpt = "Notes from the kelp project, with diagrams."),
        )
        return listOf(
            e(FeedKind.RELEASED, "coral", "example/ink", 1, title = "ink 3.0", target = "v3.0.0"),
            e(FeedKind.MERGED_PULL, "mira", "example/reef", 2, 88, "Haptic tick when a swipe would count"),
            e(FeedKind.STARRED, "jules", "example/ink", 3),
            e(FeedKind.STARRED, "jules", "example/kelp", 3),
            e(FeedKind.STARRED, "jules", "you/tidepool", 4),
            e(FeedKind.STARRED, "jules", "example/reef", 4),
            e(FeedKind.STARRED, "jules", "you/kelp-notes", 4),
            e(FeedKind.PUSHED, "coral", "example/ink", 5, target = "main", excerpt = "Tables scroll sideways instead of cutting off", count = 2),
            e(FeedKind.REVIEWED_PULL, "mira", "example/ink", 6, 42, "Render SVG images in markdown", target = "approved", excerpt = "Looks great, thanks!"),
            e(FeedKind.OPENED_ISSUE, "sam", "example/reef", 9, 23, "Add dark theme for code blocks"),
            e(FeedKind.FORKED, "sam", "example/ink", 12, target = "sam/ink"),
            e(FeedKind.COMMENTED_PULL, "coral", "example/kelp", 20, 31, "Crash when opening a large diff", excerpt = "I can reproduce this with any diff over 5,000 lines."),
            e(FeedKind.CREATED_BRANCH, "mira", "example/reef", 26, target = "feature/swipe-haptics"),
            e(FeedKind.CREATED_REPO, "jules", "jules/tentacles", 40, excerpt = "Eight arms, one keyboard."),
            e(FeedKind.ADDED_MEMBER, "coral", "example/ink", 60, target = "mira"),
        )
    }

    fun releases(): List<WatchedRelease> {
        fun r(repo: String, tag: String, name: String, hours: Int, pre: Boolean = false) =
            WatchedRelease(repo, tag, name, pre, ago(hours), "${Hosts.web}/$repo/releases/tag/$tag", "$repo@$tag")
        return listOf(
            r("example/ink", "v2.1.0", "Ink 2.1", 50), r("example/ink", "v2.1.0-rc1", "", 100, pre = true),
            r("example/kelp", "v5.4.0", "", 20), r("example/reef", "1.12.0", "Softer swipes", 190),
        )
    }

    fun releaseNotes(): Map<String, String> = mapOf(
        "example/ink@v2.1.0" to "## Pictures and lists\n\n- SVG images render **everywhere**\n- Task lists look like task lists\n- Tables scroll sideways instead of cutting off\n\n## Fixed\n\n- Footnotes jump back to where they came from\n- `code` in headings keeps its size\n- Long links no longer push the text out of the screen\n- Alerts have their colours in dark mode\n\nThanks to @coral and @drift.",
        "example/kelp@v5.4.0" to "## What's Changed\n\n- Large diffs open without a crash (#31)\n- Faster start on old phones",
        "example/reef@1.12.0" to "A swipe has to be a little longer now before it counts.",
    )

    private val RETRY = """
        suspend fun <T> retry(times: Int = 3, first: Long = 500, block: suspend () -> T): T {
            var wait = first
            repeat(times - 1) {
                try {
                    return block()
                } catch (e: java.io.IOException) {
                    kotlinx.coroutines.delay(wait)
                    wait *= 2
                }
            }
            return block()
        }
    """.trimIndent()

    private val repos = listOf(
        RepoSummary("you/tidepool", "A task list that syncs through plain text files.", "Kotlin", "#A97BFF", 128, 9, updatedAt = ago(5)),
        RepoSummary("you/dotfiles", "Shell, editor and terminal settings.", "Shell", "#89e051", 14, 2, updatedAt = ago(40)),
        RepoSummary("you/kelp-notes", "Notes from the kelp project, with diagrams.", null, null, 3, 0, isPrivate = true, updatedAt = ago(70)),
        RepoSummary("example/ink", "Markdown rendering for Compose.", "Kotlin", "#A97BFF", 2140, 188, updatedAt = ago(2)),
        RepoSummary("you/old-blog", "My blog before 2020.", "HTML", "#e34c26", 1, 0, isArchived = true, updatedAt = ago(9000)),
        RepoSummary("you/coil", "Image loading for Android.", "Kotlin", "#A97BFF", 0, 0, isFork = true, updatedAt = ago(300)),
    )

    fun repos(owner: String?): List<RepoSummary> = if (owner == null || owner == ME) repos
    else repos.filter { !it.isPrivate }.map { it.copy(fullName = "$owner/" + it.fullName.substringAfter('/')) }

    fun card(name: String): RepoSummary? = (repos + starred).firstOrNull { it.fullName == name }

    val starred = listOf(
        RepoSummary("example/reef", "Coral reef simulation in the browser.", "TypeScript", "#3178c6", 5320, 410, updatedAt = ago(12)),
        RepoSummary("example/kelp", "A tiny build tool.", "Rust", "#dea584", 980, 31, updatedAt = ago(30)),
        RepoSummary("example/ink", "Markdown rendering for Compose.", "Kotlin", "#A97BFF", 2140, 188, updatedAt = ago(2)),
    )

    val finds = listOf(Find(RepoSummary("example/lagoon", "Outlines that stay plain text.", "Kotlin", "#A97BFF", 412, 9), "markdown"))

    val people = listOf(
        AccountRef("coral", null, "Coral Reyes"), AccountRef("drift", null, "Drift"), AccountRef("anemone", null, "Ana Nemo"),
        AccountRef("urchin", null), AccountRef("starfish", null, "Star Fish"),
    )

    val orgs = listOf(
        AccountRef("example", null, "Example Org", "We build tools for the sea."),
        AccountRef("reef-labs", null, "Reef Labs", "Research on coral and code."),
    )

    fun me() = Profile(
        login = ME,
        name = "Sam Tide",
        avatarUrl = null,
        bio = "Android developer. Likes small apps, tide pools and good documentation.",
        pronouns = "they/them",
        company = "@example",
        location = "Kiel, Germany",
        websiteUrl = "https://example.com",
        twitter = "samtide",
        hireable = true,
        followers = 214,
        following = 51,
        status = UserStatus("🌊", "Reviewing pull requests this week", busy = false, expiresAt = null),
        isViewer = true,
        organizations = orgs,
        pinned = listOf(
            PinnedItem("you/tidepool", "A task list that syncs through plain text files.", "${Hosts.web}/you/tidepool", "Kotlin", "#A97BFF", 128, false),
            PinnedItem("example/ink", "Markdown rendering for Compose.", "${Hosts.web}/example/ink", "Kotlin", "#A97BFF", 2140, false),
            PinnedItem("retry.kt", "Retry with backoff in 20 lines", "https://gist.github.com/you/aa11bb22cc33dd44ee55", "Kotlin", "#A97BFF", 12, true),
        ),
        popular = repos.take(3),
        repositoryCount = 23,
        createdAt = ago(24 * 365 * 7),
    )

    fun profile(login: String): Profile = when {
        login == ME -> me()
        orgs.any { it.login == login } -> {
            val org = orgs.first { it.login == login }
            Profile(
                login = login, name = org.name, avatarUrl = null, bio = org.description, location = "The ocean",
                websiteUrl = "https://example.org", isOrganization = true,
                pinned = listOf(PinnedItem("$login/ink", "Markdown rendering for Compose.", "${Hosts.web}/$login/ink", "Kotlin", "#A97BFF", 2140, false)),
                popular = repos.filter { !it.isPrivate }.take(4).map { it.copy(fullName = "$login/" + it.fullName.substringAfter('/')) },
                repositoryCount = 42,
            )
        }
        else -> Profile(
            login = login,
            name = people.firstOrNull { it.login == login }?.name ?: login.replaceFirstChar { it.uppercase() },
            avatarUrl = null,
            bio = "Maintainer of example/reef. Writes about reefs and rendering.",
            pronouns = "she/her",
            company = "Reef Labs",
            location = "Lisbon",
            followers = 1820,
            following = 12,
            status = UserStatus("🏝️", "On holiday until Monday", busy = true, expiresAt = ago(-72)),
            viewerCanFollow = true,
            viewerIsFollowing = login == "drift",
            organizations = orgs.take(1),
            popular = starred,
            repositoryCount = 64,
        )
    }

    fun readme(login: String): String? = if (login == ME || login == "coral") """
        ### Hi there :wave:

        <p align="center">
          <a href="https://example.com/compose"><img src="https://img.shields.io/badge/Compose-Expert-4285F4" height="28" alt="Compose"></a>
          <a href="https://example.com/kotlin"><img src="https://img.shields.io/badge/Kotlin-2.5-7F52FF" height="28" alt="Kotlin"></a>
          <a href="https://example.com/mastodon"><img src="https://img.shields.io/badge/Mastodon-Follow-6364FF" height="28" alt="Mastodon"></a>
        </p>

        > [!TIP]
        > I answer issues on Tuesdays and Fridays.

        - :seedling: Working on **tidepool**, see #12 and @drift's fork
        - :speech_balloon: Ask me about Compose and Markdown

        ```mermaid
        graph LR
          A[Idea] --> B{Worth it?}
          B -->|yes| C[Build]
          B -->|no| D[Note it]
          C --> E((Ship))
        ```

        The area of a circle is ${'$'}A = \pi r^2${'$'}.

        ${'$'}${'$'}
        \sum_{k=1}^{n} k = \frac{n(n+1)}{2}
        ${'$'}${'$'}

        <details>
        <summary>Tools I use</summary>

        Android Studio, a terminal and a lot of tea.
        </details>
    """.trimIndent() else null

    private val gists = listOf(
        Gist(
            "aa11bb22cc33dd44ee55", "Retry with backoff in 20 lines", true, ME,
            listOf(GistFile("retry.kt", "Kotlin", 512, RETRY)), ago(400), ago(20), comments = 3,
        ),
        Gist(
            "ff00ee11dd22cc33bb44", "Build log from the failing release", false, ME,
            listOf(GistFile("build.log", "Text", 2048, "> Task :app:lintFdroidDebug FAILED\nLint found 1 error.\n")), ago(30), ago(30),
        ),
        Gist(
            "0a1b2c3d4e5f6a7b8c9d", "Notes on Mermaid", true, "coral",
            listOf(
                GistFile("notes.md", "Markdown", 300, "# Notes\n\n```mermaid\nsequenceDiagram\n  App->>GitHub: GET /user\n  GitHub-->>App: 200 OK\n```\n"),
                GistFile("example.mmd", null, 40, "graph TD\n  A --> B\n"),
            ),
            ago(900), ago(100),
        ),
    )

    val starredGists = setOf("0a1b2c3d4e5f6a7b8c9d")

    fun gists(owner: String?, starred: Boolean): List<Gist> = when {
        starred -> gists.filter { it.id in starredGists }
        owner == null || owner == ME -> gists.filter { it.owner == ME }
        else -> gists.filter { it.owner == owner }.ifEmpty { gists.filter { it.public }.map { it.copy(owner = owner) } }
    }

    fun gist(id: String): Gist? = gists.firstOrNull { it.id == id }

    val followed = setOf("coral", "anemone")
    fun gistComments(id: String) = if (id.isEmpty()) emptyList() else listOf(
        GistComment(1, "hubot", "Handy, thanks! Does this work with `zsh` too?", ago(300)),
        GistComment(2, ME, "Yes, it only needs a POSIX shell.", ago(200)),
    )

    fun revisions(id: String) = listOf(
        GistRevision("3c1d0e9a2b7f", ago(20), 4, 1, ME),
        GistRevision("9a8b7c6d5e4f", ago(400), 20, 0, ME),
    )

    val categories = listOf(
        DiscussionCategory("C1", "Announcements", ":mega:", false),
        DiscussionCategory("C2", "Q&A", ":pray:", true, "q-a"),
        DiscussionCategory("C3", "Ideas", ":bulb:", false),
        DiscussionCategory("C4", "Polls", ":bar_chart:", false),
    )

    val closedDiscussions = setOf(87)
    val pinnedDiscussions = setOf(98, 90)

    fun discussions(repository: String, categoryId: String?): List<DiscussionSummary> {
        val all = listOf(
            DiscussionSummary(repository, 101, "How do I render Mermaid diagrams offline?", "coral", ago(2), 4, 12, true, "Q&A", ":pray:", labels = listOf("mermaid" to "1f6feb", "offline" to "8250df")),
            DiscussionSummary(repository, 98, "Version 2.0 is out", "drift", ago(30), 9, 40, false, "Announcements", ":mega:", gradient = listOf("58A6FF", "BC8CFF")),
            DiscussionSummary(repository, 95, "Idea: dark theme for code blocks", "anemone", ago(60), 2, 7, false, "Ideas", ":bulb:"),
            DiscussionSummary(repository, 90, "Which platform do you use most?", "urchin", ago(200), 15, 3, false, "Polls", ":bar_chart:", gradient = listOf("FF7B72", "F0883E")),
            DiscussionSummary(repository, 87, "Build fails with Gradle 9", "starfish", ago(300), 1, 0, false, "Q&A", ":pray:"),
        )
        val name = categories.firstOrNull { it.id == categoryId }?.name ?: return all
        return all.filter { it.category == name }
    }

    fun discussion(repository: String, number: Int): Discussion {
        val summary = discussions(repository, null).firstOrNull { it.number == number } ?: discussions(repository, null).first()
        val answer = DiscussionComment(
            "DC2", "drift", "Use a fenced block with `mermaid`; Tentako draws flowcharts natively:\n\n```mermaid\ngraph TD\n  A[Markdown] --> B[Diagram]\n```",
            ago(3), isAnswer = summary.answered, upvotes = 8, viewerCanUpvote = true, viewerCanMarkAsAnswer = !summary.answered,
            viewerCanUnmarkAsAnswer = summary.answered, viewerCanReact = true, association = "MEMBER", reactions = Reactions(mapOf(Reaction.HOORAY to 3, Reaction.HEART to 1), setOf(Reaction.HEART)),
            replies = listOf(DiscussionComment("DC3", "coral", "Thanks, that works :tada:", ago(2), viewerCanUpvote = true, viewerCanReact = true)),
        )
        return Discussion(
            id = "D_demo_$number",
            repository = repository,
            number = summary.number,
            title = summary.title,
            body = "I would like to show diagrams in my README without a network connection.\n\n> [!NOTE]\n> This is on Android 15.",
            author = summary.author,
            createdAt = ago(50),
            upvotes = summary.upvotes,
            viewerHasUpvoted = false,
            viewerCanUpvote = true,
            category = summary.category,
            categoryEmoji = summary.categoryEmoji,
            answerable = summary.category == "Q&A",
            answered = summary.answered,
            locked = false, canWrite = true,
            viewerCanReact = true,
            viewerCanUpdate = summary.author == ME, viewerCanClose = summary.author == ME, viewerCanDelete = summary.author == ME,
            reactions = Reactions(mapOf(Reaction.THUMBS_UP to 5, Reaction.EYES to 2)),
            comments = listOf(
                DiscussionComment("DC1", "anemone", "Same question here. Did you find a way?", ago(10), upvotes = 1, viewerCanUpvote = true, viewerCanReact = true, viewerCanMarkAsAnswer = summary.category == "Q&A"),
                answer,
                DiscussionComment(
                    "DC4", ME, "What works so far:\n\n- [x] Flowcharts\n- [ ] Sequence diagrams\n- [ ] Gantt charts", ago(1),
                    viewerCanUpvote = true, viewerCanReact = true, viewerCanUpdate = true, viewerCanDelete = true,
                ),
            ),
            labels = summary.labels,
            poll = if (summary.category == "Polls") Poll("Which platform do you use most?", listOf("Android" to 12, "iOS" to 5, "Web" to 9), 26) else null,
        )
    }

}
