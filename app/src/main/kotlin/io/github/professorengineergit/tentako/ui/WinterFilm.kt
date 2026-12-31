package io.github.professorengineergit.tentako.ui

import android.widget.RemoteViews
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import io.github.professorengineergit.tentako.R
import io.github.professorengineergit.tentako.core.ItemState
import io.github.professorengineergit.tentako.data.TabId
import io.github.professorengineergit.tentako.data.TabLabels
import io.github.professorengineergit.tentako.data.WinterMode
import io.github.professorengineergit.tentako.data.WinterSeason
import io.github.professorengineergit.tentako.widget.WidgetKind
import io.github.professorengineergit.tentako.widget.WidgetPicture
import io.github.professorengineergit.tentako.widget.WidgetState
import io.github.professorengineergit.tentako.widget.drawWidget
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

private enum class Take(val ms: Long) { HELLO(3_000), BAR(5_000), MERGE(3_000), DONE(3_200), WIDGETS(3_200) }

/** what the snow does, once, the first time it falls. Nothing is recorded, these are the effects themselves */
@Composable
internal fun WinterFilm(onDone: () -> Unit) {
    BackHandler(onBack = onDone)
    val end by rememberUpdatedState(onDone)
    val settings = LocalSettings.current
    // everything on, whatever is picked
    val all = remember(settings) { settings.copy(winter = settings.winter.with(WinterMode.ULTRA).copy(season = WinterSeason.ALWAYS, newYear = false)) }
    var at by remember { mutableIntStateOf(0) }
    LaunchedEffect(Unit) {
        Take.entries.forEachIndexed { i, take -> at = i; delay(take.ms) }
        end()
    }
    CompositionLocalProvider(LocalSettings provides all) {
        Box(Modifier.fillMaxSize()) {
            Snowfall(Modifier.matchParentSize(), count = 60, alpha = 0.7f)
            AnimatedContent(at, Modifier.fillMaxSize(), transitionSpec = { fadeIn(tween(420, 160)) togetherWith fadeOut(tween(260)) }, label = "film") { n ->
                when (Take.entries[n]) {
                    Take.HELLO -> Snowy(R.string.winter_new_title, Symbols.LOGO)
                    Take.BAR -> BarTake()
                    Take.MERGE -> MergeTake()
                    Take.DONE -> Snowy(R.string.winter_film_done, 3)
                    Take.WIDGETS -> WidgetTake()
                }
            }
            Frost(Modifier.matchParentSize())
            SnowBurstLayer(Modifier.matchParentSize())
            TextButton(onDone, Modifier.align(Alignment.BottomCenter).safeDrawingPadding().padding(bottom = 12.dp)) { Text(stringResource(R.string.news_skip)) }
        }
    }
}

@Composable
private fun Caption(text: Int, modifier: Modifier = Modifier) = AnimatedContent(
    text, modifier.fillMaxWidth(), transitionSpec = { fadeIn(tween(260, 120)) togetherWith fadeOut(tween(160)) }, label = "caption",
) {
    Text(stringResource(it), Modifier.fillMaxWidth().padding(horizontal = 24.dp), style = MaterialTheme.typography.displaySmall, fontWeight = FontWeight.Black, textAlign = TextAlign.Center)
}

@Composable
private fun Snowy(text: Int, symbol: Int) = Box(Modifier.fillMaxSize()) {
    SwarmScene(Modifier.fillMaxSize(), centerFraction = 0.52f, only = symbol, sizeFraction = 0.6f, toFloor = true)
    Caption(text, Modifier.safeDrawingPadding().padding(top = 72.dp))
}

@Composable
private fun Framed(text: Int, content: @Composable () -> Unit) = Box(Modifier.fillMaxSize().safeDrawingPadding().consumeWindowInsets(WindowInsets.safeDrawing)) {
    Caption(text, Modifier.padding(top = 72.dp))
    Box(Modifier.align(Alignment.Center).padding(horizontal = 20.dp).widthIn(max = 460.dp)) { content() }
}

