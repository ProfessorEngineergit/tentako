package io.github.professorengineergit.tentako.widget

import android.content.Context
import io.github.professorengineergit.tentako.core.ContributionCalendar
import io.github.professorengineergit.tentako.core.Notification
import io.github.professorengineergit.tentako.core.SubjectKind
import io.github.professorengineergit.tentako.core.WorkItem
import io.github.professorengineergit.tentako.core.ItemState
import io.github.professorengineergit.tentako.data.Session
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

@Serializable
enum class GraphColors { GITHUB, DYNAMIC, MONOCHROME }

/** empty login = signed-in user */
@Serializable
data class GraphConfig(
    val logins: List<String> = listOf(ME),
    val weeks: Int = 26,
    val colors: GraphColors = GraphColors.GITHUB,
    val showTotal: Boolean = true,
    val showLogin: Boolean = true,
) {
    companion object {
        const val ME = ""
        const val MAX_LOGINS = 4
        val PERIODS = listOf(4, 12, 26, 52)
    }
}

@Serializable
data class StoredDay(val date: String, val count: Int, val level: Int)

@Serializable
enum class GraphProblem { NOT_FOUND, SIGN_IN, UNAVAILABLE }

/** shared by every widget showing that login */
@Serializable
data class CalendarEntry(
    val login: String? = null,
    val total: Int = 0,
    val weeks: List<List<StoredDay>> = emptyList(),
    /** last confirmed by GitHub, epoch ms, 0 = never */
    val fetchedAt: Long = 0,
    val stale: Boolean = false,
    val problem: GraphProblem? = null,
    /** last attempt incl. failures, so we don't retry too often */
    val attemptedAt: Long = 0,
) {
    val hasData: Boolean get() = weeks.isNotEmpty()

    companion object {
        fun of(calendar: ContributionCalendar, fetchedAt: Long, stale: Boolean, now: Long) = CalendarEntry(
            login = calendar.login,
            total = calendar.total,
            weeks = calendar.weeks.map { week -> week.map { StoredDay(it.date, it.count, it.level) } },
            fetchedAt = fetchedAt,
            stale = stale,
            attemptedAt = now,
        )
    }
}

@Serializable
data class InboxItem(
    val repository: String,
    val number: Int? = null,
    val title: String,
    val kind: SubjectKind,
    val reason: io.github.professorengineergit.tentako.core.Reason,
    val updatedAt: Long,
    val url: String,
    val unread: Boolean = true,
) {
    companion object {
        fun of(n: Notification) = InboxItem(n.repository, n.number, n.title, n.kind, n.reason, n.updatedAt, threadUrl(n), n.unread)

        // open natively when it's an issue/PR
        private fun threadUrl(n: Notification): String {
            val base = "https://github.com/${n.repository}"
            return when {
                n.kind == SubjectKind.PULL_REQUEST && n.number != null -> "$base/pull/${n.number}"
                n.kind == SubjectKind.ISSUE && n.number != null -> "$base/issues/${n.number}"
                else -> n.webUrl
            }
        }
    }
}

@Serializable
data class InboxEntry(
    val unread: Int,
    val more: Boolean,
    val items: List<InboxItem>,
    val fetchedAt: Long,
    val stale: Boolean,
    val withRead: Boolean = false,
) {
    companion object {
        /** unread first ("Needs you" on top), then newest. read threads only fill the rest */
        fun of(all: List<Notification>, more: Boolean, fetchedAt: Long, stale: Boolean): InboxEntry {
            val order = compareByDescending<Notification> { it.reason.needsYou }.thenByDescending { it.updatedAt }
            val (unread, read) = all.partition { it.unread }
            val items = (unread.sortedWith(order) + read.sortedByDescending { it.updatedAt }).take(MAX_ITEMS)
            return InboxEntry(unread.size, more, items.map(InboxItem::of), fetchedAt, stale)
        }

        const val MAX_ITEMS = 30
    }
}

@Serializable
data class ReviewItem(val repository: String, val number: Int, val title: String, val draft: Boolean, val url: String) {
    companion object {
        fun of(w: WorkItem) = ReviewItem(
            w.repository, w.number, w.title, w.state == ItemState.DRAFT,
            "https://github.com/${w.repository}/pull/${w.number}",
        )
    }
}

@Serializable
data class ReviewsEntry(val count: Int, val items: List<ReviewItem>, val fetchedAt: Long, val stale: Boolean)

