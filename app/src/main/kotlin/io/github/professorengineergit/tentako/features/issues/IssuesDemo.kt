package io.github.professorengineergit.tentako.features.issues

import io.github.professorengineergit.tentako.core.Hosts
import io.github.professorengineergit.tentako.core.ItemState

/** demo changes only touch this */
object IssuesDemo {
    const val VIEWER = "coral"
    private const val HOUR = 3_600_000L
    private fun ago(hours: Int) = System.currentTimeMillis() - hours * HOUR

    val people = listOf(
        Change.avatarOf("coral"), Change.avatarOf("drift"), Change.avatarOf("kelp-bot"), Change.avatarOf("tide"),
    )

    val labels = listOf(
        LabelInfo("bug", "d73a4a", "Something isn't working"),
        LabelInfo("enhancement", "a2eeef", "New feature or request"),
        LabelInfo("rendering", "5319e7", "Markdown, images and code"),
        LabelInfo("good first issue", "7057ff", "Good for newcomers"),
        LabelInfo("needs triage", "fbca04"),
        LabelInfo("documentation", "0075ca"),
    )

    val milestones = listOf(
        MilestoneInfo(3, "2.2.0", System.currentTimeMillis() + 14 * 24 * HOUR, description = "Pictures and diagrams without a connection", openIssues = 3, closedIssues = 9),
        MilestoneInfo(4, "3.0.0", openIssues = 5),
    )

    val types = listOf(IssueTypeInfo("Bug", "red"), IssueTypeInfo("Feature", "blue"), IssueTypeInfo("Task", "yellow"))

    private val statuses = listOf(
        IssueStatus("demo-backlog", "Backlog", open = true, plain = true), IssueStatus("demo-todo", "Todo", open = true),
        IssueStatus("demo-progress", "In progress", open = true), IssueStatus("demo-review", "In review", open = true), IssueStatus("demo-done", "Done", open = false),
    )

    fun meta(number: Int) = ThreadMeta(
        nodeId = "demo-$number",
        repositoryId = "demo-repo",
        isPullRequest = number == 42 || number == 57,
        permission = Permission.ADMIN,
        assignees = listOf(people[0]),
        labels = listOf(labels[1], labels[2]),
        milestone = milestones[0],
        type = if (number == 42 || number == 57) null else types[1],
        projects = listOf(ProjectStatus("Roadmap", "In progress", Hosts.web)),
        linked = listOf(LinkedItem("example/ink", 44, "Add SVG decoder", ItemState.OPEN, number != 42)),
        participants = people.take(3),
        participantCount = 3,
        subscription = Subscription.SUBSCRIBED,
        reactions = Reactions(mapOf(Reaction.THUMBS_UP to 5, Reaction.HOORAY to 2, Reaction.EYES to 1), setOf(Reaction.THUMBS_UP)),
        types = types,
        status = if (number == 42 || number == 57) null else statuses[0],
        statuses = if (number == 42 || number == 57) emptyList() else statuses,
        relations = if (number == 42 || number == 57) Relations() else Relations(
            parent = RelatedIssue("demo-p", "example/reef", 9, "Offline mode", ItemState.OPEN),
            subIssues = listOf(
                RelatedIssue("demo-s1", "example/reef", 18, "Decode SVG off the main thread", ItemState.CLOSED),
                RelatedIssue("demo-s2", "example/reef", 19, "Cache decoded images", ItemState.OPEN),
            ),
            subTotal = 2, subCompleted = 1,
            blockedBy = listOf(RelatedIssue("demo-b", "example/ink", 44, "Add SVG decoder", ItemState.OPEN)),
        ),
    )

    fun timeline() = listOf(
        TimelineEvent("labeled", "drift", ago(29), "enhancement", "a2eeef"),
        TimelineEvent("assigned", "drift", ago(29), "coral"),
        TimelineEvent("milestoned", "drift", ago(28), "2.2.0"),
        TimelineEvent("cross-referenced", "tide", ago(20), "example/reef#61", "Draft: offline banner", Hosts.web),
        TimelineEvent("renamed", "coral", ago(12), "Render SVG images in markdown", "SVG images missing"),
        TimelineEvent("commented", "drift", ago(4), "", "Looks good."),
        TimelineEvent("labeled", "coral", ago(2), "rendering", "5319e7"),
    )

