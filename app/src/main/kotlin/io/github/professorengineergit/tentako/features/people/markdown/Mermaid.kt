package io.github.professorengineergit.tentako.features.people.markdown

/** flowcharts, sequence diagrams, pie charts, drawn natively (no JS). Anything else shows as source */
sealed interface Diagram {
    /** something in the source could not be drawn, so the picture is not the whole truth */
    val partial: Boolean get() = false

    enum class Shape { BOX, ROUND, STADIUM, CIRCLE, DIAMOND, HEXAGON, DATABASE, FLAG }
    enum class Line { SOLID, DOTTED, THICK, NONE }

    data class Node(val id: String, val label: String, val shape: Shape)
    data class Edge(val from: String, val to: String, val label: String?, val line: Line, val arrow: Boolean, val back: Boolean = false)
    data class Flowchart(val horizontal: Boolean, val reversed: Boolean, val nodes: List<Node>, val edges: List<Edge>, override val partial: Boolean = false) : Diagram

    data class Message(val from: String, val to: String, val text: String, val dashed: Boolean, val arrow: Boolean)
    data class Note(val over: List<String>, val text: String)
    data class Sequence(val participants: List<Pair<String, String>>, val steps: List<Any>, override val partial: Boolean = false) : Diagram

    data class Pie(val title: String?, val slices: List<Pair<String, Double>>) : Diagram

    data class Unsupported(val type: String) : Diagram
}

object Mermaid {
    // more than this nobody can read on a phone, and the drawing would outgrow what a canvas can hold
    private const val MAX_SOURCE = 30_000
    private const val MAX_LINE = 2_000
    private const val MAX_NODES = 200
    private const val MAX_EDGES = 400
    private const val MAX_PEOPLE = 30
    private const val MAX_STEPS = 200
    private const val MAX_SLICES = 60
    private const val MAX_LABEL = 200

    fun parse(source: String): Diagram {
        if (source.length > MAX_SOURCE) return Diagram.Unsupported("")
        val lines = source.replace("\r", "").split('\n')
            .map { it.substringBefore("%%").trim() }
            .filter { it.isNotEmpty() }
            .also { all -> if (all.any { it.length > MAX_LINE }) return Diagram.Unsupported("") }
            .dropWhile { it.startsWith("---") || it.startsWith("title:") || it.startsWith("config:") } // front matter, roughly
        val header = lines.firstOrNull() ?: return Diagram.Unsupported("")
        val type = header.substringBefore(' ').lowercase()
        return when (type) {
            "graph", "flowchart" -> flowchart(header, lines.drop(1))
            "sequencediagram" -> sequence(lines.drop(1))
            "pie" -> pie(header, lines.drop(1))
            else -> Diagram.Unsupported(header.substringBefore(' '))
        }
    }

    // Flowcharts

    private val shapes = listOf(
        "([" to "])" to Diagram.Shape.STADIUM, "[[" to "]]" to Diagram.Shape.BOX, "[(" to ")]" to Diagram.Shape.DATABASE,
        "((" to "))" to Diagram.Shape.CIRCLE, "{{" to "}}" to Diagram.Shape.HEXAGON, "[/" to "/]" to Diagram.Shape.BOX,
        "[\\" to "\\]" to Diagram.Shape.BOX, "[/" to "\\]" to Diagram.Shape.BOX, "[\\" to "/]" to Diagram.Shape.BOX,
        "[" to "]" to Diagram.Shape.BOX, "(" to ")" to Diagram.Shape.ROUND, "{" to "}" to Diagram.Shape.DIAMOND,
        ">" to "]" to Diagram.Shape.FLAG,
    )
    private val nodeId = Regex("^[\\p{L}\\p{N}_]+(?:-(?![-.>])[\\p{L}\\p{N}_]+)*")
    // --> --- -.-> ==> <--> --o --x, with optional text "-- text -->" or "-->|text|"
    private val edge = Regex("^\\s*(<?)(-{2,}|-\\.+-|={2,}|~{3})(-?[>ox]?)\\s*(?:\\|([^|]*)\\|)?\\s*")
    private val textEdge = Regex("^\\s*(<?)(--|==|-\\.)\\s+(.+?)\\s+(-{2,}|-?\\.+-|={2,})([>ox]?)\\s*")

