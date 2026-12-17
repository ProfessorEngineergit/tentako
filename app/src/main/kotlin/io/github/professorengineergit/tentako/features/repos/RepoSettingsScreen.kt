package io.github.professorengineergit.tentako.features.repos

import androidx.annotation.StringRes
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Clear
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.InputChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import io.github.professorengineergit.tentako.R
import io.github.professorengineergit.tentako.core.GitHubApi
import io.github.professorengineergit.tentako.data.AppGraph
import io.github.professorengineergit.tentako.data.Outbox
import io.github.professorengineergit.tentako.ui.MainViewModel
import io.github.professorengineergit.tentako.ui.Route
import io.github.professorengineergit.tentako.ui.ScreenScaffold
import io.github.professorengineergit.tentako.ui.SectionHeader
import io.github.professorengineergit.tentako.ui.Snack
import io.github.professorengineergit.tentako.ui.Snacks
import io.github.professorengineergit.tentako.ui.TentakoIcons
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.put

/** Settings that are waiting to be sent, laid over what GitHub last said, so changes show at once. */
object RepoSettingsLogic {
    fun effective(loaded: JsonObject, pendingBodies: List<String>): JsonObject {
        val out = loaded.toMutableMap()
        for (body in pendingBodies) {
            val patch = runCatching { GitHubApi.decoder.parseToJsonElement(body) as JsonObject }.getOrNull() ?: continue
            // Topics are sent as "names" but read back as "topics".
            patch.forEach { (k, v) -> out[if (k == "names") "topics" else k] = v }
        }
        return JsonObject(out)
    }

    fun bool(json: JsonObject, key: String) = (json[key] as? JsonPrimitive)?.booleanOrNull == true
    fun text(json: JsonObject, key: String) = (json[key] as? JsonPrimitive)?.contentOrNull.orEmpty()
    fun list(json: JsonObject, key: String) = (json[key] as? JsonArray)?.mapNotNull { (it as? JsonPrimitive)?.contentOrNull }.orEmpty()

    /** Topics as GitHub accepts them: lowercase letters, digits and dashes. */
    fun topic(text: String): String = text.trim().lowercase().replace(Regex("[^a-z0-9-]+"), "-").trim('-').take(50)
}

private fun tag(repo: String) = "repos:settings:$repo"

private fun send(repo: String, method: String, path: String, body: String?, @StringRes text: Int, idempotent: Boolean = true, delay: Boolean = true): Outbox.Pending? {
    if (AppGraph.session.demo) {
        Snacks.show(Snack(R.string.repos_demo_not_sent))
        return null
    }
    val wait = if (delay) AppGraph.settings.value.undoSeconds * 1000L else 0L
    val item = AppGraph.outbox.add(Outbox.Kind.REQUEST, wait, method = method, path = path, body = body, idempotent = idempotent, tag = tag(repo))
    Snacks.show(Snack(text, action = if (wait > 0) R.string.undo else null) {
        if (AppGraph.outbox.cancel(item.id) == null) Snacks.show(Snack(R.string.too_late_to_undo))
    })
    return item
}

private fun patch(repo: String, @StringRes text: Int = R.string.repos_snack_saving, build: kotlinx.serialization.json.JsonObjectBuilder.() -> Unit) =
    send(repo, "PATCH", "/repos/$repo", buildJsonObject(build).toString(), text)

private enum class Danger { VISIBILITY, RENAME, ARCHIVE }

