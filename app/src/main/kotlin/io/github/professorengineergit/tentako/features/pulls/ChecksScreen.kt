@file:OptIn(
    androidx.compose.material3.ExperimentalMaterial3Api::class,
    androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class,
    androidx.compose.foundation.ExperimentalFoundationApi::class,
)

package io.github.professorengineergit.tentako.features.pulls

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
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

/** Every check of the head commit, failing first. Actions runs open natively if possible. */
@Composable
fun ChecksScreen(repository: String, number: Int, main: MainViewModel) {
    val loader = rememberLoader("checks:$repository#$number") { refresh ->
        val pull = PullsData.pull(repository, number, refresh)
        val checks = PullsData.checks(repository, pull.value.headSha, refresh)
        Loaded(pull.value to PullLogic.sorted(checks.value), minOf(pull.fetchedAt, checks.fetchedAt), pull.stale ?: checks.stale)
    }
    val state by loader.state.collectAsStateWithLifecycle()
    val web = "https://github.com/$repository/pull/$number/checks"
    ScreenScaffold(
        stringResource(R.string.pulls_checks), main, subtitle = "$repository #$number",
        actions = { WebButton(main, web) },
    ) { padding ->
        LoadedContent(state, { loader.load(true) }, main, web, Modifier.padding(padding)) { (pull, checks) ->
            if (checks.isEmpty()) {
                EmptyState(TentakoIcons.Checks, stringResource(R.string.pulls_no_checks))
                return@LoadedContent
            }
            val counts = PullLogic.counts(checks)
            LazyColumn(Modifier.fillMaxSize()) {
                item {
                    Column(Modifier.padding(horizontal = 20.dp, vertical = 12.dp)) {
                        Text(pluralStringResource(R.plurals.pulls_checks_count, counts.total, counts.total), style = MaterialTheme.typography.titleMedium)
                        Hint(stringResource(R.string.pulls_checks_summary, counts.passing, counts.failing, counts.pending) + " · " + pull.headSha.take(7))
                    }
                }
                itemsIndexed(checks, key = { _, it -> it.name + it.url }) { index, check ->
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
    val context = LocalContext.current
    Row(
        Modifier.fillMaxWidth().clickable(enabled = check.url != null, onClickLabel = stringResource(R.string.pulls_open_details), onClick = onOpen)
            .padding(horizontal = 20.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        CheckIcon(check.state, Modifier.size(22.dp))
        Column(Modifier.weight(1f).padding(start = 16.dp)) {
            Text(check.name, style = MaterialTheme.typography.bodyLarge, maxLines = 2, overflow = TextOverflow.Ellipsis)
            val parts = listOfNotNull(
                check.app,
                stringResource(checkText(check.state)).takeIf { check.detail == null || check.state == CheckState.PENDING },
                check.detail?.takeIf { check.state != CheckState.PENDING }?.replace('_', ' '),
                check.durationMillis?.let { durationText(context, it) },
                check.completedAt?.let { timeText(it) },
            )
            Hint(parts.joinToString(" · "))
        }
        if (check.url != null) Icon(TentakoIcons.OpenInNew, null, Modifier.size(18.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}
