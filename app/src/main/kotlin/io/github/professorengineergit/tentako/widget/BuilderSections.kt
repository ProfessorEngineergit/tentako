package io.github.professorengineergit.tentako.widget

import io.github.professorengineergit.tentako.ui.oneLine
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.withContext
import kotlinx.coroutines.Dispatchers
import androidx.compose.runtime.produceState
import io.github.professorengineergit.tentako.features.repos.ReposSource
import io.github.professorengineergit.tentako.features.repos.ReposHistory
import io.github.professorengineergit.tentako.core.Hosts
import android.os.Build
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.professorengineergit.tentako.R
import io.github.professorengineergit.tentako.core.GitHubLinks
import io.github.professorengineergit.tentako.data.AppGraph
import io.github.professorengineergit.tentako.data.Session
import kotlin.math.roundToInt

/** only the ones the kind uses */
@Composable
internal fun BuilderSections(
    kind: WidgetKind,
    config: WidgetConfig,
    graph: GraphConfig,
    onConfig: (WidgetConfig) -> Unit,
    onGraph: (GraphConfig) -> Unit,
    /** in the field to add a repository or a person */
    typed: String,
    onTyped: (String) -> Unit,
) {
    val style = config.style
    fun setStyle(change: WidgetStyle) = onConfig(config.copy(style = change))

    when (kind) {
        WidgetKind.GRAPH -> GraphSections(graph, onGraph, typed, onTyped)
        WidgetKind.INBOX, WidgetKind.BADGE -> Card(R.string.widget_builder_content) {
            if (kind == WidgetKind.INBOX) {
                SwitchLine(R.string.widget_builder_unread_only, config.unreadOnly) { onConfig(config.copy(unreadOnly = it)) }
            }
            Caption(R.string.widget_builder_filters)
            Chips(InboxFilter.entries, { it in config.filters }, { filterName(it) }) { f ->
                onConfig(config.copy(filters = if (f in config.filters) config.filters - f else config.filters + f))
            }
            Note(R.string.widget_builder_filters_note)
        }
        WidgetKind.PULLS -> Card(R.string.widget_builder_content) {
            Choice(PullsScope.entries, config.pulls, { stringResource(pullsTitle(it)) }) { onConfig(config.copy(pulls = it)) }
        }
        WidgetKind.SEARCH -> Card(R.string.widget_builder_content) { SearchOptions(config, onConfig) }
        WidgetKind.CI -> Card(R.string.widget_builder_repos) {
            RepoList(config.repos, WidgetConfig.MAX_REPOS, typed, onTyped) { onConfig(config.copy(repos = it)) }
        }
        WidgetKind.ACTIONS -> Card(R.string.widget_builder_actions) {
            Chips(QuickAction.entries, { it in config.actions }, { actionName(LocalContext.current, it) }) { a ->
                onConfig(config.copy(actions = if (a in config.actions) config.actions - a else config.actions + a))
            }
            Note(R.string.widget_builder_actions_note)
            if (QuickAction.NEW_ISSUE in config.actions) {
                RepoField(R.string.widget_builder_issue_repo, config.issueRepo) { onConfig(config.copy(issueRepo = it)) }
            }
        }
        WidgetKind.REVIEWS -> Unit
    }

    if (kind.isList || kind == WidgetKind.REVIEWS) {
        Card(R.string.widget_builder_rows) {
            val rowsLabel = if (config.rows == 0) stringResource(R.string.widget_builder_rows_auto) else config.rows.toString()
            SliderLine(stringResource(R.string.widget_builder_rows_count), rowsLabel, config.rows.toFloat(), 0f..WidgetConfig.MAX_ROWS.toFloat(), WidgetConfig.MAX_ROWS - 1) {
                onConfig(config.copy(rows = it.roundToInt()))
            }
            Caption(R.string.widget_builder_fields)
            Chips(fieldsFor(kind), { it in config.fields }, { fieldName(it) }) { f ->
                onConfig(config.copy(fields = if (f in config.fields) config.fields - f else config.fields + f))
            }
        }
    }

    Card(R.string.widget_builder_text) {
        Caption(R.string.widget_builder_text_size)
        Chips(WidgetStyle.SIZES, { kotlin.math.abs(it - style.textScale) < 0.01f }, { sizeName(it) }) { setStyle(style.copy(textScale = it)) }
        SliderLine(
            stringResource(R.string.widget_builder_text_scale), "${(style.textScale * 100).roundToInt()} %",
            style.textScale, WidgetStyle.MIN_SCALE..WidgetStyle.MAX_SCALE, 11,
        ) { setStyle(style.copy(textScale = (it * 20).roundToInt() / 20f)) }
        if (kind != WidgetKind.BADGE) {
            Caption(R.string.widget_builder_density)
            Choice(Density.entries, style.density, { densityName(it) }) { setStyle(style.copy(density = it)) }
        }
    }

    Card(R.string.widget_builder_look) {
        Caption(R.string.widget_builder_theme)
        Choice(ThemeMode.entries, style.theme, { themeName(it) }) { setStyle(style.copy(theme = it)) }
        Caption(R.string.widget_builder_accent)
        AccentRow(style.accent) { setStyle(style.copy(accent = it)) }
        Caption(R.string.widget_builder_background)
        Chips(Backdrop.entries, { it == style.backdrop }, { backdropName(it) }) { setStyle(style.copy(backdrop = it)) }
        if (style.backdrop != Backdrop.TRANSPARENT) {
            SliderLine(stringResource(R.string.widget_builder_opacity), "${style.opacity} %", style.opacity.toFloat(), 0f..100f, 19) {
                setStyle(style.copy(opacity = (it / 5).roundToInt() * 5))
            }
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            SwitchLine(R.string.widget_builder_corners_system, style.corners == WidgetStyle.SYSTEM_CORNERS) {
                setStyle(style.copy(corners = if (it) WidgetStyle.SYSTEM_CORNERS else 24))
            }
            if (style.corners != WidgetStyle.SYSTEM_CORNERS) {
                SliderLine(stringResource(R.string.widget_builder_corners), "${style.corners} dp", style.corners.toFloat(), 0f..WidgetStyle.MAX_CORNERS.toFloat(), 8) {
                    setStyle(style.copy(corners = (it / 4).roundToInt() * 4))
                }
            }
        }
    }

    if (kind != WidgetKind.BADGE) {
        Card(R.string.widget_builder_header) {
            SwitchLine(R.string.widget_builder_show_header, style.showHeader) { setStyle(style.copy(showHeader = it)) }
            if (style.showHeader && kind != WidgetKind.GRAPH) {
                OutlinedTextField(
                    value = style.title,
                    onValueChange = { setStyle(style.copy(title = it.oneLine().take(WidgetStyle.MAX_TITLE))) },
                    label = { Text(stringResource(R.string.widget_builder_title_text)) },
                    placeholder = { Text(stringResource(R.string.widget_builder_title_hint)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
                )
            }
            if (kind != WidgetKind.ACTIONS) {
                SwitchLine(R.string.widget_builder_show_refresh, config.showRefresh) { onConfig(config.copy(showRefresh = it)) }
            }
            if (kind == WidgetKind.INBOX) {
                SwitchLine(R.string.widget_builder_show_mark_all, config.showMarkAll) { onConfig(config.copy(showMarkAll = it)) }
                Note(R.string.widget_builder_mark_all_note)
            }
        }
    }

    Card(R.string.widget_builder_taps) {
        if (kind != WidgetKind.BADGE) {
            Caption(R.string.widget_builder_tap_header)
            Chips(tapsFor(kind), { it == config.headerTap || (it == Tap.DEFAULT && config.headerTap !in tapsFor(kind)) }, { tapName(it, kind) }) { onConfig(config.copy(headerTap = it)) }
        }
        if (kind != WidgetKind.ACTIONS) {
            Caption(if (kind == WidgetKind.BADGE) R.string.widget_builder_tap_badge else R.string.widget_builder_tap_body)
            Chips(tapsFor(kind), { it == config.bodyTap || (it == Tap.DEFAULT && config.bodyTap !in tapsFor(kind)) }, { tapName(it, kind) }) { onConfig(config.copy(bodyTap = it)) }
        }
        Note(R.string.widget_builder_taps_note)
    }

    if (kind != WidgetKind.ACTIONS) {
        Card(R.string.widget_builder_refresh) {
            Chips(WidgetConfig.REFRESH_CHOICES, { it == config.refreshMinutes }, { refreshName(it) }) { onConfig(config.copy(refreshMinutes = it)) }
            Note(if (kind == WidgetKind.GRAPH) R.string.widget_builder_refresh_graph else R.string.widget_builder_refresh_note)
        }
    }
}

@Composable
private fun Card(title: Int, content: @Composable ColumnScope.() -> Unit) {
    Surface(
        Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp),
        shape = RoundedCornerShape(28.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
    ) {
        Column(Modifier.padding(vertical = 14.dp)) {
            Text(
                stringResource(title), Modifier.padding(horizontal = 20.dp, vertical = 4.dp),
                style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary,
            )
            content()
        }
    }
}

@Composable
private fun Caption(text: Int) {
    Text(
        stringResource(text), Modifier.padding(start = 20.dp, end = 20.dp, top = 12.dp, bottom = 4.dp),
        style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}

@Composable
private fun Note(text: Int) {
    Text(
        stringResource(text), Modifier.padding(horizontal = 20.dp, vertical = 6.dp),
        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}

@Composable
private fun SwitchLine(title: Int, checked: Boolean, onChange: (Boolean) -> Unit) {
    ListItem(
        headlineContent = { Text(stringResource(title)) },
        trailingContent = { Switch(checked, null) },
        colors = ListItemDefaults.colors(containerColor = Color.Transparent),
        modifier = Modifier.toggleable(checked, role = Role.Switch, onValueChange = onChange).padding(horizontal = 4.dp),
    )
}

@Composable
private fun SliderLine(title: String, value: String, current: Float, range: ClosedFloatingPointRange<Float>, steps: Int, onChange: (Float) -> Unit) {
    Column(Modifier.padding(horizontal = 20.dp, vertical = 4.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(title, Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
            Text(value, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
        }
        Slider(value = current.coerceIn(range), onValueChange = onChange, valueRange = range, steps = steps)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun <T> Chips(items: List<T>, selected: (T) -> Boolean, label: @Composable (T) -> String, onClick: (T) -> Unit) {
    FlowRow(Modifier.fillMaxWidth().padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        items.forEach { item ->
            val on = selected(item)
            FilterChip(
                selected = on, onClick = { onClick(item) }, label = { Text(label(item)) },
                leadingIcon = if (on) {
                    { Icon(Icons.Default.Check, null, Modifier.size(FilterChipDefaults.IconSize)) }
                } else null,
                // a pill on one line. A real circle would cut into the text of a chip with three
                shape = RoundedCornerShape(20.dp),
            )
        }
    }
}

/** the room the longest of [names] needs on one line */
@Composable
private fun widestOf(names: List<String>, style: TextStyle): Dp {
    val measurer = rememberTextMeasurer()
    return with(LocalDensity.current) { names.maxOf { measurer.measure(it, style, maxLines = 1).size.width }.toDp() }
}

/** a field with its button beside it, or below where large text needs the whole width */
@Composable
internal fun FieldWithButton(field: @Composable (Modifier) -> Unit, button: @Composable () -> Unit) {
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        if (maxWidth / LocalDensity.current.fontScale < 200.dp) {
            Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.End) {
                field(Modifier.fillMaxWidth())
                button()
            }
        } else {
            Row(verticalAlignment = Alignment.CenterVertically) {
                field(Modifier.weight(1f))
                Spacer(Modifier.width(8.dp))
                button()
            }
        }
    }
}

@Composable
private fun <T> Choice(items: List<T>, selected: T, label: @Composable (T) -> String, onSelect: (T) -> Unit) {
    val names = items.map { label(it) }
    val widest = widestOf(names, MaterialTheme.typography.labelLarge)
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        // segments cut what doesn't fit, chips wrap
        if ((maxWidth - 32.dp) / items.size >= widest + 50.dp) Segments(items, selected, label, onSelect)
        else Chips(items, { it == selected }, label, onSelect)
    }
}

@Composable
private fun <T> Segments(items: List<T>, selected: T, label: @Composable (T) -> String, onSelect: (T) -> Unit) {
    SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp)) {
        items.forEachIndexed { index, item ->
            SegmentedButton(
                selected = item == selected, onClick = { onSelect(item) },
                shape = SegmentedButtonDefaults.itemShape(index, items.size),
            ) { Text(label(item), maxLines = 1) }
        }
    }
}

/** the wallpaper dot shows the system accent */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun AccentRow(selected: Accent, onSelect: (Accent) -> Unit) {
    val context = LocalContext.current
    val dark = isSystemInDarkTheme()
    FlowRow(Modifier.fillMaxWidth().selectableGroup().padding(horizontal = 12.dp)) {
        Accent.entries.forEach { accent ->
            val color = when (accent) {
                Accent.WALLPAPER -> if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    if (dark) dynamicDarkColorScheme(context).primary else dynamicLightColorScheme(context).primary
                } else MaterialTheme.colorScheme.primary
                Accent.MONO -> MaterialTheme.colorScheme.onSurface
                else -> WidgetColors.accentColors(accent)!!.let { if (dark) it.second else it.first }
            }
            val name = accentName(accent)
            val on = accent == selected
            Box(
                Modifier.selectable(on, role = Role.RadioButton) { onSelect(accent) }.semantics { contentDescription = name }
                    .size(48.dp).padding(4.dp).clip(CircleShape)
                    .border(if (on) BorderStroke(3.dp, MaterialTheme.colorScheme.onSurface) else BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant), CircleShape)
                    .padding(if (on) 5.dp else 0.dp).clip(CircleShape).background(color),
                contentAlignment = Alignment.Center,
            ) {
                if (on) Icon(Icons.Default.Check, null, Modifier.size(16.dp), tint = readableOn(color, dark = Color.Black))
            }
        }
    }
}

@Composable
private fun SearchOptions(config: WidgetConfig, onConfig: (WidgetConfig) -> Unit) {
    Choice(SearchType.entries, config.searchType, {
        stringResource(if (it == SearchType.ISSUES) R.string.widget_builder_search_issues else R.string.widget_builder_search_repos)
    }) { onConfig(config.copy(searchType = it)) }
    OutlinedTextField(
        value = config.query,
        onValueChange = { onConfig(config.copy(query = it.oneLine().take(WidgetConfig.MAX_QUERY))) },
        label = { Text(stringResource(R.string.widget_builder_query)) },
        singleLine = true,
        keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.None, autoCorrectEnabled = false, imeAction = ImeAction.Done),
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
    )
    Caption(R.string.widget_builder_examples)
    val examples = if (config.searchType == SearchType.ISSUES) {
        listOf("is:open is:issue involves:@me", "is:open is:issue assignee:@me", "is:open is:pr author:@me", "is:open label:\"good first issue\" language:kotlin")
    } else {
        listOf("user:@me", "stars:>1000 language:kotlin", "topic:android pushed:>2026-01-01")
    }
    Chips(examples, { it == config.query }, { it }) { onConfig(config.copy(query = it)) }
    Note(R.string.widget_builder_query_note)
}

