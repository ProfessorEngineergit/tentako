package io.github.professorengineergit.tentako

import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import io.github.professorengineergit.tentako.core.GitHubLinks
import io.github.professorengineergit.tentako.data.AppGraph
import io.github.professorengineergit.tentako.ui.MainViewModel
import io.github.professorengineergit.tentako.ui.TentakoApp
import io.github.professorengineergit.tentako.ui.isDark
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    private val model: MainViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (savedInstanceState == null) handle(intent)
        // Another account took over: start over with fresh screens, nothing of the previous one.
        lifecycleScope.launch {
            AppGraph.accountSwitched.collect {
                val restart = Intent(this@MainActivity, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
                AppGraph.linkAfterSwitch?.let { restart.setAction(Intent.ACTION_VIEW).setData(android.net.Uri.parse(it)) }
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
            TentakoApp(model)
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handle(intent)
    }

    private fun handle(intent: Intent) {
        val link = when (intent.action) {
            Intent.ACTION_VIEW -> intent.dataString
            Intent.ACTION_SEND -> intent.getStringExtra(Intent.EXTRA_TEXT)?.let(GitHubLinks::findIn)
            else -> null
        }
        intent.getStringExtra("io.github.professorengineergit.tentako.extra.SECTION")?.let(model::openSection)
        // A notification of another signed-in account: switch to it, then open the thread there.
        val account = intent.getStringExtra(io.github.professorengineergit.tentako.background.EXTRA_ACCOUNT)
        if (account != null && account != AppGraph.session.active.value && account in AppGraph.session.accounts.value) {
            val safe = link?.takeIf { it.startsWith("https://") }
            if (AppGraph.switchAccount(account, safe)) return
        }
        // Other apps can send anything here, so only web links get through.
        link?.takeIf { it.startsWith("https://") }?.let(model::openLink)
    }
}
