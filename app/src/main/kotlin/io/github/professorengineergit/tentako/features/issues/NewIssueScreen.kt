package io.github.professorengineergit.tentako.features.issues

import io.github.professorengineergit.tentako.data.Session
import io.github.professorengineergit.tentako.ui.oneLine
import io.github.professorengineergit.tentako.core.Hosts
import androidx.compose.runtime.MutableState
import androidx.activity.compose.BackHandler
import io.github.professorengineergit.tentako.ui.rememberConfirm
import android.net.Uri
import androidx.annotation.StringRes
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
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
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import io.github.professorengineergit.tentako.R
import io.github.professorengineergit.tentako.core.GitHubApi
import io.github.professorengineergit.tentako.core.GitHubException
import io.github.professorengineergit.tentako.core.Loaded
import io.github.professorengineergit.tentako.data.AppGraph
import io.github.professorengineergit.tentako.features.repos.LoadModel
import io.github.professorengineergit.tentako.ui.EmptyState
import io.github.professorengineergit.tentako.ui.LabelChip
import io.github.professorengineergit.tentako.ui.MainViewModel
import io.github.professorengineergit.tentako.ui.MarkdownText
import io.github.professorengineergit.tentako.ui.Route
import io.github.professorengineergit.tentako.ui.ScreenScaffold
import io.github.professorengineergit.tentako.ui.Snack
import io.github.professorengineergit.tentako.ui.Snacks
import io.github.professorengineergit.tentako.ui.TentakoIcons
import io.github.professorengineergit.tentako.ui.TentakoLoader
import io.github.professorengineergit.tentako.ui.grouped
import io.github.professorengineergit.tentako.ui.problem
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/** [failed]: file names that could not be read, they exist but are not in [templates] */
data class Templates(val templates: List<IssueTemplate>, val config: TemplateConfig, val failed: List<String> = emptyList())

private const val TEMPLATE_DIR = ".github/ISSUE_TEMPLATE"

/** via the contents API. A repository without a folder uses the one of its owner's `.github` repository, like the website */
suspend fun loadTemplates(repository: String, refresh: Boolean = false): Templates {
    if (AppGraph.session.demo) return IssuesDemo.templates()
    val shared = repository.substringBefore('/') + "/.github"
    return templatesIn(repository, refresh) ?: (if (shared != repository) templatesIn(shared, refresh) else null) ?: Templates(emptyList(), TemplateConfig())
}

private suspend fun <T> orNullIfMissing(block: suspend () -> T): T? = try {
    block()
} catch (e: GitHubException) {
    if (e.code == 404) null else throw e
}

private suspend fun templatesIn(repository: String, refresh: Boolean): Templates? = coroutineScope {
    val names = orNullIfMissing { AppGraph.api.read("/repos/$repository/contents/$TEMPLATE_DIR", refresh) { IssuesParsing.parseDirectory(it) }.value } ?: return@coroutineScope null
    val raw = names.filter { IssueForms.isTemplateFile(it) || it.lowercase() in setOf("config.yml", "config.yaml") }.map { name ->
        async {
            name to try {
                AppGraph.api.read("/repos/$repository/contents/$TEMPLATE_DIR/${Uri.encode(name)}", refresh, accept = GitHubApi.RAW) { it }.value
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                null
            }
        }
    }.awaitAll()
    val (configs, files) = raw.partition { !IssueForms.isTemplateFile(it.first) }
    val config = configs.firstNotNullOfOrNull { it.second }?.let { runCatching { IssueForms.parseConfig(it) }.getOrNull() } ?: TemplateConfig()
    val parsed = files.map { (name, text) -> name to text?.let { runCatching { IssueForms.parseTemplate(name, it) }.getOrNull() } }
    Templates(parsed.mapNotNull { it.second }, config, parsed.filter { it.second == null }.map { it.first })
}

/** draft per repo + template */
@Serializable
internal data class NewDraft(
    val title: String = "",
    val body: String = "",
    val text: Map<String, String> = emptyMap(),
    val chosen: Map<String, Set<Int>> = emptyMap(),
    val labels: List<String> = emptyList(),
    val assignees: List<String> = emptyList(),
    val milestone: Int? = null,
    val milestoneTitle: String? = null,
    val type: String? = null,
    /** see [stamp], null in drafts from before 1.6 */
    val template: Int? = null,
    /** the answers with their questions, readable without the form they were written in */
    val rendered: String? = null,
    /** names of the chosen options, their places may move */
    val picked: Map<String, List<String>> = emptyMap(),
    /** kept as text although the template is a form */
    val plain: Boolean = false,
)

