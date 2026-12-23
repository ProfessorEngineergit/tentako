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

/** "Needs you" first */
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
    WidgetSurface(bodyTap, padding = surfacePadding()) {
        if (state.signedOut) {
            SignedOut()
            return@WidgetSurface
        }
        val size = LocalSize.current
        val unread = inbox?.let { WidgetLayout.unreadCount(it, state.readBefore, config) }
        val count = WidgetLayout.unreadText(inbox, state.readBefore, config)
        val problem = problemText(context, inbox?.problem)
        val short = problemText(context, inbox?.problem, short = true)
        val title = state.title(context.getString(R.string.widget_inbox_title))
        // the count matters more than the button
        val markAll = config.showMarkAll && (unread ?: 0) > 0 &&
            WidgetLayout.headerParts(innerSize(12).first, textZoom(), title, count, refreshButtons(config) + 1).pill
        val buttonCount = refreshButtons(config) + when {
            !markAll -> 0
            // "tap again" is wider than an icon
            state.armed -> 2
            else -> 1
        }
        val buttons = config.showRefresh || buttonCount > 0
        when (WidgetLayout.listLayout(size.width.value, size.height.value)) {
            ListLayout.BADGE -> BadgeContent(R.drawable.widget_ic_inbox, count, null, headerTap)
            ListLayout.COUNT -> BadgeContent(R.drawable.widget_ic_inbox, count, short ?: state.whose ?: unreadLabel(context, unread), headerTap)
            ListLayout.STRIP -> {
                Strip(R.drawable.widget_ic_inbox, title, count, headerTap, short, inbox?.fetchedAt, inbox?.stale == true, buttonCount) { InboxButtons(state, markAll) }
            }
            ListLayout.LIST -> {
                if (config.style.showHeader) {
                    Header(R.drawable.widget_ic_inbox, title, count, headerTap, buttonCount = buttonCount) { InboxButtons(state, markAll) }
                    HeaderGap(buttons)
                }
                val rows = inbox?.let { WidgetLayout.inboxRows(it, config, state.readBefore) }
                when {
                    rows == null -> Message(context.getString(R.string.widget_loading), null, null, GlanceModifier.defaultWeight())
                    problem != null -> Message(problem, null, null, GlanceModifier.defaultWeight())
                    rows.isEmpty() -> Message(
                        context.getString(R.string.widget_inbox_empty), context.getString(R.string.widget_inbox_empty_text),
                        R.drawable.widget_ic_done, GlanceModifier.defaultWeight(),
                    )
                    else -> {
                        val shown = if (config.rows > 0) rows.take(config.rows) else rows
                        RowList(
                            shown, state.interactive, { "${it.url}|${it.title}".hashCode().toLong() }, GlanceModifier.defaultWeight().fillMaxWidth(), buttons,
                            footer = updatedText(context, inbox?.fetchedAt, inbox?.stale == true) != null,
                            parts = { Triple(it.title, config.fields.any { f -> f != Field.LABELS }, false) },
                        ) { item ->
                            InboxRow(item, config, state.interactive)
                        }
                    }
                }
                UpdatedLine(inbox?.fetchedAt, inbox?.stale == true, GlanceModifier.padding(start = 4.dp, top = 6.dp))
            }
        }
    }
}

/** mark-all-read needs two taps */
@Composable
private fun InboxButtons(state: WidgetState, markAll: Boolean) {
    val context = LocalContext.current
    if (markAll) {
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
        tint = if (item.unread && item.tier == 0) GlanceTheme.colors.primary else GlanceTheme.colors.onSurfaceVariant,
        title = item.title,
        meta = meta,
        highlight = why,
        onClick = if (interactive) open(context, WidgetTarget.Url(item.url, item.id.takeIf { item.unread })) else null,
        bold = item.unread,
    )
}

/** 1x1 and narrow widgets */
@Composable
internal fun BadgeContent(icon: Int, count: String?, label: String?, onClick: Action?, note: String? = null) {
    val style = LocalWidgetStyle.current
    var modifier = GlanceModifier.fillMaxSize()
    if (onClick != null) modifier = modifier.clickable(onClick)
    val zoom = textZoom()
    val (width, height) = innerSize(6)
    val text = count ?: "–"
    // one cell and a large font: the number gets smaller instead of losing its lower half
    val room = if (label == null) (height - 24 * style.textScale) / (1.25f * zoom) else 24f
    val big = minOf(WidgetLayout.fittingSize(text, 24f, zoom, width), room)
    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally, verticalAlignment = Alignment.CenterVertically) {
        Image(ImageProvider(icon), null, GlanceModifier.size((22 * style.textScale).dp), colorFilter = ColorFilter.tint(accentTint()))
        Spacer(GlanceModifier.height(2.dp))
        Text(text, style = WidgetText.big(big).copy(textAlign = TextAlign.Center), maxLines = 1)
        if (label != null) {
            val size = WidgetLayout.fittingSize(label, 12f, zoom, width - 12)
            Text(label, style = WidgetText.meta(size).copy(textAlign = TextAlign.Center), maxLines = 2)
        }
        if (note != null) Text(note, style = WidgetText.small().copy(color = accentTint(), textAlign = TextAlign.Center), maxLines = 1)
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
    Reason.COMMENT -> if (all) context.getString(R.string.widget_reason_comment) else null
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
