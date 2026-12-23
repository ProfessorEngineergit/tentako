package io.github.professorengineergit.tentako.ui

import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable

/** every tab or filter of a list keeps its own place, also when another one was open in between */
class ListPlaces internal constructor(private val states: MutableMap<String, LazyListState> = mutableMapOf()) {
    fun of(key: Enum<*>): LazyListState = states.getOrPut(key.name) { LazyListState() }

    companion object {
        internal val Saver = listSaver<ListPlaces, Any>(
            { places -> places.states.flatMap { (key, list) -> listOf(key, list.firstVisibleItemIndex, list.firstVisibleItemScrollOffset) } },
            { saved -> ListPlaces(saved.chunked(3).associateTo(mutableMapOf()) { (key, index, offset) -> key as String to LazyListState(index as Int, offset as Int) }) },
        )
    }
}

@Composable
fun rememberListPlaces(): ListPlaces = rememberSaveable(saver = ListPlaces.Saver) { ListPlaces() }
