@file:OptIn(ExperimentalMaterial3Api::class)

package com.omnipill.app.ui

import android.app.Activity
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.omnipill.app.R
import com.omnipill.app.util.AppLocale
import com.omnipill.app.util.AppTheme
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun SettingsScreen(
    viewModel: PillViewModel,
    modifier: Modifier = Modifier,
    listState: LazyListState = rememberLazyListState()
) {
    val context = LocalContext.current
    val lockEnabled by viewModel.appLockEnabled.collectAsState()
    val languageTag = remember { AppLocale.currentTag(context) }
    val themeMode = remember { AppTheme.currentMode(context) }
    val dynamicColor = remember { AppTheme.isDynamicColorEnabled(context) }
    var showBackupDialog by remember { mutableStateOf(false) }
    var showRestoreDialog by remember { mutableStateOf(false) }
    var lockDialog by remember { mutableStateOf<LockDialogMode?>(null) }
    var showLanguageDialog by remember { mutableStateOf(false) }
    var showThemeDialog by remember { mutableStateOf(false) }
    var pendingBackupPassword by remember { mutableStateOf<String?>(null) }
    var pendingRestorePassword by remember { mutableStateOf<String?>(null) }
    var pendingMerge by remember { mutableStateOf(false) }

    val createBackupLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/json")
    ) { uri ->
        if (uri != null) viewModel.exportBackup(uri, pendingBackupPassword)
        pendingBackupPassword = null
    }
    val openRestoreLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) viewModel.importBackup(uri, pendingRestorePassword, pendingMerge)
        pendingRestorePassword = null
    }

    LazyColumn(
        state = listState,
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 104.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item(key = "app_lock_card") {
            SettingsCard(
                title = stringResource(R.string.settings_app_lock_title),
                subtitle = stringResource(
                    if (lockEnabled) R.string.settings_app_lock_subtitle_on
                    else R.string.settings_app_lock_subtitle_off
                )
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    if (lockEnabled) {
                        OutlinedButton(
                            onClick = { lockDialog = LockDialogMode.CHANGE },
                            modifier = Modifier.weight(1f)
                        ) { Text(stringResource(R.string.settings_change_pin)) }
                        OutlinedButton(
                            onClick = { lockDialog = LockDialogMode.DISABLE },
                            modifier = Modifier.weight(1f)
                        ) { Text(stringResource(R.string.settings_turn_off_lock)) }
                    } else {
                        Button(
                            onClick = { lockDialog = LockDialogMode.SET },
                            modifier = Modifier.weight(1f)
                        ) { Text(stringResource(R.string.settings_set_pin)) }
                    }
                }
            }
        }
        item(key = "language_card") {
            SettingsCard(
                title = stringResource(R.string.settings_language_title),
                subtitle = stringResource(R.string.settings_language_subtitle)
            ) {
                OutlinedButton(
                    onClick = { showLanguageDialog = true },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(languageLabel(languageTag) + " · " + stringResource(R.string.settings_change_language))
                }
            }
        }
        item(key = "theme_card") {
            SettingsCard(
                title = stringResource(R.string.settings_theme_title),
                subtitle = stringResource(R.string.settings_theme_subtitle)
            ) {
                OutlinedButton(
                    onClick = { showThemeDialog = true },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(themeLabel(themeMode) + " · " + stringResource(R.string.settings_theme_change))
                }
            }
        }
        item(key = "backup_card") {
            SettingsCard(
                title = stringResource(R.string.settings_backup_title),
                subtitle = stringResource(R.string.settings_backup_subtitle)
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Button(onClick = { showBackupDialog = true }, modifier = Modifier.weight(1f)) {
                        Text(stringResource(R.string.settings_back_up))
                    }
                    OutlinedButton(onClick = { showRestoreDialog = true }, modifier = Modifier.weight(1f)) {
                        Text(stringResource(R.string.settings_restore))
                    }
                }
            }
        }
        item(key = "privacy_note") {
            SettingsCard(
                title = stringResource(R.string.settings_privacy_title),
                subtitle = stringResource(R.string.settings_privacy_subtitle)
            )
        }
    }

    lockDialog?.let { mode ->
        LockPinDialog(
            mode = mode,
            onDismiss = { lockDialog = null },
            onSubmit = { currentPin, newPin ->
                val ok = when (mode) {
                    LockDialogMode.SET -> {
                        viewModel.setAppLockPin(newPin)
                        true
                    }
                    LockDialogMode.CHANGE -> viewModel.changeAppLockPin(currentPin, newPin)
                    LockDialogMode.DISABLE -> viewModel.disableAppLock(currentPin)
                }
                if (ok) lockDialog = null
                ok
            }
        )
    }
    if (showLanguageDialog) {
        LanguageDialog(
            selected = languageTag,
            onDismiss = { showLanguageDialog = false },
            onSelect = { tag ->
                showLanguageDialog = false
                if (tag != languageTag) {
                    val activity = context as? Activity
                    if (activity != null) AppLockCoordinator.suppressForRecreate()
                    val systemRecreated = AppLocale.setLanguage(context, tag)
                    // Android 13+ recreates the Activity when LocaleManager changes the locale;
                    // only fall back to a manual recreate on older versions.
                    if (activity != null && !systemRecreated) activity.recreate()
                }
            }
        )
    }
    if (showThemeDialog) {
        ThemeDialog(
            selected = themeMode,
            dynamicEnabled = dynamicColor,
            onDismiss = { showThemeDialog = false },
            onSelectMode = { mode ->
                showThemeDialog = false
                if (mode != themeMode) {
                    AppTheme.setMode(context, mode)
                    (context as? Activity)?.let { activity ->
                        AppLockCoordinator.suppressForRecreate()
                        activity.recreate()
                    }
                }
            },
            onToggleDynamic = { enabled ->
                showThemeDialog = false
                if (enabled != dynamicColor) {
                    AppTheme.setDynamicColorEnabled(context, enabled)
                    (context as? Activity)?.let { activity ->
                        AppLockCoordinator.suppressForRecreate()
                        activity.recreate()
                    }
                }
            }
        )
    }
    if (showBackupDialog) {
        BackupPasswordDialog(
            onDismiss = { showBackupDialog = false },
            onConfirm = { password ->
                pendingBackupPassword = password
                showBackupDialog = false
                val stamp = SimpleDateFormat("yyyyMMdd-HHmm", Locale.US).format(Date())
                AppLockCoordinator.suppressNextStopLock()
                createBackupLauncher.launch("pill-reminder-backup-$stamp.pillreminder")
            }
        )
    }
    if (showRestoreDialog) {
        RestoreDialog(
            onDismiss = { showRestoreDialog = false },
            onConfirm = { password, merge ->
                pendingRestorePassword = password
                pendingMerge = merge
                showRestoreDialog = false
                AppLockCoordinator.suppressNextStopLock()
                openRestoreLauncher.launch(arrayOf("application/json", "application/octet-stream", "*/*"))
            }
        )
    }
}

