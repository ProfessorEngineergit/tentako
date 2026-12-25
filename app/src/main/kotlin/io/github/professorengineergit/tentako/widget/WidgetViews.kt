package io.github.professorengineergit.tentako.widget

import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.view.MotionEvent
import android.widget.FrameLayout
import android.widget.RemoteViews
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.glance.appwidget.ExperimentalGlanceRemoteViewsApi
import androidx.glance.appwidget.GlanceRemoteViews
import io.github.professorengineergit.tentako.R
import io.github.professorengineergit.tentako.data.AppGraph
import io.github.professorengineergit.tentako.data.MotionLevel
import io.github.professorengineergit.tentako.data.Palette
import io.github.professorengineergit.tentako.ui.LocalSettings
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

/** what the home screen would show, drawn by Glance itself */
@OptIn(ExperimentalGlanceRemoteViewsApi::class)
internal suspend fun drawWidget(context: Context, kind: WidgetKind, state: WidgetState, size: DpSize, palette: Palette, snowing: Boolean? = null): RemoteViews? = try {
    val widget = Widgets.widget(kind) as TentakoWidget
    // read before: compose() waits for everything started inside, a flow collected there never ends
    val snow = snowing ?: snowsOnWidgets(AppGraph.settings.state.value)
    GlanceRemoteViews().compose(context, size) { WidgetTheme(state.config.style, palette, snow) { widget.Content(state) } }.remoteViews
} catch (e: CancellationException) {
    throw e
} catch (_: Exception) {
    null
}

/** only to look at: a list inside must not catch the finger that scrolls the page or taps the row */
private class PictureFrame(context: Context) : FrameLayout(context) {
    var shown: RemoteViews? = null
        set(value) {
            if (field === value) return
            field = value
            removeAllViews()
            value?.let { runCatching { addView(it.apply(context, this)) } }
        }

    override fun dispatchTouchEvent(event: MotionEvent) = false
}

/** [views] at their real [size], made smaller until they fit into [box] */
@Composable
internal fun WidgetPicture(views: RemoteViews?, size: DpSize, box: DpSize, modifier: Modifier = Modifier) {
    val scale = minOf(1f, box.width / size.width, box.height / size.height)
    Box(modifier.size(size.width * scale, size.height * scale).clearAndSetSemantics {}, contentAlignment = Alignment.Center) {
        AndroidView(
            factory = ::PictureFrame, update = { it.shown = views },
            modifier = Modifier.requiredSize(size).graphicsLayer { scaleX = scale; scaleY = scale },
        )
    }
}

/** one look in the show. [changed] names the setting that makes the difference */
private class Look(val kind: WidgetKind, val size: DpSize, val changed: Int, val corners: Dp, val config: WidgetConfig, val graph: GraphConfig = GraphConfig())

private val SHOW: List<Look> = run {
    fun style(accent: Accent, theme: ThemeMode, backdrop: Backdrop = Backdrop.SURFACE, density: Density = Density.COMFORTABLE, scale: Float = 1f, opacity: Int = 100) =
        // the show rounds the corners itself, so they can move
        WidgetStyle(accent = accent, theme = theme, backdrop = backdrop, density = density, textScale = scale, opacity = opacity, corners = 0)

    fun of(kind: WidgetKind, style: WidgetStyle) = WidgetConfig.defaultFor(kind).copy(style = style, repos = if (kind == WidgetKind.CI) WidgetDemo.repos else emptyList())

    val wide = DpSize(282.dp, 150.dp)
    val tall = DpSize(282.dp, 188.dp)
    val square = DpSize(208.dp, 188.dp)
    val graph = GraphConfig(weeks = 26, showLogin = false)
    listOf(
        Look(WidgetKind.GRAPH, wide, R.string.widget_graph_name, 28.dp, of(WidgetKind.GRAPH, style(Accent.WALLPAPER, ThemeMode.DARK)), graph),
        Look(WidgetKind.GRAPH, wide, R.string.widget_builder_corners, 6.dp, of(WidgetKind.GRAPH, style(Accent.WALLPAPER, ThemeMode.DARK)), graph),
        Look(WidgetKind.GRAPH, wide, R.string.widget_config_colors, 40.dp, of(WidgetKind.GRAPH, style(Accent.WALLPAPER, ThemeMode.LIGHT, Backdrop.TONAL)), graph.copy(colors = GraphColors.DYNAMIC)),
        Look(WidgetKind.INBOX, tall, R.string.widget_inbox_name, 28.dp, of(WidgetKind.INBOX, style(Accent.PURPLE, ThemeMode.DARK))),
        Look(WidgetKind.INBOX, tall, R.string.widget_builder_accent, 28.dp, of(WidgetKind.INBOX, style(Accent.ORANGE, ThemeMode.DARK, Backdrop.ACCENT))),
        Look(WidgetKind.INBOX, tall, R.string.widget_builder_density, 12.dp, of(WidgetKind.INBOX, style(Accent.GREEN, ThemeMode.LIGHT, density = Density.COMPACT, scale = 0.85f))),
        Look(WidgetKind.CI, square, R.string.widget_ci_name, 32.dp, of(WidgetKind.CI, style(Accent.GITHUB, ThemeMode.DARK))),
        Look(WidgetKind.CI, square, R.string.widget_builder_opacity, 32.dp, of(WidgetKind.CI, style(Accent.GITHUB, ThemeMode.DARK, opacity = 55))),
        Look(WidgetKind.PULLS, wide, R.string.widget_pulls_name, 20.dp, of(WidgetKind.PULLS, style(Accent.PINK, ThemeMode.DARK, Backdrop.TONAL))),
        Look(WidgetKind.ACTIONS, DpSize(282.dp, 76.dp), R.string.widget_actions_name, 38.dp, of(WidgetKind.ACTIONS, style(Accent.WALLPAPER, ThemeMode.DARK, Backdrop.ACCENT))),
    )
}

