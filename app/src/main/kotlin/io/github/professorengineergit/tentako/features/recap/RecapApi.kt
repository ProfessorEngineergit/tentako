package io.github.professorengineergit.tentako.features.recap

import android.content.Context
import android.graphics.Bitmap
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import coil3.imageLoader
import coil3.request.ImageRequest
import coil3.request.allowHardware
import coil3.toBitmap
import io.github.professorengineergit.tentako.core.GitHubApi
import io.github.professorengineergit.tentako.core.GitHubException
import io.github.professorengineergit.tentako.core.Loaded
import io.github.professorengineergit.tentako.data.AppGraph
import java.time.LocalDate

internal object RecapApi {
    /** always asks GitHub, a kept answer is only for offline. [who] null: the account itself, [account] null: the one signed in now */
    suspend fun load(year: Int, who: String? = null, account: String? = null): Loaded<Recap> {
        if (AppGraph.session.demo) return Loaded(RecapDemo.recap(year, who), System.currentTimeMillis(), null)
        val api: GitHubApi = if (account != null && account != AppGraph.session.active.value) AppGraph.apiFor(account) else AppGraph.api
        val page = api.query(Recap.query(year, who), key = "recap:$year" + who?.let { ":${it.lowercase()}" }.orEmpty(), partial = true)
        return Loaded(Recap.parse(page.value, year) ?: throw GitHubException(404, "No contributions"), page.fetchedAt, page.stale)
    }

    suspend fun avatar(context: Context, recap: Recap): Bitmap? {
        val url = recap.avatar ?: return null
        return runCatching { context.imageLoader.execute(ImageRequest.Builder(context).data(url).size(400).allowHardware(false).build()).image?.toBitmap() }.getOrNull()
    }
}

/** the card over the profile, put away once per year */
internal object RecapCardState {
    private val prefs by lazy { AppGraph.context.getSharedPreferences("recap", Context.MODE_PRIVATE) }
    private var put: Int? = null
    private var changes by mutableIntStateOf(0)

    fun shows(today: LocalDate): Boolean {
        changes
        return Recap.season(today) && (put ?: prefs.getInt("hidden", 0).also { put = it }) != Recap.year(today)
    }

    fun hide(today: LocalDate) {
        put = Recap.year(today)
        prefs.edit().putInt("hidden", Recap.year(today)).apply()
        changes++
    }
}
