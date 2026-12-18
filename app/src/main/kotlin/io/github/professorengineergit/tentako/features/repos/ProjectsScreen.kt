package io.github.professorengineergit.tentako.features.repos

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import io.github.professorengineergit.tentako.R
import io.github.professorengineergit.tentako.core.ItemState
import io.github.professorengineergit.tentako.core.Loaded
import io.github.professorengineergit.tentako.data.AppGraph
import io.github.professorengineergit.tentako.ui.GroupCard
import io.github.professorengineergit.tentako.ui.LocalStateColors
import io.github.professorengineergit.tentako.ui.MainViewModel
import io.github.professorengineergit.tentako.ui.Route
import io.github.professorengineergit.tentako.ui.ScreenScaffold
import io.github.professorengineergit.tentako.ui.Snack
import io.github.professorengineergit.tentako.ui.Snacks
import io.github.professorengineergit.tentako.ui.TentakoIcons
import io.github.professorengineergit.tentako.ui.stateIcon
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

data class ProjectSummary(val id: String, val number: Int, val title: String, val description: String, val closed: Boolean, val url: String, val owner: String)

/** One card: an issue, a pull request or a draft. [repository] and [number] are empty for drafts. */
data class ProjectCard(val itemId: String, val title: String, val repository: String?, val number: Int?, val isPullRequest: Boolean, val state: ItemState, val optionId: String?)

data class ProjectColumn(val optionId: String?, val name: String)

data class ProjectBoard(val id: String, val title: String, val url: String, val fieldId: String?, val columns: List<ProjectColumn>, val cards: List<ProjectCard>)

object ProjectsSource {
    private val json = Json { ignoreUnknownKeys = true }
    private fun JsonElement?.o() = this as? JsonObject
    private fun JsonElement?.a() = (this as? JsonArray).orEmpty()
    private fun JsonElement?.s() = (this as? JsonPrimitive)?.takeIf { it.isString }?.content
    private fun JsonObject?.at(vararg path: String): JsonElement? = path.fold(this as JsonElement?) { e, k -> e.o()?.get(k) }

    private const val SUMMARY = "id number title shortDescription closed url owner { ... on User { login } ... on Organization { login } }"
    private const val LIST = "query { viewer { projectsV2(first: 50, orderBy: { field: UPDATED_AT, direction: DESC }) { nodes { $SUMMARY } } " +
        "organizations(first: 20) { nodes { projectsV2(first: 20, orderBy: { field: UPDATED_AT, direction: DESC }) { nodes { $SUMMARY } } } } } }"
    private const val CONTENT = "content { __typename ... on Issue { number title state stateReason repository { nameWithOwner } } " +
        "... on PullRequest { number title state isDraft repository { nameWithOwner } } ... on DraftIssue { title } }"
    private const val BOARD = "query(\$id: ID!) { node(id: \$id) { ... on ProjectV2 { id title url " +
        "field(name: \"Status\") { ... on ProjectV2SingleSelectField { id options { id name } } } " +
        "items(first: 100) { nodes { id fieldValueByName(name: \"Status\") { ... on ProjectV2ItemFieldSingleSelectValue { optionId } } $CONTENT } } } } }"

    fun parseList(body: String): List<ProjectSummary> {
        val viewer = json.parseToJsonElement(body).o().at("data", "viewer").o()
        val all = viewer.at("projectsV2", "nodes").a() + viewer.at("organizations", "nodes").a().flatMap { it.o().at("projectsV2", "nodes").a() }
        return all.mapNotNull { n ->
            val o = n.o() ?: return@mapNotNull null
            ProjectSummary(
                o["id"].s() ?: return@mapNotNull null, (o["number"] as? JsonPrimitive)?.content?.toIntOrNull() ?: 0,
                o["title"].s().orEmpty(), o["shortDescription"].s().orEmpty(), (o["closed"] as? JsonPrimitive)?.content == "true",
                o["url"].s().orEmpty(), o.at("owner", "login").s().orEmpty(),
            )
        }.distinctBy { it.id }
    }

