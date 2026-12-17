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
import androidx.glance.action.Action
import androidx.glance.action.clickable
import androidx.glance.appwidget.SizeMode
import androidx.glance.appwidget.action.actionRunCallback
import androidx.glance.layout.Alignment
import androidx.glance.layout.Box
import androidx.glance.layout.Column
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.layout.size
import androidx.glance.text.Text
import androidx.glance.text.TextAlign
import io.github.professorengineergit.tentako.R
import io.github.professorengineergit.tentako.core.Reason
import io.github.professorengineergit.tentako.core.SubjectKind

/** Notifications: how many are unread, and the threads, "Needs you" first. */
class InboxWidget : TentakoWidget(WidgetKind.INBOX) {
    override val sizeMode = SizeMode.Exact
    override val previewSizeMode = SizeMode.Responsive(setOf(DpSize(250.dp, 200.dp)))

    @Composable
    override fun Content(state: WidgetState) = InboxContent(state)
}

class InboxWidgetReceiver : TentakoWidgetReceiver() {
    override val glanceAppWidget = InboxWidget()
}

@Composable
internal fun InboxContent(state: WidgetState) {
    val context = LocalContext.current
    val config = state.config
    val inbox = state.inbox()
    val headerTap = tapAction(context, config.headerTap, WidgetTarget.Inbox, state.appWidgetId, state.interactive)
    val bodyTap = tapAction(context, config.bodyTap, WidgetTarget.Inbox, state.appWidgetId, state.interactive)
    WidgetSurface(bodyTap, padding = 12) {
        if (state.signedOut) {
            SignedOut()
            return@WidgetSurface
        }
        val size = LocalSize.current
        val unread = inbox?.let { WidgetLayout.unreadCount(it, state.readBefore, config) }
        val count = unread?.let { if (inbox.more && state.readBefore <= 0 && config.filters.isEmpty()) "$it+" else "$it" }
        val title = config.style.title.ifEmpty { context.getString(R.string.widget_inbox_title) }
        when (WidgetLayout.listLayout(size.width.value, size.height.value)) {
            ListLayout.BADGE -> BadgeContent(R.drawable.widget_ic_inbox, count, null, headerTap)
            ListLayout.COUNT -> BadgeContent(R.drawable.widget_ic_inbox, count, unreadLabel(context, unread), headerTap)
            ListLayout.STRIP -> {
                Header(R.drawable.widget_ic_inbox, title, count, headerTap) { InboxButtons(state, unread) }
                UpdatedLine(inbox?.fetchedAt, inbox?.stale == true, GlanceModifier.padding(start = 4.dp, top = 4.dp))
            }
            ListLayout.LIST -> {
                if (config.style.showHeader) {
                    Header(R.drawable.widget_ic_inbox, title, count, headerTap) { InboxButtons(state, unread) }
                    Spacer(GlanceModifier.height(8.dp))
                }
                val rows = inbox?.let { WidgetLayout.inboxRows(it, config, state.readBefore) }
                when {
                    rows == null -> Message(context.getString(R.string.widget_loading), null, null, GlanceModifier.defaultWeight())
                    rows.isEmpty() -> Message(
                        context.getString(R.string.widget_inbox_empty), context.getString(R.string.widget_inbox_empty_text),
                        R.drawable.widget_ic_done, GlanceModifier.defaultWeight(),
                    )
                    else -> {
                        val shown = if (config.rows > 0) rows.take(config.rows) else rows
                        RowList(shown, state.interactive, config.fields - Field.LABELS, { "${it.url}|${it.title}".hashCode().toLong() }, GlanceModifier.defaultWeight().fillMaxWidth()) { item ->
                            InboxRow(item, config, state.interactive)
                        }
                    }
                }
                UpdatedLine(inbox?.fetchedAt, inbox?.stale == true, GlanceModifier.padding(start = 4.dp, top = 6.dp))
            }
        }
    }
}

