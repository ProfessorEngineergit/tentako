package io.github.professorengineergit.tentako.features.people

import kotlinx.serialization.Serializable
import io.github.professorengineergit.tentako.data.AppGraph
import androidx.compose.ui.platform.LocalContext
import androidx.compose.runtime.remember
import androidx.compose.runtime.LaunchedEffect
import android.text.format.DateUtils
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilterChip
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
import java.time.LocalDate
import java.time.ZoneId

@Serializable
private data class ProfileDraft(
    val name: String, val bio: String, val company: String, val location: String, val blog: String, val twitter: String, val hireable: Boolean,
    val emoji: String, val message: String, val busy: Boolean,
)

/** GitHub clears it at that time */
private enum class Expiry(val label: Int) { KEEP(R.string.people_expiry_keep), NEVER(R.string.people_expiry_never), HOUR(R.string.people_expiry_hour), TODAY(R.string.people_expiry_today), WEEK(R.string.people_expiry_week) }

private fun Expiry.at(now: Long?): Long? = when (this) {
    Expiry.KEEP -> now
    Expiry.NEVER -> null
    Expiry.HOUR -> System.currentTimeMillis() + 3_600_000L
    Expiry.TODAY -> LocalDate.now().plusDays(1).atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli()
    Expiry.WEEK -> LocalDate.now().plusDays(7).atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli()
}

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
    val end = me.status?.expiresAt?.takeIf { it > System.currentTimeMillis() }
    val unchanged = if (end != null) Expiry.KEEP else Expiry.NEVER
    val saved = remember { AppGraph.drafts.get(PeopleDrafts.PROFILE).takeIf { it.isNotBlank() }?.let { runCatching { PeopleDrafts.json.decodeFromString<ProfileDraft>(it) }.getOrNull() } }
    val statusBefore = StatusEdit(me.status?.emoji.orEmpty(), me.status?.message.orEmpty(), me.status?.busy ?: false)
    var name by rememberSaveable { mutableStateOf(saved?.name ?: before.name) }
    var bio by rememberSaveable { mutableStateOf(saved?.bio ?: before.bio) }
    var company by rememberSaveable { mutableStateOf(saved?.company ?: before.company) }
    var location by rememberSaveable { mutableStateOf(saved?.location ?: before.location) }
    var blog by rememberSaveable { mutableStateOf(saved?.blog ?: before.blog) }
    var twitter by rememberSaveable { mutableStateOf(saved?.twitter ?: before.twitter) }
    var hireable by rememberSaveable { mutableStateOf(saved?.hireable ?: before.hireable) }
    var emoji by rememberSaveable { mutableStateOf(saved?.emoji ?: statusBefore.emoji) }
    var message by rememberSaveable { mutableStateOf(saved?.message ?: statusBefore.message) }
    var busy by rememberSaveable { mutableStateOf(saved?.busy ?: statusBefore.busy) }
    var expiry by rememberSaveable { mutableStateOf(unchanged) }
    val after = ProfileEdit(name, bio, company, location, blog, twitter, hireable)
    val profileBody = PeopleBodies.profile(before, after)
    val statusChanged = emoji != statusBefore.emoji || message != statusBefore.message || busy != statusBefore.busy || expiry != unchanged
    val dirty = profileBody != null || statusChanged
    // only an undone Save leaves one, it is used up by opening it
    LaunchedEffect(Unit) { AppGraph.drafts.put(PeopleDrafts.PROFILE, "") }
    val valid = bio.length <= 160 && message.length <= 80

    fun save(): Boolean {
        val typed = PeopleDrafts.json.encodeToString(ProfileDraft(name, bio, company, location, blog, twitter, hireable, emoji, message, busy))
        val undo = {
            AppGraph.drafts.put(PeopleDrafts.PROFILE, typed)
            loader.edit { me }
        }
        if (profileBody != null) {
            PeopleWrites.send("PATCH", "/user", profileBody, "profile:me", R.string.people_snack_profile_saved, onUndo = undo)
        }
        if (statusChanged) {
            val status = StatusEdit(emoji, message, busy, expiry.at(end))
            PeopleWrites.graphql(PeopleBodies.status(status), "profile:status", R.string.people_snack_status_saved, idempotent = true, onUndo = undo)
        }
        // optimistic, replaced by GitHub's answer once sent
        loader.edit {
            it.copy(
                name = name.ifBlank { null }, bio = bio.ifBlank { null }, company = company.ifBlank { null },
                location = location.ifBlank { null }, websiteUrl = blog.ifBlank { null }, twitter = twitter.removePrefix("@").ifBlank { null },
                hireable = hireable,
                status = if (emoji.isBlank() && message.isBlank() && !busy) null else UserStatus(emoji.ifBlank { null }, message, busy, expiry.at(end)),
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
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        emoji, { emoji = it.take(40) }, label = { Text(stringResource(R.string.people_field_emoji)) }, singleLine = true,
                        placeholder = { Text(":coffee:") }, modifier = Modifier.weight(0.35f),
                    )
                    OutlinedTextField(
                        message, { message = it }, label = { Text(stringResource(R.string.people_field_status)) }, singleLine = true,
                        isError = message.length > 80, modifier = Modifier.weight(0.65f),
                    )
                }
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf("🌴" to R.string.people_preset_holiday, "🤒" to R.string.people_preset_sick, "🎯" to R.string.people_preset_focus).forEach { (e, text) ->
                        val label = stringResource(text)
                        FilterChip(selected = emoji == e && message == label, onClick = { emoji = e; message = label }, label = { Text("$e $label") })
                    }
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(stringResource(R.string.people_busy))
                        Text(stringResource(R.string.people_busy_hint), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Switch(busy, { busy = it })
                }
                Text(stringResource(R.string.people_clear_status_after), style = MaterialTheme.typography.labelLarge)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Expiry.entries.filter { it != Expiry.KEEP || end != null }.forEach { e ->
                        val label = if (e == Expiry.KEEP) stringResource(e.label, DateUtils.formatDateTime(LocalContext.current, end ?: 0, DateUtils.FORMAT_SHOW_DATE or DateUtils.FORMAT_SHOW_TIME or DateUtils.FORMAT_ABBREV_ALL)) else stringResource(e.label)
                        FilterChip(selected = expiry == e, onClick = { expiry = e }, label = { Text(label) })
                    }
                }
                TextButton(onClick = { emoji = ""; message = ""; busy = false; expiry = Expiry.NEVER }) { Text(stringResource(R.string.people_clear_status)) }
            }
        }
    }
}

@Composable
private fun Field(value: String, onChange: (String) -> Unit, label: Int, hint: Int? = null, keyboard: KeyboardType = KeyboardType.Text) {
    OutlinedTextField(
        value, onChange, label = { Text(stringResource(label)) }, singleLine = true,
        supportingText = hint?.let { { Text(stringResource(it)) } },
        keyboardOptions = KeyboardOptions(keyboardType = keyboard), modifier = Modifier.fillMaxWidth(),
    )
}
