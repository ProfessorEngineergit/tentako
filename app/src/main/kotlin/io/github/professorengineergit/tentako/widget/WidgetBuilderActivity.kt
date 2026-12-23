package io.github.professorengineergit.tentako.widget

import io.github.professorengineergit.tentako.core.GitHubLinks
import io.github.professorengineergit.tentako.core.Hosts
import androidx.compose.material3.TextButton
import androidx.compose.material3.AlertDialog
import androidx.activity.compose.BackHandler
import android.appwidget.AppWidgetManager
import android.content.Intent
import android.os.Bundle
import android.widget.FrameLayout
import android.widget.RemoteViews
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.exclude
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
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
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.ui.unit.min
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.professorengineergit.tentako.R
import io.github.professorengineergit.tentako.data.AppGraph
import io.github.professorengineergit.tentako.ui.LocalSettings
import io.github.professorengineergit.tentako.ui.TentakoTheme
import kotlinx.coroutines.launch
import kotlinx.serialization.json.Json

// preview at the top is the real Glance widget, redrawn on every change
class WidgetBuilderActivity : ComponentActivity() {
    override fun attachBaseContext(newBase: android.content.Context) {
        super.attachBaseContext(io.github.professorengineergit.tentako.data.AppLanguage.wrap(newBase))
    }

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
private val cellSizes = listOf(1 to 1, 2 to 1, 2 to 2, 4 to 1, 4 to 2, 3 to 3, 4 to 3, 4 to 4)

internal fun cellSize(columns: Int, rows: Int) = DpSize((74 * columns - 14).dp, (90 * rows - 20).dp)

private fun naturalCells(kind: WidgetKind): Pair<Int, Int> = when (kind) {
    WidgetKind.BADGE -> 1 to 1
    WidgetKind.ACTIONS -> 4 to 1
    WidgetKind.GRAPH -> 4 to 2
    WidgetKind.REVIEWS -> 2 to 2
    else -> 4 to 3
}

internal fun naturalSize(kind: WidgetKind): DpSize = naturalCells(kind).let { cellSize(it.first, it.second) }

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
    // in the field for a repository or a person, not added yet
    var typed by rememberSaveable { mutableStateOf("") }
    var leaving by rememberSaveable { mutableStateOf(false) }
    val dirty = config != start || graph != startGraph || typed.isNotBlank()
    BackHandler(enabled = dirty) { leaving = true }
    var cells by rememberSaveable { mutableStateOf(if (placedSize != null) null else naturalCells(kind)) }
    val previewSize = cells?.let { cellSize(it.first, it.second) } ?: placedSize ?: cellSize(4, 2)
    val canSave = when (kind) {
        WidgetKind.GRAPH -> graph.logins.isNotEmpty()
        WidgetKind.CI -> config.repos.isNotEmpty() || typedRepository(typed, config.repos) != null
        WidgetKind.SEARCH -> config.query.isNotBlank()
        WidgetKind.ACTIONS -> config.actions.isNotEmpty() && !config.issueRepoWrong
        else -> true
    }
    if (leaving) AlertDialog(
        onDismissRequest = { leaving = false },
        title = { Text(stringResource(R.string.people_discard_title)) },
        text = { Text(stringResource(R.string.people_discard_text)) },
        confirmButton = { TextButton(onClick = onCancel) { Text(stringResource(R.string.people_discard)) } },
        dismissButton = { TextButton(onClick = { leaving = false }) { Text(stringResource(R.string.people_keep_editing)) } },
    )
    val insets = WindowInsets.systemBars.union(WindowInsets.displayCutout)

