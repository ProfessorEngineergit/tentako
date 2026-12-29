package io.github.professorengineergit.tentako.features.issues

import io.github.professorengineergit.tentako.ui.fadingEdges
import androidx.compose.runtime.remember
import io.github.professorengineergit.tentako.ui.Snacks
import io.github.professorengineergit.tentako.ui.Snack
import io.github.professorengineergit.tentako.data.AppGraph
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.runtime.LaunchedEffect
import android.content.ClipboardManager
import android.content.ClipData
import androidx.annotation.StringRes
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SuggestionChip
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.professorengineergit.tentako.R
import io.github.professorengineergit.tentako.features.repos.RepoIcons
import io.github.professorengineergit.tentako.ui.LocalStateColors
import io.github.professorengineergit.tentako.ui.softFieldColors
import io.github.professorengineergit.tentako.ui.stateIcon
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay

/** what the bar below a text puts around or in front of it */
internal enum class Mark(@StringRes val label: Int, val icon: ImageVector) {
    BOLD(R.string.issues_mark_bold, IssueIcons.Bold),
    ITALIC(R.string.issues_mark_italic, IssueIcons.Italic),
    CODE(R.string.issues_mark_code, RepoIcons.Code),
    LINK(R.string.issues_mark_link, IssueIcons.Link),
    QUOTE(R.string.issues_mark_quote, IssueIcons.Quote),
    LIST(R.string.issues_mark_list, IssueIcons.Bullets),
    TASKS(R.string.issues_mark_tasks, IssueIcons.Tasks),
    HEADING(R.string.issues_mark_heading, IssueIcons.Heading),
}

/** a second time takes it away again */
internal fun TextFieldValue.marked(mark: Mark): TextFieldValue = when (mark) {
    Mark.BOLD -> around("**")
    Mark.ITALIC -> around("_")
    Mark.CODE -> if ('\n' in text.substring(selection.min, selection.max)) fenced() else around("`")
    Mark.LINK -> linked()
    Mark.QUOTE -> inFront("> ", Regex("> ?"))
    Mark.LIST -> inFront("- ", Regex("[-*+] (?!\\[[ xX]] )"), Regex("[-*+] \\[[ xX]] "))
    Mark.TASKS -> inFront("- [ ] ", Regex("[-*+] \\[[ xX]] "), Regex("[-*+] "))
    Mark.HEADING -> inFront("### ", Regex("#{1,6} "))
}

private fun TextFieldValue.around(mark: String): TextFieldValue {
    val from = selection.min
    val to = selection.max
    val n = mark.length
    if (text.startsWith(mark, to) && from >= n && text.startsWith(mark, from - n)) {
        return TextFieldValue(text.removeRange(to, to + n).removeRange(from - n, from), TextRange(from - n, to - n))
    }
    return TextFieldValue(text.take(from) + mark + text.substring(from, to) + mark + text.drop(to), TextRange(from + n, to + n))
}

private fun TextFieldValue.fenced(): TextFieldValue {
    val from = selection.min
    val open = (if (from == 0 || text[from - 1] == '\n') "" else "\n") + "```\n"
    val inside = text.substring(from, selection.max).trimEnd('\n')
    val rest = text.drop(selection.max)
    return TextFieldValue(text.take(from) + open + inside + "\n```" + (if (rest.startsWith("\n")) "" else "\n") + rest, TextRange(from + open.length, from + open.length + inside.length))
}

/** the part still to be typed is selected */
private fun TextFieldValue.linked(): TextFieldValue {
    val from = selection.min
    val inside = text.substring(from, selection.max)
    val before = text.take(from)
    val after = text.drop(selection.max)
    if (inside.startsWith("https://") || inside.startsWith("http://")) return TextFieldValue("$before[]($inside)$after", TextRange(from + 1))
    val at = from + inside.length + 3
    return TextFieldValue("$before[$inside](url)$after", if (inside.isEmpty()) TextRange(from + 1) else TextRange(at, at + 3))
}

