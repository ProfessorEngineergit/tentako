package io.github.professorengineergit.tentako.core

import java.io.IOException
import java.net.UnknownHostException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class DeviceFlowTest {
    private val code = DeviceFlow.Code("device", "ABCD-1234", "https://github.com/login/device", 900, interval = 0)
    private var asked = 0

    private fun flow(answer: (Int) -> Pair<Int, String>) = DeviceFlow(
        "client",
        OkHttpClient.Builder().addInterceptor { chain ->
            val (status, body) = answer(++asked)
            Response.Builder().request(chain.request()).protocol(Protocol.HTTP_1_1).code(status).message("")
                .body(body.toResponseBody("application/json".toMediaType())).build()
        }.build(),
    )

    private val token = 200 to """{"access_token":"abc"}"""
    private val pending = 200 to """{"error":"authorization_pending"}"""

    @Test fun aLongTimeWithoutNetworkDoesNotEndTheSignIn() = runBlocking {
        val flow = flow { if (it <= 50) throw UnknownHostException("blocked") else token }
        assertEquals("abc", withTimeout(20_000) { flow.await(code) })
        assertEquals(51, asked)
    }

    @Test fun asksOnlyWhileInFront() = runBlocking {
        val back = CompletableDeferred<Unit>()
        var result: String? = null
        val job = launch { result = flow { if (it == 1) pending else token }.await(code) { back.await() } }
        kotlinx.coroutines.delay(100)
        assertEquals(0, asked)
        back.complete(Unit)
        withTimeout(20_000) { job.join() }
        assertEquals("abc", result)
        assertEquals(2, asked)
    }

    @Test fun gitHubSayingNoEndsIt() {
        val refused = assertThrows(DeviceFlow.Failure::class.java) { runBlocking { flow { 200 to """{"error":"access_denied"}""" }.await(code) } }
        assertEquals("access_denied", refused.reason)
    }

    @Test fun gitHubBeingDownForLongEndsIt() {
        assertThrows(IOException::class.java) { runBlocking { flow { 503 to "" }.await(code) } }
        assertEquals(6, asked)
    }
}
