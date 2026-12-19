package io.github.professorengineergit.tentako.features.people

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.professorengineergit.tentako.R
import io.github.professorengineergit.tentako.data.AppGraph
import io.github.professorengineergit.tentako.features.people.markdown.Emoji
import io.github.professorengineergit.tentako.ui.MainViewModel
import io.github.professorengineergit.tentako.ui.MarkdownText
import io.github.professorengineergit.tentako.ui.Problem
import io.github.professorengineergit.tentako.ui.problem
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** drafts survive closing the app */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun NewDiscussionScreen(repository: String, main: MainViewModel) {
    val categories = rememberLoader("categories:$repository") { PeopleApi.categories(repository, it) }
    val cats = categories.state.collectAsStateWithLifecycle().value.loaded?.value.orEmpty()
    val prefix = "discussion:new:$repository"
    var category by rememberSaveable { mutableStateOf(AppGraph.drafts.get("$prefix:category").ifEmpty { null }) }
    var title by rememberSaveable { mutableStateOf(AppGraph.drafts.get("$prefix:title")) }
    var body by rememberSaveable { mutableStateOf(AppGraph.drafts.get("$prefix:body")) }
    var preview by rememberSaveable { mutableStateOf(false) }
    var sending by rememberSaveable { mutableStateOf(false) }
    var problem by androidx.compose.runtime.remember { mutableStateOf<Problem?>(null) }
    val scope = rememberCoroutineScope()
    LaunchedEffect(category, title, body) {
        delay(300)
        AppGraph.drafts.put("$prefix:category", category.orEmpty())
        AppGraph.drafts.put("$prefix:title", title)
        AppGraph.drafts.put("$prefix:body", body)
    }
    fun clearDraft() = listOf("category", "title", "body").forEach { AppGraph.drafts.put("$prefix:$it", "") }

    fun create() {
        val cat = category ?: return
        sending = true
        scope.launch {
            try {
                val id = PeopleApi.repositoryId(repository)
                PeopleWrites.graphql(
                    PeopleBodies.createDiscussion(id, cat, title, body), "discussion-create:$repository",
                    R.string.people_snack_discussion_creating, idempotent = false,
                    onUndo = {
                        AppGraph.drafts.put("$prefix:category", cat)
                        AppGraph.drafts.put("$prefix:title", title)
                        AppGraph.drafts.put("$prefix:body", body)
                    },
                )
                clearDraft()
                main.back()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                problem = e.problem(AppGraph.context)
            } finally {
                sending = false
            }
        }
    }

    EditorScaffold(
        stringResource(R.string.people_new_discussion), main, dirty = title.isNotBlank() || body.isNotBlank(),
        actionLabel = stringResource(R.string.people_start_discussion),
        actionEnabled = !sending && category != null && title.isNotBlank() && body.isNotBlank(),
        onAction = ::create,
        onDiscard = ::clearDraft,
    ) { padding ->
        Column(
            Modifier.fillMaxSize().padding(padding).imePadding().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp).padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(repository, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(stringResource(R.string.people_category), style = MaterialTheme.typography.titleSmall)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                cats.forEach { c ->
                    FilterChip(
                        selected = category == c.id, onClick = { category = c.id },
                        label = { Text(listOfNotNull(c.emoji?.let(Emoji::replace), c.name).joinToString(" ")) },
                    )
                }
            }
            if (cats.any { it.id == category && it.name.contains("poll", ignoreCase = true) }) {
                Text(stringResource(R.string.people_polls_on_web), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            OutlinedTextField(
                title, { title = it }, label = { Text(stringResource(R.string.people_title)) }, singleLine = true,
                modifier = Modifier.fillMaxWidth().widthIn(max = 840.dp),
            )
            SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                SegmentedButton(selected = !preview, onClick = { preview = false }, shape = SegmentedButtonDefaults.itemShape(0, 2)) { Text(stringResource(R.string.write)) }
                SegmentedButton(selected = preview, onClick = { preview = true }, shape = SegmentedButtonDefaults.itemShape(1, 2)) { Text(stringResource(R.string.preview)) }
            }
            if (preview) {
                Box(Modifier.fillMaxWidth().padding(vertical = 8.dp)) {
                    if (body.isBlank()) Text(stringResource(R.string.nothing_to_preview), color = MaterialTheme.colorScheme.onSurfaceVariant)
                    else MarkdownText(body, repository = repository)
                }
            } else {
                OutlinedTextField(
                    body, { body = it }, minLines = 8, label = { Text(stringResource(R.string.people_body)) },
                    modifier = Modifier.fillMaxWidth().widthIn(max = 840.dp),
                )
            }
            problem?.let { Text(it.message(), color = MaterialTheme.colorScheme.error) }
        }
    }
}
