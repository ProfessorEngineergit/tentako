package io.github.professorengineergit.tentako.ui

import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.runtime.setValue
import androidx.compose.runtime.getValue
import androidx.compose.ui.text.style.LineBreak
import androidx.compose.runtime.remember
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.platform.LocalDensity
import io.github.professorengineergit.tentako.data.Session
import io.github.professorengineergit.tentako.background.BackgroundSync
import io.github.professorengineergit.tentako.background.checkNow
import androidx.compose.foundation.layout.width
import androidx.compose.ui.draw.drawWithContent
import android.Manifest
import android.content.Context
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.animateFloatAsState
import io.github.professorengineergit.tentako.widget.WidgetShow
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.activity.compose.BackHandler
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.TextButton
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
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

/** Whether first-run screens were seen. Users from before these existed (session, no record) skip setup. */
object Onboarding {
    private lateinit var prefs: android.content.SharedPreferences
    private val welcomedFlow = MutableStateFlow(true)
    private val setupFlow = MutableStateFlow(true)
    private val newsFlow = MutableStateFlow(true)
    private val winterFlow = MutableStateFlow(true)
    val welcomed: StateFlow<Boolean> = welcomedFlow.asStateFlow()

    /** the pick between the winters was made, or there was no older version to come from */
    val winterSeen: StateFlow<Boolean> = winterFlow.asStateFlow()
    private val statsFlow = MutableStateFlow(true)

    /** false once after the update that brought the statistics */
    val statsSeen: StateFlow<Boolean> = statsFlow.asStateFlow()
    private val filmFlow = MutableStateFlow(true)

    /** false while the film about the snow has to be shown */
    val filmSeen: StateFlow<Boolean> = filmFlow.asStateFlow()
    private val askedFlow = MutableStateFlow(false)

    /** somebody wants to see it again, that works in summer too */
    val filmAsked: StateFlow<Boolean> = askedFlow.asStateFlow()
    val setupDone: StateFlow<Boolean> = setupFlow.asStateFlow()
    private val viewFlow = MutableStateFlow(true)

    /** the pick between the simple view and everything was made, that has to be done once */
    val viewChosen: StateFlow<Boolean> = viewFlow.asStateFlow()

    /** what an update brought was shown, or there was no older version */
    val newsSeen: StateFlow<Boolean> = newsFlow.asStateFlow()

    fun init(context: Context, signedIn: Boolean) {
        prefs = context.getSharedPreferences("onboarding", Context.MODE_PRIVATE)
        val known = prefs.contains("welcomed")
        welcomedFlow.value = if (known) prefs.getBoolean("welcomed", false) else signedIn
        setupFlow.value = if (prefs.contains("setup")) prefs.getBoolean("setup", false) else signedIn
        viewFlow.value = prefs.getBoolean("view", false)
        newsFlow.value = !welcomedFlow.value || prefs.getInt("news", 0) >= NEWS
        // somebody new gets it the second time, the first time has enough to show
        filmFlow.value = !welcomedFlow.value || !setupFlow.value || prefs.getBoolean("film", false)
        // asked in the cold months only, out of season it would show nothing that is there
        winterFlow.value = !welcomedFlow.value || prefs.getBoolean("winter", false) || !io.github.professorengineergit.tentako.data.WinterSeason.NORTH.covers(java.time.LocalDate.now())
        // whoever still has another one to see gets it the next time
        statsFlow.value = !welcomedFlow.value || !setupFlow.value || !newsFlow.value || !winterFlow.value || prefs.getBoolean("stats", false)
    }

    fun finishView() { prefs.edit().putBoolean("view", true).apply(); viewFlow.value = true }

    fun finishStats() { prefs.edit().putBoolean("stats", true).apply(); statsFlow.value = true }

    fun finishFilm() { prefs.edit().putBoolean("film", true).apply(); filmFlow.value = true; askedFlow.value = false }
    fun playFilm() { askedFlow.value = true }

    fun finishWelcome() { prefs.edit().putBoolean("welcomed", true).putInt("news", NEWS).putBoolean("winter", true).putBoolean("stats", true).apply(); welcomedFlow.value = true }

