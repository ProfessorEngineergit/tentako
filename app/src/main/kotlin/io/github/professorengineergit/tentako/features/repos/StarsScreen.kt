package io.github.professorengineergit.tentako.features.repos

import io.github.professorengineergit.tentako.ui.KeepTop
import io.github.professorengineergit.tentako.ui.oneLine
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.heightIn
import androidx.compose.material.icons.outlined.KeyboardArrowDown
import androidx.compose.material3.Surface
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.text.style.TextOverflow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.StateFlow
import io.github.professorengineergit.tentako.ui.LocalCoveredEnd
import io.github.professorengineergit.tentako.ui.ToTop
import io.github.professorengineergit.tentako.ui.RefreshBox
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.annotation.StringRes
import androidx.compose.foundation.lazy.LazyListState
import kotlinx.coroutines.flow.update
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.DropdownMenu
import androidx.compose.material.icons.outlined.MoreVert
import androidx.compose.material.icons.Icons
import io.github.professorengineergit.tentako.ui.listEnd
import io.github.professorengineergit.tentako.ui.underBars
import kotlinx.serialization.json.put
import kotlinx.serialization.json.buildJsonObject
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.flow.MutableStateFlow
import io.github.professorengineergit.tentako.data.Freshness
import io.github.professorengineergit.tentako.core.GitHubException
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.material3.TextButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Checkbox
import androidx.compose.material3.Button
import androidx.compose.material3.AssistChip
import androidx.compose.material3.AlertDialog
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.Row
import io.github.professorengineergit.tentako.core.Hosts
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.Alignment
import androidx.compose.material.icons.outlined.Clear
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.professorengineergit.tentako.ui.Problem
import io.github.professorengineergit.tentako.ui.Snack
import io.github.professorengineergit.tentako.ui.Snacks
import kotlinx.coroutines.launch
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import io.github.professorengineergit.tentako.R
import io.github.professorengineergit.tentako.core.Loaded
import io.github.professorengineergit.tentako.data.AppGraph
import io.github.professorengineergit.tentako.ui.MainViewModel
import io.github.professorengineergit.tentako.ui.ScreenScaffold
import io.github.professorengineergit.tentako.ui.TentakoIcons
import io.github.professorengineergit.tentako.ui.problem
import kotlinx.coroutines.CancellationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import java.time.LocalDate

data class StarList(
    val name: String,
    val repos: List<RepoSummary>,
    val id: String = "",
    /** cursor when there is more */
    val next: String? = null,
    /** its name in links */
    val slug: String = "",
)

enum class StarSort(@StringRes val label: Int) {
    STARRED(R.string.repos_sort_starred), UPDATED(R.string.repos_sort_updated), STARS(R.string.repos_sort_stars), NAME(R.string.people_sort_name)
}

object StarsSource {
    private val json = Json { ignoreUnknownKeys = true }

    private const val LISTS = "query { viewer { lists(first: 50) { nodes { id name slug items(first: 100) { pageInfo { hasNextPage endCursor } nodes { " +
        "... on Repository { nameWithOwner description primaryLanguage { name } stargazerCount forkCount isPrivate isArchived isFork pushedAt } } } } } } }"

    private const val LIST_PAGE = "query(\$id: ID!, \$after: String) { node(id: \$id) { ... on UserList { id name items(first: 100, after: \$after) { pageInfo { hasNextPage endCursor } nodes { " +
        "... on Repository { nameWithOwner description primaryLanguage { name } stargazerCount forkCount isPrivate isArchived isFork pushedAt } } } } } }"

    private fun obj(e: Any?) = e as? JsonObject

    fun parseLists(body: String): List<StarList> {
        val nodes = obj(obj(obj(obj(json.parseToJsonElement(body))?.get("data"))?.get("viewer"))?.get("lists"))?.get("nodes") as? JsonArray ?: return emptyList()
        return nodes.mapNotNull { parseList(obj(it)) }
    }

    fun parseListPage(body: String): StarList? = parseList(obj(obj(obj(json.parseToJsonElement(body))?.get("data"))?.get("node")))

