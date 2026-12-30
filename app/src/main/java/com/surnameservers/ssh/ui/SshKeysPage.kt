package com.surnameservers.ssh.ui

import android.content.Context
import android.net.Uri
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.surnameservers.ssh.data.ConnectionsDatabase
import com.surnameservers.ssh.security.SshKeyVault
import com.surnameservers.ssh.security.SshKeyType
import com.surnameservers.ssh.security.VaultCredentialKind
import com.surnameservers.ssh.security.VaultCredentialStore
import java.io.IOException
import java.nio.charset.StandardCharsets
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
fun SshKeysPage(
    modifier: Modifier = Modifier,
    pendingPrivateKeyUri: Uri? = null,
    pendingPublicKeyUri: Uri? = null,
    pendingImportLabel: String = "",
    onPickImportFiles: (String) -> Unit = {},
    onImportConsumed: () -> Unit = {},
) {
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    val scope = rememberCoroutineScope()
    val vault = remember(context) {
        SshKeyVault(context.applicationContext, ConnectionsDatabase.DEFAULT_PROFILE_ID)
    }
    val credentialStore = remember(context) {
        VaultCredentialStore(context.applicationContext, ConnectionsDatabase.DEFAULT_PROFILE_ID)
    }
    var keys by remember { mutableStateOf(emptyList<SshKeyVault.KeySummary>()) }
    var listRequest by remember { mutableStateOf(0L) }
    val vaultRevision by vault.revision.collectAsState()
    var label by rememberSaveable { mutableStateOf("Personal") }
    var keyComment by rememberSaveable { mutableStateOf("") }
    var selectedTypeId by rememberSaveable { mutableStateOf(SshKeyType.ED25519.id) }
    var showLegacyTypes by rememberSaveable { mutableStateOf(false) }
    var legacyMenuExpanded by remember { mutableStateOf(false) }
    var legacyFamily by rememberSaveable { mutableStateOf("RSA") }
    var rsaKeySizeText by rememberSaveable { mutableStateOf("3072") }
    var selectedRsaPreset by rememberSaveable { mutableStateOf<Int?>(3072) }
    // Acknowledgement is deliberately transient; process recreation requires the warning again.
    var acknowledgeLegacyRisk by remember { mutableStateOf(false) }
    val selectedType = SshKeyType.findById(selectedTypeId) ?: SshKeyType.ED25519
    LaunchedEffect(selectedTypeId) {
        // A restored selection from a newer app version safely falls back to the recommended default.
        if (SshKeyType.findById(selectedTypeId) == null) selectedTypeId = SshKeyType.ED25519.id
        // A restored legacy selection must never leave its warning hidden after process recreation.
        if (selectedType.legacy) {
            showLegacyTypes = true
            legacyFamily = when (selectedType) {
                SshKeyType.RSA_2048 -> "RSA"
                SshKeyType.ECDSA_P256, SshKeyType.ECDSA_P384, SshKeyType.ECDSA_P521 -> "ECDSA"
                else -> "DSA"
            }
        }
    }
    var pendingDelete by remember { mutableStateOf<SshKeyVault.KeySummary?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var notice by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }

    suspend fun reloadKeys() {
        val request = ++listRequest
        val loaded = withContext(Dispatchers.IO) { vault.listKeys() }
        if (request == listRequest) keys = loaded
    }

    fun refresh() {
        scope.launch {
            try {
                reloadKeys()
            } catch (failure: Exception) {
                if (failure is CancellationException) throw failure
                error = failure.message ?: "Could not load saved SSH keys."
            }
        }
    }

    LaunchedEffect(vault, pendingPrivateKeyUri, pendingPublicKeyUri) {
        val privateUri = pendingPrivateKeyUri
        val publicUri = pendingPublicKeyUri
        if (privateUri != null && publicUri != null && !busy) {
            busy = true
            error = null
            var privateBytes: ByteArray? = null
            var publicBytes: ByteArray? = null
            try {
                val imported = withContext(Dispatchers.IO) {
                    privateBytes = readSelectedFile(context, privateUri, MAX_PRIVATE_FILE_BYTES)
                    publicBytes = readSelectedFile(context, publicUri, MAX_PUBLIC_FILE_BYTES)
                    val publicLine = String(publicBytes!!, StandardCharsets.UTF_8)
                    vault.importEd25519Pkcs8(pendingImportLabel, privateBytes!!, publicLine)
                }
                reloadKeys()
                notice = "Imported ${imported.label}. The private key is encrypted in local app storage."
            } catch (failure: Exception) {
                if (failure is CancellationException) throw failure
                error = failure.message ?: "Could not import this Ed25519 key pair."
            } finally {
                privateBytes?.fill(0)
                publicBytes?.fill(0)
                onImportConsumed()
                busy = false
            }
        }
    }

    LaunchedEffect(vault, vaultRevision) { refresh() }

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 20.dp, top = 20.dp, end = 20.dp, bottom = 112.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item { VaultSessionTimer(ConnectionsDatabase.DEFAULT_PROFILE_ID) }
        item {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("SSH Keys", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
                Text(
                    "Generate recommended Ed25519 or RSA keys, choose a warned legacy algorithm when compatibility requires it, or import a matching Ed25519 key pair.",
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        item {
            Card {
                Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("Generate key", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
                    OutlinedTextField(
                        value = label,
                        onValueChange = { label = it.take(MAX_LABEL_LENGTH) },
                        label = { Text("Key name") },
                        singleLine = true,
                        enabled = !busy,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Text("Recommended key types", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        SshKeyType.recommended.forEach { type ->
                            FilterChip(
                                selected = selectedTypeId == type.id,
                                onClick = {
                                    selectedTypeId = type.id
                                    acknowledgeLegacyRisk = false
                                    showLegacyTypes = false
                                    if (type == SshKeyType.RSA_3072 && rsaKeySizeText.isBlank()) {
                                        rsaKeySizeText = "3072"
                                        selectedRsaPreset = 3072
                                    }
                                },
                                label = { Text(type.title) },
                                enabled = !busy,
                            )
                        }
                    }
                    Card {
                        Column(Modifier.fillMaxWidth().padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text("Key options", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                            when (selectedType) {
                                SshKeyType.RSA_3072 -> {
                                    Text("RSA key size (bits)", style = MaterialTheme.typography.titleSmall)
                                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                        listOf(3072, 4096, 8192).forEach { size ->
                                            FilterChip(
                                                selected = selectedRsaPreset == size,
                                                onClick = {
                                                    rsaKeySizeText = size.toString()
                                                    selectedRsaPreset = size
                                                },
                                                enabled = !busy,
                                                label = { Text(size.toString()) },
                                            )
                                        }
                                    }
                                    OutlinedTextField(
                                        value = rsaKeySizeText,
                                        onValueChange = {
                                            rsaKeySizeText = it.filter(Char::isDigit).take(5)
                                            selectedRsaPreset = null
                                        },
                                        label = { Text("Custom RSA size in bits") },
                                        supportingText = {
                                            Text("Use 3072–8192 bits in 256-bit increments. Editing this number clears the preset selection.")
                                        },
                                        singleLine = true,
                                        enabled = !busy,
                                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                        modifier = Modifier.fillMaxWidth(),
                                    )
                                }
                                SshKeyType.ED25519 -> Text(
                                    "Ed25519 uses its fixed 256-bit curve. No size adjustment is applicable.",
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    style = MaterialTheme.typography.bodySmall,
                                )
                                SshKeyType.RSA_2048 -> Text(
                                    "Legacy RSA is fixed at 2048 bits. Its compatibility warning and acknowledgement are shown below.",
                                    color = MaterialTheme.colorScheme.error,
                                    style = MaterialTheme.typography.bodySmall,
                                )
                                SshKeyType.ECDSA_P256, SshKeyType.ECDSA_P384, SshKeyType.ECDSA_P521 ->
                                    Text("ECDSA uses the selected named NIST curve. Choose P-256, P-384, or P-521 in the legacy algorithm section below.", color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
                                SshKeyType.DSA_1024 -> Text(
                                    "Legacy DSA is fixed at 1024 bits and uses SHA-1. It is disabled by default on modern OpenSSH servers.",
                                    color = MaterialTheme.colorScheme.error,
                                    style = MaterialTheme.typography.bodySmall,
                                )
                            }
                            OutlinedTextField(
                                value = keyComment,
                                onValueChange = { keyComment = it.filterNot { character -> Character.isISOControl(character) }.take(255) },
                                label = { Text("Public-key comment") },
                                supportingText = { Text("Added to the end of the OpenSSH public-key line. Optional, up to 255 characters.") },
                                singleLine = true,
                                enabled = !busy,
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }
                    }
                    TextButton(onClick = {
                        if (showLegacyTypes && selectedType.legacy) {
                            selectedTypeId = SshKeyType.ED25519.id
                            acknowledgeLegacyRisk = false
                        }
                        showLegacyTypes = !showLegacyTypes
                    }) {
                        Text(if (showLegacyTypes) "Hide legacy algorithms" else "Show legacy algorithms")
                    }
                    if (showLegacyTypes) {
                        Card {
                            Column(Modifier.fillMaxWidth().padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Text("Legacy algorithms", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                                Text(
                                    "These options are hidden by default because modern servers and security policies may reject or disable them. Use only when a server you control requires one.",
                                    color = MaterialTheme.colorScheme.error,
                                    style = MaterialTheme.typography.bodySmall,
                                )
                                Box {
                                    TextButton(onClick = { legacyMenuExpanded = true }, enabled = !busy) {
                                        Text("Algorithm: $legacyFamily")
                                    }
                                    DropdownMenu(expanded = legacyMenuExpanded, onDismissRequest = { legacyMenuExpanded = false }) {
                                        listOf("RSA", "ECDSA", "DSA").forEach { family ->
                                            DropdownMenuItem(
                                                text = { Text(family) },
                                                onClick = {
                                                    legacyFamily = family
                                                    selectedTypeId = when (family) {
                                                        "RSA" -> SshKeyType.RSA_2048.id
                                                        "ECDSA" -> SshKeyType.ECDSA_P256.id
                                                        else -> SshKeyType.DSA_1024.id
                                                    }
                                                    acknowledgeLegacyRisk = false
                                                    legacyMenuExpanded = false
                                                },
                                            )
                                        }
                                    }
                                }
                                if (legacyFamily == "ECDSA") {
                                    Text("Curve", style = MaterialTheme.typography.titleSmall)
                                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                        listOf(SshKeyType.ECDSA_P256, SshKeyType.ECDSA_P384, SshKeyType.ECDSA_P521).forEach { type ->
                                            FilterChip(
                                                selected = selectedTypeId == type.id,
                                                onClick = { selectedTypeId = type.id; acknowledgeLegacyRisk = false },
                                                enabled = !busy,
                                                label = { Text(type.title.removePrefix("ECDSA ")) },
                                            )
                                        }
                                    }
                                }
                                val legacyType = SshKeyType.findById(selectedTypeId)?.takeIf { it.legacy }
                                if (legacyType == null) {
                                    Text(
                                        "Choose RSA, ECDSA, or DSA from the dropdown to configure a legacy key. Its warning and acknowledgement appear here.",
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        style = MaterialTheme.typography.bodySmall,
                                    )
                                } else {
                                    Text(legacyType.warning.orEmpty(), color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Checkbox(
                                            checked = acknowledgeLegacyRisk,
                                            onCheckedChange = { acknowledgeLegacyRisk = it },
                                            enabled = !busy,
                                        )
                                        Text("I understand this is a legacy algorithm and may be rejected by the server.")
                                    }
                                }
                            }
                        }
                    }
                    Button(
                        enabled = !busy && label.isNotBlank() &&
                            (!selectedType.legacy || acknowledgeLegacyRisk) &&
                            (selectedType != SshKeyType.RSA_3072 || rsaKeySizeText.toIntOrNull()?.let { it in 3072..8192 && it % 256 == 0 } == true),
                        onClick = {
                            busy = true
                            error = null
                            val expectedSessionGeneration = vault.currentSessionGeneration()
                            scope.launch {
                                try {
                                    val created = withContext(Dispatchers.IO) {
                                        vault.generateKey(
                                            label = label,
                                            type = selectedType,
                                            acknowledgeLegacyRisk = acknowledgeLegacyRisk,
                                            keySizeBits = if (selectedType == SshKeyType.RSA_3072) rsaKeySizeText.toIntOrNull() else null,
                                            comment = keyComment,
                                            expectedSessionGeneration = expectedSessionGeneration,
                                        )
                                    }
                                    reloadKeys()
                                    val createdTypeLabel = if (created.algorithm == SshKeyType.RSA_3072 || created.algorithm == SshKeyType.RSA_2048) {
                                        "RSA ${created.keySizeBits}-bit"
                                    } else {
                                        created.algorithm.title
                                    }
                                    notice = "Generated ${created.label} ($createdTypeLabel). Public key is ready to copy."
                                    acknowledgeLegacyRisk = false
                                } catch (failure: Exception) {
                                    if (failure is CancellationException) throw failure
                                    error = failure.message ?: "Could not generate the selected SSH key."
                                } finally {
                                    busy = false
                                }
                            }
                        },
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        val generationLabel = if (selectedType == SshKeyType.RSA_3072) "RSA ${rsaKeySizeText}-bit" else selectedType.title
                        Text(if (busy) "Working…" else "Generate $generationLabel key")
                    }
                    OutlinedButton(
                        enabled = !busy,
                        onClick = { error = null; onPickImportFiles(label) },
                        modifier = Modifier.fillMaxWidth(),
                    ) { Text("Import Ed25519 private + public key files") }
                    Text(
                        "Import format: PKCS#8 Ed25519 private key (BEGIN PRIVATE KEY) plus its matching OpenSSH ssh-ed25519 public-key line. The pair is verified before storage.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
        if (error != null) {
            item { Text(error!!, color = MaterialTheme.colorScheme.error) }
        }
        if (notice != null) {
            item { Text(notice!!, color = MaterialTheme.colorScheme.primary) }
        }
        item {
            Text("SSH Keys", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
        }
        if (keys.isEmpty()) {
            item {
                Text(
                    if (busy) "Working…" else "No SSH keys saved on this device yet.",
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        items(keys, key = { it.id }) { key ->
            Card {
                Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(key.label, fontWeight = FontWeight.SemiBold)
                            val keyAlgorithmLabel = if (key.algorithm == SshKeyType.RSA_3072 || key.algorithm == SshKeyType.RSA_2048) {
                                "RSA ${key.keySizeBits}-bit"
                            } else {
                                key.algorithm.title
                            }
                            Text("$keyAlgorithmLabel · software SSH key", style = MaterialTheme.typography.bodySmall)
                        }
                        IconButton(enabled = !busy, onClick = { pendingDelete = key }) {
                            Icon(Icons.Outlined.Delete, contentDescription = "Delete ${key.label}")
                        }
                    }
                    Text(key.fingerprint, style = MaterialTheme.typography.bodySmall)
                    Text(
                        when {
                            !key.wrappingKeyAvailable ->
                                "Warning: the required legacy Android Keystore key is unavailable. This private-key record cannot currently be decrypted; creating a replacement key will not restore it."
                            key.legacyEncryptedRecord ->
                                "Legacy SSH-key record still encrypted with its original Android Keystore wrapping key; migration to the vault master key has not completed."
                            key.wrappingKeyHardwareBacked ->
                                "Private key encrypted with the vault master key. The separate device-authentication key protecting the vault hierarchy is hardware-backed; the SSH key itself is software-generated."
                            key.deviceAuthenticationKeyUsed ->
                                "Private key encrypted with the vault master key. The separate device-authentication key is software-backed; the SSH key itself is software-generated."
                            else ->
                                "Private key encrypted with the vault master key using passphrase-only protection. No device-authentication key is used; the SSH key itself is software-generated."
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = if (key.wrappingKeyAvailable) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.error,
                    )
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("Public key", modifier = Modifier.weight(1f), fontWeight = FontWeight.Medium)
                        TextButton(onClick = { clipboard.setText(AnnotatedString(key.publicKey)); notice = "Public key copied." }) {
                            Icon(Icons.Outlined.ContentCopy, contentDescription = null)
                            Text(" Copy")
                        }
                    }
                    Text(key.publicKey, style = MaterialTheme.typography.bodySmall)
                }
            }
        }
        item {
            Text(
                "Private key bytes are never shown or copied. Legacy algorithms are available only after explicit warning acknowledgement. The encrypted private key is protected by this profile's vault master key. SSH authentication is not yet connected to a production SSH engine.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }

    pendingDelete?.let { key ->
        AlertDialog(
            onDismissRequest = { pendingDelete = null },
            title = { Text("Delete SSH key?") },
            text = { Text("Delete ${key.label} and its encrypted private-key record from this device? Keys assigned to an identity must be unassigned first. This cannot be undone.") },
            confirmButton = {
                TextButton(onClick = {
                    pendingDelete = null
                    error = null
                    busy = true
                    scope.launch {
                        try {
                            withContext(Dispatchers.IO) {
                                check(!credentialStore.isCredentialReferenced(VaultCredentialKind.SSH_KEY, key.id)) {
                                    "This key is assigned to an identity. Remove or change that identity before deleting the key."
                                }
                                vault.deleteKey(key.id)
                            }
                            reloadKeys()
                            notice = "Deleted ${key.label}."
                        } catch (failure: Exception) {
                            if (failure is CancellationException) throw failure
                            error = failure.message ?: "Could not delete the key."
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

private fun readSelectedFile(context: Context, uri: Uri, maximumBytes: Int): ByteArray {
    val input = context.contentResolver.openInputStream(uri)
        ?: throw IOException("Could not open the selected file.")
    val buffer = ByteArray(maximumBytes + 1)
    try {
        input.use { stream ->
            var total = 0
            while (total < buffer.size) {
                val count = stream.read(buffer, total, buffer.size - total)
                if (count < 0) break
                total += count
            }
            require(total <= maximumBytes) { "Selected file is too large." }
            return buffer.copyOf(total)
        }
    } finally {
        buffer.fill(0)
    }
}

private const val MAX_LABEL_LENGTH = 64
private const val MAX_PRIVATE_FILE_BYTES = 64 * 1024
private const val MAX_PUBLIC_FILE_BYTES = 16 * 1024
