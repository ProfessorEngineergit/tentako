package io.github.professorengineergit.tentako

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import androidx.browser.customtabs.CustomTabColorSchemeParams
import androidx.browser.customtabs.CustomTabsClient
import androidx.browser.customtabs.CustomTabsIntent
import androidx.core.net.toUri
import io.github.professorengineergit.tentako.data.AppGraph
import io.github.professorengineergit.tentako.data.WebMode
import io.github.professorengineergit.tentako.ui.Snack
import io.github.professorengineergit.tentako.ui.Snacks

/** custom tabs in app colours. Offline: show a note instead of a browser error page */
fun openWeb(context: Context, url: String, toolbar: Int, toolbarDark: Int) {
    val uri = url.toUri()
    if (uri.scheme != "https" && uri.scheme != "http") return
    if (!AppGraph.connectivity.state.value.online) {
        Snacks.show(Snack(R.string.web_offline))
        return
    }
    // neutral URL so Tentako itself isn't among the results
    val probe = Intent(Intent.ACTION_VIEW, "https://example.com".toUri()).addCategory(Intent.CATEGORY_BROWSABLE)
    val browsers = context.packageManager.queryIntentActivities(probe, PackageManager.MATCH_ALL)
        .map { it.activityInfo.packageName }
        .filter { it != context.packageName }
    val preferred = context.packageManager.resolveActivity(probe, 0)?.activityInfo?.packageName
    val browser = preferred?.takeIf { it in browsers } ?: browsers.firstOrNull()
    try {
        if (AppGraph.settings.value.web == WebMode.BROWSER || browser == null) {
            context.startActivity(Intent(Intent.ACTION_VIEW, uri).addCategory(Intent.CATEGORY_BROWSABLE).setPackage(browser))
            return
        }
        val tabs = CustomTabsClient.getPackageName(context, browsers) ?: browser
        val tab = CustomTabsIntent.Builder()
            .setShowTitle(true)
            .setShareState(CustomTabsIntent.SHARE_STATE_ON)
            .setDefaultColorSchemeParams(CustomTabColorSchemeParams.Builder().setToolbarColor(toolbar).build())
            .setColorSchemeParams(CustomTabsIntent.COLOR_SCHEME_DARK, CustomTabColorSchemeParams.Builder().setToolbarColor(toolbarDark).build())
            .build()
        tab.intent.setPackage(tabs)
        tab.launchUrl(context, uri)
    } catch (_: ActivityNotFoundException) {
        Snacks.show(Snack(R.string.web_no_browser))
    }
}