// cached so widgets render instantly and offline
@Serializable
data class Snapshot(
    /** never show data from another session kind */
    val kind: Session.Kind = Session.Kind.SIGNED_OUT,
    /** by configured login, [GraphConfig.ME] for signed-in user */
    val calendars: Map<String, CalendarEntry> = emptyMap(),
    val inbox: InboxEntry? = null,
    val reviews: ReviewsEntry? = null,
    /** by [WidgetApi.key]; PR lists and reviews widget use these too */
    val lists: Map<String, ListEntry> = emptyMap(),
    /** by repo */
    val runs: Map<String, RunsEntry> = emptyMap(),
    /** threads updated before this were marked read from a widget */
    val readBefore: Long = 0,
    val viewer: String? = null,
)

// two small JSON files. Glance collects the flows, so widgets redraw on save
object WidgetStore {
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = false }
    private lateinit var dir: File
    private val configState = MutableStateFlow<Map<Int, GraphConfig>>(emptyMap())
    private val settingsState = MutableStateFlow<Map<Int, WidgetConfig>>(emptyMap())
    private val snapshotState = MutableStateFlow(Snapshot())
    private val demoReadState = MutableStateFlow(0L)
    private val armedState = MutableStateFlow<Map<Int, Long>>(emptyMap())
    private var loaded = false

    val configs: StateFlow<Map<Int, GraphConfig>> = configState.asStateFlow()
    /** by app widget id */
    val settings: StateFlow<Map<Int, WidgetConfig>> = settingsState.asStateFlow()
    val snapshot: StateFlow<Snapshot> = snapshotState.asStateFlow()
    /** demo only, never touches GitHub */
    val demoReadBefore: StateFlow<Long> = demoReadState.asStateFlow()
    /** mark-all-read waiting for the second tap, with arm time */
    val armed: StateFlow<Map<Int, Long>> = armedState.asStateFlow()

    // once per process
    @Synchronized
    fun load(context: Context) {
        if (loaded) return
        dir = File(context.applicationContext.filesDir, "widgets").apply { mkdirs() }
        configState.value = read(CONFIGS) { json.decodeFromString<Map<Int, GraphConfig>>(it) } ?: emptyMap()
        settingsState.value = read(SETTINGS) { decodeSettings(it) } ?: emptyMap()
        snapshotState.value = read(SNAPSHOT) { json.decodeFromString<Snapshot>(it) } ?: Snapshot()
        loaded = true
    }

    fun config(appWidgetId: Int): GraphConfig? = configState.value[appWidgetId]

    suspend fun saveConfig(appWidgetId: Int, config: GraphConfig) {
        configState.update { it + (appWidgetId to config) }
        write(CONFIGS, json.encodeToString(configState.value))
    }

    suspend fun removeConfigs(appWidgetIds: IntArray) {
        configState.update { it - appWidgetIds.toSet() }
        settingsState.update { it - appWidgetIds.toSet() }
        write(CONFIGS, json.encodeToString(configState.value))
        write(SETTINGS, encodeSettings(settingsState.value))
    }

    fun settings(appWidgetId: Int, kind: WidgetKind): WidgetConfig =
        settingsState.value[appWidgetId] ?: WidgetConfig.defaultFor(kind)

    suspend fun saveSettings(appWidgetId: Int, config: WidgetConfig) {
        settingsState.update { it + (appWidgetId to config.normalized()) }
        write(SETTINGS, encodeSettings(settingsState.value))
    }

    fun markDemoRead(before: Long) {
        demoReadState.value = before
    }

    fun arm(appWidgetId: Int, at: Long) = armedState.update { it + (appWidgetId to at) }
    fun disarm(appWidgetId: Int) = armedState.update { it - appWidgetId }

    fun encodeSettings(settings: Map<Int, WidgetConfig>): String = json.encodeToString(settings)
    fun decodeSettings(text: String): Map<Int, WidgetConfig> =
        json.decodeFromString<Map<Int, WidgetConfig>>(text).mapValues { it.value.normalized() }
    fun encodeGraph(configs: Map<Int, GraphConfig>): String = json.encodeToString(configs)
    fun decodeGraph(text: String): Map<Int, GraphConfig> = json.decodeFromString(text)

    suspend fun updateSnapshot(change: (Snapshot) -> Snapshot) {
        snapshotState.update(change)
        write(SNAPSHOT, json.encodeToString(snapshotState.value))
    }

    private fun <T> read(name: String, parse: (String) -> T): T? =
        runCatching { File(dir, name).takeIf { it.isFile }?.readText()?.let(parse) }.getOrNull()

    @Synchronized
    private fun writeNow(name: String, text: String) {
        // write to temp first so a crash never leaves half a file
        val temp = File(dir, "$name.tmp")
        temp.writeText(text)
        temp.renameTo(File(dir, name))
    }

    private suspend fun write(name: String, text: String) = withContext(Dispatchers.IO) { writeNow(name, text) }

    private const val CONFIGS = "configs.json"
    private const val SNAPSHOT = "snapshot.json"
    private const val SETTINGS = "settings.json"
}
