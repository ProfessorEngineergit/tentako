@file:OptIn(
    androidx.compose.material3.ExperimentalMaterial3Api::class,
    androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class,
    androidx.compose.foundation.ExperimentalFoundationApi::class,
)

package io.github.professorengineergit.tentako.features.pulls

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.professorengineergit.tentako.R
import io.github.professorengineergit.tentako.ui.LocalStateColors
import io.github.professorengineergit.tentako.ui.MainViewModel
import io.github.professorengineergit.tentako.ui.ScreenScaffold
import io.github.professorengineergit.tentako.ui.SectionHeader

@Composable
fun PullsSettingsScreen(main: MainViewModel) {
    val prefs by PullsSettings.state.collectAsStateWithLifecycle()
    ScreenScaffold(stringResource(R.string.pulls_settings_title), main) { padding ->
        Column(Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState()).padding(bottom = 24.dp)) {
            DiffOptions()
            SectionHeader(stringResource(R.string.pulls_settings_merging))
            Segmented(
                stringResource(R.string.pulls_settings_merge_method),
                listOf(null) + MergeMethod.entries, prefs.mergeMethod,
                { m -> stringResource(if (m == null) R.string.pulls_settings_first_allowed else methodText(m)) },
            ) { m -> PullsSettings.update { it.copy(mergeMethod = m) } }
            Toggle(stringResource(R.string.pulls_settings_delete_branch), stringResource(R.string.pulls_settings_delete_branch_text), prefs.deleteBranch) { v ->
                PullsSettings.update { it.copy(deleteBranch = v) }
            }
            SectionHeader(stringResource(R.string.pulls_settings_review))
            Toggle(stringResource(R.string.pulls_settings_sync_viewed), stringResource(R.string.pulls_settings_sync_viewed_text), prefs.syncViewed) { v ->
                PullsSettings.update { it.copy(syncViewed = v) }
            }
        }
    }
}

/** live sample; also reachable from the diff screen */
@Composable
fun DiffOptions() {
    val prefs by PullsSettings.state.collectAsStateWithLifecycle()
    SectionHeader(stringResource(R.string.pulls_settings_diff))
    Segmented(
        stringResource(R.string.pulls_settings_layout), DiffMode.entries, prefs.diffMode,
        { m -> stringResource(when (m) { DiffMode.AUTO -> R.string.pulls_mode_auto; DiffMode.UNIFIED -> R.string.pulls_mode_unified; DiffMode.SPLIT -> R.string.pulls_mode_split }) },
    ) { m -> PullsSettings.update { it.copy(diffMode = m) } }
    Segmented(stringResource(R.string.pulls_settings_font_size), PullsPrefs.FONT_SIZES, prefs.fontSize, { "$it" }) { s -> PullsSettings.update { it.copy(fontSize = s) } }
    Segmented(stringResource(R.string.pulls_settings_tab_width), PullsPrefs.TAB_WIDTHS, prefs.tabWidth, { "$it" }) { s -> PullsSettings.update { it.copy(tabWidth = s) } }
    Toggle(stringResource(R.string.pulls_settings_wrap), stringResource(R.string.pulls_settings_wrap_text), prefs.wrap) { v -> PullsSettings.update { it.copy(wrap = v) } }
    Toggle(stringResource(R.string.pulls_settings_whitespace), stringResource(R.string.pulls_settings_whitespace_text), prefs.showWhitespace) { v ->
        PullsSettings.update { it.copy(showWhitespace = v) }
    }
    Sample(prefs)
}

@Composable
private fun Sample(prefs: PullsPrefs) {
    val states = LocalStateColors.current
    val style = TextStyle(fontFamily = FontFamily.Monospace, fontSize = prefs.fontSize.sp)
    Surface(color = MaterialTheme.colorScheme.surfaceContainerLow, shape = MaterialTheme.shapes.medium, modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp)) {
        Column(Modifier.padding(vertical = 6.dp)) {
            Text(" 12 −" + Diff.expandTabs("\tval size = 20", prefs.tabWidth), style = style, modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp), color = MaterialTheme.colorScheme.onSurface)
            Surface(color = states.open.copy(alpha = 0.14f)) {
                Text(" 12 +" + Diff.expandTabs("\tval size = 50", prefs.tabWidth), style = style, modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp))
            }
        }
    }
}

@Composable
private fun <T> Segmented(title: String, options: List<T>, value: T, label: @Composable (T) -> String, onSelect: (T) -> Unit) {
    Column(Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
        Text(title, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.padding(bottom = 6.dp))
        SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
            options.forEachIndexed { i, option ->
                SegmentedButton(selected = option == value, onClick = { onSelect(option) }, shape = SegmentedButtonDefaults.itemShape(i, options.size)) {
                    Text(label(option), maxLines = 1)
                }
            }
        }
    }
}

@Composable
private fun Toggle(title: String, summary: String, checked: Boolean, onChange: (Boolean) -> Unit) = ListItem(
    headlineContent = { Text(title) },
    supportingContent = { Text(summary) },
    trailingContent = { Switch(checked = checked, onCheckedChange = null) },
    modifier = Modifier.toggleable(value = checked, role = Role.Switch, onValueChange = onChange),
)
