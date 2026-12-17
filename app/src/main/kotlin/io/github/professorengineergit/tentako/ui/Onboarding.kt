package io.github.professorengineergit.tentako.ui

import android.Manifest
import android.content.Context
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Create
import androidx.compose.material.icons.outlined.Notifications
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.professorengineergit.tentako.R
import io.github.professorengineergit.tentako.data.AppGraph
import io.github.professorengineergit.tentako.data.LayoutMode
import io.github.professorengineergit.tentako.data.Palette
import io.github.professorengineergit.tentako.data.ThemeMode
import kotlin.math.abs
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.launch

/**
 * Remembers whether the first-run screens were seen. People who already used the app before these
 * screens existed (they have a session but no record) skip the set-up.
 */
object Onboarding {
    private lateinit var prefs: android.content.SharedPreferences
    private val welcomedFlow = MutableStateFlow(true)
    private val setupFlow = MutableStateFlow(true)
    val welcomed: StateFlow<Boolean> = welcomedFlow.asStateFlow()
    val setupDone: StateFlow<Boolean> = setupFlow.asStateFlow()

    fun init(context: Context, signedIn: Boolean) {
        prefs = context.getSharedPreferences("onboarding", Context.MODE_PRIVATE)
        val known = prefs.contains("welcomed")
        welcomedFlow.value = if (known) prefs.getBoolean("welcomed", false) else signedIn
        setupFlow.value = if (prefs.contains("setup")) prefs.getBoolean("setup", false) else signedIn
    }

    fun finishWelcome() { prefs.edit().putBoolean("welcomed", true).apply(); welcomedFlow.value = true }
    fun finishSetup() { prefs.edit().putBoolean("setup", true).apply(); setupFlow.value = true }

    /** After signing out the next person gets the full tour again, but not the welcome pages. */
    fun resetSetup() { prefs.edit().putBoolean("setup", false).apply(); setupFlow.value = false }
}

private class WelcomePage(val title: Int, val text: Int)

private val PAGES = listOf(
    WelcomePage(R.string.onb_1_title, R.string.onb_1_text),
    WelcomePage(R.string.onb_2_title, R.string.onb_2_text),
    WelcomePage(R.string.onb_3_title, R.string.onb_3_text),
)

