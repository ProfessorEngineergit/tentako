package io.github.professorengineergit.tentako.ui

import android.content.Context
import android.os.SystemClock
import androidx.activity.compose.LocalActivity
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricManager.Authenticators.BIOMETRIC_WEAK
import androidx.biometric.BiometricManager.Authenticators.DEVICE_CREDENTIAL
import androidx.biometric.BiometricPrompt
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity
import io.github.professorengineergit.tentako.R
import io.github.professorengineergit.tentako.features.issues.IssueIcons

// re-asks only after [GRACE_MILLIS] away, so a quick app switch doesn't lock you out
object AppLock {
    const val GRACE_MILLIS = 30_000L
    private const val ALLOWED = BIOMETRIC_WEAK or DEVICE_CREDENTIAL
    /** null while the app is in front */
    private var leftAt: Long? = null
    private var unlocked = false

    fun asks(unlocked: Boolean, leftAt: Long?, now: Long): Boolean = !unlocked || (leftAt != null && now - leftAt >= GRACE_MILLIS)

    /** API 28+, older needs an AppCompat dialog we don't use */
    fun available(context: Context): Boolean = android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.P &&
        BiometricManager.from(context).canAuthenticate(ALLOWED) == BiometricManager.BIOMETRIC_SUCCESS

    /** app went to background */
    fun left() {
        if (unlocked) leftAt = SystemClock.elapsedRealtime()
    }

    fun needed(enabled: Boolean, context: Context): Boolean {
        if (!enabled || !available(context)) return false
        unlocked = !asks(unlocked, leftAt, SystemClock.elapsedRealtime())
        leftAt = null
        return !unlocked
    }

    /** whoever switches the lock on is already inside */
    fun switchedOn() {
        unlocked = true
        leftAt = null
    }

    fun prompt(activity: FragmentActivity, onUnlocked: () -> Unit) {
        val prompt = BiometricPrompt(activity, ContextCompat.getMainExecutor(activity), object : BiometricPrompt.AuthenticationCallback() {
            override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                unlocked = true
                leftAt = null
                onUnlocked()
            }
        })
        val info = BiometricPrompt.PromptInfo.Builder()
            .setTitle(activity.getString(R.string.lock_title))
            .setAllowedAuthenticators(ALLOWED)
            .build()
        runCatching { prompt.authenticate(info) }
    }
}

@Composable
fun LockScreen(onUnlock: () -> Unit) {
    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.surface) {
        Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState()).safeDrawingPadding().padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center,
        ) {
            Icon(IssueIcons.Lock, null, Modifier.size(48.dp), tint = MaterialTheme.colorScheme.primary)
            Spacer(Modifier.height(16.dp))
            Text(stringResource(R.string.lock_title), style = MaterialTheme.typography.headlineSmall, textAlign = TextAlign.Center)
            Spacer(Modifier.height(24.dp))
            Button(onClick = onUnlock) { Text(stringResource(R.string.lock_unlock)) }
        }
    }
}

/** Over everything that is open, sheets and dialogs included; what lies below stays as it was. */
@Composable
fun LockOverlay(onUnlock: () -> Unit) {
    val activity = LocalActivity.current
    // sheets are windows of their own, only a newer window covers them
    LockScreen(onUnlock)
    Dialog(
        onDismissRequest = { activity?.moveTaskToBack(true) },
        properties = DialogProperties(dismissOnClickOutside = false, usePlatformDefaultWidth = false, decorFitsSystemWindows = false),
    ) {
        DialogBars()
        LockScreen(onUnlock)
    }
}
