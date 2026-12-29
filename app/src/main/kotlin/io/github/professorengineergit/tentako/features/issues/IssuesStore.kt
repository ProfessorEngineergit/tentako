package io.github.professorengineergit.tentako.features.issues

import io.github.professorengineergit.tentako.features.people.PeopleFeature
import io.github.professorengineergit.tentako.ui.Route
import io.github.professorengineergit.tentako.core.SavedFirst
import androidx.annotation.StringRes
import androidx.core.content.edit
import io.github.professorengineergit.tentako.R
import io.github.professorengineergit.tentako.core.GitHubException
import io.github.professorengineergit.tentako.core.GitHubLinks
import io.github.professorengineergit.tentako.core.ItemState
import io.github.professorengineergit.tentako.core.Loaded
import io.github.professorengineergit.tentako.data.AppGraph
import io.github.professorengineergit.tentako.data.Demo
import io.github.professorengineergit.tentako.data.Drafts
import io.github.professorengineergit.tentako.data.Freshness
import io.github.professorengineergit.tentako.data.Outbox
import io.github.professorengineergit.tentako.ui.Problem
import io.github.professorengineergit.tentako.ui.Snack
import io.github.professorengineergit.tentako.ui.Snacks
import io.github.professorengineergit.tentako.ui.problem
import java.net.URLEncoder
import java.util.concurrent.ConcurrentHashMap
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.getAndUpdate
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/** extra data for the issue screens + outbox changes, overlaid on GitHub's data until sent */
object IssuesStore {
    private val graph get() = AppGraph
    private val demo get() = graph.session.demo

    fun key(repository: String, number: Int) = "$repository#$number"

    // Who is signed in

    // persisted so comment menus know "own" comments from the first frame
    private val prefs by lazy { graph.context.getSharedPreferences("issues_account", android.content.Context.MODE_PRIVATE) }
    private val viewerFailure = MutableStateFlow<Problem?>(null)
    val viewerProblem: StateFlow<Problem?> = viewerFailure.asStateFlow()
    private val viewerLogin = MutableStateFlow(if (graph.session.demo) IssuesDemo.VIEWER else prefs.getString("viewer", null))
    val viewer: StateFlow<String?> = viewerLogin.asStateFlow()
    @Volatile private var viewerLoading = false

    /** goes up when another account takes over, answers asked for before that are dropped */
    @Volatile private var epoch = 0

    fun clear() {
        epoch++
        viewerLogin.value = null
        prefs.edit { remove("viewer") }
        permissions.clear()
        metas.value = emptyMap()
        running.clear()
        again.clear()
    }

    fun loadViewer() {
        if (viewerLogin.value != null || viewerLoading) return
        if (demo) {
            viewerLogin.value = IssuesDemo.VIEWER
            return
        }
        // known since signing in, only an account from an old version has to be asked for
        graph.session.login?.let { login ->
            viewerLogin.value = login
            prefs.edit { putString("viewer", login) }
            return
        }
        viewerLoading = true
        viewerFailure.value = null
        val mine = epoch
        graph.scope.launch {
            runCatching { graph.api.viewer() }.onSuccess { login ->
                if (mine != epoch) return@onSuccess
                viewerLogin.value = login
                prefs.edit { putString("viewer", login) }
            }.onFailure { if (mine == epoch) viewerFailure.value = it.problem(graph.context) }
            viewerLoading = false
        }
    }

    private val permissions = ConcurrentHashMap<String, Permission>()

    /** NONE when unknown -> nothing editable */
    suspend fun permission(repository: String, refresh: Boolean = false): Permission {
        if (demo) return Permission.ADMIN
        if (!refresh) permissions[repository]?.let { return it }
        val mine = epoch
        return graph.api.read("/repos/$repository", refresh) { IssuesParsing.parsePermission(it) }.value.also { if (mine == epoch) permissions[repository] = it }
    }

    /** GitHub's own id of the repository. The answer is the one [permission] uses */
    suspend fun repositoryId(repository: String): String? =
        if (demo) null else graph.api.read("/repos/$repository") { IssuesParsing.parseRepositoryId(it) }.value

    fun knownPermission(repository: String): Permission = if (demo) Permission.ADMIN else permissions[repository] ?: Permission.NONE

