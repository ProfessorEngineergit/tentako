package io.github.professorengineergit.tentako.features.repos

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import io.github.professorengineergit.tentako.R
import io.github.professorengineergit.tentako.data.AppGraph
import io.github.professorengineergit.tentako.ui.Problem
import io.github.professorengineergit.tentako.ui.Snack
import io.github.professorengineergit.tentako.ui.Snacks
import io.github.professorengineergit.tentako.ui.problem
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.launch

class RenameModel(private val repo: String, private val ref: String, private val path: String) : ViewModel() {
    var busy by mutableStateOf(false)
        private set
    var refusal by mutableStateOf<Problem?>(null)
        private set
    var sent by mutableStateOf(false)

    fun forget() { refusal = null }

    /** moves the file as it is on GitHub now, never the copy on screen, and never onto another file */
    fun rename(target: String, message: String) {
        if (busy) return
        if (AppGraph.session.demo) {
            Snacks.show(Snack(R.string.repos_demo_not_sent))
            sent = true
            return
        }
        busy = true
        refusal = null
        viewModelScope.launch {
            try {
                val state = ReposSource.commitTarget(repo, ref, source = path, target = target)
                val block = CommitRules.rename(state)
                if (block != null) {
                    refusal = Problem(ReposEdits.blockText(block), if (block == CommitBlock.TARGET_EXISTS) target else path)
                } else {
                    val bytes = ReposSource.blob(repo, state.source!!.oid)
                    ReposEdits.commitChanges(
                        repo, ref, state.head!!, message, listOf(target to bytes), listOf(path), R.string.repos_snack_renaming_file, target.substringAfterLast('/'),
                    )
                    sent = true
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                refusal = e.problem(AppGraph.context)
            } finally {
                busy = false
            }
        }
    }
}

/** the new path may include folders. one commit adds the new and removes the old */
@Composable
fun RenameSheet(repo: String, ref: String, path: String, onDismiss: () -> Unit, onSent: () -> Unit) {
    val model: RenameModel = viewModel(key = "repos:rename:$repo:$ref:$path") { RenameModel(repo, ref, path) }
    var target by rememberSaveable { mutableStateOf(path) }
    var message by rememberSaveable { mutableStateOf("") }
    val clean = target.trim().trim('/')
    val valid = clean != path && NewFileName.valid(clean) && NewFileName.clean(clean) == clean
    val defaultMessage = stringResource(R.string.repos_rename_message, path.substringAfterLast('/'), clean.substringAfterLast('/'))
    val close = { model.forget(); onDismiss() }
    androidx.compose.runtime.LaunchedEffect(model.sent) {
        if (model.sent) {
            model.sent = false
            onSent()
        }
    }
    FormSheet(
        stringResource(R.string.repos_rename_title), close,
        buttons = {
            TextButton(onClick = close) { Text(stringResource(R.string.cancel)) }
            Button(enabled = valid && !model.busy, onClick = { model.rename(clean, message.trim().ifEmpty { defaultMessage }) }) { Text(stringResource(R.string.repos_rename_do)) }
        },
    ) {
        OutlinedTextField(
            target, { target = it.replace("\n", ""); model.forget() }, label = { Text(stringResource(R.string.repos_rename_path)) },
            isError = model.refusal != null, supportingText = { Text(model.refusal?.message() ?: stringResource(R.string.repos_rename_hint)) },
            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.None, autoCorrectEnabled = false), modifier = Modifier.fillMaxWidth(),
        )
        OutlinedTextField(message, { message = it }, label = { Text(stringResource(R.string.repos_commit_message)) }, placeholder = { Text(defaultMessage) }, modifier = Modifier.fillMaxWidth())
    }
}
