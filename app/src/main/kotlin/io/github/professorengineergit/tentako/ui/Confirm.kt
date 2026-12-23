package io.github.professorengineergit.tentako.ui

import androidx.annotation.StringRes
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import io.github.professorengineergit.tentako.R
import io.github.professorengineergit.tentako.data.AppGraph
import io.github.professorengineergit.tentako.data.Settings

/** The two "ask before" settings. Runs at once when nobody wants to be asked. */
class Confirm internal constructor(private val settings: () -> Settings = { AppGraph.settings.value }) {
    /** [count] null: sending */
    internal class Question(val count: Int?, @StringRes val action: Int, val run: () -> Unit)

    internal var question by mutableStateOf<Question?>(null)
        private set

    /** several notifications at once; [action] is the word on the button. One alone never asks */
    fun bulk(count: Int, @StringRes action: Int, run: () -> Unit) = ask(settings().confirmBulk && count > 1, Question(count, action, run))

    /** comments, reviews and new issues */
    fun send(run: () -> Unit) = ask(settings().confirmSend, Question(null, R.string.confirm_send, run))

    private fun ask(wanted: Boolean, about: Question) { if (wanted) question = about else about.run() }

    /** gone before it runs, a second tap finds nothing */
    internal fun yes() { val about = question; question = null; about?.run?.invoke() }

    internal fun no() { question = null }
}

/**
 * `val confirm = rememberConfirm()`, then `confirm.bulk(n, R.string.action_done) { … }` or `confirm.send { … }`.
 * Brings its own dialog.
 */
@Composable
fun rememberConfirm(): Confirm {
    val confirm = remember { Confirm() }
    confirm.question?.let { about ->
        AlertDialog(
            onDismissRequest = confirm::no,
            title = { Text(if (about.count == null) stringResource(R.string.confirm_send_title) else pluralStringResource(R.plurals.confirm_bulk_title, about.count, about.count)) },
            confirmButton = { TextButton(onClick = confirm::yes) { Text(stringResource(about.action)) } },
            dismissButton = { TextButton(onClick = confirm::no) { Text(stringResource(R.string.cancel)) } },
        )
    }
    return confirm
}
