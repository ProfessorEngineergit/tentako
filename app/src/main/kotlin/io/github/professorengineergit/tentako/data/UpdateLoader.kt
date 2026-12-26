package io.github.professorengineergit.tentako.data

import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import okhttp3.Call
import okhttp3.OkHttpClient
import okhttp3.Request

/** loads one file and goes on where it stopped. Android's own DownloadManager starts when it likes, on some phones after minutes */
internal class UpdateLoader(client: OkHttpClient, private val online: () -> Boolean, private val report: (Updates.Download.Running) -> Unit) {
    class Refused(val code: Int) : IOException("HTTP $code")

    private val client = client.newBuilder().connectTimeout(20, TimeUnit.SECONDS).readTimeout(30, TimeUnit.SECONDS).build()

    @Volatile private var call: Call? = null

    /** a read that hangs doesn't notice that its coroutine was cancelled */
    fun stop() { call?.cancel() }

    suspend fun load(url: String, part: File, pause: Long = 1000) = withContext(Dispatchers.IO) {
        var failed = 0
        while (true) {
            val before = part.length()
            report(Updates.Download.Running(Updates.Step.CONNECTING, before))
            try {
                attempt(url, part)
                return@withContext
            } catch (e: IOException) {
                ensureActive()
                if (e is Refused && e.code < 500) throw e
                if (part.length() > before) failed = 0
                if (!online()) {
                    report(Updates.Download.Running(Updates.Step.OFFLINE, part.length()))
                    while (!online()) delay(pause)
                } else if (++failed >= TRIES) throw e
                delay(pause * failed)
            }
        }
    }

    private suspend fun attempt(url: String, part: File) = withContext(Dispatchers.IO) {
        val have = part.length()
        val request = Request.Builder().url(url).apply { if (have > 0) header("Range", "bytes=$have-") }.build()
        val running = client.newCall(request).also { call = it }
        ensureActive()
        running.execute().use { response ->
            // the part is the whole file already, or not of this file
            if (response.code == 416) { part.delete(); throw IOException("Start again") }
            if (!response.isSuccessful) throw Refused(response.code)
            val goesOn = response.code == 206
            var done = if (goesOn) have else 0
            val length = response.body.contentLength()
            val total = if (length >= 0) done + length else -1
            var said = 0L
            FileOutputStream(part, goesOn).use { out ->
                val buffer = ByteArray(32 * 1024)
                val input = response.body.byteStream()
                while (true) {
                    val n = input.read(buffer)
                    if (n < 0) break
                    ensureActive()
                    out.write(buffer, 0, n)
                    done += n
                    val now = System.nanoTime() / 1_000_000
                    if (now - said >= 100) { said = now; report(Updates.Download.Running(Updates.Step.LOADING, done, total)) }
                }
            }
        }
    }

    private companion object { const val TRIES = 4 }
}
