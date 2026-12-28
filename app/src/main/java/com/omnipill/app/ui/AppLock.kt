package com.omnipill.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import com.omnipill.app.R
import com.omnipill.app.security.AppLockManager

/**
 * Coordinates intentional in-app system pickers (for example the backup/restore document
 * picker) with [AppLockGate] so that returning from the picker does not discard its result
 * behind the lock screen.
 */
object AppLockCoordinator {
    private var suppressNextStopLock = false
    private var suppressNextInitialLock = false

    /** Call immediately before launching an in-app document/activity result picker. */
    fun suppressNextStopLock() {
        suppressNextStopLock = true
    }

    internal fun consumeStopLockSuppressed(): Boolean {
        val suppressed = suppressNextStopLock
        suppressNextStopLock = false
        return suppressed
    }

    /** Call immediately before recreating the Activity for an in-app language/theme change. */
    fun suppressNextInitialLock() {
        suppressNextInitialLock = true
    }

    /** Suppress both the outgoing Activity's stop-lock and the incoming Activity's cold-start lock. */
    fun suppressForRecreate() {
        suppressNextStopLock = true
        suppressNextInitialLock = true
    }

    internal fun consumeInitialLockSuppressed(): Boolean {
        val suppressed = suppressNextInitialLock
        suppressNextInitialLock = false
        return suppressed
    }
}

/**
 * Wraps the app content and shows the PIN screen whenever a lock is enabled and the app has
 * just been launched or has left the foreground (Home, Back, app switch or screen off).
 */
@Composable
fun AppLockGate(content: @Composable () -> Unit) {
    val context = LocalContext.current
    var enabled by remember { mutableStateOf(AppLockManager.isEnabled(context)) }
    var locked by remember {
        // An intentional in-app language/theme recreation keeps the unlocked session.
        val skipInitialLock = AppLockCoordinator.consumeInitialLockSuppressed()
        mutableStateOf(enabled && !skipInitialLock)
    }
    val lifecycleOwner = LocalLifecycleOwner.current

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_STOP -> {
                    // Read the preference fresh: the user may have enabled the lock in Settings
                    // during this same Activity session.
                    val suppressed = AppLockCoordinator.consumeStopLockSuppressed()
                    enabled = AppLockManager.isEnabled(context)
                    if (enabled && !suppressed) locked = true
                }
                Lifecycle.Event.ON_START -> {
                    enabled = AppLockManager.isEnabled(context)
                    if (!enabled) locked = false
                }
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    if (enabled && locked) {
        AppLockScreen(
            onUnlock = { pin ->
                val ok = AppLockManager.verifyPin(context, pin)
                if (ok) locked = false
                ok
            }
        )
    } else {
        content()
    }
}

@Composable
fun AppLockScreen(onUnlock: (String) -> Boolean) {
    var pin by remember { mutableStateOf("") }
    var error by remember { mutableStateOf(false) }
    fun attempt() {
        if (pin.isEmpty()) return
        error = !onUnlock(pin)
        if (error) pin = ""
    }

    Surface(
        modifier = Modifier.fillMaxSize(),
        color = MaterialTheme.colorScheme.background
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 28.dp),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Box(
                modifier = Modifier
                    .size(72.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.primaryContainer),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    painter = painterResource(R.drawable.ic_pill),
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(40.dp)
                )
            }
            Spacer(Modifier.height(18.dp))
            Text(
                text = stringResource(R.string.app_lock_title),
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onBackground,
                modifier = Modifier.semantics { heading() }
            )
            Spacer(Modifier.height(6.dp))
            Text(
                text = stringResource(R.string.app_lock_subtitle),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(Modifier.height(22.dp))
            OutlinedTextField(
                value = pin,
                onValueChange = { value ->
                    pin = value.filter { it.isDigit() }
                        .take(AppLockManager.MAX_PIN_LENGTH)
                    error = false
                },
                label = { Text(stringResource(R.string.app_lock_pin_label)) },
                singleLine = true,
                isError = error,
                visualTransformation = PasswordVisualTransformation(),
                keyboardOptions = KeyboardOptions(
                    keyboardType = KeyboardType.NumberPassword,
                    imeAction = ImeAction.Done
                ),
                keyboardActions = KeyboardActions(onDone = { attempt() }),
                supportingText = if (error) {
                    {
                        Text(
                            text = stringResource(R.string.app_lock_incorrect),
                            color = MaterialTheme.colorScheme.error
                        )
                    }
                } else {
                    null
                },
                modifier = Modifier.fillMaxWidth()
            )
            Spacer(Modifier.height(14.dp))
            Button(
                onClick = { attempt() },
                enabled = pin.isNotEmpty(),
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(stringResource(R.string.app_lock_unlock))
            }
        }
    }
}
