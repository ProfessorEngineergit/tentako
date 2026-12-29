package io.github.professorengineergit.tentako.ui

import android.content.Context
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import io.github.professorengineergit.tentako.R
import io.github.professorengineergit.tentako.core.Hosts
import io.github.professorengineergit.tentako.data.AppGraph
import io.github.professorengineergit.tentako.data.Session
import io.github.professorengineergit.tentako.data.Updates
import io.github.professorengineergit.tentako.features.repos.RepoIcons
import io.github.professorengineergit.tentako.features.repos.ReposActions
import io.github.professorengineergit.tentako.features.repos.ReposSource
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/** asks for a star on GitHub, once. The days are only counted on the phone */
object StarAsk {
    private const val WEEK = 7
    private const val KEEP = 60
    /** ignored on this many days is a no as well */
    private const val LOOKS = 3

    private val prefs by lazy { AppGraph.context.getSharedPreferences("star", Context.MODE_PRIVATE) }
    private val openFlow = MutableStateFlow(false)
    val open: StateFlow<Boolean> = openFlow.asStateFlow()
    private var checked = 0L

    /** all in days. Somebody who comes back most days, or now and then for longer, and not right after an update */
    fun due(today: Long, installed: Long, updated: Long, used: Collection<Long>): Boolean {
        if (today - installed < WEEK || today == updated) return false
        return used.count { today - it in 0 until 14 } >= 5 || used.count { today - it in 0 until KEEP } >= 8
    }

    fun ignored(looks: Collection<Long>, today: Long): Boolean = today !in looks && looks.size >= LOOKS

    /** the app came to the front */
    fun used() {
        if (AppGraph.session.state.value != Session.Kind.ACCOUNT || Hosts.enterprise || prefs.getBoolean("done", false)) {
            openFlow.value = false
            return
        }
        val today = LocalDate.now().toEpochDay()
        val used = (days("used") + today).filter { today - it in 0 until KEEP }.toSet()
        save("used", used)
        if (ignored(days("looks"), today)) return finish()
        val app = AppGraph.context.packageManager.getPackageInfo(AppGraph.context.packageName, 0)
        if (!due(today, dayOf(app.firstInstallTime), dayOf(app.lastUpdateTime), used)) {
            openFlow.value = false
            return
        }
        openFlow.value = prefs.getBoolean("ready", false)
        if (checked == today) return
        checked = today
        AppGraph.scope.launch {
            try {
                val starred = ReposSource.isStarred(Updates.REPO)
                if (starred) finish()
                else if (!prefs.getBoolean("done", false)) {
                    prefs.edit().putBoolean("ready", true).apply()
                    openFlow.value = true
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                // offline, or the token may not see stars
                checked = 0
            }
        }
    }

    fun seen() = save("looks", days("looks") + LocalDate.now().toEpochDay())

    /** never again */
    fun finish() {
        prefs.edit().clear().putBoolean("done", true).apply()
        openFlow.value = false
    }

    private fun days(key: String): Set<Long> = prefs.getStringSet(key, null).orEmpty().mapNotNull(String::toLongOrNull).toSet()
    private fun save(key: String, days: Set<Long>) = prefs.edit().putStringSet(key, days.map(Long::toString).toSet()).apply()
    private fun dayOf(millis: Long): Long = Instant.ofEpochMilli(millis).atZone(ZoneId.systemDefault()).toLocalDate().toEpochDay()
}

@Composable
fun StarCard(onLook: () -> Unit, modifier: Modifier = Modifier) {
    LaunchedEffect(Unit) { StarAsk.seen() }
    GroupCard(modifier) {
        Row(Modifier.clickable { StarAsk.finish(); onLook() }.padding(start = 16.dp, end = 16.dp, top = 16.dp), Arrangement.spacedBy(16.dp)) {
            Icon(RepoIcons.Star, null, Modifier.size(24.dp), tint = MaterialTheme.colorScheme.primary)
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(stringResource(R.string.star_ask_title), style = MaterialTheme.typography.titleMedium)
                Text(stringResource(R.string.star_ask_text), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp), Arrangement.spacedBy(8.dp, Alignment.End), Alignment.CenterVertically) {
            TextButton(StarAsk::finish) { Text(stringResource(R.string.star_ask_no)) }
            FilledTonalButton({ StarAsk.finish(); ReposActions.star(Updates.REPO, true) }) { Text(stringResource(R.string.star_ask_yes)) }
        }
    }
}
