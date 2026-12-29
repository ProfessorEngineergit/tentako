package io.github.professorengineergit.tentako.features.people

import io.github.professorengineergit.tentako.core.Hosts
import android.net.Uri
import io.github.professorengineergit.tentako.ui.oneLine
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.FilterChip
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.professorengineergit.tentako.R
import io.github.professorengineergit.tentako.data.AppGraph
import io.github.professorengineergit.tentako.features.issues.MarkdownField
import io.github.professorengineergit.tentako.features.people.markdown.Emoji
import io.github.professorengineergit.tentako.features.repos.ReadableWidth
import io.github.professorengineergit.tentako.ui.MainViewModel
import io.github.professorengineergit.tentako.ui.MarkdownText
import io.github.professorengineergit.tentako.ui.Problem
import io.github.professorengineergit.tentako.ui.problem
import io.github.professorengineergit.tentako.ui.rememberConfirm
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** drafts survive closing the app. [params] from a link: category, title, body */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun NewDiscussionScreen(repository: String, main: MainViewModel, params: Map<String, String> = emptyMap()) {
    val categories = rememberLoader("categories:$repository") { PeopleApi.categories(repository, it) }
    val categoryState by categories.state.collectAsStateWithLifecycle()
    val cats = categoryState.loaded?.value.orEmpty()
    val prefix = "discussion:new:$repository"
    var category by rememberSaveable { mutableStateOf(AppGraph.drafts.get("$prefix:category").ifEmpty { null }) }
    var title by rememberSaveable { mutableStateOf(AppGraph.drafts.get("$prefix:title").ifEmpty { params["title"].orEmpty() }) }
    var body by rememberSaveable { mutableStateOf(AppGraph.drafts.get("$prefix:body").ifEmpty { params["body"].orEmpty() }) }
    var restored by rememberSaveable { mutableStateOf(listOf("title", "body").any { AppGraph.drafts.get("$prefix:$it").isNotBlank() }) }
    var asked by rememberSaveable { mutableStateOf(params["category"]) }
    LaunchedEffect(cats) {
        if (asked == null || cats.isEmpty()) return@LaunchedEffect
        cats.firstOrNull { it.slug == asked }?.let { category = it.id }
        asked = null
    }
    var preview by rememberSaveable { mutableStateOf(false) }
    // not kept over a rotation, that ends the request too
    var sending by remember { mutableStateOf(false) }
    val left = remember { booleanArrayOf(false) }
    var problem by remember { mutableStateOf<Problem?>(null) }
    val scope = rememberCoroutineScope()
    fun saveDraft() {
        AppGraph.drafts.put("$prefix:category", category.orEmpty())
        AppGraph.drafts.put("$prefix:title", title)
        AppGraph.drafts.put("$prefix:body", body)
    }
    LaunchedEffect(category, title, body) {
        delay(300)
        if (!left[0]) saveDraft()
    }
    fun clearDraft() {
        left[0] = true
        listOf("category", "title", "body").forEach { AppGraph.drafts.put("$prefix:$it", "") }
    }
    // the API cannot create one
    val poll = cats.any { it.id == category && it.name.contains("poll", ignoreCase = true) }

    fun create() {
        val cat = category ?: return
        if (sending || left[0]) return
        sending = true
        problem = null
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

    val confirm = rememberConfirm()
    EditorScaffold(
        stringResource(R.string.people_new_discussion), main, dirty = title.isNotBlank() || body.isNotBlank(),
        actionLabel = stringResource(R.string.people_start_discussion),
        actionEnabled = !sending && !poll && category != null && title.isNotBlank() && body.isNotBlank(),
        // stays open until the repository is known
        onAction = { confirm.send { create() }; false },
        onDiscard = ::clearDraft,
        onKeep = ::saveDraft,
    ) { padding ->
        Column(
            Modifier.fillMaxSize().padding(padding).imePadding().verticalScroll(rememberScrollState()).wrapContentWidth().widthIn(max = ReadableWidth).padding(horizontal = 16.dp).padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (restored) DraftRestored {
                title = params["title"].orEmpty()
                body = params["body"].orEmpty()
                restored = false
            }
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
            when {
                cats.isNotEmpty() -> Unit
                categoryState.problem != null -> Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(categoryState.problem!!.message(), color = MaterialTheme.colorScheme.error, modifier = Modifier.weight(1f))
                    TextButton(onClick = { categories.load(true) }) { Text(stringResource(R.string.retry)) }
                }
                categoryState.loading -> LinearProgressIndicator(Modifier.fillMaxWidth())
                else -> Text(stringResource(R.string.people_no_categories), color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            problem?.let { Text(it.message(), color = MaterialTheme.colorScheme.error) }
            if (poll) {
                Text(stringResource(R.string.people_polls_on_web), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            OutlinedTextField(
                title, { title = it.oneLine() }, label = { Text(stringResource(R.string.people_title)) }, singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
            SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                SegmentedButton(selected = !preview, onClick = { preview = false }, shape = SegmentedButtonDefaults.itemShape(0, 2)) { Text(stringResource(R.string.write)) }
                SegmentedButton(selected = preview, onClick = { preview = true }, shape = SegmentedButtonDefaults.itemShape(1, 2)) { Text(stringResource(R.string.preview)) }
            }
            if (preview) {
                Box(Modifier.fillMaxWidth().padding(vertical = 8.dp)) {
                    if (body.isBlank()) Text(stringResource(R.string.nothing_to_preview), color = MaterialTheme.colorScheme.onSurfaceVariant)
                    else MarkdownText(body, repository = repository, translate = false)
                }
            } else {
                MarkdownField(body, { body = it }, stringResource(R.string.people_body), repository, onWeb = {
                    saveDraft()
                    val slug = cats.firstOrNull { it.id == category }?.slug
                    main.webLink = "${Hosts.web}/$repository/discussions/new" + if (slug == null) "/choose" else "?category=" + Uri.encode(slug)
                }, minLines = 8)
            }
        }
    }
}