    // Thread details

    data class MetaState(val loaded: Loaded<ThreadMeta>? = null, val loading: Boolean = false, val problem: Problem? = null) {
        val failed: Boolean get() = problem != null
    }

    private val running: MutableSet<String> = ConcurrentHashMap.newKeySet()
    // a change was delivered while its thread was loading, that answer may miss it
    private val again: MutableSet<String> = ConcurrentHashMap.newKeySet()
    private val metas = MutableStateFlow<Map<String, MetaState>>(emptyMap())

    init {
        // don't show the previous account's (or demo's) cache
        graph.scope.launch {
            graph.session.state.drop(1).collect { clear() }
        }
        // refetch once one of our changes reached GitHub
        graph.scope.launch {
            var before = emptyMap<String, Change>()
            graph.outbox.state.collect { items ->
                val now = items.filter { it.error == null }.mapNotNull { p -> Change.fromTag(p.tag)?.let { p.id to it } }.toMap()
                (before - now.keys).values.map { it.repository to it.number }.distinct().forEach { (repo, number) ->
                    if (!demo && metas.value.containsKey(key(repo, number))) loadMeta(repo, number, refresh = true)
                }
                before = now
            }
        }
    }

    val allPending: Flow<List<Pair<Outbox.Pending, Change>>> = graph.outbox.state.map { items ->
        items.mapNotNull { p -> Change.fromTag(p.tag)?.let { p to it } }
    }

    /** [number] null = all threads */
    fun pending(repository: String, number: Int?): Flow<List<Pair<Outbox.Pending, Change>>> = graph.outbox.state.map { items ->
        items.mapNotNull { p -> Change.fromTag(p.tag)?.let { p to it } }
            .filter { (_, c) -> c.repository == repository && (number == null || c.number == number) }
    }

    fun meta(repository: String, number: Int): Flow<MetaState> = combine(metas, OwnChanges.flow) { all, own ->
        overlaid(all[key(repository, number)] ?: MetaState(), own, repository, number)
    }.distinctUntilChanged()

    private fun overlaid(state: MetaState, own: OwnChanges, repository: String, number: Int): MetaState {
        val loaded = state.loaded ?: return state
        val changes = own.since(loaded.fetchedAt).mapNotNull { Change.fromTag(it.tag) }.filter { it.repository == repository && it.number == number }
        return if (changes.isEmpty()) state else state.copy(loaded = loaded.copy(value = changes.fold(loaded.value) { meta, change -> change.apply(meta) }))
    }

    /** as shown, own changes included */
    fun currentMeta(repository: String, number: Int): ThreadMeta? =
        metas.value[key(repository, number)]?.let { overlaid(it, OwnChanges.now, repository, number) }?.loaded?.value

    fun loadMeta(repository: String, number: Int, refresh: Boolean) {
        if (!GitHubLinks.isRepository(repository)) return
        val k = key(repository, number)
        if (demo) {
            if (metas.value[k]?.loaded == null) {
                metas.update { it + (k to MetaState(Loaded(IssuesDemo.meta(number), System.currentTimeMillis(), null))) }
            }
            return
        }
        if (!running.add(k)) {
            if (refresh) again += k
            return
        }
        metas.update { it + (k to (it[k] ?: MetaState()).copy(loading = true, problem = null)) }
        val mine = epoch
        graph.scope.launch {
            try {
                if (!refresh && metas.value[k]?.loaded == null) SavedFirst.fill({ metaAnswer(repository, number, k) }) { fetchMeta(repository, number, k, mine) }
                fetchMeta(repository, number, k, mine)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (mine == epoch) metas.update { it + (k to (it[k] ?: MetaState()).copy(loading = false, problem = e.problem(graph.context))) }
            } finally {
                if (mine == epoch) running.remove(k)
            }
            if (mine == epoch && again.remove(k)) loadMeta(repository, number, refresh = true)
        }
    }

    /** for a thread that is about to be opened */
    suspend fun warm(repository: String, number: Int) {
        metaAnswer(repository, number, key(repository, number))
    }

