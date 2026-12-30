package io.github.professorengineergit.tentako.features.people

import io.github.professorengineergit.tentako.background.WatchedRelease
import kotlin.math.ln

sealed interface FeedItem {
    val key: String
    val at: Long
    val repo: String
    val actor: String?

    data class Story(val group: FeedGroup) : FeedItem {
        override val key get() = group.key
        override val at get() = group.first.createdAt
        override val repo get() = group.lead.repo
        override val actor get() = group.lead.actor
    }

    data class Version(val release: WatchedRelease) : FeedItem {
        override val key get() = "r:${release.id}"
        override val at get() = release.publishedAt
        override val repo get() = release.repo
        override val actor get() = null
    }

    /** pushes, branches, bots and what somebody wants less of: one line that opens */
    data class Quiet(val items: List<FeedItem>) : FeedItem {
        // the oldest one, so the row stays the same while newer ones join
        override val key get() = "q:${items.last().key}"
        override val at get() = items.first().at
        override val repo get() = ""
        override val actor get() = null
        val repos get() = items.map { it.repo }.distinct()
    }

    /** everything above is new since the last visit */
    data object CaughtUp : FeedItem {
        override val key get() = "caught-up"
        override val at get() = 0L
        override val repo get() = ""
        override val actor get() = null
    }

    data class Discovery(val find: Find) : FeedItem {
        override val key get() = "d:${find.card.fullName}"
        override val at get() = 0L
        override val repo get() = find.card.fullName
        override val actor get() = null
    }
}

/** What somebody opens, fading over the weeks. Below zero: they want less of it. [lastVisit]: what came later is new to them */
data class Taste(val repos: Map<String, Double> = emptyMap(), val people: Map<String, Double> = emptyMap(), val lastVisit: Long = 0)

/**
 * The order of "For you". First what is new since the last visit, then the rest. Time still counts most: each
 * entry gets some hours on top for what it is worth, and is sorted by that. No Android in here, so it can be tested
 */
object FeedRank {
    /** ranked in pieces, so loading more only ever adds at the end */
    private const val PIECE = 25
    private const val HOUR = 3_600_000L
    /** of what is older than all events */
    private const val TAIL = 100
    /** nightlies: one entry per repository and week */
    private const val SAME_REPO_MS = 7 * 24 * HOUR
    private const val LOOK_AHEAD = 6
    private const val UNWANTED = -24.0
    private const val FIRST_FIND = 6
    private const val NEXT_FIND = 14

    /** [end]: no more events will come. Until then the last, incomplete piece waits. [collapse]: small things into one line */
    fun rank(events: List<FeedEvent>, end: Boolean, own: List<FeedEvent>, releases: List<WatchedRelease>, taste: Taste, me: String, collapse: Boolean = true, shows: (FeedEvent) -> Boolean = { true }): List<FeedItem> {
        val versions = newestOfEach(releases).filter { shows(it.asEvent()) }
        val starred = versions.mapTo(HashSet()) { it.id }
        val pieces = events.distinctBy { it.id }.chunked(PIECE).let { if (end) it else it.filter { piece -> piece.size == PIECE } }
        val out = mutableListOf<FeedItem>()
        var until = Long.MAX_VALUE
        fun add(piece: List<FeedEvent>, from: Long, most: Int = Int.MAX_VALUE) {
            val theirs = piece.filter { shows(it) && !it.actor.equals(me, ignoreCase = true) && !(it.kind == FeedKind.RELEASED && "${it.repo}@${it.target}" in starred) }
            val ours = own.filter { it.createdAt in from until until && shows(it) }
            val stories = (FeedParse.group(theirs) + FeedParse.group(ours)).map(FeedItem::Story)
            val news = versions.filter { it.publishedAt in from until until }.map(FeedItem::Version)
            val (new, known) = (stories + news).sortedByDescending { it.at }.take(most).partition { taste.lastVisit > 0 && it.at > taste.lastVisit }
            for (part in listOf(new, known)) {
                val sorted = part.sortedByDescending { it.at + (worth(it, taste, me) * HOUR).toLong() }
                val quiet = if (collapse) sorted.filter { worth(it, taste, me) < 0 } else emptyList()
                // one is no line to open, and only small things are the news themselves
                val folds = quiet.size > 1 && quiet.size < sorted.size
                val loud = if (folds) sorted - quiet.toSet() else sorted
                if (part === known && part.isNotEmpty() && out.isNotEmpty() && taste.lastVisit > 0 && FeedItem.CaughtUp !in out) out += FeedItem.CaughtUp
                out += mix(loud, out.takeLast(2))
                if (folds) out += FeedItem.Quiet(quiet.sortedByDescending { it.at })
            }
        }
        pieces.forEachIndexed { i, piece ->
            val last = end && i == pieces.lastIndex
            val from = minOf(until, piece.minOf { it.createdAt })
            add(piece, from)
            until = from
            if (last) add(emptyList(), Long.MIN_VALUE, TAIL)
        }
        if (end && pieces.isEmpty()) add(emptyList(), Long.MIN_VALUE, TAIL)
        return out.distinctBy { it.key }
    }