    private fun flowchart(header: String, body: List<String>): Diagram {
        val dir = header.split(Regex("\\s+")).getOrNull(1)?.uppercase() ?: "TD"
        val nodes = LinkedHashMap<String, Diagram.Node>()
        val edges = mutableListOf<Diagram.Edge>()
        val skip = setOf("classdef", "class", "style", "linkstyle", "click", "end", "acctitle", "accdescr")
        val groups = setOf("subgraph", "direction")
        var partial = false
        for (statement in body.flatMap(::statements).map { it.trim() }.filter { it.isNotEmpty() }) {
            val word = statement.substringBefore(' ').lowercase()
            if (word in skip || word.substringBefore(':') in skip) continue
            if (word in groups) { partial = true; continue }
            var rest = statement
            var previous: List<String> = emptyList()
            var pendingEdge: Triple<String?, Diagram.Line, Pair<Boolean, Boolean>>? = null
            while (rest.isNotEmpty()) {
                // several nodes joined by "&"
                val group = mutableListOf<String>()
                while (true) {
                    val (node, after) = readNode(rest) ?: break
                    val existing = nodes[node.id]
                    if (existing == null || (node.label != node.id && existing.label == existing.id)) nodes[node.id] = node
                    group += node.id
                    rest = after.trimStart()
                    if (rest.startsWith(":::")) rest = rest.drop(3).dropWhile { it.isLetterOrDigit() || it == '_' }.trimStart()
                    if (rest.startsWith("&")) rest = rest.removePrefix("&").trimStart() else break
                }
                if (group.isEmpty()) { partial = true; break }
                if (nodes.size > MAX_NODES || edges.size + previous.size.toLong() * group.size > MAX_EDGES) return Diagram.Unsupported("flowchart")
                pendingEdge?.let { (label, line, flags) ->
                    for (a in previous) for (b in group) edges += Diagram.Edge(a, b, label, line, flags.first, flags.second)
                }
                previous = group
                val text = textEdge.find(rest)
                val plainEdge = edge.find(rest)
                when {
                    text != null -> {
                        pendingEdge = Triple(text.groupValues[3].trim('"'), lineOf(text.groupValues[4]), (text.groupValues[5] == ">") to (text.groupValues[1] == "<"))
                        rest = rest.substring(text.range.last + 1)
                    }
                    plainEdge != null && plainEdge.value.isNotBlank() -> {
                        val tip = plainEdge.groupValues[3]
                        pendingEdge = Triple(
                            plainEdge.groupValues[4].trim().trim('"').ifEmpty { null },
                            if (plainEdge.groupValues[2] == "~~~") Diagram.Line.NONE else lineOf(plainEdge.groupValues[2]),
                            tip.endsWith(">") to (plainEdge.groupValues[1] == "<"),
                        )
                        rest = rest.substring(plainEdge.range.last + 1)
                    }
                    else -> { if (rest.isNotEmpty()) partial = true; rest = "" }
                }
            }
        }
        if (nodes.isEmpty()) return Diagram.Unsupported("flowchart")
        return Diagram.Flowchart(dir == "LR" || dir == "RL", dir == "BT" || dir == "RL", nodes.values.toList(), edges, partial)
    }

