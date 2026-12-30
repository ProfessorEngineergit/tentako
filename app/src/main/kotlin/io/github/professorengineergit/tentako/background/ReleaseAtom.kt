package io.github.professorengineergit.tentako.background

import io.github.professorengineergit.tentako.core.GitHubApi
import io.github.professorengineergit.tentako.core.GitHubException
import io.github.professorengineergit.tentako.core.Hosts
import io.github.professorengineergit.tentako.core.OfflineException
import io.github.professorengineergit.tentako.data.AppGraph
import java.io.IOException
import java.net.URLDecoder
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.Request

/**
 * The releases of a public repository as the website's feed has them. It costs nothing of the 60 requests
 * an hour that GitHub gives to somebody without an account
 */
object ReleaseAtom {
    private val LINK = Regex("<link[^>]*href=\"[^\"]*/releases/tag/([^\"]+)\"")
    private val TITLE = Regex("<title>(.*?)</title>", RegexOption.DOT_MATCHES_ALL)
    private val UPDATED = Regex("<updated>(.*?)</updated>")
    private val EARLY = Regex("(^|[^a-z])(alpha|beta|rc|pre|preview|nightly|canary|dev|snapshot)([^a-z]|$)")

    /** newest first */
    fun parse(repo: String, xml: String): List<WatchedRelease> = xml.split("<entry>").drop(1).mapNotNull { entry ->
        val path = LINK.find(entry)?.groupValues?.get(1)?.let(::plain) ?: return@mapNotNull null
        // a plus is a plus in a path
        val tag = runCatching { URLDecoder.decode(path.replace("+", "%2B"), "UTF-8") }.getOrDefault(path)
        val at = UPDATED.find(entry)?.groupValues?.get(1)?.let { runCatching { GitHubApi.time(it) }.getOrNull() } ?: return@mapNotNull null
        val title = TITLE.find(entry)?.groupValues?.get(1)?.let(::plain)?.trim().orEmpty()
        WatchedRelease(repo, tag, title.takeIf { it != tag }.orEmpty(), false, at, "${Hosts.web}/$repo/releases/tag/$path")
    }.sortedByDescending { it.publishedAt }

    /** only a guess from the name, for when GitHub can't be asked */
    fun looksEarly(tag: String): Boolean = EARLY.containsMatchIn(tag.lowercase())

    suspend fun load(repo: String): List<WatchedRelease> = withContext(Dispatchers.IO) {
        val body = try {
            AppGraph.imageHttp.newCall(Request.Builder().url("${Hosts.web}/$repo/releases.atom").build()).execute().use { answer ->
                if (!answer.isSuccessful) throw GitHubException(answer.code, "HTTP ${answer.code}")
                answer.body.string()
            }
        } catch (e: IOException) {
            throw if (e is OfflineException) e else OfflineException(e)
        }
        parse(repo, body)
    }

    private fun plain(text: String) = text.replace("&lt;", "<").replace("&gt;", ">").replace("&quot;", "\"").replace("&#39;", "'").replace("&amp;", "&")
}
