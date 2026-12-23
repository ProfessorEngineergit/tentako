package io.github.professorengineergit.tentako.widget

import io.github.professorengineergit.tentako.core.GitHubLinks
import io.github.professorengineergit.tentako.core.Reason
import kotlinx.serialization.Serializable

/** the builder only shows options a kind uses */
enum class WidgetKind {
    GRAPH, INBOX, BADGE, REVIEWS, PULLS, CI, SEARCH, ACTIONS;

    val isList: Boolean get() = this == INBOX || this == PULLS || this == SEARCH || this == CI

    /** need a selection before they show anything */
    val needsSetup: Boolean get() = this == CI || this == SEARCH
}

@Serializable
enum class Density { COMPACT, COMFORTABLE, SPACIOUS }

@Serializable
enum class Field { REPO, NUMBER, AUTHOR, TIME, LABELS, REASON, STATE }

@Serializable
enum class Backdrop { SURFACE, TONAL, ACCENT, TRANSPARENT }

/** WALLPAPER = dynamic colours, Android 12+ */
@Serializable
enum class Accent { WALLPAPER, GITHUB, GREEN, PURPLE, ORANGE, PINK, MONO }

@Serializable
enum class ThemeMode { SYSTEM, LIGHT, DARK }

/** DEFAULT = the item, the inbox, the profile */
@Serializable
enum class Tap { DEFAULT, APP, REFRESH, CONFIGURE, NOTHING }

/** empty = all */
@Serializable
enum class InboxFilter(val reason: Reason) { REVIEW(Reason.REVIEW_REQUESTED), MENTION(Reason.MENTION), ASSIGN(Reason.ASSIGN), OWN(Reason.AUTHOR) }

@Serializable
enum class PullsScope { REVIEW_REQUESTED, CREATED, ASSIGNED }

@Serializable
enum class SearchType { ISSUES, REPOSITORIES }

@Serializable
enum class QuickAction { NEW_ISSUE, NEW_REPO, SEARCH, INBOX, PULLS, EXPLORE, PROFILE, REFRESH }

@Serializable
data class WidgetStyle(
    /** 1 = normal; builder offers 0.8-1.4 */
    val textScale: Float = 1f,
    val density: Density = Density.COMFORTABLE,
    /** dp, or [SYSTEM_CORNERS] for the launcher's */
    val corners: Int = SYSTEM_CORNERS,
    val backdrop: Backdrop = Backdrop.SURFACE,
    /** percent */
    val opacity: Int = 100,
    val accent: Accent = Accent.WALLPAPER,
    val theme: ThemeMode = ThemeMode.SYSTEM,
    /** empty = the kind's name */
    val title: String = "",
    val showHeader: Boolean = true,
) {
    /** lets live wallpaper colours through unchanged */
    val isSystemLook: Boolean
        get() = accent == Accent.WALLPAPER && theme == ThemeMode.SYSTEM && backdrop == Backdrop.SURFACE && opacity >= 100

    fun normalized() = copy(
        textScale = textScale.coerceIn(MIN_SCALE, MAX_SCALE),
        corners = if (corners == SYSTEM_CORNERS) corners else corners.coerceIn(0, MAX_CORNERS),
        opacity = opacity.coerceIn(0, 100),
        title = title.trim().take(MAX_TITLE),
    )

    companion object {
        const val SYSTEM_CORNERS = -1
        const val MAX_CORNERS = 36
        const val MIN_SCALE = 0.8f
        const val MAX_SCALE = 1.4f
        const val MAX_TITLE = 40
        val SIZES = listOf(0.88f, 1f, 1.15f)
    }
}

/** graph extras live in [GraphConfig] */
@Serializable
data class WidgetConfig(
    val style: WidgetStyle = WidgetStyle(),
    val fields: Set<Field> = DEFAULT_FIELDS,
    /** 0 = as many as fit */
    val rows: Int = 0,
    val refreshMinutes: Int = 60,
    val headerTap: Tap = Tap.DEFAULT,
    val bodyTap: Tap = Tap.DEFAULT,
    val showRefresh: Boolean = true,
    /** inbox: mark-all-read button, second tap confirms */
    val showMarkAll: Boolean = true,
    val unreadOnly: Boolean = true,
    val filters: Set<InboxFilter> = emptySet(),
    val pulls: PullsScope = PullsScope.REVIEW_REQUESTED,
    val repos: List<String> = emptyList(),
    val searchType: SearchType = SearchType.ISSUES,
    val query: String = "",
    val actions: List<QuickAction> = DEFAULT_ACTIONS,
    /** quick actions: repo for "New issue", empty asks in the app */
    val issueRepo: String = "",
) {
    /** typed, but not a repository */
    val issueRepoWrong: Boolean
        get() = QuickAction.NEW_ISSUE in actions && issueRepo.isNotBlank() && !GitHubLinks.isRepository(issueRepo.trim())

    fun renamed(old: String, new: String): WidgetConfig {
        val name = { repo: String -> if (repo.equals(old, ignoreCase = true)) new else repo }
        return copy(repos = repos.map(name), issueRepo = name(issueRepo))
    }

    fun normalized() = copy(
        style = style.normalized(),
        rows = rows.coerceIn(0, MAX_ROWS),
        refreshMinutes = REFRESH_CHOICES.minBy { kotlin.math.abs(it - refreshMinutes) },
        repos = repos.filter(GitHubLinks::isRepository).distinctBy { it.lowercase() }.take(MAX_REPOS),
        query = query.trim().take(MAX_QUERY),
        actions = actions.distinct(),
        issueRepo = issueRepo.trim().takeIf(GitHubLinks::isRepository).orEmpty(),
    )

    companion object {
        const val MAX_ROWS = 20
        const val MAX_REPOS = 8
        const val MAX_QUERY = 256
        val DEFAULT_FIELDS = setOf(Field.REPO, Field.NUMBER, Field.TIME, Field.REASON, Field.LABELS)
        val DEFAULT_ACTIONS = listOf(QuickAction.INBOX, QuickAction.SEARCH, QuickAction.NEW_ISSUE, QuickAction.NEW_REPO)
        /** Android won't run background work more often than every 15 min */
        val REFRESH_CHOICES = listOf(15, 30, 60, 180, 360, 720)

        fun defaultFor(kind: WidgetKind): WidgetConfig = when (kind) {
            WidgetKind.GRAPH -> WidgetConfig(showRefresh = false)
            WidgetKind.BADGE -> WidgetConfig(style = WidgetStyle(backdrop = Backdrop.ACCENT), showRefresh = false)
            WidgetKind.REVIEWS -> WidgetConfig(showRefresh = false)
            WidgetKind.PULLS -> WidgetConfig(fields = setOf(Field.REPO, Field.NUMBER, Field.TIME, Field.LABELS, Field.STATE))
            WidgetKind.SEARCH -> WidgetConfig(
                fields = setOf(Field.REPO, Field.NUMBER, Field.AUTHOR, Field.TIME, Field.LABELS),
                query = "is:open is:issue involves:@me",
            )
            WidgetKind.CI -> WidgetConfig(fields = setOf(Field.TIME, Field.STATE))
            WidgetKind.ACTIONS -> WidgetConfig(showRefresh = false, style = WidgetStyle(showHeader = false))
            WidgetKind.INBOX -> WidgetConfig()
        }
    }
}
