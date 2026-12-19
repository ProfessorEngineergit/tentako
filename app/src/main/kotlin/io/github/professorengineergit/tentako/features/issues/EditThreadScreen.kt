package io.github.professorengineergit.tentako.features.issues

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import io.github.professorengineergit.tentako.R
import io.github.professorengineergit.tentako.data.AppGraph
import io.github.professorengineergit.tentako.data.Demo
import io.github.professorengineergit.tentako.ui.EmptyState
import io.github.professorengineergit.tentako.ui.MainViewModel
import io.github.professorengineergit.tentako.ui.Problem
import io.github.professorengineergit.tentako.ui.ScreenScaffold
import io.github.professorengineergit.tentako.ui.TentakoIcons
import io.github.professorengineergit.tentako.ui.problem
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.delay

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun EditThreadScreen(repository: String, number: Int, main: MainViewModel) {
    val context = LocalContext.current
    var original by remember { mutableStateOf<IssuesParsing.RawIssue?>(null) }
    var problem by remember { mutableStateOf<Problem?>(null) }
    var attempt by remember { mutableIntStateOf(0) }
    LaunchedEffect(attempt) {
        problem = null
        try {
            original = if (AppGraph.session.demo) Demo.thread(repository, number, null).let { IssuesParsing.RawIssue(it.title, it.body, "demo", it.author) }
            else AppGraph.api.read("/repos/$repository/issues/$number", refresh = true) { IssuesParsing.parseIssue(it) }.value
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            problem = e.problem(context)
        }
    }
    val titleKey = "issues:edit:$repository#$number:title"
    val bodyKey = "issues:edit:$repository#$number:body"
    ScreenScaffold(
        stringResource(R.string.issues_edit_thread), main, subtitle = "$repository #$number",
        actions = {
            val o = original
            if (o != null) EditSave(repository, number, o, titleKey, bodyKey, main)
        },
    ) { padding ->
        val o = original
        Box(Modifier.fillMaxSize().padding(padding)) {
            when {
                o == null && problem != null -> EmptyState(TentakoIcons.CloudOff, problem!!.message(), action = stringResource(R.string.retry)) { attempt++ }
                o == null -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { LoadingIndicator() }
                else -> EditFields(o, titleKey, bodyKey)
            }
        }
    }
}

/** texts live in drafts so the save button and fields share them */
private object EditState {
    val texts = androidx.compose.runtime.mutableStateMapOf<String, String>()
}

@Composable
private fun EditFields(original: IssuesParsing.RawIssue, titleKey: String, bodyKey: String) {
    var title by rememberSaveable { mutableStateOf(AppGraph.drafts.get(titleKey).ifEmpty { original.title }) }
    var body by rememberSaveable { mutableStateOf(AppGraph.drafts.get(bodyKey).ifEmpty { original.body }) }
    LaunchedEffect(title, body) {
        EditState.texts[titleKey] = title
        EditState.texts[bodyKey] = body
        delay(300)
        AppGraph.drafts.put(titleKey, if (title == original.title) "" else title)
        AppGraph.drafts.put(bodyKey, if (body == original.body) "" else body)
    }
    Column(
        Modifier.fillMaxSize().imePadding().verticalScroll(rememberScrollState()).padding(20.dp).widthIn(max = 840.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        OutlinedTextField(
            value = title, onValueChange = { title = it.replace("\n", " ") }, label = { Text(stringResource(R.string.issues_title)) },
            singleLine = true, modifier = Modifier.fillMaxWidth(),
        )
        MarkdownEditor(body, { body = it }, stringResource(R.string.issues_body_placeholder), minLines = 10)
    }
}

@Composable
private fun EditSave(repository: String, number: Int, original: IssuesParsing.RawIssue, titleKey: String, bodyKey: String, main: MainViewModel) {
    val title = EditState.texts[titleKey] ?: original.title
    val body = EditState.texts[bodyKey] ?: original.body
    val changed = title.trim() != original.title.trim() || body != original.body
    TextButton(
        onClick = {
            AppGraph.drafts.put(titleKey, "")
            AppGraph.drafts.put(bodyKey, "")
            EditState.texts.remove(titleKey)
            EditState.texts.remove(bodyKey)
            IssuesStore.change(Change.EditThread(repository, number, title.trim(), body), R.string.issues_snack_edit_saved)
            main.back()
        },
        enabled = changed && title.isNotBlank(),
    ) { Text(stringResource(R.string.issues_save)) }
}
