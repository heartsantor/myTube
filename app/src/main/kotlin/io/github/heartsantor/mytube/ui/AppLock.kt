package io.github.heartsantor.mytube.ui

import android.app.Activity
import android.app.KeyguardManager
import android.hardware.biometrics.BiometricManager.Authenticators
import android.hardware.biometrics.BiometricPrompt
import android.os.Build
import android.os.CancellationSignal
import android.os.SystemClock
import android.view.WindowManager
import androidx.activity.compose.LocalActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts.StartActivityForResult
import androidx.annotation.RequiresApi
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.withResumed
import io.github.heartsantor.mytube.R
import io.github.heartsantor.mytube.ui.components.PrimaryButton
import java.util.concurrent.TimeUnit

/**
 * Keeps others out of the app. Who is there, the screen lock of the device finds out.
 *
 * @param afterMin how long somebody may be away without being asked; null while the lock is off
 */
@Stable
class AppLock(
    private val afterMin: () -> Int?,
    private val hasScreenLock: () -> Boolean,
    private val clock: () -> Long = SystemClock::elapsedRealtime,
) {
    /** Somebody who removes the screen lock of the device removes this one too. */
    val isOn get() = afterMin() != null && hasScreenLock()
    var isLocked by mutableStateOf(isOn)
        private set
    private var leftAt: Long? = null

    /** May come twice: once with the small window of a video, and once more when that is closed. */
    fun left() {
        if (leftAt == null) leftAt = clock()
    }

    fun returned() {
        val away = clock() - (leftAt ?: return)
        leftAt = null
        val limit = afterMin() ?: return
        if (away >= TimeUnit.MINUTES.toMillis(limit.toLong()) && hasScreenLock()) isLocked = true
    }

    fun unlock() {
        // On some phones the PIN page covers the app, so coming back from it follows.
        leftAt = null
        isLocked = false
    }
}

/** Lies above everything, also above open dialogs, which have windows of their own. */
@Composable
fun LockScreen(onUnlock: () -> Unit) {
    val activity = LocalActivity.current ?: return
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val ask = rememberScreenLock(activity, onUnlock)
    LaunchedEffect(Unit) { lifecycle.withResumed(ask) }
    Dialog({ activity.moveTaskToBack(true) }, DialogProperties(dismissOnClickOutside = false, usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        val colors = MaterialTheme.colorScheme
        Column(
            Modifier.fillMaxSize().background(colors.background).padding(32.dp),
            Arrangement.spacedBy(20.dp, Alignment.CenterVertically),
            Alignment.CenterHorizontally,
        ) {
            Icon(Icons.Outlined.Lock, null, Modifier.size(48.dp), tint = colors.onSurfaceVariant)
            Text(
                stringResource(R.string.app_locked),
                Modifier.semantics { heading() },
                color = colors.onSurface,
                style = MaterialTheme.typography.titleLarge,
                textAlign = TextAlign.Center,
            )
            PrimaryButton(stringResource(R.string.unlock), ask)
        }
    }
}

/** Returns what shows the fingerprint, face or PIN page of the device. */
@Composable
private fun rememberScreenLock(activity: Activity, onUnlock: () -> Unit): () -> Unit {
    val title = stringResource(R.string.app_locked)
    val keyguard = remember(activity) { activity.getSystemService(KeyguardManager::class.java) }
    val launcher = rememberLauncherForActivityResult(StartActivityForResult()) { if (it.resultCode == Activity.RESULT_OK) onUnlock() }
    val cancellation = remember { mutableStateOf<CancellationSignal?>(null) }
    DisposableEffect(Unit) { onDispose { cancellation.value?.cancel() } }
    return {
        if (!keyguard.isDeviceSecure) onUnlock()
        else if (Build.VERSION.SDK_INT >= 30) {
            cancellation.value?.cancel()
            cancellation.value = CancellationSignal().also { askForFingerprintOrPin(activity, title, it, onUnlock) }
        } else {
            @Suppress("DEPRECATION")
            keyguard.createConfirmDeviceCredentialIntent(title, null)?.let(launcher::launch)
        }
    }
}

@RequiresApi(30)
private fun askForFingerprintOrPin(activity: Activity, title: String, cancellation: CancellationSignal, onUnlock: () -> Unit) {
    val onResult = object : BiometricPrompt.AuthenticationCallback() {
        override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) = onUnlock()
    }
    BiometricPrompt.Builder(activity)
        .setTitle(title)
        .setAllowedAuthenticators(Authenticators.BIOMETRIC_WEAK or Authenticators.DEVICE_CREDENTIAL)
        .build()
        .authenticate(cancellation, activity.mainExecutor, onResult)
}

/** Keeps the last picture of the app out of the list of open apps. Before Android 13 this also forbids screenshots. */
@Composable
fun HideFromRecents(hidden: Boolean) {
    val activity = LocalActivity.current ?: return
    LaunchedEffect(activity, hidden) {
        when {
            Build.VERSION.SDK_INT >= 33 -> activity.setRecentsScreenshotEnabled(!hidden)
            hidden -> activity.window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
            else -> activity.window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
        }
    }
}
