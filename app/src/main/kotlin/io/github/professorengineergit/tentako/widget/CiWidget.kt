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
import androidx.glance.appwidget.action.actionStartActivity
import androidx.glance.layout.Alignment
import androidx.glance.layout.Column
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.layout.size
import io.github.professorengineergit.tentako.R

class CiWidget : TentakoWidget(WidgetKind.CI) {
    override val sizeMode = SizeMode.Exact
    override val previewSizeMode = SizeMode.Responsive(setOf(DpSize(250.dp, 200.dp)))

    @Composable
    override fun Content(state: WidgetState) = CiContent(state)
}

class CiWidgetReceiver : TentakoWidgetReceiver() {
    override val glanceAppWidget = CiWidget()
}

/** without the owner, except where two repositories share a name */
internal fun ciNames(repos: List<String>): Map<String, String> {
    val short = repos.groupingBy { it.substringAfter('/').lowercase() }.eachCount()
    return repos.associateWith { if (short.getValue(it.substringAfter('/').lowercase()) > 1) it else it.substringAfter('/') }
}

/** failure > waiting for someone > running > success, in the order of CheckState.worst */
internal fun worstState(states: List<CiState>): CiState? = states.minByOrNull {
    when (it) {
        CiState.FAILURE -> 0
        CiState.APPROVAL -> 1
        CiState.RUNNING -> 2
        CiState.QUEUED -> 3
        CiState.SUCCESS -> 4
        CiState.CANCELLED -> 5
        CiState.NEUTRAL -> 6
        CiState.SKIPPED -> 7
    }
}

@Composable
internal fun CiContent(state: WidgetState) {
    val context = LocalContext.current
    val config = state.config
    val natural = config.repos.singleOrNull()?.let(WidgetLinks::actions) ?: WidgetTarget.App
    val headerTap = tapAction(context, config.headerTap, natural, state.appWidgetId, state.interactive)
    val bodyTap = tapAction(context, config.bodyTap, natural, state.appWidgetId, state.interactive)
    WidgetSurface(bodyTap, padding = surfacePadding()) {
        if (state.signedOut) {
            SignedOut()
            return@WidgetSurface
        }
        if (config.repos.isEmpty()) {
            val setup = if (state.interactive) GlanceModifier.defaultWeight().clickable(actionStartActivity(configureIntent(context, state.appWidgetId)))
            else GlanceModifier.defaultWeight()
            Message(context.getString(R.string.widget_ci_setup), context.getString(R.string.widget_ci_setup_text), R.drawable.widget_ic_checks, setup)
            return@WidgetSurface
        }
        val entries = config.repos.map { it to state.run(it) }
        val worst = worstState(entries.mapNotNull { it.second?.run?.state })
        val size = LocalSize.current
        val names = ciNames(config.repos)
        val title = state.title(context.getString(R.string.widget_ci_title))
        val icon = worst?.let(::ciIcon) ?: R.drawable.widget_ic_checks
        // with nothing to show, say why
        val short = if (worst != null) null else problemText(context, entries.firstNotNullOfOrNull { it.second?.problem }, short = true)
        val oldest = entries.mapNotNull { it.second?.takeIf { e -> e.fetchedAt > 0 } }.minByOrNull { it.fetchedAt }
        val stale = entries.any { it.second?.stale == true }
        when (WidgetLayout.listLayout(size.width.value, size.height.value)) {
            ListLayout.BADGE, ListLayout.COUNT -> CiBadge(worst, if (size.height.value >= 100) short ?: title else null, headerTap)
            ListLayout.STRIP -> {
                Strip(icon, title, worst?.let { ciText(context, it) }, headerTap, short, oldest?.fetchedAt, stale, refreshButtons(config)) {
                    if (config.showRefresh) RefreshButton(state.interactive, state.busy)
                }
            }
            ListLayout.LIST -> {
                if (config.style.showHeader) {
                    Header(R.drawable.widget_ic_checks, title, null, headerTap, buttonCount = refreshButtons(config)) {
                        if (config.showRefresh) RefreshButton(state.interactive, state.busy)
                    }
                    HeaderGap(config.showRefresh)
                }
                val shown = if (config.rows > 0) entries.take(config.rows) else entries
                RowList(
                    shown, state.interactive, { it.first.hashCode().toLong() }, GlanceModifier.defaultWeight().fillMaxWidth(), config.showRefresh,
                    footer = updatedText(context, oldest?.fetchedAt, stale) != null,
                    parts = { Triple(names.getValue(it.first), true, false) },
                ) { (repo, entry) ->
                    RunRow(repo, names.getValue(repo), entry, config, state.interactive)
                }
                UpdatedLine(oldest?.fetchedAt, stale, GlanceModifier.padding(start = 4.dp, top = 6.dp))
            }
        }
    }
}

