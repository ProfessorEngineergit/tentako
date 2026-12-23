package io.github.professorengineergit.tentako.features.pulls

/** pending comments follow their lines when someone pushes, or say that they couldn't */
object DraftPlaces {
    /** what [anchor] points at, kept with the comment */
    fun remember(comment: DraftComment, hunks: List<Hunk>, commitId: String): DraftComment {
        val covered = Diff.covered(hunks, comment.anchor)
        if (covered.isEmpty()) return comment.copy(commitId = commitId)
        // a minified file: too much to keep, such a comment asks for its place after a push
        if (covered.sumOf { it.text.length } > 4 * Diff.LONGEST) return comment.copy(commitId = commitId, lines = null, before = null, after = null)
        val around = lines(hunks[covered.first().hunk])
        return comment.copy(
            commitId = commitId, lines = covered.map { it.text },
            before = around.getOrNull(around.indexOf(covered.first()) - 1)?.text, after = around.getOrNull(around.indexOf(covered.last()) + 1)?.text,
        )
    }

    /** every comment written on another commit moves to where its lines are in [files], or stays as it was */
    fun move(draft: ReviewDraft, files: List<FileView>, commitId: String): ReviewDraft {
        if (draft.comments.all { draft.commitOf(it) == commitId && it.lines != null }) return draft
        return draft.copy(comments = draft.comments.map { c ->
            if (draft.commitOf(c) == commitId) {
                // back from the outbox, which only keeps the numbers
                return@map if (c.lines != null) c else files.firstOrNull { it.path == c.path }?.let { remember(c, it.hunks, commitId) } ?: c
            }
            val view = files.firstOrNull { it.path == c.path } ?: files.firstOrNull { it.file.previousFilename == c.path } ?: return@map c.copy(commitId = draft.commitOf(c))
            val anchor = find(c, view.hunks) ?: return@map c.copy(commitId = draft.commitOf(c))
            val moved = c.copy(path = view.path, line = anchor.line, side = anchor.side, startLine = anchor.startLine, startSide = anchor.startSide)
            remember(moved, view.hunks, commitId)
        })
    }

    private fun lines(hunk: Hunk) = hunk.lines.filter { it.kind != LineKind.NOTE }

    /** null unless there is exactly one good place. A comment on the wrong line is worse than one that asks */
    fun find(comment: DraftComment, hunks: List<Hunk>): CommentAnchor? {
        val wanted = comment.lines?.takeIf { it.isNotEmpty() } ?: return null
        class Place(val anchor: CommentAnchor, val sameAround: Boolean)
        val places = ArrayList<Place>()
        for (hunk in hunks) {
            val lines = lines(hunk)
            for (i in 0..lines.size - wanted.size) {
                val end = i + wanted.size - 1
                if (wanted.indices.any { lines[i + it].text != wanted[it] }) continue
                val anchor = anchor(comment, lines[i], lines[end]) ?: continue
                places += Place(anchor, lines.getOrNull(i - 1)?.text == comment.before && lines.getOrNull(end + 1)?.text == comment.after)
            }
        }
        val same = places.filter { it.sameAround }
        return when {
            same.size == 1 -> same.single().anchor
            same.size > 1 -> same.firstOrNull { it.anchor == comment.anchor }?.anchor
            // a lone "}" elsewhere says nothing
            places.size == 1 && wanted.sumOf { line -> line.count(Char::isLetterOrDigit) } >= 4 -> places.single().anchor
            else -> null
        }
    }

    private fun anchor(comment: DraftComment, first: DiffLine, last: DiffLine): CommentAnchor? {
        fun number(line: DiffLine, side: Side) = if (side == Side.LEFT) line.oldNumber else line.newNumber
        val end = number(last, comment.side) ?: return null
        if (comment.startLine == null) return CommentAnchor(end, comment.side)
        val startSide = comment.startSide ?: comment.side
        return CommentAnchor(end, comment.side, number(first, startSide) ?: return null, startSide)
    }

    /** for a comment whose line is gone */
    fun asText(comment: DraftComment): String = buildString {
        append('`').append(comment.path).append("` (").append(listOfNotNull(comment.startLine, comment.line).joinToString("–")).append(")\n")
        comment.lines?.takeLast(5)?.joinToString("\n")?.let { text -> Diff.fence(text).let { append(it).append('\n').append(text).append('\n').append(it).append('\n') } }
        append('\n').append(comment.body)
    }

    /** [ids] become part of the summary */
    fun intoSummary(draft: ReviewDraft, ids: Set<String>): ReviewDraft {
        val (moved, kept) = draft.comments.partition { it.id in ids }
        return draft.copy(comments = kept, summary = (listOf(draft.summary.trim()) + moved.map(::asText)).filter { it.isNotEmpty() }.joinToString("\n\n"))
    }
}