    /** nobody goes through two introductions in a row */
    fun finishSetup() { prefs.edit().putBoolean("setup", true).putInt("news", NEWS).putBoolean("winter", true).putBoolean("stats", true).apply(); setupFlow.value = true; newsFlow.value = true; winterFlow.value = true }

    /** true the first time on [day], for the New Year greeting */
    fun greet(day: java.time.LocalDate): Boolean {
        if (prefs.getString("greeted", null) == day.toString()) return false
        prefs.edit().putString("greeted", day.toString()).apply()
        return true
    }

    /** true once a year, unless the new one was already greeted */
    fun greetLate(day: java.time.LocalDate): Boolean {
        val last = prefs.getString("greeted", null)?.let { runCatching { java.time.LocalDate.parse(it) }.getOrNull() }
        return (last == null || last.year != day.year || last.monthValue != 1) && greet(day)
    }

    fun finishWinter() { prefs.edit().putBoolean("winter", true).apply(); winterFlow.value = true }

    fun finishNews() { prefs.edit().putInt("news", NEWS).apply(); newsFlow.value = true }
    fun showNews() { newsFlow.value = false }

    /** versionCode of the release [NewsScreen] tells about */
    private const val NEWS = 10

    /** next person after sign-out gets the tour again, but not the welcome pages */
    fun resetSetup() { prefs.edit().putBoolean("setup", false).apply(); setupFlow.value = false }
}

/** [extra] stands below the text and may leave through its argument, [scene] takes the place of the symbols */
private class WelcomePage(val title: Int, val text: Int, val scene: (@Composable (Modifier) -> Unit)? = null, val extra: (@Composable (leave: () -> Unit) -> Unit)? = null)

private val PAGES = listOf(
    WelcomePage(R.string.onb_1_title, R.string.onb_1_text),
    WelcomePage(R.string.onb_2_title, R.string.onb_2_text),
    WelcomePage(R.string.onb_3_title, R.string.onb_3_text),
    WelcomePage(R.string.onb_4_title, R.string.onb_4_text, scene = { WidgetShow(it) }),
)

/**
 * Before sign-in: strokes that keep forming GitHub symbols and scatter under the finger
 * ([SwarmScene]), plus four short pages. Not skippable on purpose, it's short.
 * The scene runs behind the system bars, only the content keeps clear of them.
 */
@Composable
fun WelcomeScreen(onDone: () -> Unit, modifier: Modifier = Modifier) = Tour(PAGES, R.string.onb_start, onDone, modifier)