@Composable
private fun RepoList(repos: List<String>, max: Int, text: String, onText: (String) -> Unit, onChange: (List<String>) -> Unit) {
    repos.forEach { repo ->
        ListItem(
            headlineContent = { Text(repo) },
            trailingContent = {
                IconButton(onClick = { onChange(repos - repo) }) {
                    Icon(Icons.Default.Close, stringResource(R.string.widget_config_remove, repo))
                }
            },
            colors = ListItemDefaults.colors(containerColor = Color.Transparent),
        )
    }
    if (repos.size < max) {
        val repo = text.trim().removePrefix("${Hosts.web}/").trimEnd('/')
        val valid = GitHubLinks.isRepository(repo)
        val duplicate = repos.any { it.equals(repo, ignoreCase = true) }
        fun add() {
            if (valid && !duplicate) {
                onChange(repos + repo)
                onText("")
            }
        }
        Box(Modifier.padding(horizontal = 16.dp)) {
            FieldWithButton({ modifier -> OutlinedTextField(
                value = text, onValueChange = { onText(it.oneLine()) },
                label = { Text(stringResource(R.string.widget_builder_add_repo)) },
                placeholder = { Text("octocat/hello-world") },
                singleLine = true,
                isError = repo.isNotEmpty() && (!valid || duplicate),
                supportingText = when {
                    repo.isEmpty() -> null
                    !valid -> { { Text(stringResource(R.string.widget_builder_repo_invalid)) } }
                    duplicate -> { { Text(stringResource(R.string.widget_config_duplicate)) } }
                    else -> null
                },
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.None, autoCorrectEnabled = false, imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(onDone = { add() }),
                modifier = modifier,
            ) }) {
                IconButton(onClick = ::add, enabled = valid && !duplicate) { Icon(Icons.Default.Add, stringResource(R.string.widget_builder_add_repo)) }
            }
        }
        RepoChips(repos, repo) {
            onChange(repos + it)
            onText("")
        }
    }
}

