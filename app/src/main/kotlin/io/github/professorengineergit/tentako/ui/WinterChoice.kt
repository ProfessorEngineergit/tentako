package io.github.professorengineergit.tentako.ui

import io.github.professorengineergit.tentako.data.Settings
import androidx.compose.runtime.CompositionLocalProvider
import androidx.activity.compose.BackHandler
import androidx.annotation.DrawableRes
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PageSize
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.coerceAtMost
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.lerp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.professorengineergit.tentako.R
import io.github.professorengineergit.tentako.data.AppGraph
import io.github.professorengineergit.tentako.data.WinterMode
import kotlin.math.abs
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.launch

private const val SHAPE = 1080f / 2180f

@DrawableRes
private fun WinterMode.picture(): Int = when (this) {
    WinterMode.OFF -> R.drawable.winter_off
    WinterMode.NORMAL -> R.drawable.winter_normal
    WinterMode.LOTS -> R.drawable.winter_lots
    WinterMode.ULTRA -> R.drawable.winter_ultra
}

private fun WinterMode.text(): Int = when (this) {
    WinterMode.OFF -> R.string.winter_off_text
    WinterMode.NORMAL -> R.string.winter_normal_text
    WinterMode.LOTS -> R.string.winter_lots_text
    WinterMode.ULTRA -> R.string.winter_ultra_text
}

/** once after an update in winter. The level in the middle is on right away, the snow behind it shows that */
@Composable
fun WinterChoiceScreen(onDone: () -> Unit, onOpen: () -> Unit) {
    val settings by AppGraph.settings.state.collectAsStateWithLifecycle()
    // it is about the snow, also on New Year
    CompositionLocalProvider(LocalSettings provides settings.copy(winter = settings.winter.copy(newYear = false))) { Choice(settings, onDone, onOpen) }
}

@Composable
private fun Choice(settings: Settings, onDone: () -> Unit, onOpen: () -> Unit) {
    BackHandler(onBack = onDone)
    val pager = rememberPagerState((settings.winter.mode ?: WinterMode.NORMAL).ordinal) { WinterMode.entries.size }
    val haptics = LocalHapticFeedback.current
    val feel = rememberFeel()
    LaunchedEffect(pager) {
        snapshotFlow { pager.currentPage }.drop(1).collect { page ->
            if (WinterMode.entries[page] == WinterMode.ULTRA) feel.play(Moments.flurry) else haptics.performHapticFeedback(HapticFeedbackType.SegmentTick)
            AppGraph.settings.update { it.copy(winter = it.winter.with(WinterMode.entries[page])) }
        }
    }
    val powder = remember { PowderState() }
    val ultra = settings.winter.mode == WinterMode.ULTRA
    BoxWithConstraints(if (ultra) Modifier.fillMaxSize().powder(powder) else Modifier.fillMaxSize()) {
        if (settings.winter.mode != WinterMode.OFF) Snowfall(Modifier.fillMaxSize(), count = 70)
        if (maxWidth > maxHeight) Row(Modifier.fillMaxSize().safeDrawingPadding().padding(16.dp), Arrangement.spacedBy(16.dp), Alignment.CenterVertically) {
            Pictures(pager, Modifier.weight(1f).fillMaxHeight())
            Column(Modifier.weight(1f).verticalScroll(rememberScrollState()), Arrangement.spacedBy(12.dp), Alignment.CenterHorizontally) {
                Headline()
                Level(pager)
                Buttons(onDone, onOpen)
            }
        } else Column(Modifier.fillMaxSize().safeDrawingPadding().padding(vertical = 12.dp), Arrangement.spacedBy(16.dp), Alignment.CenterHorizontally) {
            Headline()
            Pictures(pager, Modifier.weight(1f).fillMaxWidth())
            Level(pager)
            Buttons(onDone, onOpen)
        }
        if (ultra) {
            Frost(Modifier.matchParentSize())
            PowderLayer(powder, Modifier.matchParentSize())
        }
    }
}

@Composable
private fun Headline() = Text(
    stringResource(R.string.winter_new_title), Modifier.padding(horizontal = 24.dp).padding(top = 20.dp),
    style = MaterialTheme.typography.displaySmall, fontWeight = FontWeight.Black, textAlign = TextAlign.Center,
)

@Composable
private fun Pictures(pager: PagerState, modifier: Modifier) = BoxWithConstraints(modifier) {
    val scope = rememberCoroutineScope()
    val width = (maxHeight * SHAPE).coerceAtMost(maxWidth * 0.62f)
    HorizontalPager(
        pager, Modifier.fillMaxSize(), contentPadding = PaddingValues(horizontal = (maxWidth - width) / 2), pageSize = PageSize.Fixed(width),
        pageSpacing = 14.dp, beyondViewportPageCount = 3,
    ) { page ->
        val here = page == pager.currentPage
        Box(Modifier.fillMaxSize(), Alignment.Center) {
            Surface(
                shape = RoundedCornerShape(26.dp), shadowElevation = 6.dp,
                border = BorderStroke(if (here) 3.dp else 1.dp, if (here) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant),
                modifier = Modifier.width(width).semantics { selected = here }.graphicsLayer {
                    val away = abs(pager.currentPage - page + pager.currentPageOffsetFraction).coerceAtMost(1f)
                    val scale = lerp(1f, 0.88f, away)
                    scaleX = scale
                    scaleY = scale
                    alpha = lerp(1f, 0.6f, away)
                }.clickable { scope.launch { pager.animateScrollToPage(page) } },
            ) {
                Image(painterResource(WinterMode.entries[page].picture()), stringResource(WinterMode.entries[page].title()), Modifier.fillMaxWidth(), contentScale = ContentScale.FillWidth)
            }
        }
    }
}

@Composable
private fun Level(pager: PagerState) {
    val mode = WinterMode.entries[pager.currentPage]
    Column(Modifier.padding(horizontal = 24.dp).widthIn(max = 480.dp), Arrangement.spacedBy(4.dp), Alignment.CenterHorizontally) {
        Text(stringResource(mode.title()), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
        // two lines are always there, so the pictures don't jump
        Text(
            stringResource(mode.text()), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center, minLines = 2,
        )
    }
}

@Composable
private fun Buttons(onDone: () -> Unit, onOpen: () -> Unit) = Column(Modifier.padding(horizontal = 24.dp).widthIn(max = 480.dp), horizontalAlignment = Alignment.CenterHorizontally) {
    Text(stringResource(R.string.winter_new_hint), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
    Button(onDone, Modifier.fillMaxWidth().padding(top = 12.dp).heightIn(min = 56.dp)) { Text(stringResource(R.string.news_done), style = MaterialTheme.typography.titleMedium) }
    TextButton(onOpen) { Text(stringResource(R.string.winter_new_details)) }
}