/** after an update: the same scene, what is new, and the way straight to it. [onOpen] gets a settings page */
@Composable
fun NewsScreen(onDone: () -> Unit, onOpen: (String) -> Unit, modifier: Modifier = Modifier) {
    BackHandler(onBack = onDone)
    val session by AppGraph.session.state.collectAsStateWithLifecycle()
    val account = session == Session.Kind.ACCOUNT
    val pages = remember(account) {
        listOf(
            WelcomePage(R.string.news_1_title, R.string.news_1_text),
            WelcomePage(R.string.news_2_title, R.string.news_2_text),
            WelcomePage(R.string.onb_4_title, R.string.onb_4_text, scene = { WidgetShow(it) }) { leave ->
                FilledTonalButton(onClick = { leave(); onOpen(Page.WIDGETS.key) }, modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.news_widgets_button)) }
            },
            WelcomePage(R.string.news_3_title, R.string.news_3_text),
            WelcomePage(R.string.news_4_title, R.string.news_4_text, extra = if (!account) null else ({ leave ->
                FilledTonalButton(onClick = { leave(); onOpen(Page.NOTIFICATIONS.key + "#releases") }, modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.news_4_button)) }
            })),
            WelcomePage(R.string.news_5_title, R.string.news_5_text, extra = { LinkSteps(centered = true) }),
        )
    }
    Box(modifier) {
        Tour(pages, R.string.news_done, onDone)
        TextButton(onClick = onDone, modifier = Modifier.align(Alignment.TopEnd).safeDrawingPadding().padding(horizontal = 8.dp)) { Text(stringResource(R.string.news_skip)) }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun Tour(pages: List<WelcomePage>, start: Int, onDone: () -> Unit, modifier: Modifier = Modifier) {
    var touched by rememberSaveable { mutableStateOf(false) }
    val colors = MaterialTheme.colorScheme
    var page by rememberSaveable { mutableIntStateOf(0) }
    // said once, and it would jump with the length of the next text
    val hint by animateFloatAsState(if (touched || page > 0) 0f else 1f, tween(600), label = "hint")
    val hintText = @Composable { below: androidx.compose.ui.unit.Dp ->
        Text(
            stringResource(R.string.onb_touch), style = MaterialTheme.typography.labelLarge, textAlign = TextAlign.Center,
            color = colors.onSurfaceVariant, modifier = Modifier.graphicsLayer { alpha = hint }.padding(bottom = below),
        )
    }
    BoxWithConstraints(modifier.fillMaxSize().background(colors.background)) {
        // on its side: scene left, text right
        val beside = maxWidth > maxHeight && maxWidth >= 480.dp
        val height = maxHeight
        // the symbols form in what logo and text leave free
        val density = LocalDensity.current
        val whole = with(density) { Rect(0f, 0f, maxWidth.toPx(), maxHeight.toPx()) }
        var stage by remember(whole) { mutableStateOf<Rect?>(null) }
        // the first place counts, a longer text on the next page must not start the scene over
        val measure = Modifier.onGloballyPositioned { if (stage == null) stage = it.boundsInRoot() }
        val roomy = height >= 520.dp
        val largeText = density.fontScale > 1.5f
        val free = if (beside || roomy) stage else whole
        if (free != null) SwarmScene(
            Modifier.fillMaxSize(),
            centerFraction = free.center.y / whole.height,
            centerXFraction = free.center.x / whole.width,
            sizeFraction = minOf(free.width * 0.6f, free.height * 0.68f) / whole.width,
            // the octopus is the logo above already
            start = 0,
            // a page with something to do needs the room the symbols have
            symbols = pages[page].extra == null && pages[page].scene == null && free != whole && free.height > with(density) { 110.dp.toPx() },
            onTouched = { touched = true },
        )
        // soft fades behind the text so the strokes don't hurt legibility
        val clear = colors.background.copy(alpha = 0f)
        val veil = colors.background.copy(alpha = 0.88f)
        if (beside) {
            Box(
                Modifier.align(Alignment.CenterEnd).fillMaxHeight().fillMaxWidth(0.62f)
                    .background(Brush.horizontalGradient(0f to clear, 0.25f to veil, 1f to colors.background)),
            )
            Row(Modifier.fillMaxSize().safeDrawingPadding().padding(horizontal = 24.dp, vertical = 12.dp)) {
                Column(Modifier.weight(1f).fillMaxHeight(), horizontalAlignment = Alignment.CenterHorizontally) {
                    Lockup(mark = 64.dp)
                    Box(Modifier.weight(1f).fillMaxWidth().padding(top = 8.dp).then(measure)) { Scene(pages[page]) }
                    hintText(0.dp)
                }
                Spacer(Modifier.width(24.dp))
                WelcomePages(pages, start, onDone, { page = it }, Modifier.weight(1f).fillMaxHeight(), fill = true)
            }
        } else {
            // a short split screen has no room for more than the text
            if (roomy) Box(
                Modifier.align(Alignment.TopCenter).fillMaxWidth().fillMaxHeight(0.3f)
                    .background(Brush.verticalGradient(0f to colors.background.copy(alpha = 0.8f), 0.6f to colors.background.copy(alpha = 0.6f), 1f to clear)),
            )
            Box(
                Modifier.align(Alignment.BottomCenter).fillMaxWidth().fillMaxHeight(if (roomy) 0.5f else 1f)
                    // not quite opaque, or the strokes would seem to end above the system bar
                    .background(Brush.verticalGradient(0f to clear, 0.35f to veil, 1f to veil)),
            )
            Column(
                Modifier.fillMaxSize().safeDrawingPadding().padding(horizontal = 24.dp, vertical = 12.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                if (roomy) {
                    Spacer(Modifier.height(height * 0.02f))
                    Lockup(mark = (height * 0.13f).coerceIn(72.dp, if (largeText) 72.dp else 128.dp))
                    BoxWithConstraints(Modifier.weight(1f).fillMaxWidth().padding(vertical = 8.dp), contentAlignment = Alignment.BottomCenter) {
                        val room = maxHeight >= 140.dp
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Box(Modifier.weight(1f).fillMaxWidth().then(measure)) { Scene(pages[page]) }
                            if (room && pages[page].scene == null) hintText(12.dp)
                        }
                    }
                } else {
                    Lockup(mark = 32.dp, beside = true)
                }
                WelcomePages(
                    pages, start, onDone, { page = it },
                    (if (roomy) Modifier.heightIn(max = height * if (largeText) 0.68f else 0.6f) else Modifier.weight(1f)).widthIn(max = 560.dp).fillMaxWidth(),
                    fill = !roomy,
                )
            }
        }
    }
}

@Composable
private fun Scene(page: WelcomePage) = Crossfade(page, Modifier.fillMaxSize(), tween(400), label = "scene") { it.scene?.invoke(Modifier.fillMaxSize()) }

/** the mark in the brand gradient with a light wordmark below, centred on one axis; [beside] each other where it's low */
@Composable
fun Lockup(mark: androidx.compose.ui.unit.Dp, beside: Boolean = false) {
    if (beside) Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        LogoMark(mark)
        Wordmark(mark)
    } else Column(horizontalAlignment = Alignment.CenterHorizontally) {
        LogoMark(mark)
        // the last letter carries its spacing along, balance it
        Wordmark(mark, Modifier.padding(start = 4.dp, top = 2.dp))
    }
}