/** pinned, recent and own repositories, narrowed down by what is written */
@Composable
private fun RepoChips(without: List<String>, typed: String, onPick: (String) -> Unit) {
    val session by AppGraph.session.state.collectAsStateWithLifecycle()
    val history by ReposHistory.state.collectAsStateWithLifecycle()
    val mine by produceState(emptyList<String>(), session) {
        value = if (session != Session.Kind.ACCOUNT) emptyList() else try {
            withContext(Dispatchers.IO) { ReposSource.myRepos(false) }.value.map { it.fullName }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            emptyList()
        }
    }
    val known = if (session == Session.Kind.DEMO) WidgetDemo.repos else history.pinned + history.visited.map { it.fullName } + mine
    val offered = suggestedRepos(known, without, typed)
    if (offered.isNotEmpty()) Chips(offered, { false }, { it }, onPick)
}

/** in the order given, one hit each */
internal fun suggestedRepos(known: List<String>, without: List<String>, typed: String): List<String> =
    known.distinctBy { it.lowercase() }.filter { repo -> without.none { it.equals(repo, ignoreCase = true) } && repo.contains(typed, ignoreCase = true) && !repo.equals(typed, ignoreCase = true) }.take(8)

@Composable
private fun RepoField(label: Int, value: String, onChange: (String) -> Unit) {
    var text by rememberSaveable { mutableStateOf(value) }
    val valid = text.isBlank() || GitHubLinks.isRepository(text.trim())
    OutlinedTextField(
        value = text,
        onValueChange = {
            text = it.oneLine()
            onChange(it.oneLine().trim())
        },
        label = { Text(stringResource(label)) },
        placeholder = { Text("octocat/hello-world") },
        singleLine = true,
        isError = !valid,
        supportingText = { Text(stringResource(if (valid) R.string.widget_builder_issue_repo_note else R.string.widget_builder_repo_invalid)) },
        keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.None, autoCorrectEnabled = false),
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
    )
    RepoChips(emptyList(), text.trim()) {
        text = it
        onChange(it)
    }
}

