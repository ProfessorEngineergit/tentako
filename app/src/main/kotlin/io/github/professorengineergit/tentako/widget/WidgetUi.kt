package io.github.professorengineergit.tentako.widget

import io.github.professorengineergit.tentako.data.AppGraph
import io.github.professorengineergit.tentako.data.Today
import io.github.professorengineergit.tentako.data.Winter
import io.github.professorengineergit.tentako.features.people.markdown.Emoji
import android.widget.RemoteViews
import androidx.glance.appwidget.AndroidRemoteViews
import io.github.professorengineergit.tentako.background.ours
import android.appwidget.AppWidgetManager
import android.content.Context
import android.content.Intent
import android.os.Build
import android.util.TypedValue
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.net.toUri
import androidx.glance.ColorFilter
import androidx.glance.GlanceModifier
import androidx.glance.GlanceTheme
import androidx.glance.Image
import androidx.glance.ImageProvider
import androidx.glance.LocalContext
import androidx.glance.LocalSize
import androidx.glance.action.Action
import androidx.glance.action.clickable
import androidx.glance.appwidget.CircularProgressIndicator
import androidx.glance.appwidget.action.actionRunCallback
import androidx.glance.appwidget.action.actionStartActivity
import androidx.glance.appwidget.appWidgetBackground
import androidx.glance.appwidget.cornerRadius
import androidx.glance.appwidget.lazy.LazyColumn
import androidx.glance.appwidget.lazy.items
import androidx.glance.background
import androidx.glance.layout.Alignment
import androidx.glance.layout.Box
import androidx.glance.layout.Column
import androidx.glance.layout.ColumnScope
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.layout.size
import androidx.glance.layout.width
import androidx.glance.semantics.contentDescription
import androidx.glance.semantics.semantics
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextAlign
import androidx.glance.text.TextStyle
import androidx.glance.unit.ColorProvider
import io.github.professorengineergit.tentako.MainActivity
import io.github.professorengineergit.tentako.R
import io.github.professorengineergit.tentako.data.MotionLevel
import io.github.professorengineergit.tentako.data.Palette
import io.github.professorengineergit.tentako.data.Settings
import io.github.professorengineergit.tentako.data.WinterEffect
import io.github.professorengineergit.tentako.data.WinterMode

internal val LocalWidgetStyle = staticCompositionLocalOf { WidgetStyle() }
/** the one picked in the app, only for the colours of states */
internal val LocalWidgetPalette = staticCompositionLocalOf { Palette.WALLPAPER }

/** wallpaper colours on 12+ unless a theme was picked, so they follow wallpaper changes. GitHub's colours below 12 */
@Composable
internal fun WidgetTheme(style: WidgetStyle = WidgetStyle(), palette: Palette = Palette.WALLPAPER, winter: Winter = winterNow().with(WinterEffect.WIDGETS, false), content: @Composable () -> Unit) {
    val context = LocalContext.current
    val dynamic = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
    CompositionLocalProvider(LocalWidgetStyle provides style, LocalWidgetPalette provides palette, LocalWidgetWinter provides winter) {
        when {
            style.accent == Accent.WALLPAPER && style.theme == ThemeMode.SYSTEM && dynamic -> GlanceTheme(content = content)
            style.accent == Accent.WALLPAPER && style.theme == ThemeMode.SYSTEM -> GlanceTheme(colors = WidgetColors.fallback, content = content)
            else -> GlanceTheme(colors = WidgetColors.providers(context, style), content = content)
        }
    }
}

internal val LocalWidgetWinter = staticCompositionLocalOf { Winter().with(WinterMode.OFF) }

/** the winter as it is today */
internal fun winterNow(): Winter = AppGraph.settings.value.winter.on(Today())

internal fun widgetWinter(settings: Settings): Winter =
    settings.winter.on(Today()).let { if (settings.motion == MotionLevel.OFF) it.with(WinterEffect.WIDGETS, false) else it }

