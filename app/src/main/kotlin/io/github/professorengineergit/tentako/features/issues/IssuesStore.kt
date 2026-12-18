package io.github.professorengineergit.tentako.features.issues

import androidx.annotation.StringRes
import androidx.core.content.edit
import io.github.professorengineergit.tentako.R
import io.github.professorengineergit.tentako.core.GitHubLinks
import io.github.professorengineergit.tentako.core.ItemState
import io.github.professorengineergit.tentako.core.Loaded
import io.github.professorengineergit.tentako.data.AppGraph
import io.github.professorengineergit.tentako.data.Outbox
import io.github.professorengineergit.tentako.ui.Snack
import io.github.professorengineergit.tentako.ui.Snacks
import java.net.URLEncoder
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/**
 * Loads and caches what the issue screens need beyond the core thread, and sends this feature's
 * changes through the outbox. Pending changes are applied on top of what GitHub said, so the
 * screens show them at once; once sent, the thread details are asked for again.
 */
object IssuesStore {
    private val graph get() = AppGraph
    private val demo get() = graph.session.demo

    fun key(repository: String, number: Int) = "$repository#$number"

    // Who is signed in

    // Kept between launches, so comment menus know "own" comments from the first frame.
    private val prefs by lazy { graph.context.getSharedPreferences("issues_account", android.content.Context.MODE_PRIVATE) }
    private val viewerLogin = MutableStateFlow(if (graph.session.demo) IssuesDemo.VIEWER else prefs.getString("viewer", null))
    val viewer: StateFlow<String?> = viewerLogin.asStateFlow()
    @Volatile private var viewerLoading = false

    /** Forgets who is signed in and what was learned about them, after an account change. */
    fun clear() {
        viewerLogin.value = null
        prefs.edit { remove("viewer") }
        synchronized(permissions) { permissions.clear() }
        metas.value = emptyMap()
    }

    fun loadViewer() {
        if (viewerLogin.value != null || viewerLoading) return
        if (demo) {
            viewerLogin.value = IssuesDemo.VIEWER
            return
        }
        viewerLoading = true
        graph.scope.launch {
            runCatching { graph.api.viewer() }.onSuccess { login ->
                viewerLogin.value = login
                prefs.edit { putString("viewer", login) }
            }
            viewerLoading = false
        }
    }

    private val permissions = mutableMapOf<String, Permission>()

    /** The viewer's access to [repository]; NONE when unknown (then nothing is offered to edit). */
    suspend fun permission(repository: String, refresh: Boolean = false): Permission {
        if (demo) return Permission.ADMIN
        if (!refresh) permissions[repository]?.let { return it }
        return graph.api.read("/repos/$repository", refresh) { IssuesParsing.parsePermission(it) }.value.also { permissions[repository] = it }
    }

    fun knownPermission(repository: String): Permission = if (demo) Permission.ADMIN else permissions[repository] ?: Permission.NONE

    // Thread details

    data class MetaState(val loaded: Loaded<ThreadMeta>? = null, val loading: Boolean = false, val failed: Boolean = false)

    private val metas = MutableStateFlow<Map<String, MetaState>>(emptyMap())

