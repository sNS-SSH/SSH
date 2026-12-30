package com.surnameservers.ssh.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.Checkbox
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.surnameservers.ssh.domain.HostKeyRecordOrigin
import com.surnameservers.ssh.domain.HostKeyTrustDecision
import com.surnameservers.ssh.security.KnownHostEntry
import com.surnameservers.ssh.security.VaultKnownHostsStore
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
fun VaultKnownHostsPage(profileId: String, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val store = remember(context, profileId) { VaultKnownHostsStore(context, profileId) }
    var host by remember { mutableStateOf("") }
    var algorithm by remember { mutableStateOf("ssh-ed25519") }
    var fingerprint by remember { mutableStateOf("") }
    var confirmed by remember { mutableStateOf(false) }
    var entries by remember { mutableStateOf(emptyList<KnownHostEntry>()) }
    var decision by remember { mutableStateOf<HostKeyTrustDecision?>(null) }
    var pendingDelete by remember { mutableStateOf<KnownHostEntry?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var notice by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }

    androidx.compose.runtime.SideEffect {
        VaultFormNavigationState.update(
            host.isNotBlank() || algorithm != "ssh-ed25519" || fingerprint.isNotBlank() || confirmed,
        )
    }
    androidx.compose.runtime.DisposableEffect(Unit) {
        onDispose { VaultFormNavigationState.clear() }
    }

    fun reload() {
        scope.launch {
            try {
                entries = withContext(Dispatchers.IO) { store.list() }
            } catch (failure: Exception) {
                if (failure is CancellationException) throw failure
                error = failure.message ?: "Could not load known hosts."
            }
        }
    }

    androidx.compose.runtime.LaunchedEffect(store) { reload() }

    androidx.compose.runtime.LaunchedEffect(store, host, algorithm, fingerprint, entries) {
        decision = if (host.isNotBlank() && algorithm.isNotBlank() && fingerprint.isNotBlank()) {
            withContext(Dispatchers.IO) {
                runCatching { store.evaluate(host, algorithm, fingerprint) }.getOrNull()
            }
        } else {
            null
        }
    }

    LazyColumn(
        modifier,
        contentPadding = PaddingValues(start = 20.dp, top = 20.dp, end = 20.dp, bottom = 112.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item { VaultSessionTimer(profileId) }
        item {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("Known hosts", style = MaterialTheme.typography.headlineSmall)
                Text(
                    "Host fingerprints are encrypted in this profile's vault. Imported fingerprints remain unverified. A changed verified key is rejected until you explicitly verify and replace it.",
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        item {
            Card {
                Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("Add or verify a host fingerprint", style = MaterialTheme.typography.titleMedium)
                    OutlinedTextField(
                        value = host,
                        onValueChange = { host = it.take(255); confirmed = false },
                        enabled = !busy,
                        label = { Text("Host identity (hostname or IP, including :port)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    OutlinedTextField(
                        value = algorithm,
                        onValueChange = { algorithm = it.take(128); confirmed = false },
                        enabled = !busy,
                        label = { Text("Host-key algorithm") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    OutlinedTextField(
                        value = fingerprint,
                        onValueChange = { fingerprint = it.trim().take(64); confirmed = false },
                        enabled = !busy,
                        label = { Text("SHA256 fingerprint") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    val currentDecision = decision
                    if (currentDecision != null) {
                        Text(
                            when (currentDecision) {
                                HostKeyTrustDecision.Trusted -> "Current record matches a fingerprint verified on this device."
                                is HostKeyTrustDecision.RequiresUserApproval -> "Approval required: ${currentDecision.reason.name.lowercase().replace('_', ' ')}."
                                HostKeyTrustDecision.RejectChangedKey -> "SECURITY WARNING: this verified host key changed. Connections must fail closed."
                            },
                            color = when (currentDecision) {
                                HostKeyTrustDecision.Trusted -> MaterialTheme.colorScheme.primary
                                HostKeyTrustDecision.RejectChangedKey -> MaterialTheme.colorScheme.error
                                else -> MaterialTheme.colorScheme.onSurfaceVariant
                            },
                            style = MaterialTheme.typography.bodySmall,
                        )
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(checked = confirmed, enabled = !busy, onCheckedChange = { confirmed = it })
                        Text("I independently compared this fingerprint through a trusted channel.")
                    }
                    Button(
                        enabled = !busy && host.isNotBlank() && algorithm.isNotBlank() && fingerprint.isNotBlank(),
                        onClick = {
                            val submittedHost = host
                            val submittedAlgorithm = algorithm
                            val submittedFingerprint = fingerprint
                            busy = true
                            error = null
                            scope.launch {
                                try {
                                    withContext(Dispatchers.IO) {
                                        store.importUnverified(submittedHost, submittedAlgorithm, submittedFingerprint)
                                    }
                                    notice = "Fingerprint imported as unverified. It is not trusted for connections."
                                    host = ""
                                    algorithm = "ssh-ed25519"
                                    fingerprint = ""
                                    confirmed = false
                                    reload()
                                } catch (failure: Exception) {
                                    if (failure is CancellationException) throw failure
                                    error = failure.message ?: "Could not import fingerprint."
                                } finally {
                                    busy = false
                                }
                            }
                        },
                        modifier = Modifier.fillMaxWidth(),
                    ) { Text("Import as unverified") }
                    OutlinedButton(
                        enabled = !busy && confirmed && host.isNotBlank() && algorithm.isNotBlank() && fingerprint.isNotBlank(),
                        onClick = {
                            val submittedHost = host
                            val submittedAlgorithm = algorithm
                            val submittedFingerprint = fingerprint
                            val submittedConfirmation = confirmed
                            busy = true
                            error = null
                            scope.launch {
                                try {
                                    withContext(Dispatchers.IO) {
                                        // Re-evaluate the exact immutable tuple being submitted. The
                                        // Compose preview may still reflect the previous tuple while
                                        // its LaunchedEffect is waiting for IO.
                                        // The store re-evaluates this exact tuple under its lock.
                                        // Verification rejects mismatches; replacement remains a separate action.
                                        store.markVerified(
                                            submittedHost, submittedAlgorithm, submittedFingerprint, submittedConfirmation,
                                        )
                                    }
                                    confirmed = false
                                    host = ""
                                    algorithm = "ssh-ed25519"
                                    fingerprint = ""
                                    notice = "Fingerprint marked verified after explicit confirmation."
                                    reload()
                                } catch (failure: Exception) {
                                    if (failure is CancellationException) throw failure
                                    error = failure.message ?: "Could not verify fingerprint. A changed key requires the separate replacement action."
                                } finally {
                                    busy = false
                                }
                            }
                        },
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(
                            "Mark verified",
                        )
                    }
                    OutlinedButton(
                        enabled = !busy && confirmed && (
                            currentDecision == HostKeyTrustDecision.RejectChangedKey ||
                                (currentDecision is HostKeyTrustDecision.RequiresUserApproval &&
                                    currentDecision.reason == com.surnameservers.ssh.domain.ApprovalReason.IMPORTED_FINGERPRINT_MISMATCH)
                            ),
                        onClick = {
                            val submittedHost = host
                            val submittedAlgorithm = algorithm
                            val submittedFingerprint = fingerprint
                            val submittedConfirmation = confirmed
                            busy = true
                            error = null
                            scope.launch {
                                try {
                                    withContext(Dispatchers.IO) {
                                        store.replaceChangedKey(
                                            submittedHost, submittedAlgorithm, submittedFingerprint, submittedConfirmation,
                                        )
                                    }
                                    confirmed = false
                                    host = ""
                                    algorithm = "ssh-ed25519"
                                    fingerprint = ""
                                    notice = "Changed host key replaced after explicit fingerprint verification."
                                    reload()
                                } catch (failure: Exception) {
                                    if (failure is CancellationException) throw failure
                                    error = failure.message ?: "Could not replace changed host key."
                                } finally {
                                    busy = false
                                }
                            }
                        },
                        modifier = Modifier.fillMaxWidth(),
                    ) { Text("Replace changed key after verification") }
                }
            }
        }
        if (error != null) item { Text(error!!, color = MaterialTheme.colorScheme.error) }
        if (notice != null) item { Text(notice!!, color = MaterialTheme.colorScheme.primary) }
        item { Text("Saved host fingerprints", style = MaterialTheme.typography.titleLarge) }
        if (entries.isEmpty()) item { Text("No known hosts saved.", color = MaterialTheme.colorScheme.onSurfaceVariant) }
        items(entries, key = { it.id }) { entry ->
            Card {
                Row(Modifier.fillMaxWidth().padding(14.dp), verticalAlignment = Alignment.Top) {
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(entry.record.hostIdentity, style = MaterialTheme.typography.titleMedium)
                        Text(entry.record.algorithm, style = MaterialTheme.typography.bodySmall)
                        Text(entry.record.fingerprintSha256, style = MaterialTheme.typography.bodySmall)
                        Text(
                            if (entry.record.origin == HostKeyRecordOrigin.VERIFIED_ON_DEVICE) {
                                "Verified on this device"
                            } else {
                                "Imported · not locally verified"
                            },
                            color = if (entry.record.origin == HostKeyRecordOrigin.VERIFIED_ON_DEVICE) {
                                MaterialTheme.colorScheme.primary
                            } else MaterialTheme.colorScheme.error,
                            style = MaterialTheme.typography.bodySmall,
                        )
                        entry.previousFingerprints.forEach { (oldAlgorithm, oldFingerprint) ->
                            Text(
                                "Previous: $oldAlgorithm · $oldFingerprint",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                    IconButton(enabled = !busy, onClick = { pendingDelete = entry }) {
                        Icon(Icons.Outlined.Delete, contentDescription = "Delete known host")
                    }
                }
            }
        }
        item {
            Text(
                "Trust evaluation is implemented and persistent. The production SSH handshake must still call this policy before a connection can be considered protected by known-host verification.",
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                style = MaterialTheme.typography.bodySmall,
            )
        }
    }

    pendingDelete?.let { entry ->
        AlertDialog(
            onDismissRequest = { pendingDelete = null },
            title = { Text("Delete known host?") },
            text = { Text("Remove the saved fingerprint for ${entry.record.hostIdentity}? Future connections must require fresh manual verification.") },
            confirmButton = {
                TextButton(onClick = {
                    pendingDelete = null
                    busy = true
                    scope.launch {
                        try {
                            withContext(Dispatchers.IO) { store.delete(entry.id) }
                            reload()
                            notice = "Known-host record deleted."
                        } catch (failure: Exception) {
                            if (failure is CancellationException) throw failure
                            error = failure.message ?: "Could not delete known-host record."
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
