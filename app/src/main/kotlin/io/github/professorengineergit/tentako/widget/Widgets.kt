package io.github.professorengineergit.tentako.widget

import android.appwidget.AppWidgetManager
import android.content.Context
import android.os.Build
import androidx.core.content.edit
import androidx.glance.GlanceId
import androidx.glance.action.ActionParameters
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetManager
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.appwidget.action.ActionCallback
import io.github.professorengineergit.tentako.data.AppGraph
import io.github.professorengineergit.tentako.data.Outbox
import io.github.professorengineergit.tentako.data.Session
import java.time.Instant
import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.launch

object Widgets {
    private val watching = AtomicBoolean(false)

    fun widget(kind: WidgetKind): GlanceAppWidget = when (kind) {
        WidgetKind.GRAPH -> ContributionWidget()
        WidgetKind.INBOX -> InboxWidget()
        WidgetKind.BADGE -> BadgeWidget()
        WidgetKind.REVIEWS -> ReviewsWidget()
        WidgetKind.PULLS -> PullsWidget()
        WidgetKind.CI -> CiWidget()
        WidgetKind.SEARCH -> SearchWidget()
        WidgetKind.ACTIONS -> ActionsWidget()
    }

    fun widgetClass(kind: WidgetKind): Class<out GlanceAppWidget> = widget(kind).javaClass

    private val receivers: Map<WidgetKind, Class<out GlanceAppWidgetReceiver>> = mapOf(
        WidgetKind.GRAPH to ContributionWidgetReceiver::class.java,
        WidgetKind.INBOX to InboxWidgetReceiver::class.java,
        WidgetKind.BADGE to BadgeWidgetReceiver::class.java,
        WidgetKind.REVIEWS to ReviewsWidgetReceiver::class.java,
        WidgetKind.PULLS to PullsWidgetReceiver::class.java,
        WidgetKind.CI to CiWidgetReceiver::class.java,
        WidgetKind.SEARCH to SearchWidgetReceiver::class.java,
        WidgetKind.ACTIONS to ActionsWidgetReceiver::class.java,
    )

    /** from the receiver Android has for the id */
    fun kindOf(context: Context, appWidgetId: Int): WidgetKind? {
        val provider = AppWidgetManager.getInstance(context).getAppWidgetInfo(appWidgetId)?.provider ?: return null
        return receivers.entries.firstOrNull { it.value.name == provider.className }?.key
    }

    /** Each login/search is fetched once, however many widgets show it. */
    suspend fun refreshAll(context: Context, force: Boolean = false) {
        watchSession(context)
        WidgetSync.refresh(context.applicationContext, force)
        publishPreviews(context.applicationContext)
    }

    internal fun onWidgetsChanged(context: Context) {
        watchSession(context)
        WidgetSync.schedule(context)
        WidgetSync.refreshSoon(context)
    }

    /** stops refreshing once no widgets are left */
    internal fun onWidgetRemoved(context: Context) {
        AppGraph.scope.launch { if (!WidgetSync.anyWidgets(context)) WidgetSync.cancel(context) }
    }

    internal fun onWidgetsDeleted(context: Context, appWidgetIds: IntArray) {
        AppGraph.scope.launch {
            WidgetStore.load(context)
            WidgetStore.removeConfigs(appWidgetIds)
        }
    }

    suspend fun update(context: Context, kind: WidgetKind, appWidgetId: Int) {
        val id = runCatching { GlanceAppWidgetManager(context).getGlanceIdBy(appWidgetId) }.getOrNull() ?: return
        widget(kind).update(context, id)
    }

    /** sign in/out/demo changes every widget right away */
    private fun watchSession(context: Context) {
        if (!watching.compareAndSet(false, true)) return
        val app = context.applicationContext
        AppGraph.scope.launch {
            AppGraph.session.state.drop(1).collect {
                if (WidgetSync.anyWidgets(app)) WidgetSync.refresh(app)
            }
        }
    }

    /** Android 15+ picker previews. Never real GitHub data. */
    private suspend fun publishPreviews(context: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.VANILLA_ICE_CREAM) return
        val prefs = context.getSharedPreferences("widgets", Context.MODE_PRIVATE)
        val version = context.packageManager.getPackageInfo(context.packageName, 0).lastUpdateTime
        if (prefs.getLong("previews", 0) == version) return
        val manager = GlanceAppWidgetManager(context)
        val results = receivers.values.map { runCatching { manager.setWidgetPreviews(it.kotlin) }.getOrNull() }
        // Android rate-limits previews, retry next time
        if (results.all { it == GlanceAppWidgetManager.SET_WIDGET_PREVIEWS_RESULT_SUCCESS }) {
            prefs.edit { putLong("previews", version) }
        }
    }
}

/** still within [WidgetSync]'s limits */
class RefreshCallback : ActionCallback {
    override suspend fun onAction(context: Context, glanceId: GlanceId, parameters: ActionParameters) {
        Widgets.refreshAll(context, force = true)
    }
}

/** First tap only arms it, so a stray touch on the home screen can't change anything on GitHub. */
class MarkAllReadCallback : ActionCallback {
    override suspend fun onAction(context: Context, glanceId: GlanceId, parameters: ActionParameters) {
        val id = GlanceAppWidgetManager(context).getAppWidgetId(glanceId)
        WidgetStore.load(context)
        val now = System.currentTimeMillis()
        val armedAt = WidgetStore.armed.value[id]
        if (armedAt == null || now - armedAt > CONFIRM_WINDOW) {
            WidgetStore.arm(id, now)
            AppGraph.scope.launch {
                delay(CONFIRM_WINDOW)
                if (WidgetStore.armed.value[id] == now) WidgetStore.disarm(id)
            }
            return
        }
        WidgetStore.disarm(id)
        markAllRead(context)
    }

    companion object {
        const val CONFIRM_WINDOW = 5_000L

        /** Only up to the last refresh, threads that arrived since stay unread. Demo: local only. */
        suspend fun markAllRead(context: Context) {
            when (AppGraph.session.state.value) {
                Session.Kind.DEMO -> WidgetStore.markDemoRead(System.currentTimeMillis())
                Session.Kind.ACCOUNT -> {
                    val inbox = WidgetStore.snapshot.value.inbox ?: return
                    val upTo = inbox.fetchedAt.takeIf { it > 0 } ?: return
                    val body = """{"last_read_at":"${Instant.ofEpochMilli(upTo)}","read":true}"""
                    AppGraph.outbox.add(
                        Outbox.Kind.REQUEST, 0, method = "PUT", path = "/notifications", body = body,
                        idempotent = true, tag = "widget:mark-all-read",
                    )
                    WidgetStore.updateSnapshot { it.copy(readBefore = maxOf(it.readBefore, upTo)) }
                }
                Session.Kind.SIGNED_OUT -> Unit
            }
            WidgetSync.updateWidgets(context)
        }
    }
}

abstract class TentakoWidgetReceiver : GlanceAppWidgetReceiver() {
    override fun onUpdate(context: Context, appWidgetManager: AppWidgetManager, appWidgetIds: IntArray) {
        super.onUpdate(context, appWidgetManager, appWidgetIds)
        Widgets.onWidgetsChanged(context)
    }

    override fun onDeleted(context: Context, appWidgetIds: IntArray) {
        super.onDeleted(context, appWidgetIds)
        Widgets.onWidgetsDeleted(context, appWidgetIds)
    }

    override fun onDisabled(context: Context) {
        super.onDisabled(context)
        Widgets.onWidgetRemoved(context)
    }
}
