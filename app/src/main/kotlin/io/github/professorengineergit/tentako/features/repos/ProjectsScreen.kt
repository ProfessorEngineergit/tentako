package io.github.professorengineergit.tentako.features.repos

import androidx.compose.foundation.lazy.rememberLazyListState
import io.github.professorengineergit.tentako.ui.LocalCoveredEnd
import io.github.professorengineergit.tentako.ui.ToTop
import io.github.professorengineergit.tentako.ui.listEnd
import io.github.professorengineergit.tentako.ui.underBars
import io.github.professorengineergit.tentako.ui.Problem
import io.github.professorengineergit.tentako.core.GitHubException
import androidx.compose.material3.TextButton
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.clickable
import io.github.professorengineergit.tentako.core.Hosts
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import io.github.professorengineergit.tentako.ui.TentakoLoader
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import io.github.professorengineergit.tentako.R
import io.github.professorengineergit.tentako.core.Loaded
import io.github.professorengineergit.tentako.data.AppGraph
import io.github.professorengineergit.tentako.ui.MainViewModel
import io.github.professorengineergit.tentako.ui.ScreenScaffold
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

data class ProjectSummary(val id: String, val number: Int, val title: String, val description: String, val closed: Boolean, val url: String, val owner: String)

/** [missing]: organizations that refused, [unnamed] more did not even say their name */
data class ProjectList(val projects: List<ProjectSummary>, val missing: List<String> = emptyList(), val unnamed: Int = 0, val block: OrgBlock? = null)

object ProjectsSource {
    private val json = Json { ignoreUnknownKeys = true }
    private fun JsonElement?.o() = this as? JsonObject
    private fun JsonElement?.a() = (this as? JsonArray).orEmpty()
    private fun JsonElement?.s() = (this as? JsonPrimitive)?.takeIf { it.isString }?.content
    private fun JsonObject?.at(vararg path: String): JsonElement? = path.fold(this as JsonElement?) { e, k -> e.o()?.get(k) }

    private const val SUMMARY = "id number title shortDescription closed url owner { ... on User { login } ... on Organization { login } }"
    private const val LIST = "query { viewer { projectsV2(first: 50, orderBy: { field: UPDATED_AT, direction: DESC }) { nodes { $SUMMARY } } " +
        "organizations(first: 50) { nodes { login projectsV2(first: 20, orderBy: { field: UPDATED_AT, direction: DESC }) { nodes { $SUMMARY } } } } } }"
    fun parseList(body: String): List<ProjectSummary> {
        val viewer = json.parseToJsonElement(body).o().at("data", "viewer").o()
        val all = viewer.at("projectsV2", "nodes").a() + viewer.at("organizations", "nodes").a().flatMap { it.o().at("projectsV2", "nodes").a() }
        return summaries(all)
    }

    private fun summaries(all: List<JsonElement>): List<ProjectSummary> =
        all.mapNotNull { n ->
            val o = n.o() ?: return@mapNotNull null
            ProjectSummary(
                o["id"].s() ?: return@mapNotNull null, (o["number"] as? JsonPrimitive)?.content?.toIntOrNull() ?: 0,
                o["title"].s().orEmpty(), o["shortDescription"].s().orEmpty(), (o["closed"] as? JsonPrimitive)?.content == "true",
                o["url"].s().orEmpty(), o.at("owner", "login").s().orEmpty(),
            )
        }.distinctBy { it.id }

    /** what [parseList] found and which organizations are left out */
    fun parseProjects(body: String): ProjectList {
        val root = json.parseToJsonElement(body).o()
        val orgs = root.at("data", "viewer", "organizations", "nodes").a()
        val messages = root?.get("errors").a().mapNotNull { it.o()?.get("message").s() }
        val refused = orgs.filter { it.o()?.get("projectsV2").o() == null }
        val named = refused.mapNotNull { it.o()?.get("login").s() }
        val blocks = messages.mapNotNull { OrgBlock.of(it) }
        val missing = (named + blocks.mapNotNull { it.name }).distinctBy { it.lowercase() }
        return ProjectList(parseList(body), missing, (refused.size - missing.size).coerceAtLeast(0), blocks.firstOrNull())
    }

    private fun errors(body: String): List<String> = json.parseToJsonElement(body).o()?.get("errors").a().mapNotNull { it.o()?.get("message").s() }

    suspend fun list(): Loaded<ProjectList> {
        val now = System.currentTimeMillis()
        if (AppGraph.session.demo) return Loaded(ProjectList(listOf(ProjectSummary("demo-project", 1, "Roadmap", "What we build next", false, Hosts.web, "example"))), now, null)
        // one refusing organization must not hide the others
        val answer = AppGraph.api.query(LIST, key = "projects:list", partial = true)
        val own = json.parseToJsonElement(answer.value).o().at("data", "viewer", "projectsV2").o()
        if (own == null) throw GitHubException(422, errors(answer.value).firstOrNull().orEmpty())
        return Loaded(parseProjects(answer.value), answer.fetchedAt, answer.stale)
    }