    init {
        // Another account (or the demo) must not see what was cached for the previous one.
        graph.scope.launch {
            graph.session.state.drop(1).collect {
                prefs.edit { remove("viewer") }
                viewerLogin.value = null
                permissions.clear()
                metas.value = emptyMap()
            }
        }
        // Once one of our changes has reached GitHub, show GitHub's version of that thread.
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

    /** All of this feature's changes waiting in the outbox. */
    val allPending: Flow<List<Pair<Outbox.Pending, Change>>> = graph.outbox.state.map { items ->
        items.mapNotNull { p -> Change.fromTag(p.tag)?.let { p to it } }
    }

    /** This feature's changes waiting in the outbox for one thread (or all with [number] null). */
    fun pending(repository: String, number: Int?): Flow<List<Pair<Outbox.Pending, Change>>> = graph.outbox.state.map { items ->
        items.mapNotNull { p -> Change.fromTag(p.tag)?.let { p to it } }
            .filter { (_, c) -> c.repository == repository && (number == null || c.number == number) }
    }

    /** The details with pending changes applied. */
    fun meta(repository: String, number: Int): Flow<MetaState> = combine(metas, pending(repository, number)) { all, pending ->
        val state = all[key(repository, number)] ?: MetaState()
        val loaded = state.loaded ?: return@combine state
        val applied = pending.filter { it.first.error == null }.fold(loaded.value) { meta, (_, change) -> change.apply(meta) }
        state.copy(loaded = loaded.copy(value = applied))
    }

    fun currentMeta(repository: String, number: Int): ThreadMeta? = metas.value[key(repository, number)]?.loaded?.value

    fun loadMeta(repository: String, number: Int, refresh: Boolean) {
        if (!GitHubLinks.isRepository(repository)) return
        val k = key(repository, number)
        if (demo) {
            if (metas.value[k]?.loaded == null) {
                metas.update { it + (k to MetaState(Loaded(IssuesDemo.meta(number), System.currentTimeMillis(), null))) }
            }
            return
        }
        if (metas.value[k]?.loading == true) return
        metas.update { it + (k to (it[k] ?: MetaState()).copy(loading = true, failed = false)) }
        graph.scope.launch {
            try {
                val (owner, name) = repository.split('/')
                val vars = buildJsonObject { put("owner", owner); put("name", name); put("number", number) }
                val loaded = graph.api.query(IssuesParsing.META_QUERY, vars, "issues:meta:$k")
                var meta = IssuesParsing.parseMeta(loaded.value, repository)
                permissions[repository] = meta.permission
                // Newer or scope-dependent parts: a failure there must not hide the rest.
                if (!meta.isPullRequest) {
                    runCatching { graph.api.query(IssuesParsing.RELATIONS_QUERY, vars, "issues:relations:$k") }.getOrNull()?.let { rel ->
                        runCatching { IssuesParsing.parseRelations(rel.value) }.getOrNull()?.let { meta = meta.copy(relations = it) }
                    }
                    runCatching { graph.api.query(IssuesParsing.TYPES_QUERY, vars, "issues:types:$k") }.getOrNull()?.let { types ->
                        runCatching { IssuesParsing.parseTypes(types.value) }.getOrNull()?.let { (all, own) -> meta = meta.copy(types = all, type = own) }
                    }
                }
                runCatching { graph.api.query(IssuesParsing.PROJECTS_QUERY, vars, "issues:projects:$k") }.getOrNull()?.let { projects ->
                    runCatching { IssuesParsing.parseProjects(projects.value) }.getOrNull()?.let { meta = meta.copy(projects = it) }
                }
                metas.update { it + (k to MetaState(Loaded(meta, loaded.fetchedAt, loaded.stale))) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                metas.update { it + (k to (it[k] ?: MetaState()).copy(loading = false, failed = true)) }
            }
        }
    }

    /**
     * The issue a typed "#12", "owner/repo#12" or link points at, for relating it to [repository]'s
     * issue. Null when there is no such issue (or it is a pull request).
     */
    suspend fun findIssue(repository: String, reference: String): RelatedIssue? {
        val (repo, number) = IssueReference.parse(reference, repository) ?: return null
        if (demo) return RelatedIssue("demo-$number", repo, number, "Issue $number", ItemState.OPEN)
        val (owner, name) = repo.split('/')
        val vars = buildJsonObject { put("owner", owner); put("name", name); put("number", number) }
        return runCatching { IssuesParsing.parseFoundIssue(graph.api.query(IssuesParsing.FIND_ISSUE_QUERY, vars, "issues:find:$repo#$number").value) }.getOrNull()
    }

    // Repository lists for the pickers; cached by HTTP, so asking again is cheap.

    suspend fun labels(repository: String, refresh: Boolean = false): List<LabelInfo> =
        if (demo) IssuesDemo.labels else graph.api.readAll("/repos/$repository/labels?per_page=100", refresh, 5) { IssuesParsing.parseLabels(it) }.value

    suspend fun assignable(repository: String, refresh: Boolean = false): List<Person> =
        if (demo) IssuesDemo.people else graph.api.readAll("/repos/$repository/assignees?per_page=100", refresh, 3) { IssuesParsing.parseUsers(it) }.value

    suspend fun milestones(repository: String, refresh: Boolean = false): List<MilestoneInfo> =
        if (demo) IssuesDemo.milestones
        else graph.api.readAll("/repos/$repository/milestones?state=open&sort=due_on&per_page=100", refresh, 2) { IssuesParsing.parseMilestones(it) }.value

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
        else graph.api.readAll("/repos/$repository/issues/$number/timeline?per_page=100", refresh, 5) { IssuesParsing.parseTimeline(it) }

    /** One page of issues matching [filter] within [scope] (e.g. `repo:o/r`, several repos, `org:x`). */
    suspend fun search(filter: IssueFilter, scope: List<String>, page: Int, refresh: Boolean): Loaded<SearchPage> {
        if (demo) {
            val repository = scope.firstOrNull { it.startsWith("repo:") }?.removePrefix("repo:") ?: "example/reef"
            return Loaded(IssuesDemo.search(filter, repository, page), System.currentTimeMillis(), null)
        }
        val q = URLEncoder.encode(filter.queryIn(scope), "UTF-8")
        val path = "/search/issues?q=$q&sort=${filter.sort.field}&order=${filter.sort.order}&per_page=$PAGE&page=$page"
        return graph.api.read(path, refresh) { IssuesParsing.parseSearch(it) }
    }

    suspend fun savedReplies(): List<Snippet> {
        if (demo) return IssuesDemo.savedReplies
        val query = "query { viewer { savedReplies(first: 50) { nodes { id title body } } } }"
        return IssuesParsing.parseSavedReplies(graph.api.query(query, key = "issues:savedReplies").value)
    }

    /** The node id and title of issue [number], to confirm a duplicate before using it. */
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

    /** Demo mode changes only what is shown here. */
    private fun applyDemo(change: Change) {
        val k = key(change.repository, change.number)
        metas.update { all ->
            val state = all[k]?.loaded ?: return@update all
            all + (k to MetaState(state.copy(value = change.apply(state.value))))
        }
        IssuesDemo.apply(change)
    }

    /**
     * Sends [change] after the undo window and says so with [message] and an Undo button.
     * Returns the outbox item, or null in demo mode.
     */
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
            if (graph.outbox.cancel(pending.id) == null) Snacks.show(Snack(R.string.too_late_to_undo))
        })
        return pending
    }

    /** Several changes at once (triage), undone together. */
    fun changeAll(changes: List<Change>, @StringRes message: Int, args: List<Any> = emptyList(), onUndo: () -> Unit = {}) {
        if (changes.isEmpty()) return
        if (demo) {
            changes.forEach(::applyDemo)
            Snacks.show(Snack(message, args))
            return
        }
        val ids = changes.map { change ->
            val request = change.request()
            graph.outbox.add(
                Outbox.Kind.REQUEST, undoMillis, repository = change.repository, number = change.number,
                method = request.method, path = request.path, body = request.body, idempotent = request.idempotent, tag = Change.tag(change),
            ).id
        }
        Snacks.show(Snack(message, args, action = if (undoMillis > 0) R.string.undo else null) {
            val undone = ids.mapNotNull { graph.outbox.cancel(it) }
            if (undone.isNotEmpty()) onUndo()
            if (undone.size < ids.size) Snacks.show(Snack(R.string.too_late_to_undo))
        })
    }

    /** A comment, e.g. "Duplicate of #12". Comments go through the outbox's own never-twice path. */
    fun comment(repository: String, number: Int, body: String, @StringRes message: Int) {
        if (demo) {
            Snacks.show(Snack(message))
            return
        }
        val pending = graph.outbox.add(Outbox.Kind.COMMENT, undoMillis, repository = repository, number = number, body = body)
        Snacks.show(Snack(message, action = if (undoMillis > 0) R.string.undo else null) {
            if (graph.outbox.cancel(pending.id) == null) Snacks.show(Snack(R.string.too_late_to_undo))
        })
    }

    fun retry(id: String) = graph.outbox.retry(id)

    fun discard(id: String) {
        graph.outbox.cancel(id)
    }

    const val PAGE = 30
}
