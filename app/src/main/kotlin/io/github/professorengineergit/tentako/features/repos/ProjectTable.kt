package io.github.professorengineergit.tentako.features.repos

import io.github.professorengineergit.tentako.R
import io.github.professorengineergit.tentako.core.GitHubException
import io.github.professorengineergit.tentako.core.Hosts
import io.github.professorengineergit.tentako.core.ItemState
import io.github.professorengineergit.tentako.core.Label
import io.github.professorengineergit.tentako.core.Loaded
import io.github.professorengineergit.tentako.data.AppGraph
import io.github.professorengineergit.tentako.data.Freshness
import io.github.professorengineergit.tentako.data.Outbox
import io.github.professorengineergit.tentako.ui.Snack
import io.github.professorengineergit.tentako.ui.Snacks
import java.time.LocalDate
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.put

/** [editable]: what the API can change on the project itself, the rest belongs to the issue */
enum class FieldKind(val editable: Boolean = false) {
    TITLE, TEXT(true), NUMBER(true), DATE(true), SINGLE_SELECT(true), ITERATION(true),
    ASSIGNEES, LABELS, MILESTONE, REPOSITORY, REVIEWERS, OTHER,
}

/** [color] as hex without '#'. [detail] = dates of an iteration */
data class FieldOption(val id: String, val name: String, val color: String? = null, val detail: String? = null)

data class ProjectField(val id: String, val name: String, val kind: FieldKind, val options: List<FieldOption> = emptyList())

/** [pick] = option or iteration id */
data class Cell(val text: String, val pick: String? = null, val number: Double? = null, val labels: List<Label> = emptyList())

enum class RowKind { ISSUE, PULL_REQUEST, DRAFT, HIDDEN }

/** [draftId] and [body] only for drafts */
data class ProjectRow(
    val id: String, val title: String, val kind: RowKind, val state: ItemState = ItemState.OPEN,
    val repository: String? = null, val number: Int? = null, val cells: Map<String, Cell> = emptyMap(),
    val draftId: String? = null, val body: String = "",
)

data class ProjectSort(val field: String, val descending: Boolean)

enum class ViewLayout { TABLE, BOARD, ROADMAP }

/** a tab of the project on github.com */
data class ProjectView(
    val id: String, val name: String, val layout: ViewLayout, val filter: String = "", val fields: List<String> = emptyList(),
    val sort: ProjectSort? = null, val groupBy: String? = null, val columnsBy: String? = null,
)

/** [next] set: more rows than were loaded. [unfiltered]: GitHub refused the filter of the view */
data class ProjectTable(
    val id: String, val title: String, val url: String, val canEdit: Boolean, val fields: List<ProjectField>, val views: List<ProjectView>,
    val rows: List<ProjectRow>, val total: Int = rows.size, val next: String? = null, val unfiltered: Boolean = false,
) {
    fun field(id: String?) = fields.firstOrNull { it.id == id }

    /** columns of a view without the title, that one always comes first */
    fun columns(view: ProjectView?): List<ProjectField> {
        val shown = view?.fields.orEmpty().mapNotNull(::field).ifEmpty { fields }
        return shown.filter { it.kind != FieldKind.TITLE && it.kind != FieldKind.OTHER }
    }

    /** what the board has its columns from */
    fun boardField(view: ProjectView?): ProjectField? =
        field(view?.columnsBy)?.takeIf { it.kind == FieldKind.SINGLE_SELECT || it.kind == FieldKind.ITERATION }
            ?: fields.firstOrNull { it.kind == FieldKind.SINGLE_SELECT && it.name.equals("Status", ignoreCase = true) }
            ?: fields.firstOrNull { it.kind == FieldKind.SINGLE_SELECT }
}

object ProjectTables {
    private val json = Json { ignoreUnknownKeys = true }
    private fun JsonElement?.o() = this as? JsonObject
    private fun JsonElement?.a() = (this as? JsonArray).orEmpty()
    private fun JsonElement?.s() = (this as? JsonPrimitive)?.takeIf { it.isString }?.content
    private fun JsonElement?.n() = (this as? JsonPrimitive)?.takeIf { !it.isString }
    private fun JsonObject?.at(vararg path: String): JsonElement? = path.fold(this as JsonElement?) { e, k -> e.o()?.get(k) }

