package io.github.professorengineergit.tentako.data

import android.content.Context
import androidx.core.content.edit
import io.github.professorengineergit.tentako.core.Reason
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

enum class ThemeMode { SYSTEM, LIGHT, DARK }
enum class Palette { WALLPAPER, GITHUB, TENTAKO }
enum class DateStyle { RELATIVE, EXACT, BOTH }
enum class RowDensity { COMFORTABLE, COMPACT }
enum class Grouping { NEEDS_YOU, REPOSITORY, NONE }
enum class SwipeAction { DONE, READ, SNOOZE, NONE }
enum class ImageMode { ALWAYS, UNMETERED, NEVER }
enum class WebMode { IN_APP_TAB, BROWSER }
enum class StartTab { INBOX, WORK }
/** How much the interface moves: everything, short fades only, or nothing. */

/** Every user choice in one place. Defaults should suit most people without touching anything. */
data class Settings(
    // Appearance
    val theme: ThemeMode = ThemeMode.SYSTEM,
    val palette: Palette = Palette.WALLPAPER,
    val pureBlack: Boolean = false,
    val density: RowDensity = RowDensity.COMFORTABLE,
    val dates: DateStyle = DateStyle.RELATIVE,
    val startTab: StartTab = StartTab.INBOX,
    // Layout (see Layouts.kt)
    val layout: LayoutMode = LayoutMode.DEFAULT,
    /** The tabs in the order they are shown. Never empty. */
    val tabs: List<TabId> = Tabs.DEFAULT,
    val tabLabels: TabLabels = TabLabels.ALWAYS,
    // Inbox
    val showRead: Boolean = true,
    val grouping: Grouping = Grouping.NEEDS_YOU,
    val swipeRight: SwipeAction = SwipeAction.DONE,
    val swipeLeft: SwipeAction = SwipeAction.READ,
    val openMarksRead: Boolean = true,
    /** With several accounts: the inbox shows the notifications of all of them. */
    val combinedInbox: Boolean = true,
    /** Seconds during which "done" and sending can be undone. 0 sends at once. */
    val undoSeconds: Int = 5,
    // Reading
    val images: ImageMode = ImageMode.ALWAYS,
    val linksInApp: Boolean = true,
    /** Copilot's entries (assign an issue, request a review, chat). Off unless someone wants them. */
    val copilot: Boolean = false,
    val web: WebMode = WebMode.IN_APP_TAB,
    // Notifications on this device
    val backgroundMinutes: Int = 30,
    val notifyReasons: Set<Reason> = setOf(Reason.REVIEW_REQUESTED, Reason.MENTION, Reason.ASSIGN, Reason.CI),
    val onlyUnmetered: Boolean = false,
    /** Hours of the day (0 to 23) without sound. Equal values mean no quiet hours. */
    val quietFrom: Int = 22,
    val quietUntil: Int = 7,
    // Look and feel (see SettingsExtras.kt)
    /** Multiplies the system font size; 1 keeps it as it is. */
    val textScale: Float = 1f,
    val corners: CornerStyle = CornerStyle.MEDIUM,
    val motion: MotionLevel = MotionLevel.FULL,
    val haptics: Boolean = true,
    val accent: Accent = Accent.PALETTE,
    // Confirmations
    /** Ask before marking several notifications done or read at once. */
    val confirmBulk: Boolean = true,
    /** Ask once more before a comment, review or issue is sent. */
    val confirmSend: Boolean = false,
    /** Ask for the fingerprint, face or device PIN when the app opens or comes back after a while. */
    val appLock: Boolean = false,
)

class SettingsStore(context: Context) {
    private val prefs = context.getSharedPreferences("settings", Context.MODE_PRIVATE)
    private val current = MutableStateFlow(read())
    val state: StateFlow<Settings> = current.asStateFlow()
    val value: Settings get() = current.value

    /** Reads the saved values again, after they were replaced from outside (import). */
    fun reload() {
        current.value = read()
    }

    fun update(change: (Settings) -> Settings) {
        val next = change(current.value)
        current.value = next
        write(next)
    }

    private inline fun <reified E : Enum<E>> enum(key: String, default: E): E =
        prefs.getString(key, null)?.let { name -> enumValues<E>().firstOrNull { it.name == name } } ?: default

