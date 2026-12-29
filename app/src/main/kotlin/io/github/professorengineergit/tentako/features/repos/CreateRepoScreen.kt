package io.github.professorengineergit.tentako.features.repos

import io.github.professorengineergit.tentako.ui.oneLine
import io.github.professorengineergit.tentako.core.GitHubApi
import androidx.compose.runtime.rememberCoroutineScope
import io.github.professorengineergit.tentako.ui.rememberFeel
import io.github.professorengineergit.tentako.ui.Moments
import io.github.professorengineergit.tentako.ui.LocalCoveredEnd
import io.github.professorengineergit.tentako.ui.underBars
import androidx.annotation.StringRes
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import io.github.professorengineergit.tentako.R
import io.github.professorengineergit.tentako.core.GitHubLinks
import io.github.professorengineergit.tentako.core.Loaded
import io.github.professorengineergit.tentako.data.AppGraph
import io.github.professorengineergit.tentako.data.Outbox
import io.github.professorengineergit.tentako.ui.LocalStateColors
import io.github.professorengineergit.tentako.ui.MainViewModel
import io.github.professorengineergit.tentako.ui.ScreenScaffold
import io.github.professorengineergit.tentako.ui.Snack
import io.github.professorengineergit.tentako.ui.Snacks
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

object RepoNames {
    private val invalid = Regex("[^A-Za-z0-9._-]+")

    /** GitHub turns other characters into a dash */
    fun normalize(name: String): String = invalid.replace(name.trim(), "-").take(100)

    fun isValid(name: String): Boolean = name.isNotEmpty() && name != "." && name != ".." && GitHubLinks.isRepository("a/$name")

    /** for `POST /user/repos`, `/orgs/{org}/repos` or a template's `/generate` */
    fun createBody(
        owner: String, name: String, description: String, visibility: String, fromTemplate: Boolean,
        readme: Boolean, gitignore: String?, license: String?, sha256: Boolean = false,
    ): String = buildJsonObject {
        put("name", name)
        if (description.isNotBlank()) put("description", description.trim())
        if (fromTemplate) {
            put("owner", owner)
            put("private", visibility != "public")
        } else {
            if (visibility == "internal") put("visibility", "internal") else put("private", visibility == "private")
            put("auto_init", readme || gitignore != null || license != null)
            gitignore?.let { put("gitignore_template", it) }
            license?.let { put("license_template", it) }
            if (sha256) put("hash_algorithm", "sha256")
        }
    }.toString()
}

/** what was filled in, for when somebody leaves halfway */
@kotlinx.serialization.Serializable
internal data class RepoDraft(
    val name: String = "", val description: String = "", val owner: String = "", val visibility: String = "public", val template: String = "",
    val readme: Boolean = true, val gitignore: String? = null, val license: String? = null, val sha256: Boolean = false,
) {
    fun saved(): String = if (name.isBlank() && description.isBlank()) "" else GitHubApi.decoder.encodeToString(serializer(), this)

    companion object {
        fun of(text: String): RepoDraft = runCatching { GitHubApi.decoder.decodeFromString(serializer(), text) }
            // versions before kept only name and description
            .getOrElse { RepoDraft(text.substringBefore('\n'), text.substringAfter('\n', "")) }
    }
}

private enum class Availability { UNKNOWN, CHECKING, FREE, TAKEN }