@Composable
private fun SettingsCard(
    title: String,
    subtitle: String,
    content: (@Composable () -> Unit)? = null
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f)
        )
    ) {
        Column(modifier = Modifier.fillMaxWidth().padding(16.dp)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.semantics { heading() }
            )
            Spacer(Modifier.height(4.dp))
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            if (content != null) {
                Spacer(Modifier.height(12.dp))
                content()
            }
        }
    }
}

/** An empty password means "no encryption" and never requires confirmation. */
internal fun isBackupPasswordConfirmed(password: String, confirm: String): Boolean =
    password.isEmpty() || password == confirm

@Composable
private fun BackupPasswordDialog(
    onDismiss: () -> Unit,
    onConfirm: (String?) -> Unit
) {
    val context = LocalContext.current
    var password by remember { mutableStateOf("") }
    var confirm by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.backup_dialog_title), fontWeight = FontWeight.Bold) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = stringResource(R.string.backup_dialog_desc),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                OutlinedTextField(
                    value = password,
                    onValueChange = {
                        password = it
                        if (it.isEmpty()) confirm = ""
                        error = null
                    },
                    label = { Text(stringResource(R.string.backup_password_optional)) },
                    singleLine = true,
                    isError = error != null,
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(
                        keyboardType = KeyboardType.Password,
                        autoCorrect = false,
                        capitalization = KeyboardCapitalization.None
                    ),
                    modifier = Modifier.fillMaxWidth()
                )
                // Only ask for confirmation when a password is actually set. This keeps
                // password-less backups deterministic even if a keyboard/password manager
                // touched the confirmation field earlier.
                if (password.isNotEmpty()) {
                    OutlinedTextField(
                        value = confirm,
                        onValueChange = { confirm = it; error = null },
                        label = { Text(stringResource(R.string.backup_confirm_password)) },
                        singleLine = true,
                        isError = error != null,
                        visualTransformation = PasswordVisualTransformation(),
                        keyboardOptions = KeyboardOptions(
                            keyboardType = KeyboardType.Password,
                            autoCorrect = false,
                            capitalization = KeyboardCapitalization.None
                        ),
                        modifier = Modifier.fillMaxWidth()
                    )
                }
                if (error != null) {
                    Text(error!!, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                }
            }
        },
        confirmButton = {
            Button(onClick = {
                val chosenPassword = password
                if (!isBackupPasswordConfirmed(chosenPassword, confirm)) {
                    error = context.getString(R.string.backup_passwords_mismatch)
                } else {
                    onConfirm(chosenPassword.takeIf { it.isNotEmpty() })
                }
            }) { Text(stringResource(R.string.choose_file)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } }
    )
}

