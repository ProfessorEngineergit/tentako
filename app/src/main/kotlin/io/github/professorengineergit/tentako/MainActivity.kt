package io.github.professorengineergit.tentako

import io.github.professorengineergit.tentako.background.ours
import io.github.professorengineergit.tentako.background.Notifier
import io.github.professorengineergit.tentako.background.ownThread
import io.github.professorengineergit.tentako.background.isOurs
import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import io.github.professorengineergit.tentako.core.GitHubLinks
import io.github.professorengineergit.tentako.core.Hosts
import io.github.professorengineergit.tentako.background.ownAccount
import io.github.professorengineergit.tentako.data.AppGraph
import io.github.professorengineergit.tentako.ui.MainViewModel
import io.github.professorengineergit.tentako.ui.Snack
import io.github.professorengineergit.tentako.ui.Snacks
import io.github.professorengineergit.tentako.ui.TentakoApp
import io.github.professorengineergit.tentako.ui.isDark
import kotlinx.coroutines.launch

class MainActivity : androidx.fragment.app.FragmentActivity() {
    override fun attachBaseContext(newBase: android.content.Context) {
        super.attachBaseContext(io.github.professorengineergit.tentako.data.AppLanguage.wrap(newBase))
    }

    private val model: MainViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // text fields keep clear of the keyboard themselves
        window.setSoftInputMode(android.view.WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE)
        if (savedInstanceState == null) handle(intent, cold = true)
        // account switched: fresh screens, nothing from the previous one
        lifecycleScope.launch {
            AppGraph.accountSwitched.collect {
                val restart = Intent(this@MainActivity, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
                AppGraph.linkAfterSwitch?.let { restart.setAction(Intent.ACTION_VIEW).setData(android.net.Uri.parse(it)).ours(this@MainActivity) }
                AppGraph.linkAfterSwitch = null
                startActivity(restart)
                finish()
            }
        }
        setContent {
            val settings by AppGraph.settings.state.collectAsStateWithLifecycle()
            val dark = isDark(settings, isSystemInDarkTheme())
            LaunchedEffect(dark) {
                val style = if (dark) SystemBarStyle.dark(Color.TRANSPARENT) else SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT)
                enableEdgeToEdge(style, style)
            }
            LaunchedEffect(settings.appLock) { hideFromRecents(settings.appLock) }
            TentakoApp(model, locked, ::unlock)
        }
    }

    private var locked by androidx.compose.runtime.mutableStateOf(false)

    /** a locked app must not show its content in the list of recent apps either */
    private fun hideFromRecents(hide: Boolean) {
        if (android.os.Build.VERSION.SDK_INT >= 33) setRecentsScreenshotEnabled(!hide)
        else window.setFlags(if (hide) android.view.WindowManager.LayoutParams.FLAG_SECURE else 0, android.view.WindowManager.LayoutParams.FLAG_SECURE)
    }

    private fun unlock() = io.github.professorengineergit.tentako.ui.AppLock.prompt(this) { locked = false }

    override fun onStart() {
        super.onStart()
        model.inFront.value = true
        io.github.professorengineergit.tentako.ui.StarAsk.used()
        if (io.github.professorengineergit.tentako.ui.AppLock.needed(AppGraph.settings.value.appLock, this)) {
            locked = true
            unlock()
        }
    }

    override fun onStop() {
        super.onStop()
        model.inFront.value = false
        if (!isChangingConfigurations) io.github.professorengineergit.tentako.ui.AppLock.left()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handle(intent)
    }

    /** [cold]: no screen exists yet, so there is nothing to restart */
    private fun handle(intent: Intent, cold: Boolean = false) {
        val shared = intent.takeIf { it.action == Intent.ACTION_SEND }?.getStringExtra(Intent.EXTRA_TEXT)
        val link = when (intent.action) {
            Intent.ACTION_VIEW -> intent.dataString
            Intent.ACTION_SEND -> shared?.let(::linkIn)
            else -> null
        }
        intent.getStringExtra("io.github.professorengineergit.tentako.extra.SECTION")?.let(model::openSection)
        // any app can send anything here, only let https links through
        val safe = link?.takeIf { it.startsWith("https://") }
        // notification for another account: switch first, then open
        val account = intent.ownAccount(this)
        if (account != null && account != AppGraph.session.active.value && account in AppGraph.session.accounts.value) {
            if (!AppGraph.switchAccount(account, safe)) {
                // the active account may not even see it
                Snacks.show(Snack(R.string.accounts_wait_for_outbox))
                return
            }
            if (!cold) return seen(intent)
            AppGraph.linkAfterSwitch = null
        }
        seen(intent)
        val pictures = sharedPictures(intent)
        if (pictures.isNotEmpty()) {
            io.github.professorengineergit.tentako.features.issues.SharedPictures.waiting.value = pictures
            model.report()
        } else if (safe != null) model.openLink(safe, fromOutside = true, here = intent.isOurs(this))
        else if (shared != null) Snacks.show(Snack(R.string.share_no_link))
    }

    /** only what another app really hands over, a path could point into our own files */
    private fun sharedPictures(intent: Intent): List<android.net.Uri> {
        if (intent.type?.startsWith("image/") != true) return emptyList()
        val all = when (intent.action) {
            Intent.ACTION_SEND -> listOfNotNull(androidx.core.content.IntentCompat.getParcelableExtra(intent, Intent.EXTRA_STREAM, android.net.Uri::class.java))
            Intent.ACTION_SEND_MULTIPLE -> androidx.core.content.IntentCompat.getParcelableArrayListExtra(intent, Intent.EXTRA_STREAM, android.net.Uri::class.java).orEmpty()
            else -> emptyList()
        }
        return all.filter { it.scheme == "content" && it.authority?.startsWith(packageName) == false }.take(10)
    }

    /** opened from the shade or a widget: the same as a tap in the inbox */
    private fun seen(intent: Intent) {
        val thread = intent.ownThread(this) ?: return
        if (AppGraph.session.demo || !AppGraph.settings.value.openMarksRead) return
        AppGraph.outbox.add(io.github.professorengineergit.tentako.data.Outbox.Kind.READ, 0, threadId = thread, account = intent.ownAccount(this) ?: AppGraph.session.active.value)
        Notifier(this).let { it.cancel(thread); it.updateSummary(silent = true, removed = listOf(thread)) }
    }
}

/** first link in shared text that belongs to GitHub or to the active account's own server */
internal fun linkIn(text: String): String? = GitHubLinks.findIn(text)
    ?: Regex("""https://${Regex.escape(Hosts.webHost)}/[^\s<>"')\]]+""").find(text)?.value?.trimEnd('.', ',', ';', ':', '!', '?')
