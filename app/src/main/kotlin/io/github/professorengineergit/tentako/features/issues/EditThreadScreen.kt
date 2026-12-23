package io.github.professorengineergit.tentako.features.issues

import io.github.professorengineergit.tentako.core.Hosts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import io.github.professorengineergit.tentako.R
import io.github.professorengineergit.tentako.data.AppGraph
import io.github.professorengineergit.tentako.features.repos.LoadModel
import io.github.professorengineergit.tentako.ui.EmptyState
import io.github.professorengineergit.tentako.ui.MainViewModel
import io.github.professorengineergit.tentako.ui.ScreenScaffold
import io.github.professorengineergit.tentako.ui.StaleBanner
import io.github.professorengineergit.tentako.ui.TentakoIcons
import io.github.professorengineergit.tentako.ui.TentakoLoader

/** what is typed, next to GitHub's version. Lives as a draft until saved */
private class ThreadEdit(repository: String, number: Int, val original: IssuesParsing.RawIssue) {
    private val drafts = AppGraph.drafts
    private val titleKey = EditDrafts.title(repository, number)
    private val bodyKey = EditDrafts.body(repository, number)
    var title: String by mutableStateOf(drafts.get(titleKey).ifEmpty { original.title })
    var body: String by mutableStateOf(drafts.get(bodyKey).ifEmpty { original.body })
    /** the text on screen comes from last time */
    var restored by mutableStateOf(newTitle != null || newBody != null)
    private var sent = false

    /** null = as on GitHub */
    val newTitle: String? get() = title.trim().takeIf { it != original.title.trim() }
    val newBody: String? get() = body.takeIf { it != original.body }

    fun keep() {
        if (sent) return
        drafts.put(titleKey, if (newTitle == null) "" else title)
        drafts.put(bodyKey, if (newBody == null) "" else body)
    }

    fun startOver() {
        title = original.title
        body = original.body
        restored = false
    }

    fun save(repository: String, number: Int) {
        // the outbox has it first, only then it leaves the drafts
        IssuesStore.change(Change.EditThread(repository, number, newTitle, newBody), R.string.issues_snack_edit_saved)
        sent = true
        drafts.put(titleKey, "")
        drafts.put(bodyKey, "")
    }
}

@Composable
fun EditThreadScreen(repository: String, number: Int, main: MainViewModel) {
    val model = viewModel(key = "issues:edit:$repository#$number") {
        LoadModel(autoLoad = false) { refresh -> IssuesStore.raw(repository, number, refresh) }.also { it.load(refresh = true) }
    }
    val state by model.state.collectAsStateWithLifecycle()
    val loaded = state.loaded
    val edit = remember(loaded?.value) { loaded?.let { ThreadEdit(repository, number, it.value) } }
    ScreenScaffold(
        stringResource(R.string.issues_edit_thread), main, subtitle = "$repository #$number",
        actions = {
            if (edit != null) TextButton(
                onClick = {
                    edit.save(repository, number)
                    main.back()
                },
                enabled = edit.title.isNotBlank() && (edit.newTitle != null || edit.newBody != null),
            ) { Text(stringResource(R.string.issues_save)) }
        },
    ) { padding ->
        Box(Modifier.fillMaxSize().padding(padding)) {
            when {
                edit != null -> {
                    KeepDraft(edit.title to edit.body) { edit.keep() }
                    Column(
                        Modifier.fillMaxSize().imePadding().verticalScroll(rememberScrollState()).readable().padding(20.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        StaleBanner(loaded?.stale, loaded?.fetchedAt)
                        if (edit.restored) DraftNotice(onStartOver = {
                            val title = edit.title
                            val body = edit.body
                            edit.startOver()
                            draftDiscarded { edit.title = title; edit.body = body; edit.keep() }
                        })
                        OutlinedTextField(
                            value = edit.title, onValueChange = { edit.title = it.replace("\n", " ") }, label = { Text(stringResource(R.string.issues_title)) },
                            maxLines = 4, modifier = Modifier.fillMaxWidth(),
                        )
                        MarkdownEditor(edit.body, { edit.body = it }, stringResource(R.string.issues_body_placeholder), repository, minLines = 10, onWeb = { edit.keep(); main.webLink = "${Hosts.web}/$repository/issues/$number" })
                    }
                }
                state.problem != null -> EmptyState(TentakoIcons.CloudOff, state.problem!!.message(), action = stringResource(R.string.retry)) { model.load(refresh = true) }
                else -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { TentakoLoader() }
            }
        }
    }
}