/** Settings of a repository for its admins. What has no API opens on the web. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun RepoSettingsScreen(repo: String, main: MainViewModel) {
    val model: LoadModel<JsonObject> = viewModel(key = "repos:settings:$repo") { LoadModel { ReposSource.repoJson(repo, it) } }
    val pending by AppGraph.outbox.state.collectAsStateWithLifecycle()
    val mine = pending.filter { it.tag == tag(repo) }
    val failed = mine.filter { it.error != null }
    var danger by rememberSaveable { mutableStateOf<Danger?>(null) }
    var branchPicker by rememberSaveable { mutableStateOf(false) }
    var invite by rememberSaveable { mutableStateOf(false) }
    val web = "https://github.com/$repo/settings"

    ScreenScaffold(stringResource(R.string.repos_settings_repo), main, subtitle = repo) { padding ->
        Loadable(model, Modifier.padding(padding), onWeb = { main.webLink = web }) { loaded ->
            val s = RepoSettingsLogic.effective(loaded, mine.filter { it.error == null && (it.method == "PATCH" || it.path?.endsWith("/topics") == true) }.mapNotNull { it.body })
            LazyColumn(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally) {
                failed.forEach { item ->
                    item(key = item.id) {
                        Column(Modifier.widthIn(max = ReadableWidth).fillMaxWidth().padding(horizontal = 20.dp, vertical = 4.dp)) {
                            Text(stringResource(R.string.pending_failed, item.error.orEmpty()), color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium)
                            Row {
                                TextButton(onClick = { AppGraph.outbox.retry(item.id) }) { Text(stringResource(R.string.send_now)) }
                                TextButton(onClick = { AppGraph.outbox.cancel(item.id) }) { Text(stringResource(R.string.repos_discard)) }
                            }
                        }
                    }
                }
                item { Section(R.string.repos_general) }
                item { General(repo, s) }
                item { Section(R.string.repos_topics) }
                item { Topics(repo, RepoSettingsLogic.list(s, "topics")) }
                item { Section(R.string.repos_features) }
                listOf(
                    "has_issues" to R.string.repos_issues, "has_wiki" to R.string.repos_wiki,
                    "has_projects" to R.string.repos_projects, "has_discussions" to R.string.repos_discussions,
                ).forEach { (key, label) -> item(key = key) { Toggle(label, RepoSettingsLogic.bool(s, key)) { v -> patch(repo) { put(key, v) } } } }
                item { Section(R.string.repos_pull_requests_settings) }
                listOf(
                    "allow_merge_commit" to R.string.repos_allow_merge, "allow_squash_merge" to R.string.repos_allow_squash,
                    "allow_rebase_merge" to R.string.repos_allow_rebase, "allow_auto_merge" to R.string.repos_allow_auto_merge,
                    "delete_branch_on_merge" to R.string.repos_delete_head,
                ).forEach { (key, label) -> item(key = key) { Toggle(label, RepoSettingsLogic.bool(s, key)) { v -> patch(repo) { put(key, v) } } } }
                item {
                    Row(Modifier.widthIn(max = ReadableWidth).fillMaxWidth().clickable { branchPicker = true }.padding(horizontal = 20.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(stringResource(R.string.repos_default_branch), style = MaterialTheme.typography.bodyLarge)
                            Text(RepoSettingsLogic.text(s, "default_branch"), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Icon(RepoIcons.Branch, null)
                    }
                }
                item { Section(R.string.repos_collaborators) }
                item { Collaborators(repo, onInvite = { invite = true }) }
                item { Section(R.string.repos_more_on_web) }
                listOf(
                    "$web/branches" to R.string.repos_web_branch_rules, "$web/secrets/actions" to R.string.repos_web_secrets,
                    "$web/pages" to R.string.repos_web_pages, "$web/hooks" to R.string.repos_web_hooks, web to R.string.repos_web_all,
                ).forEach { (url, label) ->
                    item(key = url) {
                        Row(Modifier.widthIn(max = ReadableWidth).fillMaxWidth().clickable { main.webLink = url }.padding(horizontal = 20.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text(stringResource(label), style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
                            Icon(TentakoIcons.OpenInNew, stringResource(R.string.open_in_web), Modifier.size(18.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
                item { Section(R.string.repos_danger_zone) }
                val isPrivate = RepoSettingsLogic.text(s, "visibility") != "public"
                val archived = RepoSettingsLogic.bool(s, "archived")
                listOf(
                    Danger.VISIBILITY to if (isPrivate) R.string.repos_make_public else R.string.repos_make_private,
                    Danger.RENAME to R.string.repos_rename,
                    Danger.ARCHIVE to if (archived) R.string.repos_unarchive else R.string.repos_archive,
                ).forEach { (kind, label) ->
                    item(key = kind.name) {
                        Row(Modifier.widthIn(max = ReadableWidth).fillMaxWidth().clickable { danger = kind }.padding(horizontal = 20.dp, vertical = 12.dp)) {
                            Text(stringResource(label), style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.error)
                        }
                    }
                }
                // Deleting needs the delete_repo permission, which Tentako does not ask for: GitHub's page does it.
                item(key = "delete") {
                    Row(Modifier.widthIn(max = ReadableWidth).fillMaxWidth().clickable { main.webLink = web }.padding(horizontal = 20.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(stringResource(R.string.repos_delete_repo), style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.error)
                            Text(stringResource(R.string.repos_delete_repo_web), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Icon(TentakoIcons.OpenInNew, stringResource(R.string.open_in_web), Modifier.size(18.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
                item { Box(Modifier.size(24.dp)) }
            }
            if (branchPicker) DefaultBranchDialog(repo, RepoSettingsLogic.text(s, "default_branch"), onDismiss = { branchPicker = false })
            danger?.let { kind ->
                DangerDialog(repo, kind, RepoSettingsLogic.text(s, "visibility") != "public", RepoSettingsLogic.bool(s, "archived"), main) { danger = null }
            }
        }
    }
    if (invite) InviteDialog(repo) { invite = false }
}

@Composable
private fun Section(@StringRes text: Int) {
    Box(Modifier.widthIn(max = ReadableWidth).fillMaxWidth()) { SectionHeader(stringResource(text)) }
}

@Composable
private fun Toggle(@StringRes title: Int, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        Modifier.widthIn(max = ReadableWidth).fillMaxWidth().toggleable(checked, role = Role.Switch, onValueChange = onChange).padding(horizontal = 20.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(stringResource(title), style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
        Switch(checked, onCheckedChange = null)
    }
}

@Composable
private fun General(repo: String, s: JsonObject) {
    val description0 = RepoSettingsLogic.text(s, "description")
    val homepage0 = RepoSettingsLogic.text(s, "homepage")
    var description by rememberSaveable(description0) { mutableStateOf(description0) }
    var homepage by rememberSaveable(homepage0) { mutableStateOf(homepage0) }
    Column(Modifier.widthIn(max = ReadableWidth).fillMaxWidth().padding(horizontal = 20.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedTextField(description, { description = it }, label = { Text(stringResource(R.string.repos_description)) }, modifier = Modifier.fillMaxWidth(), maxLines = 4)
        OutlinedTextField(
            homepage, { homepage = it.trim() }, label = { Text(stringResource(R.string.repos_website)) }, singleLine = true, modifier = Modifier.fillMaxWidth(),
            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.None, autoCorrectEnabled = false),
        )
        Button(
            enabled = description != description0 || homepage != homepage0, modifier = Modifier.align(Alignment.End),
            onClick = { patch(repo) { put("description", description.trim()); put("homepage", homepage) } },
        ) { Text(stringResource(R.string.repos_save)) }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Topics(repo: String, topics: List<String>) {
    var input by rememberSaveable { mutableStateOf("") }
    fun save(next: List<String>) {
        val body = buildJsonObject { put("names", JsonArray(next.map { JsonPrimitive(it) })) }.toString()
        send(repo, "PUT", "/repos/$repo/topics", body, R.string.repos_snack_saving)
    }
    Column(Modifier.widthIn(max = ReadableWidth).fillMaxWidth().padding(horizontal = 20.dp)) {
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            topics.forEach { t ->
                InputChip(selected = false, onClick = { save(topics - t) }, label = { Text(t) }, trailingIcon = { Icon(Icons.Outlined.Clear, stringResource(R.string.repos_remove_topic, t), Modifier.size(16.dp)) })
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            OutlinedTextField(
                input, { input = it }, singleLine = true, modifier = Modifier.weight(1f), label = { Text(stringResource(R.string.repos_add_topic)) },
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.None),
            )
            TextButton(enabled = RepoSettingsLogic.topic(input).isNotEmpty(), onClick = {
                val t = RepoSettingsLogic.topic(input)
                input = ""
                if (t !in topics) save(topics + t)
            }) { Text(stringResource(R.string.repos_add)) }
        }
    }
}

@Composable
private fun Collaborators(repo: String, onInvite: () -> Unit) {
    val model: PagedModel<Person> = viewModel(key = "repos:collaborators:$repo") { PagedModel { p, r -> ReposSource.collaborators(repo, p, r).chunk() } }
    val state by model.state.collectAsStateWithLifecycle()
    var remove by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(Unit) { if (!state.end && state.loadedOnce) model.more() }
    Column(Modifier.widthIn(max = ReadableWidth).fillMaxWidth()) {
        state.problem?.let { Text(it.message(), color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(horizontal = 20.dp)) }
        state.items.forEach { person ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.weight(1f)) { PersonRow(person) {} }
                IconButton(onClick = { remove = person.login }) { Icon(Icons.Outlined.Clear, stringResource(R.string.repos_remove_collaborator, person.login)) }
            }
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
        }
        TextButton(onClick = onInvite, modifier = Modifier.padding(horizontal = 12.dp)) { Text(stringResource(R.string.repos_invite)) }
    }
    remove?.let { login ->
        AlertDialog(
            onDismissRequest = { remove = null },
            title = { Text(stringResource(R.string.repos_remove_collaborator_title, login)) },
            text = { Text(stringResource(R.string.repos_remove_collaborator_text, repo)) },
            confirmButton = {
                TextButton(onClick = {
                    remove = null
                    send(repo, "DELETE", "/repos/$repo/collaborators/$login", null, R.string.repos_snack_saving)
                }) { Text(stringResource(R.string.repos_remove), color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = { TextButton(onClick = { remove = null }) { Text(stringResource(R.string.cancel)) } },
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun InviteDialog(repo: String, onDismiss: () -> Unit) {
    var login by rememberSaveable { mutableStateOf("") }
    var permission by rememberSaveable { mutableStateOf("push") }
    val valid = io.github.professorengineergit.tentako.core.GitHubLinks.isLogin(login.trim().removePrefix("@"))
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.repos_invite)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    login, { login = it }, singleLine = true, label = { Text(stringResource(R.string.repos_user_name)) },
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.None, autoCorrectEnabled = false),
                )
                Text(stringResource(R.string.repos_role), style = MaterialTheme.typography.labelLarge)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf("pull" to R.string.repos_role_read, "triage" to R.string.repos_role_triage, "push" to R.string.repos_role_write, "maintain" to R.string.repos_role_maintain, "admin" to R.string.repos_role_admin).forEach { (value, label) ->
                        FilterChip(selected = permission == value, onClick = { permission = value }, label = { Text(stringResource(label)) })
                    }
                }
            }
        },
        confirmButton = {
            TextButton(enabled = valid, onClick = {
                onDismiss()
                val user = login.trim().removePrefix("@")
                send(repo, "PUT", "/repos/$repo/collaborators/$user", buildJsonObject { put("permission", permission) }.toString(), R.string.repos_snack_inviting)
            }) { Text(stringResource(R.string.repos_invite_send)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
}

@Composable
private fun DefaultBranchDialog(repo: String, current: String, onDismiss: () -> Unit) {
    val model: PagedModel<Branch> = viewModel(key = "repos:branches:$repo") { PagedModel { p, r -> ReposSource.branches(repo, p, r).chunk() } }
    val state by model.state.collectAsStateWithLifecycle()
    var chosen by remember { mutableStateOf<String?>(null) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.repos_default_branch)) },
        text = {
            Column {
                Text(stringResource(R.string.repos_default_branch_text), style = MaterialTheme.typography.bodyMedium)
                LazyColumn(Modifier.heightIn(max = 320.dp)) {
                    items(state.items.size) { i ->
                        val name = state.items[i].name
                        Row(Modifier.fillMaxWidth().clickable { chosen = name }.padding(vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                            androidx.compose.material3.RadioButton(selected = (chosen ?: current) == name, onClick = null)
                            Text(name, modifier = Modifier.padding(start = 12.dp))
                        }
                    }
                    if (!state.end) item { LaunchedEffect(state.items.size) { model.more() } }
                }
            }
        },
        confirmButton = {
            TextButton(enabled = chosen != null && chosen != current, onClick = {
                onDismiss()
                patch(repo) { put("default_branch", chosen!!) }
            }) { Text(stringResource(R.string.repos_save)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
}

/** Big changes: the person types the repository's name to confirm, as on github.com. */
@Composable
private fun DangerDialog(repo: String, kind: Danger, isPrivate: Boolean, archived: Boolean, main: MainViewModel, onDismiss: () -> Unit) {
    var typed by rememberSaveable { mutableStateOf("") }
    var newName by rememberSaveable { mutableStateOf(repo.substringAfter('/')) }
    val confirmed = typed.trim() == repo
    val title = when (kind) {
        Danger.VISIBILITY -> if (isPrivate) R.string.repos_make_public else R.string.repos_make_private
        Danger.RENAME -> R.string.repos_rename
        Danger.ARCHIVE -> if (archived) R.string.repos_unarchive else R.string.repos_archive
    }
    val text = when (kind) {
        Danger.VISIBILITY -> if (isPrivate) R.string.repos_make_public_text else R.string.repos_make_private_text
        Danger.RENAME -> R.string.repos_rename_text
        Danger.ARCHIVE -> if (archived) R.string.repos_unarchive_text else R.string.repos_archive_text
    }
    val validName = RepoNames.isValid(newName) && newName != repo.substringAfter('/')
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(stringResource(text, repo))
                if (kind == Danger.RENAME) {
                    OutlinedTextField(newName, { newName = it.trim() }, singleLine = true, label = { Text(stringResource(R.string.repos_repo_name)) }, isError = !validName)
                } else {
                    Text(stringResource(R.string.repos_type_to_confirm, repo), style = MaterialTheme.typography.labelLarge)
                    OutlinedTextField(
                        typed, { typed = it }, singleLine = true, placeholder = { Text(repo) },
                        keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.None, autoCorrectEnabled = false),
                    )
                }
            }
        },
        confirmButton = {
            TextButton(enabled = if (kind == Danger.RENAME) validName else confirmed, onClick = {
                onDismiss()
                when (kind) {
                    Danger.VISIBILITY -> patch(repo) { put("visibility", if (isPrivate) "public" else "private") }
                    Danger.ARCHIVE -> patch(repo) { put("archived", !archived) }
                    Danger.RENAME -> {
                        patch(repo, R.string.repos_snack_renaming) { put("name", newName) }
                        main.selectTab(Route.Explore)
                    }
                }
            }) { Text(stringResource(title), color = MaterialTheme.colorScheme.error) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
}
