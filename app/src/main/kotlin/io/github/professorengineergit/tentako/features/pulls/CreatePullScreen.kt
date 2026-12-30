@file:OptIn(
    androidx.compose.material3.ExperimentalMaterial3Api::class,
    androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class,
    androidx.compose.foundation.ExperimentalFoundationApi::class,
)

package io.github.professorengineergit.tentako.features.pulls

import io.github.professorengineergit.tentako.features.people.markdown.Emoji
import io.github.professorengineergit.tentako.ui.oneLine
import io.github.professorengineergit.tentako.features.issues.MarkdownField
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.selection.toggleable
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextOverflow
import io.github.professorengineergit.tentako.data.AppGraph
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.mapNotNull
import io.github.professorengineergit.tentako.core.Hosts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import io.github.professorengineergit.tentako.ui.CodeFont
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.PopupProperties
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import io.github.professorengineergit.tentako.R
import io.github.professorengineergit.tentako.ui.LabelChip
import io.github.professorengineergit.tentako.ui.LocalStateColors
import io.github.professorengineergit.tentako.ui.MainViewModel
import io.github.professorengineergit.tentako.ui.MarkdownText
import io.github.professorengineergit.tentako.ui.Route
import io.github.professorengineergit.tentako.ui.ScreenScaffold
import io.github.professorengineergit.tentako.ui.TentakoIcons