/** the widgets in fast motion: kinds, corners, colours, density. Made up data, no GitHub needed */
@Composable
fun WidgetShow(modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val settings = LocalSettings.current
    val motion = settings.motion
    // all drawn before the first one shows, so nothing stutters in between
    val pictures by produceState<List<Pair<Look, RemoteViews>>>(emptyList(), context, settings.palette) {
        value = withContext(Dispatchers.Default) {
            (if (motion == MotionLevel.OFF) SHOW.take(1) else SHOW).mapNotNull { look ->
                val state = WidgetState.preview(look.kind, look.config, look.graph)
                drawWidget(context, look.kind, state, look.size, settings.palette)?.let { look to it }
            }
        }
    }
    var at by remember { mutableIntStateOf(0) }
    LaunchedEffect(pictures.size, motion) {
        if (pictures.size < 2 || motion == MotionLevel.OFF) return@LaunchedEffect
        while (true) {
            // a new widget gets a moment, its settings then go by quickly
            val first = at == 0 || pictures[at - 1].first.kind != pictures[at].first.kind
            delay(if (motion == MotionLevel.REDUCED) 3_000L else if (first) 1_500L else 1_000L)
            at = (at + 1) % pictures.size
        }
    }
    BoxWithConstraints(modifier, contentAlignment = Alignment.Center) {
        val now = pictures.getOrNull(at) ?: return@BoxWithConstraints
        val caption = 28.dp
        val scale = minOf(1f, maxWidth / SHOW.maxOf { it.size.width }, (maxHeight - caption) / SHOW.maxOf { it.size.height })
        if (scale < 0.4f) return@BoxWithConstraints
        val moves = motion == MotionLevel.FULL
        val spec = if (moves) spring<Dp>(dampingRatio = 0.75f, stiffness = Spring.StiffnessMediumLow) else tween(0)
        val width by animateDpAsState(now.first.size.width * scale, spec, label = "width")
        val height by animateDpAsState(now.first.size.height * scale, spec, label = "height")
        val corners by animateDpAsState(now.first.corners * scale, spec, label = "corners")
        Column(Modifier.clearAndSetSemantics {}, Arrangement.spacedBy(8.dp), Alignment.CenterHorizontally) {
            Box(Modifier.size(width.coerceAtLeast(0.dp), height.coerceAtLeast(0.dp)).clip(RoundedCornerShape(corners.coerceAtLeast(0.dp))), contentAlignment = Alignment.Center) {
                Crossfade(now, Modifier.wrapContentSize(unbounded = true), tween(if (moves) 260 else 500), label = "widget") { (look, views) ->
                    WidgetPicture(views, look.size, look.size * scale)
                }
            }
            Crossfade(now.first.changed, animationSpec = tween(200), label = "setting") {
                Text(stringResource(it), Modifier.fillMaxWidth(), textAlign = TextAlign.Center, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Medium, color = MaterialTheme.colorScheme.primary, maxLines = 1)
            }
        }
    }
}

/** a widget that stands on a home screen */
internal data class Placed(val id: Int, val kind: WidgetKind, val size: DpSize?)

internal object HomeScreen {
    fun placed(context: Context): List<Placed> {
        val manager = AppWidgetManager.getInstance(context)
        return WidgetKind.entries.flatMap { kind ->
            Widgets.ids(context, kind).map { id ->
                val options = manager.getAppWidgetOptions(id)
                val width = options.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH)
                val height = options.getInt(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT)
                Placed(id, kind, if (width > 0 && height > 0) DpSize(width.dp, height.dp) else null)
            }
        }
    }

    fun canAdd(context: Context): Boolean =
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && AppWidgetManager.getInstance(context).isRequestPinAppWidgetSupported

    /** the launcher asks where to put it. [preview] is what it shows in that question */
    fun add(context: Context, kind: WidgetKind, preview: RemoteViews?): Boolean {
        if (!canAdd(context) || Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return false
        val extras = Bundle().apply { if (preview != null) putParcelable(AppWidgetManager.EXTRA_APPWIDGET_PREVIEW, preview) }
        return runCatching { AppWidgetManager.getInstance(context).requestPinAppWidget(ComponentName(context, Widgets.receiver(kind)), extras, null) }.getOrDefault(false)
    }

    fun edit(context: Context, id: Int) {
        context.startActivity(Intent(context, WidgetBuilderActivity::class.java).putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, id))
    }
}
