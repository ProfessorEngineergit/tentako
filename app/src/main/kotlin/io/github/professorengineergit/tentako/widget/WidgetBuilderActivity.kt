package io.github.professorengineergit.tentako.widget

import android.appwidget.AppWidgetManager
import android.content.Intent
import android.os.Bundle
import android.widget.FrameLayout
import android.widget.RemoteViews
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.min
import androidx.compose.ui.viewinterop.AndroidView
import androidx.glance.appwidget.ExperimentalGlanceRemoteViewsApi
import androidx.glance.appwidget.GlanceRemoteViews
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.professorengineergit.tentako.R
import io.github.professorengineergit.tentako.data.AppGraph
import io.github.professorengineergit.tentako.ui.TentakoTheme
import kotlinx.coroutines.launch
import kotlinx.serialization.json.Json

// preview at the top is the real Glance widget, redrawn on every change
class WidgetBuilderActivity : ComponentActivity() {
    private var appWidgetId = AppWidgetManager.INVALID_APPWIDGET_ID
    private var bound = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        appWidgetId = intent.extras?.getInt(AppWidgetManager.EXTRA_APPWIDGET_ID, AppWidgetManager.INVALID_APPWIDGET_ID)
            ?: AppWidgetManager.INVALID_APPWIDGET_ID
        // leaving without saving must not leave a half set up widget on the home screen
        setResult(RESULT_CANCELED, Intent().putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, appWidgetId))
        // Android knows the kind for placed widgets. unknown id (being removed, or a preview started by hand) can name it but never gets placed
        val placedKind = Widgets.kindOf(this, appWidgetId)
        bound = placedKind != null
        val kind = placedKind
            ?: intent.getStringExtra(EXTRA_KIND)?.let { name -> WidgetKind.entries.firstOrNull { it.name == name } }
        if (appWidgetId == AppWidgetManager.INVALID_APPWIDGET_ID || kind == null) {
            finish()
            return
        }
        WidgetStore.load(this)
        val existing = WidgetStore.settings.value[appWidgetId]
        val existingGraph = WidgetStore.config(appWidgetId)
        val options = AppWidgetManager.getInstance(this).getAppWidgetOptions(appWidgetId)
        val width = options.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH)
        val height = options.getInt(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT)
        val placedSize = if (width > 0 && height > 0) DpSize(width.dp, height.dp) else null
        enableEdgeToEdge()
        setContent {
            val settings by AppGraph.settings.state.collectAsStateWithLifecycle()
            TentakoTheme(settings) {
                BuilderScreen(
                    kind = kind,
                    isNew = existing == null && existingGraph == null,
                    start = existing ?: WidgetConfig.defaultFor(kind),
                    startGraph = existingGraph ?: GraphConfig(),
                    placedSize = placedSize,
                    onSave = { config, graph -> save(kind, config, graph) },
                    onCancel = ::finish,
                )
            }
        }
    }

    private fun save(kind: WidgetKind, config: WidgetConfig, graph: GraphConfig) {
        if (!bound) {
            finish()
            return
        }
        val app = applicationContext
        val id = appWidgetId
        AppGraph.scope.launch {
            WidgetStore.saveSettings(id, config)
            if (kind == WidgetKind.GRAPH) WidgetStore.saveConfig(id, graph)
            Widgets.update(app, kind, id)
            WidgetSync.refreshSoon(app)
        }
        setResult(RESULT_OK, Intent().putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, id))
        finish()
    }

    companion object {
        /** for ids Android doesn't know */
        const val EXTRA_KIND = "io.github.professorengineergit.tentako.extra.WIDGET_KIND"
    }
}

/** in home screen cells, plus the placed widget's own size */
private val cellSizes = listOf(1 to 1, 2 to 1, 2 to 2, 4 to 1, 4 to 2, 3 to 3, 4 to 4)

internal fun cellSize(columns: Int, rows: Int) = DpSize((74 * columns - 14).dp, (90 * rows - 20).dp)

private fun naturalCells(kind: WidgetKind): Pair<Int, Int> = when (kind) {
    WidgetKind.BADGE -> 1 to 1
    WidgetKind.ACTIONS -> 4 to 1
    WidgetKind.GRAPH -> 4 to 2
    WidgetKind.REVIEWS -> 2 to 2
    else -> 4 to 3
}