@Composable
internal fun WidgetSurface(
    onClick: Action?,
    modifier: GlanceModifier = GlanceModifier,
    padding: Int = 16,
    content: @Composable ColumnScope.() -> Unit,
) {
    val style = LocalWidgetStyle.current
    val context = LocalContext.current
    val modern = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
    var base = GlanceModifier.fillMaxSize().appWidgetBackground()
    val color: ColorProvider? = if (style.isSystemLook) GlanceTheme.colors.widgetBackground else WidgetColors.background(context, style)
    if (color != null) {
        base = if (modern) base.background(color) else base.background(ImageProvider(R.drawable.widget_background), colorFilter = ColorFilter.tint(color))
    }
    if (modern) {
        base = if (style.corners == WidgetStyle.SYSTEM_CORNERS) base.cornerRadius(android.R.dimen.system_app_widget_background_radius)
        else base.cornerRadius(style.corners.dp)
    }
    if (onClick != null) base = base.clickable(onClick)
    val scaled = (padding * paddingScale(style.density)).toInt()
    val ink = WidgetColors.ink(context, style)
    val body = @Composable { room: GlanceModifier -> Column(room.padding(scaled.dp)) { CompositionLocalProvider(LocalInk provides ink) { content() } } }
    val winter = LocalWidgetWinter.current
    if (WinterEffect.WIDGETS !in winter.effects) return body(base.then(modifier))
    Box(base.then(modifier)) {
        body(GlanceModifier.fillMaxSize())
        val gold = winter.festive
        val layout = when (style.theme) {
            ThemeMode.LIGHT -> if (gold) R.layout.widget_gold_light else R.layout.widget_snow_light
            ThemeMode.DARK -> if (gold) R.layout.widget_gold_dark else R.layout.widget_snow_dark
            ThemeMode.SYSTEM -> if (gold) R.layout.widget_gold else R.layout.widget_snow
        }
        AndroidRemoteViews(RemoteViews(context.packageName, layout), GlanceModifier.fillMaxSize())
    }
}

private fun paddingScale(density: Density) = when (density) {
    Density.COMPACT -> 0.75f
    Density.COMFORTABLE -> 1f
    Density.SPACIOUS -> 1.2f
}

/** the widget's text size times the phone's. Since Android 14 large fonts don't grow in step, so ask for a small one */
@Composable
internal fun textZoom(): Float {
    val metrics = LocalContext.current.resources.displayMetrics
    return LocalWidgetStyle.current.textScale * TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, 12f, metrics) / metrics.density / 12f
}

/** text and signs that stand right on a coloured background, null for the usual ones */
internal val LocalInk = compositionLocalOf<ColorProvider?> { null }

/** the widget's main colour, where it is not the background already */
@Composable
internal fun accentTint(): ColorProvider = LocalInk.current?.takeIf { LocalWidgetStyle.current.backdrop == Backdrop.ACCENT } ?: GlanceTheme.colors.primary

/** the first row wouldn't fit with a title of two lines */
private val LocalOneLine = compositionLocalOf { false }

/** a row wouldn't fit with its labels */
private val LocalNoLabels = compositionLocalOf { false }

/** what [padding] leaves of the widget's width and height */
@Composable
internal fun innerSize(padding: Int): Pair<Float, Float> {
    val edge = 2 * (padding * paddingScale(LocalWidgetStyle.current.density)).toInt()
    return LocalSize.current.width.value - edge to LocalSize.current.height.value - edge
}

internal object WidgetText {
    @Composable private fun scale() = LocalWidgetStyle.current.textScale
    @Composable private fun ink() = LocalInk.current ?: GlanceTheme.colors.onSurface
    @Composable private fun soft() = LocalInk.current ?: GlanceTheme.colors.onSurfaceVariant
    @Composable fun title() = TextStyle(ink(), (15 * scale()).sp, FontWeight.Medium)
    @Composable fun body() = TextStyle(ink(), (14 * scale()).sp)
    @Composable fun label() = TextStyle(ink(), (13 * scale()).sp, FontWeight.Medium)
    @Composable fun meta(size: Float = 12f) = TextStyle(soft(), (size * scale()).sp)
    @Composable fun small() = TextStyle(soft(), (11 * scale()).sp)
    @Composable fun big(size: Float) = TextStyle(ink(), (size * scale()).sp, FontWeight.Medium)
}

