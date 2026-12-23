package io.github.professorengineergit.tentako.features.actions

import io.github.professorengineergit.tentako.ui.Route
import io.github.professorengineergit.tentako.ui.Preloader
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.LoadingIndicator
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import io.github.professorengineergit.tentako.R
import io.github.professorengineergit.tentako.features.repos.LoadModel
import io.github.professorengineergit.tentako.ui.MainViewModel
import io.github.professorengineergit.tentako.ui.ScreenScaffold

/** the run a notification is about. Not among the newest any more: the branch's runs, as before */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun EndedRun(repository: String, about: List<String>, main: MainViewModel) {
    val model = viewModel(key = "actions-ended:$repository:$about") {
        LoadModel {
            Preloader.join(Route.Screen(ActionsFeature.id, listOf(repository, "ended") + about))
            ActionsData.ended(repository, about, it)
        }
    }
    val state by model.state.collectAsStateWithLifecycle()
    // once found it stays, a later answer must not swap the page under somebody
    var found by rememberSaveable { mutableLongStateOf(0) }
    LaunchedEffect(state.loaded) { state.loaded?.value?.let { if (found == 0L) found = it } }
    val id = if (found != 0L) found else state.loaded?.value
    when {
        id != null -> RunScreen(repository, id, null, main)
        state.problem != null || (state.loaded != null && !state.loading) -> RunsScreen(repository, about[0], null, main)
        else -> ScreenScaffold(stringResource(R.string.actions_run_title), main, subtitle = repository) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { LoadingIndicator() }
        }
    }
}