    private const val NAME = "... on ProjectV2FieldCommon { id }"
    private const val OF = "field { $NAME }"
    private const val PEOPLE = "assignees(first: 5) { nodes { login } }"
    private const val ITEM = "number title state repository { nameWithOwner } milestone { title } $PEOPLE labels(first: 8) { nodes { name color } }"
    private const val QUERY = "query(\$id: ID!, \$after: String, \$q: String) { node(id: \$id) { ... on ProjectV2 { id title url viewerCanUpdate " +
        "fields(first: 50) { nodes { ... on ProjectV2FieldCommon { id name dataType } ... on ProjectV2SingleSelectField { options { id name color } } " +
        "... on ProjectV2IterationField { configuration { iterations { id title startDate duration } completedIterations { id title startDate duration } } } } } " +
        "views(first: 20) { nodes { id name layout filter fields(first: 30) { nodes { $NAME } } sortByFields(first: 1) { nodes { direction $OF } } " +
        "groupByFields(first: 1) { nodes { $NAME } } verticalGroupByFields(first: 1) { nodes { $NAME } } } } " +
        "items(first: 100, after: \$after, query: \$q) { totalCount pageInfo { hasNextPage endCursor } nodes { id fieldValues(first: 30) { nodes { " +
        "... on ProjectV2ItemFieldTextValue { text $OF } ... on ProjectV2ItemFieldNumberValue { number $OF } ... on ProjectV2ItemFieldDateValue { date $OF } " +
        "... on ProjectV2ItemFieldSingleSelectValue { optionId name $OF } ... on ProjectV2ItemFieldIterationValue { iterationId title $OF } } } " +
        "content { __typename ... on Issue { $ITEM stateReason } ... on PullRequest { $ITEM isDraft reviewRequests(first: 5) { nodes { requestedReviewer { " +
        "... on User { login } ... on Team { name } } } } } ... on DraftIssue { id title body $PEOPLE } } } } } } }"
    private const val PAGES = 5

    fun parse(body: String): ProjectTable? {
        val p = json.parseToJsonElement(body).o().at("data", "node").o() ?: return null
        val fields = p.at("fields", "nodes").a().mapNotNull { it.o()?.let(::field) }
        return ProjectTable(
            p["id"].s() ?: return null, p["title"].s().orEmpty(), p["url"].s().orEmpty(), p["viewerCanUpdate"].n()?.content == "true", fields,
            p.at("views", "nodes").a().mapNotNull { it.o()?.let(::view) },
            p.at("items", "nodes").a().mapNotNull { it.o()?.let { o -> row(o, fields) } },
            p.at("items", "totalCount").n()?.content?.toIntOrNull() ?: 0,
            p.at("items", "pageInfo", "endCursor").s()?.takeIf { p.at("items", "pageInfo", "hasNextPage").n()?.content == "true" },
        )
    }

    private fun field(o: JsonObject): ProjectField? {
        val kind = FieldKind.entries.firstOrNull { it.name == o["dataType"].s() } ?: FieldKind.OTHER
        val running = o.at("configuration", "iterations").a()
        val iterations = (running + o.at("configuration", "completedIterations").a()).mapNotNull { i ->
            FieldOption(i.o()?.get("id").s() ?: return@mapNotNull null, i.o()?.get("title").s().orEmpty(), detail = span(i.o()?.get("startDate").s(), i.o()?.get("duration").n()?.content?.toLongOrNull()))
        }
        val options = o["options"].a().mapNotNull { x -> FieldOption(x.o()?.get("id").s() ?: return@mapNotNull null, x.o()?.get("name").s().orEmpty(), hex(x.o()?.get("color").s())) }
        return ProjectField(o["id"].s() ?: return null, o["name"].s().orEmpty(), kind, options + iterations)
    }

    private fun span(start: String?, days: Long?): String? {
        val from = runCatching { LocalDate.parse(start) }.getOrNull() ?: return start
        return "$from – ${from.plusDays((days ?: 1).coerceAtLeast(1) - 1)}"
    }