/** "Updated 2 h ago" for a saved copy, nothing when fresh */
@Composable
internal fun UpdatedLine(fetchedAt: Long?, stale: Boolean, modifier: GlanceModifier = GlanceModifier) {
    val text = updatedText(LocalContext.current, fetchedAt, stale) ?: return
    Text(text, modifier, WidgetText.small(), maxLines = 1)
}

/** old = GitHub unreachable, or last refresh too long ago */
internal fun updatedText(context: Context, fetchedAt: Long?, stale: Boolean): String? {
    if (fetchedAt == null || fetchedAt <= 0) return null
    val age = System.currentTimeMillis() - fetchedAt
    if (!stale && age < OLD_AFTER) return null
    val minutes = (age / 60_000).coerceAtLeast(1)
    return when {
        minutes < 60 -> context.getString(R.string.widget_updated_minutes, minutes)
        minutes < 48 * 60 -> context.getString(R.string.widget_updated_hours, minutes / 60)
        else -> context.getString(R.string.widget_updated_days, minutes / (24 * 60))
    }
}

// refresh is hourly, so this means at least two were missed
private const val OLD_AFTER = 150 * 60_000L

/** "3 h", "2 d" */
internal fun ageText(context: Context, then: Long, now: Long = System.currentTimeMillis()): String {
    val (unit, n) = WidgetLayout.age(now, then)
    val count = n.toInt()
    return when (unit) {
        WidgetLayout.AgeUnit.NOW -> context.getString(R.string.widget_age_now)
        WidgetLayout.AgeUnit.MINUTES -> context.getString(R.string.widget_age_minutes, count)
        WidgetLayout.AgeUnit.HOURS -> context.getString(R.string.widget_age_hours, count)
        WidgetLayout.AgeUnit.DAYS -> context.getString(R.string.widget_age_days, count)
        WidgetLayout.AgeUnit.WEEKS -> context.getString(R.string.widget_age_weeks, count)
        WidgetLayout.AgeUnit.YEARS -> context.getString(R.string.widget_age_years, count)
    }
}

@Composable
internal fun Message(title: String, text: String?, icon: Int?, modifier: GlanceModifier = GlanceModifier) {
    Column(modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally, verticalAlignment = Alignment.CenterVertically) {
        if (icon != null) {
            Image(ImageProvider(icon), null, GlanceModifier.size(28.dp), colorFilter = ColorFilter.tint(accentTint()))
            Spacer(GlanceModifier.height(8.dp))
        }
        Text(title, style = WidgetText.title().copy(textAlign = TextAlign.Center), maxLines = 2)
        if (text != null) {
            Spacer(GlanceModifier.height(2.dp))
            Text(text, style = WidgetText.meta().copy(textAlign = TextAlign.Center), maxLines = if (LocalSize.current.height >= 180.dp) 5 else 3)
        }
    }
}

/** a widget that is one cell high: only a header, with a [problem] or the age of a saved copy below the title */
@Composable
internal fun Strip(
    icon: Int, title: String, count: String?, onClick: Action?,
    problem: String?, fetchedAt: Long?, stale: Boolean,
    buttonCount: Int, buttons: @Composable () -> Unit,
) {
    val zoom = textZoom()
    val (width, height) = innerSize(12)
    val note = problem ?: updatedText(LocalContext.current, fetchedAt, stale)
    val pill = if (count != null) WidgetLayout.textWidth(count, 13f, zoom) + 26 else 0f
    val fits = note != null && height >= 34 * zoom &&
        WidgetLayout.textWidth(note, 11f, zoom) <= width - 32 - buttonCount * WidgetLayout.BUTTON - pill
    Column(GlanceModifier.fillMaxSize(), verticalAlignment = Alignment.CenterVertically) {
        when {
            fits -> Header(icon, title, count, onClick, note, buttonCount = buttonCount, buttons = buttons)
            // a problem says more than the name, an age that is cut off says nothing
            problem != null -> Header(icon, "", count, onClick, problem, if (height >= 30 * zoom) 2 else 1, buttonCount, buttons)
            else -> Header(icon, title, count, onClick, buttonCount = buttonCount, buttons = buttons)
        }
    }
}

/** one cell has no room to give away */
@Composable
internal fun surfacePadding(): Int =
    if (WidgetLayout.listLayout(LocalSize.current.width.value, LocalSize.current.height.value) == ListLayout.BADGE) 6 else 12

