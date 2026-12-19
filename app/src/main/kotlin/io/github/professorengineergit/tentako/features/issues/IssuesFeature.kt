package io.github.professorengineergit.tentako.features.issues

import androidx.compose.runtime.Composable
import io.github.professorengineergit.tentako.R
import io.github.professorengineergit.tentako.core.Comment
import io.github.professorengineergit.tentako.core.GitHubLinks
import io.github.professorengineergit.tentako.core.ItemState
import io.github.professorengineergit.tentako.core.Thread
import io.github.professorengineergit.tentako.features.Action
import io.github.professorengineergit.tentako.features.Feature
import io.github.professorengineergit.tentako.ui.ComingSoon
import io.github.professorengineergit.tentako.ui.MainViewModel
import io.github.professorengineergit.tentako.ui.Route

/**
 * Routes:
 * - `[]` recent repos
 * - `["settings"]`
 * - `["owner/repo", "issues", query?]`, `["owner/repo", "triage"]`
 * - `["owner/repo", "new", "template=x.yml", "title=..."]`
 * - `["owner/repo", "<n>", "timeline" | "edit"]`
 * - `["owner/repo", "<n>", "comment", "<id>", mode?]` mode: edit, delete, hide
 * - `["owner/repo", "<n>", "manage", mode]` lock, transfer, duplicate, unduplicate, delete, reply
 */
object IssuesFeature : Feature {
    override val id = "issues"

    fun screen(vararg path: String) = Route.Screen(id, path.toList())

    @Composable
    override fun Screen(path: List<String>, main: MainViewModel) {
        if (path.isEmpty()) return IssuesHub(main)
        if (path == listOf("settings")) return IssuesSettingsScreen(main)
        val repository = path[0]
        if (!GitHubLinks.isRepository(repository) || path.size < 2) return ComingSoon(main)
        when (path[1]) {
            "issues" -> IssueListScreen(repository, path.getOrNull(2), main)
            "triage" -> TriageScreen(repository, main)
            "new" -> NewIssueScreen(repository, IssueLinks.newIssueParams(path), main)
            else -> {
                val number = path[1].toIntOrNull() ?: return ComingSoon(main)
                when (path.getOrNull(2)) {
                    "timeline" -> TimelineScreen(repository, number, main)
                    "edit" -> EditThreadScreen(repository, number, main)
                    "comment" -> CommentScreen(repository, number, path.getOrNull(3).orEmpty(), path.getOrNull(4), main)
                    "manage" -> ManageScreen(repository, number, path.getOrNull(3).orEmpty(), main)
                    else -> ComingSoon(main)
                }
            }
        }
    }

    override fun route(parts: List<String>, query: Map<String, String>): List<String>? = IssueLinks.route(parts, query)

    @Composable
    override fun ThreadSection(thread: Thread, main: MainViewModel) = ThreadDetails(thread, main)

    override fun threadActions(thread: Thread): List<Action> {
        val repo = thread.repository
        val n = thread.number.toString()
        val meta = IssuesStore.currentMeta(repo, thread.number)
        val permission = meta?.permission ?: IssuesStore.knownPermission(repo)
        val viewer = IssuesStore.viewer.value
        val issue = !thread.isPullRequest
        return buildList {
            if (permission.canWrite || thread.author == viewer) add(Action(R.string.issues_edit_thread) { it.navigate(screen(repo, n, "edit")) })
            add(Action(R.string.issues_insert_reply) { it.navigate(screen(repo, n, "manage", "reply")) })
            add(Action(R.string.issues_timeline) { it.navigate(screen(repo, n, "timeline")) })
            if (meta != null) {
                val subscribed = meta.subscription == Subscription.SUBSCRIBED
                add(Action(if (subscribed) R.string.issues_unsubscribe else R.string.issues_subscribe) {
                    IssuesStore.change(
                        Change.Subscribe(repo, thread.number, meta.nodeId, !subscribed),
                        if (subscribed) R.string.issues_snack_unsubscribed else R.string.issues_snack_subscribed,
                    )
                })
            }
            if (permission.canTriage && meta != null) {
                if (meta.locked) add(Action(R.string.issues_unlock) { IssuesStore.change(Change.Unlock(repo, thread.number), R.string.issues_snack_unlocked) })
                else add(Action(R.string.issues_lock) { it.navigate(screen(repo, n, "manage", "lock")) })
            }
            if (issue && permission.canWrite && meta != null) {
                add(Action(if (meta.pinned) R.string.issues_unpin else R.string.issues_pin) {
                    IssuesStore.change(Change.Pin(repo, thread.number, meta.nodeId, !meta.pinned), if (meta.pinned) R.string.issues_snack_unpinned else R.string.issues_snack_pinned)
                })
                add(Action(R.string.issues_transfer) { it.navigate(screen(repo, n, "manage", "transfer")) })
            }
            if (issue && permission.canTriage) {
                if (thread.state == ItemState.OPEN) add(Action(R.string.issues_close_duplicate) { it.navigate(screen(repo, n, "manage", "duplicate")) })
                add(Action(R.string.issues_unmark_duplicate) { it.navigate(screen(repo, n, "manage", "unduplicate")) })
            }
            if (issue && permission == Permission.ADMIN) add(Action(R.string.issues_delete_issue) { it.navigate(screen(repo, n, "manage", "delete")) })
        }
    }

    override fun commentActions(thread: Thread, comment: Comment): List<Action> {
        IssuesStore.loadViewer()
        val repo = thread.repository
        val n = thread.number.toString()
        val ref = if (comment.id != 0L) comment.id.toString() else "i" + thread.comments.indexOf(comment)
        val own = comment.author == IssuesStore.viewer.value
        val meta = IssuesStore.currentMeta(repo, thread.number)
        val canHide = meta?.comments?.get(comment.id)?.canMinimize ?: (meta?.permission ?: IssuesStore.knownPermission(repo)).canTriage
        val link = if (comment.id != 0L) IssueActions.commentUrl(thread.webUrl, comment.id) else thread.webUrl
        return buildList {
            add(Action(R.string.issues_react) { it.navigate(screen(repo, n, "comment", ref)) })
            add(Action(R.string.issues_quote_reply) { IssueActions.quote(repo, thread.number, comment.body) })
            add(Action(R.string.issues_copy_text) { copyText(comment.body) })
            add(Action(R.string.copy_link) { copyText(link, "link") })
            if (own) {
                add(Action(R.string.issues_edit) { it.navigate(screen(repo, n, "comment", ref, "edit")) })
                add(Action(R.string.issues_delete) { it.navigate(screen(repo, n, "comment", ref, "delete")) })
            }
            if (canHide && comment.id != 0L) {
                val hidden = meta?.comments?.get(comment.id)?.minimized == true
                add(Action(if (hidden) R.string.issues_unhide else R.string.issues_hide) { it.navigate(screen(repo, n, "comment", ref, if (hidden) "" else "hide")) })
            }
            if (!own && comment.id != 0L) add(Action(R.string.issues_report) { it.webLink = IssueActions.reportUrl(link, comment.author) })
        }
    }
}