    private suspend fun metaAnswer(repository: String, number: Int, k: String): Loaded<String> {
        val (owner, name) = repository.split('/')
        val vars = buildJsonObject { put("owner", owner); put("name", name); put("number", number) }
        return graph.api.query(IssuesParsing.META_QUERY, vars, "issues:meta:$k")
    }

    // labels, people and reactions show as soon as they are here. Newer and scope-dependent bits come beside them, a failure there hides nothing
    private suspend fun fetchMeta(repository: String, number: Int, k: String, mine: Int) = coroutineScope {
        val (owner, name) = repository.split('/')
        val vars = buildJsonObject { put("owner", owner); put("name", name); put("number", number) }
        suspend fun <T> extra(query: String, key: String, vars: JsonObject, parse: (String) -> T): T? = try {
            parse(graph.api.query(query, vars, "issues:$key:$k").value)
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            null
        }
        val relations = async { extra(IssuesParsing.RELATIONS_QUERY, "relations", vars, IssuesParsing::parseRelations) }
        val types = async { extra(IssuesParsing.TYPES_QUERY, "types", vars, IssuesParsing::parseTypes) }
        val status = async { extra(IssuesParsing.STATUS_QUERY, "status", vars, IssuesParsing::parseStatus) }
        val projects = async { extra(IssuesParsing.PROJECTS_QUERY, "projects", vars, IssuesParsing::parseProjects) }
        val loaded = metaAnswer(repository, number, k)
        val base = IssuesParsing.parseMeta(loaded.value, repository)
        if (mine != epoch) return@coroutineScope
        permissions[repository] = base.permission
        fun show(meta: ThreadMeta, loading: Boolean) {
            if (mine == epoch) metas.update { it + (k to MetaState(Loaded(meta, loaded.fetchedAt, loaded.stale), loading)) }
        }
        val before = metas.value[k]?.loaded?.value
        // one answer carries the newest 100 comments. Older ones stay as they were until theirs is here
        var comments = before?.comments.orEmpty() + base.comments
        show(base.copy(comments = comments, relations = before?.relations ?: base.relations, types = before?.types.orEmpty(), type = before?.type, projects = before?.projects.orEmpty(), status = before?.status, statuses = before?.statuses.orEmpty()), loading = true)
        val pair = types.await()
        val steps = status.await()
        val known = base.copy(
            relations = relations.await() ?: before?.relations ?: base.relations,
            types = pair?.first ?: before?.types.orEmpty(), type = if (pair != null) pair.second else before?.type,
            projects = projects.await() ?: before?.projects.orEmpty(),
            status = if (steps != null) steps.first else before?.status, statuses = steps?.second ?: before?.statuses.orEmpty(),
        )
        show(known.copy(comments = comments), loading = false)
        var cursor = IssuesParsing.olderComments(loaded.value)
        repeat(OLDER_PAGES) {
            val at = cursor ?: return@coroutineScope
            val page = extra(IssuesParsing.OLDER_COMMENTS_QUERY, "older:$at", JsonObject(vars + ("before" to JsonPrimitive(at)))) { it } ?: return@coroutineScope
            comments = comments + IssuesParsing.parseComments(page)
            show(known.copy(comments = comments), loading = false)
            cursor = IssuesParsing.olderComments(page)
        }
    }

    /** "#12", "owner/repo#12" or a link. null if missing or a PR */
    suspend fun findIssue(repository: String, reference: String): RelatedIssue? {
        val (repo, number) = IssueReference.parse(reference, repository) ?: return null
        if (demo) return RelatedIssue("demo-$number", repo, number, "Issue $number", ItemState.OPEN)
        val (owner, name) = repo.split('/')
        val vars = buildJsonObject { put("owner", owner); put("name", name); put("number", number) }
        return runCatching { IssuesParsing.parseFoundIssue(graph.api.query(IssuesParsing.FIND_ISSUE_QUERY, vars, "issues:find:$repo#$number").value) }.getOrNull()
    }

    // repo lists for the pickers, HTTP-cached so refetching is cheap

    suspend fun labels(repository: String, refresh: Boolean = false): List<LabelInfo> =
        if (demo) IssuesDemo.labels else graph.api.readAll("/repos/$repository/labels?per_page=100", refresh, 5) { IssuesParsing.parseLabels(it) }.value