    private fun view(o: JsonObject): ProjectView? {
        val sort = o.at("sortByFields", "nodes").a().firstOrNull().o()
        fun first(name: String) = o.at(name, "nodes").a().firstOrNull().o()?.get("id").s()
        return ProjectView(
            o["id"].s() ?: return null, o["name"].s().orEmpty(),
            when (o["layout"].s()) { "BOARD_LAYOUT" -> ViewLayout.BOARD; "ROADMAP_LAYOUT" -> ViewLayout.ROADMAP; else -> ViewLayout.TABLE },
            o["filter"].s().orEmpty(), o.at("fields", "nodes").a().mapNotNull { it.o()?.get("id").s() },
            sort.at("field", "id").s()?.let { ProjectSort(it, sort?.get("direction").s() == "DESC") }, first("groupByFields"), first("verticalGroupByFields"),
        )
    }

    private fun row(o: JsonObject, fields: List<ProjectField>): ProjectRow? {
        val id = o["id"].s() ?: return null
        val c = o["content"].o()
        val cells = mutableMapOf<String, Cell>()
        for (v in o.at("fieldValues", "nodes").a()) {
            val f = v.o().at("field", "id").s() ?: continue
            val x = v.o()!!
            val number = x["number"].n()?.doubleOrNull
            cells[f] = when {
                number != null -> Cell(plain(number), number = number)
                "date" in x -> Cell(x["date"].s().orEmpty().take(10))
                "optionId" in x -> Cell(x["name"].s().orEmpty(), x["optionId"].s())
                "iterationId" in x -> Cell(x["title"].s().orEmpty(), x["iterationId"].s())
                else -> Cell(x["text"].s().orEmpty())
            }
        }
        // the rest of the columns comes with the issue
        for (f in fields) {
            val cell = when (f.kind) {
                FieldKind.ASSIGNEES -> Cell(c.at("assignees", "nodes").a().mapNotNull { it.o()?.get("login").s() }.joinToString(", "))
                FieldKind.LABELS -> c.at("labels", "nodes").a().mapNotNull { l -> l.o()?.let { Label(it["name"].s().orEmpty(), it["color"].s().orEmpty()) } }.let { Cell(it.joinToString(", ") { l -> l.name }, labels = it) }
                FieldKind.MILESTONE -> Cell(c.at("milestone", "title").s().orEmpty())
                FieldKind.REPOSITORY -> Cell(c.at("repository", "nameWithOwner").s().orEmpty())
                FieldKind.REVIEWERS -> Cell(c.at("reviewRequests", "nodes").a().mapNotNull { r -> r.o().at("requestedReviewer").o()?.let { it["login"].s() ?: it["name"].s() } }.joinToString(", "))
                else -> null
            }
            if (cell != null && cell.text.isNotEmpty()) cells[f.id] = cell
        }
        val kind = when (c?.get("__typename").s()) { null -> RowKind.HIDDEN; "DraftIssue" -> RowKind.DRAFT; "PullRequest" -> RowKind.PULL_REQUEST; else -> RowKind.ISSUE }
        val state = when (c?.get("state").s()) {
            "MERGED" -> ItemState.MERGED
            "CLOSED" -> if (c?.get("stateReason").s() in setOf("NOT_PLANNED", "DUPLICATE")) ItemState.NOT_PLANNED else ItemState.CLOSED
            else -> if (c?.get("isDraft").n()?.content == "true") ItemState.DRAFT else ItemState.OPEN
        }
        return ProjectRow(
            id, c?.get("title").s().orEmpty(), kind, state, c.at("repository", "nameWithOwner").s(), c?.get("number").n()?.content?.toIntOrNull(),
            cells, if (kind == RowKind.DRAFT) c?.get("id").s() else null, if (kind == RowKind.DRAFT) c?.get("body").s().orEmpty() else "",
        )
    }

    fun plain(n: Double): String = java.math.BigDecimal.valueOf(n).stripTrailingZeros().toPlainString()

    // the names GitHub gives its option colours
    private fun hex(name: String?) = when (name) {
        "BLUE" -> "0969da"; "GREEN" -> "1a7f37"; "YELLOW" -> "bf8700"; "ORANGE" -> "bc4c00"
        "RED" -> "cf222e"; "PINK" -> "bf3989"; "PURPLE" -> "8250df"; else -> "6e7781"
    }

