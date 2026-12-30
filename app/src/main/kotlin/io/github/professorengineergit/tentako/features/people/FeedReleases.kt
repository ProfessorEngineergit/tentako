package io.github.professorengineergit.tentako.features.people

import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.material3.TextButton
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import io.github.professorengineergit.tentako.ui.MarkdownText
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import io.github.professorengineergit.tentako.R
import io.github.professorengineergit.tentako.background.ReleaseRules
import io.github.professorengineergit.tentako.background.WatchedRelease
import io.github.professorengineergit.tentako.core.GitHubApi
import io.github.professorengineergit.tentako.core.Staleness
import io.github.professorengineergit.tentako.data.AppGraph
import io.github.professorengineergit.tentako.features.repos.Badge
import io.github.professorengineergit.tentako.features.repos.PrereleaseColor
import io.github.professorengineergit.tentako.ui.MainViewModel
import io.github.professorengineergit.tentako.ui.Problem
import io.github.professorengineergit.tentako.ui.problem
import io.github.professorengineergit.tentako.ui.timeText
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/** new versions of everything we starred, newest first */
class StarReleases : ViewModel() {
    data class State(
        val releases: List<WatchedRelease> = emptyList(),
        /** node id to its notes, "" when it has none */
        val notes: Map<String, String> = emptyMap(),
        val loading: Boolean = false,
        val problem: Problem? = null,
        val fetchedAt: Long? = null,
        val stale: Staleness? = null,
    )

    private val current = MutableStateFlow(State())
    val state: StateFlow<State> = current.asStateFlow()
    private var job: Job? = null
    private val asked = mutableSetOf<String>()