    suspend fun assignable(repository: String, refresh: Boolean = false): List<Person> =
        if (demo) IssuesDemo.people else graph.api.readAll("/repos/$repository/assignees?per_page=100", refresh, 3) { IssuesParsing.parseUsers(it) }.value

    suspend fun milestones(repository: String, refresh: Boolean = false): List<MilestoneInfo> =
        if (demo) IssuesDemo.milestones
        else graph.api.readAll("/repos/$repository/milestones?state=open&sort=due_on&per_page=100", refresh, 2) { IssuesParsing.parseMilestones(it) }.value

    // the same with their age, for the screens about them. closed milestones too

    suspend fun loadLabels(repository: String, refresh: Boolean): Loaded<List<LabelInfo>> =
        if (demo) demo(IssuesDemo.labels) else graph.api.readAll("/repos/$repository/labels?per_page=100", refresh, 5) { IssuesParsing.parseLabels(it) }

    suspend fun loadMilestones(repository: String, refresh: Boolean): Loaded<List<MilestoneInfo>> =
        if (demo) demo(IssuesDemo.milestones) else graph.api.readAll("/repos/$repository/milestones?state=all&sort=due_on&per_page=100", refresh, 5) { IssuesParsing.parseMilestones(it) }

    suspend fun loadMilestone(repository: String, number: Int, refresh: Boolean): Loaded<MilestoneInfo> =
        if (demo) demo(IssuesDemo.milestones.firstOrNull { it.number == number } ?: IssuesDemo.milestones.first())
        else graph.api.read("/repos/$repository/milestones/$number", refresh) { IssuesParsing.parseMilestone(it) }

    // older than any change made here, so those stay on top
    private fun <T> demo(value: T) = Loaded(value, 1L, null)

    suspend fun types(repository: String): List<IssueTypeInfo> {
        if (demo) return IssuesDemo.types
        val (owner, name) = repository.split('/')
        val query = "query(\$owner: String!, \$name: String!) { repository(owner: \$owner, name: \$name) { issueTypes(first: 25) { nodes { name color description } } } }"
        return runCatching {
            IssuesParsing.parseTypes(graph.api.query(query, buildJsonObject { put("owner", owner); put("name", name) }, "issues:repoTypes:$repository").value).first
        }.getOrDefault(emptyList())
    }

    suspend fun timeline(repository: String, number: Int, refresh: Boolean): Loaded<List<TimelineEvent>> =
        if (demo) Loaded(IssuesDemo.timeline(), System.currentTimeMillis(), null)
        else graph.api.readAll("/repos/$repository/issues/$number/timeline?per_page=100", refresh, 20) { IssuesParsing.parseTimeline(it) }

    /** scope e.g. `repo:o/r`, several repos, `org:x` */
    suspend fun search(filter: IssueFilter, scope: List<String>, page: Int, refresh: Boolean): Loaded<SearchPage> {
        if (demo) {
            val repository = scope.firstOrNull { it.startsWith("repo:") }?.removePrefix("repo:") ?: "example/reef"
            return Loaded(IssuesDemo.search(filter, repository, page), System.currentTimeMillis(), null)
        }
        suspend fun ask(scope: List<String>): Loaded<SearchPage> {
            val q = URLEncoder.encode(filter.queryIn(scope), "UTF-8")
            val order = if (filter.ownSort) "" else "&sort=${filter.sort.field}&order=${filter.sort.order}"
            val path = "/search/issues?q=$q$order&per_page=$PAGE&page=$page"
            return graph.api.read(path, refresh) { IssuesParsing.parseSearch(it) }
        }
        return try {
            ask(scope)
        } catch (e: GitHubException) {
            // the search does not know old names of renamed repositories, everything else on GitHub does
            val now = if (e.code == 422) scope.map { currentName(it) } else scope
            if (now == scope) throw e
            ask(now)
        }
    }

    private suspend fun currentName(scope: String): String {
        val repository = scope.removePrefix("repo:")
        if (repository == scope || !GitHubLinks.isRepository(repository)) return scope
        return "repo:" + graph.api.read("/repos/$repository", false) { IssuesParsing.parseFullName(it) }.value.ifEmpty { repository }
    }

