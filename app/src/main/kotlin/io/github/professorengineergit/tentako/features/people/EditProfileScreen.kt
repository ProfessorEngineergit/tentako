package io.github.professorengineergit.tentako.features.people

import io.github.professorengineergit.tentako.ui.oneLine
import kotlinx.serialization.Serializable
import io.github.professorengineergit.tentako.data.AppGraph
import androidx.compose.runtime.remember
import androidx.compose.runtime.LaunchedEffect
import io.github.professorengineergit.tentako.core.Hosts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.professorengineergit.tentako.R
import io.github.professorengineergit.tentako.ui.MainViewModel
import io.github.professorengineergit.tentako.ui.ScreenScaffold
import io.github.professorengineergit.tentako.ui.SectionHeader

@Serializable
private data class ProfileDraft(
    val name: String, val bio: String, val company: String, val location: String, val blog: String, val twitter: String, val hireable: Boolean,
)

// nothing sent before Save, leaving asks first
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun EditProfileScreen(main: MainViewModel) {
    val loader = rememberLoader("me") { PeopleApi.me(it) }
    val state by loader.state.collectAsStateWithLifecycle()
    val me = state.loaded?.value
    if (me == null) {
        ScreenScaffold(stringResource(R.string.people_edit_profile), main) { padding ->
            Box(Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.Center) {
                if (state.problem != null) Failure(state.problem!!, state.forbidden, "${Hosts.web}/settings/profile", main) { loader.load(true) }
                else LoadingIndicator()
            }
        }
        return
    }
    EditForm(me, loader, main)
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun EditForm(me: Profile, loader: Loader<Profile>, main: MainViewModel) {
    val before = ProfileEdit.of(me)
    val saved = remember { AppGraph.drafts.get(PeopleDrafts.PROFILE).takeIf { it.isNotBlank() }?.let { runCatching { PeopleDrafts.json.decodeFromString<ProfileDraft>(it) }.getOrNull() } }
    var name by rememberSaveable { mutableStateOf(saved?.name ?: before.name) }
    var bio by rememberSaveable { mutableStateOf(saved?.bio ?: before.bio) }
    var company by rememberSaveable { mutableStateOf(saved?.company ?: before.company) }
    var location by rememberSaveable { mutableStateOf(saved?.location ?: before.location) }
    var blog by rememberSaveable { mutableStateOf(saved?.blog ?: before.blog) }
    var twitter by rememberSaveable { mutableStateOf(saved?.twitter ?: before.twitter) }
    var hireable by rememberSaveable { mutableStateOf(saved?.hireable ?: before.hireable) }
    val after = ProfileEdit(name, bio, company, location, blog, twitter, hireable)
    val profileBody = PeopleBodies.profile(before, after)
    val dirty = profileBody != null
    // only an undone Save leaves one, it is used up by opening it
    LaunchedEffect(Unit) { AppGraph.drafts.put(PeopleDrafts.PROFILE, "") }
    val valid = bio.length <= 160

    fun save(): Boolean {
        val typed = PeopleDrafts.json.encodeToString(ProfileDraft(name, bio, company, location, blog, twitter, hireable))
        val undo = {
            AppGraph.drafts.put(PeopleDrafts.PROFILE, typed)
            loader.edit { me.copy(status = it.status) }
        }
        if (profileBody != null) {
            PeopleWrites.send("PATCH", "/user", profileBody, "profile:me", R.string.people_snack_profile_saved, onUndo = undo)
        }
        // optimistic, replaced by GitHub's answer once sent
        loader.edit {
            it.copy(
                name = name.ifBlank { null }, bio = bio.ifBlank { null }, company = company.ifBlank { null },
                location = location.ifBlank { null }, websiteUrl = blog.ifBlank { null }, twitter = twitter.removePrefix("@").ifBlank { null },
                hireable = hireable,
            )
        }
        main.back()
        return true
    }

    EditorScaffold(
        stringResource(R.string.people_edit_profile), main, dirty,
        actionLabel = stringResource(R.string.people_save), actionEnabled = dirty && valid, onAction = ::save,
    ) { padding ->
        Column(
            Modifier.fillMaxSize().padding(padding).imePadding().verticalScroll(rememberScrollState()).padding(bottom = 24.dp),
        ) {
            FailedChanges("profile:", Modifier.padding(horizontal = 16.dp))
            SectionHeader(stringResource(R.string.people_profile))
            Column(Modifier.padding(horizontal = 20.dp).widthIn(max = 640.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Field(name, { name = it }, R.string.people_field_name)
                OutlinedTextField(
                    bio, { bio = it }, label = { Text(stringResource(R.string.people_field_bio)) }, minLines = 3, maxLines = 6,
                    isError = bio.length > 160, supportingText = { Text("${bio.length} / 160") }, modifier = Modifier.fillMaxWidth(),
                )
                Field(company, { company = it }, R.string.people_field_company, R.string.people_field_company_hint)
                Field(location, { location = it }, R.string.people_field_location)
                Field(blog, { blog = it }, R.string.people_field_website, keyboard = KeyboardType.Uri)
                Field(twitter, { twitter = it }, R.string.people_field_twitter)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(stringResource(R.string.people_field_hireable))
                        Text(stringResource(R.string.people_field_hireable_hint), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Switch(hireable, { hireable = it })
                }
                // pronouns and socials other than X have no API field yet
                TextButton(onClick = { main.webLink = "${Hosts.web}/settings/profile" }) { Text(stringResource(R.string.people_more_on_web)) }
            }
            SectionHeader(stringResource(R.string.people_status))
            Column(Modifier.padding(horizontal = 20.dp).widthIn(max = 640.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                StatusButton(me, loader)
            }
        }
    }
}

@Composable
private fun Field(value: String, onChange: (String) -> Unit, label: Int, hint: Int? = null, keyboard: KeyboardType = KeyboardType.Text) {
    OutlinedTextField(
        value, { onChange(it.oneLine()) }, label = { Text(stringResource(label)) }, singleLine = true,
        supportingText = hint?.let { { Text(stringResource(it)) } },
        keyboardOptions = KeyboardOptions(keyboardType = keyboard), modifier = Modifier.fillMaxWidth(),
    )
}
