package io.github.professorengineergit.tentako.features.repos

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import io.github.professorengineergit.tentako.R
import io.github.professorengineergit.tentako.data.AppGraph
import io.github.professorengineergit.tentako.data.Outbox
import io.github.professorengineergit.tentako.ui.Problem
import io.github.professorengineergit.tentako.ui.Snack
import io.github.professorengineergit.tentako.ui.Snacks
import io.github.professorengineergit.tentako.ui.problem
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/** quick typing is merged into one step */
class EditHistory {
    private val undo = ArrayDeque<TextFieldValue>()
    private val redo = ArrayDeque<TextFieldValue>()
    private var last = 0L

    val canUndo get() = undo.isNotEmpty()
    val canRedo get() = redo.isNotEmpty()

    fun record(before: TextFieldValue, now: Long = System.currentTimeMillis()) {
        if (undo.isEmpty() || now - last > 800) {
            undo.addLast(before)
            if (undo.size > 200) undo.removeFirst()
        }
        last = now
        redo.clear()
    }

    /** the next change starts a step of its own */
    fun split() { last = 0 }

    fun clear() {
        undo.clear()
        redo.clear()
    }

    fun undo(current: TextFieldValue): TextFieldValue? = undo.removeLastOrNull()?.also { redo.addLast(current) }
    fun redo(current: TextFieldValue): TextFieldValue? = redo.removeLastOrNull()?.also { undo.addLast(current) }
}

/**
 * Text of one open file. The text is a draft with the blob it started from until GitHub has the commit; when the
 * file changed meanwhile both versions stay reachable and only the person decides which one goes out.
 */
class EditorModel(val repo: String, val ref: String, val path: String, val isNew: Boolean) : ViewModel() {
    enum class Phase { LOADING, PROBLEM, FOLDER, UNSUPPORTED, READY }

    /** what is on GitHub by now while it differs from what the edit started on */
    data class Theirs(val text: String, val sha: String)

    private val graph get() = AppGraph
    private val key = ReposEdits.draftKey(repo, ref, path, isNew)

    var phase by mutableStateOf(Phase.LOADING)
        private set
    var problem by mutableStateOf<Problem?>(null)
        private set
    var value by mutableStateOf(TextFieldValue(""))
        private set
    var name by mutableStateOf("")
        private set
    var theirs by mutableStateOf<Theirs?>(null)
        private set
    /** the version not chosen after a conflict */
    var other by mutableStateOf<String?>(null)
        private set
    var sent by mutableStateOf<String?>(null)
        private set
    /** checking with GitHub before a commit goes out */
    var preparing by mutableStateOf(false)
        private set
    /** last refusal, as a text to show */
    var refusal by mutableStateOf<Refusal?>(null)
        private set
    /** counts up when a commit arrived, so the screen closes */
    var done by mutableIntStateOf(0)
        private set

    data class Refusal(val kind: CommitRefusal, val text: Int, val arg: String? = null)

    val history = EditHistory()
    private var file = EditText("")
    private var original = ""
    private var base: String? = null
    private var loading: Job? = null
    private var saving: Job? = null
    private var watching: Job? = null

    val filePath get() = if (isNew) listOf(path, NewFileName.clean(name)).filter { it.isNotEmpty() }.joinToString("/") else path
    val changed get() = if (isNew) value.text.isNotEmpty() || name.isNotBlank() else phase == Phase.READY && value.text != original
    val locked get() = sent != null || preparing

    /** on every visit: GitHub may have moved on since */
    fun enter() {
        if (sent != null || loading?.isActive == true) return
        if (isNew) {
            if (phase != Phase.READY) openNew()
        } else load()
    }