    /** newest activity first, a number finds itself */
    suspend fun references(repository: String, query: String, issuesOnly: Boolean = false): List<Reference> {
        fun List<IssueRow>.short() = filter { !issuesOnly || !it.isPullRequest }.map { Reference(it.number, it.title, it.state, it.isPullRequest) }
        if (demo) return IssuesDemo.search(IssueFilter(state = StateFilter.ALL, text = query), repository, 1).items.short()
        if (query.isNotEmpty() && query.all { it.isDigit() }) {
            return graph.api.read("/repos/$repository/issues/$query", false) { listOf(IssuesParsing.parseRow(it)) }.value.short()
        }
        val q = URLEncoder.encode("repo:$repository $query in:title".replace("  ", " ") + if (issuesOnly) " is:issue" else "", "UTF-8")
        return graph.api.read("/search/issues?q=$q&sort=updated&order=desc&per_page=8", false) { IssuesParsing.parseSearch(it) }.value.items.short()
    }

    /** title and description as typed, with our own edits that are still on their way */
    suspend fun raw(repository: String, number: Int, refresh: Boolean): Loaded<IssuesParsing.RawIssue> {
        val loaded = if (demo) Demo.thread(repository, number, null).let { Loaded(IssuesParsing.RawIssue(it.title, it.body, "demo", it.author), System.currentTimeMillis(), null) }
        else graph.api.read("/repos/$repository/issues/$number", refresh) { IssuesParsing.parseIssue(it) }
        val edits = graph.outbox.state.value.filter { it.error == null }.mapNotNull { Change.fromTag(it.tag) as? Change.EditThread }.filter { it.repository == repository && it.number == number }
        return loaded.copy(value = edits.fold(loaded.value) { raw, edit -> raw.copy(title = edit.title ?: raw.title, body = edit.body ?: raw.body) })
    }

    /** a box that was just tapped. [commentId] is null for the description */
    data class Tick(val repository: String, val number: Int, val commentId: Long?, val index: Int)

    private val tapped = MutableStateFlow<Set<Tick>>(emptySet())
    val ticking: StateFlow<Set<Tick>> = tapped.asStateFlow()
    private val oneTick = Mutex()

    /** Ticks a box in the text GitHub has now, bots rewrite theirs all the time. [task] and [written] are what was on the screen */
    internal fun tick(box: Tick, task: TaskItem, written: String) {
        if (box in tapped.getAndUpdate { it + box }) return
        graph.scope.launch {
            try {
                oneTick.withLock { sendTick(box, task, written) }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                Snacks.show(Snack(R.string.issues_snack_tick_failed))
            } finally {
                tapped.update { it - box }
            }
        }
    }

    private suspend fun sendTick(box: Tick, task: TaskItem, written: String) {
        fun Change?.newBody(): String? = when (this) {
            is Change.EditComment -> body.takeIf { commentId == box.commentId }
            is Change.EditThread -> body.takeIf { box.commentId == null }
            else -> null
        }
        // an edit of ours on its way is newer than what GitHub has
        val mine = graph.outbox.state.value.filter { it.error == null && it.repository == box.repository && it.number == box.number && Change.fromTag(it.tag).newBody() != null }
        val now = if (demo) written else mine.lastOrNull()?.let { Change.fromTag(it.tag).newBody() } ?: run {
            val path = "/repos/${box.repository}/issues/" + (box.commentId?.let { "comments/$it" } ?: "${box.number}")
            val loaded = graph.api.read(path, refresh = true) { if (box.commentId != null) IssuesParsing.parseComment(it).body else IssuesParsing.parseIssue(it).body }
            if (loaded.stale != null) return Snacks.show(Snack(R.string.issues_snack_tick_failed))
            loaded.value
        }
        val found = TaskList.find(now, task, box.index) ?: return Snacks.show(Snack(R.string.issues_snack_tick_changed))
        val body = TaskList.toggled(now, found)
        // still in their undo time they would go out after this one and take the tick back
        val title = mine.mapNotNull { graph.outbox.cancel(it.id) }.mapNotNull { (Change.fromTag(it.tag) as? Change.EditThread)?.title }.lastOrNull()
        if (box.commentId != null) change(Change.EditComment(box.repository, box.number, box.commentId, body), R.string.issues_snack_comment_saved, undo = false)
        else change(Change.EditThread(box.repository, box.number, title, body), R.string.issues_snack_edit_saved, undo = false)
    }