    /** the ones of a repository, an organization or somebody else */
    suspend fun of(owner: String, org: Boolean): Loaded<ProjectList> {
        if (AppGraph.session.demo) return list()
        val repo = '/' in owner
        val from = if (repo) "repository(owner: \$o, name: \$n)" else if (org) "organization(login: \$o)" else "user(login: \$o)"
        val answer = AppGraph.api.query(
            "query(\$o: String!${if (repo) ", \$n: String!" else ""}) { at: $from { projectsV2(first: 50, orderBy: { field: UPDATED_AT, direction: DESC }) { nodes { $SUMMARY } } } }",
            buildJsonObject { put("o", owner.substringBefore('/')); if (repo) put("n", owner.substringAfter('/')) }, "projects:of:$org:$owner",
        )
        return Loaded(ProjectList(parseOf(answer.value)), answer.fetchedAt, answer.stale)
    }

    fun parseOf(body: String): List<ProjectSummary> = summaries(json.parseToJsonElement(body).o().at("data", "at", "projectsV2", "nodes").a())

    // project link -> node id
    suspend fun resolve(owner: String, number: Int, org: Boolean): String? {
        if (AppGraph.session.demo) return "demo-project"
        val kind = if (org) "organization" else "user"
        val answer = AppGraph.api.query(
            "query(\$o: String!, \$n: Int!) { $kind(login: \$o) { projectV2(number: \$n) { id } } }",
            buildJsonObject { put("o", owner); put("n", number) }, "projects:resolve:$kind:$owner:$number",
        )
        val root = kotlinx.serialization.json.Json.parseToJsonElement(answer.value) as? JsonObject
        return root.at("data", kind, "projectV2", "id").s()
    }

}

@Composable
fun ProjectsScreen(owner: String?, org: Boolean, main: MainViewModel) {
    val model: LoadModel<ProjectList> = viewModel(key = "repos:projects:${owner.orEmpty()}:$org") { LoadModel { if (owner == null) ProjectsSource.list() else ProjectsSource.of(owner, org) } }
    val web = owner?.let { "${Hosts.web}/" + if ('/' in it) "$it/projects" else "${if (org) "orgs" else "users"}/$it/projects" }
    ScreenScaffold(stringResource(R.string.repos_projects), main, subtitle = owner) { padding ->
        Loadable(model, Modifier.underBars(padding), onWeb = web?.let { { main.webLink = it } }) { found ->
            val open = found.projects.filter { !it.closed }
            val list = rememberLazyListState()
            Box(Modifier.fillMaxSize()) {
                LazyColumn(state = list, modifier = Modifier.fillMaxSize(), contentPadding = listEnd(top = 8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    if (found.missing.isNotEmpty() || found.unnamed > 0) item(key = "missing") { MissingNote(found) { main.webLink = it } }
                    if (open.isEmpty()) item(key = "none") { Text(stringResource(R.string.repos_projects_none), Modifier.padding(24.dp), color = MaterialTheme.colorScheme.onSurfaceVariant) }
                    itemsIndexed(open, key = { _, it -> it.id }) { index, p ->
                        Listed(index, open.size) {
                            Row(Modifier.fillMaxWidth().clickable { main.repos(listOf("project", p.id)) }.rowPadding(), verticalAlignment = Alignment.CenterVertically) {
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
                ToTop(list, Modifier.align(Alignment.BottomEnd).padding(bottom = LocalCoveredEnd.current))
            }
        }
    }
}

@Composable
private fun MissingNote(found: ProjectList, onWeb: (String) -> Unit) {
    Surface(
        color = MaterialTheme.colorScheme.secondaryContainer, shape = RoundedCornerShape(16.dp),
        modifier = Modifier.widthIn(max = ReadableWidth).fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
    ) {
        Column(Modifier.padding(start = 16.dp, end = 8.dp, top = 12.dp, bottom = if (found.block == null) 12.dp else 0.dp)) {
            Text(
                if (found.missing.isEmpty()) stringResource(R.string.repos_projects_missing_some) else stringResource(R.string.repos_projects_missing, found.missing.joinToString(", ")),
                style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(end = 8.dp),
            )
            found.block?.let { block -> TextButton(onClick = { onWeb(block.grant) }, modifier = Modifier.align(Alignment.End)) { Text(stringResource(R.string.repos_org_grant)) } }
        }
    }
}

@Composable
fun ProjectLinkScreen(owner: String, number: Int, org: Boolean, main: MainViewModel) {
    val web = "${Hosts.web}/${if (org) "orgs" else "users"}/$owner/projects/$number"
    val model: LoadModel<String?> = viewModel(key = "repos:projectlink:$owner:$number:$org") {
        LoadModel { Loaded(ProjectsSource.resolve(owner, number, org), System.currentTimeMillis(), null) }
    }
    val state by model.state.collectAsStateWithLifecycle()
    val id = state.loaded?.value
    if (id != null) return ProjectScreen(id, main)
    ScreenScaffold(stringResource(R.string.repos_projects), main, subtitle = owner) { padding ->
        Box(Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.Center) {
            when {
                state.problem != null -> ProblemState(state.problem!!, { main.webLink = web }) { model.load(true) }
                state.loaded != null -> ProblemState(Problem(R.string.problem_not_found), { main.webLink = web }) { model.load(true) }
                else -> TentakoLoader()
            }
        }
    }
}
