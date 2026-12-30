package com.surnameservers.ssh.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.surnameservers.ssh.data.PortForwardRepository
import com.surnameservers.ssh.ssh.SshPortForwardHandle
import com.surnameservers.ssh.ssh.SshPortForwardSpec
import com.surnameservers.ssh.ssh.SshPortForwardType
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
internal fun PortForwardingPage(
    repository: PortForwardRepository,
    hostId: String?,
    hostName: String?,
    activeSessionHostId: String?,
    startingIds: Set<String>,
    stoppingIds: Set<String>,
    isForwardBusy: (String) -> Boolean,
    activeHandles: Map<String, SshPortForwardHandle>,
    onChooseHost: () -> Unit,
    onStart: (SshPortForwardSpec) -> Unit,
    onStop: (String) -> Unit,
    onConnect: () -> Unit,
    externalError: String? = null,
    modifier: Modifier = Modifier,
) {
    val scope = rememberCoroutineScope()
    var rules by remember(hostId) { mutableStateOf(emptyList<SshPortForwardSpec>()) }
    var refreshGeneration by remember { mutableStateOf(0) }
    var loading by remember(hostId) { mutableStateOf(false) }
    var saving by remember(hostId) { mutableStateOf(false) }
    var deletingIds by remember(hostId) { mutableStateOf(emptySet<String>()) }
    var error by remember(hostId) { mutableStateOf<String?>(null) }
    var name by remember(hostId) { mutableStateOf("") }
    var type by remember(hostId) { mutableStateOf(SshPortForwardType.LOCAL) }
    var bindHost by remember(hostId) { mutableStateOf("127.0.0.1") }
    var bindPort by remember(hostId) { mutableStateOf("8080") }
    var targetHost by remember(hostId) { mutableStateOf("127.0.0.1") }
    var targetPort by remember(hostId) { mutableStateOf("80") }
    var exposeRemote by remember(hostId) { mutableStateOf(false) }
    var editingRuleId by remember(hostId) { mutableStateOf<String?>(null) }

    fun clearEditor() {
        name = ""
        editingRuleId = null
        type = SshPortForwardType.LOCAL
        bindHost = "127.0.0.1"
        bindPort = "8080"
        targetHost = "127.0.0.1"
        targetPort = "80"
        exposeRemote = false
    }

    fun refresh() {
        val selectedId = hostId ?: return
        if (deletingIds.isNotEmpty()) return
        val request = ++refreshGeneration
        scope.launch {
            if (request != refreshGeneration || hostId != selectedId) return@launch
            loading = true
            error = null
            try {
                val loaded = withContext(Dispatchers.IO) { repository.listForHost(selectedId) }
                if (request == refreshGeneration && hostId == selectedId) {
                    rules = loaded
                    if (editingRuleId != null && loaded.none { it.id == editingRuleId }) clearEditor()
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                if (request == refreshGeneration && hostId == selectedId) {
                    error = failure.message ?: "Could not load forwarding rules."
                }
            } finally {
                if (request == refreshGeneration) loading = false
            }
        }
    }

    LaunchedEffect(hostId) { refresh() }

    fun selectType(next: SshPortForwardType) {
        type = next
        exposeRemote = false
        when (next) {
            SshPortForwardType.LOCAL -> {
                bindHost = "127.0.0.1"
                bindPort = "8080"
            }
            SshPortForwardType.REMOTE -> {
                bindHost = "localhost"
                bindPort = "18080"
            }
            SshPortForwardType.DYNAMIC -> {
                bindHost = "127.0.0.1"
                bindPort = "1080"
            }
        }
    }

    LazyColumn(
        modifier.fillMaxSize().padding(18.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item(key = "forwarding-header-and-editor") {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text("SSH port forwarding", style = MaterialTheme.typography.headlineMedium)
                Text(
                    hostName?.let { "Rules saved for $it." }
                        ?: "Select a saved SSH host to manage its forwarding rules.",
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                if (hostId == null) {
                    Text("Choose a saved SSH host from Connections before creating forwarding rules.")
                    Button(onClick = onChooseHost) { Text("Choose saved host") }
                } else {
                    if (activeSessionHostId != hostId) {
                        Card(Modifier.fillMaxWidth()) {
                            Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Text("An authenticated SSH session is required to start a forward.")
                                Button(onClick = onConnect) { Text("Connect to this host") }
                            }
                        }
                    } else {
                        Text(
                            "SSH session connected · forwarding uses its existing authentication and host-key trust.",
                            color = MaterialTheme.colorScheme.primary,
                        )
                    }

                    Text(
                        if (editingRuleId == null) "Create forwarding rule" else "Edit forwarding rule",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                    )
                    OutlinedTextField(
                        value = name,
                        onValueChange = { name = it },
                        label = { Text("Rule name") },
                        singleLine = true,
                        enabled = !saving,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        SshPortForwardType.entries.forEach { option ->
                            FilterChip(
                                selected = type == option,
                                enabled = !saving,
                                onClick = { selectType(option) },
                                label = { Text(option.name.lowercase().replaceFirstChar { it.uppercase() }) },
                            )
                        }
                    }
                    OutlinedTextField(
                        value = bindHost,
                        onValueChange = { bindHost = it },
                        label = { Text(if (type == SshPortForwardType.REMOTE) "Server listening address" else "Phone listening address") },
                        singleLine = true,
                        enabled = !saving,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    OutlinedTextField(
                        value = bindPort,
                        onValueChange = { bindPort = it.filter(Char::isDigit).take(5) },
                        label = { Text("Listening port") },
                        singleLine = true,
                        enabled = !saving,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    if (type == SshPortForwardType.REMOTE) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Checkbox(
                                checked = exposeRemote,
                                enabled = !saving,
                                onCheckedChange = {
                                    exposeRemote = it
                                    bindHost = if (it) "0.0.0.0" else "localhost"
                                },
                            )
                            Text("Expose the remote listener to other network devices")
                        }
                        if (exposeRemote) {
                            Text(
                                "Warning: other devices able to reach the SSH server may connect through this tunnel to your phone-side service. Use only when intended.",
                                color = MaterialTheme.colorScheme.error,
                                style = MaterialTheme.typography.bodySmall,
                            )
                        }
                    }
                    if (type != SshPortForwardType.DYNAMIC) {
                        OutlinedTextField(
                            value = targetHost,
                            onValueChange = { targetHost = it },
                            label = { Text(if (type == SshPortForwardType.LOCAL) "Remote destination host" else "Phone-side destination host") },
                            singleLine = true,
                            enabled = !saving,
                            modifier = Modifier.fillMaxWidth(),
                        )
                        OutlinedTextField(
                            value = targetPort,
                            onValueChange = { targetPort = it.filter(Char::isDigit).take(5) },
                            label = { Text("Destination port") },
                            singleLine = true,
                            enabled = !saving,
                            modifier = Modifier.fillMaxWidth(),
                        )
                    } else {
                        Text(
                            "SOCKS5 chooses the destination per app connection. Configure a proxy at ${formatForwardingEndpoint(bindHost, bindPort)}.",
                        )
                    }

                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(
                            enabled = !saving && deletingIds.isEmpty() && name.isNotBlank() &&
                                bindPort.toIntOrNull()?.let { it in 1..65535 } == true &&
                                (type == SshPortForwardType.DYNAMIC ||
                                    (targetHost.isNotBlank() && targetPort.toIntOrNull()?.let { it in 1..65535 } == true)) &&
                                (type != SshPortForwardType.REMOTE || bindHost != "0.0.0.0" || exposeRemote) &&
                                (!exposeRemote || (type == SshPortForwardType.REMOTE && bindHost == "0.0.0.0")),
                            onClick = save@{
                                if (saving || deletingIds.isNotEmpty()) return@save
                                val selectedHostId = hostId
                                val selectedEditingId = editingRuleId
                                val rule = SshPortForwardSpec(
                                    id = selectedEditingId.orEmpty(),
                                    hostId = selectedHostId,
                                    name = name,
                                    type = type,
                                    bindHost = bindHost.trim(),
                                    bindPort = bindPort.toInt(),
                                    targetHost = if (type == SshPortForwardType.DYNAMIC) null else targetHost.trim(),
                                    targetPort = if (type == SshPortForwardType.DYNAMIC) null else targetPort.toInt(),
                                    remoteExposureAcknowledged = exposeRemote,
                                )
                                saving = true
                                scope.launch {
                                    try {
                                        withContext(Dispatchers.IO) { repository.save(rule) }
                                        if (hostId == selectedHostId && editingRuleId == selectedEditingId) {
                                            clearEditor()
                                        }
                                        error = null
                                        refresh()
                                    } catch (cancelled: CancellationException) {
                                        throw cancelled
                                    } catch (failure: Exception) {
                                        error = failure.message ?: "Could not save forwarding rule."
                                    } finally {
                                        saving = false
                                    }
                                }
                            },
                            modifier = Modifier.weight(1f),
                        ) { Text(if (saving) "Saving…" else if (editingRuleId == null) "Save rule" else "Update rule") }
                        if (editingRuleId != null) {
                            OutlinedButton(enabled = !saving && deletingIds.isEmpty(), onClick = ::clearEditor) { Text("Cancel") }
                        }
                    }
                    Text("Saved rules", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                    if (loading) Text("Loading rules…")
                    if (rules.isEmpty() && !loading) Text("No forwarding rules saved for this host.")
                }
            }
        }

        items(rules, key = { it.id }) { rule ->
            val handle = activeHandles[rule.id]
            val running = handle?.isActive == true
            val starting = rule.id in startingIds
            val stopping = rule.id in stoppingIds
            val deleting = rule.id in deletingIds
            val editing = editingRuleId == rule.id
            val lastError = handle?.lastError?.collectAsState()?.value
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(rule.name, fontWeight = FontWeight.SemiBold)
                    Text(rule.type.name + " · " + formatForwardingEndpoint(rule.bindHost, rule.bindPort.toString()))
                    if (rule.type != SshPortForwardType.DYNAMIC) {
                        Text("Destination: ${formatForwardingEndpoint(rule.targetHost.orEmpty(), rule.targetPort?.toString().orEmpty())}")
                    } else {
                        Text("SOCKS5 proxy · destination selected per connection")
                    }
                    if (rule.type == SshPortForwardType.REMOTE && rule.bindHost == "0.0.0.0") {
                        Text(
                            "Public remote listener · exposure was explicitly acknowledged when saved.",
                            color = MaterialTheme.colorScheme.error,
                            style = MaterialTheme.typography.bodySmall,
                        )
                    }
                    Text(
                        if (stopping) "Stopping…"
                        else if (running) "Active · listening on ${formatForwardingEndpoint(handle?.boundHost.orEmpty(), handle?.boundPort?.toString().orEmpty())}"
                        else if (deleting) "Deleting…"
                        else "Stopped",
                        color = if (running) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    lastError?.let {
                        Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                    }
                    if (editing) Text("Editing this rule above", color = MaterialTheme.colorScheme.primary)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (running) {
                            OutlinedButton(onClick = { onStop(rule.id) }, enabled = !deleting && !starting && !stopping) {
                                Text("Stop")
                            }
                        } else {
                            Button(
                                onClick = start@{
                                    if (deletingIds.isNotEmpty() || saving) return@start
                                    onStart(rule)
                                },
                                enabled = activeSessionHostId == hostId && !starting && !stopping && !editing && !deleting && !saving && deletingIds.isEmpty(),
                            ) { Text(if (starting) "Starting…" else "Start") }
                        }
                        if (!running && !starting && !stopping && !editing) {
                            OutlinedButton(
                                enabled = !deleting && !saving && deletingIds.isEmpty(),
                                onClick = edit@{
                                    if (deletingIds.isNotEmpty() || saving) return@edit
                                    editingRuleId = rule.id
                                    name = rule.name
                                    type = rule.type
                                    bindHost = rule.bindHost
                                    bindPort = rule.bindPort.toString()
                                    targetHost = rule.targetHost.orEmpty()
                                    targetPort = rule.targetPort?.toString().orEmpty()
                                    exposeRemote = rule.remoteExposureAcknowledged
                                },
                            ) { Text("Edit") }
                        }
                        OutlinedButton(
                            onClick = delete@{
                                if (saving || deletingIds.isNotEmpty() || isForwardBusy(rule.id)) return@delete
                                val selectedHostId = hostId ?: return@delete
                                // Invalidate any older refresh so it cannot resurrect a deleted rule.
                                val request = ++refreshGeneration
                                loading = false
                                deletingIds = deletingIds + rule.id
                                scope.launch {
                                    try {
                                        withContext(Dispatchers.IO) { repository.delete(rule.id) }
                                        if (hostId == selectedHostId && request == refreshGeneration) {
                                            // Keep the deleted rule unavailable even if the subsequent
                                            // database refresh fails.
                                            rules = rules.filterNot { it.id == rule.id }
                                            if (editingRuleId == rule.id) clearEditor()
                                        }
                                        try {
                                            val loaded = withContext(Dispatchers.IO) {
                                                repository.listForHost(selectedHostId)
                                            }
                                            if (hostId == selectedHostId && request == refreshGeneration) {
                                                rules = loaded
                                                error = null
                                            }
                                        } catch (cancelled: CancellationException) {
                                            throw cancelled
                                        } catch (refreshFailure: Exception) {
                                            if (hostId == selectedHostId && request == refreshGeneration) {
                                                error = "Rule deleted, but the list could not be refreshed: " +
                                                    (refreshFailure.message ?: "unknown error")
                                            }
                                        }
                                    } catch (cancelled: CancellationException) {
                                        throw cancelled
                                    } catch (failure: Exception) {
                                        if (hostId == selectedHostId && request == refreshGeneration) {
                                            error = failure.message ?: "Could not delete forwarding rule."
                                        }
                                    } finally {
                                        if (hostId == selectedHostId) {
                                            deletingIds = deletingIds - rule.id
                                        }
                                    }
                                }
                            },
                            enabled = !running && !starting && !stopping && !editing && !deleting && !saving && deletingIds.isEmpty(),
                        ) { Text(if (deleting) "Deleting…" else "Delete") }
                    }
                }
            }
        }

        item(key = "forwarding-footer") {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                externalError?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                OutlinedButton(
                    onClick = ::refresh,
                    enabled = !loading && !saving && deletingIds.isEmpty(),
                    modifier = Modifier.fillMaxWidth(),
                ) { Text("Refresh rules") }
            }
        }
    }
}

private fun formatForwardingEndpoint(host: String, port: String): String {
    val formattedHost = if (':' in host && !host.startsWith("[")) "[$host]" else host
    return "$formattedHost:$port"
}