    /** `a --> b; b --> c`, but not the `;` of a label */
    private fun statements(line: String): List<String> {
        if (';' !in line) return listOf(line)
        val out = mutableListOf<String>()
        var start = 0
        var depth = 0
        var quoted = false
        line.forEachIndexed { i, c ->
            when {
                c == '"' -> quoted = !quoted
                quoted -> Unit
                c in "[({" -> depth++
                c in "])}" -> if (depth > 0) depth--
                c == ';' && depth == 0 -> { out += line.substring(start, i); start = i + 1 }
            }
        }
        return out + line.substring(start)
    }

    private fun lineOf(token: String) = when {
        '.' in token -> Diagram.Line.DOTTED
        token.startsWith("=") -> Diagram.Line.THICK
        else -> Diagram.Line.SOLID
    }

    /** `id`, `id[label]`, `id(label)`... at the start of [text] */
    private fun readNode(text: String): Pair<Diagram.Node, String>? {
        val id = nodeId.find(text)?.value ?: return null
        val after = text.substring(id.length)
        for ((pair, shape) in shapes) {
            val (open, close) = pair
            if (!after.startsWith(open)) continue
            val quoted = after.substring(open.length).trimStart().startsWith("\"")
            val end = if (quoted) {
                val q1 = after.indexOf('"', open.length)
                val q2 = after.indexOf('"', q1 + 1)
                if (q2 < 0) -1 else after.indexOf(close, q2 + 1)
            } else after.indexOf(close, open.length)
            if (end < 0) continue
            val label = after.substring(open.length, end).trim().trim('"').let(::cleanLabel)
            return Diagram.Node(id, label, shape) to after.substring(end + close.length)
        }
        return Diagram.Node(id, id, Diagram.Shape.BOX) to after
    }

    private fun cleanLabel(label: String) = label
        .replace(Regex("<br\\s*/?>", RegexOption.IGNORE_CASE), "\n")
        .replace(Regex("</?[a-z][^>]*>", RegexOption.IGNORE_CASE), "")
        .replace("&quot;", "\"").replace("&amp;", "&").replace("&lt;", "<").replace("&gt;", ">")
        .replace(Regex("^`|`$"), "")
        .let(Emoji::replace)
        .let { if (it.length > MAX_LABEL) it.take(MAX_LABEL).trimEnd() + "…" else it }

    // Sequence diagrams

    private val participant = Regex("^(participant|actor)\\s+(\\S+?)(?:\\s+as\\s+(.+))?$", RegexOption.IGNORE_CASE)
    private val message = Regex("^([^-<>:+]+?)\\s*(-{1,2})(>>|>|x|\\))([+-]?)\\s*([^:]+?)\\s*:\\s*(.*)$")
    private val note = Regex("^note\\s+(?:left of|right of|over)\\s+([^:]+):\\s*(.*)$", RegexOption.IGNORE_CASE)

    private fun sequence(body: List<String>): Diagram {
        val people = LinkedHashMap<String, String>()
        val steps = mutableListOf<Any>()
        // no lines or boxes of their own, the messages say the same
        val silent = setOf("autonumber", "activate", "deactivate", "end", "title", "create", "destroy", "link", "links", "acctitle", "accdescr")
        var partial = false
        for (line in body) {
            if (people.size > MAX_PEOPLE || steps.size > MAX_STEPS) return Diagram.Unsupported("sequenceDiagram")
            val p = participant.find(line)
            if (p != null) {
                people.getOrPut(p.groupValues[2]) { cleanLabel(p.groupValues[3].ifBlank { p.groupValues[2] }) }
                continue
            }
            val n = note.find(line)
            if (n != null) {
                val over = n.groupValues[1].split(',').map { it.trim() }.filter { it.isNotEmpty() }
                over.forEach { people.getOrPut(it) { it } }
                steps += Diagram.Note(over, cleanLabel(n.groupValues[2]))
                continue
            }
            val m = message.find(line)
            if (m == null) {
                if (line.substringBefore(' ').substringBefore(':').lowercase() !in silent) partial = true
                continue
            }
            val from = m.groupValues[1].trim()
            val to = m.groupValues[5].trim()
            people.getOrPut(from) { from }
            people.getOrPut(to) { to }
            steps += Diagram.Message(from, to, cleanLabel(m.groupValues[6]), m.groupValues[2] == "--", m.groupValues[3] != ")")
        }
        if (people.isEmpty()) return Diagram.Unsupported("sequenceDiagram")
        if (people.size > MAX_PEOPLE || steps.size > MAX_STEPS) return Diagram.Unsupported("sequenceDiagram")
        return Diagram.Sequence(people.map { it.key to it.value }, steps, partial)
    }

