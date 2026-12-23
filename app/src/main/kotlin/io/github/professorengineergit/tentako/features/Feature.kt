package io.github.professorengineergit.tentako.features

import androidx.annotation.StringRes
import androidx.compose.runtime.Composable
import io.github.professorengineergit.tentako.core.Comment
import io.github.professorengineergit.tentako.core.Thread
import io.github.professorengineergit.tentako.features.actions.ActionsFeature
import io.github.professorengineergit.tentako.features.copilot.CopilotFeature
import io.github.professorengineergit.tentako.features.issues.IssuesFeature
import io.github.professorengineergit.tentako.features.more.MoreFeature
import io.github.professorengineergit.tentako.features.people.PeopleFeature
import io.github.professorengineergit.tentako.features.pulls.PullsFeature
import io.github.professorengineergit.tentako.features.repos.ReposFeature
import io.github.professorengineergit.tentako.ui.MainViewModel

/** One area of GitHub. Each feature is its own package (screens, strings, demo data, tests) and plugs in here. */
interface Feature {
    /** part of saved navigation, keep stable */
    val id: String

    /** [path] e.g. `["owner/repo", "tree", "main", "src"]`, empty = start screen */
    @Composable
    fun Screen(path: List<String>, main: MainViewModel)

    /** null = leave it to other features or the web. [parts] already split and decoded. */
    fun route(parts: List<String>, query: Map<String, String>): List<String>? = null

    /** brings what [path] shows first onto the phone, somebody is about to open it. [all]: also what comes after, data is free */
    suspend fun preload(path: List<String>, all: Boolean) {}

    /** whether [preload] knows this page */
    fun preloads(path: List<String>): Boolean = false

    /** below the description */
    @Composable
    fun ThreadSection(thread: Thread, main: MainViewModel) {}

    fun threadActions(thread: Thread): List<Action> = emptyList()

    fun commentActions(thread: Thread, comment: Comment): List<Action> = emptyList()

    @Composable
    fun CommentFooter(thread: Thread, comment: Comment, main: MainViewModel) {}

    /** wraps the comment text, e.g. to fold hidden comments. first feature that changes it wins. */
    @Composable
    fun CommentBody(thread: Thread, comment: Comment, body: @Composable () -> Unit): Boolean = false

    /** more items in the conversation, sorted in by [Entry.time] */
    @Composable
    fun entries(thread: Thread, main: MainViewModel): List<Entry> = emptyList()

    /** a notice instead of the comment box, null = may comment */
    @Composable
    fun commentBlock(thread: Thread): String? = null
}

class Entry(val time: Long, val key: String, val content: @Composable () -> Unit)

/** Either runs [run] directly or opens [sheet], which calls `dismiss` when done. */
class Action(
    @StringRes val label: Int,
    val sheet: (@Composable (dismiss: () -> Unit) -> Unit)? = null,
    /** takes something away for good */
    val danger: Boolean = false,
    val run: (MainViewModel) -> Unit = {},
)

object Features {
    val all: List<Feature> = listOf(PullsFeature, IssuesFeature, ReposFeature, ActionsFeature, MoreFeature, PeopleFeature, CopilotFeature)

    fun byId(id: String): Feature? = all.firstOrNull { it.id == id }
}