    /** one request per 100 stars, so without [refresh] only once in a while */
    fun load(refresh: Boolean) {
        val s = current.value
        if (!refresh && (s.loading || (s.problem == null && System.currentTimeMillis() - (s.fetchedAt ?: 0) < AGAIN_MS))) return
        job?.cancel()
        current.update { it.copy(loading = true, problem = null) }
        job = viewModelScope.launch {
            try {
                if (PeopleApi.demo) {
                    current.value = State(newestFirst(PeopleDemo.releases()), PeopleDemo.releaseNotes(), fetchedAt = System.currentTimeMillis())
                    return@launch
                }
                val found = mutableListOf<WatchedRelease>()
                val first = current.value.fetchedAt == null
                var after: String? = null
                var at = 0L
                var stale: Staleness? = null
                for (page in 1..PAGES) {
                    val variables = buildJsonObject { put("after", after); put("depth", DEPTH) }
                    val answer = AppGraph.api.query(ReleaseRules.STARRED, variables, key = "feed:releases:${after.orEmpty()}", partial = true)
                    if (page == 1) at = answer.fetchedAt
                    stale = stale ?: answer.stale
                    val part = ReleaseRules.parsePage(answer.value)
                    found += part.releases
                    after = part.next
                    // the first time what is there shows at once, later the list only changes when it is whole
                    if (first && after != null) current.update { it.copy(releases = newestFirst(found)) }
                    if (after == null) break
                }
                current.update { it.copy(releases = newestFirst(found), loading = false, fetchedAt = at, stale = stale) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                current.update { it.copy(loading = false, problem = e.problem(AppGraph.context)) }
            }
        }
    }

    /** the notes of what is on screen. They can be long, so never those of all */
    fun notes(of: List<WatchedRelease>) {
        val ids = of.map { it.node }.filter { it.isNotEmpty() && it !in asked && it !in current.value.notes }
        if (ids.isEmpty() || PeopleApi.demo) return
        asked += ids
        viewModelScope.launch {
            try {
                val variables = buildJsonObject { put("ids", buildJsonArray { ids.forEach { add(JsonPrimitive(it)) } }) }
                val answer = AppGraph.api.query(NOTES, variables, key = "feed:notes:${ids.joinToString(",").hashCode()}", partial = true)
                val found = parseNotes(answer.value)
                current.update { it.copy(notes = it.notes + found) }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                asked -= ids.toSet()
            }
        }
    }

    companion object {
        private const val AGAIN_MS = 15 * 60_000L
        private const val PAGES = 20
        private const val DEPTH = 10
        private const val MOST = 1000
        private const val LONGEST = 30_000
        private const val NOTES = "query(\$ids: [ID!]!) { nodes(ids: \$ids) { ... on Release { id description } } }"

        @Serializable private data class Answer(val data: Data? = null)
        @Serializable private data class Data(val nodes: List<Node?> = emptyList())
        @Serializable private data class Node(val id: String = "", val description: String? = null)

        fun newestFirst(found: List<WatchedRelease>): List<WatchedRelease> = found.distinctBy { it.id }.sortedByDescending { it.publishedAt }.take(MOST)

        fun parseNotes(body: String): Map<String, String> =
            GitHubApi.decoder.decodeFromString<Answer>(body).data?.nodes.orEmpty().filterNotNull().filter { it.id.isNotEmpty() }.associate { it.id to it.description.orEmpty().take(LONGEST) }
    }
}

/** the name, and the version where the name leaves it out */
internal fun releaseTitle(release: WatchedRelease): String = when {
    release.name.isBlank() -> release.tag
    release.tag.removePrefix("v") in release.name -> release.name
    else -> "${release.name} · ${release.tag}"
}

@Composable
internal fun ReleaseRow(
    release: WatchedRelease, notes: String?, main: MainViewModel, onOpen: () -> Unit = {},
    menu: (@Composable () -> Unit)? = null, hold: (() -> Unit)? = null, large: Boolean = false, actions: (@Composable () -> Unit)? = null,
) {
    val colors = MaterialTheme.colorScheme
    val preview = remember(notes) { notesPreview(notes.orEmpty()) }
    var whole by rememberSaveable(release.id) { mutableStateOf(false) }
    Column(Modifier.fillMaxWidth().feedRow(stringResource(R.string.more), hold) { onOpen(); main.openLink(release.url) }.padding(horizontal = if (large) 24.dp else 16.dp, vertical = if (large) 20.dp else 12.dp), verticalArrangement = Arrangement.spacedBy(if (large) 14.dp else 8.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(if (large) 16.dp else 12.dp), verticalAlignment = Alignment.CenterVertically) {
            Avatar(release.repo.substringBefore('/'), null, if (large) 56.dp else 40.dp)
            Column(Modifier.weight(1f)) {
                Text(release.repo, style = if (large) MaterialTheme.typography.titleMedium else MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(timeText(release.publishedAt), style = MaterialTheme.typography.labelSmall, color = colors.onSurfaceVariant)
            }
            if (release.pre) Badge(stringResource(R.string.repos_prerelease), PrereleaseColor)
            menu?.invoke()
        }
        Text(releaseTitle(release), style = if (large) MaterialTheme.typography.headlineMedium else MaterialTheme.typography.titleLarge, maxLines = 2, overflow = TextOverflow.Ellipsis)
        if (preview.text.isNotEmpty()) Surface(color = colors.surfaceContainerHigh, shape = RoundedCornerShape(16.dp), modifier = Modifier.fillMaxWidth().animateContentSize()) {
            Column(Modifier.padding(start = 14.dp, end = 14.dp, top = 10.dp, bottom = if (preview.cut) 2.dp else 10.dp)) {
                MarkdownText(if (whole) notes.orEmpty() else preview.text, repository = release.repo, translate = whole)
                if (preview.cut) TextButton(onClick = { whole = !whole; if (whole) onOpen() }, contentPadding = PaddingValues(0.dp)) {
                    Text(stringResource(if (whole) R.string.people_show_less else R.string.people_show_more))
                }
            }
        }
        actions?.invoke()
    }
}
