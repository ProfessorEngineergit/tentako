package io.github.professorengineergit.tentako.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.LocalViewModelStoreOwner
import androidx.lifecycle.viewmodel.compose.viewModel
import io.github.professorengineergit.tentako.core.Notification
import io.github.professorengineergit.tentako.data.AppGraph
import io.github.professorengineergit.tentako.features.pulls.LocalSharedOwner

/** [seenAt]: how new the page is, in GitHub's time. What came after it was not read yet */
internal fun isReadBy(entry: Notification, seenAt: Long, answered: Boolean, openMarksRead: Boolean): Boolean =
    entry.unread && entry.updatedAt <= seenAt && (openMarksRead || answered)

/** something happened there after the page was loaded */
internal fun isBehind(entry: Notification, seenAt: Long): Boolean = entry.unread && entry.updatedAt > seenAt

/**
 * What is on screen is read in the inbox too, also when a link, a search or a list led here.
 * An answer counts as read whatever the setting says. [discussion]: its title, the inbox knows no number for those.
 * The other way round, when the inbox hears of something newer the page gets it with [reload]
 */
@Composable
fun MarksRead(repository: String, number: Int, loadedAt: Long?, answered: Boolean = false, discussion: String? = null, reload: () -> Unit = {}) {
    val inbox: InboxViewModel = viewModel(LocalSharedOwner.current ?: checkNotNull(LocalViewModelStoreOwner.current)) { InboxViewModel() }
    val state by inbox.state.collectAsStateWithLifecycle()
    val entry = if (discussion == null) state.entryOf(repository, number) else state.discussionOf(repository, number, discussion)
    val opens = LocalSettings.current.openMarksRead
    // the answer leaves the outbox before the page is loaded again
    var hasAnswered by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(answered) { if (answered) hasAnswered = true }
    LaunchedEffect(entry, loadedAt, hasAnswered, opens) {
        if (entry != null && loadedAt != null && isReadBy(entry, loadedAt + AppGraph.limits.ahead, hasAnswered, opens)) inbox.read(entry)
    }
    LaunchedEffect(entry?.updatedAt, loadedAt) {
        if (entry != null && loadedAt != null && isBehind(entry, loadedAt + AppGraph.limits.ahead)) reload()
    }
}
