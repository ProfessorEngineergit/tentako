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
}

/** what somebody opens from the feed, fading over the weeks. [lastVisit]: what came later is new to them */
data class Taste(val repos: Map<String, Double> = emptyMap(), val people: Map<String, Double> = emptyMap(), val lastVisit: Long = 0)

/**
 * The order of "For you". Time still counts most: each entry gets some hours on top for what it is worth,
 * and is sorted by that. No Android in here, so it can be tested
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

    /** [end]: no more events will come. Until then the last, incomplete piece waits */
    fun rank(events: List<FeedEvent>, end: Boolean, own: List<FeedEvent>, releases: List<WatchedRelease>, taste: Taste, me: String, shows: (FeedEvent) -> Boolean = { true }): List<FeedItem> {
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
            out += mix((stories + news).sortedByDescending { it.at }.take(most).sortedByDescending { it.at + (worth(it, taste, me) * HOUR).toLong() }, out.takeLast(2))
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

    /** in hours */
    internal fun worth(item: FeedItem, taste: Taste, me: String): Double {
        val liked = 5 * ln(1 + (taste.repos[item.repo.lowercase()] ?: 0.0)) + 5 * ln(1 + (item.actor?.let { taste.people[it.lowercase()] } ?: 0.0))
        val new = if (taste.lastVisit > 0 && item.at > taste.lastVisit) 6.0 else 0.0
        val kind = when (item) {
            is FeedItem.Version -> if (item.release.pre) 3.0 else 12.0
            is FeedItem.Story -> {
                val several = 2.0 * (item.group.people.size - 1).coerceAtMost(4)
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
        return kind + liked.coerceAtMost(18.0) + new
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