/** part of the logo, so it goes with the mark and not with the system's font size */
@Composable
private fun Wordmark(mark: androidx.compose.ui.unit.Dp, modifier: Modifier = Modifier) {
    val size = (mark.value * 0.3f).coerceIn(20f, 34f) / LocalDensity.current.fontScale
    Text(
        stringResource(R.string.app_name).lowercase(), modifier,
        style = MaterialTheme.typography.titleLarge.copy(fontSize = size.sp, lineHeight = 1.3.em, letterSpacing = 0.13.em),
        fontWeight = FontWeight.Medium, color = MaterialTheme.colorScheme.onSurface, maxLines = 1,
    )
}

@Composable
internal fun LogoMark(mark: androidx.compose.ui.unit.Dp) {
    val colors = MaterialTheme.colorScheme
    val gradient = Brush.linearGradient(listOf(colors.primary, colors.tertiary))
    Box(
        Modifier.size(mark)
            .graphicsLayer { compositingStrategy = androidx.compose.ui.graphics.CompositingStrategy.Offscreen }
            .drawWithContent { drawContent(); drawRect(gradient, blendMode = androidx.compose.ui.graphics.BlendMode.SrcIn) },
    ) { Icon(TentakoMark, null, Modifier.fillMaxSize(), tint = Color.White) }
}