/** [RefreshButton] hides itself on narrow widgets */
@Composable
internal fun refreshButtons(config: WidgetConfig): Int = if (config.showRefresh && LocalSize.current.width.value >= 200) 1 else 0

/** the button's touch target already brings some air */
@Composable
internal fun HeaderGap(buttons: Boolean) = Spacer(GlanceModifier.height(if (buttons) 0.dp else 10.dp))

@Composable
internal fun SignedOut() {
    val context = LocalContext.current
    val size = LocalSize.current
    val title = context.getString(R.string.widget_sign_in)
    if (size.height.value < 100 || size.width.value < 100) {
        // no room for a sentence
        Row(GlanceModifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally, verticalAlignment = Alignment.CenterVertically) {
            Image(ImageProvider(R.drawable.widget_ic_logo), title, GlanceModifier.size(28.dp), colorFilter = ColorFilter.tint(accentTint()))
            if (size.width.value >= 180) {
                Spacer(GlanceModifier.width(8.dp))
                Text(title, style = WidgetText.title(), maxLines = 1)
            }
        }
        return
    }
    Message(context.getString(R.string.widget_sign_in), context.getString(R.string.widget_sign_in_text), R.drawable.widget_ic_logo)
}

/** row tap follows the header-tap setting; buttons do their own thing */
@Composable
internal fun Header(
    icon: Int,
    title: String,
    count: String?,
    onClick: Action?,
    note: String? = null,
    noteLines: Int = 1,
    buttonCount: Int = 0,
    buttons: @Composable () -> Unit = {},
) {
    val style = LocalWidgetStyle.current
    val parts = WidgetLayout.headerParts(innerSize(12).first, textZoom(), title, count, buttonCount)
    var modifier = GlanceModifier.fillMaxWidth().padding(start = 4.dp, end = 0.dp, top = 0.dp, bottom = 0.dp)
    if (onClick != null) modifier = modifier.clickable(onClick)
    Row(modifier, verticalAlignment = Alignment.CenterVertically) {
        val hidden = listOfNotNull(title.takeIf { !parts.title && it.isNotEmpty() }, count?.takeIf { !parts.pill }).joinToString(", ").ifEmpty { null }
        Image(ImageProvider(icon), hidden, GlanceModifier.size((20 * style.textScale).dp), colorFilter = ColorFilter.tint(accentTint()))
        Spacer(GlanceModifier.width(8.dp))
        Column(GlanceModifier.defaultWeight()) {
            if (parts.title && title.isNotEmpty()) Text(title, style = WidgetText.title(), maxLines = 1)
            if (parts.title && note != null) Text(note, style = WidgetText.small(), maxLines = noteLines)
        }
        if (count != null && parts.pill) {
            Spacer(GlanceModifier.width(6.dp))
            Pill(count)
        }
        buttons()
    }
}

@Composable
internal fun Pill(text: String) {
    val style = LocalWidgetStyle.current
    var pill = GlanceModifier.background(GlanceTheme.colors.primary).padding(horizontal = 9.dp, vertical = 2.dp)
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) pill = pill.cornerRadius(12.dp)
    Box(pill, contentAlignment = Alignment.Center) {
        Text(text, style = TextStyle(GlanceTheme.colors.onPrimary, (13 * style.textScale).sp, FontWeight.Medium), maxLines = 1)
    }
}

@Composable
internal fun RoundButton(icon: Int, description: String, onClick: Action?, busy: Boolean = false) {
    var circle = GlanceModifier.size(32.dp).background(GlanceTheme.colors.secondaryContainer)
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) circle = circle.cornerRadius(16.dp)
    // looks small, but a finger needs more
    var target = GlanceModifier.size(WidgetLayout.BUTTON.dp)
    if (onClick != null && !busy) target = target.clickable(onClick)
    // at the end, so the last one lines up with the cards below
    Box(target.semantics { contentDescription = description }, contentAlignment = Alignment.CenterEnd) {
        Box(circle, contentAlignment = Alignment.Center) {
            if (busy) CircularProgressIndicator(GlanceModifier.size(16.dp), color = GlanceTheme.colors.onSecondaryContainer)
            else Image(ImageProvider(icon), null, GlanceModifier.size(18.dp), colorFilter = ColorFilter.tint(GlanceTheme.colors.onSecondaryContainer))
        }
    }
}

