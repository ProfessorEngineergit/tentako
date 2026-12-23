package io.github.professorengineergit.tentako.ui

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.provider.Settings
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.core.net.toUri
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import io.github.professorengineergit.tentako.R

/** who gets a tapped github.com link */
enum class LinkOwner { TENTAKO, GITHUB_APP, NOBODY }

/**
 * No app may make itself the one for github.com: Android ties the address to GitHub's own app, and only the
 * person can change that. So we find out who has it now and open the right page of the system settings.
 */
object LinkDefault {
    private const val GITHUB_APP = "com.github.android"

    fun owner(context: Context): LinkOwner {
        val link = Intent(Intent.ACTION_VIEW, "https://github.com/octocat/hello-world/issues/1".toUri()).addCategory(Intent.CATEGORY_BROWSABLE)
        return ownerOf(context.packageManager.resolveActivity(link, PackageManager.MATCH_DEFAULT_ONLY)?.activityInfo?.packageName, context.packageName)
    }

    internal fun ownerOf(handler: String?, self: String): LinkOwner = when (handler) {
        self -> LinkOwner.TENTAKO
        GITHUB_APP -> LinkOwner.GITHUB_APP
        // a browser, or the system's question which app to use
        else -> LinkOwner.NOBODY
    }

    /** the page of the app that has to change next */
    fun openSettings(context: Context, owner: LinkOwner) {
        val app = "package:${if (owner == LinkOwner.GITHUB_APP) GITHUB_APP else context.packageName}".toUri()
        val pages = listOfNotNull(
            Settings.ACTION_APP_OPEN_BY_DEFAULT_SETTINGS.takeIf { Build.VERSION.SDK_INT >= Build.VERSION_CODES.S },
            // some makers left that page out, the app's own page leads there too
            Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
        )
        for (page in pages) {
            try {
                return context.startActivity(Intent(page, app))
            } catch (_: ActivityNotFoundException) {
            } catch (_: SecurityException) {
            }
        }
        Snacks.show(Snack(R.string.links_no_settings))
    }
}

/** looked up again on the way back from the system settings */
@Composable
fun rememberLinkOwner(): LinkOwner {
    val context = LocalContext.current
    var owner by remember { mutableStateOf(LinkDefault.owner(context)) }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { owner = LinkDefault.owner(context) }
    return owner
}

/** one step at a time, says so when it is done */
@Composable
fun LinkSteps(modifier: Modifier = Modifier, centered: Boolean = false) {
    val align = if (centered) TextAlign.Center else TextAlign.Start
    val context = LocalContext.current
    val owner = rememberLinkOwner()
    val colors = MaterialTheme.colorScheme
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        if (owner == LinkOwner.TENTAKO) Row(Modifier.fillMaxWidth(), if (centered) Arrangement.Center else Arrangement.Start, Alignment.CenterVertically) {
            Icon(TentakoIcons.Done, null, tint = colors.primary)
            Text(stringResource(R.string.links_ours), Modifier.padding(start = 12.dp), style = MaterialTheme.typography.bodyMedium)
        } else {
            val ask = Build.VERSION.SDK_INT < Build.VERSION_CODES.S
            Text(
                stringResource(
                    when {
                        owner == LinkOwner.GITHUB_APP && ask -> R.string.links_theirs_old
                        owner == LinkOwner.GITHUB_APP -> R.string.links_theirs
                        ask -> R.string.links_free_old
                        else -> R.string.links_free
                    },
                ),
                style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant, textAlign = align, modifier = Modifier.fillMaxWidth(),
            )
            // older versions ask by themselves with the next link
            if (owner == LinkOwner.GITHUB_APP || !ask) FilledTonalButton(onClick = { LinkDefault.openSettings(context, owner) }, modifier = Modifier.fillMaxWidth()) {
                Text(stringResource(if (owner == LinkOwner.GITHUB_APP) R.string.links_theirs_button else R.string.links_free_button))
            }
        }
        Text(stringResource(R.string.links_two_factor), Modifier.fillMaxWidth(), style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant, textAlign = align)
    }
}
