package io.github.professorengineergit.tentako.features.issues

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import io.github.professorengineergit.tentako.R
import io.github.professorengineergit.tentako.core.Comment
import io.github.professorengineergit.tentako.core.GitHubLinks
import io.github.professorengineergit.tentako.core.ItemState
import io.github.professorengineergit.tentako.core.Thread
import io.github.professorengineergit.tentako.data.AppGraph
import io.github.professorengineergit.tentako.features.Action
import io.github.professorengineergit.tentako.features.Feature
import io.github.professorengineergit.tentako.ui.ComingSoon
import io.github.professorengineergit.tentako.ui.MainViewModel
import io.github.professorengineergit.tentako.ui.Route

/**
 * Routes:
 * - `[]` recent repos
 * - `["settings"]`
 * - `["owner/repo", "issues", query?]` (pull requests with `is:pr`), `["owner/repo", "triage"]`
 * - `["owner/repo", "labels"]`, `["owner/repo", "milestones", "<n>"?]`
 * - `["owner/repo", "new", "template=x.yml", "title=..."]`
 * - `["owner/repo", "<n>", "timeline" | "edit"]`
 * - `["owner/repo", "<n>", "comment", "<id>", mode?]` mode: edit, delete, hide
 * - `["owner/repo", "<n>", "manage", mode]` lock, transfer, duplicate, unduplicate, delete
 */
object IssuesFeature : Feature {
    override val id = "issues"

    fun screen(vararg path: String) = Route.Screen(id, path.toList())

    @Composable
    override fun Screen(path: List<String>, main: MainViewModel) {
        if (path.isEmpty()) return IssuesHub(main)
        if (path == listOf("settings")) return IssuesSettingsScreen(main)
        if (path == listOf("report")) return ReportScreen(main)
        val repository = path[0]
        if (!GitHubLinks.isRepository(repository) || path.size < 2) return ComingSoon(main)
        when (path[1]) {
            "issues" -> IssueListScreen(repository, path.getOrNull(2), main)
            "triage" -> TriageScreen(repository, main)
            "labels" -> LabelsScreen(repository, main)
            "milestones" -> path.getOrNull(2)?.toIntOrNull()?.let { MilestoneIssues(repository, it, main) } ?: MilestonesScreen(repository, main)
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

    @Composable
    override fun CommentFooter(thread: Thread, comment: Comment, main: MainViewModel) {
        if (comment.id == 0L) return
        val state by remember(thread.repository, thread.number) { IssuesStore.meta(thread.repository, thread.number) }.collectAsState(IssuesStore.MetaState())
        val meta = state.loaded?.value ?: return
        val extra = meta.comments[comment.id] ?: return
        ReactionBar(extra.reactions, enabled = !meta.locked || meta.permission.canWrite) { r, add ->
            IssuesStore.change(
                Change.React(thread.repository, thread.number, extra.nodeId, comment.id, r, add),
                if (add) R.string.issues_snack_reacted else R.string.issues_snack_unreacted, undo = false,
            )
        }
    }

    @Composable
    override fun CommentBody(thread: Thread, comment: Comment, body: @Composable () -> Unit): Boolean {
        val state by remember(thread.repository, thread.number) { IssuesStore.meta(thread.repository, thread.number) }.collectAsState(IssuesStore.MetaState())
        val extra = state.loaded?.value?.comments?.get(comment.id)
        if (extra?.minimized != true) return false
        var open by rememberSaveable(comment.id) { mutableStateOf(false) }
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(
                stringResource(R.string.issues_hidden_as, hideReasonText(extra.minimizedReason)),
                style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            TextButton(onClick = { open = !open }) { Text(stringResource(if (open) R.string.issues_hide_again else R.string.issues_show_hidden)) }
            if (open) body()
        }
        return true
    }

    @Composable
    override fun commentBlock(thread: Thread): String? {
        val state by remember(thread.repository, thread.number) { IssuesStore.meta(thread.repository, thread.number) }.collectAsState(IssuesStore.MetaState())
        val meta = state.loaded?.value
        val locked = meta?.locked ?: thread.locked
        val canWrite = (meta?.permission ?: IssuesStore.knownPermission(thread.repository)).canWrite
        return if (locked && !canWrite) stringResource(R.string.issues_locked_notice) else null
    }

    override fun threadActions(thread: Thread): List<Action> {
        val repo = thread.repository
        val n = thread.number.toString()
        val meta = IssuesStore.currentMeta(repo, thread.number)
        val permission = meta?.permission ?: IssuesStore.knownPermission(repo)
        val issue = !thread.isPullRequest
        return buildList {
            if (mayEdit(thread)) add(Action(R.string.issues_edit_thread) { it.navigate(screen(repo, n, "edit")) })
            // otherwise it is the last row of the recent events
            if (!IssuesSettings.value.recentEvents || AppGraph.session.guest) add(Action(R.string.issues_timeline) { it.navigate(screen(repo, n, "timeline")) })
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
                if (thread.state == ItemState.NOT_PLANNED) add(Action(R.string.issues_unmark_duplicate) { it.navigate(screen(repo, n, "manage", "unduplicate")) })
            }
            if (issue && permission == Permission.ADMIN) add(Action(R.string.issues_delete_issue, danger = true) { it.navigate(screen(repo, n, "manage", "delete")) })
        }
    }

    private fun mayEdit(thread: Thread): Boolean {
        if (AppGraph.session.guest) return false
        val permission = IssuesStore.currentMeta(thread.repository, thread.number)?.permission ?: IssuesStore.knownPermission(thread.repository)
        return permission.canWrite || thread.author == IssuesStore.viewer.value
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
        if (AppGraph.session.guest) return listOf(
            Action(R.string.issues_copy_text) { copyText(comment.written) },
            Action(R.string.copy_link) { copyText(link, "link") },
        )
        if (comment.id == 0L && comment.url == thread.webUrl) return buildList {
            if (mayEdit(thread)) add(Action(R.string.issues_edit_thread) { it.navigate(screen(repo, n, "edit")) })
            if (comment.body.isBlank()) return@buildList
            add(Action(R.string.issues_quote_reply) { IssueActions.quote(repo, thread.number, comment.body, comment.written) })
            add(Action(R.string.issues_copy_text) { copyText(comment.written) })
            add(Action(R.string.copy_link) { copyText(link, "link") })
        }
        return buildList {
            add(Action(R.string.issues_react) { it.navigate(screen(repo, n, "comment", ref)) })
            add(Action(R.string.issues_quote_reply) { IssueActions.quote(repo, thread.number, comment.body, comment.written) })
            add(Action(R.string.issues_copy_text) { copyText(comment.written) })
            add(Action(R.string.copy_link) { copyText(link, "link") })
            if (own) {
                add(Action(R.string.issues_edit) { it.navigate(screen(repo, n, "comment", ref, "edit")) })
                add(Action(R.string.issues_delete, danger = true) { it.navigate(screen(repo, n, "comment", ref, "delete")) })
            }
            if (canHide && comment.id != 0L) {
                val hidden = meta?.comments?.get(comment.id)?.minimized == true
                add(Action(if (hidden) R.string.issues_unhide else R.string.issues_hide) { it.navigate(screen(repo, n, "comment", ref, if (hidden) "" else "hide")) })
            }
            if (!own && comment.id != 0L) add(Action(R.string.issues_report) { it.webLink = IssueActions.reportUrl(link, comment.author) })
        }
    }
}