/** armed "tap again" state */
@Composable
internal fun ConfirmButton(text: String, onClick: Action?) {
    Spacer(GlanceModifier.width(12.dp))
    var pill = GlanceModifier.height(32.dp).background(GlanceTheme.colors.primary).padding(horizontal = 12.dp)
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) pill = pill.cornerRadius(16.dp)
    var target = GlanceModifier.height(WidgetLayout.BUTTON.dp)
    if (onClick != null) target = target.clickable(onClick)
    Box(target, contentAlignment = Alignment.Center) {
        Box(pill, contentAlignment = Alignment.Center) {
            Text(text, style = TextStyle(GlanceTheme.colors.onPrimary, 12.sp, FontWeight.Medium), maxLines = 1)
        }
    }
}

@Composable
internal fun RefreshButton(interactive: Boolean, busy: Boolean) {
    val context = LocalContext.current
    // no room on narrow headers, and it refreshes on its own anyway
    if (LocalSize.current.width.value < 200) return
    RoundButton(
        R.drawable.widget_ic_refresh, context.getString(R.string.widget_refresh),
        if (interactive) actionRunCallback<RefreshCallback>() else null, busy,
    )
}

@Composable
internal fun LabelPill(label: RowLabel) {
    val style = LocalWidgetStyle.current
    val (background, text) = WidgetColors.label(label.color)
    var modifier = GlanceModifier.background(background).padding(horizontal = 6.dp, vertical = 1.dp)
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) modifier = modifier.cornerRadius(8.dp)
    Box(modifier) { Text(Emoji.replace(label.name), style = TextStyle(text, (10 * style.textScale).sp, FontWeight.Medium), maxLines = 1) }
}

@Composable
internal fun ItemRow(
    icon: Int,
    tint: ColorProvider,
    title: String,
    meta: String?,
    highlight: String? = null,
    labels: List<RowLabel> = emptyList(),
    onClick: Action?,
    bold: Boolean = false,
) {
    val style = LocalWidgetStyle.current
    val context = LocalContext.current
    val vertical = WidgetLayout.rowPadding(style.density)
    var modifier = GlanceModifier.fillMaxWidth().background(
        if (style.isSystemLook) GlanceTheme.colors.surface else WidgetColors.card(context, style),
    ).padding(horizontal = 10.dp, vertical = vertical.dp)
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) modifier = modifier.cornerRadius(if (style.density == Density.COMPACT) 10.dp else 14.dp)
    if (onClick != null) modifier = modifier.clickable(onClick)
    // the card brings its own background
    CompositionLocalProvider(LocalInk provides null) {
        Row(modifier, verticalAlignment = Alignment.Top) {
            // level with the first line, whatever size its text has
            val side = 18 * style.textScale
            val top = ((19 * textZoom() - side) / 2).coerceAtLeast(1f)
            Image(ImageProvider(icon), null, GlanceModifier.size(side.dp, (side + top).dp).padding(top = top.dp), colorFilter = ColorFilter.tint(tint))
            Spacer(GlanceModifier.width(10.dp))
            Column(GlanceModifier.defaultWeight()) {
                val titleStyle = if (bold) WidgetText.body().copy(fontWeight = FontWeight.Medium) else WidgetText.body()
                Text(title, style = titleStyle, maxLines = if (style.density == Density.COMPACT || LocalOneLine.current) 1 else 2)
                if (meta != null || highlight != null) {
                    // why it is here first, that must not be cut
                    val room = innerSize(12).first - 48 - WidgetLayout.textWidth(highlight ?: "", 12f, textZoom())
                    Row {
                        if (highlight != null) Text(highlight, style = TextStyle(GlanceTheme.colors.primary, (12 * style.textScale).sp, FontWeight.Medium), maxLines = 1)
                        if (meta != null && room >= 40) Text(if (highlight != null) " · $meta" else meta, GlanceModifier.defaultWeight(), WidgetText.meta(), maxLines = 1)
                    }
                }
                if (labels.isNotEmpty() && !LocalNoLabels.current) {
                    Spacer(GlanceModifier.height(3.dp))
                    Row {
                        labels.take(3).forEachIndexed { index, label ->
                            if (index > 0) Spacer(GlanceModifier.width(4.dp))
                            LabelPill(label)
                        }
                    }
                }
            }
        }
    }
}

