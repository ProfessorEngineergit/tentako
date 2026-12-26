package io.github.professorengineergit.tentako.data

import io.github.professorengineergit.tentako.core.Hosts
import io.github.professorengineergit.tentako.core.Comment
import io.github.professorengineergit.tentako.core.ContributionCalendar
import io.github.professorengineergit.tentako.core.ContributionDay
import io.github.professorengineergit.tentako.core.ItemState
import io.github.professorengineergit.tentako.core.Label
import io.github.professorengineergit.tentako.core.Notification
import io.github.professorengineergit.tentako.core.Reason
import io.github.professorengineergit.tentako.core.SubjectKind
import io.github.professorengineergit.tentako.core.Thread
import io.github.professorengineergit.tentako.core.WorkItem
import java.time.LocalDate
import kotlin.random.Random

// fake data for trying the app without an account, never hits GitHub
object Demo {
    private const val HOUR = 3_600_000L
    private fun ago(hours: Int) = System.currentTimeMillis() - hours * HOUR

    private fun item(id: Int, repo: String, title: String, kind: SubjectKind, reason: Reason, hours: Int, unread: Boolean = true) =
        Notification(
            id.toString(), repo, title, kind, reason, unread, ago(hours),
            if (kind == SubjectKind.ISSUE || kind == SubjectKind.PULL_REQUEST) id else null,
            "${Hosts.web}/$repo",
        )

    fun notifications() = listOf(
        item(42, "example/ink", "Render SVG images in markdown", SubjectKind.PULL_REQUEST, Reason.REVIEW_REQUESTED, 1),
        item(17, "example/reef", "Swipe gestures feel too sensitive", SubjectKind.ISSUE, Reason.MENTION, 3),
        item(8, "example/ink", "CI workflow run failed for main branch", SubjectKind.CHECK_SUITE, Reason.CI, 5),
        item(23, "example/reef", "Add dark theme for code blocks", SubjectKind.ISSUE, Reason.ASSIGN, 26),
        item(31, "example/kelp", "Crash when opening a large diff", SubjectKind.ISSUE, Reason.SUBSCRIBED, 30),
        item(57, "example/ink", "Bump coil to 3.7.0", SubjectKind.PULL_REQUEST, Reason.AUTHOR, 40, unread = false),
        item(5, "example/kelp", "Version 2.1.0", SubjectKind.RELEASE, Reason.SUBSCRIBED, 50, unread = false),
    )

    fun thread(repository: String, number: Int, title: String?) = Thread(
        repository = repository,
        number = number,
        title = title ?: "Render SVG images in markdown",
        state = if (number == 42) ItemState.OPEN else ItemState.OPEN,
        isPullRequest = number == 42 || number == 57,
        author = "coral",
        body = BODY,
        createdAt = ago(30),
        labels = listOf(Label("enhancement", "a2eeef"), Label("rendering", "5319e7")),
        comments = listOf(
            Comment("drift", "Looks good. Can you add a test for **wide** images?", ago(4)),
            Comment("coral", "Done:\n\n```kotlin\nassertEquals(320, image.width)\n```", ago(1)),
        ),
        webUrl = "${Hosts.web}/$repository",
    )

    fun work(query: String): List<WorkItem> {
        fun w(n: Int, repo: String, title: String, state: ItemState, pr: Boolean, hours: Int) =
            WorkItem(repo, n, title, state, pr, "coral", ago(hours), n % 5, "${Hosts.web}/$repo")
        return when {
            "involves" in query -> (listOf("review-requested", "author", "assignee", "mentions").flatMap(::work) +
                WorkItem("example/reef", 64, "Bump okio to 3.18.0", ItemState.OPEN, true, "dependabot[bot]", ago(5), 0, "${Hosts.web}/example/reef", bot = true))
                .filter { it.isPullRequest || "is:pr" !in query }.sortedByDescending { it.updatedAt }
            "review-requested" in query -> listOf(
                w(42, "example/ink", "Render SVG images in markdown", ItemState.OPEN, true, 1),
                w(61, "example/reef", "Draft: offline banner", ItemState.DRAFT, true, 20),
            )
            "is:issue" in query && "author" in query -> listOf(
                w(31, "example/ink", "Tables lose their last column", ItemState.OPEN, false, 6),
                w(9, "example/kelp", "Crash on empty README", ItemState.CLOSED, false, 70),
            )
            "author" in query -> listOf(
                w(57, "example/ink", "Bump coil to 3.7.0", ItemState.OPEN, true, 40),
                w(12, "example/kelp", "Fix typo in README", ItemState.MERGED, true, 90),
            )
            "assignee" in query -> listOf(w(23, "example/reef", "Add dark theme for code blocks", ItemState.OPEN, false, 26))
            else -> listOf(w(17, "example/reef", "Swipe gestures feel too sensitive", ItemState.OPEN, false, 3))
        }
    }

    fun contributions(login: String?): ContributionCalendar {
        val random = Random((login ?: "demo").hashCode())
        var day = LocalDate.now().minusWeeks(52).let { it.minusDays((it.dayOfWeek.value % 7).toLong()) }
        val weeks = List(53) {
            List(7) {
                val count = if (random.nextInt(10) < 3) 0 else random.nextInt(1, 14)
                ContributionDay(day.toString(), count, if (count == 0) 0 else 1 + (count - 1) / 4).also { day = day.plusDays(1) }
            }
        }
        return ContributionCalendar(login ?: "demo", weeks.sumOf { w -> w.sumOf { it.count } }, weeks)
    }

    private val BODY = """
        ## What changes
        SVG images now show up right inside descriptions and comments.

        ![SVG badge](https://img.shields.io/badge/SVG-renders-brightgreen)

        - [x] badges
        - [x] diagrams exported as SVG
        - [ ] animated SVG

        | Format | Before | After |
        |---|---|---|
        | PNG | yes | yes |
        | SVG | no | yes |
    """.trimIndent()
}
