package io.github.professorengineergit.tentako.widget

import android.content.Context
import android.os.Build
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
import androidx.glance.appwidget.action.actionRunCallback
import androidx.glance.appwidget.cornerRadius
import androidx.glance.background
import androidx.glance.layout.Alignment
import androidx.glance.layout.Box
import androidx.glance.layout.Column
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxHeight
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.layout.size
import androidx.glance.layout.width
import androidx.glance.semantics.contentDescription
import androidx.glance.semantics.semantics
import androidx.glance.text.Text
import androidx.glance.text.TextAlign
import io.github.professorengineergit.tentako.R

/** A strip or grid of shortcuts into the app: new issue, new repository, search, inbox... */
class ActionsWidget : TentakoWidget(WidgetKind.ACTIONS) {
    override val sizeMode = SizeMode.Exact
    override val previewSizeMode = SizeMode.Responsive(setOf(DpSize(280.dp, 90.dp)))

    @Composable
    override fun Content(state: WidgetState) = ActionsContent(state)
}

class ActionsWidgetReceiver : TentakoWidgetReceiver() {
    override val glanceAppWidget = ActionsWidget()
}

@Composable
internal fun ActionsContent(state: WidgetState) {
    val context = LocalContext.current
    val config = state.config
    val actions = config.actions.ifEmpty { WidgetConfig.DEFAULT_ACTIONS }
    WidgetSurface(null, padding = 8) {
        val size = LocalSize.current
        val header = config.style.showHeader && size.height.value >= 110
        if (header) {
            val title = config.style.title.ifEmpty { context.getString(R.string.app_name) }
            val headerTap = tapAction(context, config.headerTap, WidgetTarget.App, state.appWidgetId, state.interactive)
            Header(R.drawable.widget_ic_logo, title, null, headerTap)
            Spacer(GlanceModifier.height(6.dp))
        }
        val available = size.height.value - 16 - if (header) 36 else 0
        val (columns, rows) = WidgetLayout.actionGrid(size.width.value - 16, available, actions.size)
        val labels = WidgetLayout.actionLabels(size.width.value - 16, available, columns, rows)
        val shown = actions.take(columns * rows)
        Column(GlanceModifier.fillMaxSize()) {
            shown.chunked(columns).forEachIndexed { rowIndex, chunk ->
                if (rowIndex > 0) Spacer(GlanceModifier.height(6.dp))
                Row(GlanceModifier.fillMaxWidth().defaultWeight()) {
                    chunk.forEachIndexed { index, action ->
                        if (index > 0) Spacer(GlanceModifier.width(6.dp))
                        ActionButton(action, state, labels, GlanceModifier.defaultWeight().fillMaxHeight())
                    }
                    // Keeps buttons of a short last row as wide as the others.
                    repeat(columns - chunk.size) {
                        Spacer(GlanceModifier.width(6.dp))
                        Box(GlanceModifier.defaultWeight()) {}
                    }
                }
            }
        }
    }
}

@Composable
private fun ActionButton(action: QuickAction, state: WidgetState, label: Boolean, modifier: GlanceModifier) {
    val context = LocalContext.current
    val style = LocalWidgetStyle.current
    val name = actionName(context, action)
    var base = modifier.background(GlanceTheme.colors.secondaryContainer)
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) base = base.cornerRadius(if (style.corners == WidgetStyle.SYSTEM_CORNERS) 18.dp else (style.corners * 0.7f).dp)
    if (state.interactive) {
        base = base.clickable(
            if (action == QuickAction.REFRESH) actionRunCallback<RefreshCallback>()
            else open(context, WidgetLinks.quick(action, state.config.issueRepo, state.viewer)),
        )
    }
    Column(
        base.padding(4.dp).semantics { contentDescription = name },
        horizontalAlignment = Alignment.CenterHorizontally, verticalAlignment = Alignment.CenterVertically,
    ) {
        Image(
            ImageProvider(actionIcon(action)), if (label) null else name, GlanceModifier.size((22 * style.textScale).dp),
            colorFilter = ColorFilter.tint(GlanceTheme.colors.onSecondaryContainer),
        )
        if (label) {
            Spacer(GlanceModifier.height(4.dp))
            Text(name, style = WidgetText.small().copy(color = GlanceTheme.colors.onSecondaryContainer, textAlign = TextAlign.Center), maxLines = 1)
        }
    }
}

internal fun actionIcon(action: QuickAction): Int = when (action) {
    QuickAction.NEW_ISSUE -> R.drawable.widget_ic_issue_new
    QuickAction.NEW_REPO -> R.drawable.widget_ic_repo_new
    QuickAction.SEARCH -> R.drawable.widget_ic_search
    QuickAction.INBOX -> R.drawable.widget_ic_inbox
    QuickAction.PULLS -> R.drawable.widget_ic_pull
    QuickAction.EXPLORE -> R.drawable.widget_ic_explore
    QuickAction.PROFILE -> R.drawable.widget_ic_person
    QuickAction.REFRESH -> R.drawable.widget_ic_refresh
}

internal fun actionName(context: Context, action: QuickAction): String = context.getString(
    when (action) {
        QuickAction.NEW_ISSUE -> R.string.widget_action_new_issue
        QuickAction.NEW_REPO -> R.string.widget_action_new_repo
        QuickAction.SEARCH -> R.string.widget_action_search
        QuickAction.INBOX -> R.string.widget_action_inbox
        QuickAction.PULLS -> R.string.widget_action_pulls
        QuickAction.EXPLORE -> R.string.widget_action_explore
        QuickAction.PROFILE -> R.string.widget_action_profile
        QuickAction.REFRESH -> R.string.widget_refresh
    },
)
