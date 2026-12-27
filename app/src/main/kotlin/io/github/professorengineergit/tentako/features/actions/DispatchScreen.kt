package io.github.professorengineergit.tentako.features.actions

import io.github.professorengineergit.tentako.ui.oneLine
import androidx.compose.material.icons.filled.Search
import io.github.professorengineergit.tentako.ui.PillField
import io.github.professorengineergit.tentako.ui.LocalCoveredEnd
import io.github.professorengineergit.tentako.ui.underBars
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.TextButton
import io.github.professorengineergit.tentako.core.Hosts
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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import io.github.professorengineergit.tentako.features.repos.ProblemState
import io.github.professorengineergit.tentako.features.repos.short
import io.github.professorengineergit.tentako.ui.CodeFont
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import io.github.professorengineergit.tentako.R
import io.github.professorengineergit.tentako.core.Branch
import io.github.professorengineergit.tentako.core.Workflow
import io.github.professorengineergit.tentako.data.AppGraph
import io.github.professorengineergit.tentako.ui.MainViewModel
import io.github.professorengineergit.tentako.ui.Problem
import io.github.professorengineergit.tentako.ui.ScreenScaffold
import io.github.professorengineergit.tentako.ui.problem
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonObject

data class DispatchState(
    val workflow: Workflow? = null,
    val branches: List<Branch> = emptyList(),
    val ref: String? = null,
    val spec: DispatchSpec? = null,
    val values: Map<String, String> = emptyMap(),
    val loading: Boolean = false,
    val problem: Problem? = null,
    /** dispatch sitting in the outbox, button waits */
    val sending: Boolean = false,
) {
    val problems: Map<String, InputProblem> get() = spec?.inputs.orEmpty().mapNotNull { i -> i.problem(values[i.name] ?: i.initial)?.let { i.name to it } }.toMap()
    val toSend: Map<String, String> get() = spec?.toSend(values).orEmpty()
    val canSend: Boolean get() = spec?.supported == true && ref != null && problems.isEmpty() && !sending && !loading
}

// draft so nothing typed gets lost
@Serializable private data class DispatchDraft(val ref: String? = null, val values: Map<String, String> = emptyMap())

class DispatchViewModel(val repository: String, val workflowId: Long) : ViewModel() {
    private val draftKey = "actions-dispatch:$repository:$workflowId"
    private val json = Json { ignoreUnknownKeys = true }
    private val local = MutableStateFlow(DispatchState(loading = true))
    private var specJob: Job? = null

    val state: StateFlow<DispatchState> = combine(local, ActionsWrites.active(repository)) { l, active ->
        l.copy(sending = ActionsWrites.key(Change.DISPATCH, workflowId) in active && !AppGraph.session.demo)
    }.stateIn(viewModelScope, SharingStarted.Eagerly, DispatchState(loading = true))

    init {
        start()
    }

    private fun start() {
        val draft = runCatching { json.decodeFromString<DispatchDraft>(AppGraph.drafts.get(draftKey)) }.getOrNull()
        local.update { it.copy(values = draft?.values.orEmpty(), loading = true, problem = null) }
        viewModelScope.launch {
            try {
                val workflow = ActionsData.workflows(repository, refresh = false).value.firstOrNull { it.id == workflowId }
                val (branches, default) = ActionsData.branches(repository)
                val ref = draft?.ref?.takeIf { r -> branches.any { it.name == r } } ?: default ?: branches.firstOrNull()?.name
                local.update { it.copy(workflow = workflow, branches = branches, ref = ref) }
                loadSpec()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                local.update { it.copy(loading = false, problem = e.problem(AppGraph.context)) }
            }
        }
    }

