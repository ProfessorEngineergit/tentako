package io.github.professorengineergit.tentako.features.people

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.professorengineergit.tentako.ui.MainViewModel
import io.github.professorengineergit.tentako.ui.Preloader
import io.github.professorengineergit.tentako.ui.Route
import io.github.professorengineergit.tentako.ui.ScreenScaffold
import io.github.professorengineergit.tentako.ui.TentakoLoader

/** the discussion a notification is about, or the list if it was renamed since */
@Composable
fun TitledDiscussion(repository: String, title: String, main: MainViewModel) {
    val loader = rememberLoader("discussion-titled:$repository:$title") {
        Preloader.join(Route.Screen(PeopleFeature.id, listOf(repository, "discussions", "titled", title)))
        PeopleApi.discussionTitled(repository, title)
    }
    val state by loader.state.collectAsStateWithLifecycle()
    // once found it stays, a later answer must not swap the page under somebody
    var found by rememberSaveable { mutableIntStateOf(0) }
    LaunchedEffect(state.loaded) { state.loaded?.value?.let { if (found == 0) found = it } }
    val number = if (found != 0) found else state.loaded?.value
    when {
        number != null -> DiscussionScreen(repository, number, main)
        state.problem != null || state.loaded != null && !state.loading -> DiscussionsScreen(repository, main)
        else -> ScreenScaffold(title, main, subtitle = repository) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { TentakoLoader() }
        }
    }
}