    /** [filter] = the one of the view, GitHub applies it itself */
    suspend fun load(id: String, filter: String): Loaded<ProjectTable> {
        if (AppGraph.session.demo) return Loaded(ProjectDemo.table(id), System.currentTimeMillis(), null)
        suspend fun page(q: String, after: String?) = AppGraph.api.query(
            QUERY, buildJsonObject { put("id", id); put("q", q); after?.let { put("after", it) } }, "projects:table:$id:$q:${after.orEmpty()}", partial = true,
        )
        var q = filter
        var first = page(q, null)
        if (q.isNotBlank() && !hasItems(first.value)) { q = ""; first = page(q, null) }
        var table = parse(first.value) ?: refusal(first.value).let { throw GitHubException(if ("resolve" in it) 404 else 422, it) }
        var pages = 1
        while (table.next != null && pages++ < PAGES) {
            val more = parse(page(q, table.next).value) ?: break
            table = table.copy(rows = (table.rows + more.rows).distinctBy { it.id }, next = more.next)
        }
        return Loaded(table.copy(unfiltered = q != filter), first.fetchedAt, first.stale)
    }

    private fun hasItems(body: String) = json.parseToJsonElement(body).o().at("data", "node", "items").o() != null
    private fun refusal(body: String) = json.parseToJsonElement(body).o()?.get("errors").a().firstNotNullOfOrNull { it.o()?.get("message").s() }.orEmpty()

    // changes, all through the outbox

    private const val CELL = "repos:cell:"

    /** what is sent for a new value, null clears the cell. Null result: not a valid value for the field */
    fun value(field: ProjectField, typed: String): JsonObject? = when (field.kind) {
        FieldKind.TEXT -> buildJsonObject { put("text", typed) }
        FieldKind.NUMBER -> number(typed)?.let { buildJsonObject { put("number", it) } }
        FieldKind.DATE -> runCatching { LocalDate.parse(typed) }.getOrNull()?.let { buildJsonObject { put("date", it.toString()) } }
        FieldKind.SINGLE_SELECT -> buildJsonObject { put("singleSelectOptionId", typed) }
        FieldKind.ITERATION -> buildJsonObject { put("iterationId", typed) }
        else -> null
    }

    /** a comma is a decimal point in half the world */
    fun number(typed: String): Double? = typed.trim().replace(',', '.').toDoubleOrNull()?.takeIf { it.isFinite() }

    fun body(project: String, item: String, field: String, value: JsonObject?): String = buildJsonObject {
        put(
            "query",
            if (value == null) "mutation(\$p: ID!, \$i: ID!, \$f: ID!) { clearProjectV2ItemFieldValue(input: {projectId: \$p, itemId: \$i, fieldId: \$f}) { clientMutationId } }"
            else "mutation(\$p: ID!, \$i: ID!, \$f: ID!, \$v: ProjectV2FieldValue!) { updateProjectV2ItemFieldValue(input: {projectId: \$p, itemId: \$i, fieldId: \$f, value: \$v}) { clientMutationId } }",
        )
        put("variables", buildJsonObject { put("p", project); put("i", item); put("f", field); value?.let { put("v", it) } })
    }.toString()

    fun set(table: ProjectTable, row: ProjectRow, field: ProjectField, value: JsonObject?) {
        if (AppGraph.session.demo) return ProjectDemo.set(row.id, field, value)
        val tag = "$CELL${row.id}:${field.id}"
        val outbox = AppGraph.outbox
        outbox.state.value.filter { it.tag == tag }.forEach { outbox.cancel(it.id) }
        send(body(table.id, row.id, field.id, value), tag, R.string.projects_changed, listOf(field.name, row.title.ifEmpty { "–" }))
    }

    /** new without [row] */
    fun saveDraft(table: ProjectTable, row: ProjectRow?, title: String, text: String) {
        if (AppGraph.session.demo) return ProjectDemo.draft(row?.id, title, text)
        val body = buildJsonObject {
            put(
                "query",
                if (row == null) "mutation(\$id: ID!, \$t: String!, \$b: String) { addProjectV2DraftIssue(input: {projectId: \$id, title: \$t, body: \$b}) { clientMutationId } }"
                else "mutation(\$id: ID!, \$t: String!, \$b: String) { updateProjectV2DraftIssue(input: {draftIssueId: \$id, title: \$t, body: \$b}) { clientMutationId } }",
            )
            put("variables", buildJsonObject { put("id", row?.draftId ?: table.id); put("t", title); put("b", text) })
        }.toString()
        send(body, if (row == null) "repos:draft:new:${table.id}" else "repos:draft:${row.id}", if (row == null) R.string.projects_draft_added else R.string.projects_draft_saved, listOf(title), idempotent = row != null)
    }

