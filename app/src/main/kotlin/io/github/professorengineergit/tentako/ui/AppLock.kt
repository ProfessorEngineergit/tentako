package io.github.professorengineergit.tentako.ui

import android.content.Context
import android.os.SystemClock
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricManager.Authenticators.BIOMETRIC_WEAK
import androidx.biometric.BiometricManager.Authenticators.DEVICE_CREDENTIAL
import androidx.biometric.BiometricPrompt
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity
import io.github.professorengineergit.tentako.R
import io.github.professorengineergit.tentako.features.issues.IssueIcons

/**
 * The optional app lock. It asks again after the app was away for [GRACE_MILLIS], so a quick
 * look at another app does not lock you out.
 */
object AppLock {
    const val GRACE_MILLIS = 30_000L
    private const val ALLOWED = BIOMETRIC_WEAK or DEVICE_CREDENTIAL
    private var leftAt = 0L
    private var unlocked = false

    /** Android 9 and later only: older versions need an AppCompat dialog this app does not use. */
    fun available(context: Context): Boolean = android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.P &&
        BiometricManager.from(context).canAuthenticate(ALLOWED) == BiometricManager.BIOMETRIC_SUCCESS

    /** The app went to the background. */
    fun left() {
        if (unlocked) leftAt = SystemClock.elapsedRealtime()
    }

    /** Whether the app must be unlocked now. */
    fun needed(enabled: Boolean, context: Context): Boolean {
        if (!enabled || !available(context)) return false
        if (unlocked && SystemClock.elapsedRealtime() - leftAt < GRACE_MILLIS) return false
        unlocked = false
        return true
    }

    fun prompt(activity: FragmentActivity, onUnlocked: () -> Unit) {
        val prompt = BiometricPrompt(activity, ContextCompat.getMainExecutor(activity), object : BiometricPrompt.AuthenticationCallback() {
            override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                unlocked = true
                leftAt = SystemClock.elapsedRealtime()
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

/** Shown instead of the app while it is locked. */
@Composable
fun LockScreen(onUnlock: () -> Unit) {
    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.surface) {
        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
            Icon(IssueIcons.Lock, null, Modifier.size(48.dp), tint = MaterialTheme.colorScheme.primary)
            Spacer(Modifier.height(16.dp))
            Text(stringResource(R.string.lock_title), style = MaterialTheme.typography.headlineSmall)
            Spacer(Modifier.height(24.dp))
            Button(onClick = onUnlock) { Text(stringResource(R.string.lock_unlock)) }
        }
    }
}