/** Mark all as read (two taps) and refresh, as the settings ask. */
@Composable
private fun InboxButtons(state: WidgetState, unread: Int?) {
    val context = LocalContext.current
    if (state.config.showMarkAll && (unread ?: 0) > 0) {
        val action = if (state.interactive) actionRunCallback<MarkAllReadCallback>() else null
        if (state.armed) ConfirmButton(context.getString(R.string.widget_mark_all_confirm), action)
        else RoundButton(R.drawable.widget_ic_check_all, context.getString(R.string.widget_mark_all), action)
    }
    if (state.config.showRefresh) RefreshButton(state.interactive, state.busy)
}

@Composable
private fun InboxRow(item: InboxItem, config: WidgetConfig, interactive: Boolean) {
    val context = LocalContext.current
    val fields = config.fields
    val why = if (Field.REASON in fields) reasonText(context, item.reason, all = !config.unreadOnly || config.filters.isNotEmpty()) else null
    val meta = WidgetLayout.metaLine(fields, item.repository, item.number, time = item.updatedAt) { ageText(context, it) }
    ItemRow(
        icon = kindIcon(item.kind),
        tint = if (item.unread && item.reason.needsYou) GlanceTheme.colors.primary else GlanceTheme.colors.onSurfaceVariant,
        title = item.title,
        meta = meta,
        highlight = why,
        onClick = if (interactive) openApp(context, item.url) else null,
        bold = item.unread,
    )
}

/** A big number with an icon: the 1 × 1 look, and narrow widgets. */
@Composable
internal fun BadgeContent(icon: Int, count: String?, label: String?, onClick: Action?, note: String? = null) {
    val style = LocalWidgetStyle.current
    var modifier = GlanceModifier.fillMaxSize()
    if (onClick != null) modifier = modifier.clickable(onClick)
    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally, verticalAlignment = Alignment.CenterVertically) {
        Box(contentAlignment = Alignment.Center) {
            Image(ImageProvider(icon), null, GlanceModifier.size((22 * style.textScale).dp), colorFilter = ColorFilter.tint(GlanceTheme.colors.primary))
        }
        Spacer(GlanceModifier.height(2.dp))
        Text(count ?: "–", style = WidgetText.big(24).copy(textAlign = TextAlign.Center), maxLines = 1)
        if (label != null) Text(label, style = WidgetText.meta().copy(textAlign = TextAlign.Center), maxLines = 2)
        if (note != null) Text(note, style = WidgetText.small().copy(color = GlanceTheme.colors.primary, textAlign = TextAlign.Center), maxLines = 1)
    }
}

internal fun unreadLabel(context: Context, unread: Int?): String? = when (unread) {
    null -> context.getString(R.string.widget_loading)
    0 -> context.getString(R.string.widget_inbox_empty)
    else -> context.resources.getQuantityString(R.plurals.widget_unread, unread)
}

private fun reasonText(context: Context, reason: Reason, all: Boolean): String? = when (reason) {
    Reason.REVIEW_REQUESTED -> context.getString(R.string.widget_reason_review)
    Reason.MENTION -> context.getString(R.string.widget_reason_mention)
    Reason.ASSIGN -> context.getString(R.string.widget_reason_assign)
    Reason.AUTHOR -> if (all) context.getString(R.string.widget_reason_author) else null
    Reason.CI -> if (all) context.getString(R.string.widget_reason_ci) else null
    else -> null
}

internal fun kindIcon(kind: SubjectKind): Int = when (kind) {
    SubjectKind.ISSUE -> R.drawable.widget_ic_issue
    SubjectKind.PULL_REQUEST -> R.drawable.widget_ic_pull
    SubjectKind.DISCUSSION -> R.drawable.widget_ic_discussion
    SubjectKind.RELEASE -> R.drawable.widget_ic_release
    SubjectKind.COMMIT -> R.drawable.widget_ic_commit
    SubjectKind.CHECK_SUITE -> R.drawable.widget_ic_checks
    SubjectKind.OTHER -> R.drawable.widget_ic_inbox
}
