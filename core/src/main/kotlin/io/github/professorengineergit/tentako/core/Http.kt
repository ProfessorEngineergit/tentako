package io.github.professorengineergit.tentako.core

import java.io.File
import java.io.IOException
import java.security.MessageDigest
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import kotlin.coroutines.CoroutineContext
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

/** [sent]: the request had left the phone, GitHub may have acted on it */
class OfflineException(cause: IOException? = null, val sent: Boolean = false) : IOException("No connection", cause)

/** tag on every request, set once a connection stands and the request goes out */
internal class Departure {
    @Volatile var left = false
}

/**
 * In the context of a load: answer from what is saved on the phone, never ask GitHub. Throws [NothingSaved].
 * Also remembers whether something was missing, a loader may have caught that and gone on without it.
 */
class SavedOnly : kotlin.coroutines.AbstractCoroutineContextElement(SavedOnly) {
    /** at least one answer is not saved, the result isn't the whole truth */
    @Volatile var missed: Boolean = false
        private set

    private val age = java.util.concurrent.atomic.AtomicLong(Long.MAX_VALUE)

    /** when the oldest answer used came from GitHub, null if none was needed */
    val oldest: Long? get() = age.get().takeIf { it != Long.MAX_VALUE }

    fun miss(): NothingSaved {
        missed = true
        return NothingSaved()
    }

    /** something in it was changed by us after it was saved */
    @Volatile var outdated: Boolean = false
        private set

    /** [written]: our last change that may show in it */
    fun used(at: Long, written: Long = 0) {
        if (at <= written) outdated = true
        age.accumulateAndGet(at, ::minOf)
    }

    companion object Key : CoroutineContext.Key<SavedOnly>
}

class NothingSaved : IOException("Nothing saved")

/** [resetAt] in epoch ms */
class RateLimitException(val resetAt: Long) : GitHubException(429, "Rate limit reached")

data class RateLimit(val resource: String, val limit: Int, val remaining: Int, val resetAt: Long)

/** Once a limit is used up, that account's requests for the resource aren't sent until it resets. */
class RateLimits(
    private val isApi: (HttpUrl) -> Boolean = { Hosts.isApiHost(it.host) },
    private val clock: () -> Long = System::currentTimeMillis,
) : Interceptor {
    private val current = MutableStateFlow<Map<String, RateLimit>>(emptyMap())
    val state: StateFlow<Map<String, RateLimit>> = current.asStateFlow()
    private val blocked = ConcurrentHashMap<String, Long>()

    /** GitHub's clock minus this phone's, ms */
    @Volatile var ahead: Long = 0L
        private set

    fun resourceOf(url: HttpUrl): String? = when {
        !isApi(url) -> null
        url.encodedPath.contains("/search/") -> "search"
        url.encodedPath.endsWith("/graphql") -> "graphql"
        else -> "core"
    }

    /** limits belong to the account, a guest's are per address */
    private fun key(authorization: String?, resource: String) = resource + ":" + (authorization?.hashCode() ?: 0)

    internal fun blockedUntil(request: Request, resource: String): Long? =
        blocked[key(request.header("Authorization"), resource)]?.takeIf { it > clock() }

    fun blockedUntil(token: String?, resource: String): Long? =
        blocked[key(token?.takeIf { it.isNotBlank() }?.let { "Bearer $it" }, resource)]?.takeIf { it > clock() }

    override fun intercept(chain: Interceptor.Chain): Response {
        chain.request().tag(Departure::class.java)?.left = true
        val response = chain.proceed(chain.request())
        val key = resourceOf(chain.request().url) ?: return response
        response.headers.getDate("Date")?.let { ahead = it.time - clock() }
        val remaining = response.header("X-RateLimit-Remaining")?.toIntOrNull()
        val resetAt = response.header("X-RateLimit-Reset")?.toLongOrNull()?.times(1000)
        val limit = response.header("X-RateLimit-Limit")?.toIntOrNull()
        if (remaining != null && resetAt != null && limit != null) {
            current.update { it + (key to RateLimit(key, limit, remaining, resetAt)) }
        }
        if (response.code == 403 || response.code == 429) {
            val retryAfter = response.header("Retry-After")?.toLongOrNull()
            val mine = key(chain.request().header("Authorization"), key)
            when {
                retryAfter != null -> blocked[mine] = clock() + retryAfter * 1000
                remaining == 0 && resetAt != null -> blocked[mine] = resetAt
                // secondary limit without hints, GitHub says wait at least a minute
                response.code == 429 -> blocked[mine] = clock() + 60_000
            }
        }
        return response
    }
}