@Composable
private fun GraphSections(graph: GraphConfig, onGraph: (GraphConfig) -> Unit, typed: String, onTyped: (String) -> Unit) {
    val context = LocalContext.current
    val kind by AppGraph.session.state.collectAsStateWithLifecycle()
    val entries = remember(kind) { mutableStateMapOf<String, CalendarEntry>() }
    LaunchedEffect(graph.logins, kind) {
        graph.logins.filter { it !in entries }.forEach { login -> entries[login] = WidgetSync.calendar(context, login) }
    }
    Card(R.string.widget_config_people) {
        if (kind == Session.Kind.SIGNED_OUT || kind == Session.Kind.GUEST) Note(R.string.widget_config_signed_out)
        graph.logins.forEach { login ->
            LoginRow(login, entries[login], canRemove = graph.logins.size > 1, onRemove = { onGraph(graph.copy(logins = graph.logins - login)) })
        }
        if (graph.logins.size < GraphConfig.MAX_LOGINS) AddLogin(graph.logins, typed, onTyped, onAdd = { onGraph(graph.copy(logins = graph.logins + it)) })
    }
    Card(R.string.widget_config_period) {
        Choice(GraphConfig.PERIODS, graph.weeks, {
            if (it >= 52) stringResource(R.string.widget_period_year) else pluralStringResource(R.plurals.widget_period_weeks, it, it)
        }) { onGraph(graph.copy(weeks = it)) }
        Note(R.string.widget_config_period_note)
    }
    Card(R.string.widget_config_colors) {
        val widest = widestOf(GraphColors.entries.map { colorName(it) }, MaterialTheme.typography.labelMedium)
        BoxWithConstraints(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp)) {
            val choice = @Composable { option: GraphColors, modifier: Modifier ->
                ColorChoice(option, selected = graph.colors == option, onClick = { onGraph(graph.copy(colors = option)) }, modifier)
            }
            // side by side only while the names stay whole
            if ((maxWidth - 16.dp) / GraphColors.entries.size >= widest + 26.dp) {
                Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp)) {
                    GraphColors.entries.forEach { choice(it, Modifier.weight(1f)) }
                }
            } else {
                Column(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp)) { GraphColors.entries.forEach { choice(it, Modifier.fillMaxWidth()) } }
            }
        }
        Spacer(Modifier.height(4.dp))
    }
    Card(R.string.widget_config_show) {
        SwitchLine(R.string.widget_config_show_total, graph.showTotal) { onGraph(graph.copy(showTotal = it)) }
        SwitchLine(R.string.widget_config_show_login, graph.showLogin) { onGraph(graph.copy(showLogin = it)) }
    }
}

