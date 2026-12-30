package com.surnameservers.ssh.ui

import android.app.Activity
import android.content.DialogInterface
import android.hardware.biometrics.BiometricManager
import android.hardware.biometrics.BiometricPrompt
import android.os.Build
import android.os.CancellationSignal
import android.view.WindowManager
import android.widget.Toast
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.Alignment
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import com.surnameservers.ssh.security.SshKeyVault
import com.surnameservers.ssh.security.VaultKeyManager
import com.surnameservers.ssh.security.VaultProtectionMode
import com.surnameservers.ssh.security.VaultSessionRegistry
import com.surnameservers.ssh.security.VaultOperationGuard
import kotlinx.coroutines.Job
import com.surnameservers.ssh.security.VaultPassphraseKdf
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
fun VaultGate(
    profileId: String,
    modifier: Modifier = Modifier,
    onUnlocked: (() -> Unit)? = null,
    content: @Composable (Modifier) -> Unit,
) {
    val context = LocalContext.current
    val activity = context as? Activity
    DisposableEffect(activity) {
        val window = activity?.window
        val wasSecure = window?.attributes?.flags?.and(WindowManager.LayoutParams.FLAG_SECURE) != 0
        window?.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        onDispose {
            if (!wasSecure) window?.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
        }
    }
    val manager = remember(context, profileId) { VaultKeyManager(context, profileId) }
    val keyVault = remember(context, profileId) { SshKeyVault(context, profileId) }
    val session = remember(profileId) { VaultSessionRegistry.forProfile(profileId) }
    val gateScope = rememberCoroutineScope()
    var renderedUnlocked by remember(session) { mutableStateOf(session.isUnlocked()) }
    var renderedUpgradeRequired by remember(session) { mutableStateOf(manager.requiresPassphraseUpgrade) }
    var unlockTransitionInProgress by remember(session) { mutableStateOf(false) }

    LaunchedEffect(session) {
        while (true) {
            delay(500)
            val sampledUnlocked = session.isUnlocked()
            // Compare against the state actually rendered by this gate, not a stale
            // poll-local value. Do not reveal the vault until legacy migration completes.
            val shouldRenderUnlocked = sampledUnlocked && !unlockTransitionInProgress
            if (shouldRenderUnlocked != renderedUnlocked) {
                renderedUnlocked = shouldRenderUnlocked
            }
        }
    }

    // Fail closed on every recomposition; the poller causes a recomposition for timer-driven locks.
    val unlocked = session.isUnlocked() && renderedUnlocked
    val upgradeRequired = renderedUpgradeRequired && unlocked
    if (manager.isConfigured && unlocked && !upgradeRequired) {
        content(modifier)
    } else {
        VaultUnlockSetupPage(
            modifier = modifier,
            manager = manager,
            keyVault = keyVault,
            upgradeRequired = upgradeRequired,
            scope = gateScope,
            onUnlockStarted = {
                unlockTransitionInProgress = true
                renderedUnlocked = false
            },
            onChanged = {
                unlockTransitionInProgress = false
                renderedUnlocked = session.isUnlocked()
                renderedUpgradeRequired = manager.requiresPassphraseUpgrade
                if (renderedUnlocked && !manager.requiresPassphraseUpgrade) onUnlocked?.invoke()
            },
        )
    }
}

@Composable
fun VaultSessionTimer(profileId: String) {
    val session = remember(profileId) { VaultSessionRegistry.forProfile(profileId) }
    var remainingMillis by remember(session) { mutableStateOf(session.remainingTimeMillis()) }
    LaunchedEffect(session) {
        while (session.isUnlocked()) {
            remainingMillis = session.remainingTimeMillis()
            if (remainingMillis <= 0L) break
            delay(1_000)
        }
        remainingMillis = session.remainingTimeMillis()
    }
    val totalSeconds = (remainingMillis / 1_000L).coerceAtLeast(0L)
    val minutes = totalSeconds / 60L
    val seconds = totalSeconds % 60L
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.End,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            "Session " + String.format(java.util.Locale.ROOT, "%02d:%02d", minutes, seconds),
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onSurface,
        )
        TextButton(onClick = { session.lock() }) { Text("Lock") }
    }
}