    private fun send(body: String, tag: String, text: Int, args: List<Any>, idempotent: Boolean = true) {
        val undo = AppGraph.settings.value.undoSeconds * 1000L
        val sent = AppGraph.outbox.add(Outbox.Kind.REQUEST, undo, method = "POST", path = "/graphql", body = body, idempotent = idempotent, tag = tag)
        Snacks.show(
            Snack(text, args, action = if (undo > 0) R.string.undo else null) {
                if (AppGraph.outbox.cancel(sent.id) == null) Snacks.show(Snack(R.string.too_late_to_undo))
            },
        )
    }

    /** the table with what waits here or was sent after it was loaded */
    fun withEdits(table: ProjectTable, waiting: List<Outbox.Pending>, sent: List<Freshness.Delivered>, loadedAt: Long): ProjectTable {
        val edits = (sent.filter { it.at > loadedAt }.map { it.item } + waiting.filter { it.error == null })
            .filter { it.tag?.startsWith(CELL) == true && it.body != null }
            .mapNotNull { json.parseToJsonElement(it.body!!).o()?.get("variables").o() }
        if (edits.isEmpty()) return table
        val byRow = edits.groupBy { it["i"].s() }
        return table.copy(rows = table.rows.map { row ->
            val mine = byRow[row.id] ?: return@map row
            val cells = row.cells.toMutableMap()
            for (e in mine) {
                val f = table.field(e["f"].s()) ?: continue
                val cell = shown(f, e["v"].o())
                if (cell == null) cells.remove(f.id) else cells[f.id] = cell
            }
            row.copy(cells = cells)
        })
    }

    internal fun shown(field: ProjectField, value: JsonObject?): Cell? {
        value ?: return null
        value["number"].n()?.doubleOrNull?.let { return Cell(plain(it), number = it) }
        val pick = value["singleSelectOptionId"].s() ?: value["iterationId"].s()
        if (pick != null) return Cell(field.options.firstOrNull { it.id == pick }?.name.orEmpty(), pick)
        return Cell(value["text"].s() ?: value["date"].s().orEmpty()).takeIf { it.text.isNotEmpty() }
    }

    /** empty cells last, whichever way it is sorted, like on github.com */
    fun sorted(table: ProjectTable, sort: ProjectSort?): List<ProjectRow> {
        val field = table.field(sort?.field) ?: return table.rows
        val order = field.options.withIndex().associate { it.value.id to it.index }
        fun key(row: ProjectRow): Comparable<Any>? {
            val cell = if (field.kind == FieldKind.TITLE) Cell(row.title) else row.cells[field.id]
            val k: Any? = when {
                cell == null || cell.text.isEmpty() && cell.pick == null -> null
                field.kind == FieldKind.NUMBER -> cell.number
                cell.pick != null -> order[cell.pick] ?: Int.MAX_VALUE
                else -> cell.text.lowercase()
            }
            @Suppress("UNCHECKED_CAST")
            return k as Comparable<Any>?
        }
        val (filled, empty) = table.rows.map { it to key(it) }.partition { it.second != null }
        val up = Comparator<Pair<ProjectRow, Comparable<Any>?>> { a, b -> a.second!!.compareTo(b.second!!) }
        return filled.sortedWith(if (sort!!.descending) up.reversed() else up).map { it.first } + empty.map { it.first }
    }

    /** in the order of the field's options, the rows without a value last */
    fun grouped(rows: List<ProjectRow>, field: ProjectField?): List<Pair<Cell?, List<ProjectRow>>> {
        field ?: return listOf(null to rows)
        val groups = rows.groupBy { it.cells[field.id]?.let { c -> c.pick ?: c.text }.orEmpty() }
        val order = field.options.map { it.id }
        return groups.entries.sortedWith(compareBy({ it.key.isEmpty() }, { e -> order.indexOf(e.key).let { if (it < 0) Int.MAX_VALUE else it } }, { it.key.lowercase() }))
            .map { (key, list) -> (if (key.isEmpty()) null else list.first().cells[field.id]) to list }
    }
}

