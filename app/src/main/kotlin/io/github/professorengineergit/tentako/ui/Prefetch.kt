package io.github.professorengineergit.tentako.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStoreOwner
import androidx.lifecycle.viewmodel.compose.LocalViewModelStoreOwner
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import io.github.professorengineergit.tentako.data.AppGraph
import io.github.professorengineergit.tentako.features.issues.IssueFilter
import io.github.professorengineergit.tentako.features.issues.IssueSearchModel
import io.github.professorengineergit.tentako.features.issues.IssuesSettings
import io.github.professorengineergit.tentako.features.repos.RepoModels
import kotlinx.coroutines.delay

// creates screen models early. keys must match the screens' viewModel keys
object Prefetch {
    inline fun <reified VM : ViewModel> model(owner: ViewModelStoreOwner, key: String, crossinline create: () -> VM): VM =
        ViewModelProvider.create(owner.viewModelStore, viewModelFactory { initializer { create() } })[key, VM::class]

    fun repo(owner: ViewModelStoreOwner, repo: String) {
        model(owner, RepoModels.repoKey(repo)) { RepoModels.repo(repo) }
        model(owner, RepoModels.countsKey(repo)) { RepoModels.counts(repo) }
        model(owner, RepoModels.readmeKey(repo)) { RepoModels.readme(repo) }
    }

    /** one level below a repo: the code root */
    fun repoDepth(owner: ViewModelStoreOwner, repo: String, branch: String) {
        model(owner, "repos:contents:$repo:$branch:") {
            io.github.professorengineergit.tentako.features.repos.LoadModel { io.github.professorengineergit.tentako.features.repos.ReposSource.contents(repo, branch, "", it) }
        }
    }

    fun issues(owner: ViewModelStoreOwner, repo: String) {
        val m = model(owner, "issues:list:$repo:") { IssueSearchModel(listOf("repo:$repo")) }
        m.apply(IssueFilter.parse(IssuesSettings.value.defaultList.filter.visibleQuery()))
    }

    fun thread(owner: ViewModelStoreOwner, repository: String, number: Int, title: String?) {
        model(owner, "thread:$repository#$number") { DetailViewModel(repository, number, title) }
    }
}

// after a short delay, if Background.prefetch()
@Composable
fun PrefetchWhenIdle(key: Any?, block: (ViewModelStoreOwner) -> Unit) {
    val owner = LocalViewModelStoreOwner.current ?: return
    LaunchedEffect(key) {
        delay(1_200)
        if (Background.prefetch() && !AppGraph.session.demo) runCatching { block(owner) }
    }
}