/**
 * GitHub marks searches as not to be kept, so every list made of one came up empty until it answered, and stayed empty
 * offline. Kept like the rest, but always asked again before it counts as current.
 */
internal class KeepSearches(private val limits: RateLimits) : Interceptor {
    override fun intercept(chain: Interceptor.Chain): Response {
        val response = chain.proceed(chain.request())
        if (!response.isSuccessful || chain.request().method != "GET" || limits.resourceOf(chain.request().url) != "search") return response
        val control = response.cacheControl
        if (!control.noCache || control.noStore) return response
        return response.newBuilder().removeHeader("Pragma").header("Cache-Control", "private, max-age=0").build()
    }
}

/** Offline or rate limited: serve GETs from the HTTP cache, marked with [Http.STALE_HEADER]. */
internal class CacheFallback(private val limits: RateLimits) : Interceptor {
    override fun intercept(chain: Interceptor.Chain): Response {
        val departure = Departure()
        val request = chain.request().newBuilder().tag(Departure::class.java, departure).build()
        val resource = limits.resourceOf(request.url)
        if (resource != null) {
            limits.blockedUntil(request, resource)?.let { until ->
                return stored(chain, request, Staleness.RATE_LIMITED) ?: throw RateLimitException(until)
            }
        }
        val response = try {
            chain.proceed(request)
        } catch (e: IOException) {
            return stored(chain, request, Staleness.OFFLINE) ?: throw OfflineException(e, departure.left)
        }
        if (resource != null && (response.code == 403 || response.code == 429)) {
            limits.blockedUntil(request, resource)?.let { until ->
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
        val ONLY_CACHED = Http.SAVED
    }
}

object Http {
    internal val SAVED: CacheControl = CacheControl.Builder().onlyIfCached().maxStale(Int.MAX_VALUE, TimeUnit.SECONDS).build()

    const val STALE_HEADER = "X-Tentako-Stale"

    /** App-wide client. ETags make unchanged refetches free, 304s don't count against the limit. */
    fun client(cacheDir: File?, limits: RateLimits, cacheBytes: Long = 64L * 1024 * 1024): OkHttpClient =
        OkHttpClient.Builder()
            .apply { if (cacheDir != null) cache(Cache(cacheDir, cacheBytes)) }
            .addInterceptor(CacheFallback(limits))
            .addNetworkInterceptor(KeepSearches(limits))
            .addNetworkInterceptor(limits)
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(30, TimeUnit.SECONDS)
            .build()
}

/** for what the HTTP cache can't keep (GraphQL is POST) */
class ResponseStore(private val dir: File, private val maxBytes: Long = 32L * 1024 * 1024) {
    data class Saved(val body: String, val savedAt: Long)

    fun get(key: String): Saved? = file(key).takeIf { it.isFile }?.let { Saved(it.readText(), it.lastModified()) }

    fun put(key: String, body: String) {
        dir.mkdirs()
        val target = file(key)
        val temp = File(dir, target.name + "." + writes.incrementAndGet() + ".tmp")
        temp.writeText(body)
        if (!temp.renameTo(target)) temp.delete()
        if (writes.get() % 50 == 1) trim()
    }

    private val writes = AtomicInteger()

    /** oldest first */
    private fun trim() {
        val files = dir.listFiles()?.sortedByDescending { it.lastModified() } ?: return
        var sum = 0L
        files.forEach { sum += it.length(); if (sum > maxBytes) it.delete() }
    }

    fun clear() {
        dir.listFiles()?.forEach { it.delete() }
    }

    private fun file(key: String): File {
        val hash = MessageDigest.getInstance("SHA-256").digest(key.toByteArray()).joinToString("") { "%02x".format(it) }
        return File(dir, "$hash.json")
    }
}
