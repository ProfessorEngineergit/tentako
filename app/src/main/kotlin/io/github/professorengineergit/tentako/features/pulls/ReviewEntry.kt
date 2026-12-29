package io.github.professorengineergit.tentako.features.pulls

import io.github.professorengineergit.tentako.features.issues.IssueActions
import io.github.professorengineergit.tentako.data.AppGraph
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.runtime.setValue
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.getValue
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.AlertDialog
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import io.github.professorengineergit.tentako.R
import io.github.professorengineergit.tentako.core.Thread
import io.github.professorengineergit.tentako.features.issues.mayEdit
import io.github.professorengineergit.tentako.features.issues.rememberTextTicks
import io.github.professorengineergit.tentako.features.issues.tickedText
import io.github.professorengineergit.tentako.features.repos.Avatar
import io.github.professorengineergit.tentako.features.repos.profileTap
import io.github.professorengineergit.tentako.ui.MainViewModel
import io.github.professorengineergit.tentako.ui.MarkdownText
import io.github.professorengineergit.tentako.ui.Route
import io.github.professorengineergit.tentako.ui.timeText

/** a submitted review between the comments */
@Composable
fun ReviewEntry(review: ReviewInfo, thread: Thread, main: MainViewModel) {
    val text = when (review.state) {
        ReviewState.APPROVED -> R.string.pulls_entry_approved
        ReviewState.CHANGES_REQUESTED -> R.string.pulls_entry_changes
        ReviewState.DISMISSED -> R.string.pulls_entry_dismissed
        else -> R.string.pulls_entry_reviewed
    }
    Column(Modifier.padding(horizontal = 20.dp, vertical = 14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(reviewIcon(review.state), null, tint = reviewColor(review.state), modifier = Modifier.size(18.dp))
            Row(
                Modifier.padding(start = 8.dp).weight(1f, fill = false).clip(RoundedCornerShape(12.dp)).profileTap(review.author, true, IssueActions.mentionIn(thread)).padding(2.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Avatar(review.author, null, 20.dp)
                Text(
                    stringResource(text, review.author), style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.padding(start = 6.dp),
                )
            }
            review.submittedAt?.let { Text(" · " + timeText(it), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1) }
        }
        if (review.body.isNotBlank()) ReviewText(thread.repository, thread.number, review.nodeId, review.author, review.body, comment = false)
        val model = pullModel(thread.repository, thread.number)
        val state by model.state.collectAsStateWithLifecycle()
        val counts = review.state == ReviewState.APPROVED || review.state == ReviewState.CHANGES_REQUESTED
        val dismiss = counts && state.canPush && state.shown?.open == true && !AppGraph.session.guest
        var asking by rememberSaveable { mutableStateOf(false) }
        FlowRow(itemVerticalAlignment = Alignment.CenterVertically) {
            if (review.state != ReviewState.APPROVED) TextButton(onClick = {
                main.navigate(Route.Screen(PullsFeature.id, PullsPath.Files(thread.repository, thread.number).parts()))
            }) { Text(stringResource(R.string.pulls_open_files)) }
            if (dismiss) TextButton(onClick = { asking = true }, enabled = !state.dismissing(review)) {
                Text(stringResource(if (state.dismissing(review)) R.string.pending_sending else R.string.pulls_dismiss_review))
            }
        }
        if (asking) DismissDialog(review, onDismiss = { asking = false }) { reason -> asking = false; model.dismissReview(review, reason) }
    }
}

/** the text of a review or of a comment in it, with boxes to tap */
@Composable
internal fun ReviewText(repository: String, number: Int, node: String, author: String, loaded: String, comment: Boolean, modifier: Modifier = Modifier) {
    val text = tickedText(node, loaded)
    val send = remember(repository, number, node, comment) {
        { body: String, _: String? ->
            if (!AppGraph.session.demo) {
                val edit = if (comment) PullsQueries.editReviewComment(node, body) else PullsQueries.editReview(node, body)
                PullsOutbox.mutation(Change.EDIT_TEXT, "$repository#$number", edit, R.string.issues_snack_comment_saved)
            }
        }
    }
    MarkdownText(text, modifier, ticks = rememberTextTicks(node, text, mayEdit(repository, number, author), send))
}

@Composable
private fun DismissDialog(review: ReviewInfo, onDismiss: () -> Unit, onSend: (String) -> Unit) {
    val key = PullsOutbox.dismissKey(review.id)
    var reason by rememberSaveable { mutableStateOf(AppGraph.drafts.get(key)) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.pulls_dismiss_review)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(stringResource(R.string.pulls_dismiss_review_text, review.author))
                OutlinedTextField(
                    reason, { reason = it; AppGraph.drafts.put(key, it) }, label = { Text(stringResource(R.string.pulls_dismiss_review_reason)) },
                    maxLines = 5, shape = RoundedCornerShape(16.dp), modifier = Modifier.fillMaxWidth(),
                )
            }
        },
        confirmButton = {
            TextButton(enabled = reason.isNotBlank(), onClick = { AppGraph.drafts.put(key, ""); onSend(reason.trim()) }) { Text(stringResource(R.string.pulls_dismiss_review)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
}