/**
 * The first thing people see, before signing in: a swarm of strokes that keeps forming GitHub
 * symbols and scatters under the finger (see [SwarmScene]), and three short pages on why this app exists. Not skippable: it is short,
 * and it is the app's first impression.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun WelcomeScreen(onDone: () -> Unit, modifier: Modifier = Modifier) {
    val pager = rememberPagerState { PAGES.size }
    val scope = rememberCoroutineScope()
    val haptics = LocalHapticFeedback.current
    val last = pager.currentPage == PAGES.lastIndex
    var touched by rememberSaveable { mutableStateOf(false) }
    val colors = MaterialTheme.colorScheme
    val gradient = Brush.linearGradient(listOf(colors.primary, colors.tertiary))
    LaunchedEffect(pager) {
        snapshotFlow { pager.settledPage }.drop(1).collect { haptics.performHapticFeedback(HapticFeedbackType.SegmentTick) }
    }
    BoxWithConstraints(modifier.fillMaxSize().background(colors.background)) {
        val wide = maxWidth > maxHeight
        SwarmScene(
            Modifier.fillMaxSize(),
            centerFraction = if (wide) 0.4f else 0.27f,
            onTouched = { touched = true },
        )
        // The text sits on a soft fade, so the strokes pass behind it without hurting legibility.
        Box(
            Modifier.align(Alignment.BottomCenter).fillMaxWidth().fillMaxHeight(0.5f)
                .background(Brush.verticalGradient(0f to Color.Transparent, 0.35f to colors.background.copy(alpha = 0.88f), 1f to colors.background)),
        )
        Column(
            Modifier.fillMaxSize().safeDrawingPadding().padding(horizontal = 24.dp, vertical = 12.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(
                stringResource(R.string.app_name).lowercase(),
                style = MaterialTheme.typography.titleLarge.copy(brush = gradient, letterSpacing = 6.sp),
                fontWeight = FontWeight.Black,
                modifier = Modifier.padding(top = 8.dp),
            )
            Spacer(Modifier.weight(1f))
            val hint by animateFloatAsState(if (touched) 0f else 1f, tween(600), label = "hint")
            Text(
                stringResource(R.string.onb_touch), style = MaterialTheme.typography.labelLarge,
                color = colors.onSurfaceVariant, modifier = Modifier.graphicsLayer { alpha = hint }.padding(bottom = 20.dp),
            )
            Column(Modifier.widthIn(max = 560.dp).fillMaxWidth()) {
                HorizontalPager(pager, verticalAlignment = Alignment.Bottom, pageSpacing = 24.dp) { index ->
                    val page = PAGES[index]
                    Column(
                        Modifier.fillMaxWidth().graphicsLayer {
                            val offset = ((pager.currentPage - index) + pager.currentPageOffsetFraction).coerceIn(-1f, 1f)
                            alpha = 1f - abs(offset) * 0.8f
                            translationX = offset * size.width * 0.25f
                        },
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Text(
                            stringResource(page.title),
                            style = MaterialTheme.typography.displaySmall.copy(brush = gradient, lineHeight = 44.sp),
                            fontWeight = FontWeight.Black,
                        )
                        Text(stringResource(page.text), style = MaterialTheme.typography.bodyLarge, color = colors.onSurfaceVariant)
                    }
                }
                Row(Modifier.fillMaxWidth().padding(top = 28.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Row(Modifier.weight(1f), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        repeat(PAGES.size) { i ->
                            val on = i == pager.currentPage
                            val width by animateDpAsState(if (on) 32.dp else 10.dp, spring(dampingRatio = 0.55f, stiffness = 500f), label = "dot")
                            Box(Modifier.size(width = width, height = 10.dp).clip(CircleShape).background(if (on) colors.primary else colors.outlineVariant))
                        }
                    }
                    Button(
                        onClick = {
                            haptics.performHapticFeedback(HapticFeedbackType.ContextClick)
                            if (last) onDone() else scope.launch { pager.animateScrollToPage(pager.currentPage + 1) }
                        },
                        shapes = ButtonDefaults.shapes(),
                        modifier = Modifier.height(64.dp),
                        contentPadding = PaddingValues(horizontal = 32.dp),
                    ) { Text(stringResource(if (last) R.string.onb_start else R.string.onb_next), style = MaterialTheme.typography.titleMedium) }
                }
            }
        }
    }
}

/** After the first sign-in (or the demo): look, layout and notifications, each skippable by Done. */
@Composable
fun SetupScreen(onDone: () -> Unit, modifier: Modifier = Modifier) {
    val settings by AppGraph.settings.state.collectAsState()
    val context = LocalContext.current
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (!granted) Snacks.show(Snack(R.string.permission_denied))
    }
    Column(
        modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(20.dp),
    ) {
        Column(Modifier.widthIn(max = 560.dp).fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(20.dp)) {
            Text(stringResource(R.string.onb_setup_title), style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.SemiBold)
            Text(stringResource(R.string.onb_setup_text), color = MaterialTheme.colorScheme.onSurfaceVariant)

            Text(stringResource(R.string.layout_title), style = MaterialTheme.typography.titleMedium)
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                LayoutMode.entries.forEach { mode ->
                    val selected = settings.layout == mode
                    Column(
                        Modifier.clip(RoundedCornerShape(16.dp)).selectable(selected, role = Role.RadioButton) {
                            AppGraph.settings.update { it.copy(layout = mode) }
                        }.padding(4.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Surface(
                            shape = RoundedCornerShape(16.dp),
                            color = if (selected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainerHigh,
                        ) { LayoutPreview(mode, Modifier.padding(10.dp).size(width = 52.dp, height = 92.dp)) }
                        Spacer(Modifier.height(4.dp))
                        Text(
                            stringResource(layoutName(mode)), style = MaterialTheme.typography.labelMedium, maxLines = 1,
                            color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                        )
                    }
                }
            }
            Text(stringResource(R.string.onb_layout_hint), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)

            Text(stringResource(R.string.onb_look), style = MaterialTheme.typography.titleMedium)
            Choices(ThemeMode.entries, settings.theme, { when (it) {
                ThemeMode.SYSTEM -> R.string.onb_theme_system; ThemeMode.LIGHT -> R.string.onb_theme_light; ThemeMode.DARK -> R.string.onb_theme_dark
            } }) { v -> AppGraph.settings.update { it.copy(theme = v) } }
            Choices(Palette.entries, settings.palette, { when (it) {
                Palette.WALLPAPER -> R.string.onb_palette_wallpaper; Palette.GITHUB -> R.string.onb_palette_github; Palette.TENTAKO -> R.string.onb_palette_tentako
            } }) { v -> AppGraph.settings.update { it.copy(palette = v) } }

            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Icon(Icons.Outlined.Notifications, null)
                Text(stringResource(R.string.onb_notify), style = MaterialTheme.typography.titleMedium)
            }
            Text(stringResource(R.string.onb_notify_text), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Choices(listOf(0, 30, 60), settings.backgroundMinutes.let { if (it in listOf(0, 30, 60)) it else 30 }, {
                when (it) { 0 -> R.string.onb_notify_off; 30 -> R.string.onb_notify_30; else -> R.string.onb_notify_60 }
            }) { v ->
                AppGraph.settings.update { it.copy(backgroundMinutes = v) }
                if (v > 0 && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) permission.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
            Text(stringResource(R.string.onb_later), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Button(onClick = onDone, modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.onb_done)) }
        }
    }
}

@Composable
private fun <T> Choices(options: List<T>, selected: T, label: (T) -> Int, onSelect: (T) -> Unit) {
    SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
        options.forEachIndexed { i, option ->
            SegmentedButton(
                selected = option == selected, onClick = { onSelect(option) },
                shape = SegmentedButtonDefaults.itemShape(i, options.size),
            ) { Text(stringResource(label(option)), maxLines = 1) }
        }
    }
}