@Composable
private fun CiBadge(worst: CiState?, label: String?, onClick: androidx.glance.action.Action?) {
    val context = LocalContext.current
    var modifier = GlanceModifier.fillMaxSize()
    if (onClick != null) modifier = modifier.clickable(onClick)
    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally, verticalAlignment = Alignment.CenterVertically) {
        Image(
            ImageProvider(worst?.let(::ciIcon) ?: R.drawable.widget_ic_checks), worst?.let { ciText(context, it) },
            GlanceModifier.size(32.dp), colorFilter = ColorFilter.tint(worst?.let { WidgetColors.ci(it, LocalWidgetStyle.current.theme, LocalWidgetPalette.current) } ?: GlanceTheme.colors.primary),
        )
        if (label != null) {
            Spacer(GlanceModifier.height(4.dp))
            androidx.glance.text.Text(label, style = WidgetText.meta().copy(textAlign = androidx.glance.text.TextAlign.Center), maxLines = 2)
        }
    }
}

@Composable
private fun RunRow(repo: String, name: String, entry: RunsEntry?, config: WidgetConfig, interactive: Boolean) {
    val context = LocalContext.current
    val run = entry?.run
    val fields = config.fields
    if (run == null) {
        val text = when {
            entry == null -> context.getString(R.string.widget_loading)
            entry.problem != null -> problemText(context, entry.problem, short = true)
            else -> context.getString(R.string.widget_ci_none)
        }
        ItemRow(
            R.drawable.widget_ic_checks, GlanceTheme.colors.onSurfaceVariant, name, text,
            onClick = if (interactive) open(context, WidgetLinks.actions(repo)) else null,
        )
        return
    }
    val details = listOfNotNull(
        run.name.takeIf { it.isNotBlank() },
        run.branch,
        run.actor?.takeIf { Field.AUTHOR in fields }?.let { "@$it" },
        if (Field.TIME in fields && run.updatedAt > 0) ageText(context, run.updatedAt) else null,
    ).joinToString(" · ").ifEmpty { null }
    ItemRow(
        icon = ciIcon(run.state),
        tint = WidgetColors.ci(run.state, config.style.theme, LocalWidgetPalette.current),
        title = name,
        meta = details,
        highlight = if (Field.STATE in fields) ciText(context, run.state) else null,
        onClick = if (interactive) openApp(context, run.url) else null,
    )
}

internal fun ciIcon(state: CiState): Int = when (state) {
    CiState.SUCCESS -> R.drawable.widget_ic_ci_success
    CiState.FAILURE -> R.drawable.widget_ic_ci_failure
    CiState.APPROVAL -> R.drawable.widget_ic_ci_approval
    CiState.RUNNING, CiState.QUEUED -> R.drawable.widget_ic_ci_running
    CiState.CANCELLED, CiState.SKIPPED, CiState.NEUTRAL -> R.drawable.widget_ic_ci_skipped
}

internal fun ciText(context: Context, state: CiState): String = context.getString(
    when (state) {
        CiState.SUCCESS -> R.string.widget_ci_success
        CiState.FAILURE -> R.string.widget_ci_failure
        CiState.RUNNING -> R.string.widget_ci_running
        CiState.QUEUED -> R.string.widget_ci_queued
        CiState.APPROVAL -> R.string.widget_ci_approval
        CiState.CANCELLED -> R.string.widget_ci_cancelled
        CiState.SKIPPED -> R.string.widget_ci_skipped
        CiState.NEUTRAL -> R.string.widget_ci_neutral
    },
)