    private fun parseList(o: JsonObject?): StarList? {
        o ?: return null
        val name = (o["name"] as? JsonPrimitive)?.content ?: return null
        val repos = (obj(o["items"])?.get("nodes") as? JsonArray).orEmpty().mapNotNull { r ->
            val ro = obj(r) ?: return@mapNotNull null
            val full = (ro["nameWithOwner"] as? JsonPrimitive)?.content ?: return@mapNotNull null
            RepoSummary(
                full, (ro["description"] as? JsonPrimitive)?.takeIf { it.isString }?.content,
                (obj(ro["primaryLanguage"])?.get("name") as? JsonPrimitive)?.content,
                (ro["stargazerCount"] as? JsonPrimitive)?.content?.toIntOrNull() ?: 0,
                (ro["forkCount"] as? JsonPrimitive)?.content?.toIntOrNull() ?: 0, ReposJson.time((ro["pushedAt"] as? JsonPrimitive)?.content) ?: 0,
                isPrivate = (ro["isPrivate"] as? JsonPrimitive)?.content == "true",
                isFork = (ro["isFork"] as? JsonPrimitive)?.content == "true",
                archived = (ro["isArchived"] as? JsonPrimitive)?.content == "true",
            )
        }
        val page = obj(obj(o["items"])?.get("pageInfo"))
        val next = (page?.get("endCursor") as? JsonPrimitive)?.takeIf { it.isString && (page["hasNextPage"] as? JsonPrimitive)?.content == "true" }?.content
        return StarList(name, repos, (o["id"] as? JsonPrimitive)?.content.orEmpty(), next, (o["slug"] as? JsonPrimitive)?.content.orEmpty())
    }

    /** the first answer holds 100 repos per list. [fresh]: never from a saved copy */
    private suspend fun complete(list: StarList, fresh: Boolean): StarList {
        var all = list
        var pages = 0
        while (all.next != null && pages++ < 20) {
            val variables = buildJsonObject { put("id", list.id); put("after", all.next) }
            val key = "repos:star-list:${list.id}:${all.next}".takeIf { !fresh }
            val more = parseListPage(AppGraph.api.query(LIST_PAGE, variables, key).value) ?: break
            all = all.copy(repos = all.repos + more.repos, next = more.next)
        }
        return all
    }

    private val demoLists by lazy {
        MutableStateFlow(listOf(StarList("Compose", ReposDemo.repos.take(2), "d1", slug = "compose"), StarList("Tools", ReposDemo.repos.drop(2).take(2), "d2")))
    }

    /** counts up when lists were changed here */
    val changes = MutableStateFlow(0)
    private val writing = Mutex()

    suspend fun loadLists(): Loaded<List<StarList>> {
        if (AppGraph.session.demo) return Loaded(demoLists.value, System.currentTimeMillis(), null)
        val answer = AppGraph.api.query(LISTS, key = "repos:star-lists")
        return Loaded(parseLists(answer.value).map { complete(it, fresh = false) }, answer.fetchedAt, answer.stale)
    }

    /** empty when they cannot be loaded */
    suspend fun lists(): List<StarList> = try {
        loadLists().value
    } catch (e: CancellationException) {
        throw e
    } catch (_: Exception) {
        emptyList()
    }

    // no star search in the api, so load them all (max 2000)
    suspend fun allStarred(refresh: Boolean, pages: Int = 20): Loaded<List<RepoSummary>> {
        if (AppGraph.session.demo) return Loaded(demoStarred(), System.currentTimeMillis(), null)
        val account = Starred.account()
        var complete = false
        val all = mutableListOf<RepoSummary>()
        var first: Loaded<List<RepoSummary>>? = null
        for (page in 1..pages) {
            val chunk = AppGraph.api.read("/user/starred?per_page=100&page=$page", refresh, parse = ReposJson::repos)
            if (first == null) first = chunk
            all += chunk.value
            if (chunk.value.size < 100) { complete = true; break }
        }
        Starred.learn(account, all.map { it.fullName }, true, first?.fetchedAt ?: 0, complete)
        return Loaded(all.distinctBy { it.fullName }, first?.fetchedAt ?: System.currentTimeMillis(), first?.stale)
    }

    private fun demoStarred() = ReposDemo.repos.filter { it.fullName in ReposDemo.starred }

    /** repository in lower case to the names of the lists it is in */
    fun membership(lists: List<StarList>): Map<String, List<String>> =
        lists.flatMap { l -> l.repos.map { it.fullName.lowercase() to l.name } }.groupBy({ it.first }, { it.second })

    fun matches(repo: RepoSummary, query: String): Boolean {
        val words = query.trim().lowercase().split(Regex("\\s+")).filter { it.isNotEmpty() }
        val text = listOfNotNull(repo.fullName, repo.description, repo.language).joinToString(" ").lowercase()
        return words.all { it in text }
    }

    /** GitHub lists the newest star first and can sort by update itself, the rest is done here */
    fun arranged(repos: List<RepoSummary>, sort: StarSort, forks: Boolean = true, archived: Boolean = true): List<RepoSummary> {
        val shown = repos.filter { (forks || !it.isFork) && (archived || !it.archived) }
        return when (sort) {
            StarSort.STARRED -> shown
            StarSort.UPDATED -> shown.sortedByDescending { it.updatedAt }
            StarSort.STARS -> shown.sortedByDescending { it.stars }
            StarSort.NAME -> shown.sortedBy { it.fullName.lowercase() }
        }
    }

