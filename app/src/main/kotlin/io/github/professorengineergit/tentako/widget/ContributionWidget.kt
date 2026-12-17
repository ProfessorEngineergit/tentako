package io.github.professorengineergit.tentako.widget

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.glance.ColorFilter
import androidx.glance.GlanceModifier
import androidx.glance.GlanceTheme
import androidx.glance.Image
import androidx.glance.ImageProvider
import androidx.glance.LocalContext
import androidx.glance.LocalSize
import androidx.glance.action.clickable
import androidx.glance.appwidget.SizeMode
import androidx.glance.layout.Alignment
import androidx.glance.layout.Box
import androidx.glance.layout.Column
import androidx.glance.layout.ContentScale
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxHeight
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.height
import androidx.glance.layout.size
import androidx.glance.text.Text
import io.github.professorengineergit.tentako.R
import io.github.professorengineergit.tentako.data.Session
import java.text.NumberFormat
import kotlin.math.max
import kotlin.math.min

/** GitHub's contribution graph of one or several people, stacked. */
class ContributionWidget : TentakoWidget(WidgetKind.GRAPH) {
    // Exact, not responsive: the graph works out its squares from the real size, and a
    // responsive widget is drawn for the next smaller size and left with an empty border.
    override val sizeMode = SizeMode.Exact
    override val previewSizeMode = SizeMode.Responsive(setOf(DpSize(300.dp, 120.dp)))

    override fun previewState() = WidgetState.preview(WidgetKind.GRAPH, graph = GraphConfig(weeks = 52, showLogin = false))

    @Composable
    override fun Content(state: WidgetState) = GraphWidgetContent(state)
}

class ContributionWidgetReceiver : TentakoWidgetReceiver() {
    override val glanceAppWidget = ContributionWidget()
}

/** The whole widget. Also drawn by the builder as its live preview. */
@Composable
internal fun GraphWidgetContent(state: WidgetState) {
    val context = LocalContext.current
    val config = state.graph
    val settings = state.config
    val kind = state.session
    val snapshot = state.snapshot
    val interactive = state.interactive
    val entries: Map<String, CalendarEntry> = when (kind) {
        Session.Kind.DEMO -> config.logins.associateWith { WidgetSync.demoCalendar(it) }
        Session.Kind.ACCOUNT -> if (snapshot.kind == kind) snapshot.calendars else emptyMap()
        Session.Kind.SIGNED_OUT -> emptyMap()
    }
    val logins = config.logins.ifEmpty { listOf(GraphConfig.ME) }
    val first = entries[logins.first()]
    val bodyTap = tapAction(context, settings.bodyTap, profileTarget(first, kind), state.appWidgetId, interactive)
    WidgetSurface(bodyTap, padding = PADDING) {
        if (kind == Session.Kind.SIGNED_OUT) {
            SignedOut()
            return@WidgetSurface
        }
        val size = LocalSize.current
        val width = size.width.value - 2 * PADDING
        val stale = logins.mapNotNull { entries[it] }.filter { it.hasData }
        val oldest = stale.minOfOrNull { it.fetchedAt }
        val footer = updatedText(context, oldest, stale.any { it.stale })
        val wantsHeader = (config.showLogin || config.showTotal || settings.showRefresh) && settings.style.showHeader
        val rawHeader = if (settings.showRefresh) 38f else HEADER * settings.style.textScale
        // The footer goes first, then the header, when the graph would otherwise become a few dots.
        val room = size.height.value - 2 * PADDING
        val showFooter = footer != null && room - FOOTER - (if (wantsHeader) rawHeader else 0f) >= 7 * 8f
        val header = wantsHeader && room - (if (showFooter) FOOTER else 0f) - rawHeader >= 7 * 8f
        val headerHeight = if (!header) 0f else rawHeader
        val available = room - (if (showFooter) FOOTER else 0f)
        // As many people as fit with squares of at least 4 dp; the rest waits for a larger widget.
        val fits = ((available + BETWEEN) / (headerHeight + 7 * 4f + BETWEEN)).toInt()
        val shown = logins.take(max(1, min(logins.size, fits)))
        val blockHeight = (available - BETWEEN * (shown.size - 1)) / shown.size
        Column(GlanceModifier.fillMaxSize(), verticalAlignment = Alignment.CenterVertically) {
            shown.forEachIndexed { index, login ->
                if (index > 0) Spacer(GlanceModifier.height(BETWEEN.dp))
                GraphBlock(login, entries[login], state, width, blockHeight - headerHeight, header, refresh = index == 0 && settings.showRefresh)
            }
            if (footer != null && showFooter) {
                Spacer(GlanceModifier.height(6.dp))
                Text(footer, style = WidgetText.small(), maxLines = 1)
            }
        }
    }
}