private val saver = Json { ignoreUnknownKeys = true }

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun BuilderScreen(
    kind: WidgetKind,
    isNew: Boolean,
    start: WidgetConfig,
    startGraph: GraphConfig,
    placedSize: DpSize?,
    onSave: (WidgetConfig, GraphConfig) -> Unit,
    onCancel: () -> Unit,
) {
    // JSON so rotation keeps every change
    var configText by rememberSaveable { mutableStateOf(saver.encodeToString(WidgetConfig.serializer(), start)) }
    var graphText by rememberSaveable { mutableStateOf(saver.encodeToString(GraphConfig.serializer(), startGraph)) }
    val config = remember(configText) { saver.decodeFromString(WidgetConfig.serializer(), configText) }
    val graph = remember(graphText) { saver.decodeFromString(GraphConfig.serializer(), graphText) }
    val setConfig: (WidgetConfig) -> Unit = { configText = saver.encodeToString(WidgetConfig.serializer(), it) }
    val setGraph: (GraphConfig) -> Unit = { graphText = saver.encodeToString(GraphConfig.serializer(), it) }
    var cells by rememberSaveable { mutableStateOf(if (placedSize != null) null else naturalCells(kind)) }
    val previewSize = cells?.let { cellSize(it.first, it.second) } ?: placedSize ?: cellSize(4, 2)
    val canSave = when (kind) {
        WidgetKind.GRAPH -> graph.logins.isNotEmpty()
        WidgetKind.CI -> config.repos.isNotEmpty()
        WidgetKind.SEARCH -> config.query.isNotBlank()
        else -> true
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text(stringResource(R.string.widget_builder_title))
                        Text(
                            stringResource(kindName(kind)), style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                },
                navigationIcon = { IconButton(onClick = onCancel) { Icon(Icons.Default.Close, stringResource(R.string.cancel)) } },
            )
        },
        bottomBar = {
            Surface(tonalElevation = 2.dp) {
                Row(
                    Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 16.dp, vertical = 12.dp),
                    horizontalArrangement = Arrangement.End, verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (!canSave) {
                        Text(
                            stringResource(R.string.widget_builder_missing), Modifier.weight(1f).padding(end = 12.dp),
                            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Button(onClick = { onSave(config.normalized(), graph) }, enabled = canSave) {
                        Text(stringResource(if (isNew) R.string.widget_config_add else R.string.widget_config_save))
                    }
                }
            }
        },
    ) { padding ->
        BoxWithConstraints(Modifier.fillMaxSize().padding(padding).imePadding()) {
            val full = maxWidth
            val wide = full >= 600.dp
            val preview = @Composable { width: Dp ->
                PreviewPane(kind, config, graph, previewSize, width)
                SizeChips(cells, placedSize != null) { cells = it }
            }
            val options = @Composable {
                BuilderSections(kind, config, graph, setConfig, setGraph)
                Spacer(Modifier.height(24.dp))
            }
            if (wide) {
                Row(Modifier.fillMaxSize()) {
                    Column(Modifier.weight(1f).fillMaxHeight().verticalScroll(rememberScrollState())) { preview(full / 2) }
                    Column(Modifier.weight(1f).fillMaxHeight().verticalScroll(rememberScrollState())) { options() }
                }
            } else {
                Column(Modifier.fillMaxSize()) {
                    // preview stays put while options scroll under it
                    preview(full)
                    Column(Modifier.weight(1f).verticalScroll(rememberScrollState())) { options() }
                }
            }
        }
    }
}

// rendered by Glance exactly like on the home screen
@OptIn(ExperimentalGlanceRemoteViewsApi::class)
@Composable
private fun PreviewPane(kind: WidgetKind, config: WidgetConfig, graph: GraphConfig, size: DpSize, available: Dp) {
    val context = LocalContext.current
    val session by AppGraph.session.state.collectAsStateWithLifecycle()
    val snapshot by WidgetStore.snapshot.collectAsStateWithLifecycle()
    val maxHeight = 300.dp
    val shown = DpSize(min(size.width, available - 64.dp), min(size.height, maxHeight))
    var views by remember { mutableStateOf<RemoteViews?>(null) }
    LaunchedEffect(kind, config, graph, session, snapshot, shown) {
        val state = WidgetState(0, config.normalized(), graph, snapshot, session, interactive = false)
        val widget = Widgets.widget(kind) as TentakoWidget
        views = runCatching {
            GlanceRemoteViews().compose(context, shown) {
                WidgetTheme(state.config.style) { widget.Content(state) }
            }.remoteViews
        }.getOrNull()
    }
    val scheme = MaterialTheme.colorScheme
    Box(
        Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp).clip(RoundedCornerShape(32.dp))
            .background(Brush.linearGradient(listOf(scheme.primaryContainer, scheme.tertiaryContainer, scheme.secondaryContainer)))
            .padding(vertical = 24.dp),
        contentAlignment = Alignment.Center,
    ) {
        AndroidView(
            factory = { FrameLayout(it) },
            update = { frame ->
                frame.removeAllViews()
                views?.let { frame.addView(it.apply(frame.context, frame)) }
            },
            modifier = Modifier.size(shown),
        )
    }
}

@Composable
private fun SizeChips(selected: Pair<Int, Int>?, hasPlaced: Boolean, onSelect: (Pair<Int, Int>?) -> Unit) {
    Row(
        Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        if (hasPlaced) {
            FilterChip(selected = selected == null, onClick = { onSelect(null) }, label = { Text(stringResource(R.string.widget_builder_size_placed)) })
        }
        cellSizes.forEach { cell ->
            FilterChip(
                selected = selected == cell, onClick = { onSelect(cell) },
                label = { Text(stringResource(R.string.widget_builder_size, cell.first, cell.second)) },
            )
        }
    }
    Spacer(Modifier.width(4.dp))
}

internal fun kindName(kind: WidgetKind): Int = when (kind) {
    WidgetKind.GRAPH -> R.string.widget_graph_name
    WidgetKind.INBOX -> R.string.widget_inbox_name
    WidgetKind.BADGE -> R.string.widget_badge_name
    WidgetKind.REVIEWS -> R.string.widget_reviews_name
    WidgetKind.PULLS -> R.string.widget_pulls_name
    WidgetKind.CI -> R.string.widget_ci_name
    WidgetKind.SEARCH -> R.string.widget_search_name
    WidgetKind.ACTIONS -> R.string.widget_actions_name
}
