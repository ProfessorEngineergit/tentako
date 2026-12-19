package io.github.professorengineergit.tentako.core

import java.io.File
import java.io.IOException
import java.security.MessageDigest
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import okhttp3.Cache
import okhttp3.CacheControl
import okhttp3.HttpUrl
import okhttp3.Interceptor
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response

open class GitHubException(val code: Int, message: String) : IOException(message)

class OfflineException(cause: IOException? = null) : IOException("No connection", cause)

/** [resetAt] in epoch ms */
class RateLimitException(val resetAt: Long) : GitHubException(429, "Rate limit reached")

data class RateLimit(val resource: String, val limit: Int, val remaining: Int, val resetAt: Long)

/** Once a limit is used up, requests for that resource aren't sent until it resets. */
class RateLimits(
    private val isApi: (HttpUrl) -> Boolean = { it.host == "api.github.com" },
    private val clock: () -> Long = System::currentTimeMillis,
) : Interceptor {
    private val current = MutableStateFlow<Map<String, RateLimit>>(emptyMap())
    val state: StateFlow<Map<String, RateLimit>> = current.asStateFlow()
    private val blocked = ConcurrentHashMap<String, Long>()

    fun resourceOf(url: HttpUrl): String? = when {
        !isApi(url) -> null
        url.encodedPath.contains("/search/") -> "search"
        url.encodedPath.endsWith("/graphql") -> "graphql"
        else -> "core"
    }

    fun blockedUntil(resource: String): Long? = blocked[resource]?.takeIf { it > clock() }

    override fun intercept(chain: Interceptor.Chain): Response {
        val response = chain.proceed(chain.request())
        val key = resourceOf(chain.request().url) ?: return response
        val remaining = response.header("X-RateLimit-Remaining")?.toIntOrNull()
        val resetAt = response.header("X-RateLimit-Reset")?.toLongOrNull()?.times(1000)
        val limit = response.header("X-RateLimit-Limit")?.toIntOrNull()
        if (remaining != null && resetAt != null && limit != null) {
            current.update { it + (key to RateLimit(key, limit, remaining, resetAt)) }
        }
        if (response.code == 403 || response.code == 429) {
            val retryAfter = response.header("Retry-After")?.toLongOrNull()
            when {
                retryAfter != null -> blocked[key] = clock() + retryAfter * 1000
                remaining == 0 && resetAt != null -> blocked[key] = resetAt
                // secondary limit without hints, GitHub says wait at least a minute
                response.code == 429 -> blocked[key] = clock() + 60_000
            }
        }
        return response
    }
}

/** Offline or rate limited: serve GETs from the HTTP cache, marked with [Http.STALE_HEADER]. */
internal class CacheFallback(private val limits: RateLimits) : Interceptor {
    override fun intercept(chain: Interceptor.Chain): Response {
        val request = chain.request()
        val resource = limits.resourceOf(request.url)
        if (resource != null) {
            limits.blockedUntil(resource)?.let { until ->
                return stored(chain, request, Staleness.RATE_LIMITED) ?: throw RateLimitException(until)
            }
        }
        val response = try {
            chain.proceed(request)
        } catch (e: IOException) {
            return stored(chain, request, Staleness.OFFLINE) ?: throw OfflineException(e)
        }
        if (resource != null && (response.code == 403 || response.code == 429)) {
            limits.blockedUntil(resource)?.let { until ->
                response.close()
                return stored(chain, request, Staleness.RATE_LIMITED) ?: throw RateLimitException(until)
            }
        }
        return response
    }

    private fun stored(chain: Interceptor.Chain, request: Request, why: Staleness): Response? {
        if (request.method != "GET") return null
        val cached = try {
            chain.proceed(request.newBuilder().cacheControl(ONLY_CACHED).build())
        } catch (_: IOException) {
            return null
        }
        if (!cached.isSuccessful) {
            cached.close()
            return null
        }
        return cached.newBuilder().header(Http.STALE_HEADER, why.name).build()
    }

    private companion object {
        val ONLY_CACHED = CacheControl.Builder().onlyIfCached().maxStale(Int.MAX_VALUE, TimeUnit.SECONDS).build()
    }
}

object Http {
    const val STALE_HEADER = "X-Tentako-Stale"

    /** App-wide client. ETags make unchanged refetches free, 304s don't count against the limit. */
    fun client(cacheDir: File?, limits: RateLimits, cacheBytes: Long = 64L * 1024 * 1024): OkHttpClient =
        OkHttpClient.Builder()
            .apply { if (cacheDir != null) cache(Cache(cacheDir, cacheBytes)) }
            .addInterceptor(CacheFallback(limits))
            .addNetworkInterceptor(limits)
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(30, TimeUnit.SECONDS)
            .build()
}

/** for what the HTTP cache can't keep (GraphQL is POST) */
class ResponseStore(private val dir: File) {
    data class Saved(val body: String, val savedAt: Long)

    fun get(key: String): Saved? = file(key).takeIf { it.isFile }?.let { Saved(it.readText(), it.lastModified()) }

    fun put(key: String, body: String) {
        dir.mkdirs()
        val target = file(key)
        val temp = File(dir, target.name + ".tmp")
        temp.writeText(body)
        if (!temp.renameTo(target)) temp.delete()
    }

    fun clear() {
        dir.listFiles()?.forEach { it.delete() }
    }

    private fun file(key: String): File {
        val hash = MessageDigest.getInstance("SHA-256").digest(key.toByteArray()).joinToString("") { "%02x".format(it) }
        return File(dir, "$hash.json")
    }
}
