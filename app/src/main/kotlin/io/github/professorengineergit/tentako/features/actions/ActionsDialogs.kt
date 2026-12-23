package io.github.professorengineergit.tentako.features.actions

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import io.github.professorengineergit.tentako.R
import io.github.professorengineergit.tentako.core.PendingDeployment

@Composable
fun CheckRow(text: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        Modifier.fillMaxWidth().toggleable(value = checked, role = Role.Checkbox, onValueChange = onChange).padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Checkbox(checked = checked, onCheckedChange = null)
        Text(text, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(start = 12.dp))
    }
}

/** [strong] = checkbox must be ticked first, for irreversible stuff */
@Composable
fun ConfirmDialog(title: String, text: String, action: String, strong: Boolean = false, onDismiss: () -> Unit, onConfirm: () -> Unit) {
    var sure by rememberSaveable { mutableStateOf(!strong) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(text)
                if (strong) CheckRow(stringResource(R.string.actions_confirm_understand), sure) { sure = it }
            }
        },
        confirmButton = {
            TextButton(
                onClick = onConfirm, enabled = sure,
                colors = if (strong) ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error) else ButtonDefaults.textButtonColors(),
            ) { Text(action) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
}

@Composable
fun RerunDialog(target: String, failedOnly: Boolean, onDismiss: () -> Unit, onConfirm: (debug: Boolean) -> Unit) {
    var debug by rememberSaveable { mutableStateOf(false) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(if (failedOnly) R.string.actions_rerun_failed else R.string.actions_rerun)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(stringResource(if (failedOnly) R.string.actions_confirm_rerun_failed_text else R.string.actions_confirm_rerun_text, target))
                CheckRow(stringResource(R.string.actions_debug_logging), debug) { debug = it }
            }
        },
        confirmButton = { TextButton(onClick = { onConfirm(debug) }) { Text(stringResource(R.string.actions_rerun)) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
}

// GitHub requires a comment
@Composable
fun DeploymentsDialog(deployments: List<PendingDeployment>, onDismiss: () -> Unit, onSend: (ids: List<Long>, approve: Boolean, comment: String) -> Unit) {
    val choosable = deployments.filter { it.canApprove }
    var chosen by rememberSaveable { mutableStateOf(choosable.map { it.environment.id }.toSet().toLongArray()) }
    var comment by rememberSaveable { mutableStateOf("") }
    val ids = chosen.toList()
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.actions_review_deployments)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                choosable.forEach { d ->
                    val id = d.environment.id
                    CheckRow(d.environment.name, id in ids) { on -> chosen = (if (on) ids + id else ids - id).toLongArray() }
                }
                OutlinedTextField(
                    comment, { comment = it }, label = { Text(stringResource(R.string.actions_deploy_comment)) },
                    minLines = 2, modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                )
            }
        },
        confirmButton = {
            Row {
                TextButton(onClick = { onSend(ids, false, comment.trim()) }, enabled = ids.isNotEmpty()) { Text(stringResource(R.string.actions_reject)) }
                TextButton(onClick = { onSend(ids, true, comment.trim()) }, enabled = ids.isNotEmpty()) { Text(stringResource(R.string.actions_approve_deploy)) }
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
}
