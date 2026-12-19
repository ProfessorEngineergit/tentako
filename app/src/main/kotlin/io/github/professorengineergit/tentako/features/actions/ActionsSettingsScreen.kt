package io.github.professorengineergit.tentako.features.actions

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ListItem
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.professorengineergit.tentako.R
import io.github.professorengineergit.tentako.ui.MainViewModel
import io.github.professorengineergit.tentako.ui.ScreenScaffold
import io.github.professorengineergit.tentako.ui.SectionHeader

@Composable
fun ActionsSettingsScreen(main: MainViewModel) {
    val s by ActionsSettingsStore.state.collectAsStateWithLifecycle()
    val set = ActionsSettingsStore::update
    ScreenScaffold(stringResource(R.string.actions_settings), main) { padding ->
        Column(Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState())) {
            SectionHeader(stringResource(R.string.actions_settings_logs))
            Choice(stringResource(R.string.actions_set_font), s.logFontSize, ActionsSettings.FONT_SIZES, { stringResource(R.string.actions_font_size, it) }) { v -> set { it.copy(logFontSize = v) } }
            Toggle(stringResource(R.string.actions_set_wrap), null, s.wrapLines) { v -> set { it.copy(wrapLines = v) } }
            Toggle(stringResource(R.string.actions_set_timestamps), null, s.timestamps) { v -> set { it.copy(timestamps = v) } }
            Choice(stringResource(R.string.actions_set_log_size), s.maxLogMegabytes, ActionsSettings.LOG_SIZES, { stringResource(R.string.actions_megabytes, it) }) { v -> set { it.copy(maxLogMegabytes = v) } }
            SectionHeader(stringResource(R.string.actions_settings_runs))
            Choice(stringResource(R.string.actions_set_refresh), s.autoRefreshSeconds, ActionsSettings.REFRESH_INTERVALS, { stringResource(R.string.actions_seconds, it) }) { v -> set { it.copy(autoRefreshSeconds = v) } }
            Toggle(stringResource(R.string.actions_set_confirm_rerun), stringResource(R.string.actions_set_confirm_rerun_summary), s.confirmRerun) { v -> set { it.copy(confirmRerun = v) } }
        }
    }
}

@Composable
private fun Toggle(title: String, summary: String?, checked: Boolean, onChange: (Boolean) -> Unit) = ListItem(
    headlineContent = { Text(title) },
    supportingContent = summary?.let { { Text(it) } },
    trailingContent = { Switch(checked = checked, onCheckedChange = null) },
    modifier = Modifier.toggleable(value = checked, role = Role.Switch, onValueChange = onChange),
)

@Composable
private fun <T> Choice(title: String, value: T, options: List<T>, label: @Composable (T) -> String, onSelect: (T) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Box {
        ListItem(
            headlineContent = { Text(title) },
            supportingContent = { Text(label(value)) },
            modifier = Modifier.clickable { open = true },
        )
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            options.forEach { option ->
                DropdownMenuItem(text = { Text(label(option)) }, onClick = { open = false; onSelect(option) })
            }
        }
    }
}
