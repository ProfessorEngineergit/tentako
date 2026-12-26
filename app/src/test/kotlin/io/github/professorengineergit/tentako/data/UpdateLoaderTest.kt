package io.github.professorengineergit.tentako.data

import java.io.File
import java.io.IOException
import kotlinx.coroutines.runBlocking
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import okhttp3.OkHttpClient
import okio.Buffer
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class UpdateLoaderTest {
    private val server = MockWebServer()
    private val part = File.createTempFile("update", ".part").apply { deleteOnExit() }
    private val apk = ByteArray(300_000) { it.toByte() }
    private val seen = mutableListOf<Updates.Download.Running>()
    private var online = { true }

    @Before fun start() = server.start()
    @After fun stop() = server.close()

    private fun load() = runBlocking { UpdateLoader(OkHttpClient(), { online() }) { seen += it }.load(server.url("/a.apk").toString(), part, pause = 1) }

    private fun answer(code: Int, bytes: ByteArray = ByteArray(0)) = server.enqueue(MockResponse.Builder().code(code).body(Buffer().write(bytes)).build())

    @Test
    fun saysThatItConnectsAndHowFarItIs() {
        answer(200, apk)
        load()
        assertArrayEquals(apk, part.readBytes())
        assertEquals(Updates.Step.CONNECTING, seen.first().step)
        assertTrue(seen.any { it.step == Updates.Step.LOADING && it.total == apk.size.toLong() && it.done > 0 })
    }

    @Test
    fun goesOnWhereItStopped() {
        part.writeBytes(apk.copyOf(100_000))
        answer(206, apk.copyOfRange(100_000, apk.size))
        load()
        assertEquals("bytes=100000-", server.takeRequest().headers["Range"])
        assertArrayEquals(apk, part.readBytes())
        assertEquals(apk.size.toLong(), seen.last().total)
    }

    @Test
    fun startsAgainIfTheServerSendsEverythingOrThePartDoesNotFit() {
        part.writeBytes(ByteArray(50) { 9 })
        answer(200, apk)
        load()
        assertArrayEquals(apk, part.readBytes())
        answer(416)
        answer(200, apk)
        load()
        assertArrayEquals(apk, part.readBytes())
    }

    @Test
    fun waitsForTheInternetInsteadOfFailing() {
        var asked = 0
        online = { ++asked > 4 }
        answer(503)
        answer(200, apk)
        load()
        assertTrue(seen.any { it.step == Updates.Step.OFFLINE })
        assertArrayEquals(apk, part.readBytes())
    }

    @Test
    fun givesUpAfterAFewTriesAndAtOnceIfTheFileIsGone() {
        repeat(4) { answer(503) }
        assertThrows(IOException::class.java) { load() }
        assertEquals(4, server.requestCount)
        answer(404)
        assertThrows(IOException::class.java) { load() }
        assertEquals(5, server.requestCount)
    }
}