@Composable
private fun VaultUnlockSetupPage(
    modifier: Modifier,
    manager: VaultKeyManager,
    keyVault: SshKeyVault,
    upgradeRequired: Boolean,
    scope: CoroutineScope,
    onUnlockStarted: () -> Unit,
    onChanged: () -> Unit,
) {
    val context = LocalContext.current
    val activity = context as? Activity
    var mode by remember(manager.isConfigured) { mutableStateOf(manager.protectionMode ?: VaultProtectionMode.COMBINED) }
    var passphrase by remember { mutableStateOf("") }
    var confirmation by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    val configured = manager.isConfigured
    var currentUpgradePhrase by remember { mutableStateOf("") }
    var newUpgradePhrase by remember { mutableStateOf("") }
    var confirmUpgradePhrase by remember { mutableStateOf("") }

    LaunchedEffect(upgradeRequired) {
        if (!upgradeRequired) {
            currentUpgradePhrase = ""
            newUpgradePhrase = ""
            confirmUpgradePhrase = ""
        }
    }

    fun finishUnlock(candidate: CharArray?) {
        // Capture first, then check lifecycle. If onStop races either side of the check, the
        // captured generation is stale or the lifecycle check rejects the operation.
        val expectedSessionGeneration = manager.beginAuthentication()
        if ((activity as? LifecycleOwner)?.lifecycle?.currentState?.isAtLeast(Lifecycle.State.STARTED) != true) {
            candidate?.fill('\u0000')
            busy = false
            error = "The app is no longer in the foreground. Unlock again after returning."
            onChanged()
            return
        }
        scope.launch {
            try {
                val migrationFailures = withContext(Dispatchers.IO) {
                    if (configured) {
                        manager.unlock(candidate, expectedSessionGeneration)
                    } else {
                        manager.configure(mode, candidate, expectedSessionGeneration)
                    }
                    // A short legacy phrase must be upgraded before any other vault data is opened.
                    if (manager.requiresPassphraseUpgrade) emptyList()
                    else keyVault.migrateLegacyRecordsIfNeeded()
                }
                if (migrationFailures.isNotEmpty()) {
                    Toast.makeText(
                        context,
                        "Vault unlocked. These legacy SSH keys could not be migrated and were preserved: ${migrationFailures.joinToString()}",
                        Toast.LENGTH_LONG,
                    ).show()
                }
                passphrase = ""
                confirmation = ""
                error = null
                onChanged()
            } catch (failure: Exception) {
                manager.lockIfAuthenticationGeneration(expectedSessionGeneration)
                passphrase = ""
                confirmation = ""
                error = failure.message ?: "Could not unlock or initialize the vault."
                onChanged()
            } finally {
                candidate?.fill('\u0000')
                busy = false
            }
        }
    }

    fun requestDeviceAuthentication(onAuthenticated: () -> Unit, onFailure: () -> Unit) {
        val host = activity
        if (host == null) {
            onFailure()
            passphrase = ""
            busy = false
            error = "Device authentication is unavailable in this screen context."
            return
        }
        try {
            val builder = BiometricPrompt.Builder(host)
                .setTitle(if (configured) "Unlock SSH vault" else "Protect SSH vault")
                .setSubtitle("Authenticate with this device to protect your local credentials.")
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                builder.setAllowedAuthenticators(
                    BiometricManager.Authenticators.BIOMETRIC_STRONG or
                        BiometricManager.Authenticators.DEVICE_CREDENTIAL,
                )
            } else {
                builder.setDescription("Android 10 requires a strong biometric for this vault mode.")
                builder.setNegativeButton("Cancel", host.mainExecutor, DialogInterface.OnClickListener { _, _ ->
                    onFailure()
                    passphrase = ""
                    busy = false
                    error = "Device authentication was cancelled."
                })
            }
            val prompt = builder.build()
            prompt.authenticate(
                CancellationSignal(),
                host.mainExecutor,
                object : BiometricPrompt.AuthenticationCallback() {
                    override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                        onAuthenticated()
                    }

                    override fun onAuthenticationError(errorCode: Int, errString: CharSequence) {
                        onFailure()
                        passphrase = ""
                        busy = false
                        error = errString.toString()
                    }
                },
            )
        } catch (failure: Exception) {
            onFailure()
            passphrase = ""
            busy = false
            error = failure.message ?: "Could not start Android device authentication."
        }
    }

    Card(modifier.padding(20.dp)) {
        Column(
            Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (upgradeRequired) VaultSessionTimer(manager.profileId)
            Text(
                when {
                    !configured -> "Set up your vault"
                    upgradeRequired -> "Upgrade vault phrase"
                    else -> "Vault locked"
                },
                style = MaterialTheme.typography.headlineSmall,
            )
            Text(
                when {
                    !configured -> "One isolated vault is created for this app profile. Its master key protects SSH private keys, passwords, external-authenticator references, and identities."
                    upgradeRequired -> "Your existing phrase authenticated successfully. Update it to at least 20 characters before any vault credential or identity can be used."
                    else -> "Authenticate to unlock this profile's vault. The session lasts up to 10 minutes while the app remains in the foreground, and locks immediately when the app leaves the foreground, the device locks, or you choose Lock."
                },
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            if (!upgradeRequired) {
            if (!configured) {
                Text("Protection method", style = MaterialTheme.typography.titleMedium)
                VaultProtectionMode.entries.forEach { option ->
                    Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                        RadioButton(
                            selected = mode == option,
                            onClick = { mode = option; error = null },
                            enabled = !busy,
                        )
                        Column(Modifier.weight(1f)) {
                            Text(option.title)
                            Text(
                                when (option) {
                                    VaultProtectionMode.COMBINED -> "Recommended. Requires both device authentication and the vault passphrase."
                                    VaultProtectionMode.DEVICE -> "Device-bound and not portable to another device."
                                    VaultProtectionMode.PASSPHRASE -> "Portable protection, but depends entirely on passphrase strength."
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }

            if (mode.requiresPassphrase) {
                OutlinedTextField(
                    value = passphrase,
                    onValueChange = { passphrase = it.take(1024) },
                    label = { Text("Vault encryption phrase") },
                    visualTransformation = PasswordVisualTransformation(),
                    singleLine = true,
                    enabled = !busy,
                    modifier = Modifier.fillMaxWidth(),
                )
                if (!configured) {
                    OutlinedTextField(
                        value = confirmation,
                        onValueChange = { confirmation = it.take(1024) },
                        label = { Text("Confirm encryption phrase") },
                        visualTransformation = PasswordVisualTransformation(),
                        singleLine = true,
                        enabled = !busy,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
                Text(
                    "New vault phrases must be at least 20 characters. Existing shorter phrases are accepted only to unlock and upgrade. Argon2id derives the key; the phrase is never stored.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            if (error != null) Text(error!!, color = MaterialTheme.colorScheme.error)

            Button(
                enabled = !busy && (
                    !mode.requiresPassphrase ||
                        ((if (configured) passphrase.length >= VaultPassphraseKdf.MIN_LEGACY_PASSPHRASE_CHARACTERS else VaultPassphraseKdf.characterCount(passphrase) >= VaultPassphraseKdf.MIN_PASSPHRASE_CHARACTERS) && (configured || passphrase == confirmation))
                    ),
                onClick = {
                    busy = true
                    onUnlockStarted()
                    error = null
                    val candidate = if (mode.requiresPassphrase) passphrase.toCharArray() else null
                    if (mode.requiresDeviceAuthentication) {
                        scope.launch {
                            try {
                                if (!configured) {
                                    withContext(Dispatchers.IO) { manager.prepareDeviceAuthenticationKey() }
                                }
                                requestDeviceAuthentication(
                                    onAuthenticated = { finishUnlock(candidate) },
                                    onFailure = {
                                        candidate?.fill('\u0000')
                                        passphrase = ""
                                        onChanged()
                                    },
                                )
                            } catch (failure: Exception) {
                                candidate?.fill('\u0000')
                                passphrase = ""
                                busy = false
                                error = failure.message ?: "Could not prepare the device-protected vault key."
                                onChanged()
                            }
                        }
                    } else {
                        finishUnlock(candidate)
                    }
                },
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(
                    when {
                        busy -> "Authenticating…"
                        !configured -> "Create protected vault"
                        else -> "Unlock vault"
                    },
                )
            }
            if (configured) {
                TextButton(
                    onClick = {
                        manager.lock()
                        onChanged()
                    },
                    enabled = !busy,
                ) { Text("Keep vault locked") }
            }
            } else {
                Text("Upgrade vault passphrase", style = MaterialTheme.typography.titleMedium)
                Text(
                    "This vault was protected with a shorter legacy phrase. Choose a new phrase of at least 20 characters before continuing to the vault options.",
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                OutlinedTextField(
                    value = currentUpgradePhrase,
                    onValueChange = { currentUpgradePhrase = it.take(VaultPassphraseKdf.MAX_PASSPHRASE_CHARACTERS) },
                    label = { Text("Current vault encryption phrase") },
                    visualTransformation = PasswordVisualTransformation(),
                    singleLine = true,
                    enabled = !busy,
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = newUpgradePhrase,
                    onValueChange = { newUpgradePhrase = it.take(VaultPassphraseKdf.MAX_PASSPHRASE_CHARACTERS) },
                    label = { Text("New vault phrase (20 characters minimum)") },
                    visualTransformation = PasswordVisualTransformation(),
                    singleLine = true,
                    enabled = !busy,
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = confirmUpgradePhrase,
                    onValueChange = { confirmUpgradePhrase = it.take(VaultPassphraseKdf.MAX_PASSPHRASE_CHARACTERS) },
                    label = { Text("Confirm new vault phrase") },
                    visualTransformation = PasswordVisualTransformation(),
                    singleLine = true,
                    enabled = !busy,
                    modifier = Modifier.fillMaxWidth(),
                )
                if (error != null) {
                    Text(error ?: "", color = MaterialTheme.colorScheme.error)
                }
                Button(
                    enabled = !busy && currentUpgradePhrase.length >= VaultPassphraseKdf.MIN_LEGACY_PASSPHRASE_CHARACTERS &&
                        VaultPassphraseKdf.characterCount(newUpgradePhrase) >= VaultPassphraseKdf.MIN_PASSPHRASE_CHARACTERS &&
                        newUpgradePhrase == confirmUpgradePhrase,
                    onClick = {
                        busy = true
                        error = null
                        val oldCopy = currentUpgradePhrase.toCharArray()
                        val newCopy = newUpgradePhrase.toCharArray()
                        val operationGuard = VaultOperationGuard()
                        scope.launch {
                            val operationJob = coroutineContext[Job]
                            operationJob?.invokeOnCompletion { cause ->
                                if (cause is CancellationException) operationGuard.cancel()
                            }
                            try {
                                val migrationFailures = withContext(Dispatchers.IO) {
                                    manager.changePassphrase(
                                        oldCopy,
                                        newCopy,
                                        operationGuard,
                                        operationIsActive = { operationJob?.isActive != false },
                                    )
                                    try {
                                        keyVault.migrateLegacyRecordsIfNeeded()
                                    } catch (failure: Exception) {
                                        if (failure is CancellationException) throw failure
                                        listOf("Legacy SSH key migration will retry after the next unlock: ${failure.message ?: "unknown error"}")
                                    }
                                }
                                currentUpgradePhrase = ""
                                newUpgradePhrase = ""
                                confirmUpgradePhrase = ""
                                onChanged()
                                Toast.makeText(context, "Vault passphrase updated successfully.", Toast.LENGTH_SHORT).show()
                                if (migrationFailures.isNotEmpty()) {
                                    Toast.makeText(
                                        context,
                                        "Passphrase upgraded. Some legacy SSH keys remain preserved for migration: ${migrationFailures.joinToString()}",
                                        Toast.LENGTH_LONG,
                                    ).show()
                                }
                            } catch (failure: Exception) {
                                if (failure is CancellationException) throw failure
                                error = failure.message ?: "Could not upgrade the vault passphrase."
                            } finally {
                                oldCopy.fill('\u0000')
                                newCopy.fill('\u0000')
                                currentUpgradePhrase = ""
                                newUpgradePhrase = ""
                                confirmUpgradePhrase = ""
                                busy = false
                            }
                        }
                    },
                    modifier = Modifier.fillMaxWidth(),
                ) { Text(if (busy) "Updating…" else "Update passphrase and continue") }
                TextButton(
                    onClick = {
                        manager.lock()
                        passphrase = ""
                        onChanged()
                    },
                    enabled = !busy,
                ) { Text("Lock vault") }
            }
            Text(
                "The vault never silently falls back from hardware protection. The actual Keystore security tier is shown in Security & access.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}
