package io.github.professorengineergit.tentako.screenshots

import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.hasScrollAction
import android.os.Looper
import androidx.activity.ComponentDialog
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.hasScrollToNodeAction
import androidx.lifecycle.ViewModelProvider
import androidx.test.core.app.ActivityScenario
import coil3.ImageLoader
import coil3.SingletonImageLoader
import coil3.annotation.DelicateCoilApi
import coil3.intercept.Interceptor
import coil3.request.ErrorResult
import com.github.takahirom.roborazzi.captureRoboImage
import io.github.professorengineergit.tentako.MainActivity
import io.github.professorengineergit.tentako.R
import io.github.professorengineergit.tentako.core.CheckState
import io.github.professorengineergit.tentako.core.Loaded
import io.github.professorengineergit.tentako.data.AppGraph
import io.github.professorengineergit.tentako.features.pulls.CheckItem
import io.github.professorengineergit.tentako.features.pulls.CommentAnchor
import io.github.professorengineergit.tentako.features.pulls.DiffResume
import io.github.professorengineergit.tentako.features.pulls.DraftComment
import io.github.professorengineergit.tentako.features.pulls.PullInfo
import io.github.professorengineergit.tentako.features.pulls.PullModel
import io.github.professorengineergit.tentako.features.pulls.PullState
import io.github.professorengineergit.tentako.features.pulls.PullsStore
import io.github.professorengineergit.tentako.features.pulls.Side
import io.github.professorengineergit.tentako.ui.MainViewModel
import io.github.professorengineergit.tentako.ui.Onboarding
import io.github.professorengineergit.tentako.ui.Route
import java.io.IOException
import java.util.concurrent.TimeUnit
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowDialog
import org.robolectric.annotation.GraphicsMode

// pull request screens with their sheets, and the card in every state. Like [ScreenshotTest], output in app/build/outputs/roborazzi/pulls
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = "de-w411dp-h891dp-night-hdpi", application = TestApplication::class)
class PullsScreenshotTest {
    @get:Rule val compose = createEmptyComposeRule()

    @OptIn(DelicateCoilApi::class)
    @Before fun setUp() {
        assumeTrue(System.getProperty("tentako.screenshots") == "true")
        // no downloads, and Robolectric's decoder crashes with several at once
        SingletonImageLoader.setUnsafe(
            ImageLoader.Builder(RuntimeEnvironment.getApplication())
                .components { add(Interceptor { chain -> ErrorResult(null, chain.request, IOException("no images in tests")) }) }.build(),
        )
    }

    private lateinit var scenario: ActivityScenario<MainActivity>
    private lateinit var variant: String

    private fun settle() = repeat(20) {
        shadowOf(Looper.getMainLooper()).idleFor(100, TimeUnit.MILLISECONDS)
        compose.mainClock.advanceTimeBy(100)
    }

    private fun session(variant: String, block: () -> Unit) {
        this.variant = variant
        compose.mainClock.autoAdvance = false
        AppGraph.session.startDemo()
        // left by the one before
        DiffResume.forget(PullsStore.account)
        PullsStore.saveReview(null, "example/ink", 42)
        Onboarding.finishWelcome()
        Onboarding.finishView()
        Onboarding.finishSetup()
        ActivityScenario.launch(MainActivity::class.java).use {
            scenario = it
            settle()
            block()
        }
    }

    /** the window in front: a sheet or dialog has its own */
    private fun shoot(name: String) {
        val windows = compose.onAllNodes(isRoot())
        windows[windows.fetchSemanticsNodes().size - 1].captureRoboImage("build/outputs/roborazzi/pulls/$variant/$name.png")
    }

    private fun open(vararg path: String) = go(Route.Screen("pulls", path.toList()))

    private fun go(route: Route) {
        scenario.onActivity { ViewModelProvider(it)[MainViewModel::class.java].apply { selectTab(Route.Inbox); navigate(route) } }
        settle()
    }

    private fun tap(id: Int) {
        var text = ""
        scenario.onActivity { text = it.getString(id) }
        val node = compose.onAllNodes(hasText(text) and hasClickAction())[0]
        runCatching { node.performScrollTo() }
        settle()
        node.performClick()
        settle()
    }

    /** sheets and dialogs are windows of their own, back goes to the one in front */
    private fun back() {
        ShadowDialog.getLatestDialog().let { scenario.onActivity { _ -> it.cancel(); (it as? ComponentDialog)?.onBackPressedDispatcher?.onBackPressed() } }
        settle()
    }

    /** performScrollToNode waits for a clock that stands still here */
    private fun reach(what: SemanticsMatcher) {
        repeat(30) {
            val found = compose.onAllNodes(what).fetchSemanticsNodes().firstOrNull()?.boundsInRoot
            val lists = compose.onAllNodes(hasScrollToNodeAction()).fetchSemanticsNodes()
            val list = lists.lastOrNull() ?: return
            if (found != null && found.height > 0 && found.bottom < list.boundsInRoot.center.y + list.size.height / 4) return
            compose.runOnUiThread { list.config[SemanticsActions.ScrollBy].action?.invoke(0f, list.size.height / 4f) }
            settle()
        }
    }

