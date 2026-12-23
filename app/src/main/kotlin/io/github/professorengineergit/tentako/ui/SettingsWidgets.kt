package io.github.professorengineergit.tentako.ui

import io.github.professorengineergit.tentako.widget.whoseData
import android.widget.RemoteViews
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import io.github.professorengineergit.tentako.R
import io.github.professorengineergit.tentako.data.AppGraph
import io.github.professorengineergit.tentako.widget.GraphConfig
import io.github.professorengineergit.tentako.widget.HomeScreen
import io.github.professorengineergit.tentako.widget.Placed
import io.github.professorengineergit.tentako.widget.WidgetConfig
import io.github.professorengineergit.tentako.widget.WidgetKind
import io.github.professorengineergit.tentako.widget.WidgetPicture
import io.github.professorengineergit.tentako.widget.WidgetState
import io.github.professorengineergit.tentako.widget.WidgetStore
import io.github.professorengineergit.tentako.widget.Widgets
import io.github.professorengineergit.tentako.widget.TentakoWidget
import io.github.professorengineergit.tentako.widget.drawWidget
import io.github.professorengineergit.tentako.widget.kindName
import io.github.professorengineergit.tentako.widget.kindText
import io.github.professorengineergit.tentako.widget.naturalSize
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

/** the widgets on the home screen, each a tap away from its builder, and all kinds to add */
@Composable
internal fun WidgetsPage() {
    val context = LocalContext.current
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    var placed by remember { mutableStateOf<List<Placed>?>(null) }
    // the ids from before we asked the launcher for a new one
    var before by rememberSaveable { mutableStateOf<IntArray?>(null) }
    LaunchedEffect(lifecycle) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            withContext(Dispatchers.IO) { WidgetStore.load(context) }
            placed = withContext(Dispatchers.Default) { HomeScreen.placed(context) }
            // the launcher needs a moment before the new one is known
            repeat(10) {
                val known = before ?: return@repeatOnLifecycle
                delay(400)
                val all = withContext(Dispatchers.Default) { HomeScreen.placed(context) }
                placed = all
                val new = all.firstOrNull { it.id !in known } ?: return@repeat
                before = null
                // some launchers have opened the builder already
                if (WidgetStore.settings.value[new.id] == null && WidgetStore.config(new.id) == null) HomeScreen.edit(context, new.id)
            }
            before = null
        }
    }
    val settings by WidgetStore.settings.collectAsStateWithLifecycle()
    val graphs by WidgetStore.configs.collectAsStateWithLifecycle()
    val here = placed ?: return
    SettingsGroup(title = stringResource(R.string.widgets_here)) {
        if (here.isEmpty()) row("widgets_none") { InfoRow(stringResource(R.string.widgets_none), stringResource(R.string.widgets_none_text)) }
        here.forEach { widget ->
            row("placed_${widget.id}") {
                val config = settings[widget.id] ?: WidgetConfig.defaultFor(widget.kind)
                val graph = graphs[widget.id] ?: GraphConfig()
                PlacedRow(widget, config, graph) { HomeScreen.edit(context, widget.id) }
            }
        }
    }
    val canAdd = remember { HomeScreen.canAdd(context) }
    SettingsGroup(title = stringResource(R.string.widgets_add)) {
        WidgetKind.entries.forEach { kind ->
            row("widget_${kind.name}") {
                val size = naturalSize(kind)
                val picture = picture(kind, size) { (Widgets.widget(kind) as TentakoWidget).previewState() }
                WidgetRow(
                    picture, size, stringResource(kindName(kind)), stringResource(kindText(kind)),
                    Icons.Default.Add.takeIf { canAdd }, stringResource(R.string.widget_config_add),
                    if (canAdd) ({ if (HomeScreen.add(context, kind, picture)) before = here.map { it.id }.toIntArray() }) else null,
                )
            }
        }
    }
    SettingsNote(stringResource(if (canAdd) R.string.widgets_add_note else R.string.widgets_add_by_hand))
}

/** with the real data it shows now */
@Composable
private fun PlacedRow(widget: Placed, config: WidgetConfig, graph: GraphConfig, onClick: () -> Unit) {
    val session by AppGraph.session.state.collectAsStateWithLifecycle()
    val snapshot by WidgetStore.snapshot.collectAsStateWithLifecycle()
    val size = widget.size ?: naturalSize(widget.kind)
    val picture = picture(widget.kind, size, config, graph, snapshot, session) {
        WidgetState(0, config, graph, snapshot, session, interactive = false, owner = AppGraph.session.owner, whose = whoseData())
    }
    val you = stringResource(R.string.widget_you)
    val about = config.style.title.ifBlank {
        when (widget.kind) {
            WidgetKind.GRAPH -> graph.logins.joinToString(", ") { it.ifEmpty { you } }
            WidgetKind.CI -> config.repos.joinToString(", ")
            WidgetKind.SEARCH -> config.query
            else -> ""
        }
    }
    WidgetRow(picture, size, stringResource(kindName(widget.kind)), about.ifBlank { stringResource(R.string.widgets_edit) }, Icons.Outlined.Edit, stringResource(R.string.widgets_edit), onClick)
}

@Composable
private fun picture(kind: WidgetKind, size: DpSize, vararg keys: Any?, state: () -> WidgetState): RemoteViews? {
    val context = LocalContext.current
    val palette = LocalSettings.current.palette
    val views by produceState<RemoteViews?>(null, kind, size, palette, *keys) {
        value = withContext(Dispatchers.Default) { drawWidget(context, kind, state(), size, palette) }
    }
    return views
}

/** shown as large as on the home screen where it fits */
@Composable
private fun WidgetRow(picture: RemoteViews?, size: DpSize, title: String, text: String, icon: ImageVector?, action: String, onClick: (() -> Unit)?) {
    val colors = MaterialTheme.colorScheme
    Column((if (onClick != null) Modifier.clickable(onClickLabel = action, onClick = onClick) else Modifier).fillMaxWidth().padding(16.dp), Arrangement.spacedBy(14.dp)) {
        BoxWithConstraints(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(Brush.linearGradient(listOf(colors.primaryContainer, colors.tertiaryContainer, colors.secondaryContainer))).padding(16.dp),
            contentAlignment = Alignment.Center,
        ) { WidgetPicture(picture, size, DpSize(maxWidth, 148.dp)) }
        Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(16.dp), Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.titleMedium)
                Text(text, style = MaterialTheme.typography.bodyMedium, color = colors.onSurfaceVariant, maxLines = 3, overflow = TextOverflow.Ellipsis)
            }
            if (icon != null) Icon(icon, null, Modifier.size(24.dp), tint = colors.primary)
        }
    }
}
