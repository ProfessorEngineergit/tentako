package io.github.professorengineergit.tentako.features.issues

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItem
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import io.github.professorengineergit.tentako.R
import io.github.professorengineergit.tentako.core.GitHubApi
import io.github.professorengineergit.tentako.core.GitHubException
import io.github.professorengineergit.tentako.data.AppGraph
import io.github.professorengineergit.tentako.ui.EmptyState
import io.github.professorengineergit.tentako.ui.LabelChip
import io.github.professorengineergit.tentako.ui.MainViewModel
import io.github.professorengineergit.tentako.ui.MarkdownText
import io.github.professorengineergit.tentako.ui.Problem
import io.github.professorengineergit.tentako.ui.Route
import io.github.professorengineergit.tentako.ui.ScreenScaffold
import io.github.professorengineergit.tentako.ui.TentakoIcons
import io.github.professorengineergit.tentako.ui.problem
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.delay
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

data class Templates(val templates: List<IssueTemplate>, val config: TemplateConfig)

private const val TEMPLATE_DIR = ".github/ISSUE_TEMPLATE"

/** via the contents API; no folder = no templates */
suspend fun loadTemplates(repository: String): Templates {
    if (AppGraph.session.demo) return IssuesDemo.templates()
    val names = try {
        AppGraph.api.read("/repos/$repository/contents/$TEMPLATE_DIR") { IssuesParsing.parseDirectory(it) }.value
    } catch (e: GitHubException) {
        if (e.code == 404) return Templates(emptyList(), TemplateConfig()) else throw e
    }
    suspend fun raw(name: String) = AppGraph.api.read("/repos/$repository/contents/$TEMPLATE_DIR/$name", accept = GitHubApi.RAW) { it }.value
    val config = names.firstOrNull { it.lowercase() == "config.yml" || it.lowercase() == "config.yaml" }
        ?.let { runCatching { IssueForms.parseConfig(raw(it)) }.getOrNull() } ?: TemplateConfig()
    val templates = names.filter(IssueForms::isTemplateFile).mapNotNull { name -> runCatching { IssueForms.parseTemplate(name, raw(name)) }.getOrNull() }
    return Templates(templates, config)
}

/** draft per repo + template */
@Serializable
private data class NewDraft(
    val title: String = "",
    val body: String = "",
    val text: Map<String, String> = emptyMap(),
    val chosen: Map<String, Set<Int>> = emptyMap(),
    val labels: List<String> = emptyList(),
    val assignees: List<String> = emptyList(),
    val milestone: Int? = null,
    val milestoneTitle: String? = null,
    val type: String? = null,
)

private val draftJson = Json { ignoreUnknownKeys = true }

/** template picker first, then the form. Nothing is created until Create is tapped */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun NewIssueScreen(repository: String, params: Map<String, String>, main: MainViewModel) {
    val context = LocalContext.current
    var loaded by remember { mutableStateOf<Templates?>(null) }
    var problem by remember { mutableStateOf<Problem?>(null) }
    var attempt by remember { mutableIntStateOf(0) }
    // "" = blank issue, null = not chosen yet
    var chosen by rememberSaveable { mutableStateOf(params["template"]) }
    LaunchedEffect(attempt) {
        problem = null
        try {
            val t = loadTemplates(repository)
            loaded = t
            if (chosen == null && t.templates.isEmpty() && t.config.contactLinks.isEmpty()) chosen = ""
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            problem = e.problem(context)
        }
    }
    ScreenScaffold(stringResource(R.string.issues_new), main, subtitle = repository) { padding ->
        val t = loaded
        Box(Modifier.fillMaxSize().padding(padding).imePadding()) {
            when {
                t == null && problem != null -> EmptyState(TentakoIcons.CloudOff, problem!!.message(), action = stringResource(R.string.retry)) { attempt++ }
                t == null -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { LoadingIndicator() }
                chosen == null -> Chooser(t, main) { chosen = it }
                else -> {
                    val template = t.templates.firstOrNull { it.file.equals(chosen, ignoreCase = true) }
                    IssueEditor(repository, template, params, main)
                }
            }
        }
    }
}