    private fun card(change: (PullState) -> PullState) {
        scenario.onActivity { ViewModelProvider(it)["pulls:pull:example/ink#42", PullModel::class.java].demoState(change) }
        settle()
    }

    private fun screens() {
        go(Route.Thread("example/ink", 42)); reach(hasText("svg-images")); shoot("card")
        tap(R.string.pulls_merge); shoot("merge")
        card { s -> s.copy(repo = s.repo!!.copy(allowRebase = true)) }
        val hold = compose.onAllNodes(hasScrollAction())
        hold[hold.fetchSemanticsNodes().size - 1].performSemanticsAction(SemanticsActions.ScrollBy) { it(0f, 5000f) }
        settle(); shoot("merge-end"); back()
        open("example/ink", "42", "commits"); shoot("commits")
        open("example/ink", "commit", "5d4c3b2a1f0e9d8c7b6a5f4e3d2c1b0a9f8e7d6c"); shoot("commit")
        open("example/ink", "compare", "main..svg-images"); shoot("compare")
        open("example/ink", "42", "checks"); shoot("checks")
        open("example/ink", "42", "files"); shoot("files")
        reach(hasText("remember(markdown)", substring = true))
        compose.onAllNodes(hasText("remember(markdown)", substring = true))[0].performClick()
        settle(); shoot("composer"); back()
        PullsStore.editReview("example/ink", 42, "3f9a2c1d7e4b5a6c8d9e0f1a2b3c4d5e6f7a8b9c") {
            val at = CommentAnchor(5, Side.RIGHT)
            it.copy(comments = listOf(DraftComment("1", "app/src/main/kotlin/ink/SvgImages.kt", at.line, at.side, body = "Gehört das nicht eher in `Markdown.kt`?")))
        }
        // a low screen scrolled the bar with the button away, a new one has it again
        open("example/ink", "42", "checks")
        open("example/ink", "42", "files")
        // the short word where there is little room
        runCatching { tap(R.string.pulls_finish_review) }.onFailure { tap(R.string.pulls_review) }
        shoot("review"); back()
        open("example/ink", "new", "base=main", "head=svg-images"); shoot("new")
        open("you/ink", "new", "head=svg-images"); shoot("new-fork")
    }

    @Test fun dark() = session("dark", ::screens)

    @Test @Config(qualifiers = "en-w411dp-h891dp-notnight-hdpi") fun light() = session("light", ::screens)

    @Test @Config(qualifiers = "de-w891dp-h411dp-night-hdpi") fun landscape() = session("landscape", ::screens)

    @Test @Config(qualifiers = "de-w360dp-h800dp-night-hdpi") fun font200() {
        RuntimeEnvironment.setFontScale(2f)
        session("font200", ::screens)
    }

    @Test @Config(qualifiers = "de-w1200dp-h800dp-night-hdpi") fun tablet() = session("tablet", ::screens)

    @Test @Config(qualifiers = "de-w411dp-h1500dp-night-hdpi") fun states() = session("states") { cards() }

    @Test @Config(qualifiers = "en-w411dp-h1500dp-notnight-hdpi") fun statesLight() = session("states-light") { cards() }

    private fun cards() {
        val green = listOf(CheckItem("build", CheckState.SUCCESS, "success", null, null, null, null))
        fun checks(vararg states: CheckState) = states.mapIndexed { i, s -> CheckItem("c$i", s, null, null, null, null, null) }
        fun state(checks: List<CheckItem> = green, change: (PullInfo) -> PullInfo): (PullState) -> PullState =
            { s -> s.copy(pull = Loaded(change(s.pull!!.value), 0, null), checks = checks) }
        val clean = { p: PullInfo -> p.copy(mergeableState = "clean", draft = false, open = true, merged = false, mergeable = true) }
        val all = listOf(
            "failing" to { s: PullState -> s },
            "ready" to state(change = clean),
            "pending" to state(checks(CheckState.SUCCESS, CheckState.PENDING, CheckState.QUEUED, CheckState.SKIPPED), clean),
            "approval" to state(checks(CheckState.SUCCESS, CheckState.ACTION_REQUIRED), clean),
            "conflicts" to state { clean(it).copy(mergeable = false, mergeableState = "dirty") },
            "behind" to state { clean(it).copy(mergeableState = "behind") },
            "blocked" to state { clean(it).copy(mergeableState = "blocked", autoMerge = true) },
            "draft" to state { clean(it).copy(draft = true, autoMerge = false) },
            "merged" to state { clean(it).copy(open = false, merged = true, autoMerge = false) },
            "closed" to state { clean(it).copy(open = false, autoMerge = false) },
            "long" to state { clean(it).copy(autoMerge = false, headRepo = "someone-with-a-long-name/ink", headLabel = "someone-with-a-long-name:feature/render-svg-images-in-markdown-properly", stacked = true) },
        )
        go(Route.Thread("example/ink", 42))
        for ((name, change) in all) {
            card(change)
            shoot(name)
        }
    }
}