    private suspend fun mutate(query: String, variables: JsonObject) {
        val answer = AppGraph.api.write("POST", "/graphql", buildJsonObject { put("query", query); put("variables", variables) }.toString())
        val error = (obj(json.parseToJsonElement(answer))?.get("errors") as? JsonArray)?.firstOrNull() ?: return
        throw GitHubException(422, (obj(error)?.get("message") as? JsonPrimitive)?.content.orEmpty())
    }

    suspend fun createList(name: String) {
        if (AppGraph.session.demo) demoLists.value += StarList(name, emptyList(), "d${demoLists.value.size + 1}")
        else mutate("mutation(\$n: String!) { createUserList(input: {name: \$n}) { list { id } } }", buildJsonObject { put("n", name) })
        changes.value++
    }

    suspend fun renameList(id: String, name: String) {
        if (AppGraph.session.demo) demoLists.update { all -> all.map { if (it.id == id) it.copy(name = name) else it } }
        else mutate("mutation(\$i: ID!, \$n: String!) { updateUserList(input: {listId: \$i, name: \$n}) { clientMutationId } }", buildJsonObject { put("i", id); put("n", name) })
        changes.value++
    }

    /** the stars in it stay */
    suspend fun deleteList(id: String) {
        if (AppGraph.session.demo) demoLists.update { all -> all.filterNot { it.id == id } }
        else mutate("mutation(\$i: ID!) { deleteUserList(input: {listId: \$i}) { clientMutationId } }", buildJsonObject { put("i", id) })
        changes.value++
    }

    /** the lists [repo] is in after [ticks] (list id to in or out), everything else stays as GitHub has it. null when GitHub's lists are not fully known */
    fun merged(lists: List<StarList>, repo: String, ticks: Map<String, Boolean>): List<String>? {
        val ids = lists.map { it.id }
        if (lists.any { l -> l.next != null && l.id !in ticks && l.repos.none { it.fullName.equals(repo, ignoreCase = true) } }) return null
        return ids.filter { id -> ticks[id] ?: lists.first { it.id == id }.repos.any { it.fullName.equals(repo, ignoreCase = true) } }
    }

    /** GitHub only takes the whole set of lists, so it is read again right before writing */
    suspend fun changeLists(repo: String, ticks: Map<String, Boolean>) = writing.withLock {
        if (AppGraph.session.demo) {
            val summary = ReposDemo.repos.firstOrNull { it.fullName == repo } ?: return@withLock
            demoLists.value = demoLists.value.map { l ->
                when (ticks[l.id]) {
                    true -> l.copy(repos = (l.repos + summary).distinctBy { it.fullName })
                    false -> l.copy(repos = l.repos.filterNot { it.fullName == repo })
                    null -> l
                }
            }
        } else {
            val account = Starred.account()
            val (owner, name) = repo.split('/')
            val lists = parseLists(AppGraph.api.query(LISTS, key = null).value).map { complete(it, fresh = true) }
            val ids = merged(lists, repo, ticks) ?: throw GitHubException(422, AppGraph.context.getString(R.string.repos_lists_incomplete))
            val found = AppGraph.api.query(
                "query(\$o: String!, \$n: String!) { repository(owner: \$o, name: \$n) { id } }",
                buildJsonObject { put("o", owner); put("n", name) }, key = null,
            )
            val id = (obj(obj(obj(json.parseToJsonElement(found.value))?.get("data"))?.get("repository"))?.get("id") as? JsonPrimitive)?.content ?: throw GitHubException(404, repo)
            // switched accounts meanwhile: these lists belong to someone else
            if (Starred.account() != account) return@withLock
            mutate(
                "mutation(\$i: ID!, \$l: [ID!]!) { updateUserListsForItem(input: {itemId: \$i, listIds: \$l}) { clientMutationId } }",
                buildJsonObject { put("i", id); put("l", JsonArray(ids.map { JsonPrimitive(it) })) },
            )
            io.github.professorengineergit.tentako.core.Writes.note("/user/starred/$repo")
        }
        changes.value++
    }

    /** an organization that keeps apps out refuses lists too, only the website can put [repo] in one */
    fun refusal(problem: Problem, why: String, repo: String?): Snack =
        if (repo == null || OrgBlock.of(problem.arg) == null) Snack(R.string.repos_lists_failed_why, listOf(why))
        else Snack(R.string.repos_lists_failed_why, listOf(why), R.string.open_github, web = "${Hosts.web}/$repo") { onWeb = true }

