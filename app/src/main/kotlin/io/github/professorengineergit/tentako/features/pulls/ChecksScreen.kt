@file:OptIn(
    androidx.compose.material3.ExperimentalMaterial3Api::class,
    androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class,
    androidx.compose.foundation.ExperimentalFoundationApi::class,
)

package io.github.professorengineergit.tentako.features.pulls

import io.github.professorengineergit.tentako.ui.listEnd
import io.github.professorengineergit.tentako.ui.underBars
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.layout.widthIn
import io.github.professorengineergit.tentako.core.Hosts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import io.github.professorengineergit.tentako.features.actions.durationText
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.professorengineergit.tentako.R
import io.github.professorengineergit.tentako.core.Loaded
import io.github.professorengineergit.tentako.ui.EmptyState
import io.github.professorengineergit.tentako.ui.MainViewModel
import io.github.professorengineergit.tentako.ui.ScreenScaffold
import io.github.professorengineergit.tentako.ui.TentakoIcons
import io.github.professorengineergit.tentako.ui.grouped
import io.github.professorengineergit.tentako.ui.timeText

// failing first; Actions runs open natively when possible
@Composable
fun ChecksScreen(repository: String, number: Int, main: MainViewModel) {
    val loader = rememberLoader("checks:$repository#$number") { refresh ->
        val pull = PullsData.pull(repository, number, refresh)
        val checks = PullsData.checks(repository, pull.value.headSha, refresh)
        Loaded(pull.value to PullLogic.sorted(checks.value), minOf(pull.fetchedAt, checks.fetchedAt), pull.stale ?: checks.stale)
    }
    val state by loader.state.collectAsStateWithLifecycle()
    val web = "${Hosts.web}/$repository/pull/$number/checks"
    ScreenScaffold(
        stringResource(R.string.pulls_checks), main, subtitle = "$repository #$number",
        actions = { WebButton(main, web) },
    ) { padding ->
        LoadedContent(state, { loader.load(true) }, main, web, Modifier.underBars(padding), onRevalidate = loader::revalidate) { (pull, checks) ->
            if (checks.isEmpty()) {
                EmptyState(TentakoIcons.Checks, stringResource(R.string.pulls_no_checks))
                return@LoadedContent
            }
            val counts = PullLogic.counts(checks)
            LazyColumn(Modifier.fillMaxSize().wrapContentWidth().widthIn(max = 840.dp).fillMaxWidth(), contentPadding = listEnd()) {
                item {
                    CountPills(counts, Modifier.padding(horizontal = 20.dp, vertical = 12.dp))
                }
                itemsIndexed(checks) { index, check ->
                    Column(Modifier.grouped(index, checks.size)) {
                        CheckLine(check) {
                            val url = check.url ?: return@CheckLine
                            if (check.isActions) main.openLink(url) else main.webLink = url
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun CheckLine(check: CheckItem, onOpen: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable(enabled = check.url != null, onClickLabel = stringResource(R.string.pulls_open_details), onClick = onOpen)
            .padding(horizontal = 20.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        CheckIcon(check.state, size = 22.dp)
        Column(Modifier.weight(1f).padding(start = 16.dp)) {
            Text(check.name, style = MaterialTheme.typography.bodyLarge, maxLines = 2, overflow = TextOverflow.Ellipsis)
            val parts = listOfNotNull(check.app, checkDetail(check), check.durationMillis?.let { durationText(it) }, check.completedAt?.let { timeText(it) })
            Hint(parts.joinToString(" · ") { it.replace(' ', '\u00a0') })
        }
        // stays in the app, or leaves it
        if (check.url != null) Icon(if (check.isActions) Icons.AutoMirrored.Filled.KeyboardArrowRight else TentakoIcons.OpenInNew, null, Modifier.size(if (check.isActions) 24.dp else 18.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}