/** what is stored besides what was typed */
internal fun NewDraft.rendered(form: List<FormElement>): NewDraft =
    if (form.isEmpty() || plain) this
    else copy(rendered = IssueForms.buildBody(form, FormValues(text, chosen)), picked = IssueForms.names(form, chosen))

/** same words and choices, whatever the template was */
internal fun NewDraft.same(other: NewDraft): Boolean = bare() == other.bare()

private fun NewDraft.bare() = copy(template = null, rendered = null, picked = emptyMap())

/** the whole draft in one text, for when its form is gone */
internal fun NewDraft.asText(): NewDraft {
    val answers = rendered ?: text.values.filter { it.isNotBlank() }.joinToString("\n\n")
    if (plain || answers.isBlank()) return this
    return copy(plain = true, rendered = answers, body = listOf(answers, body).filter { it.isNotBlank() }.joinToString("\n\n"))
}

/** [saved] as it opens. A form only shows its own fields, so after a change the answers are one text until somebody decides */
internal fun opened(saved: NewDraft, fresh: NewDraft, form: List<FormElement>): NewDraft = when {
    form.isEmpty() || saved.template == fresh.template -> saved
    saved.template != null -> saved.asText()
    saved.fits(form) -> saved.copy(template = fresh.template)
    else -> carryOver(saved, fresh, form)
}

/** into the last answer that shows pictures, or into the text */
internal fun NewDraft.withPictures(links: List<String>, form: List<FormElement>): NewDraft {
    val field = form.lastOrNull { it is FormElement.Textarea && it.render == null }
    fun added(to: String) = Attachments.placed(to, to.length, links).first
    return if (field == null) copy(body = added(body)) else copy(text = text + (field.id to added(text[field.id].orEmpty())))
}

private val draftJson = Json { ignoreUnknownKeys = true }

private fun draftKey(repository: String, template: IssueTemplate?) = "issues:new:$repository:${template?.file.orEmpty()}"

private fun savedDraft(key: String): NewDraft? =
    AppGraph.drafts.get(key).takeIf { it.isNotBlank() }?.let { runCatching { draftJson.decodeFromString<NewDraft>(it) }.getOrNull() }

/** written before drafts had a stamp, but every answer has its field and nothing would be out of sight */
internal fun NewDraft.fits(form: List<FormElement>): Boolean {
    val ids = form.map { it.id }.toSet()
    return template == null && body.isBlank() && text.all { (id, value) -> id in ids || value.isBlank() }
}

/** changes when the template's fields or text change */
internal fun IssueTemplate.stamp(): Int = listOf(form, body).hashCode()

/**
 * Puts a draft into a template that changed meanwhile. Answers stay with their field, text of removed
 * fields goes to the last text box, or below the form without one. Choices follow their name.
 */
internal fun carryOver(draft: NewDraft, fresh: NewDraft, form: List<FormElement>): NewDraft {
    // left alone as text, so the answers are still known one by one
    val whole = !draft.plain || (draft.rendered != null && draft.body.startsWith(draft.rendered))
    val picked = if (whole) draft.picked else emptyMap()
    val saved = draft.copy(
        body = if (draft.plain && whole) draft.body.removePrefix(draft.rendered.orEmpty()).trim() else draft.body,
        text = if (whole) draft.text else emptyMap(), plain = false, rendered = null, picked = emptyMap(),
    )
    val fields = form.filter { it is FormElement.Input || it is FormElement.Textarea }.map { it.id }.toSet()
    val homeless = saved.text.filter { (id, text) -> id !in fields && text.isNotBlank() }.values.toList()
    if (form.isEmpty()) {
        val old = (listOf(saved.body) + homeless).filter { it.isNotBlank() && it != fresh.body }
        return saved.copy(body = (listOf(fresh.body) + old).filter { it.isNotBlank() }.joinToString("\n\n"), text = emptyMap(), chosen = emptyMap(), template = fresh.template)
    }
    val lost = (listOf(saved.body) + homeless).filter { it.isNotBlank() }
    val text = (fresh.text + saved.text.filterKeys { it in fields }).toMutableMap()
    val last = form.lastOrNull { it is FormElement.Textarea }
    if (last != null && lost.isNotEmpty()) text[last.id] = (listOf(text[last.id].orEmpty()) + lost).filter { it.isNotBlank() }.joinToString("\n\n")
    // no box to put it in: stays visible below the form
    return saved.copy(body = if (last == null) lost.joinToString("\n\n") else "", text = text, chosen = fresh.chosen + IssueForms.places(form, picked), template = fresh.template)
}

