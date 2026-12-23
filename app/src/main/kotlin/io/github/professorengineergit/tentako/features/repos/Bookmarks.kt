package io.github.professorengineergit.tentako.features.repos

import io.github.professorengineergit.tentako.ui.listEnd
import io.github.professorengineergit.tentako.ui.underBars
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Clear
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.professorengineergit.tentako.R
import io.github.professorengineergit.tentako.ui.EmptyState
import io.github.professorengineergit.tentako.ui.MainViewModel
import io.github.professorengineergit.tentako.ui.ScreenScaffold
import io.github.professorengineergit.tentako.ui.Snack
import io.github.professorengineergit.tentako.ui.Snacks
import kotlinx.coroutines.flow.StateFlow
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

@Serializable
data class CodeBookmark(val repo: String, val ref: String, val path: String, val folder: Boolean) {
    val name: String get() = path.substringAfterLast('/')
    fun same(other: CodeBookmark) = repo == other.repo && ref == other.ref && path == other.path
    fun route() = RepoPaths.code(repo, if (folder) CodeKind.TREE else CodeKind.BLOB, ref, path)
}

/** files and folders to get back to, on this device only */
object CodeBookmarks {
    private val json = Json { ignoreUnknownKeys = true }
    private val store = PerAccount("repos_bookmarks", setOf("items"), { get -> decode(get("items")) }) { mapOf("items" to encode(it)) }
    /** newest first */
    val state: StateFlow<List<CodeBookmark>> get() = store.state

    // one path once, a file could be stored as a folder too
    fun decode(text: String?): List<CodeBookmark> =
        text?.let { runCatching { json.decodeFromString<List<CodeBookmark>>(it) }.getOrNull() }.orEmpty().distinctBy { Triple(it.repo, it.ref, it.path) }

    /** [at] = its old place when it comes back */
    fun toggled(items: List<CodeBookmark>, item: CodeBookmark, at: Int = 0): List<CodeBookmark> =
        if (items.any { it.same(item) }) items.filterNot { it.same(item) } else items.toMutableList().apply { add(at.coerceIn(0, size), item) }

    fun encode(items: List<CodeBookmark>): String = json.encodeToString(items)

    fun toggleWithSnack(item: CodeBookmark) {
        val at = state.value.indexOfFirst { it.same(item) }
        val old = state.value.getOrNull(at) ?: item
        store.update { toggled(it, item) }
        Snacks.show(Snack(if (at >= 0) R.string.repos_bookmark_removed else R.string.repos_bookmark_saved, listOf(item.name), R.string.undo) {
            // only this one, others may have changed since
            store.update { now -> if (now.any { it.same(item) } != (at >= 0)) toggled(now, old, at) else now }
        })
    }

    fun renamed(old: String, new: String) = store.updateAll { items ->
        if (old == new || items.none { it.repo == old }) items
        else items.map { if (it.repo == old) it.copy(repo = new) else it }.distinctBy { Triple(it.repo, it.ref, it.path) }
    }

    fun clear() = store.update { emptyList() }
}

@Composable
fun BookmarksScreen(main: MainViewModel) {
    val items by CodeBookmarks.state.collectAsStateWithLifecycle()
    ScreenScaffold(stringResource(R.string.repos_bookmarks), main) { padding ->
        if (items.isEmpty()) {
            Column(Modifier.fillMaxSize().underBars(padding)) {
                EmptyState(RepoIcons.Bookmark, stringResource(R.string.repos_bookmarks_empty), stringResource(R.string.repos_bookmarks_empty_text))
            }
            return@ScreenScaffold
        }
        LazyColumn(Modifier.fillMaxSize().underBars(padding), contentPadding = listEnd(), horizontalAlignment = Alignment.CenterHorizontally) {
            itemsIndexed(items, key = { _, it -> "${it.repo}:${it.ref}:${it.path}" }) { i, item ->
                Listed(i, items.size) { BookmarkRow(item, main, onRemove = { CodeBookmarks.toggleWithSnack(item) }) }
            }
        }
    }
}

@Composable
fun BookmarkRow(item: CodeBookmark, main: MainViewModel, onRemove: (() -> Unit)? = null) {
    Row(
        Modifier.fillMaxWidth().combinedClickable(onLongClick = { CodeBookmarks.toggleWithSnack(item) }, onLongClickLabel = stringResource(R.string.repos_bookmark_remove)) { main.repos(item.route()) }
            .padding(start = 20.dp, end = if (onRemove == null) 20.dp else 8.dp, top = 10.dp, bottom = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            if (item.folder) RepoIcons.Folder else RepoIcons.File, stringResource(if (item.folder) R.string.repos_folder else R.string.repos_file), Modifier.size(20.dp),
            tint = if (item.folder) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.width(16.dp))
        Column(Modifier.weight(1f)) {
            Text(item.name, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text("${item.repo} · ${shownRef(item.ref)}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if ('/' in item.path) Text(
                item.path.substringBeforeLast('/'), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1, overflow = TextOverflow.StartEllipsis,
            )
        }
        if (onRemove != null) IconButton(onClick = onRemove) { Icon(Icons.Outlined.Clear, stringResource(R.string.repos_bookmark_remove)) }
    }
}
