package io.github.professorengineergit.tentako.widget

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.collectAsState
import androidx.glance.GlanceId
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetManager
import androidx.glance.appwidget.provideContent
import io.github.professorengineergit.tentako.data.AppGraph
import io.github.professorengineergit.tentako.data.Session

/** also built by the builder for its live preview */
internal class WidgetState(
    val appWidgetId: Int,
    val config: WidgetConfig,
    val graph: GraphConfig,
    val snapshot: Snapshot,
    val session: Session.Kind,
    val busy: Boolean = false,
    val armed: Boolean = false,
    val demoReadBefore: Long = 0,
    /** false in previews, taps do nothing there */
    val interactive: Boolean = true,
) {
    private val account get() = session == Session.Kind.ACCOUNT && snapshot.kind == session
    val demo get() = session == Session.Kind.DEMO
    val signedOut get() = session == Session.Kind.SIGNED_OUT

    val readBefore: Long get() = if (demo) demoReadBefore else if (account) snapshot.readBefore else 0

    fun inbox(): InboxEntry? = when {
        demo -> WidgetDemo.inbox()
        account -> snapshot.inbox
        else -> null
    }

    fun list(key: String): ListEntry? = when {
        demo -> WidgetDemo.list(key)
        account -> snapshot.lists[key]
        else -> null
    }

    fun run(repository: String): RunsEntry? = when {
        demo -> WidgetDemo.run(repository)
        account -> snapshot.runs[repository]
        else -> null
    }

    val viewer: String? get() = if (demo) WidgetDemo.LOGIN else if (account) snapshot.viewer else null

    companion object {
        /** sample data, for the picker and the builder */
        fun preview(kind: WidgetKind, config: WidgetConfig = WidgetConfig.defaultFor(kind), graph: GraphConfig = GraphConfig()) =
            WidgetState(
                appWidgetId = 0,
                config = if (kind == WidgetKind.CI && config.repos.isEmpty()) config.copy(repos = WidgetDemo.repos) else config,
                graph = graph,
                snapshot = Snapshot(),
                session = Session.Kind.DEMO,
                interactive = false,
            )
    }
}

/** redraws when settings, data, session or refresh state change */
abstract class TentakoWidget internal constructor(internal val widgetKind: WidgetKind) : GlanceAppWidget() {
    override suspend fun provideGlance(context: Context, id: GlanceId) {
        WidgetStore.load(context)
        val appWidgetId = GlanceAppWidgetManager(context).getAppWidgetId(id)
        provideContent {
            val settings by WidgetStore.settings.collectAsState()
            val graphs by WidgetStore.configs.collectAsState()
            val snapshot by WidgetStore.snapshot.collectAsState()
            val session by AppGraph.session.state.collectAsState()
            val busy by WidgetSync.busy.collectAsState()
            val armed by WidgetStore.armed.collectAsState()
            val demoRead by WidgetStore.demoReadBefore.collectAsState()
            val config = settings[appWidgetId] ?: WidgetConfig.defaultFor(widgetKind)
            val state = WidgetState(
                appWidgetId, config, graphs[appWidgetId] ?: GraphConfig(), snapshot, session,
                busy = busy, armed = appWidgetId in armed, demoReadBefore = demoRead,
            )
            WidgetTheme(config.style) { Content(state) }
        }
    }

    override suspend fun providePreview(context: Context, widgetCategory: Int) {
        val state = previewState()
        provideContent { WidgetTheme(state.config.style) { Content(state) } }
    }

    internal open fun previewState(): WidgetState = WidgetState.preview(widgetKind)

    @Composable
    internal abstract fun Content(state: WidgetState)
}
