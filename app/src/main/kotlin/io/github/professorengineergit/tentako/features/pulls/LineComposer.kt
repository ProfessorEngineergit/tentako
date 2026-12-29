@file:OptIn(
    androidx.compose.material3.ExperimentalMaterial3Api::class,
    androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class,
    androidx.compose.foundation.ExperimentalFoundationApi::class,
)

package io.github.professorengineergit.tentako.features.pulls

import androidx.compose.ui.text.style.TextOverflow
import io.github.professorengineergit.tentako.data.plainText
import io.github.professorengineergit.tentako.features.issues.MarkdownField
import io.github.professorengineergit.tentako.features.issues.placed
import io.github.professorengineergit.tentako.ui.rememberConfirm
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material3.AssistChip
import androidx.compose.material3.AssistChipDefaults
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import io.github.professorengineergit.tentako.ui.CodeFont
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.professorengineergit.tentako.R
import io.github.professorengineergit.tentako.data.AppGraph
import io.github.professorengineergit.tentako.ui.LocalStateColors
import kotlinx.coroutines.delay

sealed interface ComposerTarget {
    val draftKey: String

    /** [commitId]: the head these lines were read at, whatever is pushed while typing */
    data class New(val repository: String, val number: Int, val path: String, val anchor: CommentAnchor, val lines: List<DiffLine>, val commitId: String) : ComposerTarget {
        // the text too: after a push the same number can be another line
        override val draftKey get() = "pulls:line:$repository#$number:$path:${anchor.side}${anchor.line}:${anchor.startLine ?: ""}:${lines.joinToString("\n") { it.text }.hashCode()}"
    }

    data class Edit(val draft: DraftComment, val lines: List<DiffLine>) : ComposerTarget {
        override val draftKey get() = "pulls:edit:${draft.id}"
    }

    data class Reply(val repository: String, val number: Int, val thread: ReviewThread) : ComposerTarget {
        override val draftKey get() = replyKey(repository, number, thread.root.id)
    }

    companion object {
        fun replyKey(repository: String, number: Int, root: Long) = "pulls:reply:$repository#$number:$root"
    }
}