/** a refused or undone issue comes back to a draft that may have been started anew */
internal fun mergeNewDraft(started: NewDraft, back: NewDraft): NewDraft {
    // answers to different forms only meet as text
    val apart = started.plain || back.plain || started.template != back.template
    val existing = if (apart) started.asText() else started
    val returned = if (apart) back.asText() else back
    val plain = existing.plain || returned.plain
    return joined(existing, returned).copy(
        template = existing.template ?: returned.template,
        plain = plain,
        rendered = if (plain) null else mergeDraft(existing.rendered.orEmpty(), returned.rendered.orEmpty()).ifBlank { null },
    )
}

private fun joined(existing: NewDraft, returned: NewDraft): NewDraft = returned.copy(
    title = existing.title.ifBlank { returned.title },
    body = mergeDraft(existing.body, returned.body),
    text = (existing.text.keys + returned.text.keys).associateWith { mergeDraft(existing.text[it].orEmpty(), returned.text[it].orEmpty()) },
    chosen = returned.chosen + existing.chosen.filterValues { it.isNotEmpty() },
    picked = returned.picked + existing.picked,
    labels = (returned.labels + existing.labels).distinct(),
    assignees = (returned.assignees + existing.assignees).distinct(),
    milestone = existing.milestone ?: returned.milestone,
    milestoneTitle = if (existing.milestone != null) existing.milestoneTitle else returned.milestoneTitle,
    type = existing.type ?: returned.type,
)

/** like [takeBack], for all fields of a new issue */
internal fun takeBackIssue(change: Change.Create, cancel: () -> Boolean): Boolean {
    val drafts = AppGraph.drafts
    // items from before the draft travelled along
    val key = change.draftKey ?: draftKey(change.repository, null)
    val returned = change.draft?.let { runCatching { draftJson.decodeFromString<NewDraft>(it) }.getOrNull() }
        ?: NewDraft(change.title, change.body, labels = change.labels, assignees = change.assignees, milestone = change.milestone, type = change.issueType)
    val before = drafts.get(key)
    val next = savedDraft(key)?.let { mergeNewDraft(it, returned) } ?: returned
    drafts.put(key, draftJson.encodeToString(NewDraft.serializer(), next))
    if (cancel()) return true
    drafts.put(key, before)
    return false
}

/** template picker first, then the form. Nothing is created until Create is tapped */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun NewIssueScreen(repository: String, params: Map<String, String>, main: MainViewModel) {
    val model = viewModel(key = "issues:templates:$repository") {
        LoadModel { refresh -> Loaded(loadTemplates(repository, refresh), System.currentTimeMillis(), null) }
    }
    val state by model.state.collectAsStateWithLifecycle()
    // "" = blank issue, null = not chosen yet
    var chosen by rememberSaveable { mutableStateOf(params["template"]) }
    // id in the outbox while it is being created
    val sending = rememberSaveable { mutableStateOf<String?>(null) }
    // back to the choice this came from. The editor keeps its draft when it goes
    val back = { chosen = null }.takeIf { chosen != null && params["template"] == null && sending.value == null }
    BackHandler(enabled = back != null) { back?.invoke() }
    ScreenScaffold(stringResource(R.string.issues_new), main, subtitle = repository, onUp = back) { padding ->
        val t = state.loaded?.value
        val problem = state.problem
        Box(Modifier.fillMaxSize().padding(padding).imePadding()) {
            when {
                t == null && problem != null -> EmptyState(TentakoIcons.CloudOff, problem.message(), action = stringResource(R.string.retry)) { model.load(refresh = true) }
                t == null -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { TentakoLoader() }
                else -> {
                    val file = chosen ?: if (t.templates.isEmpty() && t.config.contactLinks.isEmpty() && t.failed.isEmpty()) "" else null
                    val template = file?.let { f -> t.templates.firstOrNull { it.file.equals(f, ignoreCase = true) } }
                    // a link to a template that could not be read must not end in an empty form
                    if (file == null || (template == null && t.failed.any { it.equals(file, ignoreCase = true) })) {
                        Chooser(repository, t, main, onRetry = { model.load(refresh = true) }) { chosen = it }
                    } else IssueEditor(repository, template, params, main, sending)
                }
            }
        }
    }
}