@Composable
private fun Chooser(t: Templates, main: MainViewModel, onPick: (String) -> Unit) {
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
        t.templates.forEach { template ->
            ListItem(
                headlineContent = { Text(template.name) },
                supportingContent = template.about.takeIf { it.isNotBlank() }?.let { { Text(it) } },
                trailingContent = { Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null) },
                modifier = Modifier.clickable { onPick(template.file) },
            )
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
        }
        if (t.config.blankIssuesEnabled || t.templates.isEmpty()) {
            ListItem(
                headlineContent = { Text(stringResource(R.string.issues_blank_issue)) },
                supportingContent = { Text(stringResource(R.string.issues_blank_issue_text)) },
                modifier = Modifier.clickable { onPick("") },
            )
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
        }
        t.config.contactLinks.forEach { link ->
            ListItem(
                headlineContent = { Text(link.name) },
                supportingContent = link.about.takeIf { it.isNotBlank() }?.let { { Text(it) } },
                trailingContent = { Icon(TentakoIcons.OpenInNew, stringResource(R.string.open_in_web)) },
                modifier = Modifier.clickable { main.openLink(link.url) },
            )
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
        }
    }
}

@Composable
private fun IssueEditor(repository: String, template: IssueTemplate?, params: Map<String, String>, main: MainViewModel) {
    val key = "issues:new:$repository:${template?.file.orEmpty()}"
    val start = remember(key) {
        AppGraph.drafts.get(key).takeIf { it.isNotBlank() }?.let { runCatching { draftJson.decodeFromString<NewDraft>(it) }.getOrNull() }
            ?: NewDraft(
                title = params["title"] ?: template?.title.orEmpty(),
                body = params["body"] ?: template?.body.orEmpty(),
                text = template?.let { IssueForms.initialValues(it.form).text }.orEmpty(),
                chosen = template?.let { IssueForms.initialValues(it.form).chosen }.orEmpty(),
                labels = (template?.labels.orEmpty() + params["labels"]?.split(',')?.map { it.trim() }.orEmpty()).filter { it.isNotEmpty() }.distinct(),
                assignees = template?.assignees.orEmpty(),
                type = template?.type,
            )
    }
    var draft by remember(key) { mutableStateOf(start) }
    var preview by rememberSaveable { mutableStateOf(false) }
    var picker by remember { mutableStateOf<Picker?>(null) }
    var sending by remember { mutableStateOf<String?>(null) }
    var sentDraft by remember { mutableStateOf<NewDraft?>(null) }
    val permission by produceState(IssuesStore.knownPermission(repository)) { value = runCatching { IssuesStore.permission(repository) }.getOrDefault(value) }
    LaunchedEffect(draft) {
        delay(300)
        if (sending == null) AppGraph.drafts.put(key, if (draft == start && draft.title.isBlank()) "" else draftJson.encodeToString(NewDraft.serializer(), draft))
    }
    val form = template?.form.orEmpty()
    val values = FormValues(draft.text, draft.chosen)
    val body = if (template?.isForm == true) IssueForms.buildBody(form, values) else draft.body
    val missing = if (template?.isForm == true) IssueForms.missing(form, values) else emptyList()

    sending?.let { id ->
        CreateProgress(repository, id, draft.title, main, onDiscard = {
            sentDraft?.let { AppGraph.drafts.put(key, draftJson.encodeToString(NewDraft.serializer(), it)) }
            sending = null
        })
        return
    }

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp).widthIn(max = 840.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        template?.let { Text(it.name, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary) }
        OutlinedTextField(
            value = draft.title, onValueChange = { draft = draft.copy(title = it.replace("\n", " ")) },
            label = { Text(stringResource(R.string.issues_title)) }, singleLine = true, modifier = Modifier.fillMaxWidth(),
        )
        if (template?.isForm == true) {
            SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                SegmentedButton(!preview, { preview = false }, SegmentedButtonDefaults.itemShape(0, 2)) { Text(stringResource(R.string.write)) }
                SegmentedButton(preview, { preview = true }, SegmentedButtonDefaults.itemShape(1, 2)) { Text(stringResource(R.string.preview)) }
            }
            if (preview) MarkdownText(body)
            else form.forEach { element -> FormField(element, values) { draft = draft.copy(text = it.text, chosen = it.chosen) } }
        } else {
            MarkdownEditor(draft.body, { draft = draft.copy(body = it) }, stringResource(R.string.issues_body_placeholder), minLines = 10)
        }

        if (permission.canTriage) {
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            Field(stringResource(R.string.issues_labels), { picker = Picker.LABELS }) {
                if (draft.labels.isEmpty()) Text(stringResource(R.string.issues_none_yet), color = MaterialTheme.colorScheme.onSurfaceVariant)
                else FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) { draft.labels.forEach { LabelChip(it, "888888") } }
            }
            Field(stringResource(R.string.issues_assignees), { picker = Picker.ASSIGNEES }) {
                Text(draft.assignees.joinToString(", ").ifEmpty { stringResource(R.string.issues_no_one) })
            }
            Field(stringResource(R.string.issues_milestone), { picker = Picker.MILESTONE }) {
                Text(draft.milestoneTitle ?: stringResource(R.string.issues_no_milestone))
            }
            Field(stringResource(R.string.issues_type), { picker = Picker.TYPE }) {
                Text(draft.type ?: stringResource(R.string.issues_no_type))
            }
        }
        if (missing.isNotEmpty()) {
            Text(stringResource(R.string.issues_required_missing, missing.joinToString(", ")), color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
        }
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(
                if (draft.title.isBlank()) "" else stringResource(R.string.draft_saved),
                style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.weight(1f),
            )
            Button(
                enabled = draft.title.isNotBlank() && missing.isEmpty(),
                onClick = {
                    val change = Change.Create(
                        repository, draft.title.trim(), body,
                        labels = if (permission.canTriage || template != null) draft.labels else emptyList(),
                        assignees = if (permission.canTriage || template != null) draft.assignees else emptyList(),
                        milestone = draft.milestone.takeIf { permission.canTriage },
                        issueType = draft.type.takeIf { permission.canTriage },
                    )
                    sentDraft = draft
                    AppGraph.drafts.put(key, "")
                    val pending = IssuesStore.change(change, R.string.issues_snack_creating, undo = false)
                    if (pending == null) {
                        // demo: pretend it was created
                        main.back()
                        main.navigate(Route.Thread(repository, 100, change.title))
                    } else sending = pending.id
                },
            ) {
                Icon(Icons.AutoMirrored.Filled.Send, null)
                Text(stringResource(R.string.issues_create), Modifier.padding(start = 8.dp))
            }
        }
    }

    when (picker) {
        Picker.LABELS -> LabelPicker(repository, draft.labels.toSet(), onDone = { picker = null; draft = draft.copy(labels = it.map { l -> l.name }) }, onDismiss = { picker = null })
        Picker.ASSIGNEES -> AssigneePicker(repository, draft.assignees.toSet(), onDone = { picker = null; draft = draft.copy(assignees = it.map { p -> p.login }) }, onDismiss = { picker = null })
        Picker.MILESTONE -> MilestonePicker(repository, draft.milestone, onDone = { picker = null; draft = draft.copy(milestone = it?.number, milestoneTitle = it?.title) }, onDismiss = { picker = null })
        Picker.TYPE -> TypePicker(repository, emptyList(), draft.type, onDone = { picker = null; draft = draft.copy(type = it?.name) }, onDismiss = { picker = null })
        null -> {}
    }
}