    private fun read(): Settings {
        val d = Settings()
        return Settings(
            theme = enum("theme", d.theme),
            palette = enum("palette", d.palette),
            pureBlack = prefs.getBoolean("pureBlack", d.pureBlack),
            density = enum("density", d.density),
            dates = enum("dates", d.dates),
            startTab = enum("startTab", d.startTab),
            layout = enum("layout", d.layout),
            tabs = Tabs.decode(prefs.getString("tabs", null)),
            tabLabels = enum("tabLabels", d.tabLabels),
            showRead = prefs.getBoolean("showRead", d.showRead),
            grouping = enum("grouping", d.grouping),
            swipeRight = enum("swipeRight", d.swipeRight),
            swipeLeft = enum("swipeLeft", d.swipeLeft),
            openMarksRead = prefs.getBoolean("openMarksRead", d.openMarksRead),
            combinedInbox = prefs.getBoolean("combinedInbox", d.combinedInbox),
            undoSeconds = prefs.getInt("undoSeconds", d.undoSeconds),
            images = enum("images", d.images),
            linksInApp = prefs.getBoolean("linksInApp", d.linksInApp),
            copilot = prefs.getBoolean("copilot", d.copilot),
            web = enum("web", d.web),
            backgroundMinutes = prefs.getInt("backgroundMinutes", d.backgroundMinutes),
            notifyReasons = prefs.getStringSet("notifyReasons", null)
                ?.mapNotNull { name -> Reason.entries.firstOrNull { it.name == name } }?.toSet() ?: d.notifyReasons,
            onlyUnmetered = prefs.getBoolean("onlyUnmetered", d.onlyUnmetered),
            quietFrom = prefs.getInt("quietFrom", d.quietFrom),
            quietUntil = prefs.getInt("quietUntil", d.quietUntil),
            textScale = prefs.getFloat("textScale", d.textScale).coerceIn(TEXT_SCALES.start, TEXT_SCALES.endInclusive),
            corners = enum("corners", d.corners),
            motion = enum("motion", d.motion),
            haptics = prefs.getBoolean("haptics", d.haptics),
            accent = enum("accent", d.accent),
            confirmBulk = prefs.getBoolean("confirmBulk", d.confirmBulk),
            confirmSend = prefs.getBoolean("confirmSend", d.confirmSend),
            appLock = prefs.getBoolean("appLock", d.appLock),
        )
    }

    private fun write(s: Settings) = prefs.edit {
        putString("theme", s.theme.name)
        putString("palette", s.palette.name)
        putBoolean("pureBlack", s.pureBlack)
        putString("density", s.density.name)
        putString("dates", s.dates.name)
        putString("startTab", s.startTab.name)
        putString("layout", s.layout.name)
        putString("tabs", Tabs.encode(s.tabs))
        putString("tabLabels", s.tabLabels.name)
        putBoolean("showRead", s.showRead)
        putString("grouping", s.grouping.name)
        putString("swipeRight", s.swipeRight.name)
        putString("swipeLeft", s.swipeLeft.name)
        putBoolean("openMarksRead", s.openMarksRead)
        putBoolean("combinedInbox", s.combinedInbox)
        putInt("undoSeconds", s.undoSeconds)
        putString("images", s.images.name)
        putBoolean("linksInApp", s.linksInApp)
        putBoolean("copilot", s.copilot)
        putString("web", s.web.name)
        putInt("backgroundMinutes", s.backgroundMinutes)
        putStringSet("notifyReasons", s.notifyReasons.map { it.name }.toSet())
        putBoolean("onlyUnmetered", s.onlyUnmetered)
        putInt("quietFrom", s.quietFrom)
        putInt("quietUntil", s.quietUntil)
        putFloat("textScale", s.textScale)
        putString("corners", s.corners.name)
        putString("motion", s.motion.name)
        putBoolean("haptics", s.haptics)
        putString("accent", s.accent.name)
        putBoolean("confirmBulk", s.confirmBulk)
        putBoolean("confirmSend", s.confirmSend)
        putBoolean("appLock", s.appLock)
    }
}