/** the text scrolls when it doesn't fit, dots and button always stay */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun WelcomePages(pages: List<WelcomePage>, start: Int, onDone: () -> Unit, onPage: (Int) -> Unit, modifier: Modifier, fill: Boolean) {
    val pager = rememberPagerState { pages.size }
    val scope = rememberCoroutineScope()
    val haptics = LocalHapticFeedback.current
    val colors = MaterialTheme.colorScheme
    val gradient = Brush.linearGradient(listOf(colors.primary, colors.tertiary))
    val last = pager.currentPage == pages.lastIndex
    LaunchedEffect(pager) {
        snapshotFlow { pager.settledPage }.drop(1).collect { haptics.performHapticFeedback(HapticFeedbackType.SegmentTick) }
    }
    LaunchedEffect(pager) { snapshotFlow { pager.targetPage }.collect(onPage) }
    // large already, growing it fully with the system font would break words apart
    val fontScale = androidx.compose.ui.platform.LocalDensity.current.fontScale
    val title = MaterialTheme.typography.displaySmall.let {
        it.copy(brush = gradient, fontSize = it.fontSize * (minOf(fontScale, 1.2f) / fontScale), lineHeight = 1.2.em, lineBreak = LineBreak.Heading)
    }
    // under a centred logo everything sits on its axis
    val align = if (fill) TextAlign.Start else TextAlign.Center
    val dots = @Composable {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            repeat(pages.size) { i ->
                val on = i == pager.currentPage
                val width by animateDpAsState(if (on) 32.dp else 10.dp, spring(dampingRatio = 0.55f, stiffness = 500f), label = "dot")
                Box(Modifier.size(width = width, height = 10.dp).clip(CircleShape).background(if (on) colors.primary else colors.outlineVariant))
            }
        }
    }
    val next = @Composable { size: Modifier ->
        Button(
            onClick = {
                haptics.performHapticFeedback(HapticFeedbackType.ContextClick)
                if (last) onDone() else scope.launch { pager.animateScrollToPage(pager.currentPage + 1) }
            },
            shapes = ButtonDefaults.shapes(), modifier = size, contentPadding = PaddingValues(horizontal = 32.dp),
        ) { Text(stringResource(if (last) start else R.string.onb_next), style = MaterialTheme.typography.titleMedium, maxLines = 1) }
    }
    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        HorizontalPager(pager, Modifier.weight(1f, fill = fill), verticalAlignment = if (fill) Alignment.CenterVertically else Alignment.Bottom, pageSpacing = 24.dp) { index ->
            val page = pages[index]
            Column(
                Modifier.fillMaxWidth().graphicsLayer {
                    val offset = ((pager.currentPage - index) + pager.currentPageOffsetFraction).coerceIn(-1f, 1f)
                    alpha = 1f - abs(offset) * 0.8f
                    translationX = offset * size.width * 0.25f
                }.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Text(stringResource(page.title), Modifier.fillMaxWidth(), style = title, fontWeight = FontWeight.Black, textAlign = align)
                Text(stringResource(page.text), Modifier.fillMaxWidth(), style = MaterialTheme.typography.bodyLarge.copy(lineBreak = LineBreak.Paragraph), color = colors.onSurfaceVariant, textAlign = align)
                page.extra?.invoke(onDone)
            }
        }
        if (fill) Row(Modifier.fillMaxWidth().padding(top = 12.dp), Arrangement.SpaceBetween, Alignment.CenterVertically) {
            dots()
            next(Modifier.heightIn(min = 48.dp))
        } else {
            Spacer(Modifier.height(24.dp))
            dots()
            Spacer(Modifier.height(20.dp))
            next(Modifier.fillMaxWidth().heightIn(min = 60.dp).padding(bottom = 4.dp))
        }
    }
}

/** Only for who gets notifications at all. Battery is never asked for here, that row is in the settings. */
internal fun asksForNotifications(minutes: Int, demo: Boolean, guest: Boolean, granted: Boolean): Boolean =
    minutes > 0 && !demo && !guest && !granted

/** before android 13 nobody has to be asked */
internal fun mayNotify(context: Context): Boolean = Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
    androidx.core.content.ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == android.content.pm.PackageManager.PERMISSION_GRANTED

