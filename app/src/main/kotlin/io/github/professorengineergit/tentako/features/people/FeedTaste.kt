package io.github.professorengineergit.tentako.features.people

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.edit
import androidx.lifecycle.ViewModel
import io.github.professorengineergit.tentako.data.AppGraph
import io.github.professorengineergit.tentako.features.repos.Starred
import io.github.professorengineergit.tentako.features.repos.ReposHistory
import kotlin.math.abs
import kotlin.math.pow

/** what was opened from the feed, for its order. Stays on this phone */
object FeedTaste {
    private const val HALF_MS = 30.0 * 24 * 3_600_000
    const val AGAIN_MS = 30 * 60_000L
    private const val ELSEWHERE = 0.7
    private const val LESS = -6.0
    private const val FIND_MS = 3 * 24 * 3_600_000L
    private val prefs by lazy { AppGraph.context.getSharedPreferences("feed_taste", Context.MODE_PRIVATE) }

    internal fun faded(score: Double, at: Long, now: Long): Double = score * 0.5.pow((now - at).coerceAtLeast(0) / HALF_MS)

    private fun read(key: String, now: Long): Double = prefs.getString(key, null)?.split('@')?.let { (score, at) -> faded(score.toDouble(), at.toLong(), now) } ?: 0.0

    fun opened(repo: String, actor: String?) {
        val now = System.currentTimeMillis()
        val me = Starred.account()
        prefs.edit { listOfNotNull("$me|r|${repo.lowercase()}", actor?.let { "$me|p|${it.lowercase()}" }).forEach { putString(it, "${read(it, now) + 1}@$now") } }
    }

    /** [undo] gives back what was there. Fades like everything else, nobody is gone for good */
    fun less(repo: String?, actor: String? = null): () -> Unit {
        val me = Starred.account()
        val key = if (repo != null) "$me|r|${repo.lowercase()}" else "$me|p|${actor.orEmpty().lowercase()}"
        val before = prefs.getString(key, null)
        prefs.edit { putString(key, "$LESS@${System.currentTimeMillis()}") }
        return { prefs.edit { if (before == null) remove(key) else putString(key, before) } }
    }

    /** a find is one for a few days, then it had its chance */
    fun shown(find: String) {
        val key = "${Starred.account()}|f|${find.lowercase()}"
        if (!prefs.contains(key)) prefs.edit { putString(key, "1@${System.currentTimeMillis()}") }
    }

    fun shownBefore(): Set<String> {
        val mine = "${Starred.account()}|f|"
        val until = System.currentTimeMillis() - FIND_MS
        return prefs.all.filter { (key, value) -> key.startsWith(mine) && ((value as? String)?.substringAfter('@')?.toLongOrNull() ?: 0) < until }.keys.mapTo(HashSet()) { it.removePrefix(mine) }
    }

    /** null: everybody */
    fun forget(login: String?) = prefs.edit { prefs.all.keys.filter { login == null || it.substringBefore('|').substringAfter(':') == login }.forEach(::remove) }

    /** what is known now. Coming back within half an hour is the same visit */
    fun visit(): Taste {
        val now = System.currentTimeMillis()
        val mine = "${Starred.account()}|"
        val gone = mutableListOf<String>()
        fun part(name: String) = prefs.all.keys.filter { it.startsWith("$mine$name|") }.associate { key ->
            key.removePrefix("$mine$name|") to read(key, now).also { if (abs(it) < 0.1) gone += key }
        }
        // what was opened anywhere else in the app counts a little, too
        val visited = ReposHistory.state.value.visited.associate { it.fullName.lowercase() to faded(ELSEWHERE, it.at, now) }
        val fromHere = part("r")
        val repos = visited.filterKeys { it !in fromHere } + fromHere.mapValues { (repo, score) -> if (score < 0) score else score + (visited[repo] ?: 0.0) }
        val people = part("p")
        part("f")
        val last = prefs.getLong("${mine}at", 0)
        val before = prefs.getLong("${mine}before", 0)
        val new = now - last > AGAIN_MS
        prefs.edit { gone.forEach(::remove); if (new) putLong("${mine}before", last); putLong("${mine}at", now) }
        return Taste(repos, people, if (new) last else before)
    }
}

/** the order as it was on opening: coming back from an entry must not turn the list around */
class FeedVisit : ViewModel() {
    var taste by mutableStateOf(FeedTaste.visit())
        private set
    var refreshing by mutableStateOf(false)
    var shown by mutableStateOf(emptyList<FeedItem>())

    /** something was asked for less of: the order changes, but the visit is the same */
    fun changed() { taste = FeedTaste.visit().copy(lastVisit = taste.lastVisit) }

    fun again() {
        taste = FeedTaste.visit()
        refreshing = true
    }
}
