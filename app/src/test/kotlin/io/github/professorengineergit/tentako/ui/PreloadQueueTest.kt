package io.github.professorengineergit.tentako.ui

import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.cancel
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.joinAll
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PreloadQueueTest {
    private data class Row(val id: String, val version: Long = 1)

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val asked = AtomicInteger()
    private var now = 0L

    @After fun stop() = scope.cancel()

    private fun queue(first: suspend (Row) -> Boolean, rest: suspend (Row) -> Unit = {}) =
        PreloadQueue(scope, Row::id, Row::version, { asked.incrementAndGet(); first(it) }, rest) { now }

    private fun test(block: suspend CoroutineScope.() -> Unit) = runBlocking { withTimeout(10_000) { block() } }

    @Test fun whatIsSavedIsNotAskedForAgainUntilItMovesOn() = test {
        val q = queue({ true })
        q.load(listOf(Row("a"))); q.load(listOf(Row("a")))
        assertEquals(1, asked.get())
        assertTrue(q.isWhole(Row("a")))
        q.load(listOf(Row("a", 2)))
        assertEquals(2, asked.get())
    }

    @Test fun oneThatTakesLongHoldsNobodyUp() = test {
        val slow = CompletableDeferred<Unit>()
        val q = queue({ if (it.id == "slow") slow.await(); true })
        val all = async { q.load(listOf(Row("slow"), Row("b"), Row("c"))) }
        while (!q.isWhole(Row("b")) || !q.isWhole(Row("c"))) delay(5)
        assertFalse(q.isReady(Row("slow")))
        slow.complete(Unit)
        all.await()
        assertTrue(q.isWhole(Row("slow")))
    }

    @Test fun openingWaitsForWhatIsUnderWay() = test {
        val answer = CompletableDeferred<Unit>()
        val q = queue({ answer.await(); true })
        val list = launch(Dispatchers.Default) { q.load(listOf(Row("a"))) }
        while (asked.get() == 0) delay(5)
        // the list is gone because the row was opened, its request goes on
        list.cancelAndJoin()
        val opened = async { q.join("a"); q.isReady(Row("a")) }
        delay(30)
        assertFalse(opened.isCompleted)
        answer.complete(Unit)
        assertTrue(opened.await())
        assertEquals(1, asked.get())
    }

    @Test fun aRefusedRowIsLeftAloneForAWhile() = test {
        val q = queue({ error("404") })
        repeat(3) { q.load(listOf(Row("a"))) }
        assertEquals(1, asked.get())
        now += 5 * 60_000L
        q.load(listOf(Row("a")))
        assertEquals(2, asked.get())
    }

    // one that just ended must not pass for one still under way
    @Test fun askingAgainRightAfterTheEndCounts() = test {
        val q = queue({ false })
        // several at once, each with a row of its own, so that threads get in each other's way
        List(16) { n -> launch(Dispatchers.Default) { repeat(5_000) { q.load(listOf(Row("$n"))) } } }.joinAll()
        assertEquals(16 * 5_000, asked.get())
    }

    @Test fun notNowMeansAgainNextTime() = test {
        val q = queue({ false })
        q.load(listOf(Row("a"))); q.load(listOf(Row("a")))
        assertEquals(2, asked.get())
        assertFalse(q.isReady(Row("a")))
    }

    @Test fun anotherAccountStartsFromNothing() = test {
        val never = CompletableDeferred<Unit>()
        val q = queue({ if (it.id == "slow") never.await(); true })
        q.load(listOf(Row("a")))
        val list = launch { q.load(listOf(Row("slow"))) }
        while (asked.get() < 2) delay(5)
        q.clear()
        list.join()
        assertFalse(q.isReady(Row("a")))
        assertFalse(q.isReady(Row("slow")))
    }
}