    /** [refused] = GitHub just turned the commit down, so say something even when the file is still the same */
    fun load(refused: Boolean = false) {
        loading?.cancel()
        if (phase != Phase.READY) phase = Phase.LOADING
        problem = null
        loading = viewModelScope.launch {
            try {
                when (val contents = ReposSource.contents(repo, ref, path, refresh = true).value) {
                    is Contents.Folder -> phase = Phase.FOLDER
                    is Contents.File -> open(contents.blob)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                // an open text stays, GitHub checks the base when it is committed
                if (phase != Phase.READY) {
                    problem = e.problem(graph.context)
                    phase = Phase.PROBLEM
                }
            }
            if (refused && theirs == null && changed) refusal = Refusal(CommitRefusal.CONFLICT, R.string.repos_commit_again)
        }
    }

    private fun openNew() {
        val draft = EditDraft.parse(graph.drafts.get(key), isNew = true)
        name = draft?.name.orEmpty()
        value = TextFieldValue(draft?.text.orEmpty())
        phase = Phase.READY
        val id = draft?.sent ?: return
        if (waiting(id)) watch(id, null)
        // sent before the app was closed: it may have arrived
        else viewModelScope.launch {
            val sha = runCatching { (ReposSource.contents(repo, ref, filePath, refresh = true).value as? Contents.File)?.blob?.sha }.getOrNull()
            if (sha == blobSha(value.text.toByteArray()) && draft.text == value.text) clear()
        }
    }

    private fun open(blob: FileBlob) {
        val remote = blob.bytes?.let(EditText::decode)
        if (remote == null) {
            // the draft stays stored
            phase = Phase.UNSUPPORTED
            return
        }
        val opened = phase == Phase.READY
        val draft = if (opened) current().takeIf { changed || other != null } else EditDraft.parse(graph.drafts.get(key), isNew = false)
        file = remote
        original = remote.text
        when (draftState(draft, remote.text, blob.sha)) {
            DraftState.NONE -> {
                base = blob.sha
                theirs = null
                other = null
                if (value.text != remote.text || !opened) value = TextFieldValue(remote.text)
            }
            DraftState.SAME -> {
                base = blob.sha
                theirs = null
                if (!opened) show(draft!!)
            }
            DraftState.CONFLICT -> {
                if (!opened) show(draft!!)
                base = draft!!.base
                theirs = Theirs(remote.text, blob.sha)
            }
        }
        phase = Phase.READY
        val id = draft?.sent
        if (id != null && waiting(id)) watch(id, null)
        save()
    }

    private fun show(draft: EditDraft) {
        value = TextFieldValue(draft.text)
        other = draft.other
    }

    private fun current() = EditDraft(value.text, base, name, other, sent)

    fun change(next: TextFieldValue) {
        if (next.text == value.text) {
            value = next
            return
        }
        if (locked) return
        history.record(value)
        value = next
        save()
    }

    fun rename(next: String) {
        if (locked) return
        name = next.replace("\n", "")
        if (refusal?.kind == CommitRefusal.EXISTS) refusal = null
        save()
    }

    fun undo() { if (!locked) history.undo(value)?.let { value = it; save() } }
    fun redo() { if (!locked) history.redo(value)?.let { value = it; save() } }

    private fun replace(text: String) {
        history.split()
        history.record(value)
        history.split()
        value = TextFieldValue(text, TextRange(0))
    }

    /** either way the other version stays one tap away until the commit is through */
    fun settle(keepMine: Boolean) {
        val remote = theirs ?: return
        if (locked) return
        other = if (keepMine) remote.text else value.text
        if (!keepMine) replace(remote.text)
        base = remote.sha
        theirs = null
        refusal = null
        save()
    }

    fun swap() {
        val next = other ?: return
        if (locked) return
        other = value.text
        replace(next)
        save()
    }

    fun forgetOther() {
        other = null
        save()
    }

    /** soon after typing, at once when leaving */
    fun save(now: Boolean = false) {
        saving?.cancel()
        saving = null
        if (now) store() else saving = viewModelScope.launch {
            delay(500)
            store()
        }
    }

    private fun store() {
        if (phase != Phase.READY) return
        val keep = changed || other != null || sent != null
        val next = if (keep) current().store() else ""
        if (next != graph.drafts.get(key)) graph.drafts.put(key, next)
    }

    /** null = [ref] itself */
    fun commit(message: String, newBranch: String?) {
        if (locked || theirs != null) return
        val bytes = file.encode(value.text)
        if (bytes.size > ReposEdits.MAX_BYTES) {
            Snacks.show(Snack(R.string.repos_too_large_to_commit))
            return
        }
        refusal = null
        val target = filePath
        if (newBranch == null) {
            ReposEdits.commitFile(repo, ref, target, bytes, base, message)?.let { watch(it.id, null) }
            return
        }
        if (graph.session.demo) {
            Snacks.show(Snack(R.string.repos_demo_not_sent))
            return
        }
        preparing = true
        // not tied to the sheet or the screen
        viewModelScope.launch {
            try {
                val state = ReposSource.commitTarget(repo, ref, source = path.takeIf { !isNew }, target = target.takeIf { isNew }, newBranch = newBranch)
                when (val block = CommitRules.newBranch(state, base)) {
                    null -> ReposEdits.commitToNewBranch(repo, state.repoId, state.head!!, newBranch, target, bytes, message)?.let { watch(it.id, newBranch) }
                    CommitBlock.CHANGED -> load(refused = true)
                    else -> refusal = Refusal(CommitRefusal.OTHER, ReposEdits.blockText(block), if (block == CommitBlock.BRANCH_EXISTS) newBranch else target)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                val why = e.problem(graph.context)
                refusal = Refusal(CommitRefusal.OTHER, why.text, why.arg)
            } finally {
                preparing = false
            }
        }
    }

    /** false = it is on its way already */
    fun takeBack(): Boolean {
        val id = sent ?: return true
        if (graph.outbox.cancel(id) == null) return false
        watching?.cancel()
        sent = null
        refusal = null
        save(now = true)
        return true
    }

    private fun item(id: String): Outbox.Pending? = graph.outbox.state.value.firstOrNull { it.id == id }
    private fun waiting(id: String) = item(id) != null

    // outlives the screen: the draft goes only when GitHub has the commit
    private fun watch(id: String, newBranch: String?) {
        sent = id
        save(now = true)
        watching?.cancel()
        watching = graph.scope.launch {
            while (true) {
                val error = graph.outbox.state.first { items -> items.firstOrNull { it.id == id }.let { it == null || it.error != null } }
                    .firstOrNull { it.id == id }?.error ?: break
                val kind = CommitRefusal.of(error)
                if (kind == CommitRefusal.OTHER) {
                    // stays in the outbox, the person sends it again or takes it back
                    refusal = Refusal(kind, R.string.pending_failed, error)
                    graph.outbox.state.first { items -> items.firstOrNull { it.id == id }?.error == null }
                    refusal = null
                    continue
                }
                graph.outbox.cancel(id)
                sent = null
                save(now = true)
                when (kind) {
                    CommitRefusal.CONFLICT -> if (isNew) refusal = Refusal(kind, R.string.repos_commit_again) else load(refused = true)
                    CommitRefusal.EXISTS -> refusal = if (newBranch != null) Refusal(CommitRefusal.OTHER, R.string.repos_block_branch_exists, newBranch)
                    else Refusal(kind, R.string.repos_block_target_exists, filePath)
                    else -> refusal = Refusal(kind, R.string.repos_refused_protected, ref)
                }
                return@launch
            }
            if (!ReposEdits.delivered(id)) {
                sent = null
                save(now = true)
                return@launch
            }
            clear()
            done++
            if (newBranch == null) Snacks.show(Snack(R.string.repos_committed))
            else Snacks.show(Snack(R.string.repos_committed_branch, listOf(newBranch), R.string.repos_open_pull_request) { openPull?.invoke(ReposEdits.compareUrl(repo, ref, newBranch)) })
        }
    }

    /** set by the screen, the app's link router */
    var openPull: ((String) -> Unit)? = null

    private fun clear() {
        saving?.cancel()
        graph.drafts.put(key, "")
        sent = null
        other = null
        theirs = null
        refusal = null
        name = ""
        value = TextFieldValue("")
        original = ""
        history.clear()
        phase = Phase.LOADING
    }
}