    fun parseBoard(body: String): ProjectBoard? {
        val p = json.parseToJsonElement(body).o().at("data", "node").o() ?: return null
        val field = p["field"].o()
        val columns = field?.get("options").a().mapNotNull { o -> o.o()?.let { ProjectColumn(it["id"].s(), it["name"].s().orEmpty()) } }
        val cards = p.at("items", "nodes").a().mapNotNull { n ->
            val o = n.o() ?: return@mapNotNull null
            val c = o["content"].o()
            val type = c?.get("__typename").s()
            val state = when {
                type == "DraftIssue" || c == null -> ItemState.OPEN
                c["isDraft"].let { (it as? JsonPrimitive)?.content == "true" } && c["state"].s() == "OPEN" -> ItemState.DRAFT
                c["state"].s() == "MERGED" -> ItemState.MERGED
                c["state"].s() == "CLOSED" && c["stateReason"].s() == "NOT_PLANNED" -> ItemState.NOT_PLANNED
                c["state"].s() == "CLOSED" -> ItemState.CLOSED
                else -> ItemState.OPEN
            }
            ProjectCard(
                o["id"].s() ?: return@mapNotNull null, c?.get("title").s().orEmpty(),
                c.at("repository", "nameWithOwner").s(), (c?.get("number") as? JsonPrimitive)?.content?.toIntOrNull(),
                type == "PullRequest", state, o.at("fieldValueByName", "optionId").s(),
            )
        }
        return ProjectBoard(p["id"].s().orEmpty(), p["title"].s().orEmpty(), p["url"].s().orEmpty(), field?.get("id").s(), columns, cards)
    }

    suspend fun list(refresh: Boolean): Loaded<List<ProjectSummary>> {
        val now = System.currentTimeMillis()
        if (AppGraph.session.demo) return Loaded(listOf(ProjectSummary("demo-project", 1, "Roadmap", "What we build next", false, "https://github.com", "example")), now, null)
        val answer = AppGraph.api.query(LIST, key = "projects:list")
        return Loaded(parseList(answer.value), answer.fetchedAt, answer.stale)
    }

    suspend fun board(id: String, refresh: Boolean): Loaded<ProjectBoard?> {
        val now = System.currentTimeMillis()
        if (AppGraph.session.demo) {
            val cols = listOf(ProjectColumn("todo", "Todo"), ProjectColumn("doing", "In progress"), ProjectColumn("done", "Done"))
            val cards = listOf(
                ProjectCard("i1", "Render SVG images in markdown", "example/reef", 17, false, ItemState.OPEN, "doing"),
                ProjectCard("i2", "Offline banner", "example/reef", 61, true, ItemState.DRAFT, "doing"),
                ProjectCard("i3", "Cache decoded images", "example/reef", 19, false, ItemState.OPEN, "todo"),
                ProjectCard("i4", "Add SVG decoder", "example/ink", 44, true, ItemState.MERGED, "done"),
                ProjectCard("i5", "Write the release notes", null, null, false, ItemState.OPEN, null),
            )
            return Loaded(ProjectBoard(id, "Roadmap", "https://github.com", "f", cols, cards), now, null)
        }
        val answer = AppGraph.api.query(BOARD, buildJsonObject { put("id", id) }, "projects:board:$id")
        return Loaded(parseBoard(answer.value), answer.fetchedAt, answer.stale)
    }

    /** Moves a card to another status column. */
    suspend fun move(board: ProjectBoard, card: ProjectCard, optionId: String?) {
        if (AppGraph.session.demo || board.fieldId == null) return
        val query = if (optionId == null) {
            "mutation(\$p: ID!, \$i: ID!, \$f: ID!) { clearProjectV2ItemFieldValue(input: {projectId: \$p, itemId: \$i, fieldId: \$f}) { clientMutationId } }"
        } else {
            "mutation(\$p: ID!, \$i: ID!, \$f: ID!, \$o: String!) { updateProjectV2ItemFieldValue(input: {projectId: \$p, itemId: \$i, fieldId: \$f, value: {singleSelectOptionId: \$o}}) { clientMutationId } }"
        }
        val body = buildJsonObject {
            put("query", query)
            put("variables", buildJsonObject {
                put("p", board.id); put("i", card.itemId); put("f", board.fieldId)
                optionId?.let { put("o", it) }
            })
        }.toString()
        val answer = AppGraph.api.write("POST", "/graphql", body)
        if (answer.contains("\"errors\"")) throw java.io.IOException("GitHub refused")
    }
}