internal object ProjectDemo {
    private val status = ProjectField("f-status", "Status", FieldKind.SINGLE_SELECT, listOf(FieldOption("todo", "Todo", "1a7f37"), FieldOption("doing", "In progress", "bf8700"), FieldOption("done", "Done", "8250df")))
    private val size = ProjectField("f-size", "Size", FieldKind.NUMBER)
    private val due = ProjectField("f-due", "Due", FieldKind.DATE)
    private val sprint = ProjectField("f-sprint", "Sprint", FieldKind.ITERATION, listOf(FieldOption("s1", "Sprint 1", detail = "2026-12-07 – 2026-12-20"), FieldOption("s2", "Sprint 2", detail = "2026-12-21 – 2027-01-03")))
    private val fields = listOf(
        ProjectField("f-title", "Title", FieldKind.TITLE), ProjectField("f-who", "Assignees", FieldKind.ASSIGNEES), status,
        ProjectField("f-labels", "Labels", FieldKind.LABELS), size, due, sprint, ProjectField("f-note", "Note", FieldKind.TEXT), ProjectField("f-repo", "Repository", FieldKind.REPOSITORY),
    )
    private val views = listOf(
        ProjectView("v1", "Board", ViewLayout.BOARD, columnsBy = "f-status"),
        ProjectView("v2", "All fields", ViewLayout.TABLE),
        ProjectView("v3", "By sprint", ViewLayout.TABLE, fields = listOf("f-title", "f-status", "f-size", "f-due"), groupBy = "f-sprint", sort = ProjectSort("f-size", true)),
    )
    private var rows = listOf(
        row("i1", "Render SVG images in markdown", RowKind.ISSUE, ItemState.OPEN, "example/reef", 17, "doing", 5.0, "2027-01-02", "s2", "octavia", Label("bug", "d73a4a")),
        row("i2", "Offline banner", RowKind.PULL_REQUEST, ItemState.DRAFT, "example/reef", 61, "doing", 2.0, null, "s2", "kim", Label("ui", "a2eeef")),
        row("i3", "Cache decoded images", RowKind.ISSUE, ItemState.OPEN, "example/reef", 19, "todo", 3.0, "2027-01-10", null, "", null),
        row("i4", "Add SVG decoder", RowKind.PULL_REQUEST, ItemState.MERGED, "example/ink", 44, "done", 8.0, "2026-12-18", "s1", "octavia, kim", Label("feature", "0e8a16")),
        row("i5", "Write the release notes", RowKind.DRAFT, ItemState.OPEN, null, null, null, null, null, null, "", null),
    )

    private fun row(id: String, title: String, kind: RowKind, state: ItemState, repo: String?, number: Int?, s: String?, n: Double?, d: String?, it: String?, who: String, label: Label?) = ProjectRow(
        id, title, kind, state, repo, number,
        buildMap {
            s?.let { x -> put("f-status", Cell(status.options.first { o -> o.id == x }.name, x)) }
            n?.let { x -> put("f-size", Cell(ProjectTables.plain(x), number = x)) }
            d?.let { x -> put("f-due", Cell(x)) }
            it?.let { x -> put("f-sprint", Cell(sprint.options.first { o -> o.id == x }.name, x)) }
            if (who.isNotEmpty()) put("f-who", Cell(who))
            label?.let { x -> put("f-labels", Cell(x.name, labels = listOf(x))) }
            repo?.let { x -> put("f-repo", Cell(x)) }
        },
        if (kind == RowKind.DRAFT) "d-$id" else null,
    )

    fun table(id: String) = ProjectTable(id, "Roadmap", Hosts.web, true, fields, views, rows)

    fun set(item: String, field: ProjectField, value: JsonObject?) {
        rows = rows.map { r ->
            if (r.id != item) r else ProjectTables.shown(field, value).let { c -> r.copy(cells = if (c == null) r.cells - field.id else r.cells + (field.id to c)) }
        }
    }

    fun draft(item: String?, title: String, text: String) {
        rows = if (item == null) rows + ProjectRow("i${rows.size + 1}", title, RowKind.DRAFT, draftId = "d${rows.size + 1}", body = text)
        else rows.map { if (it.id == item) it.copy(title = title, body = text) else it }
    }
}