    /** the way over the website. On a phone only the list of stars has the menu with the lists, the repository's page does not */
    class ListHint(val why: String, val web: String, val starred: Boolean)
    fun hintFor(repo: String, why: String): ListHint {
        val me = AppGraph.session.login
        val starred = me != null && Starred.state.value[repo]?.starred == true
        return ListHint(why, if (starred) "${Hosts.web}/$me?tab=stars&q=${repo.substringAfter('/')}" else "${Hosts.web}/$repo", starred)
    }

    /** organizations that refused, so the next try knows before */
    private val refusedBy = MutableStateFlow(emptySet<String>())
    val blocked: StateFlow<Set<String>> = refusedBy.asStateFlow()
    private val hintFlow = MutableStateFlow<ListHint?>(null)
    val hint: StateFlow<ListHint?> = hintFlow.asStateFlow()
    fun closeHint(open: Boolean) { hintFlow.value = null; if (open) onWeb = true }

    // lists may have changed on the website, read them again on the way back
    private var onWeb = false
    fun back() { if (onWeb) { onWeb = false; changes.value++ } }

    /** goes on when the screen is left, the outcome is always told */
    fun inBackground(done: Snack, repo: String? = null, change: suspend () -> Unit) {
        AppGraph.scope.launch {
            try {
                change()
                repo?.let { refusedBy.update { all -> all - it.substringBefore('/') } }
                Snacks.show(done)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                val problem = e.problem(AppGraph.context)
                val why = problem.short().text(AppGraph.context)
                val snack = refusal(problem, why, repo)
                if (repo != null && snack.web != null) {
                    refusedBy.update { it + repo.substringBefore('/') }
                    hintFlow.value = hintFor(repo, why)
                } else Snacks.show(snack)
            }
        }
    }

    suspend fun starred(page: Int, sort: StarSort, refresh: Boolean): Loaded<Chunk<RepoSummary>> {
        if (AppGraph.session.demo) return Loaded(Chunk(if (page == 1) arranged(demoStarred(), sort) else emptyList(), more = false), System.currentTimeMillis(), null)
        val account = Starred.account()
        val loaded = AppGraph.api.read("/user/starred?per_page=${ReposSource.PAGE}&page=$page${if (sort == StarSort.UPDATED) "&sort=updated" else ""}", refresh, parse = ReposJson::repos)
        Starred.learn(account, loaded.value.map { it.fullName }, true, loaded.fetchedAt)
        return loaded.chunk()
    }

    /** created in the last [days] days, most stars first */
    fun risingQuery(days: Long, language: String?, today: LocalDate = LocalDate.now()) =
        "created:>${today.minusDays(days)}" + (language?.let { " language:\"$it\"" } ?: "")

    suspend fun rising(days: Long, language: String?, page: Int, refresh: Boolean): Loaded<Chunk<RepoSummary>> {
        val result = ReposSource.search(SearchScope.REPOSITORIES, risingQuery(days, language), "stars:desc", page, refresh)
        val repos = result.value.items.mapNotNull { (it as? SearchHit.RepoHit)?.repo }
        return Loaded(Chunk(repos, result.value.total, more = page < 5 && repos.size >= ReposSource.PAGE), result.fetchedAt, result.stale)
    }
}

@Composable
private fun listsModel(): LoadModel<List<StarList>> = viewModel(key = "repos:star-lists") { LoadModel(autoLoad = !AppGraph.session.guest) { StarsSource.loadLists() } }

