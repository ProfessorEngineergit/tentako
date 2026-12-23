package io.github.professorengineergit.tentako.features.repos

import androidx.compose.ui.res.pluralStringResource
import io.github.professorengineergit.tentako.ui.LocalCoveredEnd
import io.github.professorengineergit.tentako.ui.underBars
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import io.github.professorengineergit.tentako.ui.CodeFont
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.professorengineergit.tentako.R
import io.github.professorengineergit.tentako.ui.MainViewModel
import io.github.professorengineergit.tentako.ui.ScreenScaffold
import io.github.professorengineergit.tentako.ui.SectionHeader
import io.github.professorengineergit.tentako.ui.Snack
import io.github.professorengineergit.tentako.ui.Snacks

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ReposSettingsScreen(main: MainViewModel) {
    val s by ReposSettings.state.collectAsStateWithLifecycle()
    val set = ReposSettings::update
    ScreenScaffold(stringResource(R.string.repos_settings), main) { padding ->
        Column(Modifier.fillMaxSize().underBars(padding).verticalScroll(rememberScrollState()).padding(bottom = LocalCoveredEnd.current + 24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Column(Modifier.widthIn(max = ReadableWidth).fillMaxWidth()) {
                SectionHeader(stringResource(R.string.repos_set_code))
                Column(Modifier.padding(horizontal = 20.dp)) {
                    Text(stringResource(R.string.repos_set_font, s.fontSize), style = MaterialTheme.typography.bodyLarge)
                    Slider(
                        value = s.fontSize.toFloat(), onValueChange = { v -> set { it.copy(fontSize = v.toInt()) } },
                        valueRange = CodeSettings.MIN_FONT.toFloat()..CodeSettings.MAX_FONT.toFloat(), steps = CodeSettings.MAX_FONT - CodeSettings.MIN_FONT - 1,
                    )
                    val colors = codeColors(s.theme)
                    Text(
                        "fun main() {\n    println(\"Hello\")  // ${s.tabWidth}\n}", fontFamily = CodeFont, fontSize = s.fontSize.sp, color = colors.text,
                        modifier = Modifier.fillMaxWidth().background(colors.background, RoundedCornerShape(8.dp)).padding(12.dp),
                    )
                    Text(stringResource(R.string.repos_set_tab), style = MaterialTheme.typography.bodyLarge, modifier = Modifier.padding(top = 16.dp))
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf(2, 4, 8).forEach { w -> FilterChip(selected = s.tabWidth == w, onClick = { set { it.copy(tabWidth = w) } }, label = { Text("$w") }) }
                    }
                }
                Toggle(R.string.repos_wrap, R.string.repos_set_wrap_summary, s.wrap) { v -> set { it.copy(wrap = v) } }
                Toggle(R.string.repos_line_numbers, null, s.lineNumbers) { v -> set { it.copy(lineNumbers = v) } }
                Toggle(R.string.repos_set_highlight, R.string.repos_set_highlight_summary, s.highlight) { v -> set { it.copy(highlight = v) } }
                Column(Modifier.padding(horizontal = 20.dp, vertical = 8.dp)) {
                    Text(stringResource(R.string.repos_set_theme), style = MaterialTheme.typography.bodyLarge)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf(SyntaxTheme.APP to R.string.repos_theme_app, SyntaxTheme.GITHUB_LIGHT to R.string.repos_theme_light, SyntaxTheme.GITHUB_DARK to R.string.repos_theme_dark).forEach { (t, label) ->
                            FilterChip(selected = s.theme == t, onClick = { set { it.copy(theme = t) } }, label = { Text(stringResource(label)) })
                        }
                    }
                }
                Column(Modifier.padding(horizontal = 20.dp, vertical = 8.dp)) {
                    Text(stringResource(R.string.repos_set_arrow), style = MaterialTheme.typography.bodyLarge)
                    Text(stringResource(R.string.repos_set_arrow_summary), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf(true to R.string.repos_set_arrow_repo, false to R.string.repos_set_arrow_folder).forEach { (out, label) ->
                            FilterChip(selected = s.arrowLeavesCode == out, onClick = { set { it.copy(arrowLeavesCode = out) } }, label = { Text(stringResource(label)) })
                        }
                    }
                }
                Toggle(R.string.repos_set_double_tap, R.string.repos_set_double_tap_summary, s.doubleTapUp) { v -> set { it.copy(doubleTapUp = v) } }
                SectionHeader(stringResource(R.string.repos_set_search))
                Column(Modifier.padding(horizontal = 20.dp, vertical = 4.dp)) {
                    Text(stringResource(R.string.repos_set_default_scope), style = MaterialTheme.typography.bodyLarge)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        SearchScope.entries.forEach { scope ->
                            FilterChip(selected = s.defaultScope == scope, onClick = { set { it.copy(defaultScope = scope) } }, label = { Text(stringResource(scopeLabel(scope))) })
                        }
                    }
                }
                Toggle(R.string.repos_set_section_bar, R.string.repos_set_section_bar_summary, s.sectionBar) { v -> set { it.copy(sectionBar = v) } }
                Toggle(R.string.repos_set_history, R.string.repos_set_history_summary, s.keepHistory) { v -> set { it.copy(keepHistory = v) } }
                val history by ReposHistory.state.collectAsStateWithLifecycle()
                if (history.cleared.isNotEmpty()) Row(Modifier.fillMaxWidth().padding(start = 20.dp, end = 12.dp, top = 4.dp, bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(stringResource(R.string.repos_recent_cleared_title), style = MaterialTheme.typography.bodyLarge)
                        Text(
                            pluralStringResource(R.plurals.repos_recent_cleared_until, history.cleared.size, history.cleared.size, android.text.format.DateUtils.formatDateTime(androidx.compose.ui.platform.LocalContext.current, history.clearedAt + ReposHistory.KEEP_CLEARED_DAYS * 24 * 3_600_000L, android.text.format.DateUtils.FORMAT_SHOW_DATE)),
                            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    TextButton(onClick = { ReposHistory.restoreVisited(); Snacks.show(Snack(R.string.repos_recent_restored)) }) { Text(stringResource(R.string.repos_recent_restore)) }
                }
                Row(Modifier.padding(horizontal = 12.dp)) {
                    TextButton(onClick = { ReposHistory.clearHistory(); Snacks.show(Snack(R.string.repos_history_cleared)) }) { Text(stringResource(R.string.repos_clear_history)) }
                    TextButton(onClick = { ReposHistory.clearPins(); Snacks.show(Snack(R.string.repos_pins_cleared)) }) { Text(stringResource(R.string.repos_clear_pins)) }
                }
            }
        }
    }
}

@Composable
private fun Toggle(title: Int, summary: Int?, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        Modifier.fillMaxWidth().toggleable(value = checked, role = Role.Switch, onValueChange = onChange).padding(horizontal = 20.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(stringResource(title), style = MaterialTheme.typography.bodyLarge)
            if (summary != null) Text(stringResource(summary), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Switch(checked = checked, onCheckedChange = null)
    }
}
