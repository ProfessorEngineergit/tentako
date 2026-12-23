package io.github.professorengineergit.tentako.ui

import androidx.compose.ui.unit.dp
import androidx.compose.ui.Alignment
import androidx.compose.material3.Surface
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Column
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.material3.LocalTextStyle
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.RowScope
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import io.github.professorengineergit.tentako.R

/** empty = not in selection mode. See docs/INTERACTION.md */
@Stable
class Selection(initial: Set<String> = emptySet()) {
    var keys by mutableStateOf(initial)
        private set
    val active get() = keys.isNotEmpty()
    val size get() = keys.size

    operator fun contains(key: String) = key in keys
    fun toggle(key: String) { keys = if (key in keys) keys - key else keys + key }
    fun selectAll(all: Collection<String>) { keys = keys + all }
    fun clear() { keys = emptySet() }

    /** e.g. after a refresh */
    fun retain(present: Set<String>) { if (!present.containsAll(keys)) keys = keys intersect present }

    companion object {
        val Saver = listSaver<Selection, String>({ it.keys.toList() }, { Selection(it.toSet()) })
    }
}

@Composable
fun rememberSelection(): Selection = rememberSaveable(saver = Selection.Saver) { Selection() }

/** copy/share links, one per line; ends the selection */
@Composable
fun LinkActions(selection: Selection, links: () -> List<String>) {
    val context = LocalContext.current
    IconButton(onClick = {
        io.github.professorengineergit.tentako.features.repos.copyText(context, "links", links().joinToString("\n"))
        selection.clear()
    }) { Icon(TentakoIcons.Copy, stringResource(R.string.copy_link)) }
    IconButton(onClick = {
        io.github.professorengineergit.tentako.features.repos.shareText(context, links().joinToString("\n"))
        selection.clear()
    }) { Icon(TentakoIcons.Share, stringResource(R.string.share)) }
}

/** while anything is selected, a tap toggles instead of opening */
@OptIn(ExperimentalFoundationApi::class)
fun Modifier.selectableRow(selection: Selection, key: String, onOpen: () -> Unit): Modifier = composed {
    val haptics = LocalHapticFeedback.current
    combinedClickable(
        onClickLabel = if (selection.active) stringResource(if (key in selection) R.string.select_remove else R.string.select_add) else null,
        onLongClickLabel = stringResource(R.string.select_add),
        onClick = {
            if (selection.active) {
                haptics.performHapticFeedback(HapticFeedbackType.SegmentTick)
                selection.toggle(key)
            } else onOpen()
        },
        onLongClick = {
            haptics.performHapticFeedback(HapticFeedbackType.LongPress)
            selection.toggle(key)
        },
    )
}

/** at the bottom while lines of a diff or a log are picked, within thumb reach */
@Composable
internal fun LinesBar(title: String, hint: String, onCancel: () -> Unit, actions: @Composable RowScope.() -> Unit) {
    Surface(tonalElevation = 3.dp, color = MaterialTheme.colorScheme.primaryContainer) {
        Row(
            // the colour goes on under the gesture area, the buttons don't
            Modifier.fillMaxWidth().windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Bottom + WindowInsetsSides.Horizontal)).padding(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(onClick = onCancel) { Icon(Icons.Filled.Close, stringResource(R.string.select_close)) }
            Column(Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.titleSmall)
                Text(hint, style = MaterialTheme.typography.bodySmall)
            }
            actions()
        }
    }
}

/** Back closes it. [total]: how many the list has, for one that only loaded the first pages */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SelectionBar(selection: Selection, all: () -> Collection<String>, total: Int = 0, actions: @Composable RowScope.() -> Unit) {
    BackHandler(enabled = selection.active) { selection.clear() }
    TopAppBar(
        title = {
            // everything on the phone is picked, but there is more
            val part = selection.size < total && selection.keys.containsAll(all())
            val full = if (part) stringResource(R.string.selected_of, selection.size, total) else pluralStringResource(R.plurals.selected_count, selection.size, selection.size)
            BoxWithConstraints(Modifier.semantics { contentDescription = full }) {
                val style = LocalTextStyle.current
                val measured = rememberTextMeasurer().measure(full, style, maxLines = 1, softWrap = false).size.width
                Text(if (measured <= constraints.maxWidth) full else selection.size.toString(), maxLines = 1, softWrap = false)
            }
        },
        navigationIcon = { IconButton(onClick = { selection.clear() }) { Icon(Icons.Filled.Close, stringResource(R.string.select_close)) } },
        actions = {
            IconButton(onClick = { selection.selectAll(all()) }) { Icon(TentakoIcons.SelectAll, stringResource(R.string.select_all)) }
            actions()
        },
        colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.secondaryContainer),
    )
}