    // Pie charts

    private val slice = Regex("^\"([^\"]+)\"\\s*:\\s*([0-9.]+)$")

    private fun pie(header: String, body: List<String>): Diagram {
        var title = header.substringAfter("title", "").trim().ifEmpty { null }
        val slices = mutableListOf<Pair<String, Double>>()
        for (line in body) {
            if (line.startsWith("title")) { title = line.removePrefix("title").trim(); continue }
            val m = slice.find(line) ?: continue
            val value = m.groupValues[2].toDoubleOrNull() ?: continue
            if (value > 0) slices += m.groupValues[1] to value
        }
        if (slices.isEmpty() || slices.size > MAX_SLICES) return Diagram.Unsupported("pie")
        return Diagram.Pie(title, slices)
    }

    // layout: layers by longest path, order within a layer follows the parents

    /** id -> (layer, position). Back edges ignored to break cycles */
    fun layers(chart: Diagram.Flowchart): Map<String, Pair<Int, Int>> {
        val ids = chart.nodes.map { it.id }
        val out = ids.associateWith { mutableListOf<String>() }
        val incoming = ids.associateWith { mutableListOf<String>() }
        // DFS for back edges so loops don't grow layers forever
        val state = HashMap<String, Int>()
        val forward = mutableListOf<Pair<String, String>>()
        val targets = chart.edges.groupBy({ it.from }, { it.to })
        fun visit(first: String) {
            val path = ArrayDeque<Pair<String, Iterator<String>>>()
            fun enter(n: String) { state[n] = 1; path.addLast(n to targets[n].orEmpty().iterator()) }
            enter(first)
            while (path.isNotEmpty()) {
                val (n, next) = path.last()
                if (!next.hasNext()) { state[n] = 2; path.removeLast(); continue }
                val to = next.next()
                when (state[to]) {
                    null -> { forward += n to to; enter(to) }
                    2 -> forward += n to to
                    else -> Unit // back edge
                }
            }
        }
        ids.forEach { if (state[it] == null) visit(it) }
        forward.distinct().forEach { (a, b) -> out[a]?.add(b); incoming[b]?.add(a) }
        val layer = HashMap<String, Int>()
        val order = ArrayDeque(ids.filter { incoming[it].isNullOrEmpty() })
        val remaining = ids.associateWith { incoming[it]!!.size }.toMutableMap()
        ids.forEach { layer[it] = 0 }
        while (order.isNotEmpty()) {
            val n = order.removeFirst()
            for (m in out[n].orEmpty()) {
                layer[m] = maxOf(layer[m] ?: 0, (layer[n] ?: 0) + 1)
                remaining[m] = remaining[m]!! - 1
                if (remaining[m] == 0) order.addLast(m)
            }
        }
        val byLayer = ids.groupBy { layer[it] ?: 0 }.toSortedMap()
        val position = HashMap<String, Double>()
        val result = HashMap<String, Pair<Int, Int>>()
        for ((l, members) in byLayer) {
            val sorted = members.sortedBy { id ->
                val parents = incoming[id].orEmpty().mapNotNull { position[it] }
                if (parents.isEmpty()) ids.indexOf(id).toDouble() / 1000.0 else parents.average()
            }
            sorted.forEachIndexed { i, id -> position[id] = i.toDouble(); result[id] = l to i }
        }
        return result
    }
}
