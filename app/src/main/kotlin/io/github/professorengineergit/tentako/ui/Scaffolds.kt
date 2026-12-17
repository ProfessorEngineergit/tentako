package io.github.professorengineergit.tentako.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LargeFlexibleTopAppBar
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.TopAppBarScrollBehavior
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import io.github.professorengineergit.tentako.R

/**
 * The standard frame of a screen: a title, a back arrow when there is somewhere to go back to,
 * and optional actions. Use it so every screen looks and behaves the same.
 */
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
    content: @Composable (PaddingValues) -> Unit,
) {
    // The root of a tab gets a large title that shrinks away on scrolling; deeper screens a compact bar.
    val root = main.stack.size == 1
    val scroll = if (root) TopAppBarDefaults.exitUntilCollapsedScrollBehavior() else TopAppBarDefaults.enterAlwaysScrollBehavior()
    Scaffold(
        modifier = Modifier.nestedScroll(scroll.nestedScrollConnection),
        topBar = {
            // While rows are selected the selection bar takes the top bar's place.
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
                        Text(title, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        if (subtitle != null) {
                            Text(
                                subtitle, style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                },
                navigationIcon = {
                    if (main.stack.size > 1) {
                        IconButton(onClick = { main.back() }) { Icon(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.back)) }
                    } else {
                        DrawerButton(main)
                    }
                },
                actions = {
                    actions()
                    // The root of a tab offers the layout switcher, like the inbox does.
                    if (main.stack.size == 1 && main.stack.first().isTab) LayoutButton(main)
                },
                scrollBehavior = scroll,
            )
        },
        floatingActionButton = floatingActionButton,
        bottomBar = bottomBar,
        content = content,
    )
}

/**
 * The top bar of a tab's first screen, in the Material 3 Expressive way: a large, bold title
 * (and an optional line below it) that shrinks into a compact bar as the content scrolls.
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun RootTopBar(
    title: String,
    scroll: TopAppBarScrollBehavior,
    subtitle: String? = null,
    navigationIcon: @Composable () -> Unit = {},
    actions: @Composable RowScope.() -> Unit = {},
) {
    LargeFlexibleTopAppBar(
        title = { Text(title, maxLines = 1, overflow = TextOverflow.Ellipsis, fontWeight = FontWeight.Bold) },
        subtitle = subtitle?.let { { Text(it, maxLines = 1, overflow = TextOverflow.Ellipsis) } },
        navigationIcon = navigationIcon,
        actions = actions,
        scrollBehavior = scroll,
    )
}

/** Placeholder for an area that is not built yet: says so and offers the website. */
@Composable
fun ComingSoon(main: MainViewModel) {
    ScreenScaffold(stringResource(R.string.app_name), main) { padding ->
        Column(Modifier.fillMaxSize().padding(padding)) {
            EmptyState(TentakoIcons.Work, stringResource(R.string.coming_soon), stringResource(R.string.coming_soon_text))
        }
    }
}

