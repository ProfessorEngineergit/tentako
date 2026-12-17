package io.github.professorengineergit.tentako.widget

import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.glance.LocalContext
import androidx.glance.LocalSize
import androidx.glance.appwidget.SizeMode
import io.github.professorengineergit.tentako.R

/** The number of unread notifications, nothing else. Fits one cell. */
class BadgeWidget : TentakoWidget(WidgetKind.BADGE) {
    override val sizeMode = SizeMode.Exact
    override val previewSizeMode = SizeMode.Responsive(setOf(DpSize(80.dp, 80.dp)))

    @Composable
    override fun Content(state: WidgetState) = BadgeWidgetContent(state)
}

class BadgeWidgetReceiver : TentakoWidgetReceiver() {
    override val glanceAppWidget = BadgeWidget()
}

@Composable
internal fun BadgeWidgetContent(state: WidgetState) {
    val context = LocalContext.current
    val config = state.config
    val tap = tapAction(context, config.bodyTap, WidgetTarget.Inbox, state.appWidgetId, state.interactive)
    WidgetSurface(tap, padding = 6) {
        if (state.signedOut) {
            BadgeContent(R.drawable.widget_ic_logo, null, null, tap)
            return@WidgetSurface
        }
        val inbox = state.inbox()
        val unread = inbox?.let { WidgetLayout.unreadCount(it, state.readBefore, config) }
        val count = unread?.let { if (inbox.more && state.readBefore <= 0 && config.filters.isEmpty()) "$it+" else "$it" }
        val size = LocalSize.current
        val label = when {
            size.height < 100.dp -> null
            config.style.title.isNotEmpty() -> config.style.title
            else -> unreadLabel(context, unread)
        }
        val needsYou = inbox?.items?.count { it.unread && it.reason.needsYou && it.updatedAt > state.readBefore } ?: 0
        val note = if (size.height >= 100.dp && size.width >= 160.dp && needsYou > 0) {
            context.resources.getQuantityString(R.plurals.widget_needs_you, needsYou, needsYou)
        } else null
        BadgeContent(R.drawable.widget_ic_inbox, count, label, null, note)
    }
}
