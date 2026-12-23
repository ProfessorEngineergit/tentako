package io.github.professorengineergit.tentako.features.issues

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import io.github.professorengineergit.tentako.R
import io.github.professorengineergit.tentako.data.AppGraph
import io.github.professorengineergit.tentako.ui.Snack
import io.github.professorengineergit.tentako.ui.Snacks
import kotlinx.coroutines.delay

/**
 * [returned] comes back into a box that may hold newer words by now. Nothing is dropped, nothing is
 * there twice. The older text goes first, like it was written.
 */
fun mergeDraft(existing: String, returned: String): String {
    val old = returned.trim()
    val new = existing.trim()
    return when {
        new.isEmpty() -> returned
        old.isEmpty() || new == old || "\n\n$new\n\n".contains("\n\n$old\n\n") -> existing
        else -> old + "\n\n" + existing.trimStart()
    }
}

/** the text is a draft again before the outbox lets go of it. false = too late, already on its way */
internal fun takeBack(key: String, returned: String, cancel: () -> Boolean): Boolean {
    val drafts = AppGraph.drafts
    val before = drafts.get(key)
    drafts.put(key, mergeDraft(before, returned))
    if (cancel()) return true
    drafts.put(key, before)
    return false
}

internal object EditDrafts {
    fun title(repository: String, number: Int) = "issues:edit:$repository#$number:title"
    fun body(repository: String, number: Int) = "issues:edit:$repository#$number:body"
    fun comment(id: Long) = "issues:edit-comment:$id"
}

internal fun draftDiscarded(onUndo: () -> Unit) = Snacks.show(Snack(R.string.issues_draft_discarded, action = R.string.undo) { onUndo() })

/** saves a moment after typing, and at once when leaving or going to the background. [save] decides what is worth keeping */
@Composable
internal fun KeepDraft(text: Any?, save: () -> Unit) {
    val action by rememberUpdatedState(save)
    LaunchedEffect(text) {
        delay(300)
        action()
    }
    LifecycleEventEffect(Lifecycle.Event.ON_STOP) { action() }
    DisposableEffect(Unit) { onDispose { action() } }
}
