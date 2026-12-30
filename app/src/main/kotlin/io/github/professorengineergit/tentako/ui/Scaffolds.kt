package io.github.professorengineergit.tentako.ui

import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.getValue
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.runtime.remember
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.ui.unit.sp
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.graphics.isSpecified
import androidx.compose.material3.LocalContentColor
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.LocalTextStyle
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.TextStyle
import io.github.professorengineergit.tentako.core.Hosts
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarColors
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.TopAppBarScrollBehavior
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import io.github.professorengineergit.tentako.R
import io.github.professorengineergit.tentako.data.WindowShape

/** the window without bars and cutout, in two panes the pane; see [WindowShape] */
val LocalWindowShape = compositionLocalOf { WindowShape(411, 800) }

/** Place of the screen in the back stack, 1 = tab root. In two panes the list keeps its own while a thread is open next to it. */
val LocalDepth = compositionLocalOf { 0 }

@Composable
fun depthOf(main: MainViewModel): Int = LocalDepth.current.takeIf { it > 0 } ?: main.stack.size

/** heights of the bars at the bottom of the open screens, messages stay above them */
internal val bottomBars = mutableStateMapOf<Any, Int>()

@Composable
fun MeasuredBar(content: @Composable () -> Unit) {
    val key = remember { Any() }
    DisposableEffect(key) { onDispose { bottomBars.remove(key) } }
    Box(Modifier.onSizeChanged { bottomBars[key] = it.height }) { content() }
}

/** what the system bar or a bottom bar covers at the end of the screen */
val LocalCoveredEnd = compositionLocalOf { 0.dp }

/** the room a floating button takes at the end of the screen, the jump buttons sit above it */
val LocalFabSpace = compositionLocalOf { 0.dp }

/** a scaffold's floating button, [onSpace] hears how much room it takes, nothing when there is none */
@Composable
fun MeasuredFab(onSpace: (Dp) -> Unit, button: @Composable () -> Unit) {
    val density = LocalDensity.current
    // 16 dp is the scaffold's gap below it
    Box(Modifier.onSizeChanged { onSpace(with(density) { if (it.height > 0) it.height.toDp() + 16.dp else 0.dp }) }) { button() }
}

/**
 * Lists run on behind the navigation bar, their last entry stops above it:
 * `LazyColumn(Modifier.underBars(padding), contentPadding = listEnd())` instead of `Modifier.padding(padding)`.
 */
@Composable
fun listEnd(extra: Dp = 24.dp, top: Dp = 0.dp): PaddingValues = PaddingValues(top = top, bottom = LocalCoveredEnd.current + extra)

/** a scaffold's padding except for the end, see [listEnd] */
@Composable
fun Modifier.underBars(padding: PaddingValues): Modifier {
    val direction = LocalLayoutDirection.current
    return padding(start = padding.calculateStartPadding(direction), top = padding.calculateTopPadding(), end = padding.calculateEndPadding(direction))
}

/** for pages without a top bar: what scrolls up fades out below the clock instead of mixing with it. Before verticalScroll */
@Composable
fun Modifier.veilStatusBar(): Modifier {
    val color = MaterialTheme.colorScheme.background
    val top = WindowInsets.statusBars.getTop(LocalDensity.current).toFloat()
    return drawWithContent {
        drawContent()
        val end = top + 12.dp.toPx()
        drawRect(Brush.verticalGradient(0f to color, top / end to color, 1f to color.copy(alpha = 0f), endY = end), size = size.copy(height = end))
    }
}

/** for screens with a Scaffold of their own: makes [listEnd] work inside */
@Composable
fun BehindBars(padding: PaddingValues, fab: Dp = 0.dp, content: @Composable () -> Unit) =
    CompositionLocalProvider(LocalCoveredEnd provides padding.calculateBottomPadding(), LocalFabSpace provides fab, content = content)

/** Content slides out below the bar instead of being cut off; [shown] 0..1. */
@Composable
fun BoxScope.BarFade(padding: PaddingValues, shown: () -> Float) {
    val color = MaterialTheme.colorScheme.surface
    Box(
        Modifier.align(Alignment.TopCenter).padding(top = padding.calculateTopPadding()).fillMaxWidth().height(10.dp)
            .graphicsLayer { alpha = shown() }
            .background(Brush.verticalGradient(listOf(color, color.copy(alpha = 0f)))),
    )
}

