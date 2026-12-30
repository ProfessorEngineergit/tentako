package io.github.professorengineergit.tentako.screenshots

import android.os.Looper
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasScrollToNodeAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeUp
import androidx.lifecycle.ViewModelProvider
import androidx.test.core.app.ActivityScenario
import androidx.compose.material3.Surface
import com.github.takahirom.roborazzi.captureRoboImage
import com.github.takahirom.roborazzi.captureScreenRoboImage
import io.github.professorengineergit.tentako.data.Settings
import io.github.professorengineergit.tentako.features.repos.ProblemState
import io.github.professorengineergit.tentako.ui.Problem
import io.github.professorengineergit.tentako.ui.TentakoTheme
import io.github.professorengineergit.tentako.MainActivity
import io.github.professorengineergit.tentako.R
import io.github.professorengineergit.tentako.data.AppGraph
import io.github.professorengineergit.tentako.ui.MainViewModel
import io.github.professorengineergit.tentako.ui.Onboarding
import io.github.professorengineergit.tentako.ui.Route
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** sheets, editor and lists of a repository, which the main tour does not open */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = "de-w360dp-h740dp-night-xhdpi", application = TestApplication::class)
class RepoShotsTest {
    @get:Rule val compose = createEmptyComposeRule()

    @Before fun setUp() = assumeTrue(System.getProperty("tentako.screenshots") == "true")

    private fun settle() = repeat(20) {
        shadowOf(Looper.getMainLooper()).idle()
        compose.mainClock.advanceTimeBy(100)
    }

    private fun tour(variant: String) {
        compose.mainClock.autoAdvance = false
        AppGraph.session.startDemo()
        Onboarding.finishWelcome()
        Onboarding.finishView()
        Onboarding.finishSetup()
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            fun open(vararg path: String) {
                scenario.onActivity { activity ->
                    val model = ViewModelProvider(activity)[MainViewModel::class.java]
                    model.selectTab(Route.Explore)
                    model.navigate(Route.Screen("repos", path.toList()))
                }
                settle()
            }
            fun text(id: Int) = compose.onAllNodes(hasText(AppGraph.context.getString(id)))[0]
            fun named(id: Int) = compose.onAllNodes(hasContentDescription(AppGraph.context.getString(id)))[0]
            fun shot(name: String) {
                settle()
                captureScreenRoboImage("build/outputs/roborazzi/repos-$variant/$name.png")
            }
            fun back() {
                scenario.onActivity { it.onBackPressedDispatcher.onBackPressed() }
                settle()
            }
            open("example/ink"); shot("repo")
            named(R.string.repos_watch).performClick(); shot("watch")
            back()
            open("example/reef"); shot("repo-not-starred")
            named(R.string.repos_fork).performClick(); shot("fork")
            open("stars")
            compose.onAllNodes(hasText("kelp", substring = true))[0].performTouchInput { longClick(durationMillis = 1500) }; shot("row-menu")
            text(R.string.repos_lists_choose).performClick(); shot("lists")
            open("projects"); shot("projects")
            open("rising"); shot("rising")
            open("bookmarks"); shot("bookmarks")
            open("example/ink", "tree", "main"); shot("code")
            open("example/ink", "blob", "main", "README.md"); shot("file")
            open("example/ink", "edit", "main", "README.md"); shot("editor")
            compose.onAllNodes(hasSetTextAction())[0].performTextInput("Hello\n"); shot("editor-changed")
            compose.onAllNodes(hasContentDescription(AppGraph.context.getString(R.string.repos_commit)) or hasText(AppGraph.context.getString(R.string.repos_commit)))[0].performClick(); shot("commit")
            open("example/ink", "new", "main"); shot("new-file")
            for (list in listOf("commits", "branches", "tags", "pulls", "releases", "contributors", "stargazers", "watchers", "forks")) { open("example/ink", list); shot(list) }
            open("example/ink", "settings"); shot("settings")
            for (page in 2..5) {
                compose.onAllNodes(hasScrollToNodeAction())[0].performTouchInput { swipeUp(durationMillis = 400) }
                shot("settings-$page")
            }
            open("search", "repositories", "ink"); shot("search")
            for (number in listOf("98", "95")) {
                scenario.onActivity { ViewModelProvider(it)[MainViewModel::class.java].navigate(Route.Screen("people", listOf("example/reef", "discussions", number))) }
                settle()
                // the one in the bar, comments have a menu too
                val menus = compose.onAllNodes(hasContentDescription(AppGraph.context.getString(R.string.more)))
                menus[menus.fetchSemanticsNodes().withIndex().minBy { it.value.positionInRoot.y }.index].performClick(); shot("discussion-menu-$number"); back()
            }
            for (kind in listOf("issues", "code", "commits", "discussions", "users")) { open("search", kind, "ink"); shot("search-$kind") }
            open("example/ink", "insights"); shot("insights")
            open("example/ink", "security"); shot("security")
            open("example/ink", "releases", "tag", "v2.1.0"); shot("release")
            open("new"); shot("new-repo")
            open("example/ink", "branches"); named(R.string.repos_new_branch).performClick(); shot("new-branch")
            back()
            open("example/ink", "releases"); named(R.string.repos_new_release).performClick(); shot("new-release")
            back()
            open("example/ink", "commits", "main")
            named(R.string.repos_switch_ref).performClick(); shot("refs")
        }
    }

    /** the ways a repository screen can fail */
    @Test fun problems() {
        val org = "Although you appear to have the correct authorization credentials, the `big-corp` organization has enabled OAuth App access restrictions."
        val all = mapOf(
            "problem-offline" to Problem(R.string.problem_offline), "problem-not-found" to Problem(R.string.problem_not_found),
            "problem-organization" to Problem(R.string.problem_forbidden, org),
        )
        for ((name, problem) in all) captureRoboImage("build/outputs/roborazzi/repos-small/$name.png") {
            TentakoTheme(Settings()) { Surface { ProblemState(problem, onWeb = {}) {} } }
        }
    }

    @Test fun small() = tour("small")
    @Test fun large() {
        RuntimeEnvironment.setFontScale(2f)
        tour("large")
    }
    @Test @Config(qualifiers = "de-w411dp-h860dp-notnight-xhdpi") fun phone() = tour("phone")
    @Test @Config(qualifiers = "de-w800dp-h360dp-land-night-xhdpi") fun landscape() = tour("land")
}