internal fun tapAction(context: Context, tap: Tap, natural: WidgetTarget, appWidgetId: Int, interactive: Boolean): Action? {
    if (!interactive) return null
    return when (tap) {
        Tap.DEFAULT -> open(context, natural)
        Tap.APP -> open(context, WidgetTarget.App)
        Tap.REFRESH -> actionRunCallback<RefreshCallback>()
        Tap.CONFIGURE -> actionStartActivity(configureIntent(context, appWidgetId))
        Tap.NOTHING -> null
    }
}

/** github.com links get routed to a native screen where there is one */
internal fun open(context: Context, target: WidgetTarget): Action = actionStartActivity(openIntent(context, target))

internal fun openApp(context: Context, url: String? = null): Action =
    open(context, url?.let { WidgetTarget.Url(it) } ?: WidgetTarget.App)

internal fun openIntent(context: Context, target: WidgetTarget): Intent =
    Intent(context, MainActivity::class.java).apply {
        when (target) {
            is WidgetTarget.Url -> {
                action = Intent.ACTION_VIEW
                data = target.url.toUri()
                ours(context, target.thread)
            }
            is WidgetTarget.Section -> {
                action = Intent.ACTION_MAIN
                addCategory(Intent.CATEGORY_LAUNCHER)
                if (target.name != WidgetLinks.HOME) putExtra(WidgetLinks.EXTRA_SECTION, target.name)
            }
        }
        setPackage(context.packageName)
        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }

internal fun configureIntent(context: Context, appWidgetId: Int): Intent =
    Intent(context, WidgetBuilderActivity::class.java).apply {
        putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, appWidgetId)
        // unique data, otherwise pending intents of different widgets collide
        data = "tentako-widget://configure/$appWidgetId".toUri()
        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }

/** lazy list on the home screen; plain column in previews (picker, builder) where a scrolling list stays empty */
@Composable
internal fun <T> RowList(
    items: List<T>,
    interactive: Boolean,
    id: (T) -> Long,
    modifier: GlanceModifier,
    buttons: Boolean = false,
    /** a line below the list */
    footer: Boolean = false,
    /** title, a line below it, labels */
    parts: (T) -> Triple<String, Boolean, Boolean>,
    row: @Composable (T) -> Unit,
) {
    val style = LocalWidgetStyle.current
    val gap = WidgetLayout.rowGap(style.density)
    val (width, height) = innerSize(12)
    val zoom = textZoom()
    val available = height + gap - WidgetLayout.headerHeight(style, buttons, zoom) - if (footer) 14 * zoom + 6 else 0f
    fun height(item: T, oneLine: Boolean, noLabels: Boolean) = parts(item).let { (title, meta, labels) ->
        WidgetLayout.rowHeight(style, zoom, if (oneLine) "" else title, width - 48, meta, labels && !noLabels)
    }
    val oneLine = items.isNotEmpty() && height(items.first(), oneLine = false, noLabels = true) > available
    val noLabels = items.any { height(it, oneLine, noLabels = false) > available }
    if (interactive) {
        LazyColumn(modifier) {
            items(items, itemId = id) { item ->
                CompositionLocalProvider(LocalOneLine provides oneLine, LocalNoLabels provides noLabels) {
                    Column(GlanceModifier.fillMaxWidth().padding(bottom = gap.dp)) { row(item) }
                }
            }
        }
    } else {
        val heights = items.map { height(it, oneLine, noLabels) }
        val whole = WidgetLayout.rowsThatFit(available, heights)
        // the list on the home screen goes on below too, an empty half would be wrong
        val fit = if (available - heights.take(whole).sum() >= 30f * zoom) whole + 1 else whole
        Column(modifier) {
            items.take(fit).forEach { item ->
                CompositionLocalProvider(LocalOneLine provides oneLine, LocalNoLabels provides noLabels) {
                    Column(GlanceModifier.fillMaxWidth().padding(bottom = gap.dp)) { row(item) }
                }
            }
        }
    }
}
