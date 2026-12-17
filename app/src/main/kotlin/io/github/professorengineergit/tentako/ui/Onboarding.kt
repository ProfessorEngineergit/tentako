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
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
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
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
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
import io.github.professorengineergit.tentako.R
import io.github.professorengineergit.tentako.data.AppGraph
import io.github.professorengineergit.tentako.data.LayoutMode
import io.github.professorengineergit.tentako.data.Palette
import io.github.professorengineergit.tentako.data.ThemeMode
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

private class Feature(val icon: ImageVector, val label: Int)

private val FEATURES = listOf(
    Feature(TentakoIcons.IssueOpen, R.string.onb_f_issues),
    Feature(TentakoIcons.PullRequest, R.string.onb_f_pulls),
    Feature(Icons.Outlined.Create, R.string.onb_f_code),
    Feature(TentakoIcons.Checks, R.string.onb_f_actions),
    Feature(TentakoIcons.Inbox, R.string.onb_f_inbox),
    Feature(Icons.Outlined.Person, R.string.onb_f_profile),
)

private class Tip(val icon: ImageVector, val title: Int, val text: Int)

private val TIPS = listOf(
    Tip(Icons.Outlined.Create, R.string.onb_t_layout, R.string.onb_t_layout_text),
    Tip(Icons.Outlined.Notifications, R.string.onb_t_settings, R.string.onb_t_settings_text),
    Tip(TentakoIcons.Checks, R.string.onb_t_widgets, R.string.onb_t_widgets_text),
)

private const val PAGES = 2

/**
 * Two short pages before the sign-in: what you can do, and how to make it yours. Behind them
 * a field of strokes to play with, which the finger pushes around (see [FlowField]).
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class, ExperimentalLayoutApi::class)
@Composable
fun WelcomeScreen(onDone: () -> Unit, modifier: Modifier = Modifier) {
    val pager = rememberPagerState { PAGES }
    val scope = rememberCoroutineScope()
    val haptics = LocalHapticFeedback.current
    val last = pager.currentPage == PAGES - 1
    LaunchedEffect(pager) {
        snapshotFlow { pager.settledPage }.drop(1).collect { haptics.performHapticFeedback(HapticFeedbackType.ContextClick) }
    }
    Box(modifier.fillMaxSize()) {
        FlowField(Modifier.fillMaxSize())
        Column(Modifier.fillMaxSize().padding(horizontal = 16.dp, vertical = 8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Row(Modifier.fillMaxWidth().widthIn(max = 560.dp).padding(start = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    stringResource(R.string.app_name), style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.Black, color = MaterialTheme.colorScheme.primary, modifier = Modifier.weight(1f),
                )
                TextButton(onClick = { haptics.performHapticFeedback(HapticFeedbackType.ContextClick); onDone() }) { Text(stringResource(R.string.onb_skip)) }
            }
            // Open space: this is where the strokes are to be played with.
            Spacer(Modifier.weight(1f))
            Text(
                stringResource(R.string.onb_touch), style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(bottom = 12.dp),
            )
            Surface(
                Modifier.fillMaxWidth().widthIn(max = 560.dp),
                shape = RoundedCornerShape(32.dp),
                color = MaterialTheme.colorScheme.surfaceContainer.copy(alpha = 0.94f),
                tonalElevation = 2.dp,
            ) {
                Column(Modifier.padding(top = 24.dp, bottom = 16.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    HorizontalPager(pager, verticalAlignment = Alignment.Top) { index ->
                        Column(
                            Modifier.fillMaxWidth().padding(horizontal = 24.dp).graphicsLayer {
                                val offset = (pager.currentPage - index) + pager.currentPageOffsetFraction
                                alpha = 1f - kotlin.math.abs(offset).coerceIn(0f, 1f) * 0.7f
                            },
                            verticalArrangement = Arrangement.spacedBy(14.dp),
                        ) {
                            Text(
                                stringResource(if (index == 0) R.string.onb_1_title else R.string.onb_2_title),
                                style = MaterialTheme.typography.headlineLarge, fontWeight = FontWeight.Bold,
                            )
                            if (index == 0) {
                                Text(stringResource(R.string.onb_1_text), color = MaterialTheme.colorScheme.onSurfaceVariant)
                                FeatureChips(pager.currentPage == 0)
                            } else {
                                TipList(pager.currentPage == 1)
                            }
                        }
                    }
                    Row(
                        Modifier.fillMaxWidth().padding(start = 24.dp, end = 16.dp, top = 20.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Row(Modifier.weight(1f), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            repeat(PAGES) { i ->
                                val on = i == pager.currentPage
                                val width by animateDpAsState(if (on) 28.dp else 8.dp, spring(dampingRatio = 0.6f, stiffness = 500f), label = "dot")
                                Box(
                                    Modifier.size(width = width, height = 8.dp).clip(CircleShape)
                                        .background(if (on) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant),
                                )
                            }
                        }
                        Button(
                            onClick = {
                                haptics.performHapticFeedback(HapticFeedbackType.ContextClick)
                                if (last) onDone() else scope.launch { pager.animateScrollToPage(pager.currentPage + 1) }
                            },
                            contentPadding = PaddingValues(horizontal = 28.dp, vertical = 14.dp),
                        ) { Text(stringResource(if (last) R.string.onb_start else R.string.onb_next), style = MaterialTheme.typography.titleMedium) }
                    }
                }
            }
            Spacer(Modifier.height(8.dp))
        }
    }
}

/** What Tentako covers, as small chips that pop in one after another. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun FeatureChips(visible: Boolean) {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        FEATURES.forEachIndexed { i, feature ->
            val show by animateFloatAsState(if (visible) 1f else 0f, spring(dampingRatio = 0.55f, stiffness = 260f), label = "chip")
            val delayed = ((show - i * 0.07f) / 0.65f).coerceIn(0f, 1f)
            Surface(
                shape = RoundedCornerShape(50), color = MaterialTheme.colorScheme.secondaryContainer,
                modifier = Modifier.graphicsLayer { scaleX = 0.7f + 0.3f * delayed; scaleY = 0.7f + 0.3f * delayed; alpha = delayed },
            ) {
                Row(Modifier.padding(horizontal = 12.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Icon(feature.icon, null, Modifier.size(18.dp), tint = MaterialTheme.colorScheme.onSecondaryContainer)
                    Text(stringResource(feature.label), style = MaterialTheme.typography.labelLarge, maxLines = 1)
                }
            }
        }
    }
}

@Composable
private fun TipList(visible: Boolean) {
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        TIPS.forEachIndexed { i, tip ->
            val show by animateFloatAsState(if (visible) 1f else 0f, spring(dampingRatio = 0.7f, stiffness = 220f), label = "tip")
            val delayed = ((show - i * 0.12f) / 0.76f).coerceIn(0f, 1f)
            Surface(
                shape = RoundedCornerShape(24.dp), color = MaterialTheme.colorScheme.surfaceContainerHigh,
                modifier = Modifier.fillMaxWidth().graphicsLayer { alpha = delayed; translationY = (1f - delayed) * 40f },
            ) {
                Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                    Surface(shape = CircleShape, color = MaterialTheme.colorScheme.tertiaryContainer, modifier = Modifier.size(44.dp)) {
                        Box(contentAlignment = Alignment.Center) { Icon(tip.icon, null, tint = MaterialTheme.colorScheme.onTertiaryContainer) }
                    }
                    Column {
                        Text(stringResource(tip.title), style = MaterialTheme.typography.titleSmall)
                        Text(stringResource(tip.text), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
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
