package io.github.professorengineergit.tentako.features

import androidx.annotation.StringRes
import androidx.compose.runtime.Composable
import io.github.professorengineergit.tentako.core.Comment
import io.github.professorengineergit.tentako.core.Thread
import io.github.professorengineergit.tentako.features.actions.ActionsFeature
import io.github.professorengineergit.tentako.features.copilot.CopilotFeature
import io.github.professorengineergit.tentako.features.issues.IssuesFeature
import io.github.professorengineergit.tentako.features.people.PeopleFeature
import io.github.professorengineergit.tentako.features.pulls.PullsFeature
import io.github.professorengineergit.tentako.features.repos.ReposFeature
import io.github.professorengineergit.tentako.ui.MainViewModel

/**
 * One area of GitHub (pull requests, repositories, Actions...). Each feature lives in its own
 * package with its own screens, strings, demo data and tests, and plugs in here. That keeps
 * features independent, so people can work on them side by side.
 */
interface Feature {
    /** Short and stable; part of saved navigation. */
    val id: String

    /**
     * A screen of this feature. [path] is the feature's own address, for example
     * `["owner/repo", "tree", "main", "src"]`. An empty path is the feature's start screen.
     */
    @Composable
    fun Screen(path: List<String>, main: MainViewModel)

    /**
     * The path of a native screen for a github.com link, or null to leave it to others (and
     * finally the web). [parts] are the link's path segments, already split and decoded.
     */
    fun route(parts: List<String>, query: Map<String, String>): List<String>? = null

    /** Extra content in an issue or pull request, below its description. */
    @Composable
    fun ThreadSection(thread: Thread, main: MainViewModel) {}

    /** Entries for the issue or pull request's overflow menu. */
    fun threadActions(thread: Thread): List<Action> = emptyList()

    /** Entries for a comment's menu. */
    fun commentActions(thread: Thread, comment: Comment): List<Action> = emptyList()

    /** Extra content under a comment, such as reactions. */
    @Composable
    fun CommentFooter(thread: Thread, comment: Comment, main: MainViewModel) {}
}

/**
 * A menu entry. It either runs at once ([run]) or opens a bottom sheet ([sheet]) that calls
 * `dismiss` when done.
 */
class Action(
    @StringRes val label: Int,
    val sheet: (@Composable (dismiss: () -> Unit) -> Unit)? = null,
    val run: (MainViewModel) -> Unit = {},
)

object Features {
    val all: List<Feature> = listOf(PullsFeature, IssuesFeature, ReposFeature, ActionsFeature, PeopleFeature, CopilotFeature)

    fun byId(id: String): Feature? = all.firstOrNull { it.id == id }
}