@Composable
private fun RestoreDialog(
    onDismiss: () -> Unit,
    onConfirm: (String?, Boolean) -> Unit
) {
    var password by remember { mutableStateOf("") }
    var merge by remember { mutableStateOf(false) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.restore_dialog_title), fontWeight = FontWeight.Bold) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = stringResource(R.string.restore_dialog_desc),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                OutlinedTextField(
                    value = password,
                    onValueChange = { password = it },
                    label = { Text(stringResource(R.string.restore_password_label)) },
                    singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(
                        keyboardType = KeyboardType.Password,
                        autoCorrect = false,
                        capitalization = KeyboardCapitalization.None
                    ),
                    modifier = Modifier.fillMaxWidth()
                )
                Text(
                    text = stringResource(R.string.restore_mode),
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.primary
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(
                        selected = !merge,
                        onClick = { merge = false },
                        label = { Text(stringResource(R.string.replace_all)) }
                    )
                    FilterChip(
                        selected = merge,
                        onClick = { merge = true },
                        label = { Text(stringResource(R.string.merge)) }
                    )
                }
                Text(
                    text = stringResource(
                        if (merge) R.string.restore_merge_desc else R.string.restore_replace_desc
                    ),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        },
        confirmButton = {
            Button(onClick = { onConfirm(password.takeIf { it.isNotEmpty() }, merge) }) {
                Text(stringResource(R.string.choose_backup_file))
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } }
    )
}

private enum class LockDialogMode { SET, CHANGE, DISABLE }

@Composable
private fun LockPinDialog(
    mode: LockDialogMode,
    onDismiss: () -> Unit,
    onSubmit: (currentPin: String, newPin: String) -> Boolean
) {
    val context = LocalContext.current
    var currentPin by remember { mutableStateOf("") }
    var newPin by remember { mutableStateOf("") }
    var confirmPin by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }

    val title = when (mode) {
        LockDialogMode.SET -> R.string.lock_dialog_set_title
        LockDialogMode.CHANGE -> R.string.lock_dialog_change_title
        LockDialogMode.DISABLE -> R.string.lock_dialog_disable_title
    }
    val confirmLabel = when (mode) {
        LockDialogMode.SET -> R.string.settings_set_pin
        LockDialogMode.CHANGE -> R.string.settings_change_pin
        LockDialogMode.DISABLE -> R.string.settings_turn_off_lock
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(title), fontWeight = FontWeight.Bold) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = stringResource(
                        when (mode) {
                            LockDialogMode.SET -> R.string.lock_dialog_set_desc
                            LockDialogMode.CHANGE -> R.string.lock_dialog_change_desc
                            LockDialogMode.DISABLE -> R.string.lock_dialog_disable_desc
                        }
                    ),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                if (mode != LockDialogMode.SET) {
                    OutlinedTextField(
                        value = currentPin,
                        onValueChange = { value ->
                            currentPin = value.filter { it.isDigit() }
                                .take(com.omnipill.app.security.AppLockManager.MAX_PIN_LENGTH)
                            error = null
                        },
                        label = { Text(stringResource(R.string.lock_current_pin)) },
                        singleLine = true,
                        visualTransformation = PasswordVisualTransformation(),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                        modifier = Modifier.fillMaxWidth()
                    )
                }
                if (mode != LockDialogMode.DISABLE) {
                    OutlinedTextField(
                        value = newPin,
                        onValueChange = { value ->
                            newPin = value.filter { it.isDigit() }
                                .take(com.omnipill.app.security.AppLockManager.MAX_PIN_LENGTH)
                            error = null
                        },
                        label = { Text(stringResource(R.string.lock_new_pin)) },
                        singleLine = true,
                        visualTransformation = PasswordVisualTransformation(),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = confirmPin,
                        onValueChange = { value ->
                            confirmPin = value.filter { it.isDigit() }
                                .take(com.omnipill.app.security.AppLockManager.MAX_PIN_LENGTH)
                            error = null
                        },
                        label = { Text(stringResource(R.string.lock_confirm_pin)) },
                        singleLine = true,
                        visualTransformation = PasswordVisualTransformation(),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                        modifier = Modifier.fillMaxWidth()
                    )
                }
                if (error != null) {
                    Text(
                        text = error!!,
                        color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.bodySmall
                    )
                }
            }
        },
        confirmButton = {
            Button(onClick = {
                val manager = com.omnipill.app.security.AppLockManager
                if (mode != LockDialogMode.DISABLE) {
                    if (!manager.isValidPin(newPin)) {
                        error = context.getString(R.string.lock_error_length)
                        return@Button
                    }
                    if (newPin != confirmPin) {
                        error = context.getString(R.string.lock_error_pin_mismatch)
                        return@Button
                    }
                }
                if (!onSubmit(currentPin, newPin)) {
                    error = context.getString(R.string.lock_error_incorrect)
                }
            }) { Text(stringResource(confirmLabel)) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) }
        }
    )
}

