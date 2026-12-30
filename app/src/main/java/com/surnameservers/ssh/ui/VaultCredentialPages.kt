package com.surnameservers.ssh.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.Switch
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.activity.compose.LocalActivity
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.LifecycleOwner
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.surnameservers.ssh.MainActivity
import com.surnameservers.ssh.security.Fido2CredentialReferenceCodec
import com.surnameservers.ssh.security.YubiKeyTransport
import com.surnameservers.ssh.security.SshKeyVault
import com.surnameservers.ssh.data.ConnectionsDatabase
import com.surnameservers.ssh.data.ConnectionsRepository
import com.surnameservers.ssh.data.HostIdentityAssignmentLock
import com.surnameservers.ssh.data.IdentityAssignmentDeletionCoordinator
import com.surnameservers.ssh.security.VaultCredentialKind
import com.surnameservers.ssh.security.VaultCredentialStore
import com.surnameservers.ssh.security.TAILSCALE_SSH_CREDENTIAL_ID
import com.surnameservers.ssh.security.VaultKeyManager
import com.surnameservers.ssh.security.VaultPassphraseKdf
import com.surnameservers.ssh.security.VaultSessionRegistry
import kotlinx.coroutines.CancellationException
import androidx.compose.runtime.rememberCoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
fun VaultPasswordsPage(profileId: String, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val store = remember(context, profileId) { VaultCredentialStore(context, profileId) }
    val connectionsRepository = remember(context) { ConnectionsRepository(ConnectionsDatabase(context)) }
    var label by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var records by remember { mutableStateOf(emptyList<com.surnameservers.ssh.security.VaultCredentialSummary>()) }
    var pendingDelete by remember { mutableStateOf<com.surnameservers.ssh.security.VaultCredentialSummary?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var notice by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    var savedPasswordsExpanded by remember { mutableStateOf(false) }

    androidx.compose.runtime.SideEffect {
        VaultFormNavigationState.update(label.isNotBlank() || password.isNotEmpty())
    }
    androidx.compose.runtime.DisposableEffect(Unit) {
        onDispose { VaultFormNavigationState.clear() }
    }

    fun reload() {
        scope.launch {
            try {
                records = withContext(Dispatchers.IO) { store.listPasswords() }
            } catch (failure: Exception) {
                if (failure is CancellationException) throw failure
                error = failure.message ?: "Could not load password credentials."
            }
        }
    }

    androidx.compose.runtime.LaunchedEffect(store) { reload() }

    LazyColumn(
        modifier,
        contentPadding = PaddingValues(start = 20.dp, top = 20.dp, end = 20.dp, bottom = 112.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item { VaultSessionTimer(profileId) }
        item {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("Passwords & credentials", style = MaterialTheme.typography.headlineSmall)
                Text(
                    "Passwords are encrypted with the vault master key. They are never shown again after saving, copied to the clipboard, or stored in host records.",
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        item {
            Card {
                Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("Add password", style = MaterialTheme.typography.titleMedium)
                    OutlinedTextField(
                        value = label,
                        onValueChange = { label = it.take(64) },
                        label = { Text("Credential name") },
                        singleLine = true,
                        enabled = !busy,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    OutlinedTextField(
                        value = password,
                        onValueChange = { password = it.take(4096) },
                        label = { Text("Password") },
                        visualTransformation = PasswordVisualTransformation(),
                        singleLine = true,
                        enabled = !busy,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Button(
                        enabled = !busy && label.isNotBlank() && password.isNotEmpty(),
                        onClick = {
                            busy = true
                            error = null
                            val secret = password.toCharArray()
                            password = ""
                            scope.launch {
                                try {
                                    val saved = withContext(Dispatchers.IO) {
                                        store.addPassword(label, secret)
                                    }
                                    label = ""
                                    records = withContext(Dispatchers.IO) { store.listPasswords() }
                                    notice = "Saved encrypted password credential: ${saved.label}."
                                } catch (failure: Exception) {
                                    if (failure is CancellationException) throw failure
                                    error = failure.message ?: "Could not save the password."
                                } finally {
                                    secret.fill('\u0000')
                                    busy = false
                                }
                            }
                        },
                        modifier = Modifier.fillMaxWidth(),
                    ) { Text(if (busy) "Saving…" else "Save password") }
                }
            }
        }
        if (error != null) item { Text(error!!, color = MaterialTheme.colorScheme.error) }
        if (notice != null) item { Text(notice!!, color = MaterialTheme.colorScheme.primary) }
        item {
            Card(onClick = { savedPasswordsExpanded = !savedPasswordsExpanded }) {
                Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Text("Saved passwords", style = MaterialTheme.typography.titleLarge)
                        Text(if (savedPasswordsExpanded) "Collapse" else "Expand", color = MaterialTheme.colorScheme.primary)
                    }
                    if (savedPasswordsExpanded) {
                        if (records.isEmpty()) {
                            Text("No password credentials saved.", color = MaterialTheme.colorScheme.onSurfaceVariant)
                        } else records.forEach { record ->
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                Column(Modifier.weight(1f)) {
                                    Text(record.label, style = MaterialTheme.typography.titleMedium)
                                    Text("Encrypted password · ${record.kind.label}", style = MaterialTheme.typography.bodySmall)
                                }
                                TextButton(enabled = !busy, onClick = { pendingDelete = record }) { Text("Delete") }
                            }
                        }
                    }
                }
            }
        }
    }

    pendingDelete?.let { record ->
        AlertDialog(
            onDismissRequest = { pendingDelete = null },
            title = { Text("Delete password?") },
            text = { Text("Delete ${record.label}? Any identities using this password will also be deleted, and their saved hosts will be unassigned. The host configurations themselves remain saved.") },
            confirmButton = {
                TextButton(onClick = {
                    pendingDelete = null
                    busy = true
                    scope.launch {
                        try {
                            val removedIdentityIds = withContext(Dispatchers.IO) {
                                synchronized(HostIdentityAssignmentLock.monitor) {
                                    val identityIds = store.listIdentities().filter {
                                        it.credentialKind == VaultCredentialKind.PASSWORD && it.credentialId == record.id
                                    }.map { it.id }
                                    IdentityAssignmentDeletionCoordinator.execute(
                                        repository = connectionsRepository,
                                        identityIds = identityIds,
                                        profileId = profileId,
                                        existingIdentityIds = {
                                            store.listIdentities().mapTo(mutableSetOf()) { it.id }
                                        },
                                        deleteFromVault = { store.deletePasswordAndIdentities(record.id) },
                                    )
                                }
                            }
                            records = withContext(Dispatchers.IO) { store.listPasswords() }
                            notice = if (removedIdentityIds.isEmpty()) "Deleted ${record.label}." else
                                "Deleted ${record.label} and ${removedIdentityIds.size} assigned identity/identities. Affected hosts remain saved without an identity."
                        } catch (failure: Exception) {
                            if (failure is CancellationException) throw failure
                            error = failure.message ?: "Could not delete password."
                        } finally {
                            busy = false
                        }
                    }
                }) { Text("Delete") }
            },
            dismissButton = { TextButton(onClick = { pendingDelete = null }) { Text("Cancel") } },
        )
    }
}

private data class IdentityCredentialOption(
    val id: String,
    val label: String,
    val kind: VaultCredentialKind,
)

@Composable
fun VaultIdentitiesPage(profileId: String, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val activity = LocalActivity.current
    val clipboard = LocalClipboardManager.current
    val yubiController = (activity as? MainActivity)?.yubiKeyFido2Controller
    val scope = rememberCoroutineScope()
    val store = remember(context, profileId) { VaultCredentialStore(context, profileId) }
    val keyVault = remember(context, profileId) { SshKeyVault(context, profileId) }
    val connectionsRepository = remember(context) { ConnectionsRepository(ConnectionsDatabase(context)) }
    var name by remember { mutableStateOf("") }
    var options by remember { mutableStateOf(emptyList<IdentityCredentialOption>()) }
    var identities by remember { mutableStateOf(emptyList<com.surnameservers.ssh.security.VaultIdentitySummary>()) }
    var externalRecords by remember { mutableStateOf(emptyList<com.surnameservers.ssh.security.VaultCredentialSummary>()) }
    var pendingExternalDelete by remember { mutableStateOf<com.surnameservers.ssh.security.VaultCredentialSummary?>(null) }
    var selectedId by remember { mutableStateOf<String?>(null) }
    var menuExpanded by remember { mutableStateOf(false) }
    var externalLabel by remember { mutableStateOf("") }
    var externalReference by remember { mutableStateOf("") }
    var externalKind by remember { mutableStateOf(VaultCredentialKind.PIV_REFERENCE) }
    var externalMenu by remember { mutableStateOf(false) }
    var yubiLabel by remember { mutableStateOf("") }
    var yubiTransport by remember { mutableStateOf(YubiKeyTransport.USB) }
    var yubiTransportMenu by remember { mutableStateOf(false) }
    var requireYubiPin by remember { mutableStateOf(false) }
    var yubiPin by remember { mutableStateOf("") }
    var enrolledPublicKey by remember { mutableStateOf<String?>(null) }
    var pendingDelete by remember { mutableStateOf<com.surnameservers.ssh.security.VaultIdentitySummary?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var notice by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    var savedIdentitiesExpanded by remember { mutableStateOf(false) }

    androidx.compose.runtime.SideEffect {
        VaultFormNavigationState.update(
            name.isNotBlank() ||
                (selectedId != null && selectedId != options.firstOrNull()?.id) ||
                externalLabel.isNotBlank() ||
                externalReference.isNotBlank() ||
                yubiLabel.isNotBlank() || yubiPin.isNotEmpty(),
        )
    }
    androidx.compose.runtime.DisposableEffect(Unit) {
        onDispose { VaultFormNavigationState.clear() }
    }
    androidx.compose.runtime.DisposableEffect(activity) {
        val lifecycleOwner = activity as? LifecycleOwner
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_STOP) yubiPin = ""
        }
        lifecycleOwner?.lifecycle?.addObserver(observer)
        onDispose { lifecycleOwner?.lifecycle?.removeObserver(observer) }
    }

    fun reload() {
        scope.launch {
            try {
                val loaded = withContext(Dispatchers.IO) {
                    buildList {
                        keyVault.listKeys().forEach { add(IdentityCredentialOption(it.id, "${it.label} · ${it.algorithm.title}", VaultCredentialKind.SSH_KEY)) }
                        store.listPasswords().forEach { add(IdentityCredentialOption(it.id, "${it.label} · password", VaultCredentialKind.PASSWORD)) }
                        store.listExternalReferences().forEach { add(IdentityCredentialOption(it.id, "${it.label} · ${it.kind.label}", it.kind)) }
                        add(IdentityCredentialOption(TAILSCALE_SSH_CREDENTIAL_ID, "Tailscale SSH · username only", VaultCredentialKind.TAILSCALE_SSH))
                    }
                }
                options = loaded
                identities = withContext(Dispatchers.IO) { store.listIdentities() }
                externalRecords = withContext(Dispatchers.IO) { store.listExternalReferences() }
                if (selectedId !in loaded.map { it.id }) {
                    selectedId = loaded.firstOrNull { it.kind != VaultCredentialKind.TAILSCALE_SSH }?.id
                }
            } catch (failure: Exception) {
                if (failure is CancellationException) throw failure
                error = failure.message ?: "Could not load identities."
            }
        }
    }

    androidx.compose.runtime.LaunchedEffect(store, keyVault) { reload() }
    val selected = options.firstOrNull { it.id == selectedId }

    LazyColumn(
        modifier,
        contentPadding = PaddingValues(start = 20.dp, top = 20.dp, end = 20.dp, bottom = 112.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item { VaultSessionTimer(profileId) }
        item {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("Identities", style = MaterialTheme.typography.headlineSmall)
                Text(
                    "An identity selects exactly one authentication method. Choose Tailscale SSH for a username-only login authenticated by your active tailnet; no static SSH password or key is stored. Use password, SSH key, or YubiKey identities for other server types.",
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        item {
            Card {
                Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("Create identity", style = MaterialTheme.typography.titleMedium)
                    OutlinedTextField(
                        value = name,
                        onValueChange = { name = it.take(64) },
                        label = { Text("Identity name") },
                        singleLine = true,
                        enabled = !busy,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    TextButton(onClick = { menuExpanded = true }, enabled = !busy) {
                        Text(selected?.label ?: "Select authentication method")
                    }
                    if (selected?.kind == VaultCredentialKind.TAILSCALE_SSH) {
                        Text(
                            "Use only with a Tailscale SSH server reached over your active tailnet. The host username is used; no password is saved. The app applies Tailscale's documented +password client-compatibility form automatically.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    DropdownMenu(expanded = menuExpanded, onDismissRequest = { menuExpanded = false }) {
                        options.forEach { option ->
                            DropdownMenuItem(
                                text = { Text(option.label) },
                                onClick = { selectedId = option.id; menuExpanded = false },
                            )
                        }
                    }
                    Button(
                        enabled = !busy && name.isNotBlank() && selected != null,
                        onClick = {
                            val option = selected ?: return@Button
                            busy = true
                            scope.launch {
                                try {
                                    withContext(Dispatchers.IO) {
                                        store.createIdentity(name, option.id, option.kind, keyVault)
                                    }
                                    name = ""
                                    notice = "Identity created."
                                    reload()
                                } catch (failure: Exception) {
                                    if (failure is CancellationException) throw failure
                                    error = failure.message ?: "Could not create identity."
                                } finally {
                                    busy = false
                                }
                            }
                        },
                        modifier = Modifier.fillMaxWidth(),
                    ) { Text("Create identity") }
                }
            }
        }
        item {
            Card(onClick = { savedIdentitiesExpanded = !savedIdentitiesExpanded }) {
                Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Text("Saved identities", style = MaterialTheme.typography.titleLarge)
                        Text(if (savedIdentitiesExpanded) "Collapse" else "Expand", color = MaterialTheme.colorScheme.primary)
                    }
                    if (savedIdentitiesExpanded) {
                        if (identities.isEmpty()) {
                            Text("No identities saved.", color = MaterialTheme.colorScheme.onSurfaceVariant)
                        } else identities.forEach { identity ->
                            val credentialLabel = options.firstOrNull { it.id == identity.credentialId }?.label
                                ?: "Unavailable credential reference"
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                Column(Modifier.weight(1f)) {
                                    Text(identity.label, style = MaterialTheme.typography.titleMedium)
                                    Text(credentialLabel, style = MaterialTheme.typography.bodySmall)
                                }
                                TextButton(enabled = !busy, onClick = { pendingDelete = identity }) { Text("Delete") }
                            }
                        }
                    }
                }
            }
        }
        item {
            Card {
                Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("Enroll YubiKey FIDO2", style = MaterialTheme.typography.titleMedium)
                    Text(
                        "Creates a non-exportable OpenSSH security-key credential on the YubiKey. USB works with supported YubiKeys; NFC is attempted only when selected and supported by both the key and phone. The app stores the credential handle and public key inside the encrypted vault.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    OutlinedTextField(
                        value = yubiLabel,
                        onValueChange = { value -> yubiLabel = value.filterNot { Character.isISOControl(it) }.take(64) },
                        label = { Text("YubiKey credential label") },
                        singleLine = true,
                        enabled = !busy,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    TextButton(onClick = { yubiTransportMenu = true }, enabled = !busy) {
                        Text("Connection: ${yubiTransport.displayName}")
                    }
                    DropdownMenu(
                        expanded = yubiTransportMenu,
                        onDismissRequest = { yubiTransportMenu = false },
                    ) {
                        YubiKeyTransport.values().forEach { transport ->
                            DropdownMenuItem(
                                text = { Text(transport.displayName) },
                                onClick = { yubiTransport = transport; yubiTransportMenu = false },
                            )
                        }
                    }
                    Text(
                        if (yubiTransport == YubiKeyTransport.NFC) {
                            "When prompted, hold the YubiKey against the phone's NFC antenna."
                        } else {
                            "Connect a supported YubiKey over USB-C or USB OTG when prompted."
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Row(
                        Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text("Require PIN for each signature")
                            Text(
                                "Enforces FIDO2 user verification. Configure a FIDO2 PIN with a YubiKey manager first; SSH App never changes your hardware PIN.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Switch(
                            checked = requireYubiPin,
                            onCheckedChange = { enabled ->
                                requireYubiPin = enabled
                                if (!enabled) yubiPin = ""
                            },
                            enabled = !busy,
                        )
                    }
                    if (requireYubiPin) {
                        OutlinedTextField(
                            value = yubiPin,
                            onValueChange = { yubiPin = it.take(63) },
                            label = { Text("YubiKey FIDO2 PIN") },
                            visualTransformation = PasswordVisualTransformation(),
                            singleLine = true,
                            enabled = !busy,
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                    Button(
                        enabled = !busy && yubiLabel.isNotBlank() && yubiController != null &&
                            activity != null && (!requireYubiPin || yubiPin.isNotEmpty()),
                        onClick = {
                            val controller = yubiController ?: return@Button
                            val foregroundActivity = activity ?: return@Button
                            val label = yubiLabel.trim().ifBlank { "YubiKey SSH" }
                            val pinRequired = requireYubiPin
                            busy = true
                            error = null
                            scope.launch {
                                val pin = if (pinRequired) yubiPin.toCharArray() else null
                                yubiPin = ""
                                val publicKeyLine = java.util.concurrent.atomic.AtomicReference<String?>()
                                val credentialSaved = java.util.concurrent.atomic.AtomicBoolean(false)
                                try {
                                    val credential = controller.enroll(
                                        foregroundActivity,
                                        yubiTransport,
                                        label,
                                        requireYubiPin,
                                        pin,
                                    ) { created ->
                                        val encodedReference = Fido2CredentialReferenceCodec.encode(created)
                                        store.addExternalReference(
                                            label,
                                            VaultCredentialKind.FIDO2_REFERENCE,
                                            encodedReference,
                                        )
                                        publicKeyLine.set(created.authorizedKeysLine(label))
                                        credentialSaved.set(true)
                                    }
                                    enrolledPublicKey = publicKeyLine.get() ?: credential.authorizedKeysLine(label)
                                    credential.clearCredentialHandle()
                                    yubiLabel = ""
                                    notice = "YubiKey credential enrolled and saved in the encrypted vault. Assign it to an identity and select cbssh or SSHJ when connecting; real-device USB/NFC acceptance is still pending."
                                    reload()
                                } catch (failure: CancellationException) {
                                    if (credentialSaved.get()) {
                                        notice = "YubiKey credential was saved. Use Copy public key in the external references list."
                                    } else {
                                        error = "Enrollment was cancelled. If you touched the YubiKey just before cancellation, check its FIDO2 credentials with a YubiKey manager before retrying."
                                    }
                                    throw failure
                                } catch (failure: Exception) {
                                    error = failure.message ?: "Could not enroll the YubiKey credential."
                                } finally {
                                    pin?.fill('\u0000')
                                    busy = false
                                }
                            }
                        },
                        modifier = Modifier.fillMaxWidth(),
                    ) { Text(if (busy) "Waiting for YubiKey…" else "Enroll YubiKey") }
                    enrolledPublicKey?.let { publicKey ->
                        Text("OpenSSH public key", style = MaterialTheme.typography.titleSmall)
                        OutlinedTextField(
                            value = publicKey,
                            onValueChange = {},
                            readOnly = true,
                            modifier = Modifier.fillMaxWidth(),
                        )
                        OutlinedButton(
                            onClick = { clipboard.setText(AnnotatedString(publicKey)) },
                            modifier = Modifier.fillMaxWidth(),
                        ) { Text("Copy public key") }
                    }
                }
            }
        }
        item {
            Card {
                Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("External authenticator reference", style = MaterialTheme.typography.titleMedium)
                    Text(
                        "Manual PIV references are metadata only and cannot authenticate SSH sessions. PIV is a separate capability with its own integration acceptance gate; FIDO2 enrollment above is wired to cbssh and SSHJ.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    TextButton(onClick = { externalMenu = true }) { Text(externalKind.label) }
                    DropdownMenu(expanded = externalMenu, onDismissRequest = { externalMenu = false }) {
                        listOf(VaultCredentialKind.PIV_REFERENCE).forEach { kind ->
                            DropdownMenuItem(text = { Text(kind.label) }, onClick = { externalKind = kind; externalMenu = false })
                        }
                    }
                    OutlinedTextField(
                        value = externalLabel,
                        onValueChange = { externalLabel = it.take(64) },
                        label = { Text("Authenticator label") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    OutlinedTextField(
                        value = externalReference,
                        onValueChange = { externalReference = it.take(1024) },
                        label = { Text("Local reference / slot identifier") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    OutlinedButton(
                        enabled = !busy && externalLabel.isNotBlank() && externalReference.isNotBlank(),
                        onClick = {
                            busy = true
                            scope.launch {
                                try {
                                    withContext(Dispatchers.IO) {
                                        store.addExternalReference(externalLabel, externalKind, externalReference)
                                    }
                                    externalLabel = ""
                                    externalReference = ""
                                    notice = "External authenticator reference saved."
                                    reload()
                                } catch (failure: Exception) {
                                    if (failure is CancellationException) throw failure
                                    error = failure.message ?: "Could not save authenticator reference."
                                } finally {
                                    busy = false
                                }
                            }
                        },
                        modifier = Modifier.fillMaxWidth(),
                    ) { Text("Save reference") }
                }
            }
        }
        if (error != null) item { Text(error!!, color = MaterialTheme.colorScheme.error) }
        if (notice != null) item { Text(notice!!, color = MaterialTheme.colorScheme.primary) }
        item { Text("External authenticator references", style = MaterialTheme.typography.titleLarge) }
        if (externalRecords.isEmpty()) item {
            Text("No FIDO2 or PIV references saved.", color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        items(externalRecords, key = { "external-${it.id}" }) { record ->
            Card {
                Row(Modifier.fillMaxWidth().padding(14.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                    Column(Modifier.weight(1f)) {
                        Text(record.label, style = MaterialTheme.typography.titleMedium)
                        Text(record.kind.label, style = MaterialTheme.typography.bodySmall)
                        if (record.kind == VaultCredentialKind.FIDO2_REFERENCE) {
                            TextButton(
                                enabled = !busy,
                                onClick = {
                                    busy = true
                                    scope.launch {
                                        var credential: com.surnameservers.ssh.security.Fido2CredentialReference? = null
                                        try {
                                            val loadedCredential = withContext(Dispatchers.IO) {
                                                store.loadFido2Credential(record.id)
                                            }
                                            credential = loadedCredential
                                            clipboard.setText(AnnotatedString(loadedCredential.authorizedKeysLine(record.label)))
                                            notice = "OpenSSH public key copied."
                                        } catch (failure: Exception) {
                                            if (failure is CancellationException) throw failure
                                            error = failure.message ?: "This reference does not contain an enrolled FIDO2 public key."
                                        } finally {
                                            credential?.clearCredentialHandle()
                                            busy = false
                                        }
                                    }
                                },
                            ) { Text("Copy public key") }
                        }
                    }
                    TextButton(enabled = !busy, onClick = { pendingExternalDelete = record }) { Text("Delete") }
                }
            }
        }
    }

    pendingExternalDelete?.let { record ->
        AlertDialog(
            onDismissRequest = { pendingExternalDelete = null },
            title = { Text("Delete authenticator reference?") },
            text = { Text("Delete ${record.label}? Any identity assigned to this reference must be removed first. The hardware authenticator itself is not changed.") },
            confirmButton = {
                TextButton(onClick = {
                    pendingExternalDelete = null
                    busy = true
                    scope.launch {
                        try {
                            withContext(Dispatchers.IO) { store.deleteExternalReference(record.id) }
                            externalRecords = withContext(Dispatchers.IO) { store.listExternalReferences() }
                            options = options.filterNot { it.id == record.id }
                            notice = "Authenticator reference deleted."
                        } catch (failure: Exception) {
                            if (failure is CancellationException) throw failure
                            error = failure.message ?: "Could not delete authenticator reference."
                        } finally {
                            busy = false
                        }
                    }
                }) { Text("Delete") }
            },
            dismissButton = { TextButton(onClick = { pendingExternalDelete = null }) { Text("Cancel") } },
        )
    }

    pendingDelete?.let { identity ->
        AlertDialog(
            onDismissRequest = { pendingDelete = null },
            title = { Text("Delete identity?") },
            text = { Text("Delete ${identity.label}? Any saved hosts using this identity will remain, but their identity assignment will be cleared. The underlying credential will remain in the vault.") },
            confirmButton = {
                TextButton(onClick = {
                    pendingDelete = null
                    busy = true
                    scope.launch {
                        try {
                            withContext(Dispatchers.IO) {
                                synchronized(HostIdentityAssignmentLock.monitor) {
                                    IdentityAssignmentDeletionCoordinator.execute(
                                        repository = connectionsRepository,
                                        identityIds = listOf(identity.id),
                                        profileId = profileId,
                                        existingIdentityIds = {
                                            store.listIdentities().mapTo(mutableSetOf()) { it.id }
                                        },
                                        deleteFromVault = { store.deleteIdentity(identity.id) },
                                    )
                                }
                            }
                            identities = withContext(Dispatchers.IO) { store.listIdentities() }
                            notice = "Identity deleted."
                        } catch (failure: Exception) {
                            if (failure is CancellationException) throw failure
                            error = failure.message ?: "Could not delete identity."
                        } finally {
                            busy = false
                        }
                    }
                }) { Text("Delete") }
            },
            dismissButton = { TextButton(onClick = { pendingDelete = null }) { Text("Cancel") } },
        )
    }
}

@Composable
fun VaultAccessPage(profileId: String, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val manager = remember(context, profileId) { VaultKeyManager(context, profileId) }
    val session = remember(profileId) { VaultSessionRegistry.forProfile(profileId) }
    val protectionMode = manager.protectionMode
    var locked by remember { mutableStateOf(!session.isUnlocked()) }
    var currentPassphrase by remember { mutableStateOf("") }
    var newPassphrase by remember { mutableStateOf("") }
    var confirmPassphrase by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var notice by remember { mutableStateOf<String?>(null) }

    androidx.compose.runtime.SideEffect {
        VaultFormNavigationState.update(
            currentPassphrase.isNotEmpty() || newPassphrase.isNotEmpty() || confirmPassphrase.isNotEmpty(),
        )
    }
    androidx.compose.runtime.DisposableEffect(Unit) {
        onDispose { VaultFormNavigationState.clear() }
    }
    androidx.compose.runtime.LaunchedEffect(session) {
        while (true) {
            val next = !session.isUnlocked()
            if (locked != next) locked = next
            kotlinx.coroutines.delay(500)
        }
    }

    LazyColumn(
        modifier,
        contentPadding = PaddingValues(start = 20.dp, top = 20.dp, end = 20.dp, bottom = 112.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item { VaultSessionTimer(profileId) }
        item { Text("Security & access", style = MaterialTheme.typography.headlineSmall) }
        item {
            Text(
                "One vault per app profile. The master key remains in memory for up to 10 minutes while the app stays in the foreground. Screen lock, app backgrounding, manual lock, and process death clear the session immediately.",
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        item { Text("Protection: ${protectionMode?.title ?: "Not configured"}") }
        item {
            Text(
                "Device key: ${if (protectionMode?.requiresDeviceAuthentication == true) manager.deviceKeySecurityLevel.label else "Not used in passphrase-only mode"}",
            )
        }
        item { Text("Session: ${if (locked) "Locked" else "Unlocked"}") }
        if (protectionMode?.requiresPassphrase == true) {
            item {
                Card {
                    Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text("Change vault passphrase", style = MaterialTheme.typography.titleMedium)
                        Text(
                            "New phrases must contain at least 20 characters. Existing phrases remain usable for authentication so you can upgrade them safely.",
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            style = MaterialTheme.typography.bodySmall,
                        )
                        OutlinedTextField(
                            value = currentPassphrase,
                            onValueChange = { currentPassphrase = it.take(VaultPassphraseKdf.MAX_PASSPHRASE_CHARACTERS) },
                            label = { Text("Current passphrase") },
                            visualTransformation = PasswordVisualTransformation(),
                            singleLine = true,
                            enabled = !busy && !locked,
                            modifier = Modifier.fillMaxWidth(),
                        )
                        OutlinedTextField(
                            value = newPassphrase,
                            onValueChange = { newPassphrase = it.take(VaultPassphraseKdf.MAX_PASSPHRASE_CHARACTERS) },
                            label = { Text("New passphrase (20 characters minimum)") },
                            visualTransformation = PasswordVisualTransformation(),
                            singleLine = true,
                            enabled = !busy && !locked,
                            modifier = Modifier.fillMaxWidth(),
                        )
                        OutlinedTextField(
                            value = confirmPassphrase,
                            onValueChange = { confirmPassphrase = it.take(VaultPassphraseKdf.MAX_PASSPHRASE_CHARACTERS) },
                            label = { Text("Confirm new passphrase") },
                            visualTransformation = PasswordVisualTransformation(),
                            singleLine = true,
                            enabled = !busy && !locked,
                            modifier = Modifier.fillMaxWidth(),
                        )
                        error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                        notice?.let { Text(it, color = MaterialTheme.colorScheme.primary) }
                        Button(
                            enabled = !busy && !locked && currentPassphrase.isNotEmpty() &&
                                VaultPassphraseKdf.characterCount(newPassphrase) >= VaultPassphraseKdf.MIN_PASSPHRASE_CHARACTERS &&
                                newPassphrase == confirmPassphrase,
                            onClick = {
                                busy = true
                                error = null
                                notice = null
                                val current = currentPassphrase.toCharArray()
                                val next = newPassphrase.toCharArray()
                                scope.launch {
                                    try {
                                        withContext(Dispatchers.IO) {
                                            manager.changePassphrase(current, next)
                                        }
                                        notice = "Vault passphrase updated."
                                    } catch (failure: Exception) {
                                        if (failure is CancellationException) throw failure
                                        error = failure.message ?: "Could not update the vault passphrase."
                                    } finally {
                                        current.fill('\u0000')
                                        next.fill('\u0000')
                                        currentPassphrase = ""
                                        newPassphrase = ""
                                        confirmPassphrase = ""
                                        busy = false
                                    }
                                }
                            },
                            modifier = Modifier.fillMaxWidth(),
                        ) { Text(if (busy) "Updating…" else "Change passphrase") }
                    }
                }
            }
        } else {
            item {
                Text(
                    "This vault uses device-only protection and has no separate vault passphrase.",
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        item {
            OutlinedButton(
                onClick = { manager.lock(); locked = true },
                enabled = !locked && !busy,
                modifier = Modifier.fillMaxWidth(),
            ) { Text("Lock vault now") }
        }
    }
}
