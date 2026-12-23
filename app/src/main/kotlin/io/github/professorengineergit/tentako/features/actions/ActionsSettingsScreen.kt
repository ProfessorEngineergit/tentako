package io.github.professorengineergit.tentako.features.actions

import io.github.professorengineergit.tentako.ui.LocalCoveredEnd
import io.github.professorengineergit.tentako.ui.underBars
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.professorengineergit.tentako.R
import io.github.professorengineergit.tentako.ui.ChoiceRow
import io.github.professorengineergit.tentako.ui.MainViewModel
import io.github.professorengineergit.tentako.ui.ScreenScaffold
import io.github.professorengineergit.tentako.ui.SettingsGroup
import io.github.professorengineergit.tentako.ui.ToggleRow

@Composable
fun ActionsSettingsScreen(main: MainViewModel) {
    val s by ActionsSettingsStore.state.collectAsStateWithLifecycle()
    val set = ActionsSettingsStore::update
    ScreenScaffold(stringResource(R.string.actions_settings), main) { padding ->
        Column(Modifier.fillMaxSize().underBars(padding).verticalScroll(rememberScrollState()).padding(bottom = LocalCoveredEnd.current + 24.dp)) {
            SettingsGroup(title = stringResource(R.string.actions_settings_logs)) {
                row { ChoiceRow(stringResource(R.string.actions_set_font), s.logFontSize, ActionsSettings.FONT_SIZES, { stringResource(R.string.actions_font_size, it) }) { v -> set { it.copy(logFontSize = v) } } }
                row { ToggleRow(stringResource(R.string.actions_set_wrap), null, s.wrapLines) { v -> set { it.copy(wrapLines = v) } } }
                row { ToggleRow(stringResource(R.string.actions_set_timestamps), null, s.timestamps) { v -> set { it.copy(timestamps = v) } } }
                row { ChoiceRow(stringResource(R.string.actions_set_log_size), s.maxLogMegabytes, ActionsSettings.LOG_SIZES, { stringResource(R.string.actions_megabytes, it) }) { v -> set { it.copy(maxLogMegabytes = v) } } }
            }
            SettingsGroup(title = stringResource(R.string.actions_settings_runs)) {
                row { ChoiceRow(stringResource(R.string.actions_set_refresh), s.autoRefreshSeconds, ActionsSettings.REFRESH_INTERVALS, { stringResource(R.string.actions_seconds, it) }) { v -> set { it.copy(autoRefreshSeconds = v) } } }
                row { ToggleRow(stringResource(R.string.actions_set_confirm_rerun), stringResource(R.string.actions_set_confirm_rerun_summary), s.confirmRerun) { v -> set { it.copy(confirmRerun = v) } } }
            }
            Spacer(Modifier.height(24.dp))
        }
    }
}