/** after first sign-in or the demo, each step skippable */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SetupScreen(main: MainViewModel, onDone: () -> Unit, modifier: Modifier = Modifier) {
    val settings by AppGraph.settings.state.collectAsState()
    val context = LocalContext.current
    // one check right away, so the first notification is about something new
    val finish = {
        if (AppGraph.settings.value.backgroundMinutes > 0 && AppGraph.session.state.value == Session.Kind.ACCOUNT) BackgroundSync.checkNow(context)
        // the start tab may be another one now, a link that is open on top stays
        main.replaceRoot(main.startRoute())
        onDone()
    }
    // a no is a no: on into the app, settings > notifications says how to change it
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { finish() }
    val done = {
        val ask = asksForNotifications(AppGraph.settings.value.backgroundMinutes, AppGraph.session.demo, AppGraph.session.guest, mayNotify(context))
        if (ask && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) permission.launch(Manifest.permission.POST_NOTIFICATIONS) else finish()
    }
    Column(
        modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).veilStatusBar().verticalScroll(rememberScrollState()).safeDrawingPadding().padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(20.dp),
    ) {
        Column(Modifier.widthIn(max = 560.dp).fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(20.dp)) {
            Text(stringResource(R.string.onb_setup_title), style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.SemiBold)
            Text(stringResource(R.string.onb_setup_text), color = MaterialTheme.colorScheme.onSurfaceVariant)
            val import = settingsImport()
            FilledTonalButton(onClick = import.pick, enabled = !import.busy) { Text(stringResource(R.string.onb_load)) }

            // the simple view has nothing to arrange
            if (!settings.simple) {
                Text(stringResource(R.string.layout_title), style = MaterialTheme.typography.titleMedium)
                // four in a row or two and two, never three and one
                val pairs = LocalDensity.current.fontScale > 1.15f && LocalWindowShape.current.width < 480
                FlowRow(
                    Modifier.fillMaxWidth(), maxItemsInEachRow = if (pairs) 2 else 4,
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    LayoutMode.entries.forEach { mode ->
                        LayoutChoice(mode, selected = settings.layout == mode, level = LocalSettings.current.motion, modifier = Modifier.weight(1f)) {
                            AppGraph.settings.update { it.copy(layout = mode) }
                        }
                    }
                }
                Text(stringResource(R.string.onb_layout_hint), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }

            Text(stringResource(R.string.onb_look), style = MaterialTheme.typography.titleMedium)
            Choices(ThemeMode.entries, settings.theme, { when (it) {
                ThemeMode.SYSTEM -> R.string.onb_theme_system; ThemeMode.LIGHT -> R.string.onb_theme_light; ThemeMode.DARK -> R.string.onb_theme_dark
            } }) { v -> AppGraph.settings.update { it.copy(theme = v) } }
            Choices(listOfNotNull(Palette.WALLPAPER.takeIf { Build.VERSION.SDK_INT >= Build.VERSION_CODES.S }, Palette.GITHUB, Palette.TENTAKO), settings.shownPalette, { when (it) {
                Palette.WALLPAPER -> R.string.onb_palette_wallpaper; Palette.TENTAKO -> R.string.onb_palette_tentako
                else -> R.string.onb_palette_github
            } }) { v -> AppGraph.settings.update { it.copy(palette = v) } }

            Text(stringResource(R.string.onb_notify), style = MaterialTheme.typography.titleMedium)
            Text(stringResource(R.string.onb_notify_text), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Choices(listOf(0, 15, 30, 60), settings.backgroundMinutes.let { if (it in listOf(0, 15, 30, 60)) it else 15 }, {
                when (it) { 0 -> R.string.onb_notify_off; 30 -> R.string.onb_notify_30; else -> R.string.onb_notify_60 }
            }) { v ->
                AppGraph.settings.update { it.copy(backgroundMinutes = v) }
            }
            Text(stringResource(R.string.header_links), style = MaterialTheme.typography.titleMedium)
            LinkSteps()

            Text(stringResource(R.string.onb_later), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Button(onClick = { done() }, modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.onb_done)) }
        }
    }
}

@Composable
private fun <T> Choices(options: List<T>, selected: T, label: (T) -> Int, onSelect: (T) -> Unit) =
    Segments(selected, options, { stringResource(label(it)) }, onSelect = onSelect)

/** the launcher octopus, cropped to its own bounds */
val TentakoMark: androidx.compose.ui.graphics.vector.ImageVector = androidx.compose.ui.graphics.vector.ImageVector.Builder(
    "tentako", 24.dp, 24.dp, 56f, 56f,
).addGroup(translationX = -26f, translationY = -27f).addPath(
    androidx.compose.ui.graphics.vector.addPathNodes(
        "M54,30c-11,0 -19,8 -19,19c0,6 2,10 5,13c-1,5 -4,8 -8,9c4,4 11,3 14,-4c0,6 -1,10 -4,13c6,0 10,-4 11,-11h2c1,7 5,11 11,11c-3,-3 -4,-7 -4,-13c3,7 10,8 14,4c-4,-1 -7,-4 -8,-9c3,-3 5,-7 5,-13c0,-11 -8,-19 -19,-19z",
    ),
    fill = androidx.compose.ui.graphics.SolidColor(Color.Black),
).clearGroup().build()