/** every selected line. [instead] is a mark that this one replaces */
private fun TextFieldValue.inFront(mark: String, same: Regex, instead: Regex? = null): TextFieldValue {
    val from = text.lastIndexOf('\n', selection.min - 1) + 1
    val to = text.indexOf('\n', selection.max).let { if (it < 0) text.length else it }
    val lines = text.substring(from, to).split('\n')
    val off = lines.all { it.isBlank() || same.matchesAt(it, 0) } && lines.any { it.isNotBlank() }
    val next = lines.map { line ->
        when {
            off -> line.replaceFirst(Regex("^(?:${same.pattern})"), "")
            line.isBlank() && lines.size > 1 -> line
            same.matchesAt(line, 0) -> line
            else -> mark + (instead?.let { line.replaceFirst(Regex("^(?:${it.pattern})"), "") } ?: line)
        }
    }
    val first = next.first().length - lines.first().length
    val all = next.sumOf { it.length } - lines.sumOf { it.length }
    val start = (selection.min + first).coerceAtLeast(from)
    return TextFieldValue(text.take(from) + next.joinToString("\n") + text.drop(to), TextRange(start, (selection.max + all).coerceAtLeast(start)))
}

private val listLine = Regex("^(\\s*)(?:([-*+]) (\\[[ xX]] )?|(\\d{1,9})([.)]) |(> ))(.*)$")

/** Return in a list starts the next entry, in an empty entry it ends the list */
internal fun continued(before: TextFieldValue, after: TextFieldValue): TextFieldValue {
    val at = after.selection.start
    if (!before.selection.collapsed || !after.selection.collapsed || at == 0 || after.text.length != before.text.length + 1) return after
    if (after.text[at - 1] != '\n' || before.selection.start != at - 1 || after.text.removeRange(at - 1, at) != before.text) return after
    val from = before.text.lastIndexOf('\n', at - 2) + 1
    val match = listLine.find(before.text.substring(from, at - 1)) ?: return after
    val (indent, bullet, box, number, dot, quote, words) = match.destructured
    if (words.isBlank()) return TextFieldValue(after.text.removeRange(from, at), TextRange(from))
    val mark = indent + when {
        bullet.isNotEmpty() -> "$bullet " + if (box.isEmpty()) "" else "[ ] "
        number.isNotEmpty() -> "${number.toLong() + 1}$dot "
        else -> quote
    }
    return TextFieldValue(after.text.take(at) + mark + after.text.drop(at), TextRange(at + mark.length))
}

/** `@na` or `#12` in front of the cursor */
internal data class Ask(val sign: Char, val query: String, val start: Int)

internal fun TextFieldValue.ask(): Ask? {
    if (!selection.collapsed) return null
    val end = selection.start
    var at = end - 1
    while (at >= 0 && (text[at].isLetterOrDigit() || text[at] == '-')) at--
    if (at < 0 || (text[at] != '@' && text[at] != '#') || end - at > 40) return null
    if (at > 0 && !text[at - 1].isWhitespace() && text[at - 1] !in "([{>*_\"',;:") return null
    val query = text.substring(at + 1, end)
    // more likely the start of a heading
    if (text[at] == '#' && query.isEmpty() && (at == 0 || text[at - 1] == '\n')) return null
    return Ask(text[at], query, at)
}

internal fun TextFieldValue.answered(ask: Ask, with: String): TextFieldValue {
    val rest = text.drop(selection.start)
    val put = ask.sign + with + if (rest.firstOrNull()?.isWhitespace() == true) "" else " "
    return TextFieldValue(text.take(ask.start) + put + rest, TextRange(ask.start + ask.sign.toString().length + with.length + 1))
}

/** at the cursor, each on lines of its own */
internal fun TextFieldValue.placed(added: List<String>): TextFieldValue {
    val (next, at) = Attachments.placed(text, selection.max, added)
    return TextFieldValue(next, TextRange(at))
}

/** lets buttons outside of a [MarkdownField] write at its cursor */
internal class FieldEdit {
    var edit: (((TextFieldValue) -> TextFieldValue) -> Unit)? = null

    /** at the end of [text] while there is no field, as in the preview */
    fun change(text: String, onText: (String) -> Unit, how: (TextFieldValue) -> TextFieldValue) =
        edit?.invoke(how) ?: onText(how(TextFieldValue(text, TextRange(text.length))).text)
}

/** beginnings first, then the rest that contains it */
internal fun matching(people: List<String>, query: String, me: String?): List<String> = people.distinctBy { it.lowercase() }
    .filter { it != me && it.contains(query, ignoreCase = true) }
    .sortedBy { if (it.startsWith(query, ignoreCase = true)) 0 else 1 }.take(8)

/**
 * A text field for Markdown: a bar for the common marks, lists that go on by themselves, people after @ and issues after #.
 * [known] are the people closest at hand, e.g. those who wrote in the thread.
 */
