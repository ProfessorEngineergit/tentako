package io.github.professorengineergit.tentako.widget

import io.github.professorengineergit.tentako.core.ItemState
import io.github.professorengineergit.tentako.data.Demo

/** never real GitHub data */
object WidgetDemo {
    private const val HOUR = 3_600_000L
    private fun ago(hours: Int, now: Long) = now - hours * HOUR

    const val LOGIN = "coral"

    fun inbox(now: Long = System.currentTimeMillis()): InboxEntry =
        InboxEntry.of(Demo.notifications(), more = false, fetchedAt = now, stale = false)

    private val bug = RowLabel("bug", "d73a4a")
    private val ui = RowLabel("ui", "a2eeef")
    private val good = RowLabel("good first issue", "7057ff")
    private val deps = RowLabel("dependencies", "0366d6")

    private fun row(kind: RowKind, repo: String, n: Int, title: String, state: ItemState, hours: Int, now: Long, vararg labels: RowLabel, author: String = LOGIN) =
        ListRow(
            kind = kind, repository = repo, title = title, number = n, state = state, author = author,
            updatedAt = ago(hours, now), labels = labels.toList(), comments = n % 6,
            url = "https://github.com/$repo/${if (kind == RowKind.PULL) "pull" else "issues"}/$n",
        )

    fun list(key: String, now: Long = System.currentTimeMillis()): ListEntry {
        val query = WidgetApi.queryOf(key)
        val items = when {
            WidgetApi.typeOf(key) == SearchType.REPOSITORIES -> listOf(
                ListRow(RowKind.REPO, "example/ink", "example/ink", "https://github.com/example/ink", description = "Markdown that looks right everywhere", stars = 1284, language = "Kotlin", updatedAt = ago(2, now), author = "example"),
                ListRow(RowKind.REPO, "example/reef", "example/reef", "https://github.com/example/reef", description = "Gestures and motion for Compose", stars = 642, language = "Kotlin", updatedAt = ago(9, now), author = "example"),
                ListRow(RowKind.REPO, "example/kelp", "example/kelp", "https://github.com/example/kelp", description = "A tiny diff engine", stars = 87, language = "Rust", updatedAt = ago(30, now), author = "example"),
            )
            "review-requested" in query -> listOf(
                row(RowKind.PULL, "example/ink", 42, "Render SVG images in markdown", ItemState.OPEN, 1, now, ui, author = "reefer"),
                row(RowKind.PULL, "example/reef", 61, "Offline banner", ItemState.DRAFT, 20, now, author = "kelpie"),
                row(RowKind.PULL, "example/kelp", 33, "Faster line diff for long files", ItemState.OPEN, 52, now, author = "octo"),
            )
            "author:@me" in query -> listOf(
                row(RowKind.PULL, "example/ink", 57, "Bump coil to 3.7.0", ItemState.OPEN, 4, now, deps),
                row(RowKind.PULL, "example/reef", 64, "Haptics for swipe actions", ItemState.DRAFT, 30, now, ui),
                row(RowKind.PULL, "example/kelp", 12, "Fix typo in README", ItemState.OPEN, 90, now),
            )
            "assignee" in query -> listOf(
                row(RowKind.PULL, "example/reef", 70, "Dark theme for code blocks", ItemState.OPEN, 26, now, ui),
            )
            else -> listOf(
                row(RowKind.ISSUE, "example/reef", 17, "Swipe gestures feel too sensitive", ItemState.OPEN, 3, now, bug, ui, author = "kelpie"),
                row(RowKind.ISSUE, "example/kelp", 31, "Crash when opening a large diff", ItemState.OPEN, 30, now, bug, author = "octo"),
                row(RowKind.ISSUE, "example/ink", 9, "Document the table syntax", ItemState.OPEN, 75, now, good, author = "reefer"),
                row(RowKind.ISSUE, "example/reef", 4, "Support right-to-left text", ItemState.CLOSED, 200, now, ui),
            )
        }
        return ListEntry(total = items.size, items = items, fetchedAt = now, attemptedAt = now)
    }

    /** steady per repo, so several look like a real mix */
    fun run(repository: String, now: Long = System.currentTimeMillis()): RunsEntry {
        val states = listOf(CiState.SUCCESS, CiState.FAILURE, CiState.RUNNING, CiState.SUCCESS, CiState.QUEUED, CiState.CANCELLED)
        val hash = repository.lowercase().hashCode().let { if (it < 0) -it else it }
        val names = listOf("CI", "Build and test", "Release", "Lint", "Deploy docs")
        val run = RunInfo(
            id = 1000L + hash % 9000, name = names[hash % names.size], branch = "main", state = states[hash % states.size],
            number = 100 + hash % 400, event = "push", actor = LOGIN, updatedAt = ago(hash % 30, now),
            url = "https://github.com/$repository/actions",
        )
        return RunsEntry(run, fetchedAt = now, attemptedAt = now)
    }

    val repos = listOf("example/ink", "example/reef", "example/kelp")
}
