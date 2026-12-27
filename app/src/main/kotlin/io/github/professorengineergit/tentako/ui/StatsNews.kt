package io.github.professorengineergit.tentako.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.ui.input.pointer.pointerInput
import kotlinx.coroutines.launch
import io.github.professorengineergit.tentako.features.repos.CodeCard
import io.github.professorengineergit.tentako.features.repos.HoursCard
import io.github.professorengineergit.tentako.features.repos.InsightsSource
import io.github.professorengineergit.tentako.features.repos.PulseCard
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import io.github.professorengineergit.tentako.R
import io.github.professorengineergit.tentako.features.people.ActivityCross
import io.github.professorengineergit.tentako.features.people.ContributionGraph
import io.github.professorengineergit.tentako.features.people.ContributionStats

/** once after the update that brought the statistics: those of people, then those of repositories */
@Composable
fun StatsNewsScreen(onDone: () -> Unit, onOpen: () -> Unit) {
    BackHandler(onBack = onDone)
    val pager = rememberPagerState { 2 }
    val scope = rememberCoroutineScope()
    val next: () -> Unit = { if (pager.currentPage == 0) scope.launch { pager.animateScrollToPage(1) } else onOpen() }
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val beside = maxWidth > maxHeight
        Column(Modifier.fillMaxSize().safeDrawingPadding().padding(vertical = 16.dp), Arrangement.spacedBy(12.dp), Alignment.CenterHorizontally) {
            HorizontalPager(pager, Modifier.weight(1f)) { page ->
                if (beside) Row(Modifier.fillMaxSize().padding(horizontal = 24.dp), Arrangement.spacedBy(24.dp), Alignment.CenterVertically) {
                    Picture(page, Modifier.weight(1f).fillMaxHeight())
                    Box(Modifier.weight(1f).verticalScroll(rememberScrollState())) { Words(page) }
                } else Column(Modifier.fillMaxSize().padding(horizontal = 24.dp), Arrangement.spacedBy(20.dp), Alignment.CenterHorizontally) {
                    Words(page)
                    Picture(page, Modifier.weight(1f).widthIn(max = 420.dp).fillMaxWidth())
                }
            }
            Column(Modifier.padding(horizontal = 24.dp).widthIn(max = 480.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Button(next, Modifier.fillMaxWidth().heightIn(min = 56.dp)) {
                    Text(stringResource(if (pager.currentPage == 0) R.string.onb_next else R.string.news_stats_open), style = MaterialTheme.typography.titleMedium)
                }
                TextButton(onDone) { Text(stringResource(R.string.news_done)) }
            }
        }
    }
}

@Composable
private fun Words(page: Int) = Column(Modifier.widthIn(max = 480.dp), Arrangement.spacedBy(8.dp), Alignment.CenterHorizontally) {
    Text(
        stringResource(if (page == 0) R.string.news_stats_title else R.string.news_insights_title),
        style = MaterialTheme.typography.displaySmall, fontWeight = FontWeight.Black, textAlign = TextAlign.Center,
    )
    Text(
        stringResource(if (page == 0) R.string.news_stats_text else R.string.news_insights_text),
        style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center,
    )
}

/** made of the real thing, so it has the right colors and language */
@Composable
private fun Picture(page: Int, modifier: Modifier) = Box(modifier.clearAndSetSemantics {}, Alignment.Center) {
    val surface = MaterialTheme.colorScheme.surface
    Surface(shape = RoundedCornerShape(26.dp), shadowElevation = 6.dp, color = surface, border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)) {
        Box {
            Column(Modifier.wrapContentHeight(Alignment.Top, unbounded = true)) { if (page == 0) Person() else Repository() }
            Box(Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(32.dp).background(Brush.verticalGradient(listOf(surface.copy(alpha = 0f), surface))))
            // only to look at, swipes still turn the page
            Box(Modifier.matchParentSize().pointerInput(Unit) {})
        }
    }
}

@Composable
private fun Person() {
    val example = remember { ContributionStats.demo("coral", null) }
    Column(Modifier.padding(20.dp), Arrangement.spacedBy(20.dp)) {
        ContributionGraph(example.calendar)
        ActivityCross(example)
    }
}

@Composable
private fun Repository() {
    val example = remember { InsightsSource.demo("example/ink") }
    Column(Modifier.padding(bottom = 16.dp)) {
        CodeCard(example.code, soon = false) {}
        HoursCard(example.hours, soon = false) {}
        example.pulse?.let { PulseCard(it) {} }
    }
}
