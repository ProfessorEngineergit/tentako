package io.github.professorengineergit.tentako.widget

import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.glance.LocalContext
import androidx.glance.LocalSize
import androidx.glance.appwidget.SizeMode
import io.github.professorengineergit.tentako.R

/** unread count only, fits one cell */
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
            SignedOut()
            return@WidgetSurface
        }
        val inbox = state.inbox()
        val unread = inbox?.let { WidgetLayout.unreadCount(it, state.readBefore, config) }
        val count = WidgetLayout.unreadText(inbox, state.readBefore, config)
        val size = LocalSize.current
        val label = when {
            size.height < 100.dp -> null
            config.style.title.isNotEmpty() && inbox?.problem == null -> config.style.title
            else -> problemText(context, inbox?.problem, short = true) ?: state.whose ?: unreadLabel(context, unread)
        }
        val needsYou = inbox?.items?.count { it.unread && it.tier == 0 && it.updatedAt > state.readBefore } ?: 0
        val note = if (size.height >= 100.dp && size.width >= 160.dp && needsYou > 0) {
            context.resources.getQuantityString(R.plurals.widget_needs_you, needsYou, needsYou)
        } else null
        BadgeContent(R.drawable.widget_ic_inbox, count, label, null, note)
    }
}