/** close to the tab bar: it fills up, then a finger goes through */
@Composable
private fun BarTake() {
    val drift = remember { SnowDrift(staged = true).apply { pace = 26f } }
    val near = LocalDensity.current.let { Density(it.density * 1.45f, it.fontScale) }
    var finger by remember { mutableStateOf<Offset?>(null) }
    var corner by remember { mutableStateOf(Offset.Zero) }
    var wide by remember { mutableIntStateOf(0) }
    LaunchedEffect(Unit) {
        delay(2_700)
        drift.pace = 0f
        val start = withFrameNanos { it }
        val y = drift.edge.y - 4f * near.density
        var last: Offset? = null
        var t = 0f
        while (t < 1f) withFrameNanos { now ->
            t = ((now - start) / 1.25e9f).coerceAtMost(1f)
            val along = t * t * (3f - 2f * t)
            val here = Offset(corner.x + wide * (0.14f + 0.6f * along), y)
            last?.let { drift.brush(it, here, Offset(320f, 0f)) }
            last = here
            finger = here - corner
        }
        delay(250)
        finger = null
    }
    Framed(if (finger == null && drift.pace > 0f) R.string.winter_film_piles else R.string.winter_film_push) {
        Surface(
            Modifier.fillMaxWidth().onGloballyPositioned { val b = it.boundsInWindow(); corner = b.topLeft; wide = b.width.roundToInt() },
            shape = RoundedCornerShape(30.dp), color = MaterialTheme.colorScheme.background, border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        ) {
            CompositionLocalProvider(LocalDensity provides near) {
                Column {
                    Column(Modifier.padding(10.dp), Arrangement.spacedBy(3.dp)) {
                        Entry(TentakoIcons.PullRequest, "example/ink #42", "Render SVG images")
                        Entry(TentakoIcons.PullRequest, "example/ink #57", "Bump coil to 3.7.0")
                    }
                    Box(Modifier.snowDrift(drift)) {
                        TabBar(tabSpecs(listOf(TabId.INBOX, TabId.WORK, TabId.EXPLORE, TabId.YOU), 0), TabId.INBOX, TabLabels.NEVER, {}, {})
                    }
                }
            }
        }
        finger?.let { f ->
            val r = with(LocalDensity.current) { 23.dp.toPx() }
            Box(Modifier.offset { IntOffset((f.x - r).roundToInt(), (f.y - r).roundToInt()) }.size(46.dp).background(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.22f), CircleShape))
        }
    }
}

@Composable
private fun Entry(icon: androidx.compose.ui.graphics.vector.ImageVector, where: String, title: String) = Row(
    Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(MaterialTheme.colorScheme.surfaceContainerLow).padding(12.dp), verticalAlignment = Alignment.CenterVertically,
) {
    Icon(icon, null, Modifier.size(20.dp), tint = LocalStateColors.current.open)
    Column(Modifier.padding(start = 12.dp)) {
        Text(where, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
        Text(title, style = MaterialTheme.typography.titleSmall, maxLines = 1)
    }
}

@Composable
private fun MergeTake() {
    var merged by remember { mutableStateOf(false) }
    var centre by remember { mutableStateOf(Offset.Zero) }
    LaunchedEffect(Unit) {
        delay(900)
        merged = true
        delay(450)
        SnowBurst.fire(centre)
    }
    val states = LocalStateColors.current
    val color = if (merged) states.of(ItemState.MERGED) else states.open
    Framed(R.string.winter_film_merge) {
        Box(
            Modifier.fillMaxWidth().height(92.dp).onGloballyPositioned { centre = it.boundsInWindow().center }
                .clip(RoundedCornerShape(24.dp)).background(MaterialTheme.colorScheme.surfaceContainer),
        ) {
            if (merged) StateField(TentakoIcons.Merged, color, Modifier.matchParentSize(), celebrate = true, snow = true)
            Row(Modifier.fillMaxSize().padding(horizontal = 18.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(44.dp).background(color, CircleShape), Alignment.Center) {
                    Icon(if (merged) TentakoIcons.Merged else TentakoIcons.PullRequest, null, Modifier.size(24.dp), tint = Color.White)
                }
                Column(Modifier.padding(start = 14.dp)) {
                    Text("example/ink #42", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text("Render SVG images in markdown", style = MaterialTheme.typography.titleMedium, maxLines = 1)
                }
            }
        }
    }
}

@Composable
private fun WidgetTake() {
    val context = LocalContext.current
    val palette = LocalSettings.current.palette
    val winter = winter()
    val shown = remember { listOf(WidgetKind.GRAPH to DpSize(300.dp, 140.dp), WidgetKind.INBOX to DpSize(300.dp, 200.dp)) }
    val pictures by produceState<List<RemoteViews?>>(emptyList()) {
        value = withContext(Dispatchers.Default) { shown.map { (kind, size) -> drawWidget(context, kind, WidgetState.preview(kind), size, palette, winter) } }
    }
    Framed(R.string.winter_film_widgets) {
        Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
            pictures.forEachIndexed { i, views -> WidgetPicture(views, shown[i].second, shown[i].second, Modifier.clip(RoundedCornerShape(26.dp))) }
        }
    }
}
