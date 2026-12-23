package io.github.professorengineergit.tentako.features.pulls

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class EntryStoresTest {
    private class Big : ViewModel() {
        var cleared = false
        override fun onCleared() { cleared = true }
    }

    private val stores = EntryStores()
    private fun big(key: String) = ViewModelProvider.create(stores.of(key), viewModelFactory { initializer { Big() } })["big", Big::class]

    @Test
    fun staysWhileOnTheBackStack() {
        val files = big("files")
        stores.shown("files")
        // another screen on top, or a rotation
        stores.hidden("files", setOf("files", "commit"))
        assertFalse(files.cleared)
        assertSame(files, big("files"))
    }

    @Test
    fun goesOnceItIsPoppedAndOffTheScreen() {
        val files = big("files")
        stores.shown("files")
        stores.sweep(emptySet())
        // still sliding out
        assertFalse(files.cleared)
        stores.hidden("files", emptySet())
        assertTrue(files.cleared)
        assertNotSame(files, big("files"))
    }

    @Test
    fun whatLayBelowGoesWithTheNextScreen() {
        val files = big("files")
        stores.shown("files")
        stores.hidden("files", setOf("files"))
        // a tab was tapped, both are gone at once
        stores.sweep(setOf("other"))
        assertTrue(files.cleared)
    }
}