    /** counted from the top, so they stay where they are when more is loaded */
    fun with(items: List<FeedItem>, finds: List<Find>): List<FeedItem> {
        val above = HashSet<String>()
        val left = finds.toMutableList()
        val out = mutableListOf<FeedItem>()
        items.forEachIndexed { i, item ->
            if (i >= FIRST_FIND && (i - FIRST_FIND) % NEXT_FIND == 0) {
                left.removeAll { it.card.fullName.lowercase() in above }
                if (left.isNotEmpty()) out += FeedItem.Discovery(left.removeAt(0))
            }
            out += item
            above += item.repo.lowercase()
        }
        return out
    }

    /** in hours, below zero it goes into the quiet line */
    internal fun worth(item: FeedItem, taste: Taste, me: String): Double {
        val scores = listOf(taste.repos[item.repo.lowercase()] ?: 0.0, item.actor?.let { taste.people[it.lowercase()] } ?: 0.0)
        if (scores.any { it < 0 }) return UNWANTED
        val liked = scores.sumOf { 5 * ln(1 + it) }
        val kind = when (item) {
            is FeedItem.Version -> if (item.release.pre) 3.0 else 12.0
            is FeedItem.Quiet, is FeedItem.Discovery, FeedItem.CaughtUp -> 0.0
            is FeedItem.Story -> {
                val several = 3.0 * (item.group.people.size - 1).coerceAtMost(4)
                val mine = if (item.repo.substringBefore('/').equals(me, ignoreCase = true)) 6.0 else 0.0
                val bot = if (item.actor.orEmpty().endsWith("[bot]")) -14.0 else 0.0
                several + mine + bot + when (item.group.lead.kind) {
                    FeedKind.RELEASED -> 8.0
                    FeedKind.CREATED_REPO, FeedKind.MADE_PUBLIC -> 6.0
                    FeedKind.STARRED, FeedKind.SPONSORED -> 3.0
                    FeedKind.OPENED_PULL, FeedKind.MERGED_PULL, FeedKind.OPENED_ISSUE -> 2.0
                    FeedKind.PUSHED, FeedKind.OTHER -> -4.0
                    FeedKind.CREATED_BRANCH, FeedKind.CREATED_TAG, FeedKind.DELETED_BRANCH, FeedKind.DELETED_TAG -> -10.0
                    else -> 0.0
                }
            }
        }
        return kind + liked.coerceAtMost(18.0)
    }

    /** the same person or repository not three times in a row, if something else is close */
    private fun mix(sorted: List<FeedItem>, before: List<FeedItem>): List<FeedItem> {
        val left = sorted.toMutableList()
        val out = before.toMutableList()
        while (left.isNotEmpty()) {
            val last = out.takeLast(2)
            fun again(item: FeedItem) = last.size == 2 && (last.all { it.repo == item.repo } || item.actor != null && last.all { it.actor == item.actor })
            val at = left.take(LOOK_AHEAD).indexOfFirst { !again(it) }.coerceAtLeast(0)
            out += left.removeAt(at)
        }
        return out.drop(before.size)
    }

    private fun newestOfEach(releases: List<WatchedRelease>): List<WatchedRelease> {
        val shown = HashMap<String, Long>()
        return releases.sortedByDescending { it.publishedAt }.filter { r ->
            val newer = shown[r.repo]
            (newer == null || newer - r.publishedAt > SAME_REPO_MS).also { if (it) shown[r.repo] = r.publishedAt }
        }
    }

    private fun WatchedRelease.asEvent() = FeedEvent(id, FeedKind.RELEASED, repo.substringBefore('/'), null, repo, publishedAt, url)
}

data class NotesPreview(val text: String, val cut: Boolean)

private val COMMENT = Regex("<!--.*?-->", RegexOption.DOT_MATCHES_ALL)
private val PICTURE = Regex("!\\[[^]]*]\\([^)]*\\)|<img[^>]*>")
private val EMPTY_LINK = Regex("\\[\\s*]\\([^)]*\\)")
private val SAYS_NOTHING = Regex("#+\\s*(what.?s (changed|new)|changelog|changes|release notes)\\s*:?\\s*", RegexOption.IGNORE_CASE)

/** the first lines, still as markdown and never ending inside of a block */
internal fun notesPreview(notes: String, lines: Int = 6, chars: Int = 420): NotesPreview {
    val clean = notes.replace("\r\n", "\n").replace(COMMENT, "").replace(PICTURE, "").replace(EMPTY_LINK, "").trim()
    val out = mutableListOf<String>()
    var used = 0
    var cut = false
    for (line in clean.lines()) {
        if (line.isBlank()) { if (out.isNotEmpty()) out += ""; continue }
        if (out.isEmpty() && SAYS_NOTHING.matches(line.trim())) continue
        val start = line.trimStart()
        // code, tables and html need all of their lines
        if (out.count { it.isNotEmpty() } == lines || used >= chars || start.startsWith("```") || start.startsWith("~~~") || start.startsWith("|") || start.startsWith("<")) { cut = true; break }
        val room = chars - used
        if (line.length > room + 40) {
            out += line.take(room).substringBeforeLast(' ').trimEnd('*', '_', '`', '[', '(') + "…"
            cut = true
            break
        }
        out += line
        used += line.length
    }
    while (cut && out.isNotEmpty() && (out.last().isBlank() || out.last().startsWith("#"))) out.removeAt(out.lastIndex)
    return NotesPreview(out.joinToString("\n").trim(), cut)
}