/** bars keep the colour of the page, the status bar would otherwise turn into a coloured strip once they scrolled away */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun plainBarColors(): TopAppBarColors = TopAppBarDefaults.topAppBarColors(
    containerColor = if (LocalBackdrop.current != null) MaterialTheme.colorScheme.surface.copy(alpha = 0f) else MaterialTheme.colorScheme.surface, scrolledContainerColor = MaterialTheme.colorScheme.surface)

// title, back arrow when there's somewhere to go, actions. use everywhere
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ScreenScaffold(
    title: String,
    main: MainViewModel,
    subtitle: String? = null,
    actions: @Composable RowScope.() -> Unit = {},
    floatingActionButton: @Composable () -> Unit = {},
    bottomBar: @Composable () -> Unit = {},
    selectionBar: (@Composable () -> Unit)? = null,
    /** what the arrow does if not simply back */
    onUp: (() -> Unit)? = null,
    /** the bar stays while the page scrolls, unless the window is low */
    pinned: Boolean = false,
    content: @Composable (PaddingValues) -> Unit,
) {
    // tab root: medium title that stays; deeper screens and low windows: compact bar that slides away
    val depth = depthOf(main)
    val root = depth == 1 && !LocalWindowShape.current.low
    val scroll = if (root) rootScroll() else if (pinned && !LocalWindowShape.current.low) TopAppBarDefaults.pinnedScrollBehavior() else TopAppBarDefaults.enterAlwaysScrollBehavior()
    var fab by remember { mutableStateOf(0.dp) }
    PageScaffold(
        modifier = Modifier.nestedScroll(scroll.nestedScrollConnection),
        topBar = {
            // selection bar replaces the top bar while selecting
            if (selectionBar != null) selectionBar()
            else if (root) RootTopBar(
                title = title, subtitle = subtitle, scroll = scroll,
                navigationIcon = { DrawerButton(main) },
                actions = {
                    actions()
                    if (main.stack.first().isTab) LayoutButton(main)
                },
            )
            else TopAppBar(
                title = {
                    Column {
                        // the root of a tab looks the same in every window
                        BarTitle(title, if (depth == 1) FontWeight.Bold else null)
                        if (subtitle != null) {
                            Crumb(subtitle, main, MaterialTheme.typography.labelMedium, MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                },
                navigationIcon = {
                    if (depth > 1) {
                        IconButton(onClick = { if (onUp != null) onUp() else main.leave(depth) }) { Icon(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.back)) }
                    } else {
                        DrawerButton(main)
                    }
                },
                actions = {
                    actions()
                    // same layout switcher as the inbox
                    if (depth == 1 && main.stack.first().isTab) LayoutButton(main)
                },
                colors = plainBarColors(),
                scrollBehavior = scroll,
            )
        },
        floatingActionButton = { MeasuredFab({ fab = it }, floatingActionButton) },
        bottomBar = { MeasuredBar(bottomBar) },
    ) { padding ->
        BehindBars(padding, fab) {
            Box {
                content(padding)
                if (selectionBar == null) BarFade(padding) { scroll.state.overlappedFraction }
            }
        }
    }
}

/** gets smaller before it gets cut off */
@Composable
private fun BarTitle(text: String, weight: FontWeight? = null) {
    val style = LocalTextStyle.current
    val color = if (style.color.isSpecified) style.color else LocalContentColor.current
    val least = 16.sp / LocalDensity.current.fontScale.coerceAtLeast(1f)
    BasicText(
        text, Modifier.padding(end = 8.dp), style = style.copy(color = color, fontWeight = weight ?: style.fontWeight), maxLines = 1, overflow = TextOverflow.Ellipsis,
        autoSize = TextAutoSize.StepBased(minFontSize = least, maxFontSize = style.fontSize, stepSize = 0.5.sp),
    )
}

/** The title of a tab stays put and keeps its size. Only low windows let it slide away, they need the room */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun rootScroll(): TopAppBarScrollBehavior =
    if (LocalWindowShape.current.low) TopAppBarDefaults.enterAlwaysScrollBehavior() else TopAppBarDefaults.pinnedScrollBehavior()

/** medium title, one height with and without subtitle so nothing moves when it arrives. Scroll with [rootScroll] */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RootTopBar(
    title: String,
    scroll: TopAppBarScrollBehavior,
    subtitle: String? = null,
    navigationIcon: @Composable () -> Unit = {},
    actions: @Composable RowScope.() -> Unit = {},
) {
    val low = LocalWindowShape.current.low
    val height = if (low) TopAppBarDefaults.TopAppBarExpandedHeight else 20.dp + 52.dp * LocalDensity.current.fontScale.coerceAtLeast(1f)
    TopAppBar(
        title = {
            Column {
                CompositionLocalProvider(LocalTextStyle provides if (low) LocalTextStyle.current else MaterialTheme.typography.headlineMedium) { BarTitle(title, FontWeight.Bold) }
                if (subtitle != null) Text(subtitle, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        },
        navigationIcon = navigationIcon, actions = actions, expandedHeight = height, colors = plainBarColors(), scrollBehavior = scroll,
    )
}

// for unfinished areas, links to the website
@Composable
fun ComingSoon(main: MainViewModel) {
    ScreenScaffold(stringResource(R.string.app_name), main) { padding ->
        Box(Modifier.fillMaxSize().padding(padding)) {
            EmptyState(TentakoIcons.Work, stringResource(R.string.coming_soon), stringResource(R.string.coming_soon_text))
        }
    }
}


private val crumbPattern = Regex("^([A-Za-z0-9][A-Za-z0-9-]*)/([A-Za-z0-9._-]+)(.*)$")

/** "owner/repo rest": the owner opens the profile, the repo opens the repository, the rest stays text */
@Composable
fun Crumb(text: String, main: MainViewModel, style: TextStyle = LocalTextStyle.current, color: Color = Color.Unspecified) {
    val match = crumbPattern.matchEntire(text)
    if (match == null) {
        Text(text, style = style, color = color, maxLines = 1, overflow = TextOverflow.Ellipsis)
        return
    }
    val (owner, repo, rest) = match.destructured
    val name: @Composable (String, Modifier) -> Unit = { part, modifier ->
        Text(part, style = style, color = color, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = modifier)
    }
    // the repository says where you are, then what follows. The owner is the first to give way
    Layout({
        name(owner, Modifier.clickable { main.openLink("${Hosts.web}/$owner") })
        name("/", Modifier)
        name(repo, Modifier.clickable { main.openLink("${Hosts.web}/$owner/$repo") })
        name(rest, Modifier)
    }) { parts, limits ->
        val open = limits.copy(minWidth = 0, minHeight = 0)
        val slash = parts[1].measure(open)
        fun left(vararg taken: Int) = open.copy(maxWidth = if (open.hasBoundedWidth) (open.maxWidth - taken.sum()).coerceAtLeast(0) else open.maxWidth)
        // a long branch may take what is left, but not the repository's name
        val middle = parts[2].measure(left(slash.width))
        val tail = parts[3].measure(left(slash.width, middle.width))
        val first = parts[0].measure(left(slash.width, tail.width, middle.width))
        val placed = listOf(first, slash, middle, tail)
        layout(placed.sumOf { it.width }.coerceIn(limits.minWidth, limits.maxWidth), placed.maxOf { it.height }) {
            var x = 0
            placed.forEach { it.placeRelative(x, 0); x += it.width }
        }
    }
}

/** a full-screen dialog has a window of its own, whose clock and battery would stay white on white */
@Composable
fun DialogBars() {
    val view = androidx.compose.ui.platform.LocalView.current
    val light = MaterialTheme.colorScheme.surface.luminance() > 0.5f
    androidx.compose.runtime.SideEffect {
        val window = (view.parent as? androidx.compose.ui.window.DialogWindowProvider)?.window ?: return@SideEffect
        androidx.core.view.WindowCompat.getInsetsController(window, view).run {
            isAppearanceLightStatusBars = light
            isAppearanceLightNavigationBars = light
        }
    }
}