// explicit Create at the end
@Composable
fun CreatePullScreen(repository: String, base: String?, head: String?, main: MainViewModel) {
    val model: CreatePullModel = viewModel(key = "pulls:new:$repository:$base:$head") { CreatePullModel(repository, base, head) }
    val state by model.state.collectAsStateWithLifecycle()
    val form = state.form
    var preview by rememberSaveable { mutableStateOf(false) }
    var confirm by rememberSaveable { mutableStateOf(false) }
    var extras by rememberSaveable { mutableStateOf(form.reviewers.isNotEmpty() || form.labels.isNotEmpty()) }
    val into = form.into.ifEmpty { repository }
    LaunchedEffect(Unit) {
        // made while this screen was closed: it opens for the next one
        if (model.state.value.created != null) model.consumed()
        val number = model.state.mapNotNull { it.created }.first()
        val made = model.state.value.form
        model.consumed()
        main.back()
        main.navigate(Route.Thread(made.into.ifEmpty { repository }, number, made.title))
    }
    val sending = state.sending
    val valid = CreateLogic.valid(form, repository)
    val off = state.into?.takesPulls == false
    ScreenScaffold(
        stringResource(R.string.pulls_new_title), main, subtitle = into,
        actions = { WebButton(main, "${Hosts.web}/$into/compare") },
        bottomBar = {
            val hint = when {
                off -> stringResource(R.string.pulls_disabled)
                state.locked -> stringResource(R.string.pending_sending)
                !CreateLogic.branches(form, repository) -> stringResource(R.string.pulls_new_incomplete)
                !valid -> stringResource(R.string.pulls_new_untitled)
                else -> null
            }
            val create = @Composable { modifier: Modifier ->
                Button(onClick = { confirm = true }, enabled = valid && !state.locked && !off, modifier = modifier) {
                    Icon(TentakoIcons.PullRequest, null, Modifier.size(18.dp))
                    Spacer(Modifier.size(8.dp))
                    Text(stringResource(if (form.draft) R.string.pulls_create_draft else R.string.pulls_create))
                }
            }
            Bar(start = 16.dp) {
                if (tight()) Column(Modifier.weight(1f)) {
                    if (hint != null) Hint(hint)
                    create(Modifier.fillMaxWidth())
                } else {
                    Hint(hint ?: stringResource(R.string.draft_saved), Modifier.weight(1f).padding(end = 12.dp))
                    create(Modifier)
                }
            }
        },
    ) { padding ->
        Column(
            Modifier.fillMaxSize().padding(padding).consumeWindowInsets(padding).verticalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 8.dp)
                .wrapContentWidth().widthIn(max = 840.dp).fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            // again with what the form says now
            PendingChanges(listOfNotNull(sending?.takeIf { it.error != null }), model::discard, onRetry = { if (valid) model.create() else AppGraph.outbox.retry(it.id) })
            if (off) Notice(stringResource(R.string.pulls_disabled))
            if (state.partial) Partial { model.load(true) }
            state.repo?.parent?.let { parent ->
                Column {
                    Text(stringResource(R.string.pulls_into), style = MaterialTheme.typography.labelLarge)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf(parent, repository).forEach { r ->
                            FilterChip(selected = r == into, onClick = { model.choose(r) }, enabled = !state.locked, label = { Text(r, maxLines = 1, overflow = TextOverflow.MiddleEllipsis) })
                        }
                    }
                }
            }
            BranchField(stringResource(R.string.pulls_base), form.base, state.branches, !state.locked) { v -> model.edit { it.copy(base = v.trim()) } }
            BranchField(stringResource(R.string.pulls_head), form.head, state.headBranches, !state.locked, hint = stringResource(R.string.pulls_head_hint)) { v -> model.edit { it.copy(head = v.trim()) } }
            ComparisonCard(state, main, repository, into) { model.compare(true) }
            OutlinedTextField(
                form.title, { v -> model.edit { it.copy(title = v.replace('\n', ' '), titleEdited = true) } }, label = { Text(stringResource(R.string.pulls_new_pr_title)) },
                enabled = !state.locked, maxLines = 4, keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next, capitalization = KeyboardCapitalization.Sentences), shape = RoundedCornerShape(16.dp), modifier = Modifier.fillMaxWidth(),
            )
            WritePreview(preview) { preview = it }
            if (preview) MarkdownPreview(form.body) else MarkdownField(
                form.body, { v -> model.edit { it.copy(body = v) } }, stringResource(R.string.pulls_new_pr_body), into,
                onWeb = { main.webLink = "${Hosts.web}/$into/compare" + if (form.base.isBlank() || form.head.isBlank()) "" else "/${form.base}...${CreateLogic.head(form, repository)}" }, enabled = !state.locked, minLines = 6, known = state.people,
            )
            if (state.template != null && form.body.isBlank()) {
                TextButton(onClick = { model.edit { it.copy(body = state.template!!) } }) { Text(stringResource(R.string.pulls_use_template)) }
            }
            ListItem(
                headlineContent = { Text(stringResource(R.string.pulls_create_as_draft)) },
                supportingContent = { Text(stringResource(R.string.pulls_create_as_draft_text)) },
                modifier = Modifier.toggleable(form.draft, enabled = !state.locked, role = Role.Switch) { v -> model.edit { it.copy(draft = v) } },
                trailingContent = { Switch(checked = form.draft, enabled = !state.locked, onCheckedChange = null) },
            )
            // GitHub takes them only from people who may triage there
            val mayAsk = state.into?.canTriage == true
            if (mayAsk) TextButton(modifier = Modifier.offset(x = 4.dp), onClick = { extras = !extras }) { Text(stringResource(R.string.pulls_reviewers_and_labels)) }
            AnimatedVisibility(mayAsk && extras, enter = expandVertically() + fadeIn(), exit = shrinkVertically() + fadeOut()) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (state.people.isNotEmpty()) {
                        Text(stringResource(R.string.pulls_reviewers_title), style = MaterialTheme.typography.labelLarge)
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            state.people.forEach { p ->
                                FilterChip(selected = p in form.reviewers, enabled = !state.locked, onClick = {
                                    model.edit { if (p in it.reviewers) it.copy(reviewers = it.reviewers - p) else it.copy(reviewers = it.reviewers + p) }
                                }, label = { Text(p) })
                            }
                        }
                    } else {
                        Hint(stringResource(R.string.pulls_people_unavailable))
                    }
                    if (state.labels.isNotEmpty()) {
                        Text(stringResource(R.string.pulls_labels_title), style = MaterialTheme.typography.labelLarge)
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            state.labels.forEach { l ->
                                FilterChip(selected = l.name in form.labels, enabled = !state.locked, onClick = {
                                    model.edit { if (l.name in it.labels) it.copy(labels = it.labels - l.name) else it.copy(labels = it.labels + l.name) }
                                }, label = { LabelChip(l.name, l.color) })
                            }
                        }
                    }
                    Hint(stringResource(R.string.pulls_extras_after))
                }
            }
            Spacer(Modifier.size(24.dp))
        }
    }

    if (confirm) {
        AlertDialog(
            onDismissRequest = { confirm = false },
            title = { Text(stringResource(if (form.draft) R.string.pulls_create_draft else R.string.pulls_create)) },
            text = {
                Column(Modifier.heightIn(max = 420.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(form.title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                    Text("${form.base} ← ${CreateLogic.head(form, repository)}", fontFamily = CodeFont, style = MaterialTheme.typography.bodySmall)
                    Hint(stringResource(R.string.pulls_create_into, into))
                    if (form.body.isNotBlank()) Surface(shape = RoundedCornerShape(12.dp), color = MaterialTheme.colorScheme.surfaceContainerHigh) {
                        Box(Modifier.padding(10.dp)) { MarkdownText(form.body, translate = false) }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { confirm = false; model.create() }) { Text(stringResource(R.string.pulls_create)) } },
            dismissButton = { TextButton(onClick = { confirm = false }) { Text(stringResource(R.string.cancel)) } },
        )
    }
}

// free text allowed, also user:branch
@Composable
private fun BranchField(label: String, value: String, branches: List<String>, enabled: Boolean, hint: String? = null, onChange: (String) -> Unit) {
    var open by remember { mutableStateOf(false) }
    val matches = branches.filter { value.isBlank() || it.contains(value.substringAfter(':'), ignoreCase = true) }.take(30)
    Box {
        OutlinedTextField(
            value, { onChange(it.oneLine()); open = true }, label = { Text(label, maxLines = 1, overflow = TextOverflow.Ellipsis) }, singleLine = true, enabled = enabled, shape = RoundedCornerShape(16.dp), modifier = Modifier.fillMaxWidth(),
            textStyle = MaterialTheme.typography.bodyLarge.copy(fontFamily = CodeFont),
            supportingText = hint?.let { { Text(it) } },
            isError = value.isNotBlank() && !PullsRoutes.isBranch(value),
            trailingIcon = { IconButton(onClick = { open = !open }, enabled = enabled) { Icon(Icons.Filled.ArrowDropDown, stringResource(R.string.pulls_pick_branch)) } },
        )
        DropdownMenu(expanded = open && matches.isNotEmpty(), onDismissRequest = { open = false }, properties = PopupProperties(focusable = false)) {
            matches.forEach { b ->
                DropdownMenuItem(text = { Text(b, fontFamily = CodeFont) }, onClick = { onChange(b); open = false })
            }
        }
    }
}

@Composable
private fun ComparisonCard(state: CreateState, main: MainViewModel, from: String, into: String, onRetry: () -> Unit) {
    val form = state.form
    val states = LocalStateColors.current
    Surface(shape = RoundedCornerShape(20.dp), color = MaterialTheme.colorScheme.surfaceContainerLow, modifier = Modifier.fillMaxWidth().animateContentSize()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            val c = state.comparison?.value
            val failure = state.compareFailure
            when {
                state.comparing -> Row(verticalAlignment = Alignment.CenterVertically) {
                    LoadingIndicator(Modifier.size(32.dp))
                    Hint(stringResource(R.string.pulls_comparing), Modifier.padding(start = 8.dp))
                }
                failure != null -> Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(failure.problem.message(), style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                    TextButton(onClick = onRetry) { Text(stringResource(R.string.retry)) }
                }
                c == null -> Hint(stringResource(R.string.pulls_pick_branches))
                c.status == "identical" || c.aheadBy == 0 -> Hint(stringResource(R.string.pulls_nothing_to_compare, form.base, form.head))
                else -> {
                    Text(
                        pluralStringResource(R.plurals.pulls_commits, c.aheadBy, c.aheadBy) + " · " +
                            pluralStringResource(R.plurals.pulls_files_changed, c.files.size, c.files.size),
                        style = MaterialTheme.typography.titleSmall,
                    )
                    Row {
                        Text("+${c.files.sumOf { it.additions }}", color = states.open, fontFamily = CodeFont)
                        Text(" −${c.files.sumOf { it.deletions }}", color = states.closed, fontFamily = CodeFont)
                        if (c.behindBy > 0) Hint("  · " + stringResource(R.string.pulls_behind_by, c.behindBy))
                    }
                    c.commits.takeLast(5).forEach { commit ->
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(TentakoIcons.Commit, null, Modifier.size(16.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                            Text(Emoji.replace(commit.headline), style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(start = 8.dp))
                        }
                    }
                    val range = PullsPath.Compare(into, form.base, CreateLogic.head(form, from))
                    // two repositories of one owner need a form of the name only the web page takes
                    val next = CreateLogic.headRepo(form, from)
                    TextButton(modifier = Modifier.offset(x = (-12).dp), onClick = {
                        if (next == null) main.navigate(Route.Screen("pulls", range.parts()))
                        else main.webLink = "${Hosts.web}/$into/compare/${form.base}...${from.substringBefore('/')}:$next:${form.head}"
                    }) {
                        Text(stringResource(R.string.pulls_view_changes))
                    }
                }
            }
            state.comparison?.let { io.github.professorengineergit.tentako.ui.StaleBanner(it.stale, it.fetchedAt) }
        }
    }
}
