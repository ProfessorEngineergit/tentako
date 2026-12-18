package io.github.professorengineergit.tentako.features.repos

import android.app.DownloadManager
import android.content.Context
import android.os.Build
import android.os.Environment
import androidx.core.net.toUri
import io.github.professorengineergit.tentako.data.AppGraph

/**
 * Downloads with Android's download manager, so they show progress in the shade and land in
 * Downloads. API links carry the token, which GitHub swaps for a short-lived link to the file;
 * that is how ZIPs of private repositories work too. Returns false where the app cannot write
 * to Downloads (Android 9 and older), so the caller can open the browser instead.
 */
object Downloads {
    fun enqueue(context: Context, url: String, fileName: String): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return false
        val manager = context.getSystemService(DownloadManager::class.java) ?: return false
        val safe = fileName.replace(Regex("[^A-Za-z0-9._-]"), "_")
        val request = DownloadManager.Request(url.toUri())
            .setTitle(safe)
            .setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED)
            .setDestinationInExternalPublicDir(Environment.DIRECTORY_DOWNLOADS, safe)
        if (url.startsWith("https://api.github.com/")) {
            AppGraph.session.token?.let { request.addRequestHeader("Authorization", "token $it") }
            request.addRequestHeader("Accept", "application/octet-stream")
        }
        return runCatching { manager.enqueue(request) }.isSuccess
    }

    fun repoZip(repo: String, ref: String) = "https://api.github.com/repos/$repo/zipball/$ref"
}