    /** numbers of the pinned issues. Search answers don't say it */
    suspend fun pinned(repository: String): Set<Int> {
        if (demo) return setOf(10)
        if (!GitHubLinks.isRepository(repository) || graph.session.guest) return emptySet()
        val (owner, name) = repository.split('/')
        val query = "query(\$owner: String!, \$name: String!) { repository(owner: \$owner, name: \$name) { pinnedIssues(first: 10) { nodes { issue { number } } } } }"
        return IssuesParsing.parsePinned(graph.api.query(query, buildJsonObject { put("owner", owner); put("name", name) }, "issues:pinned:$repository").value)
    }

    /** the issue, pull request or discussion with this number, they share one count. null = there is none */
    suspend fun find(repository: String, number: Int): Route? {
        if (demo) return listOf(false, true).flatMap { IssuesDemo.search(IssueFilter(state = StateFilter.ALL, pulls = it), repository, 1).items }
            .firstOrNull { it.number == number }?.let { Route.Thread(repository, number, it.title) }
        try {
            // moved to another repository, it says so itself
            val row = graph.api.read("/repos/$repository/issues/$number", false) { IssuesParsing.parseRow(it) }.value
            return Route.Thread(row.repository.ifEmpty { repository }, row.number, row.title)
        } catch (e: GitHubException) {
            if (e.code != 404 && e.code != 410) throw e
        }
        if (graph.session.guest) return null
        val (owner, name) = repository.split('/')
        val query = "query(\$owner: String!, \$name: String!, \$number: Int!) { repository(owner: \$owner, name: \$name) { discussion(number: \$number) { id } } }"
        return try {
            graph.api.query(query, buildJsonObject { put("owner", owner); put("name", name); put("number", number) }, null)
            PeopleFeature.screen(repository, "discussions", "$number")
        } catch (e: GitHubException) {
            if (e.code != 404) throw e
            null
        }
    }

    /** node id + title, to confirm a duplicate first */
    suspend fun issueRef(repository: String, number: Int): Pair<String, String>? {
        if (demo) return "demo-$number" to IssuesDemo.titleOf(number)
        val (owner, name) = repository.split('/')
        val query = "query(\$owner: String!, \$name: String!, \$number: Int!) { repository(owner: \$owner, name: \$name) { issue(number: \$number) { id title } } }"
        return IssuesParsing.parseNodeId(
            graph.api.query(query, buildJsonObject { put("owner", owner); put("name", name); put("number", number) }, "issues:ref:$repository#$number").value,
        )
    }

    // Changes

    private val undoMillis get() = graph.settings.value.undoSeconds * 1000L

    /** demo: local state only */
    private fun applyDemo(change: Change) {
        val k = key(change.repository, change.number)
        metas.update { all ->
            val state = all[k]?.loaded ?: return@update all
            all + (k to MetaState(state.copy(value = change.apply(state.value))))
        }
        IssuesDemo.apply(change)
        // lists show it like something that was sent
        Freshness.delivered(
            Outbox.Pending(
                java.util.UUID.randomUUID().toString(), Outbox.Kind.REQUEST, repository = change.repository, number = change.number,
                createdAt = System.currentTimeMillis(), notBefore = 0, tag = Change.tag(change),
            ),
        )
    }

    /** sent after the undo window. null in demo mode */
    fun change(change: Change, @StringRes message: Int, args: List<Any> = emptyList(), undo: Boolean = true): Outbox.Pending? {
        if (demo) {
            applyDemo(change)
            Snacks.show(Snack(message, args))
            return null
        }
        val request = change.request()
        val delay = if (undo) undoMillis else 0L
        val pending = graph.outbox.add(
            Outbox.Kind.REQUEST, delay,
            repository = change.repository, number = change.number.takeIf { it > 0 },
            method = request.method, path = request.path, body = request.body,
            idempotent = request.idempotent, tag = Change.tag(change),
        )
        Snacks.show(Snack(message, args, action = if (delay > 0) R.string.undo else null) {
            if (!cancel(pending.id)) Snacks.show(Snack(R.string.too_late_to_undo))
        })
        return pending
    }

