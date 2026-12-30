package io.github.professorengineergit.tentako.data

import android.content.Context
import androidx.core.content.edit
import io.github.professorengineergit.tentako.core.Reason
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

enum class ThemeMode { SYSTEM, LIGHT, DARK }
enum class Palette {
    WALLPAPER, TENTAKO, GITHUB,
    /** github's other themes. dimmed is dark only, light falls back to the default */
    GITHUB_DIMMED, GITHUB_CONTRAST, GITHUB_COLORBLIND, GITHUB_TRITANOPIA,
    /** the usual editor themes, by how often people pick them. one without a light or dark side falls back to github */
    DRACULA, CATPPUCCIN, CATPPUCCIN_MACCHIATO, CATPPUCCIN_FRAPPE, NORD, GRUVBOX, SOLARIZED, TOKYO_NIGHT, ROSE_PINE, ONE, MONOKAI,
}
enum class DateStyle { RELATIVE, EXACT, BOTH }
enum class RowDensity { COMFORTABLE, COMPACT }
enum class Grouping { NEEDS_YOU, REPOSITORY, NONE }
enum class SwipeAction { DONE, READ, SNOOZE, NONE }
enum class ImageMode { ALWAYS, UNMETERED, NEVER }
/** SMART: also a little on mobile data */
enum class PreloadMode { SMART, WIFI, OFF }
enum class WebMode { IN_APP_TAB, BROWSER }

// defaults should be fine without touching anything
data class Settings(
    // Appearance
    val theme: ThemeMode = ThemeMode.SYSTEM,
    val palette: Palette = Palette.WALLPAPER,
    val pureBlack: Boolean = false,
    val density: RowDensity = RowDensity.COMFORTABLE,
    val dates: DateStyle = DateStyle.RELATIVE,
    val startTab: TabId = TabId.INBOX,
    // Layout (see Layouts.kt)
    val layout: LayoutMode = LayoutMode.DEFAULT,
    /** apps, reports and search only. [layout] and [tabs] wait until it is off again */
    val simple: Boolean = false,
    /** display order, never empty */
    val tabs: List<TabId> = Tabs.DEFAULT,
    val tabLabels: TabLabels = TabLabels.ALWAYS,
    // Inbox
    val showRead: Boolean = true,
    val grouping: Grouping = Grouping.NEEDS_YOU,
    val swipeRight: SwipeAction = SwipeAction.DONE,
    val swipeLeft: SwipeAction = SwipeAction.READ,
    val openMarksRead: Boolean = true,
    /** multiple accounts: show all their notifications */
    val combinedInbox: Boolean = true,
    /** undo window for "done" and sends, in seconds. 0 = immediately */
    val undoSeconds: Int = 5,
    // Reading
    val images: ImageMode = ImageMode.ALWAYS,
    val preload: PreloadMode = PreloadMode.SMART,
    val linksInApp: Boolean = true,
    /** button on long pages */
    val toTop: Boolean = true,
    /** off by default */
    val copilot: Boolean = false,
    /** a button to translate below texts, off by default */
    val translate: Boolean = false,
    /** package name, empty = Offline Translator, or ask */
    val translateWith: String = "",
    /** two letters, empty = language of the app */
    val translateInto: String = "",
    val web: WebMode = WebMode.IN_APP_TAB,
    // Notifications on this device
    val backgroundMinutes: Int = 15,
    val notifyReasons: Set<Reason> = setOf(Reason.REVIEW_REQUESTED, Reason.MENTION, Reason.ASSIGN, Reason.CI, Reason.AUTHOR, Reason.COMMENT),
    val notifyOwnRepos: Boolean = true,
    val quietBots: Boolean = true,
    val onlyUnmetered: Boolean = false,
    /** 0-23, equal = no quiet hours */
    val quietFrom: Int = 22,
    val quietUntil: Int = 7,
    /** how long they were before they were switched off */
    val quietLength: Int = 9,
    // Look and feel (see SettingsExtras.kt)
    /** multiplier on system font size */
    val textScale: Float = 1f,
    val corners: CornerStyle = CornerStyle.MEDIUM,
    val motion: MotionLevel = MotionLevel.FULL,
    /** look of the particle field under a swiped row, each 0..1 */
    val swipeCrumble: Float = 0.6f,
    val swipeBlend: Float = 0.55f,
    val swipeReach: Float = 0.5f,
    val swipeSway: Float = 0.4f,
    val haptics: Boolean = true,
    val winter: Winter = Winter(),
    val accent: Accent = Accent.PALETTE,
    // Confirmations
    val confirmBulk: Boolean = true,
    val confirmSend: Boolean = false,
    /** biometric / device PIN on open and after a while in background */
    val appLock: Boolean = false,
)

/** the layout on screen */
val Settings.shell: LayoutMode get() = if (simple) LayoutMode.DEFAULT else layout

fun Settings.shownTabs(guest: Boolean): List<TabId> = when {
    simple -> Tabs.simple(guest)
    guest -> listOf(TabId.EXPLORE)
    else -> Tabs.visible(layout, tabs)
}

fun Settings.firstTab(guest: Boolean): TabId = if (simple || guest) shownTabs(guest).first() else Tabs.start(layout, tabs, startTab)

/** off is the same hour twice, that is what everything else asks for */
val Settings.quietHours: Boolean get() = quietFrom != quietUntil

