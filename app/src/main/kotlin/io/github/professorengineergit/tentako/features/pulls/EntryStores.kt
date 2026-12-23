package io.github.professorengineergit.tentako.features.pulls

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.ViewModelStoreOwner
import androidx.lifecycle.viewmodel.compose.LocalViewModelStoreOwner
import androidx.lifecycle.viewmodel.compose.viewModel
import io.github.professorengineergit.tentako.ui.MainViewModel
import io.github.professorengineergit.tentako.ui.Route

/** View models per screen. A parsed diff is large, it goes when its screen is popped, not when the app closes */
class EntryStores : ViewModel() {
    private val stores = mutableMapOf<String, ViewModelStore>()
    private val showing = mutableListOf<String>()

    fun of(key: String): ViewModelStore = stores.getOrPut(key) { ViewModelStore() }

    fun shown(key: String) {
        showing += key
    }

    /** [open]: still on the back stack. A popped one may still be animating out, then it waits */
    fun hidden(key: String, open: Set<String>) {
        showing -= key
        sweep(open)
    }

    fun sweep(open: Set<String>) {
        val gone = stores.keys.filter { it !in open && it !in showing }
        gone.forEach { stores.remove(it)?.clear() }
    }

    override fun onCleared() {
        stores.values.forEach { it.clear() }
        stores.clear()
    }
}

/** the activity's, for what a card and its screens share */
val LocalSharedOwner = staticCompositionLocalOf<ViewModelStoreOwner?> { null }

@Composable
fun WithEntryStore(id: String, path: List<String>, main: MainViewModel, content: @Composable () -> Unit) {
    val shared = LocalViewModelStoreOwner.current
    val stores = viewModel(key = "pulls:entries") { EntryStores() }
    val key = path.joinToString("\n")
    fun open() = main.stack.filterIsInstance<Route.Screen>().filter { it.feature == id }.map { it.path.joinToString("\n") }.toSet()
    val owner = remember(stores, key) {
        object : ViewModelStoreOwner {
            override val viewModelStore = stores.of(key)
        }
    }
    DisposableEffect(stores, key) {
        stores.shown(key)
        stores.sweep(open())
        onDispose { stores.hidden(key, open()) }
    }
    CompositionLocalProvider(LocalSharedOwner provides shared, LocalViewModelStoreOwner provides owner, content = content)
}
