package io.github.professorengineergit.tentako.core

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.coroutines.executeAsync
import okio.Buffer

/** may be cut off at the size limit */
data class JobLog(val text: String, val truncated: Boolean, val totalBytes: Long?)

/**
 * Streams logs with a cap; [GitHubApi.read] would buffer the whole body.
 *
 * The logs endpoint redirects to a signed URL on another host. OkHttp drops Authorization on
 * cross-host redirects (RetryAndFollowUpInterceptor.buildRedirectRequest), so the token never
 * reaches storage. ActionsApiTest checks this.
 */
class ActionsApi(
    private val token: () -> String?,
    private val client: OkHttpClient,
    private val api: String = "https://api.github.com",
) {
    suspend fun jobLog(repository: String, jobId: Long, maxBytes: Long): JobLog {
        require(GitHubLinks.isRepository(repository)) { "Not a repository: $repository" }
        val auth = token()?.takeIf { it.isNotBlank() } ?: throw GitHubException(401, "Sign in to use this")
        val request = Request.Builder().url("$api/repos/$repository/actions/jobs/$jobId/logs")
            .header("User-Agent", "Tentako")
            .header("X-GitHub-Api-Version", "2022-11-28")
            .header("Accept", GitHubApi.JSON)
            .header("Authorization", "Bearer $auth")
            .build()
        return client.newCall(request).executeAsync().use { response ->
            withContext(Dispatchers.IO) {
                if (!response.isSuccessful) {
                    val body = runCatching { response.body.string() }.getOrDefault("")
                    val message = runCatching { json.decodeFromString<Message>(body).message }.getOrNull()
                    throw GitHubException(response.code, message ?: "GitHub answered ${response.code}")
                }
                val length = response.body.contentLength().takeIf { it >= 0 }
                val source = response.body.source()
                val buffer = Buffer()
                while (buffer.size < maxBytes) {
                    if (source.read(buffer, minOf(64L * 1024, maxBytes - buffer.size)) == -1L) break
                }
                val truncated = buffer.size >= maxBytes && !source.exhausted()
                var text = buffer.readUtf8()
                // cut at the last full line
                if (truncated) text = text.substring(0, text.lastIndexOf('\n').coerceAtLeast(0))
                JobLog(text, truncated, length)
            }
        }
    }

    @Serializable private data class Message(val message: String? = null)

    private companion object {
        val json = Json { ignoreUnknownKeys = true }
    }
}