    Scaffold(
        contentWindowInsets = insets,
        topBar = {
            TopAppBar(
                windowInsets = insets.only(WindowInsetsSides.Horizontal + WindowInsetsSides.Top),
                title = {
                    Column {
                        // smaller rather than broken inside the word
                        Text(
                            stringResource(R.string.widget_builder_title), maxLines = 1,
                            autoSize = TextAutoSize.StepBased(minFontSize = 9.sp, maxFontSize = MaterialTheme.typography.titleLarge.fontSize, stepSize = 0.5.sp),
                        )
                        Text(
                            stringResource(kindName(kind)), style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                },
                navigationIcon = { IconButton(onClick = { if (dirty) leaving = true else onCancel() }) { Icon(Icons.Default.Close, stringResource(R.string.cancel)) } },
            )
        },
        bottomBar = {
            Surface(tonalElevation = 2.dp) {
                BoxWithConstraints(
                    Modifier.fillMaxWidth().windowInsetsPadding(insets.only(WindowInsetsSides.Horizontal + WindowInsetsSides.Bottom)).padding(horizontal = 16.dp, vertical = 12.dp),
                ) {
                    val hint = @Composable { modifier: Modifier ->
                        if (!canSave) Text(
                            stringResource(if (kind == WidgetKind.ACTIONS && config.actions.isNotEmpty()) R.string.widget_builder_repo_invalid else R.string.widget_builder_missing), modifier,
                            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    val button = @Composable {
                        Button(onClick = { 
                            // written but the plus forgotten still counts
                            val repos = if (kind == WidgetKind.CI) config.repos + listOfNotNull(typedRepository(typed, config.repos)) else config.repos
                            val logins = if (kind == WidgetKind.GRAPH) graph.logins + listOfNotNull(typedLogin(typed, graph.logins)) else graph.logins
                            onSave(config.copy(repos = repos).normalized(), graph.copy(logins = logins))
                        }, enabled = canSave) {
                            Text(stringResource(if (isNew) R.string.widget_config_add else R.string.widget_config_save))
                        }
                    }
                    // next to a button with large text the hint would get a column one letter wide
                    if (maxWidth / LocalDensity.current.fontScale < 280.dp) {
                        Column(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp), Alignment.End) {
                            hint(Modifier.fillMaxWidth())
                            button()
                        }
                    } else {
                        Row(Modifier.fillMaxWidth(), Arrangement.End, Alignment.CenterVertically) {
                            hint(Modifier.weight(1f).padding(end = 12.dp))
                            button()
                        }
                    }
                }
            }
        },
    ) { padding ->
        // the bottom bar already lies behind the keyboard, so its height isn't left free again
        BoxWithConstraints(Modifier.fillMaxSize().padding(padding).consumeWindowInsets(padding)) {
            val full = maxWidth
            val low = maxHeight < 560.dp
            val wide = full >= 600.dp || (low && full >= 480.dp)
            val typing = WindowInsets.ime.exclude(WindowInsets.navigationBars).getBottom(LocalDensity.current) > 0
            val preview = @Composable { width: Dp ->
                PreviewPane(kind, config, graph, previewSize, width)
                SizeChips(cells, placedSize != null) { cells = it }
            }
            val options = @Composable {
                BuilderSections(kind, config, graph, setConfig, setGraph, typed) { typed = it }
                Spacer(Modifier.height(24.dp))
            }
            if (wide) {
                Row(Modifier.fillMaxSize().imePadding()) {
                    Column(Modifier.weight(1f).fillMaxHeight().verticalScroll(rememberScrollState())) { preview(full / 2) }
                    Column(Modifier.weight(1f).fillMaxHeight().verticalScroll(rememberScrollState())) { options() }
                }
            } else {
                Column(Modifier.fillMaxSize().imePadding()) {
                    // preview stays put while options scroll under it. The keyboard needs its room
                    if (!low && !typing) preview(full)
                    Column(Modifier.weight(1f).verticalScroll(rememberScrollState())) {
                        if (low) preview(full)
                        options()
                    }
                }
            }
        }
    }
}

/** what the text in the field stands for, null if that is nothing new */
internal fun typedRepository(text: String, have: List<String>): String? =
    text.trim().removePrefix("${Hosts.web}/").trimEnd('/').takeIf { repo -> GitHubLinks.isRepository(repo) && have.none { it.equals(repo, ignoreCase = true) } }

internal fun typedLogin(text: String, have: List<String>): String? =
    text.trim().removePrefix("@").removePrefix("${Hosts.web}/").trimEnd('/').takeIf { login -> GitHubLinks.isLogin(login) && have.none { it.equals(login, ignoreCase = true) } }

// rendered by Glance exactly like on the home screen
@Composable
private fun PreviewPane(kind: WidgetKind, config: WidgetConfig, graph: GraphConfig, size: DpSize, available: Dp) {
    val context = LocalContext.current
    val session by AppGraph.session.state.collectAsStateWithLifecycle()
    val active by AppGraph.session.active.collectAsStateWithLifecycle()
    val snapshot by WidgetStore.snapshot.collectAsStateWithLifecycle()
    val palette = LocalSettings.current.palette
    val maxHeight = 300.dp
    val shown = DpSize(min(size.width, available - 64.dp), min(size.height, maxHeight))
    var views by remember { mutableStateOf<RemoteViews?>(null) }
    LaunchedEffect(kind, config, graph, session, active, snapshot, palette, shown) {
        val state = WidgetState(0, config.normalized(), graph, snapshot, session, interactive = false, owner = AppGraph.session.owner, whose = whoseData())
        views = drawWidget(context, kind, state, shown, palette)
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
    // starts where the selected one is
    val list = rememberLazyListState((cellSizes.indexOf(selected) + (if (hasPlaced) 1 else 0) - 2).coerceAtLeast(0))
    LazyRow(Modifier.fillMaxWidth(), list, PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        if (hasPlaced) item {
            FilterChip(selected = selected == null, onClick = { onSelect(null) }, label = { Text(stringResource(R.string.widget_builder_size_placed)) })
        }
        items(cellSizes) { cell ->
            FilterChip(
                selected = selected == cell, onClick = { onSelect(cell) },
                label = { Text(stringResource(R.string.widget_builder_size, cell.first, cell.second)) },
            )
        }
    }
    Spacer(Modifier.height(4.dp))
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

internal fun kindText(kind: WidgetKind): Int = when (kind) {
    WidgetKind.GRAPH -> R.string.widget_graph_picker
    WidgetKind.INBOX -> R.string.widget_inbox_picker
    WidgetKind.BADGE -> R.string.widget_badge_picker
    WidgetKind.REVIEWS -> R.string.widget_reviews_picker
    WidgetKind.PULLS -> R.string.widget_pulls_picker
    WidgetKind.CI -> R.string.widget_ci_picker
    WidgetKind.SEARCH -> R.string.widget_search_picker
    WidgetKind.ACTIONS -> R.string.widget_actions_picker
}
