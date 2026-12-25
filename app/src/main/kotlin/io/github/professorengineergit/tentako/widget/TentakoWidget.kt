package io.github.professorengineergit.tentako.widget

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.remember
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
    /** [Session.owner] of the active account */
    val owner: String? = null,
    /** the account the data belongs to, null when there is only one */
    val whose: String? = null,
) {
    /** what the user called it, else [name]. The account comes first, a narrow header cuts the end and the icon says the rest */
    fun title(name: String): String = config.style.title.ifEmpty { whose?.let { "$it · $name" } ?: name }

    /** the snapshot belongs to the account that is signed in now */
    val account get() = session == Session.Kind.ACCOUNT && snapshot.kind == session && snapshot.owner == owner
    val demo get() = session == Session.Kind.DEMO
    /** a guest has no inbox, and GitHub's searches and graphs need an account too */
    val signedOut get() = session == Session.Kind.SIGNED_OUT || session == Session.Kind.GUEST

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

/** the active account's name once there are several */
internal fun whoseData(): String? = AppGraph.session.run { account?.takeIf { state.value == Session.Kind.ACCOUNT && accounts.value.size > 1 } }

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
            val active by AppGraph.session.active.collectAsState()
            val accounts by AppGraph.session.accounts.collectAsState()
            val owner = remember(session, active) { AppGraph.session.owner }
            val whose = remember(session, active, accounts) { whoseData() }
            val busy by WidgetSync.busy.collectAsState()
            val armed by WidgetStore.armed.collectAsState()
            val demoRead by WidgetStore.demoReadBefore.collectAsState()
            val app by AppGraph.settings.state.collectAsState()
            val config = settings[appWidgetId] ?: WidgetConfig.defaultFor(widgetKind)
            val state = WidgetState(
                appWidgetId, config, graphs[appWidgetId] ?: GraphConfig(), snapshot, session,
                busy = busy, armed = appWidgetId in armed, demoReadBefore = demoRead, owner = owner, whose = whose,
            )
            WidgetTheme(config.style, app.palette, snowsOnWidgets(app)) { Content(state) }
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