private fun fieldsFor(kind: WidgetKind): List<Field> = when (kind) {
    WidgetKind.INBOX -> listOf(Field.REPO, Field.NUMBER, Field.TIME, Field.REASON)
    WidgetKind.CI -> listOf(Field.AUTHOR, Field.TIME, Field.STATE)
    else -> listOf(Field.REPO, Field.NUMBER, Field.AUTHOR, Field.TIME, Field.LABELS, Field.STATE)
}

@Composable
private fun fieldName(field: Field) = stringResource(
    when (field) {
        Field.REPO -> R.string.widget_field_repo
        Field.NUMBER -> R.string.widget_field_number
        Field.AUTHOR -> R.string.widget_field_author
        Field.TIME -> R.string.widget_field_time
        Field.LABELS -> R.string.widget_field_labels
        Field.REASON -> R.string.widget_field_reason
        Field.STATE -> R.string.widget_field_state
    },
)

@Composable
private fun filterName(filter: InboxFilter) = stringResource(
    when (filter) {
        InboxFilter.REVIEW -> R.string.widget_filter_reviews
        InboxFilter.MENTION -> R.string.widget_filter_mentions
        InboxFilter.ASSIGN -> R.string.widget_filter_assigned
        InboxFilter.OWN -> R.string.widget_filter_own
    },
)