    /** inputs can differ per branch, so read the file from the chosen one */
    private fun loadSpec() {
        val workflow = local.value.workflow
        specJob?.cancel()
        if (workflow == null) {
            local.update { it.copy(loading = false, problem = Problem(R.string.problem_not_found)) }
            return
        }
        // the old form belongs to the other branch
        local.update { it.copy(spec = null, loading = true, problem = null) }
        specJob = viewModelScope.launch {
            try {
                val yaml = ActionsData.workflowFile(repository, workflow.path, local.value.ref)
                local.update { it.copy(spec = WorkflowInputs.parse(yaml), loading = false) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                local.update { it.copy(loading = false, problem = e.problem(AppGraph.context)) }
            }
        }
    }

    fun reload() = if (local.value.workflow == null) start() else loadSpec()

    fun setRef(ref: String) {
        local.update { it.copy(ref = ref) }
        save()
        loadSpec()
    }

    fun setValue(name: String, value: String) {
        local.update { it.copy(values = it.values + (name to value)) }
        save()
    }

    private fun save() {
        val l = local.value
        AppGraph.drafts.put(draftKey, json.encodeToString(DispatchDraft(l.ref, l.values)))
    }

    fun send(): Boolean {
        val s = state.value
        val workflow = s.workflow ?: return false
        val ref = s.ref ?: return false
        if (!s.canSend) return false
        val body = buildJsonObject {
            put("ref", ref)
            putJsonObject("inputs") { s.toSend.forEach { (k, v) -> put(k, v) } }
        }.toString()
        // dispatching twice = two runs, never auto-resend
        val draft = AppGraph.drafts.get(draftKey)
        ActionsWrites.send(
            repository, Change.DISPATCH, workflowId, "POST", "/repos/$repository/actions/workflows/$workflowId/dispatches", body,
            idempotent = false, snack = R.string.actions_snack_dispatched, snackArgs = listOf(workflow.name, ref),
            onUndo = { AppGraph.drafts.put(draftKey, draft) },
        )
        AppGraph.drafts.put(draftKey, "")
        return true
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class, ExperimentalLayoutApi::class)
@Composable
fun DispatchScreen(repository: String, workflowId: Long, main: MainViewModel) {
    val model: DispatchViewModel = viewModel(key = "actions-dispatch:$repository:$workflowId") { DispatchViewModel(repository, workflowId) }
    val state by model.state.collectAsStateWithLifecycle()
    val workflow = state.workflow
    ScreenScaffold(
        title = stringResource(R.string.actions_run_workflow),
        subtitle = workflow?.name ?: repository,
        main = main,
    ) { padding ->
        Box(Modifier.fillMaxSize().underBars(padding).imePadding(), contentAlignment = Alignment.TopCenter) {
            val spec = state.spec
            val problem = state.problem
            val openWeb = { main.webLink = workflow?.webUrl ?: "${Hosts.web}/$repository/actions" }
            when {
                // without the branches there is nothing to choose from
                state.branches.isEmpty() && problem != null -> ProblemState(problem, openWeb) { model.reload() }
                state.branches.isEmpty() -> LoadingIndicator(Modifier.padding(32.dp))
                else -> Column(
                    Modifier.widthIn(max = 640.dp).fillMaxWidth().verticalScroll(rememberScrollState()).padding(16.dp).padding(bottom = LocalCoveredEnd.current),
                    verticalArrangement = Arrangement.spacedBy(16.dp),
                ) {
                    RefPicker(state.branches, state.ref, model::setRef)
                    when {
                        problem?.text == R.string.problem_not_found -> CannotRun(stringResource(R.string.actions_no_dispatch), stringResource(R.string.actions_dispatch_missing, state.ref.orEmpty()), null)
                        problem != null -> {
                            CannotRun(null, problem.short().message(), openWeb)
                            TextButton(onClick = model::reload) { Text(stringResource(R.string.retry)) }
                        }
                        spec == null -> LoadingIndicator(Modifier.align(Alignment.CenterHorizontally))
                        !spec.readable -> CannotRun(null, stringResource(R.string.actions_dispatch_web_hint), openWeb)
                        !spec.supported -> CannotRun(stringResource(R.string.actions_no_dispatch), stringResource(R.string.actions_no_dispatch_text), null)
                        else -> Form(state, spec, model) { if (model.send()) main.back() }
                    }
                }
            }
        }
    }
}

@Composable
private fun CannotRun(title: String?, text: String, onWeb: (() -> Unit)?) {
    Surface(color = MaterialTheme.colorScheme.surfaceContainerHigh, shape = RoundedCornerShape(16.dp), modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            title?.let { Text(it, style = MaterialTheme.typography.titleMedium) }
            Text(text, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            if (onWeb != null) FilledTonalButton(onClick = onWeb) { Text(stringResource(R.string.open_in_web)) }
        }
    }
}

@Composable
private fun Form(state: DispatchState, spec: DispatchSpec, model: DispatchViewModel, onRun: () -> Unit) {
    spec.inputs.forEach { input ->
        InputField(input, state.values[input.name] ?: input.initial, state.problems[input.name], touched = input.name in state.values) { model.setValue(input.name, it) }
    }
    if (spec.inputs.isEmpty()) {
        Text(stringResource(R.string.actions_dispatch_no_inputs), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
    Preview(state.workflow, state.ref, state.toSend)
    Text(
        stringResource(if (state.sending) R.string.actions_dispatch_sending else R.string.actions_dispatch_note),
        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    Button(onClick = onRun, enabled = state.canSend, modifier = Modifier.fillMaxWidth()) {
        Icon(ActionsIcons.Play, null, Modifier.size(18.dp))
        Text(stringResource(R.string.actions_run_workflow), modifier = Modifier.padding(start = 6.dp))
    }
}

@Composable
private fun RefPicker(branches: List<Branch>, ref: String?, onPick: (String) -> Unit) {
    var open by remember { mutableStateOf(false) }
    var filter by remember { mutableStateOf("") }
    Column {
        Text(stringResource(R.string.actions_dispatch_branch), style = MaterialTheme.typography.labelLarge)
        Box {
            FilterChip(
                selected = true, onClick = { open = true },
                leadingIcon = { Icon(ActionsIcons.Branch, null, Modifier.size(16.dp)) },
                label = { Text(ref ?: "…") }, trailingIcon = { Icon(Icons.Filled.ArrowDropDown, null) },
            )
            DropdownMenu(expanded = open, onDismissRequest = { open = false; filter = "" }) {
                if (branches.size > 8) {
                    PillField(filter, { filter = it }, stringResource(R.string.actions_find_branch), Modifier.padding(horizontal = 12.dp), leadingIcon = { Icon(Icons.Filled.Search, null) })
                }
                branches.filter { filter.isBlank() || it.name.contains(filter, ignoreCase = true) }.take(50).forEach { b ->
                    DropdownMenuItem(text = { Text(b.name) }, onClick = { open = false; filter = ""; onPick(b.name) })
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun InputField(input: DispatchInput, value: String, problem: InputProblem?, touched: Boolean, onChange: (String) -> Unit) {
    val label = input.name + if (input.required) " *" else ""
    val help = input.description
    val error = problem?.let {
        stringResource(
            when (it) {
                InputProblem.REQUIRED -> R.string.actions_input_required
                InputProblem.NOT_A_NUMBER -> R.string.actions_input_number
                InputProblem.NOT_AN_OPTION -> R.string.actions_input_option
            },
        )
    }
    when (input.type) {
        InputType.BOOLEAN -> Row(
            Modifier.fillMaxWidth().toggleable(value = value == "true", role = Role.Switch) { onChange(it.toString()) },
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                Text(label, style = MaterialTheme.typography.bodyLarge)
                help?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
            }
            Switch(checked = value == "true", onCheckedChange = null)
        }
        InputType.CHOICE -> Column {
            Text(label, style = MaterialTheme.typography.labelLarge)
            help?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                input.options.forEach { option -> FilterChip(selected = value == option, onClick = { onChange(option) }, label = { Text(option) }) }
            }
            error?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }
        }
        else -> OutlinedTextField(
            value, { onChange(it.oneLine()) },
            label = { Text(label) },
            // red only once something was typed, before that it is just a hint
            supportingText = (error.takeIf { touched } ?: help ?: error)?.let { { Text(it) } },
            isError = error != null && touched,
            singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = if (input.type == InputType.NUMBER) KeyboardType.Decimal else KeyboardType.Text),
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

// shows exactly what gets sent
@Composable
private fun Preview(workflow: Workflow?, ref: String?, values: Map<String, String>) {
    Surface(color = MaterialTheme.colorScheme.surfaceContainerHigh, shape = RoundedCornerShape(12.dp), modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            val empty = stringResource(R.string.actions_input_empty)
            Text(stringResource(if (values.isEmpty()) R.string.actions_dispatch_preview_plain else R.string.actions_dispatch_preview, workflow?.name ?: "?", ref ?: "?"), style = MaterialTheme.typography.labelLarge)
            values.forEach { (k, v) -> Text("$k: " + v.ifEmpty { empty }, fontFamily = CodeFont, style = MaterialTheme.typography.bodySmall) }
        }
    }
}
