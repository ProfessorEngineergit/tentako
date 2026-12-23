package io.github.professorengineergit.tentako.features.repos

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Clear
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import io.github.professorengineergit.tentako.R
import io.github.professorengineergit.tentako.data.AppGraph
import io.github.professorengineergit.tentako.features.more.byName
import io.github.professorengineergit.tentako.ui.MainViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** every word has to be in the path. a name counts more than its folder, a short path more than a long one */
internal fun filesFor(paths: List<String>, text: String): List<String> {
    val words = text.trim().split(Regex("\\s+")).filter { it.isNotEmpty() }
    if (words.isEmpty()) return paths
    val whole = words.joinToString(" ")
    return paths.filter { path -> words.all { path.contains(it, ignoreCase = true) } }
        .sortedWith(compareBy({ path -> minOf(byName(path, whole), words.maxOf { byName(path, it) }) }, { it.length }, { it }))
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun GoToFileSheet(repo: String, ref: String, main: MainViewModel, onDismiss: () -> Unit) {
    val model: LoadModel<FileTree> = viewModel(key = "repos:tree:$repo:$ref") { LoadModel { ReposSource.tree(repo, ref, it) } }
    val state by model.state.collectAsStateWithLifecycle()
    var text by rememberSaveable { mutableStateOf("") }
    val tree = state.loaded?.value
    val found by produceState<List<String>?>(null, tree, text) { value = tree?.let { withContext(Dispatchers.Default) { filesFor(it.paths, text) } } }
    val focus = remember { FocusRequester() }
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        // the field only exists in here
        LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }
        Column(Modifier.fillMaxWidth().fillMaxSize(0.85f).imePadding()) {
            if (LocalConfiguration.current.screenHeightDp >= 480) {
                Text(stringResource(R.string.repos_go_to_file), style = MaterialTheme.typography.titleLarge, modifier = Modifier.padding(horizontal = 20.dp, vertical = 4.dp))
            }
            PillField(
                text, { text = it }, stringResource(R.string.repos_file_name), Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp).focusRequester(focus),
                trailing = if (text.isEmpty()) null else ({ IconButton(onClick = { text = "" }) { Icon(Icons.Outlined.Clear, stringResource(R.string.repos_clear_query)) } }),
                imeAction = ImeAction.Go,
                onAction = { found?.firstOrNull()?.takeIf { text.isNotBlank() }?.let { onDismiss(); main.repos(RepoPaths.code(repo, CodeKind.BLOB, ref, it)) } },
            )
            val shown = found
            LazyColumn(Modifier.weight(1f).fillMaxWidth(), rememberListStateOf(text)) {
                if (state.loaded == null) state.problem?.let { item { ProblemLine(it) { model.load(true) } } }
                if (tree == null && state.problem == null) item { Box(Modifier.fillMaxWidth().padding(24.dp), contentAlignment = Alignment.Center) { LoadingIndicator(Modifier.size(32.dp)) } }
                if (tree?.cut == true) item { Note(stringResource(R.string.repos_tree_cut)) }
                if (shown != null && shown.isEmpty()) item { Note(stringResource(R.string.repos_no_files)) }
                items(shown.orEmpty(), key = { it }) { path ->
                    Row(
                        Modifier.fillMaxWidth().clickable { onDismiss(); main.repos(RepoPaths.code(repo, CodeKind.BLOB, ref, path)) }.padding(horizontal = 20.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(RepoIcons.File, null, Modifier.size(20.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                        Column(Modifier.padding(start = 14.dp)) {
                            Text(path.substringAfterLast('/'), style = MaterialTheme.typography.bodyLarge)
                            path.substringBeforeLast('/', "").takeIf { it.isNotEmpty() }?.let {
                                Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.StartEllipsis)
                            }
                        }
                    }
                }
                // not the name but what is in it
                if (text.isNotBlank() && !AppGraph.session.guest) item {
                    Row(
                        Modifier.fillMaxWidth().clickable { onDismiss(); main.repos(RepoPaths.search(SearchScope.CODE, "repo:$repo ${text.trim()}")) }.padding(horizontal = 20.dp, vertical = 14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(Icons.Outlined.Search, null, Modifier.size(20.dp), tint = MaterialTheme.colorScheme.primary)
                        Text(stringResource(R.string.repos_search_code_for, text.trim()), style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.primary, modifier = Modifier.padding(start = 14.dp))
                    }
                }
            }
        }
    }
}

@Composable
private fun Note(text: String) =
    Text(text, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp))
