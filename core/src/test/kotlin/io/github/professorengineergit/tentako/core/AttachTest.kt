package io.github.professorengineergit.tentako.core

import java.io.File
import kotlinx.coroutines.runBlocking
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Before
import org.junit.Test

class AttachTest {
    private val server = MockWebServer()
    private val file = File.createTempFile("shot", ".png").apply { writeBytes(byteArrayOf(1, 2, 3)) }

    @Before fun start() = server.start()
    @After fun stop() { server.close(); file.delete() }

    private val api by lazy {
        val base = server.url("/").toString().trimEnd('/')
        GitHubApi({ "abc" }, Http.client(null, RateLimits()), fixedApi = base, uploads = base)
    }

    @Test fun sendsTheFileAndReturnsItsAddress() = runBlocking {
        server.enqueue(MockResponse(code = 201, body = """{"url":"https://github.com/user-attachments/assets/1"}"""))
        assertEquals("https://github.com/user-attachments/assets/1", api.attach(42, "my shot&1.png", "image/png", file))
        val sent = server.takeRequest()
        assertEquals("/user-attachments/assets", sent.url.encodedPath)
        assertEquals(listOf("my shot&1.png", "image/png", "42"), listOf("name", "content_type", "repository_id").map { sent.url.queryParameter(it) })
        assertEquals("Bearer abc", sent.headers["Authorization"])
        assertEquals(3L, sent.body?.size?.toLong())
    }

    @Test fun aRefusalIsAnError() {
        server.enqueue(MockResponse(code = 404, body = """{"message":"Not Found"}"""))
        assertEquals(404, assertThrows(GitHubException::class.java) { runBlocking { api.attach(42, "a.png", "image/png", file) } }.code)
    }
}