@Composable
private fun GraphBlock(
    login: String,
    entry: CalendarEntry?,
    state: WidgetState,
    width: Float,
    graphHeight: Float,
    header: Boolean,
    refresh: Boolean,
) {
    val context = LocalContext.current
    val config = state.graph
    val kind = state.session
    val profile = profileTarget(entry, kind)
    val headerTap = tapAction(context, state.config.headerTap, profile, state.appWidgetId, state.interactive)
    val modifier = GlanceModifier.fillMaxWidth()
    val wanted = if (config.weeks >= 52) entry?.weeks?.size ?: 53 else config.weeks
    var strips = ContributionGraph.strips(width, graphHeight, wanted)
    var columns = ContributionGraph.weeksThatFit(width * strips, wanted)
    // On a tiny widget only a few weeks fit at all; those stay one row.
    if (columns / strips < 13) {
        strips = 1
        columns = ContributionGraph.weeksThatFit(width, wanted)
    }
    val weeks = entry?.weeks?.let { ContributionGraph.lastWeeks(it, columns) }.orEmpty()
    val name = entry?.login ?: login.ifEmpty { null }
    Column(modifier) {
        if (header) {
            val rowHeight = if (refresh) 32f else (HEADER - 6) * state.config.style.textScale
            var row = GlanceModifier.fillMaxWidth().height(rowHeight.dp)
            if (headerTap != null) row = row.clickable(headerTap)
            Row(row, verticalAlignment = Alignment.CenterVertically) {
                if (config.showLogin) {
                    Text(name ?: context.getString(R.string.widget_you), GlanceModifier.defaultWeight(), WidgetText.label(), maxLines = 1)
                } else {
                    Spacer(GlanceModifier.defaultWeight())
                }
                if (config.showTotal && entry != null && entry.hasData) {
                    val all = weeks.size >= entry.weeks.size && weeks.size >= 52
                    val count = if (all) entry.total else weeks.sumOf { w -> w.sumOf { it.count } }
                    val text = totalText(context, count, weeks.size, all, short = width < 220 && config.showLogin)
                    Text(text, style = WidgetText.meta(), maxLines = 1)
                }
                if (refresh) RefreshButton(state.interactive, state.busy)
            }
            Spacer(GlanceModifier.height(6.dp))
        }
        val problem = when {
            entry == null -> context.getString(R.string.widget_loading)
            entry.problem == GraphProblem.NOT_FOUND -> context.getString(R.string.widget_user_not_found, login)
            entry.problem == GraphProblem.SIGN_IN -> context.getString(R.string.widget_sign_in)
            !entry.hasData -> context.getString(R.string.widget_waiting)
            else -> null
        }
        if (problem != null) {
            Box(GlanceModifier.fillMaxWidth().height(min(graphHeight, 7 * 12f).dp), contentAlignment = Alignment.CenterStart) {
                Text(problem, style = WidgetText.meta(), maxLines = 2)
            }
        } else {
            Graph(entry!!, ContributionGraph.split(weeks, strips), config.colors, width, graphHeight, name, columns, if (state.interactive && kind == Session.Kind.ACCOUNT) entry.login else null)
        }
    }
}

@Composable
private fun Graph(
    entry: CalendarEntry,
    strips: List<List<List<StoredDay>>>,
    colors: GraphColors,
    width: Float,
    height: Float,
    name: String?,
    columns: Int,
    /** When set, each stretch of weeks opens that part of the person's contributions on GitHub. */
    tapLogin: String?,
) {
    val context = LocalContext.current
    val gap = ContributionGraph.GAP
    val per = strips.maxOf { it.size }.coerceAtLeast(1)
    val stripHeight = (height - ContributionGraph.STRIP_GAP * (strips.size - 1)) / strips.size
    val pitch = min(min((width + gap) / per, stripHeight / (7 - gap)), ContributionGraph.MAX_PITCH)
    val w = pitch * (per - gap)
    val h = pitch * (7 - gap)
    val description = context.getString(R.string.widget_graph_description, name ?: context.getString(R.string.widget_you))
    val layers = ContributionGraph.layers(colors, GlanceTheme.colors)
    Box(GlanceModifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
        Column {
            strips.forEachIndexed { index, weeks ->
                if (index > 0) Spacer(GlanceModifier.height(ContributionGraph.STRIP_GAP.dp))
                val stripWidth = pitch * (weeks.size - gap)
                val key = "${entry.login}|${weeks.lastOrNull()?.lastOrNull()?.date}|${entry.total}|$columns|$colors|$index/${strips.size}|"
                // The short, oldest strip sits at the right, so the weeks of all strips line up.
                Box(GlanceModifier.size(w.dp, h.dp), contentAlignment = Alignment.CenterEnd) {
                    Box(GlanceModifier.size(stripWidth.dp, h.dp)) {
                        layers.forEachIndexed { layerIndex, layer ->
                            Image(
                                ImageProvider(ContributionGraph.mask(key + layerIndex, weeks, layer.alphas)),
                                contentDescription = if (index == 0 && layerIndex == 0) description else null,
                                modifier = GlanceModifier.size(stripWidth.dp, h.dp),
                                contentScale = ContentScale.FillBounds,
                                colorFilter = ColorFilter.tint(layer.color),
                            )
                        }
                        if (tapLogin != null) {
                            // A widget cannot tell where in an image a tap landed, so the graph is covered with
                            // a few invisible tap targets, each for a stretch of weeks.
                            Row(GlanceModifier.size(stripWidth.dp, h.dp)) {
                                ContributionGraph.segments(weeks).forEach { (from, to) ->
                                    Box(
                                        GlanceModifier.defaultWeight().fillMaxHeight()
                                            .clickable(open(context, WidgetLinks.contributions(tapLogin, from, to))),
                                    ) {}
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

private fun totalText(context: Context, count: Int, weeks: Int, all: Boolean, short: Boolean): String {
    val number = NumberFormat.getIntegerInstance().format(count)
    return when {
        short -> number
        all -> context.resources.getQuantityString(R.plurals.widget_total_year, count, number)
        else -> context.resources.getQuantityString(R.plurals.widget_total_weeks, count, number, weeks)
    }
}

/** The person's GitHub profile; the demo has none, so it opens the app. */
private fun profileTarget(entry: CalendarEntry?, kind: Session.Kind): WidgetTarget =
    entry?.login?.takeIf { kind == Session.Kind.ACCOUNT }?.let(WidgetLinks::profile) ?: WidgetTarget.App

private const val PADDING = 14
private const val HEADER = 24f
private const val FOOTER = 20f
private const val BETWEEN = 12f