    /** not sent after all. What was typed is a draft again. false = too late */
    fun cancel(id: String): Boolean {
        val item = graph.outbox.state.value.firstOrNull { it.id == id } ?: return false
        val drop = { graph.outbox.cancel(id) != null }
        if (item.kind == Outbox.Kind.COMMENT) {
            return takeBack(Drafts.comment(item.repository ?: return drop(), item.number ?: return drop()), item.body.orEmpty(), drop)
        }
        return when (val change = Change.fromTag(item.tag)) {
            is Change.EditThread -> {
                val titleKey = EditDrafts.title(change.repository, change.number)
                val body = { change.body?.let { takeBack(EditDrafts.body(change.repository, change.number), it, drop) } ?: drop() }
                body().also { if (it && change.title != null && graph.drafts.get(titleKey).isBlank()) graph.drafts.put(titleKey, change.title) }
            }
            is Change.EditComment -> takeBack(EditDrafts.comment(change.commentId), change.body, drop)
            is Change.Create -> takeBackIssue(change, drop)
            else -> drop()
        }
    }

    /** what the message on show takes back, and the text it counts with */
    private class Round(val snack: Snack, @StringRes val many: Int, val ids: Set<String>)

    private var round: Round? = null

    /** Undone together. With [many], a text with a number, also those just before while their message still shows: rows swiped one after the other */
    fun changeAll(changes: List<Change>, @StringRes message: Int, args: List<Any> = emptyList(), @StringRes many: Int? = null) {
        if (changes.isEmpty()) return
        if (demo) {
            changes.forEach(::applyDemo)
            Snacks.show(Snack(message, args))
            return
        }
        val ids = graph.outbox.together {
            changes.map { change ->
                val request = change.request()
                graph.outbox.add(
                    Outbox.Kind.REQUEST, undoMillis, repository = change.repository, number = change.number,
                    method = request.method, path = request.path, body = request.body, idempotent = request.idempotent, tag = Change.tag(change),
                ).id
            }
        }
        if (undoMillis == 0L) return Snacks.show(Snack(message, args))
        val before = round?.takeIf { many != null && it.many == many && it.snack === Snacks.current.value?.snack }?.ids.orEmpty()
        // the earlier ones wait as long as the message that takes them back
        val all = (if (before.isEmpty()) before else graph.outbox.hold(before, undoMillis)) + ids
        val snack = Snack(if (many != null && all.size > ids.size) many else message, if (all.size > ids.size) listOf(all.size) else args, R.string.undo) {
            round = null
            if (all.count(::cancel) < all.size) Snacks.show(Snack(R.string.too_late_to_undo))
        }
        round = many?.let { Round(snack, it, all) }
        Snacks.show(snack)
    }

    /** the comment is what links the two on GitHub. With [close] both are undone together */
    fun duplicate(repository: String, number: Int, of: Int, close: Boolean) {
        val change = Change.Close(repository, number, "duplicate")
        val message = if (close) R.string.issues_snack_closed_duplicate else R.string.issues_snack_marked_duplicate
        if (demo) {
            if (close) applyDemo(change)
            Snacks.show(Snack(message))
            return
        }
        val ids = buildList {
            add(graph.outbox.add(Outbox.Kind.COMMENT, undoMillis, repository = repository, number = number, body = "Duplicate of #$of").id)
            if (close) change.request().let { request ->
                add(
                    graph.outbox.add(
                        Outbox.Kind.REQUEST, undoMillis, repository = repository, number = number,
                        method = request.method, path = request.path, body = request.body, idempotent = request.idempotent, tag = Change.tag(change),
                    ).id,
                )
            }
        }
        Snacks.show(Snack(message, action = if (undoMillis > 0) R.string.undo else null) {
            if (ids.count { graph.outbox.cancel(it) != null } < ids.size) Snacks.show(Snack(R.string.too_late_to_undo))
        })
    }

    fun retry(id: String) = graph.outbox.retry(id)

    fun discard(id: String) {
        if (!cancel(id)) Snacks.show(Snack(R.string.too_late_to_undo))
    }

    const val PAGE = 30
    /** a thread shows up to 1000 comments */
    private const val OLDER_PAGES = 9
}
