package io.github.professorengineergit.tentako.features.issues

import io.github.professorengineergit.tentako.ui.oneLine
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import io.github.professorengineergit.tentako.R
import io.github.professorengineergit.tentako.core.GitHubLinks
import io.github.professorengineergit.tentako.ui.ChoiceRow
import io.github.professorengineergit.tentako.ui.MainViewModel
import io.github.professorengineergit.tentako.ui.NavRow
import io.github.professorengineergit.tentako.ui.SavedRepliesSheet
import io.github.professorengineergit.tentako.ui.ScreenScaffold
import io.github.professorengineergit.tentako.ui.SettingsGroup
import io.github.professorengineergit.tentako.ui.ToggleRow

@Composable
fun IssuesSettingsScreen(main: MainViewModel) {
    val prefs by IssuesSettings.state.collectAsState()
    var replies by rememberSaveable { mutableStateOf(false) }
    ScreenScaffold(stringResource(R.string.issues_settings), main) { padding ->
        Column(Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState()).readable().padding(bottom = 24.dp)) {
            SettingsGroup {
                row { ChoiceRow(stringResource(R.string.issues_settings_default_list), prefs.defaultList, DefaultList.entries, { stringResource(it.label) }) { d -> IssuesSettings.update { it.copy(defaultList = d) } } }
                row { NavRow(stringResource(R.string.issues_snippets), stringResource(R.string.issues_snippets_help)) { replies = true } }
            }
            SettingsGroup(title = stringResource(R.string.issues_triage)) {
                // a triage label takes the place of "no labels"
                row {
                    ToggleRow(stringResource(R.string.issues_settings_triage_unlabeled), null, prefs.triageUnlabeled && prefs.triageLabel.isEmpty(), enabled = prefs.triageLabel.isEmpty()) { v ->
                        IssuesSettings.update { it.copy(triageUnlabeled = v) }
                    }
                }
                row { ToggleRow(stringResource(R.string.issues_settings_triage_unassigned), null, prefs.triageUnassigned) { v -> IssuesSettings.update { it.copy(triageUnassigned = v) } } }
                row {
                    var label by rememberSaveable { mutableStateOf(prefs.triageLabel) }
                    OutlinedTextField(
                        value = label, onValueChange = { label = it.oneLine(); IssuesSettings.update { p -> p.copy(triageLabel = label.trim()) } },
                        singleLine = true, label = { Text(stringResource(R.string.issues_settings_triage_label)) },
                        supportingText = { Text(stringResource(R.string.issues_settings_triage_label_help)) },
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 12.dp),
                    )
                }
                row { ChoiceRow(stringResource(R.string.issues_settings_swipe_right), prefs.swipeRight, TriageSwipe.entries, { stringResource(it.label) }) { s -> IssuesSettings.update { it.copy(swipeRight = s) } } }
                row { ChoiceRow(stringResource(R.string.issues_settings_swipe_left), prefs.swipeLeft, TriageSwipe.entries, { stringResource(it.label) }) { s -> IssuesSettings.update { it.copy(swipeLeft = s) } } }
            }
            SettingsGroup(title = stringResource(R.string.issues_timeline)) {
                row { ToggleRow(stringResource(R.string.issues_settings_recent_events), null, prefs.recentEvents) { v -> IssuesSettings.update { it.copy(recentEvents = v) } } }
                row { ToggleRow(stringResource(R.string.issues_show_minor), null, prefs.minorEvents) { v -> IssuesSettings.update { it.copy(minorEvents = v) } } }
            }
        }
    }
    if (replies) SavedRepliesSheet(text = null, onInsert = null) { replies = false }
}

@Composable
fun IssuesHub(main: MainViewModel) {
    val prefs by IssuesSettings.state.collectAsState()
    var repo by rememberSaveable { mutableStateOf("") }
    val valid = GitHubLinks.isRepository(repo.trim())
    ScreenScaffold(stringResource(R.string.issues_title_list), main) { padding ->
        Column(Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState())) {
            OutlinedTextField(
                value = repo, onValueChange = { repo = it.oneLine() }, singleLine = true,
                label = { Text(stringResource(R.string.issues_repository)) }, placeholder = { Text("owner/repo") },
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Go),
                keyboardActions = KeyboardActions(onGo = { if (valid) main.navigate(IssuesFeature.screen(repo.trim(), "issues")) }),
                trailingIcon = {
                    IconButton(enabled = valid, onClick = { main.navigate(IssuesFeature.screen(repo.trim(), "issues")) }) {
                        Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, stringResource(R.string.issues_open_list))
                    }
                },
                modifier = Modifier.fillMaxWidth().padding(20.dp),
            )
            if (prefs.recent.isNotEmpty()) SectionTitle(stringResource(R.string.issues_recent))
            prefs.recent.forEach { r ->
                ListItem(
                    headlineContent = { Text(r) },
                    trailingContent = {
                        TextButton(onClick = { main.navigate(IssuesFeature.screen(r, "triage")) }) { Text(stringResource(R.string.issues_triage)) }
                    },
                    modifier = Modifier.clickable { main.navigate(IssuesFeature.screen(r, "issues")) },
                )
            }
            ListItem(
                headlineContent = { Text(stringResource(R.string.issues_settings)) },
                modifier = Modifier.clickable { main.navigate(IssuesFeature.screen("settings")) },
            )
        }
    }
}