/** how to do on the website what an organization refuses here */
@Composable
fun ListHintDialog(hint: StarsSource.ListHint, onOpen: (String) -> Unit) {
    fun close(open: Boolean) {
        StarsSource.closeHint(open)
        if (open) onOpen(hint.web)
    }
    AlertDialog(
        onDismissRequest = { close(false) },
        title = { Text(stringResource(R.string.repos_list_hint_title)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(stringResource(R.string.repos_list_hint_text, hint.why))
                listOf(R.string.repos_list_hint_1, if (hint.starred) R.string.repos_list_hint_2 else R.string.repos_list_hint_2_star, R.string.repos_list_hint_3).forEachIndexed { i, step ->
                    Row {
                        Text("${i + 1}.", color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.SemiBold)
                        Text(stringResource(step), modifier = Modifier.padding(start = 8.dp))
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = { close(true) }) { Text(stringResource(R.string.open_github)) } },
        dismissButton = { TextButton(onClick = { close(false) }) { Text(stringResource(R.string.cancel)) } },
    )
}

@Composable
private fun ReloadWithLists(model: LoadModel<List<StarList>>) {
    val changes by StarsSource.changes.collectAsStateWithLifecycle()
    var seen by rememberSaveable { mutableIntStateOf(changes) }
    LaunchedEffect(changes) { if (changes != seen) { seen = changes; model.load(true) } }
    LifecycleResumeEffect(Unit) {
        StarsSource.back()
        onPauseOrDispose {}
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun StarsScreen(main: MainViewModel, slug: String? = null) {
    var chosen by rememberSaveable { mutableStateOf<String?>(null) }
    var query by rememberSaveable { mutableStateOf("") }
    var creating by rememberSaveable { mutableStateOf(false) }
    var renaming by rememberSaveable { mutableStateOf(false) }
    var deleting by rememberSaveable { mutableStateOf(false) }
    val canEdit = !AppGraph.session.guest
    val listsModel = listsModel()
    val listsState by listsModel.state.collectAsStateWithLifecycle()
    val lists = listsState.loaded?.value.orEmpty()
    ReloadWithLists(listsModel)
    val settings by ReposSettings.state.collectAsStateWithLifecycle()
    val sort = settings.starSort
    val paged = sort == StarSort.STARRED || sort == StarSort.UPDATED
    // the other two orders need all of them, like a search
    val everything: LoadModel<List<RepoSummary>> = viewModel(key = "repos:stars:all") { LoadModel(autoLoad = false) { StarsSource.allStarred(it) } }
    val everythingState by everything.state.collectAsStateWithLifecycle()
    // while a list is not fully known, nobody can say what is in none
    val canSplit = lists.isNotEmpty() && lists.none { it.next != null }
    val unlisted = chosen == UNLISTED && canSplit
    val all = chosen == null || (chosen == UNLISTED && !canSplit)
    val needAll = unlisted || (all && (query.isNotBlank() || !paged))
    val membership = remember(lists) { StarsSource.membership(lists) }
    LaunchedEffect(needAll) { if (needAll && everythingState.loaded == null && !everythingState.loading) everything.load(false) }
    if (needAll && everythingState.loaded != null) KeepFresh(everything, remember { setOf(Freshness.STARRED) })

    // from a link: chosen once, then the chips decide
    var wanted by rememberSaveable { mutableStateOf(slug) }
    LaunchedEffect(lists) {
        // an answer saved by an older version has no names for links
        if (wanted == null || lists.none { it.slug.isNotEmpty() }) return@LaunchedEffect
        lists.firstOrNull { it.slug.equals(wanted, ignoreCase = true) }?.let { chosen = it.id }
        wanted = null
    }

    val open = lists.firstOrNull { it.id == chosen }
    val row: @Composable (RepoSummary) -> Unit = { repo ->
        // inside a list all of them are in one
        RepoRow(repo, inLists = if (all) membership[repo.fullName.lowercase()].orEmpty() else emptyList()) { main.repos(RepoPaths.repo(repo.fullName)) }
    }

    ScreenScaffold(
        stringResource(R.string.repos_your_stars), main,
        actions = {
            IconButton(onClick = { main.webLink = "${Hosts.web}/stars" }) { Icon(TentakoIcons.OpenInNew, stringResource(R.string.open_in_web)) }
            StarsMenu(settings)
            // for the list that is open
            if (canEdit && open != null) {
                var menu by remember { mutableStateOf(false) }
                Box {
                    IconButton(onClick = { menu = true }) { Icon(Icons.Outlined.MoreVert, stringResource(R.string.more)) }
                    DropdownMenu(menu, { menu = false }) {
                        DropdownMenuItem(text = { Text(stringResource(R.string.repos_list_rename)) }, onClick = { menu = false; renaming = true })
                        DropdownMenuItem(text = { Text(stringResource(R.string.repos_list_delete), color = MaterialTheme.colorScheme.error) }, onClick = { menu = false; deleting = true })
                    }
                }
            }
        },
    ) { padding ->
        Column(Modifier.underBars(padding).consumeWindowInsets(padding).imePadding(), horizontalAlignment = Alignment.CenterHorizontally) {
            Column(Modifier.widthIn(max = ReadableWidth).fillMaxWidth()) {
                PillField(
                    query, { query = it }, stringResource(R.string.repos_stars_search),
                    Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
                    trailing = { if (query.isNotEmpty()) IconButton(onClick = { query = "" }) { Icon(Icons.Outlined.Clear, stringResource(R.string.repos_clear_query)) } },
                    imeAction = androidx.compose.ui.text.input.ImeAction.Done,
                )
                if (canEdit) {
                    LazyRow(contentPadding = PaddingValues(horizontal = 16.dp, vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        item { FilterChip(selected = all, onClick = { chosen = null }, label = { Text(stringResource(R.string.repos_stars_all)) }) }
                        if (canSplit) item { FilterChip(selected = unlisted, onClick = { chosen = if (unlisted) null else UNLISTED }, label = { Text(stringResource(R.string.repos_stars_unlisted)) }) }
                        if (lists.isEmpty()) item { NewListChip { creating = true } }
                    }
                    if (lists.isNotEmpty()) ListsFold(lists, open, { creating = true }) { chosen = it }
                }
                listsState.problem?.let { ProblemLine(it) { listsModel.load(true) } }
            }
            val list = open
            val state = rememberListStateOf(chosen, query.trim(), sort)
            if (list == null && !needAll) {
                val model: PagedModel<RepoSummary> = viewModel(key = "repos:stars:$sort") { PagedModel { p, r -> StarsSource.starred(p, sort, r) } }
                PagedList(
                    model, stringResource(if (settings.starHideForks || settings.starHideArchived) R.string.repos_stars_none_match else R.string.repos_none_yet), Modifier.fillMaxWidth(), key = { it.fullName }, scopes = remember { setOf(Freshness.STARRED) }, listState = state,
                    visible = { (!settings.starHideForks || !it.isFork) && (!settings.starHideArchived || !it.archived) }, row = row,
                )
            } else {
                val stars = everythingState.loaded?.value
                val pool = remember(list, stars, unlisted, membership) { list?.repos ?: if (unlisted) stars?.filter { it.fullName.lowercase() !in membership } else stars }
                val shown = remember(pool, query, settings) { pool?.filter { StarsSource.matches(it, query) }?.let { StarsSource.arranged(it, sort, !settings.starHideForks, !settings.starHideArchived) } }
                when {
                    shown == null && everythingState.problem != null -> ProblemState(everythingState.problem!!) { everything.load(true) }
                    shown == null -> Box(Modifier.fillMaxWidth().padding(24.dp), contentAlignment = Alignment.Center) { LoadingIndicator(Modifier.size(32.dp)) }
                    else -> RefreshBox(
                        isRefreshing = if (list == null) everythingState.loading else listsState.loading,
                        onRefresh = { if (list == null) everything.load(true); if (list != null || unlisted) listsModel.load(true) }, modifier = Modifier.fillMaxSize(),
                    ) {
                        // an empty list and one where nothing fits are not the same
                        RepoCards(shown, stringResource(if (pool.isNullOrEmpty()) { if (unlisted && !stars.isNullOrEmpty()) R.string.repos_stars_all_listed else R.string.repos_none_yet } else R.string.repos_stars_none_match), state, row)
                        ToTop(state, Modifier.align(Alignment.BottomEnd).padding(bottom = LocalCoveredEnd.current))
                    }
                }
            }
        }
    }

    if (creating) ListNameDialog(lists) { creating = false }
    if (renaming && open != null) ListNameDialog(lists, open) { renaming = false }
    if (deleting && open != null) AlertDialog(
        onDismissRequest = { deleting = false },
        title = { Text(stringResource(R.string.repos_list_delete_title, open.name)) },
        text = { Text(stringResource(R.string.repos_list_delete_text)) },
        confirmButton = {
            TextButton(onClick = {
                deleting = false
                StarsSource.inBackground(Snack(R.string.repos_list_deleted, listOf(open.name))) { StarsSource.deleteList(open.id) }
            }) { Text(stringResource(R.string.repos_list_delete), color = MaterialTheme.colorScheme.error) }
        },
        dismissButton = { TextButton(onClick = { deleting = false }) { Text(stringResource(R.string.cancel)) } },
    )
}

/** folded it names the list that is open. Picking one folds it again, so it costs as many taps as a chip */
@Composable
private fun ListsFold(lists: List<StarList>, open: StarList?, onNew: () -> Unit, onPick: (String?) -> Unit) {
    var unfolded by rememberSaveable { mutableStateOf(false) }
    val turn by animateFloatAsState(if (unfolded) 180f else 0f, MaterialTheme.motionScheme.fastSpatialSpec(), label = "fold")
    val haptics = LocalHapticFeedback.current
    val count = pluralStringResource(R.plurals.repos_lists_count, lists.size, lists.size)
    Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
        Surface(
            onClick = { haptics.performHapticFeedback(HapticFeedbackType.ContextClick); unfolded = !unfolded },
            shape = MaterialTheme.shapes.medium, modifier = Modifier.weight(1f),
            color = if (open != null) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.surfaceContainer,
        ) {
            Row(Modifier.heightIn(min = 48.dp).padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                Row(Modifier.weight(1f)) {
                    Text(open?.name ?: stringResource(R.string.repos_lists_fold), Modifier.weight(1f, fill = false).alignByBaseline(), style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    if (open != null) Text(open.size(), Modifier.padding(start = 8.dp).alignByBaseline(), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Icon(Icons.Outlined.KeyboardArrowDown, null, Modifier.graphicsLayer { rotationZ = turn })
            }
        }
        Text(count, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
    AnimatedVisibility(unfolded) {
        FlowRow(
            Modifier.fillMaxWidth().heightIn(max = 280.dp).verticalScroll(rememberScrollState()).padding(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            lists.forEach { l ->
                FilterChip(selected = l.id == open?.id, onClick = { unfolded = false; onPick(if (l.id == open?.id) null else l.id) }, label = { Text("${l.name} · ${l.size()}", maxLines = 1, overflow = TextOverflow.Ellipsis) })
            }
            NewListChip(onNew)
        }
    }
}

private fun StarList.size(): String = compactCount(repos.size) + if (next != null) "+" else ""

@Composable
private fun NewListChip(onClick: () -> Unit) = AssistChip(
    onClick = onClick, label = { Text(stringResource(R.string.repos_list_new)) }, leadingIcon = { Icon(RepoIcons.Plus, null, Modifier.size(16.dp)) },
)

/** in place of a list id: the stars in none */
private const val UNLISTED = "unlisted"

/** the order and what is left out, kept for next time */
@Composable
private fun StarsMenu(settings: CodeSettings) {
    var open by remember { mutableStateOf(false) }
    val hidden = listOf(settings.starHideForks, settings.starHideArchived).count { it }
    Box {
        IconButton(onClick = { open = true }) {
            BadgedBox(badge = { if (hidden > 0) Badge { Text("$hidden") } }) { Icon(RepoIcons.Sort, stringResource(R.string.repos_sort_and_filter)) }
        }
        DropdownMenu(open, { open = false }) {
            StarSort.entries.forEach { s ->
                DropdownMenuItem(
                    text = { Text(stringResource(s.label)) }, modifier = Modifier.semantics { selected = s == settings.starSort },
                    trailingIcon = if (s == settings.starSort) ({ Icon(TentakoIcons.Done, null) }) else null,
                    onClick = { open = false; ReposSettings.update { it.copy(starSort = s) } },
                )
            }
            HorizontalDivider()
            ReposMenuItem(R.string.people_hide_forks, settings.starHideForks) { ReposSettings.update { it.copy(starHideForks = !it.starHideForks) } }
            ReposMenuItem(R.string.people_hide_archived, settings.starHideArchived) { ReposSettings.update { it.copy(starHideArchived = !it.starHideArchived) } }
        }
    }
}

/** [renamed]: null makes a new one */
@Composable
private fun ListNameDialog(lists: List<StarList>, renamed: StarList? = null, onDismiss: () -> Unit) {
    var name by rememberSaveable { mutableStateOf(renamed?.name.orEmpty()) }
    val taken = lists.any { it.id != renamed?.id && it.name.equals(name.trim(), ignoreCase = true) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(if (renamed == null) R.string.repos_list_new else R.string.repos_list_rename)) },
        text = {
            OutlinedTextField(
                name, { name = it.oneLine().take(32) }, singleLine = true, label = { Text(stringResource(R.string.repos_list_name)) }, isError = taken,
                supportingText = if (taken) ({ Text(stringResource(R.string.repos_list_taken)) }) else null,
            )
        },
        confirmButton = {
            TextButton(enabled = name.isNotBlank() && !taken && name.trim() != renamed?.name, onClick = {
                onDismiss()
                val chosenName = name.trim()
                if (renamed == null) StarsSource.inBackground(Snack(R.string.repos_list_created, listOf(chosenName))) { StarsSource.createList(chosenName) }
                else StarsSource.inBackground(Snack(R.string.repos_list_renamed, listOf(chosenName))) { StarsSource.renameList(renamed.id, chosenName) }
            }) { Text(stringResource(if (renamed == null) R.string.repos_list_create else R.string.repos_lists_save)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
}

@Composable
private fun RepoCards(repos: List<RepoSummary>, empty: String, list: LazyListState, row: @Composable (RepoSummary) -> Unit) {
    val shown = remember(repos) { repos.distinctBy { it.fullName } }
    KeepTop(list, shown)
    LazyColumn(Modifier.fillMaxSize(), list, horizontalAlignment = Alignment.CenterHorizontally, contentPadding = listEnd()) {
        if (shown.isEmpty()) item { Text(empty, Modifier.padding(24.dp), color = MaterialTheme.colorScheme.onSurfaceVariant) }
        itemsIndexed(shown, key = { _, it -> it.fullName }) { index, repo -> Listed(index, shown.size) { row(repo) } }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun ListsSheet(repo: String, onDismiss: () -> Unit) {
    val model = listsModel()
    val state by model.state.collectAsStateWithLifecycle()
    var creating by rememberSaveable { mutableStateOf(false) }
    ReloadWithLists(model)
    val haptics = LocalHapticFeedback.current
    val lists = state.loaded?.value
    // only what was tapped here, "id" in and "-id" out, so a reload underneath changes nothing of it
    var tapped by rememberSaveable(repo) { mutableStateOf(emptyList<String>()) }
    fun ticked(l: StarList) = when {
        l.id in tapped -> true
        "-${l.id}" in tapped -> false
        else -> l.repos.any { it.fullName == repo }
    }
    FormSheet(
        stringResource(R.string.repos_lists_for, repo), onDismiss,
        buttons = {
            TextButton(onClick = { creating = true }, enabled = lists != null) { Text(stringResource(R.string.repos_list_new)) }
            Button(enabled = tapped.isNotEmpty(), onClick = {
                val ticks = tapped.associate { it.removePrefix("-") to !it.startsWith("-") }
                haptics.performHapticFeedback(HapticFeedbackType.Confirm)
                StarsSource.inBackground(Snack(R.string.repos_lists_saved), repo) { StarsSource.changeLists(repo, ticks) }
                onDismiss()
            }) { Text(stringResource(R.string.repos_lists_save)) }
        },
    ) {
        when {
            lists == null && state.problem != null -> ProblemLine(state.problem!!, onRetry = { model.load(true) })
            lists == null -> Box(Modifier.fillMaxWidth().padding(16.dp), contentAlignment = Alignment.Center) { LoadingIndicator(Modifier.size(32.dp)) }
            lists.isEmpty() -> Text(stringResource(R.string.repos_lists_none), color = MaterialTheme.colorScheme.onSurfaceVariant)
            else -> Column {
                val blocked by StarsSource.blocked.collectAsStateWithLifecycle()
                val owner = repo.substringBefore('/')
                if (owner in blocked) Text(stringResource(R.string.repos_lists_blocked, owner), Modifier.padding(bottom = 8.dp), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                lists.forEach { l ->
                    val on = ticked(l)
                    Row(
                        Modifier.fillMaxWidth().toggleable(on, role = Role.Checkbox) {
                            haptics.performHapticFeedback(HapticFeedbackType.SegmentTick)
                            val rest = tapped - l.id - "-${l.id}"
                            val before = l.repos.any { r -> r.fullName == repo }
                            tapped = if (it == before) rest else rest + if (it) l.id else "-${l.id}"
                        }.padding(vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Checkbox(checked = on, onCheckedChange = null)
                        Text(l.name, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.padding(start = 12.dp))
                    }
                }
            }
        }
    }
    if (creating) ListNameDialog(lists.orEmpty()) { creating = false }
}

@Composable
fun RisingScreen(main: MainViewModel) {
    var days by rememberSaveable { mutableStateOf(7L) }
    var language by rememberSaveable { mutableStateOf<String?>(null) }
    val model: PagedModel<RepoSummary> = viewModel(key = "repos:rising:$days:$language") { PagedModel { p, r -> StarsSource.rising(days, language, p, r) } }
    ScreenScaffold(
        stringResource(R.string.repos_rising), main, subtitle = stringResource(R.string.repos_rising_why),
        actions = { IconButton(onClick = { main.webLink = "${Hosts.web}/trending" }) { Icon(TentakoIcons.OpenInNew, stringResource(R.string.open_in_web)) } },
    ) { padding ->
        Column(Modifier.underBars(padding), horizontalAlignment = Alignment.CenterHorizontally) {
            LazyRow(Modifier.readable(), contentPadding = PaddingValues(horizontal = 16.dp, vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(listOf(1L to R.string.repos_rising_today, 7L to R.string.repos_rising_week, 30L to R.string.repos_rising_month)) { (d, label) ->
                    FilterChip(selected = days == d, onClick = { days = d }, label = { Text(stringResource(label)) })
                }
                items(listOf("Kotlin", "Rust", "TypeScript", "Python", "Go", "Swift")) { l ->
                    FilterChip(selected = language == l, onClick = { language = if (language == l) null else l }, label = { Text(l) })
                }
            }
            PagedList(model, stringResource(R.string.repos_none_yet), Modifier.fillMaxWidth(), key = { it.fullName }) { repo ->
                RepoRow(repo) { main.repos(RepoPaths.repo(repo.fullName)) }
            }
        }
    }
}