/** Saved while typing. New comments join the pending review or go out right away. */
@Composable
fun LineComposer(
    repository: String,
    target: ComposerTarget,
    reviewStarted: Boolean,
    onDismiss: () -> Unit,
    onWeb: () -> Unit,
    onAddToReview: (String) -> Unit,
    onSendNow: (String) -> Unit,
) {
    val drafts = AppGraph.drafts
    var text by rememberSaveable(target.draftKey) {
        mutableStateOf(drafts.get(target.draftKey).ifEmpty { (target as? ComposerTarget.Edit)?.draft?.body.orEmpty() })
    }
    var preview by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(text) {
        delay(300)
        drafts.put(target.draftKey, text)
    }
    val confirm = rememberConfirm()
    fun finish(send: (String) -> Unit) {
        send(text.trim())
        drafts.put(target.draftKey, "")
        onDismiss()
    }
    val lines = when (target) {
        is ComposerTarget.New -> target.lines
        is ComposerTarget.Edit -> target.lines
        is ComposerTarget.Reply -> emptyList()
    }
    val title = when (target) {
        is ComposerTarget.Reply -> stringResource(R.string.pulls_reply_to, target.thread.root.author)
        is ComposerTarget.Edit -> stringResource(R.string.pulls_edit_comment)
        is ComposerTarget.New -> if (target.anchor.isRange) stringResource(R.string.pulls_comment_lines, target.anchor.startLine!!, target.anchor.line)
        else stringResource(R.string.pulls_comment_on_line, target.anchor.line)
    }
    ModalBottomSheet(
        onDismissRequest = {
            drafts.put(target.draftKey, text)
            onDismiss()
        },
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
    ) {
        Column(
            Modifier.fillMaxWidth().weight(1f, fill = false).verticalScroll(rememberScrollState()).padding(horizontal = 20.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(title, style = MaterialTheme.typography.titleMedium)
            if (target is ComposerTarget.New) Hint(target.path)
            if (lines.isNotEmpty()) Excerpt(lines)
            if (target is ComposerTarget.Reply) {
                Surface(shape = RoundedCornerShape(12.dp), color = MaterialTheme.colorScheme.surfaceContainerHigh) {
                    Text(
                        plainText(target.thread.comments.last().body), maxLines = 4, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.fillMaxWidth().padding(10.dp),
                    )
                }
            }
            val field = remember { io.github.professorengineergit.tentako.features.issues.FieldEdit() }
            WritePreview(preview) { preview = it }
            if (preview) {
                MarkdownPreview(text)
            } else {
                MarkdownField(
                    text, { text = it }, stringResource(R.string.comment_placeholder), repository, { drafts.put(target.draftKey, text); onWeb() }, minLines = 4, outside = field,
                    known = (target as? ComposerTarget.Reply)?.thread?.comments.orEmpty().map { it.author }.distinct(),
                )
            }
            val suggestion = Diff.suggestion(lines)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), itemVerticalAlignment = Alignment.CenterVertically) {
                if (suggestion != null && "```suggestion" !in text) AssistChip(
                    onClick = { field.change(text, { text = it }) { it.placed(listOf(suggestion)) }; preview = false },
                    label = { Text(stringResource(R.string.pulls_suggest)) },
                    leadingIcon = { Icon(Icons.Filled.Edit, null, Modifier.size(AssistChipDefaults.IconSize)) },
                )
                io.github.professorengineergit.tentako.ui.SavedRepliesButton(text) { reply -> field.change(text, { text = it }) { it.placed(listOf(reply)) }; preview = false }
                if (text.isNotBlank()) Hint(stringResource(R.string.draft_saved))
            }
            if (target is ComposerTarget.New) Hint(stringResource(R.string.pulls_review_explained))
        }
            // in view on a low screen too. Two long words in some languages, then they stand below each other
            FlowRow(Modifier.fillMaxWidth().padding(horizontal = 20.dp).padding(top = 8.dp, bottom = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End)) {
                when (target) {
                    is ComposerTarget.New -> {
                        OutlinedButton(onClick = { confirm.send { finish(onSendNow) } }, enabled = text.isNotBlank()) { Text(stringResource(R.string.pulls_comment_now)) }
                        Button(onClick = { finish(onAddToReview) }, enabled = text.isNotBlank()) {
                            Text(stringResource(if (reviewStarted) R.string.pulls_add_to_review else R.string.pulls_start_review))
                        }
                    }
                    is ComposerTarget.Edit -> Button(onClick = { finish(onAddToReview) }, enabled = text.isNotBlank()) { Text(stringResource(R.string.pulls_save)) }
                    is ComposerTarget.Reply -> Button(onClick = { confirm.send { finish(onSendNow) } }, enabled = text.isNotBlank()) { Text(stringResource(R.string.pulls_reply)) }
                }
            }
    }
}

/** coloured like the diff */
@Composable
private fun Excerpt(lines: List<DiffLine>) {
    val states = LocalStateColors.current
    Surface(shape = RoundedCornerShape(12.dp), color = MaterialTheme.colorScheme.surfaceContainerHigh) {
        Column(Modifier.fillMaxWidth().heightIn(max = 160.dp).verticalScroll(rememberScrollState()).horizontalScroll(rememberScrollState()).padding(vertical = 6.dp)) {
            lines.takeLast(30).forEach { line ->
                val bg = when (line.kind) {
                    LineKind.ADDED -> states.open.copy(alpha = 0.16f)
                    LineKind.DELETED -> states.closed.copy(alpha = 0.14f)
                    else -> MaterialTheme.colorScheme.surfaceContainerHigh
                }
                val sign = when (line.kind) { LineKind.ADDED -> "+"; LineKind.DELETED -> "−"; else -> " " }
                Text(
                    "$sign ${Diff.shown(line.text, PullsSettings.value.tabWidth)}", softWrap = false,
                    style = TextStyle(fontFamily = CodeFont, fontSize = 12.sp),
                    modifier = Modifier.background(bg).padding(horizontal = 10.dp),
                )
            }
        }
    }
}