@Composable
internal fun MarkdownField(
    text: String, onText: (String) -> Unit, placeholder: String, repository: String,
    /** opens the page on the website, for files that only go up there. No default, it was forgotten too often */
    onWeb: (() -> Unit)?, modifier: Modifier = Modifier,
    minLines: Int = 1, marks: Boolean = true, soft: Boolean = false, known: List<String> = emptyList(),
    /** the cursor waits at the end of the text */
    focus: Boolean = false,
    enabled: Boolean = true,
    /** false where the button for files is somewhere else */
    attach: Boolean = true,
    outside: FieldEdit? = null,
) {
    var value by rememberSaveable(stateSaver = TextFieldValue.Saver) { mutableStateOf(TextFieldValue(text, TextRange(text.length))) }
    // written from outside: a saved reply, an undo
    if (value.text != text) value = TextFieldValue(text, TextRange(text.length))
    val set = { next: TextFieldValue ->
        value = next
        if (next.text != text) onText(next.text)
    }
    val edit = { change: (TextFieldValue) -> TextFieldValue -> set(change(value)) }
    if (outside != null) {
        SideEffect { outside.edit = edit }
        DisposableEffect(outside) { onDispose { outside.edit = null } }
    }
    Column(modifier, verticalArrangement = Arrangement.spacedBy(4.dp)) {
        // in a sheet the text scrolls by itself so that the buttons stay, a page scrolls as a whole
        val asked = remember { FocusRequester() }
        if (focus) LaunchedEffect(Unit) { asked.requestFocus() }
        val field = (if (soft) Modifier.weight(1f, fill = false).fillMaxWidth() else Modifier.fillMaxWidth()).focusRequester(asked)
        val hint: @Composable () -> Unit = { Text(placeholder) }
        if (soft) TextField(value, { set(continued(value, it)) }, field, enabled = enabled, placeholder = hint, minLines = minLines, shape = MaterialTheme.shapes.extraLarge, colors = softFieldColors())
        else OutlinedTextField(value, { set(continued(value, it)) }, field, enabled = enabled, placeholder = hint, minLines = minLines, shape = MaterialTheme.shapes.large)
        value.ask()?.let { ask -> Suggestions(ask, repository, known) { set(value.answered(ask, it)) } }
        // the first sign lines up with the edge of the field
        val scroll = rememberScrollState()
        if (marks && enabled) Row(Modifier.offset(x = if (soft) 0.dp else (-14).dp).fillMaxWidth().fadingEdges(scroll).horizontalScroll(scroll)) {
            if (attach) AttachButton(repository, text, edit, onWeb)
            Mark.entries.forEach { mark ->
                IconButton(onClick = { set(value.marked(mark)) }) {
                    Icon(mark.icon, stringResource(mark.label), Modifier.size(20.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
    }
}

internal fun copyForWeb(text: String) {
    AppGraph.context.getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText("text", text))
    Snacks.show(Snack(R.string.copied_for_web))
}

@Composable
private fun Suggestions(ask: Ask, repository: String, known: List<String>, onPick: (String) -> Unit) {
    val me by IssuesStore.viewer.collectAsState()
    val people by produceState(known, repository, known, ask.sign) {
        if (ask.sign == '@') value = known + orNothing { IssuesStore.assignable(repository) }.map { it.login }
    }
    val issues by produceState(emptyList<Reference>(), repository, ask) {
        if (ask.sign != '#') return@produceState
        // the search only allows so many questions a minute
        delay(350)
        value = orNothing { IssuesStore.references(repository, ask.query) }
    }
    val row = Modifier.fillMaxWidth()
    val gap = Arrangement.spacedBy(8.dp)
    if (ask.sign == '@') LazyRow(row, horizontalArrangement = gap) {
        items(matching(people, ask.query, me), key = { it }) { login ->
            SuggestionChip(onClick = { onPick(login) }, label = { Text(login) }, icon = { Avatar(Change.avatarOf(login), 20.dp) })
        }
    } else LazyRow(row, horizontalArrangement = gap) {
        items(issues, key = { it.number }) { issue ->
            SuggestionChip(
                onClick = { onPick(issue.number.toString()) },
                label = { Text("#${issue.number} ${issue.title}", Modifier.widthIn(max = 240.dp), maxLines = 1, overflow = TextOverflow.Ellipsis) },
                icon = { Icon(stateIcon(issue.state, issue.isPullRequest), null, Modifier.size(18.dp), tint = LocalStateColors.current.of(issue.state, issue.isPullRequest)) },
            )
        }
    }
}

/** only a help while typing, no reason to complain */
private suspend fun <T> orNothing(load: suspend () -> List<T>): List<T> = try {
    load()
} catch (e: CancellationException) {
    throw e
} catch (_: Exception) {
    emptyList()
}
