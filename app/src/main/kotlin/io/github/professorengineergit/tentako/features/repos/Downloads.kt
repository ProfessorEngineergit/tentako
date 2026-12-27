package io.github.professorengineergit.tentako.features.repos

import android.app.DownloadManager
import android.content.Context
import android.os.Build
import android.os.Environment
import androidx.core.net.toUri
import io.github.professorengineergit.tentako.R
import io.github.professorengineergit.tentako.core.GitHubException
import io.github.professorengineergit.tentako.core.Hosts
import io.github.professorengineergit.tentako.data.AppGraph
import io.github.professorengineergit.tentako.ui.Snack
import io.github.professorengineergit.tentako.ui.Snacks
import io.github.professorengineergit.tentako.ui.problem
import java.net.URI
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * via DownloadManager (progress in the shade). Private archives and release files need the token, but only
 * GitHub's API gets it: we ask there for the short-lived address first. false on Android <= 9 (can't write
 * to Downloads), caller falls back to the browser
 */
object Downloads {
    /** else the browser does it */
    val saves get() = Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q

    fun enqueue(context: Context, url: String, fileName: String, accept: String = OCTETS): Boolean {
        if (!saves) return false
        val name = safeName(fileName)
        val token = AppGraph.session.token
        if (accept == RAW || token == null || AppGraph.session.demo) return start(context, url, name, accept, token.takeIf { isApi(url) })
        AppGraph.scope.launch {
            try {
                val api = apiUrl(url)
                val direct = if (api == null) null else redirect(api, accept, token)
                val ok = when {
                    direct != null -> start(context, direct, fileName(direct) ?: name, accept, null)
                    api != null -> start(context, api, name, accept, token)
                    else -> start(context, url, name, accept, null)
                }
                if (!ok) Snacks.show(Snack(R.string.repos_snack_download_failed, listOf(name)))
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                val why = e.problem(context)
                Snacks.show(Snack(why.text, listOfNotNull(why.arg)))
            }
        }
        return true
    }

    /** a file an Actions run left behind. false: the browser has to do it */
    fun artifact(context: Context, repo: String, id: Long, name: String): Boolean {
        if (AppGraph.session.token == null || AppGraph.session.demo) return false
        return enqueue(context, "${Hosts.api}/repos/$repo/actions/artifacts/$id/zip", "$name.zip", JSON)
    }

    private fun start(context: Context, url: String, name: String, accept: String, token: String?): Boolean {
        val manager = context.getSystemService(DownloadManager::class.java) ?: return false
        return runCatching {
            val request = DownloadManager.Request(url.toUri())
                .setTitle(name)
                .setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED)
                .setDestinationInExternalPublicDir(Environment.DIRECTORY_DOWNLOADS, name)
            if (isApi(url)) {
                token?.let { request.addRequestHeader("Authorization", "token $it") }
                request.addRequestHeader("Accept", accept)
            }
            manager.enqueue(request)
        }.isSuccess
    }

    /** the active account's own server, nobody else gets its token */
    internal fun isApi(url: String) = url.startsWith("${Hosts.api}/")

    /** API address of a file linked on the website, null if there is none */
    private suspend fun apiUrl(url: String): String? {
        if (isApi(url)) return url
        archive(url)?.let { return it }
        val (repo, tag, name) = releaseFile(url) ?: return null
        return ReposSource.release(repo, tag, false).value.assets.firstOrNull { it.name == name }?.apiUrl
    }

    // the token stays here, the storage behind refuses requests that carry one
    private suspend fun redirect(url: String, accept: String, token: String): String? = withContext(Dispatchers.IO) {
        require(isApi(url)) { "Only the account's own API" }
        val request = okhttp3.Request.Builder().url(url).header("Authorization", "token $token").header("Accept", accept).build()
        AppGraph.imageHttp.newBuilder().followRedirects(false).followSslRedirects(false).build().newCall(request).execute().use { r ->
            when {
                r.isRedirect -> r.header("Location")?.takeIf { it.startsWith("https://") }
                r.isSuccessful -> null
                else -> throw GitHubException(r.code, "HTTP ${r.code}")
            }
        }
    }

    private fun parts(url: String): List<String> {
        val uri = runCatching { URI(url.trim()) }.getOrNull() ?: return emptyList()
        if (uri.host?.lowercase() != Hosts.webHost) return emptyList()
        return uri.path.orEmpty().split('/').filter { it.isNotEmpty() }
    }

    /** /o/r/archive/refs/heads/main.zip -> zipball of main */
    internal fun archive(url: String): String? {
        val p = parts(url)
        if (p.size < 4 || p[2] != "archive") return null
        val rest = p.drop(3).let { if (it.size > 2 && it[0] == "refs") it.drop(2) else it }.joinToString("/")
        val (kind, ref) = when {
            rest.endsWith(".zip") -> "zipball" to rest.removeSuffix(".zip")
            rest.endsWith(".tar.gz") -> "tarball" to rest.removeSuffix(".tar.gz")
            else -> return null
        }
        return "${Hosts.api}/repos/${p[0]}/${p[1]}/$kind/${RepoPaths.encodePath(ref)}"
    }

    /** (repo, tag, file); a tag can contain slashes */
    internal fun releaseFile(url: String): Triple<String, String, String>? {
        val p = parts(url)
        if (p.size < 6 || p[2] != "releases" || p[3] != "download") return null
        return Triple("${p[0]}/${p[1]}", p.subList(4, p.size - 1).joinToString("/"), p.last())
    }

    /** Actions can also keep a file as it is, then only the address says that it's no ZIP */
    internal fun fileName(address: String): String? {
        val query = runCatching { URI(address).rawQuery }.getOrNull() ?: return null
        val header = query.split('&').firstOrNull { it.startsWith("rscd=") } ?: return null
        val name = java.net.URLDecoder.decode(header.removePrefix("rscd="), "UTF-8").substringAfter("filename=\"", "").substringBefore('"')
        return name.takeIf { it.isNotBlank() }?.let(::safeName)
    }

    /** only what file systems forbid goes */
    internal fun safeName(name: String): String =
        name.replace(Regex("[\\\\/:*?\"<>|\\p{Cntrl}]"), "_").trim().ifEmpty { "download" }

    fun repoZip(repo: String, ref: String) = "${Hosts.api}/repos/$repo/zipball/${RepoPaths.encodePath(ref)}"

    /** one file as it is on the branch, private repos too */
    fun rawFile(repo: String, ref: String, path: String) =
        "${Hosts.api}/repos/$repo/contents/${RepoPaths.encodePath(path)}?ref=${java.net.URLEncoder.encode(ref, "UTF-8")}"

    const val RAW = "application/vnd.github.raw"
    private const val JSON = "application/vnd.github+json"
    private const val OCTETS = "application/octet-stream"
}