@Composable
private fun Chooser(repository: String, t: Templates, main: MainViewModel, onRetry: () -> Unit, onPick: (String) -> Unit) {
    @Composable
    fun Supporting(template: IssueTemplate?, about: String) {
        // the editor stores it on its way out, after this is drawn
        val stored by AppGraph.drafts.changes.collectAsState()
        val draft = remember(template, stored) { savedDraft(draftKey(repository, template)) }
        Column {
            if (about.isNotBlank()) Text(about)
            if (draft != null) Text(
                listOf(stringResource(R.string.continue_draft), draft.title).filter { it.isNotBlank() }.joinToString(": "),
                color = MaterialTheme.colorScheme.primary, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
            )
        }
    }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).readable()) {
        if (t.failed.isNotEmpty()) Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(stringResource(R.string.issues_templates_missing, t.failed.joinToString(", ")), Modifier.weight(1f), color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium)
            TextButton(onClick = onRetry) { Text(stringResource(R.string.retry)) }
        }
        val blank = t.config.blankIssuesEnabled || t.templates.isEmpty()
        val count = t.templates.size + (if (blank) 1 else 0) + t.config.contactLinks.size
        val colors = ListItemDefaults.colors(containerColor = Color.Transparent)
        t.templates.forEachIndexed { i, template ->
            ListItem(
                headlineContent = { Text(template.name) },
                supportingContent = { Supporting(template, template.about) },
                trailingContent = { Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null) },
                colors = colors, modifier = Modifier.grouped(i, count).clickable { onPick(template.file) },
            )
        }
        if (blank) {
            ListItem(
                headlineContent = { Text(stringResource(R.string.issues_blank_issue)) },
                supportingContent = { Supporting(null, stringResource(R.string.issues_blank_issue_text)) },
                trailingContent = { Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null) },
                colors = colors, modifier = Modifier.grouped(t.templates.size, count).clickable { onPick("") },
            )
        }
        t.config.contactLinks.forEachIndexed { i, link ->
            ListItem(
                headlineContent = { Text(link.name) },
                supportingContent = link.about.takeIf { it.isNotBlank() }?.let { { Text(it) } },
                trailingContent = {
                    if (main.opensHere(link.url)) Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null)
                    else Icon(TentakoIcons.OpenInNew, stringResource(R.string.open_in_web))
                },
                colors = colors, modifier = Modifier.grouped(count - t.config.contactLinks.size + i, count).clickable { main.openLink(link.url) },
            )
        }
    }
}