@Composable
fun CreateRepoScreen(preset: String?, main: MainViewModel) {
    val draft = remember { RepoDraft.of(AppGraph.drafts.get(DRAFT)) }
    var owner by rememberSaveable { mutableStateOf(preset ?: draft.owner) }
    var name by rememberSaveable { mutableStateOf(draft.name) }
    var description by rememberSaveable { mutableStateOf(draft.description) }
    var visibility by rememberSaveable { mutableStateOf(draft.visibility) }
    var template by rememberSaveable { mutableStateOf(draft.template) }
    var readme by rememberSaveable { mutableStateOf(draft.readme) }
    var gitignore by rememberSaveable { mutableStateOf(draft.gitignore) }
    var license by rememberSaveable { mutableStateOf(draft.license) }
    var sha256 by rememberSaveable { mutableStateOf(draft.sha256) }
    var availability by remember { mutableStateOf(Availability.UNKNOWN) }
    var sending by rememberSaveable { mutableStateOf<String?>(null) }
    var created by rememberSaveable { mutableStateOf<String?>(null) }
    val feel = rememberFeel()
    val scope = rememberCoroutineScope()
    var born by remember { androidx.compose.runtime.mutableIntStateOf(0) }

    val viewer: LoadModel<String?> = viewModel(key = "repos:viewer") { LoadModel { Loaded(ReposSource.viewer(), System.currentTimeMillis(), null) } }
    val viewerState by viewer.state.collectAsStateWithLifecycle()
    val me = viewerState.loaded?.value
    val orgs: LoadModel<List<Person>> = viewModel(key = "repos:orgs") { LoadModel { ReposSource.orgs(it) } }
    val orgState by orgs.state.collectAsStateWithLifecycle()
    val templates: LoadModel<List<String>> = viewModel(key = "repos:gitignore") { LoadModel { ReposSource.gitignoreTemplates() } }
    val licenses: LoadModel<List<Pair<String, String>>> = viewModel(key = "repos:licenses") { LoadModel { ReposSource.licenses() } }
    val templateList = templates.state.collectAsStateWithLifecycle().value.loaded?.value.orEmpty()
    val licenseList = licenses.state.collectAsStateWithLifecycle().value.loaded?.value.orEmpty()
    if (owner.isEmpty() && me != null) owner = me
    val isOrg = owner.isNotEmpty() && owner != me
    val finalName = RepoNames.normalize(name)
    val valid = RepoNames.isValid(finalName) && GitHubLinks.isLogin(owner)
    val templateRepo = template.trim().takeIf { it.isNotEmpty() }
    val templateValid = templateRepo == null || GitHubLinks.isRepository(templateRepo)
    // internal only exists for organisations and without a template
    if (visibility == "internal" && (!isOrg || templateRepo != null)) visibility = "private"

    // all of it: a name that comes back with "public" when it was private would be worse than none
    val unsaved = RepoDraft(name, description, owner.takeIf { it != me }.orEmpty(), visibility, template, readme, gitignore, license, sha256)
    LaunchedEffect(unsaved) { AppGraph.drafts.put(DRAFT, unsaved.saved()) }
    LaunchedEffect(owner, finalName) {
        availability = Availability.UNKNOWN
        if (!valid) return@LaunchedEffect
        delay(600)
        availability = Availability.CHECKING
        availability = runCatching { if (ReposSource.exists("$owner/$finalName")) Availability.TAKEN else Availability.FREE }.getOrDefault(Availability.UNKNOWN)
    }
    val pending by AppGraph.outbox.state.collectAsStateWithLifecycle()
    val failed: Outbox.Pending? = pending.firstOrNull { it.id == sending && it.error != null }
    // true while somebody looks, else a message has to say how it went
    val watching = remember { java.util.concurrent.atomic.AtomicBoolean(true) }
    DisposableEffect(Unit) { onDispose { watching.set(false) } }
    LaunchedEffect(sending) {
        val id = sending ?: return@LaunchedEffect
        val repo = created
        if (!ReposEdits.delivered(id) || repo == null) {
            sending = null
            return@LaunchedEffect
        }
        born++
        feel.play(Moments.born)
        delay(io.github.professorengineergit.tentako.ui.BIRTH_MS)
        sending = null
        Snacks.show(Snack(R.string.repos_created, listOf(repo)))
        main.back()
        main.repos(RepoPaths.repo(repo))
    }

    fun create() {
        if (AppGraph.session.demo) {
            if (born == 0) scope.launch {
                born++
                feel.play(Moments.born)
                delay(io.github.professorengineergit.tentako.ui.BIRTH_MS)
                main.back()
                Snacks.show(Snack(R.string.repos_demo_not_sent))
            }
            return
        }
        val body = RepoNames.createBody(owner, finalName, description, visibility, templateRepo != null, readme, gitignore, license, sha256 && templateRepo == null)
        val path = when {
            templateRepo != null -> "/repos/$templateRepo/generate"
            isOrg -> "/orgs/$owner/repos"
            else -> "/user/repos"
        }
        val repo = "$owner/$finalName"
        val typed = AppGraph.drafts.get(DRAFT)
        created = repo
        val id = AppGraph.outbox.add(Outbox.Kind.REQUEST, 0, method = "POST", path = path, body = body, idempotent = false, tag = "repos:create:$repo").id
        sending = id
        AppGraph.scope.launch {
            if (!ReposEdits.delivered(id)) return@launch
            if (AppGraph.drafts.get(DRAFT).let { it == typed || it.isEmpty() }) AppGraph.drafts.put(DRAFT, "")
            if (!watching.get()) Snacks.show(Snack(R.string.repos_created, listOf(repo), action = R.string.repos_open_created) { main.repos(RepoPaths.repo(repo)) })
        }
    }

    Box(Modifier.fillMaxSize()) {
    ScreenScaffold(stringResource(R.string.repos_new_repo), main) { padding ->
        Box(Modifier.fillMaxSize().underBars(padding).imePadding(), contentAlignment = Alignment.TopCenter) {
            Column(Modifier.widthIn(max = ReadableWidth).fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 8.dp).padding(bottom = LocalCoveredEnd.current), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                if (failed != null) {
                    Surface(color = MaterialTheme.colorScheme.errorContainer, contentColor = MaterialTheme.colorScheme.onErrorContainer, shape = MaterialTheme.shapes.medium) {
                        Column(Modifier.padding(12.dp)) {
                            Text(stringResource(R.string.pending_failed, failed.error.orEmpty()))
                            Row {
                                TextButton(onClick = { AppGraph.outbox.retry(failed.id) }) { Text(stringResource(R.string.retry)) }
                                TextButton(onClick = { AppGraph.outbox.cancel(failed.id); sending = null }) { Text(stringResource(R.string.repos_discard)) }
                            }
                        }
                    }
                }
                Label(R.string.repos_owner)
                var ownerMenu by remember { mutableStateOf(false) }
                Box {
                    Row(Modifier.fillMaxWidth().clickable { ownerMenu = true }.padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                        if (owner.isNotEmpty()) Avatar(owner, null, 28.dp, square = isOrg)
                        Text(owner.ifEmpty { "…" }, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.padding(start = 12.dp).weight(1f))
                        Icon(RepoIcons.Down, stringResource(R.string.repos_owner))
                    }
                    DropdownMenu(expanded = ownerMenu, onDismissRequest = { ownerMenu = false }) {
                        (listOfNotNull(me) + orgState.loaded?.value.orEmpty().map { it.login }).forEach { login ->
                            DropdownMenuItem(text = { Text(login) }, leadingIcon = { Avatar(login, null, 24.dp, square = login != me) }, onClick = { owner = login; ownerMenu = false })
                        }
                    }
                }
                OutlinedTextField(
                    name, { name = it.oneLine() }, singleLine = true, modifier = Modifier.fillMaxWidth(),
                    label = { Text(stringResource(R.string.repos_repo_name)) },
                    isError = name.isNotEmpty() && (!valid || availability == Availability.TAKEN),
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.None, autoCorrectEnabled = false),
                    supportingText = {
                        val colors = LocalStateColors.current
                        when {
                            name.isEmpty() -> Text(stringResource(R.string.repos_repo_name_hint))
                            !valid -> Text(stringResource(R.string.repos_repo_name_invalid))
                            availability == Availability.TAKEN -> Text(stringResource(R.string.repos_name_taken, "$owner/$finalName"))
                            availability == Availability.FREE && finalName != name.trim() -> Text(stringResource(R.string.repos_name_becomes, finalName), color = colors.open)
                            availability == Availability.FREE -> Text(stringResource(R.string.repos_name_free, "$owner/$finalName"), color = colors.open)
                            availability == Availability.CHECKING -> Text(stringResource(R.string.repos_name_checking))
                        }
                    },
                )
                OutlinedTextField(description, { description = it.oneLine() }, modifier = Modifier.fillMaxWidth(), label = { Text(stringResource(R.string.repos_description_optional)) }, maxLines = 3)
                Label(R.string.repos_visibility)
                Column(Modifier.selectableGroup()) {
                    val options = listOfNotNull(
                        Triple("public", R.string.repos_public, R.string.repos_public_text),
                        Triple("private", R.string.repos_private, R.string.repos_private_text),
                        if (isOrg && templateRepo == null) Triple("internal", R.string.repos_internal, R.string.repos_internal_text) else null,
                    )
                    options.forEach { (value, title, text) ->
                        Row(Modifier.fillMaxWidth().selectable(visibility == value, role = Role.RadioButton) { visibility = value }.padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                            RadioButton(visibility == value, onClick = null)
                            Column(Modifier.padding(start = 12.dp)) {
                                Text(stringResource(title), style = MaterialTheme.typography.bodyLarge)
                                Text(stringResource(text), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    }
                }
                OutlinedTextField(
                    template, { template = it.oneLine().trim() }, singleLine = true, modifier = Modifier.fillMaxWidth(),
                    label = { Text(stringResource(R.string.repos_template)) }, placeholder = { Text("owner/template") },
                    isError = !templateValid, supportingText = { Text(stringResource(R.string.repos_template_hint)) },
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.None, autoCorrectEnabled = false),
                )
                if (templateRepo == null) {
                    Label(R.string.repos_initialize)
                    Row(Modifier.fillMaxWidth().toggleable(readme, role = Role.Switch) { readme = it }.padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text(stringResource(R.string.repos_add_readme), style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
                        Switch(readme, onCheckedChange = null)
                    }
                    Picker(R.string.repos_gitignore, gitignore, templateList.map { it to it }) { gitignore = it }
                    Picker(R.string.repos_license, license?.let { key -> licenseList.firstOrNull { it.first == key }?.second ?: key }, licenseList) { license = it }
                    Label(R.string.repos_object_format)
                    Column(Modifier.selectableGroup()) {
                        listOf(false to R.string.repos_sha1, true to R.string.repos_sha256).forEach { (value, title) ->
                            Row(Modifier.fillMaxWidth().selectable(sha256 == value, role = Role.RadioButton) { sha256 = value }.padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                                RadioButton(sha256 == value, onClick = null)
                                Column(Modifier.padding(start = 12.dp)) {
                                    Text(stringResource(title), style = MaterialTheme.typography.bodyLarge)
                                    Text(
                                        stringResource(if (value) R.string.repos_sha256_text else R.string.repos_sha1_text),
                                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            }
                        }
                    }
                }
                Spacer(Modifier.size(4.dp))
                Button(
                    onClick = ::create,
                    enabled = valid && templateValid && sending == null && availability != Availability.TAKEN && availability != Availability.CHECKING,
                    modifier = Modifier.align(Alignment.End),
                ) {
                    // the mark streams while github builds it
                    if (sending != null && failed == null) {
                        io.github.professorengineergit.tentako.ui.ParticleMark(1f, busy = true, size = 20.dp, scatter = 6.dp)
                        Spacer(Modifier.size(8.dp))
                    }
                    Text(stringResource(if (sending != null && failed == null) R.string.repos_creating else R.string.repos_create_repo))
                }
            }
        }
    }
    if (born > 0) io.github.professorengineergit.tentako.ui.BirthScene("$owner/$finalName", Modifier.matchParentSize())
    }
}

private const val DRAFT = "repos:create-repo"

/** until the mark has gathered on the button and was seen */

@Composable
private fun Label(@StringRes text: Int) {
    Text(stringResource(text), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary, modifier = Modifier.padding(top = 4.dp))
}

/** or none */
@Composable
private fun Picker(@StringRes title: Int, current: String?, options: List<Pair<String, String>>, onPick: (String?) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Box {
        Row(Modifier.fillMaxWidth().clickable { open = true }.padding(vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(stringResource(title), style = MaterialTheme.typography.bodyLarge)
                Text(current ?: stringResource(R.string.repos_none), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Icon(RepoIcons.Down, null)
        }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }, modifier = Modifier.heightIn(max = 420.dp)) {
            DropdownMenuItem(text = { Text(stringResource(R.string.repos_none)) }, onClick = { onPick(null); open = false })
            options.forEach { (key, label) -> DropdownMenuItem(text = { Text(label) }, onClick = { onPick(key); open = false }) }
        }
    }
    Spacer(Modifier.width(0.dp))
}