@Composable
fun ProjectsScreen(main: MainViewModel) {
    val model: LoadModel<List<ProjectSummary>> = viewModel(key = "repos:projects") { LoadModel { ProjectsSource.list(it) } }
    ScreenScaffold(stringResource(R.string.repos_projects), main) { padding ->
        Loadable(model, Modifier.padding(padding)) { projects ->
            LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(vertical = 8.dp)) {
                if (projects.isEmpty()) item { Text(stringResource(R.string.repos_projects_none), Modifier.padding(24.dp), color = MaterialTheme.colorScheme.onSurfaceVariant) }
                val open = projects.filter { !it.closed }
                items(open, key = { it.id }) { p ->
                    Listed(open.indexOf(p), open.size) {
                        Row(Modifier.fillMaxWidth().combinedClickable(onClick = { main.repos(listOf("project", p.id)) }).rowPadding(), verticalAlignment = Alignment.CenterVertically) {
                            Icon(io.github.professorengineergit.tentako.features.issues.IssueIcons.Project, null, Modifier.size(20.dp), tint = MaterialTheme.colorScheme.primary)
                            Spacer(Modifier.width(14.dp))
                            Column(Modifier.weight(1f)) {
                                Text(p.title, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text(listOf(p.owner, p.description).filter { it.isNotBlank() }.joinToString(" · "), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                        }
                    }
                }
            }
        }
    }
}

/**
 * A project as a board: one column per status, swiped sideways. Tap a card to open it; long
 * press to move it to another column.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun ProjectBoardScreen(id: String, main: MainViewModel) {
    val model: LoadModel<ProjectBoard?> = viewModel(key = "repos:project:$id") { LoadModel { ProjectsSource.board(id, it) } }
    val loadState by model.state.collectAsStateWithLifecycle()
    var moved by remember { mutableStateOf<Map<String, String?>>(emptyMap()) }
    val scope = rememberCoroutineScope()
    val haptics = LocalHapticFeedback.current
    val board = loadState.loaded?.value
    ScreenScaffold(
        board?.title ?: stringResource(R.string.repos_projects), main,
        actions = { board?.url?.takeIf { it.isNotEmpty() }?.let { url -> IconButton(onClick = { main.webLink = url }) { Icon(TentakoIcons.OpenInNew, stringResource(R.string.open_in_web)) } } },
    ) { padding ->
        Loadable(model, Modifier.padding(padding)) { b ->
            if (b == null) {
                Text(stringResource(R.string.repos_projects_none), Modifier.padding(24.dp))
                return@Loadable
            }
            val columns = b.columns + ProjectColumn(null, stringResource(R.string.repos_projects_no_status))
            LazyRow(Modifier.fillMaxSize(), contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                items(columns, key = { it.optionId ?: "none" }) { column ->
                    // Cards moved here wait for GitHub, so they show in their new column straight away.
                    val cards = b.cards.filter { (if (it.itemId in moved) moved[it.itemId] else it.optionId) == column.optionId }
                    Column(Modifier.width(290.dp).fillMaxHeight().background(MaterialTheme.colorScheme.surfaceContainerLow, RoundedCornerShape(22.dp)).padding(10.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(horizontal = 6.dp, vertical = 4.dp)) {
                            Text(column.name, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                            Text(cards.size.toString(), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        LazyColumn(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            items(cards, key = { it.itemId }) { card ->
                                var menu by remember { mutableStateOf(false) }
                                Box {
                                    Surface(
                                        color = MaterialTheme.colorScheme.surfaceContainerHigh, shape = RoundedCornerShape(14.dp),
                                        modifier = Modifier.fillMaxWidth().combinedClickable(
                                            onClick = { if (card.repository != null && card.number != null) main.navigate(Route.Thread(card.repository, card.number, card.title)) },
                                            onLongClick = { haptics.performHapticFeedback(HapticFeedbackType.LongPress); menu = true },
                                        ),
                                    ) {
                                        Row(Modifier.padding(12.dp)) {
                                            Icon(stateIcon(card.state, card.isPullRequest), null, Modifier.size(16.dp).padding(top = 2.dp), tint = LocalStateColors.current.of(card.state))
                                            Column(Modifier.padding(start = 8.dp)) {
                                                Text(card.title, style = MaterialTheme.typography.bodyMedium, maxLines = 3, overflow = TextOverflow.Ellipsis)
                                                Text(
                                                    if (card.repository != null) "${card.repository} #${card.number}" else stringResource(R.string.repos_projects_draft),
                                                    style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                )
                                            }
                                        }
                                    }
                                    DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                                        Text(stringResource(R.string.repos_projects_move), style = MaterialTheme.typography.labelMedium, modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp))
                                        columns.filter { it.optionId != column.optionId }.forEach { target ->
                                            DropdownMenuItem(text = { Text(target.name) }, onClick = {
                                                menu = false
                                                val before = moved
                                                moved = moved + (card.itemId to target.optionId)
                                                scope.launch {
                                                    try {
                                                        ProjectsSource.move(b, card, target.optionId)
                                                    } catch (e: CancellationException) {
                                                        throw e
                                                    } catch (_: Exception) {
                                                        moved = before
                                                        Snacks.show(Snack(R.string.repos_projects_move_failed))
                                                    }
                                                }
                                            })
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