fun Settings.withQuietHours(on: Boolean): Settings = when {
    on == quietHours -> this
    on -> copy(quietUntil = (quietFrom + quietLength) % 24)
    else -> copy(quietUntil = quietFrom, quietLength = (quietUntil - quietFrom).mod(24))
}

class SettingsStore(context: Context) {
    private val prefs = context.getSharedPreferences("settings", Context.MODE_PRIVATE)
    private val current = MutableStateFlow(read())
    val state: StateFlow<Settings> = current.asStateFlow()
    val value: Settings get() = current.value

    // after an import replaced them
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
            simple = prefs.getBoolean("simple", d.simple),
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
            preload = enum("preload", d.preload),
            linksInApp = prefs.getBoolean("linksInApp", d.linksInApp),
            toTop = prefs.getBoolean("toTop", d.toTop),
            copilot = prefs.getBoolean("copilot", d.copilot),
            translate = prefs.getBoolean("translate", d.translate),
            translateWith = prefs.getString("translateWith", null) ?: d.translateWith,
            translateInto = prefs.getString("translateInto", null) ?: d.translateInto,
            web = enum("web", d.web),
            backgroundMinutes = prefs.getInt("backgroundMinutes", d.backgroundMinutes),
            notifyReasons = prefs.getStringSet("notifyReasons", null)
                ?.mapNotNull { name -> Reason.entries.firstOrNull { it.name == name } }?.toSet()
                // before 1.4 author wasn't on by default
                ?.let { if (prefs.getBoolean("reasonsV2", false)) it else it + Reason.AUTHOR }
                // before 1.6 answers counted as watching
                ?.let { if (prefs.getBoolean("reasonsV3", false)) it else it + Reason.COMMENT }
                ?: d.notifyReasons,
            notifyOwnRepos = prefs.getBoolean("notifyOwnRepos", d.notifyOwnRepos),
            quietBots = prefs.getBoolean("quietBots", d.quietBots),
            onlyUnmetered = prefs.getBoolean("onlyUnmetered", d.onlyUnmetered),
            quietFrom = prefs.getInt("quietFrom", d.quietFrom),
            quietUntil = prefs.getInt("quietUntil", d.quietUntil),
            quietLength = prefs.getInt("quietLength", d.quietLength).coerceIn(1, 23),
            textScale = prefs.getFloat("textScale", d.textScale).coerceIn(TEXT_SCALES.start, TEXT_SCALES.endInclusive),
            corners = enum("corners", d.corners),
            motion = enum("motion", d.motion),
            swipeCrumble = prefs.getFloat("swipeCrumble", d.swipeCrumble).coerceIn(0f, 1f),
            swipeBlend = prefs.getFloat("swipeBlend", d.swipeBlend).coerceIn(0f, 1f),
            swipeReach = prefs.getFloat("swipeReach", d.swipeReach).coerceIn(0f, 1f),
            swipeSway = prefs.getFloat("swipeSway", d.swipeSway).coerceIn(0f, 1f),
            haptics = prefs.getBoolean("haptics", d.haptics),
            winter = Winter(
                effects = prefs.getStringSet("winterEffects", null)?.mapNotNull { name -> WinterEffect.entries.firstOrNull { it.name == name } }?.toSet() ?: d.winter.effects,
                amount = enum("winterAmount", d.winter.amount),
                season = enum("winterSeason", d.winter.season),
                newYear = prefs.getBoolean("winterNewYear", d.winter.newYear),
            ),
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
        putBoolean("simple", s.simple)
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
        putString("preload", s.preload.name)
        putBoolean("linksInApp", s.linksInApp)
        putBoolean("toTop", s.toTop)
        putBoolean("copilot", s.copilot)
        putBoolean("translate", s.translate)
        putString("translateWith", s.translateWith)
        putString("translateInto", s.translateInto)
        putString("web", s.web.name)
        putInt("backgroundMinutes", s.backgroundMinutes)
        putStringSet("notifyReasons", s.notifyReasons.map { it.name }.toSet())
        putBoolean("reasonsV2", true)
        putBoolean("reasonsV3", true)
        putBoolean("notifyOwnRepos", s.notifyOwnRepos)
        putBoolean("quietBots", s.quietBots)
        putBoolean("onlyUnmetered", s.onlyUnmetered)
        putInt("quietFrom", s.quietFrom)
        putInt("quietUntil", s.quietUntil)
        putInt("quietLength", s.quietLength)
        putFloat("textScale", s.textScale)
        putString("corners", s.corners.name)
        putString("motion", s.motion.name)
        putFloat("swipeCrumble", s.swipeCrumble)
        putFloat("swipeBlend", s.swipeBlend)
        putFloat("swipeReach", s.swipeReach)
        putFloat("swipeSway", s.swipeSway)
        putBoolean("haptics", s.haptics)
        putStringSet("winterEffects", s.winter.effects.map { it.name }.toSet())
        putString("winterAmount", s.winter.amount.name)
        putString("winterSeason", s.winter.season.name)
        putBoolean("winterNewYear", s.winter.newYear)
        putString("accent", s.accent.name)
        putBoolean("confirmBulk", s.confirmBulk)
        putBoolean("confirmSend", s.confirmSend)
        putBoolean("appLock", s.appLock)
    }
}