@Composable
private fun sizeName(scale: Float) = stringResource(
    when (WidgetStyle.SIZES.indexOf(scale)) {
        0 -> R.string.widget_size_small
        1 -> R.string.widget_size_medium
        else -> R.string.widget_size_large
    },
)

@Composable
private fun densityName(density: Density) = stringResource(
    when (density) {
        Density.COMPACT -> R.string.widget_density_compact
        Density.COMFORTABLE -> R.string.widget_density_comfortable
        Density.SPACIOUS -> R.string.widget_density_spacious
    },
)

@Composable
private fun themeName(theme: ThemeMode) = stringResource(
    when (theme) {
        ThemeMode.SYSTEM -> R.string.widget_theme_system
        ThemeMode.LIGHT -> R.string.widget_theme_light
        ThemeMode.DARK -> R.string.widget_theme_dark
    },
)

@Composable
private fun backdropName(backdrop: Backdrop) = stringResource(
    when (backdrop) {
        Backdrop.SURFACE -> R.string.widget_backdrop_surface
        Backdrop.TONAL -> R.string.widget_backdrop_tonal
        Backdrop.ACCENT -> R.string.widget_backdrop_accent
        Backdrop.TRANSPARENT -> R.string.widget_backdrop_transparent
    },
)

@Composable
private fun accentName(accent: Accent) = stringResource(
    when (accent) {
        Accent.WALLPAPER -> R.string.widget_accent_wallpaper
        Accent.GITHUB -> R.string.widget_accent_github
        Accent.GREEN -> R.string.widget_accent_green
        Accent.PURPLE -> R.string.widget_accent_purple
        Accent.ORANGE -> R.string.widget_accent_orange
        Accent.PINK -> R.string.widget_accent_pink
        Accent.MONO -> R.string.widget_accent_mono
    },
)

/** quick actions open the app anyway, no need to offer that twice */
private fun tapsFor(kind: WidgetKind) = if (kind == WidgetKind.ACTIONS) Tap.entries - Tap.APP else Tap.entries

@Composable
private fun tapName(tap: Tap, kind: WidgetKind) = stringResource(
    when (tap) {
        Tap.DEFAULT -> when (kind) {
            WidgetKind.INBOX, WidgetKind.BADGE -> R.string.widget_tap_inbox
            WidgetKind.GRAPH -> R.string.widget_tap_profile
            WidgetKind.CI -> R.string.widget_tap_actions
            WidgetKind.ACTIONS -> R.string.widget_tap_app
            else -> R.string.widget_tap_search
        }
        Tap.APP -> R.string.widget_tap_app
        Tap.REFRESH -> R.string.widget_tap_refresh
        Tap.CONFIGURE -> R.string.widget_tap_configure
        Tap.NOTHING -> R.string.widget_tap_nothing
    },
)

@Composable
private fun refreshName(minutes: Int): String =
    if (minutes < 60) pluralStringResource(R.plurals.widget_minutes, minutes, minutes)
    else pluralStringResource(R.plurals.widget_hours, minutes / 60, minutes / 60)