@Composable
private fun Field(title: String, onClick: () -> Unit, content: @Composable () -> Unit) {
    Column(Modifier.fillMaxWidth().clickable(role = Role.Button, onClick = onClick).padding(vertical = 4.dp)) {
        Text(title, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
        content()
    }
}

@Composable
private fun FormField(element: FormElement, values: FormValues, onChange: (FormValues) -> Unit) {
    @Composable
    fun Label(text: String, required: Boolean, description: String?) {
        Text(text + if (required) " *" else "", style = MaterialTheme.typography.titleSmall)
        if (!description.isNullOrBlank()) MarkdownText(description)
    }
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        when (element) {
            is FormElement.Markdown -> MarkdownText(element.value)
            is FormElement.Input -> {
                Label(element.label, element.required, element.description)
                OutlinedTextField(
                    value = values.text[element.id].orEmpty(), onValueChange = { onChange(values.copy(text = values.text + (element.id to it))) },
                    placeholder = element.placeholder?.let { { Text(it) } }, singleLine = true, modifier = Modifier.fillMaxWidth(),
                )
            }
            is FormElement.Textarea -> {
                Label(element.label, element.required, element.description)
                OutlinedTextField(
                    value = values.text[element.id].orEmpty(), onValueChange = { onChange(values.copy(text = values.text + (element.id to it))) },
                    placeholder = element.placeholder?.let { { Text(it) } }, minLines = 4, modifier = Modifier.fillMaxWidth(),
                    textStyle = if (element.render != null) MaterialTheme.typography.bodyMedium.copy(fontFamily = androidx.compose.ui.text.font.FontFamily.Monospace)
                    else MaterialTheme.typography.bodyLarge,
                )
            }
            is FormElement.Dropdown -> {
                Label(element.label, element.required, element.description)
                val picked = values.chosen[element.id].orEmpty()
                element.options.forEachIndexed { i, option ->
                    val on = i in picked
                    val pick = {
                        val next = if (element.multiple) (if (on) picked - i else picked + i) else setOf(i)
                        onChange(values.copy(chosen = values.chosen + (element.id to next)))
                    }
                    Row(
                        Modifier.fillMaxWidth().then(
                            if (element.multiple) Modifier.toggleable(on, role = Role.Checkbox) { pick() } else Modifier.selectable(on, role = Role.RadioButton) { pick() },
                        ).padding(vertical = 2.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        if (element.multiple) Checkbox(on, null) else RadioButton(on, null)
                        Text(option, Modifier.padding(start = 8.dp))
                    }
                }
            }
            is FormElement.Checkboxes -> {
                Label(element.label, false, element.description)
                val ticked = values.chosen[element.id].orEmpty()
                element.options.forEachIndexed { i, option ->
                    val on = i in ticked
                    Row(
                        Modifier.fillMaxWidth().toggleable(on, role = Role.Checkbox) {
                            onChange(values.copy(chosen = values.chosen + (element.id to (if (on) ticked - i else ticked + i))))
                        }.padding(vertical = 2.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Checkbox(on, null)
                        Text(option.label + if (option.required) " *" else "", Modifier.padding(start = 8.dp))
                    }
                }
            }
        }
    }
}

/** waits for the outbox, then opens the new issue. Refused/unclear -> user retries or takes the text back */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun CreateProgress(repository: String, id: String, title: String, main: MainViewModel, onDiscard: () -> Unit) {
    val items by AppGraph.outbox.state.collectAsState()
    val online by AppGraph.connectivity.state.collectAsState()
    val item = items.firstOrNull { it.id == id }
    LaunchedEffect(item == null) {
        if (item != null) return@LaunchedEffect
        val me = runCatching { AppGraph.api.viewer() }.getOrNull()
        val number = runCatching {
            AppGraph.api.read("/repos/$repository/issues?" + (me?.let { "creator=$it&" } ?: "") + "state=all&sort=created&direction=desc&per_page=10", refresh = true) {
                IssuesParsing.parseIssueNumbers(it)
            }.value.firstOrNull { it.second == title.trim() }?.first
        }.getOrNull()
        main.back()
        if (number != null) main.navigate(Route.Thread(repository, number, title))
        else main.navigate(IssuesFeature.screen(repository, "issues", "is:issue author:@me sort:created-desc"))
    }
    Column(Modifier.fillMaxSize().padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterVertically)) {
        when {
            item?.error != null -> {
                Text(stringResource(R.string.pending_failed, item.error), color = MaterialTheme.colorScheme.error)
                Row {
                    TextButton(onClick = { IssuesStore.retry(id) }) { Text(stringResource(R.string.retry)) }
                    TextButton(onClick = { IssuesStore.discard(id); onDiscard() }) { Text(stringResource(R.string.back_to_draft)) }
                }
            }
            !online.online -> {
                Text(stringResource(R.string.issues_create_offline))
                TextButton(onClick = { main.back() }) { Text(stringResource(R.string.issues_leave)) }
            }
            else -> {
                LoadingIndicator()
                Text(stringResource(R.string.issues_creating))
            }
        }
    }
}