    private val titles = listOf(
        "Swipe gestures feel too sensitive", "App crashes when rotating during load", "Support for GitHub Enterprise",
        "Typo on the sign-in screen", "Dark theme for code blocks", "Pull to refresh does nothing offline",
        "Add a widget for assigned issues", "Labels are hard to read in dark mode",
    )

    fun titleOf(number: Int) = titles[number % titles.size]

    // handled triage rows drop out
    private val handled = mutableSetOf<Int>()

    fun apply(change: Change) {
        when (change) {
            is Change.AddLabels, is Change.AddAssignees, is Change.Close, is Change.SetLabels, is Change.SetAssignees -> handled += change.number
            else -> {}
        }
    }

    fun search(filter: IssueFilter, repository: String, page: Int): SearchPage {
        if (page > 1) return SearchPage(titles.size, emptyList())
        val triage = filter.noLabel || filter.noAssignee
        val rows = titles.mapIndexed { i, title ->
            val number = 10 + i * 3
            IssueRow(
                repository = repository, number = number, title = title,
                state = if (i == titles.lastIndex) (if (filter.pulls) ItemState.MERGED else ItemState.CLOSED)
                else if (filter.pulls && i == 1) ItemState.DRAFT else ItemState.OPEN,
                author = people[i % people.size].login,
                labels = if (triage) emptyList() else listOf(labels[i % labels.size]),
                assignees = if (triage || i % 2 == 0) emptyList() else listOf(people[1]),
                milestone = if (i % 3 == 0) "2.2.0" else null,
                comments = (i * 2) % 7,
                createdAt = ago(200 - i * 20),
                updatedAt = ago(i * 5 + 1),
                body = "Steps to reproduce:\n\n1. Open the app\n2. Do the thing\n\nIt should work, but it doesn't.",
                isPullRequest = filter.pulls, locked = i == 4,
            )
        }.filter { !triage || it.number !in handled }
            .filter { filter.text.isBlank() || it.title.contains(filter.text, ignoreCase = true) }
            .filter { filter.state == StateFilter.ALL || (filter.state == StateFilter.CLOSED) == (it.state == ItemState.CLOSED || it.state == ItemState.MERGED) }
            .filter { row -> filter.labels.all { wanted -> row.labels.any { it.name.equals(wanted, ignoreCase = true) } } }
            .filter { filter.milestone == null || it.milestone == filter.milestone }
            .filter { (filter.author ?: VIEWER.takeIf { filter.createdByMe })?.equals(it.author, ignoreCase = true) ?: true }
            .filter { row -> (filter.assignee ?: VIEWER.takeIf { filter.assignedToMe })?.let { a -> row.assignees.any { it.login.equals(a, ignoreCase = true) } } ?: true }
        val sorted = when (filter.sort) {
            IssueSort.OLDEST -> rows.sortedBy { it.createdAt }
            IssueSort.STALE -> rows.sortedBy { it.updatedAt }
            else -> rows
        }
        return SearchPage(sorted.size, sorted)
    }

    fun templates() = Templates(
        listOfNotNull(
            IssueForms.parseForm("bug_report.yml", BUG_FORM),
            IssueForms.parseMarkdown("feature.md", "---\nname: Feature request\nabout: Suggest an idea\nlabels: enhancement\n---\n**What problem does it solve?**\n\n"),
        ),
        TemplateConfig(true, listOf(ContactLink("Questions", "${Hosts.web}/orgs/community/discussions", "Ask the community"))),
    )

    private val BUG_FORM = """
        name: Bug report
        description: Something does not work as it should.
        title: "[Bug]: "
        labels: [bug, needs triage]
        body:
          - type: markdown
            attributes:
              value: Thanks for taking the time to report this!
          - type: textarea
            id: what
            attributes:
              label: What happened?
              placeholder: Tell us what you see
            validations:
              required: true
          - type: dropdown
            id: version
            attributes:
              label: Version
              options: [2.1.0, 2.0.3, Older]
              default: 0
          - type: textarea
            id: logs
            attributes:
              label: Log output
              render: shell
          - type: checkboxes
            id: terms
            attributes:
              label: Before you send
              options:
                - label: I searched for existing issues
                  required: true
    """.trimIndent()
}