@Composable
private fun LanguageDialog(
    selected: String,
    onDismiss: () -> Unit,
    onSelect: (String) -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.language_dialog_title), fontWeight = FontWeight.Bold) },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                AppLocale.SUPPORTED.forEach { tag ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .selectable(
                                selected = tag == selected,
                                role = Role.RadioButton,
                                onClick = { onSelect(tag) }
                            )
                            .padding(vertical = 8.dp),
                        verticalAlignment = androidx.compose.ui.Alignment.CenterVertically
                    ) {
                        RadioButton(selected = tag == selected, onClick = null)
                        Spacer(Modifier.padding(start = 10.dp))
                        Text(languageLabel(tag), style = MaterialTheme.typography.bodyLarge)
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) }
        }
    )
}

@Composable
private fun ThemeDialog(
    selected: String,
    dynamicEnabled: Boolean,
    onDismiss: () -> Unit,
    onSelectMode: (String) -> Unit,
    onToggleDynamic: (Boolean) -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.theme_dialog_title), fontWeight = FontWeight.Bold) },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                AppTheme.MODES.forEach { mode ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .selectable(
                                selected = mode == selected,
                                role = Role.RadioButton,
                                onClick = { onSelectMode(mode) }
                            )
                            .padding(vertical = 8.dp),
                        verticalAlignment = androidx.compose.ui.Alignment.CenterVertically
                    ) {
                        RadioButton(selected = mode == selected, onClick = null)
                        Spacer(Modifier.padding(start = 10.dp))
                        Text(themeLabel(mode), style = MaterialTheme.typography.bodyLarge)
                    }
                }
                Spacer(Modifier.height(8.dp))
                Row(
                    modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp),
                    verticalAlignment = androidx.compose.ui.Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = stringResource(R.string.theme_dynamic_title),
                            style = MaterialTheme.typography.bodyLarge,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                                stringResource(R.string.theme_dynamic_subtitle)
                            } else {
                                stringResource(R.string.theme_dynamic_unavailable)
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Switch(
                        checked = dynamicEnabled && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S,
                        onCheckedChange = onToggleDynamic,
                        enabled = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
                    )
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) }
        }
    )
}

@Composable
private fun themeLabel(mode: String): String = stringResource(
    when (mode) {
        AppTheme.LIGHT -> R.string.theme_light
        AppTheme.DARK -> R.string.theme_dark
        else -> R.string.theme_system
    }
)

@Composable
private fun languageLabel(tag: String): String = stringResource(
    when (tag) {
        AppLocale.ENGLISH -> R.string.language_english
        AppLocale.SPANISH -> R.string.language_spanish
        AppLocale.FRENCH -> R.string.language_french
        AppLocale.GERMAN -> R.string.language_german
        AppLocale.PORTUGUESE -> R.string.language_portuguese
        AppLocale.ITALIAN -> R.string.language_italian
        AppLocale.HINDI -> R.string.language_hindi
        else -> R.string.language_system
    }
)
