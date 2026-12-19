package io.github.professorengineergit.tentako.widget

import android.appwidget.AppWidgetManager
import android.content.Context
import android.content.Intent
import android.os.Build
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

internal val LocalWidgetStyle = staticCompositionLocalOf { WidgetStyle() }

/** wallpaper colours on 12+ unless a theme was picked, so they follow wallpaper changes. GitHub's colours below 12 */
@Composable
internal fun WidgetTheme(style: WidgetStyle = WidgetStyle(), content: @Composable () -> Unit) {
    val context = LocalContext.current
    val dynamic = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
    CompositionLocalProvider(LocalWidgetStyle provides style) {
        when {
            style.accent == Accent.WALLPAPER && style.theme == ThemeMode.SYSTEM && dynamic -> GlanceTheme(content = content)
            style.accent == Accent.WALLPAPER && style.theme == ThemeMode.SYSTEM -> GlanceTheme(colors = WidgetColors.fallback, content = content)
            else -> GlanceTheme(colors = WidgetColors.providers(context, style), content = content)
        }
    }
}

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
    Column(base.then(modifier).padding(scaled.dp), content = content)
}

private fun paddingScale(density: Density) = when (density) {
    Density.COMPACT -> 0.75f
    Density.COMFORTABLE -> 1f
    Density.SPACIOUS -> 1.2f
}

internal object WidgetText {
    @Composable private fun scale() = LocalWidgetStyle.current.textScale
    @Composable fun title() = TextStyle(GlanceTheme.colors.onSurface, (15 * scale()).sp, FontWeight.Medium)
    @Composable fun body() = TextStyle(GlanceTheme.colors.onSurface, (14 * scale()).sp)
    @Composable fun label() = TextStyle(GlanceTheme.colors.onSurface, (13 * scale()).sp, FontWeight.Medium)
    @Composable fun meta() = TextStyle(GlanceTheme.colors.onSurfaceVariant, (12 * scale()).sp)
    @Composable fun small() = TextStyle(GlanceTheme.colors.onSurfaceVariant, (11 * scale()).sp)
    @Composable fun big(size: Int) = TextStyle(GlanceTheme.colors.onSurface, (size * scale()).sp, FontWeight.Medium)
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
            Image(ImageProvider(icon), null, GlanceModifier.size(28.dp), colorFilter = ColorFilter.tint(GlanceTheme.colors.primary))
            Spacer(GlanceModifier.height(8.dp))
        }
        Text(title, style = WidgetText.title().copy(textAlign = TextAlign.Center), maxLines = 2)
        if (text != null) {
            Spacer(GlanceModifier.height(2.dp))
            Text(text, style = WidgetText.meta().copy(textAlign = TextAlign.Center), maxLines = 3)
        }
    }
}

@Composable
internal fun SignedOut() {
    val context = LocalContext.current
    Message(context.getString(R.string.widget_sign_in), context.getString(R.string.widget_sign_in_text), R.drawable.widget_ic_logo)
}

/** row tap follows the header-tap setting; buttons do their own thing */
@Composable
internal fun Header(
    icon: Int,
    title: String,
    count: String?,
    onClick: Action?,
    buttons: @Composable () -> Unit = {},
) {
    val style = LocalWidgetStyle.current
    var modifier = GlanceModifier.fillMaxWidth().padding(start = 4.dp, end = 0.dp, top = 0.dp, bottom = 2.dp)
    if (onClick != null) modifier = modifier.clickable(onClick)
    Row(modifier, verticalAlignment = Alignment.CenterVertically) {
        Image(ImageProvider(icon), null, GlanceModifier.size((20 * style.textScale).dp), colorFilter = ColorFilter.tint(GlanceTheme.colors.primary))
        Spacer(GlanceModifier.width(8.dp))
        Text(title, GlanceModifier.defaultWeight(), WidgetText.title(), maxLines = 1)
        if (count != null) {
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
    Spacer(GlanceModifier.width(6.dp))
    var modifier = GlanceModifier.size(32.dp).background(GlanceTheme.colors.secondaryContainer)
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) modifier = modifier.cornerRadius(16.dp)
    if (onClick != null && !busy) modifier = modifier.clickable(onClick)
    Box(modifier.semantics { contentDescription = description }, contentAlignment = Alignment.Center) {
        if (busy) CircularProgressIndicator(GlanceModifier.size(16.dp), color = GlanceTheme.colors.onSecondaryContainer)
        else Image(ImageProvider(icon), description, GlanceModifier.size(18.dp), colorFilter = ColorFilter.tint(GlanceTheme.colors.onSecondaryContainer))
    }
}

/** armed "tap again" state */
@Composable
internal fun ConfirmButton(text: String, onClick: Action?) {
    Spacer(GlanceModifier.width(6.dp))
    var modifier = GlanceModifier.height(32.dp).background(GlanceTheme.colors.primary).padding(horizontal = 12.dp)
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) modifier = modifier.cornerRadius(16.dp)
    if (onClick != null) modifier = modifier.clickable(onClick)
    Box(modifier, contentAlignment = Alignment.Center) {
        Text(text, style = TextStyle(GlanceTheme.colors.onPrimary, 12.sp, FontWeight.Medium), maxLines = 1)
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
    Box(modifier) { Text(label.name, style = TextStyle(text, (10 * style.textScale).sp, FontWeight.Medium), maxLines = 1) }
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
    Row(modifier, verticalAlignment = Alignment.Top) {
        Image(ImageProvider(icon), null, GlanceModifier.size((18 * style.textScale).dp).padding(top = 1.dp), colorFilter = ColorFilter.tint(tint))
        Spacer(GlanceModifier.width(10.dp))
        Column(GlanceModifier.defaultWeight()) {
            val titleStyle = if (bold) WidgetText.body().copy(fontWeight = FontWeight.Medium) else WidgetText.body()
            Text(title, style = titleStyle, maxLines = if (style.density == Density.COMPACT) 1 else 2)
            if (meta != null || highlight != null) {
                Row {
                    if (meta != null) Text(meta, GlanceModifier.defaultWeight(), WidgetText.meta(), maxLines = 1)
                    if (highlight != null) {
                        Text(
                            if (meta != null) " · $highlight" else highlight,
                            style = TextStyle(GlanceTheme.colors.primary, (12 * style.textScale).sp, FontWeight.Medium), maxLines = 1,
                        )
                    }
                }
            }
            if (labels.isNotEmpty()) {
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
    fields: Set<Field>,
    id: (T) -> Long,
    modifier: GlanceModifier,
    row: @Composable (T) -> Unit,
) {
    val style = LocalWidgetStyle.current
    val gap = WidgetLayout.rowGap(style.density)
    if (interactive) {
        LazyColumn(modifier) {
            items(items, itemId = id) { item ->
                Column(GlanceModifier.fillMaxWidth().padding(bottom = gap.dp)) { row(item) }
            }
        }
    } else {
        val height = LocalSize.current.height.value - WidgetLayout.headerHeight(style) - 28
        val fit = WidgetLayout.rowsThatFit(height, WidgetLayout.rowHeight(style, fields, titleLines = 1), 0)
        Column(modifier) {
            items.take(fit).forEach { item ->
                Column(GlanceModifier.fillMaxWidth().padding(bottom = gap.dp)) { row(item) }
            }
        }
    }
}