@Composable
private fun IssueEditor(repository: String, template: IssueTemplate?, params: Map<String, String>, main: MainViewModel, sent: MutableState<String?>) {
    val key = draftKey(repository, template)
    val fresh = remember(key) {
        NewDraft(
            title = params["title"] ?: template?.title.orEmpty(),
            body = params["body"] ?: template?.body.orEmpty(),
            text = template?.let { t -> IssueForms.initialValues(t.form).text.mapValues { (id, value) -> params[id] ?: value } }.orEmpty(),
            chosen = template?.let { t -> IssueForms.initialValues(t.form).chosen + IssueForms.chosenBy(t.form, params) }.orEmpty(),
            labels = (template?.labels.orEmpty() + params["labels"]?.split(',')?.map { it.trim() }.orEmpty()).filter { it.isNotEmpty() }.distinct(),
            assignees = (template?.assignees.orEmpty() + params["assignees"]?.split(',')?.map { it.trim() }.orEmpty()).filter { it.isNotEmpty() }.distinct(),
            type = params["type"] ?: template?.type,
            template = template?.stamp(),
        )
    }
    val saved = remember(key) { savedDraft(key) }
    val form = template?.form.orEmpty()
    var draft by remember(key) { mutableStateOf(saved?.let { opened(it, fresh, form) } ?: fresh) }
    var notice by rememberSaveable(key) { mutableStateOf(saved != null) }
    var finished by remember { mutableStateOf(false) }
    var preview by rememberSaveable { mutableStateOf(false) }
    var picker by rememberSaveable { mutableStateOf<Picker?>(null) }
    var sending by sent
    // null until known. GitHub itself ignores labels and people from somebody who may not set them
    val permission by produceState(IssuesStore.knownPermission(repository).takeIf { it != Permission.NONE }) {
        value = try { IssuesStore.permission(repository) } catch (e: CancellationException) { throw e } catch (_: Exception) { value }
    }
    val guest = AppGraph.session.state.collectAsStateWithLifecycle().value == Session.Kind.GUEST
    val mayTriage = permission?.canTriage != false
    // whoever may not set labels gets those of the template all the same
    val byTemplate = template?.takeIf { it.labels.isNotEmpty() || it.assignees.isNotEmpty() || it.type != null }?.name.takeIf { permission?.canTriage != true }
    val repositoryId by produceState<String?>(null, repository, byTemplate) {
        if (byTemplate != null) value = try { IssuesStore.repositoryId(repository) } catch (e: CancellationException) { throw e } catch (_: Exception) { null }
    }
    // lowercase, null until loaded
    val repoLabels by produceState<List<LabelInfo>?>(null, repository) { value = runCatching { IssuesStore.labels(repository) }.getOrNull() }
    val known = repoLabels?.map { it.name.lowercase() }?.toSet()
    val untouched = draft.same(fresh)
    fun stored(draft: NewDraft) = draftJson.encodeToString(NewDraft.serializer(), draft.rendered(form))
    fun save() {
        if (sending == null && !finished) AppGraph.drafts.put(key, if (untouched) "" else stored(draft))
    }
    fun discard() {
        val old = draft
        draft = fresh
        notice = false
        draftDiscarded {
            draft = old
            AppGraph.drafts.put(key, stored(old))
        }
    }
    KeepDraft(draft) { save() }
    // a form somebody left as text is written like any other text
    val asForm = template?.isForm == true && !draft.plain
    val values = FormValues(draft.text, draft.chosen)
    val body = if (asForm) listOf(IssueForms.buildBody(form, values), draft.body).filter { it.isNotBlank() }.joinToString("\n\n") else draft.body
    val missing = if (asForm) IssueForms.missing(form, values) else emptyList()

    sending?.let { id ->
        CreateProgress(repository, id, key, main) {
            draft = savedDraft(key)?.let { opened(it, fresh, form) } ?: fresh
            notice = false
            sending = null
        }
        return
    }

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).readable().padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        val moved = draft.template != null && draft.template != fresh.template
        if (moved) TemplateChanged(
            onKeep = { draft = draft.copy(template = fresh.template); notice = false },
            onMerge = { draft = carryOver(draft, fresh, form); notice = false },
            onStartFresh = ::discard,
        ) else if (notice) DraftNotice(::discard)
        template?.let { Text(it.name, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary) }
        OutlinedTextField(
            value = draft.title, onValueChange = { draft = draft.copy(title = it.replace("\n", " ")) },
            label = { Text(stringResource(R.string.issues_title)) }, maxLines = 4, modifier = Modifier.fillMaxWidth(),
        )
        SimilarIssues(repository, draft.title) { save(); main.navigate(Route.Thread(repository, it.number, it.title)) }
        val onWeb = {
            save()
            main.webLink = "${Hosts.web}/$repository/issues/new" + template?.let { "?template=" + Uri.encode(it.file) }.orEmpty()
        }
        if (!Hosts.enterprise) ScreenshotButton(repository, body, onWeb) { draft = draft.withPictures(it, if (asForm) form else emptyList()) }
        if (asForm) {
            SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                SegmentedButton(!preview, { preview = false }, SegmentedButtonDefaults.itemShape(0, 2)) { Text(stringResource(R.string.write)) }
                SegmentedButton(preview, { preview = true }, SegmentedButtonDefaults.itemShape(1, 2)) { Text(stringResource(R.string.preview)) }
            }
            if (preview) MarkdownText(body, translate = false)
            else {
                form.forEach { element -> FormField(element, values, repository, onWeb) { draft = draft.copy(text = it.text, chosen = it.chosen) } }
                if (draft.body.isNotBlank()) OutlinedTextField(
                    value = draft.body, onValueChange = { draft = draft.copy(body = it) },
                    label = { Text(stringResource(R.string.issues_draft_leftover)) }, modifier = Modifier.fillMaxWidth(),
                )
            }
        } else {
            MarkdownEditor(draft.body, { draft = draft.copy(body = it) }, stringResource(R.string.issues_body_placeholder), repository, minLines = 10, onWeb = onWeb)
        }

        if (permission?.canTriage == true) {
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            Field(stringResource(R.string.issues_labels), { picker = Picker.LABELS }) {
                if (draft.labels.isEmpty()) Text(stringResource(R.string.issues_none_yet), color = MaterialTheme.colorScheme.onSurfaceVariant)
                else FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) { draft.labels.forEach { name -> LabelChip(name, repoLabels?.firstOrNull { it.name.equals(name, true) }?.color ?: "888888") } }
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
        if (!untouched) Text(stringResource(R.string.draft_saved), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        val discardable = !untouched && !notice && !moved
        val confirm = rememberConfirm()
        FlowRow(
            Modifier.fillMaxWidth(), itemVerticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = if (discardable) Arrangement.SpaceBetween else Arrangement.End,
        ) {
            if (discardable) TextButton(onClick = ::discard, modifier = Modifier.offset(x = (-12).dp)) { Text(stringResource(R.string.issues_draft_discard)) }
            // written first, the account can wait until here
            if (guest) Button(enabled = draft.title.isNotBlank() && missing.isEmpty(), onClick = { save(); main.leaveGuest() }) { Text(stringResource(R.string.report_sign_in)) }
            else Button(
                enabled = draft.title.isNotBlank() && missing.isEmpty(),
                onClick = { confirm.send {
                    val change = Change.Create(
                        repository, draft.title.trim(), body,
                        // labels the repo lacks make github refuse the whole issue
                        labels = if (!mayTriage) emptyList() else known?.let { have -> draft.labels.filter { it.lowercase() in have } } ?: draft.labels,
                        assignees = if (mayTriage) draft.assignees else emptyList(),
                        milestone = draft.milestone.takeIf { mayTriage },
                        issueType = draft.type.takeIf { mayTriage },
                        draftKey = key, draft = stored(draft), template = byTemplate, repositoryId = repositoryId,
                    )
                    // in the outbox first, only then out of the drafts
                    val pending = IssuesStore.change(change, R.string.issues_snack_creating, undo = false)
                    AppGraph.drafts.put(key, "")
                    if (pending == null) {
                        // demo: pretend it was created
                        finished = true
                        main.back()
                        main.navigate(Route.Thread(repository, 100, change.title))
                    } else sending = pending.id
                } },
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
        Picker.AUTHOR, null -> {}
    }
}

/** the text on screen is from last time */
@Composable
internal fun DraftNotice(onStartOver: () -> Unit) = Notice(R.string.issues_draft_restored) {
    TextButton(onClick = onStartOver) { Text(stringResource(R.string.issues_draft_start_over)) }
}

@Composable
private fun TemplateChanged(onKeep: () -> Unit, onMerge: () -> Unit, onStartFresh: () -> Unit) = Notice(R.string.issues_draft_template_changed) {
    TextButton(onClick = onKeep) { Text(stringResource(R.string.issues_draft_keep)) }
    TextButton(onClick = onMerge) { Text(stringResource(R.string.issues_draft_merge)) }
    TextButton(onClick = onStartFresh) { Text(stringResource(R.string.issues_draft_start_over)) }
}

@Composable
private fun Notice(@StringRes text: Int, buttons: @Composable () -> Unit) {
    Surface(color = MaterialTheme.colorScheme.secondaryContainer, shape = MaterialTheme.shapes.large, modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(start = 16.dp, end = 8.dp, top = 12.dp, bottom = 4.dp)) {
            Text(stringResource(text), style = MaterialTheme.typography.bodyMedium)
            // the first word lines up with the text above
            FlowRow(Modifier.offset(x = (-12).dp)) { buttons() }
        }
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
private fun FormField(element: FormElement, values: FormValues, repository: String, onWeb: () -> Unit, onChange: (FormValues) -> Unit) {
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
                    value = values.text[element.id].orEmpty(), onValueChange = { onChange(values.copy(text = values.text + (element.id to it.oneLine()))) },
                    placeholder = element.placeholder?.let { { Text(it) } }, singleLine = true, modifier = Modifier.fillMaxWidth(),
                )
            }
            is FormElement.Textarea -> {
                Label(element.label, element.required, element.description)
                val text = values.text[element.id].orEmpty()
                val set = { next: String -> onChange(values.copy(text = values.text + (element.id to next))) }
                // GitHub puts the whole answer into a code block, marks and pictures mean nothing there
                if (element.render != null) OutlinedTextField(
                    value = text, onValueChange = set, placeholder = element.placeholder?.let { { Text(it) } }, minLines = 4, modifier = Modifier.fillMaxWidth(),
                    textStyle = MaterialTheme.typography.bodyMedium.copy(fontFamily = io.github.professorengineergit.tentako.ui.CodeFont),
                ) else MarkdownField(text, set, element.placeholder.orEmpty(), repository, onWeb, minLines = 4)
            }
            is FormElement.Dropdown -> {
                Label(element.label, element.required, element.description)
                val picked = values.chosen[element.id].orEmpty()
                element.options.forEachIndexed { i, option ->
                    val on = i in picked
                    val pick = {
                        val next = if (element.multiple) (if (on) picked - i else picked + i) else if (on && !element.required) emptySet() else setOf(i)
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
private fun CreateProgress(repository: String, id: String, draftKey: String, main: MainViewModel, onBackToDraft: () -> Unit) {
    val items by AppGraph.outbox.state.collectAsState()
    val online by AppGraph.connectivity.state.collectAsState()
    val item = items.firstOrNull { it.id == id }
    val title = rememberSaveable { (Change.fromTag(item?.tag) as? Change.Create)?.title.orEmpty() }
    LaunchedEffect(item == null) {
        if (item != null) return@LaunchedEffect
        val created = AppGraph.outbox.results.value[id]?.let { runCatching { IssuesParsing.parseCreated(it) }.getOrNull() }
        // taken back somewhere else, e.g. on the issue list
        if (created == null && savedDraft(draftKey) != null) return@LaunchedEffect onBackToDraft()
        val number = created ?: try {
            val me = AppGraph.api.viewer()
            AppGraph.api.read("/repos/$repository/issues?creator=$me&state=all&sort=created&direction=desc&per_page=10", refresh = true) {
                IssuesParsing.parseIssueNumbers(it)
            }.value.firstOrNull { it.second == title }?.first
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            null
        }
        main.back()
        if (number != null) main.navigate(Route.Thread(repository, number, title))
        else main.navigate(IssuesFeature.screen(repository, "issues", "is:issue author:@me sort:created-desc"))
    }
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).readable().padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterVertically),
    ) {
        if (title.isNotBlank()) Text(title, style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center)
        when {
            item?.error != null -> {
                Text(stringResource(R.string.pending_failed, item.error), color = MaterialTheme.colorScheme.error, textAlign = TextAlign.Center)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally)) {
                    Button(onClick = { IssuesStore.retry(id) }) { Text(stringResource(R.string.retry)) }
                    TextButton(onClick = {
                        if (IssuesStore.cancel(id)) onBackToDraft() else Snacks.show(Snack(R.string.too_late_to_undo))
                    }) { Text(stringResource(R.string.back_to_draft)) }
                }
            }
            !online.online -> {
                Text(stringResource(R.string.issues_create_offline), textAlign = TextAlign.Center)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally)) {
                    Button(onClick = { main.back() }) { Text(stringResource(R.string.issues_leave)) }
                    TextButton(onClick = {
                        if (IssuesStore.cancel(id)) onBackToDraft() else Snacks.show(Snack(R.string.too_late_to_undo))
                    }) { Text(stringResource(R.string.back_to_draft)) }
                }
            }
            else -> {
                LoadingIndicator()
                Text(stringResource(R.string.issues_creating))
            }
        }
    }
}
