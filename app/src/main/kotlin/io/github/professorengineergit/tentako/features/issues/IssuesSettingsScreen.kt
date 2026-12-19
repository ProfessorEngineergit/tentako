package io.github.professorengineergit.tentako.features.issues

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.unit.dp
import io.github.professorengineergit.tentako.R
import io.github.professorengineergit.tentako.core.GitHubLinks
import io.github.professorengineergit.tentako.ui.MainViewModel
import io.github.professorengineergit.tentako.ui.ScreenScaffold
import java.util.UUID

@Composable
fun IssuesSettingsScreen(main: MainViewModel) {
    val prefs by IssuesSettings.state.collectAsState()
    var editing by remember { mutableStateOf<Snippet?>(null) }
    ScreenScaffold(stringResource(R.string.issues_settings), main) { padding ->
        Column(Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState()).padding(bottom = 24.dp)) {
            SectionTitle(stringResource(R.string.issues_settings_default_list))
            DefaultList.entries.forEach { d ->
                Radio(stringResource(d.label), prefs.defaultList == d) { IssuesSettings.update { it.copy(defaultList = d) } }
            }

            SectionTitle(stringResource(R.string.issues_triage))
            SwitchRow(stringResource(R.string.issues_settings_triage_unlabeled), prefs.triageUnlabeled) { v -> IssuesSettings.update { it.copy(triageUnlabeled = v) } }
            SwitchRow(stringResource(R.string.issues_settings_triage_unassigned), prefs.triageUnassigned) { v -> IssuesSettings.update { it.copy(triageUnassigned = v) } }
            var label by rememberSaveable { mutableStateOf(prefs.triageLabel) }
            OutlinedTextField(
                value = label, onValueChange = { label = it; IssuesSettings.update { p -> p.copy(triageLabel = it.trim()) } },
                singleLine = true, label = { Text(stringResource(R.string.issues_settings_triage_label)) },
                supportingText = { Text(stringResource(R.string.issues_settings_triage_label_help)) },
                modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 4.dp),
            )
            Text(stringResource(R.string.issues_settings_swipe_right), Modifier.padding(start = 20.dp, top = 8.dp), style = MaterialTheme.typography.titleSmall)
            TriageSwipe.entries.forEach { s -> Radio(stringResource(s.label), prefs.swipeRight == s) { IssuesSettings.update { it.copy(swipeRight = s) } } }
            Text(stringResource(R.string.issues_settings_swipe_left), Modifier.padding(start = 20.dp, top = 8.dp), style = MaterialTheme.typography.titleSmall)
            TriageSwipe.entries.forEach { s -> Radio(stringResource(s.label), prefs.swipeLeft == s) { IssuesSettings.update { it.copy(swipeLeft = s) } } }

            SectionTitle(stringResource(R.string.issues_timeline))
            SwitchRow(stringResource(R.string.issues_settings_recent_events), prefs.recentEvents) { v -> IssuesSettings.update { it.copy(recentEvents = v) } }
            SwitchRow(stringResource(R.string.issues_show_minor), prefs.minorEvents) { v -> IssuesSettings.update { it.copy(minorEvents = v) } }

            SectionTitle(stringResource(R.string.issues_snippets))
            Text(
                stringResource(R.string.issues_snippets_help), style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(horizontal = 20.dp),
            )
            prefs.snippets.forEach { snippet ->
                ListItem(
                    headlineContent = { Text(snippet.title) },
                    supportingContent = { Text(snippet.body, maxLines = 2) },
                    trailingContent = {
                        IconButton(onClick = { IssuesSettings.update { p -> p.copy(snippets = p.snippets.filter { it.id != snippet.id }) } }) {
                            Icon(Icons.Filled.Delete, stringResource(R.string.issues_delete))
                        }
                    },
                    modifier = Modifier.clickable { editing = snippet },
                )
            }
            ListItem(
                headlineContent = { Text(stringResource(R.string.issues_add_snippet)) },
                leadingContent = { Icon(Icons.Filled.Add, null) },
                modifier = Modifier.clickable { editing = Snippet("", "", "") },
            )
        }
    }
    editing?.let { snippet ->
        SnippetDialog(snippet, onDismiss = { editing = null }) { saved ->
            editing = null
            IssuesSettings.update { p ->
                if (snippet.id.isEmpty()) p.copy(snippets = p.snippets + saved.copy(id = UUID.randomUUID().toString()))
                else p.copy(snippets = p.snippets.map { if (it.id == snippet.id) saved.copy(id = snippet.id) else it })
            }
        }
    }
}

@Composable
private fun SnippetDialog(snippet: Snippet, onDismiss: () -> Unit, onSave: (Snippet) -> Unit) {
    var title by rememberSaveable { mutableStateOf(snippet.title) }
    var body by rememberSaveable { mutableStateOf(snippet.body) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(if (snippet.id.isEmpty()) R.string.issues_add_snippet else R.string.issues_edit_snippet)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(title, { title = it }, singleLine = true, label = { Text(stringResource(R.string.issues_snippet_name)) }, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(body, { body = it }, minLines = 4, label = { Text(stringResource(R.string.issues_snippet_text)) }, modifier = Modifier.fillMaxWidth())
            }
        },
        confirmButton = { TextButton(onClick = { onSave(Snippet(title.trim(), body)) }, enabled = title.isNotBlank() && body.isNotBlank()) { Text(stringResource(R.string.issues_save)) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
}

@Composable
private fun Radio(text: String, selected: Boolean, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().selectable(selected, role = Role.RadioButton, onClick = onClick).padding(horizontal = 20.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RadioButton(selected, null)
        Text(text, Modifier.padding(start = 12.dp))
    }
}

@Composable
private fun SwitchRow(text: String, on: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        Modifier.fillMaxWidth().toggleable(on, role = Role.Switch, onValueChange = onChange).padding(horizontal = 20.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(text, Modifier.weight(1f))
        Switch(checked = on, onCheckedChange = null)
    }
}

@Composable
fun IssuesHub(main: MainViewModel) {
    val prefs by IssuesSettings.state.collectAsState()
    var repo by rememberSaveable { mutableStateOf("") }
    val valid = GitHubLinks.isRepository(repo.trim())
    ScreenScaffold(stringResource(R.string.issues_title_list), main) { padding ->
        Column(Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState())) {
            OutlinedTextField(
                value = repo, onValueChange = { repo = it }, singleLine = true,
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
