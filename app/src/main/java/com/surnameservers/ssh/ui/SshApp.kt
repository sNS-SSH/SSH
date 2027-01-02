package com.surnameservers.ssh.ui

import android.content.Intent
import com.surnameservers.ssh.MainActivity
import com.surnameservers.ssh.PendingSshImportState
import androidx.activity.compose.BackHandler
import androidx.activity.compose.LocalActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.material3.Checkbox
import androidx.compose.foundation.clickable
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.ArrowBack
import androidx.compose.material.icons.outlined.Bolt
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.ChevronRight
import androidx.compose.material.icons.outlined.Code
import androidx.compose.material.icons.outlined.ColorLens
import androidx.compose.material.icons.outlined.Devices
import androidx.compose.material.icons.outlined.ExpandLess
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.Group
import androidx.compose.material.icons.outlined.HelpOutline
import androidx.compose.material.icons.outlined.Key
import androidx.compose.material.icons.outlined.Keyboard
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.MoreHoriz
import androidx.compose.material.icons.outlined.Security
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material.icons.outlined.Terminal
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.LocalDensity
import android.widget.Toast
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import com.surnameservers.ssh.data.ConnectionsDatabase
import com.surnameservers.ssh.security.VaultSessionRegistry
import com.surnameservers.ssh.security.VaultKeyManager
import com.surnameservers.ssh.security.VaultCredentialStore
import com.surnameservers.ssh.security.VaultIdentitySummary
import com.surnameservers.ssh.security.SshKeyVault
import com.surnameservers.ssh.security.VaultCredentialKind
import com.surnameservers.ssh.security.VaultKnownHostsStore
import com.surnameservers.ssh.security.Fido2CredentialReference
import com.surnameservers.ssh.security.OpenSshSecurityKeyRequest
import com.surnameservers.ssh.security.YubiKeyTransport
import com.surnameservers.ssh.domain.SshPortForwardPolicy
import com.surnameservers.ssh.ssh.TerminalIoGate
import com.surnameservers.ssh.ssh.SshPortForwardHandle
import com.surnameservers.ssh.ssh.SshPortForwardSpec
import com.surnameservers.ssh.ssh.SshPortForwardType
import com.surnameservers.ssh.data.PortForwardRepository
import com.surnameservers.ssh.domain.HostKeyTrustDecision
import com.surnameservers.ssh.ssh.SshEngineId
import com.surnameservers.ssh.ssh.SshEngineFactory
import com.surnameservers.ssh.ssh.SshConnectionRequest
import com.surnameservers.ssh.ssh.SshCredential
import com.surnameservers.ssh.ssh.SshInteractiveSession
import com.surnameservers.ssh.ssh.HostKeyApproval
import org.connectbot.terminal.Terminal
import org.connectbot.terminal.TerminalEmulator
import org.connectbot.terminal.TerminalEmulatorFactory
import com.surnameservers.ssh.data.preferences.AppearanceSettings
import com.surnameservers.ssh.data.preferences.AppearancePreferencesRepository
import com.surnameservers.ssh.data.ConnectionsRepository
import com.surnameservers.ssh.data.HostIdentityAssignmentLock
import com.surnameservers.ssh.data.GroupDeletionDisposition
import com.surnameservers.ssh.data.ChildGroupDisposition
import com.surnameservers.ssh.domain.HostEnvironment
import com.surnameservers.ssh.domain.ConnectionValidator
import com.surnameservers.ssh.domain.HostValidationResult
import com.surnameservers.ssh.domain.HostGroup
import com.surnameservers.ssh.domain.SavedHost
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.surnameservers.ssh.domain.InitialCapabilityPolicy
import com.surnameservers.ssh.domain.SshCapability
import com.surnameservers.ssh.ui.theme.AppThemeCatalog
import com.surnameservers.ssh.ui.theme.NavigationStyle
import com.surnameservers.ssh.ui.theme.ThemePalette
import com.surnameservers.ssh.ui.theme.appThemePalette
import com.surnameservers.ssh.ui.theme.themeGlow
import com.surnameservers.ssh.ui.theme.SshTheme
import com.surnameservers.ssh.ui.theme.ThemeVariant

private enum class Page(val title: String, val root: Boolean = false) {
    CONNECTIONS("Connections", true), ACTIVE("Active", true), RESERVED("Reserved", true), VAULT("Vault", true),
    ADD_HOST("Add connection"), HOST_DETAILS("Connection details"), GROUPS("Host groups"), GROUP_DETAILS("Group details"),
    HOST_TERMINAL("Terminal preferences"), HOST_TUNNELS("Tunnels & forwarding"), HOST_HEALTH("Connection health"),
    SESSION_HISTORY("Session history"), SESSION_DETAIL("Session details"), SESSION_TERMINAL("Terminal"),
    SESSION_PREFERENCES("Session preferences"),
    // Deferred file-transfer routes remain dormant for saved-state compatibility; do not expose in navigation.
    SFTP("SFTP"), SFTP_BROWSER("Remote files"), SFTP_FILE_DETAILS("File details"), SFTP_QUEUE("Transfer queue"),
    TUNNELS("Tunnels & forwarding"), TUNNEL_CREATE("Create tunnel"), TUNNEL_DETAILS("Tunnel details"),
    NETWORK_SETTINGS("Network settings"), PRIVACY_SETTINGS("Privacy"), DATA_SETTINGS("Data & storage"),
    COMMAND_CATEGORIES("Command categories"), COMMAND_DETAIL("Command details"), COMMAND_EDITOR("Edit command"),
    SETTINGS("Settings"), APPEARANCE("Appearance"), THEMES("App themes"), CUSTOM_THEME("Custom theme"),
    NAVIGATION_THEME("Navigation theme"),
    TERMINAL_APPEARANCE("Terminal appearance"), QUICK_KEYBOARD("Quick keyboard"),
    COMMAND_LIBRARY("Command library"), EDITOR("Remote editor"), BACKUP("Backup & transfer"),
    SECURITY_AUDIT("Security audit"), VAULT_KEYS("SSH keys"), VAULT_PASSWORDS("Passwords & credentials"),
    VAULT_IDENTITIES("Identities"), VAULT_ACCESS("Security & access"), HOST_TRUST("Host key trust"),
    ABOUT("About SSH"), LICENSES("Licenses")
}

private data class HostDraft(
    val name: String,
    val address: String,
    val username: String,
    val port: String = "22",
    val group: String = "Ungrouped",
    val environment: String = "Personal",
    val identity: String = "Choose identity later",
    val id: String? = null,
    val identityId: String? = null,
    val engineId: String = "CBSSH",
    val allowClassicalKex: Boolean = false,
    val identityAssignmentExplicitlyChanged: Boolean = false
)

private fun SavedHost.toHostDraft() = HostDraft(
    name = name, address = address, username = username, port = port.toString(),
    group = "Managed in Groups", environment = environment.name.lowercase().replaceFirstChar(Char::uppercase),
    identity = if (identityId == null) "Not assigned" else "Identity assigned",
    id = id, identityId = identityId, engineId = engineId, allowClassicalKex = allowClassicalKex
)
private data class NavItem(val title: String, val subtitle: String, val page: Page)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SshApp() {
    val stack = rememberSaveable(
        saver = listSaver(
            save = { pages -> pages.map(Page::name) },
            restore = { names -> mutableStateListOf<Page>().apply { addAll(names.map(Page::valueOf)) } },
        ),
    ) { mutableStateListOf(Page.CONNECTIONS) }
    val page = stack.last()
    val groupPath = rememberSaveable(
        saver = listSaver(
            save = { path -> path.toList() },
            restore = { ids -> mutableStateListOf<String>().apply { addAll(ids) } },
        ),
    ) { mutableStateListOf<String>() }
    val appContext = LocalContext.current.applicationContext
    val vaultSession = remember { VaultSessionRegistry.forProfile(ConnectionsDatabase.DEFAULT_PROFILE_ID) }
    val vaultManager = remember(appContext) { VaultKeyManager(appContext, ConnectionsDatabase.DEFAULT_PROFILE_ID) }
    var vaultUnlocked by remember { mutableStateOf(vaultSession.isUnlocked() && !vaultManager.requiresPassphraseUpgrade) }
    LaunchedEffect(vaultSession, vaultManager) {
        while (true) {
            val next = vaultSession.isUnlocked() && !vaultManager.requiresPassphraseUpgrade
            if (vaultUnlocked != next) vaultUnlocked = next
            kotlinx.coroutines.delay(500)
        }
    }
    val activity = LocalActivity.current as? MainActivity
    // Activity-retained state survives configuration changes but is deliberately not saved
    // into instance state, so document selections are discarded after process death.
    val pendingImportState = remember(activity) {
        activity?.pendingSshImportState ?: PendingSshImportState()
    }
    val pendingPrivateKeyUri by pendingImportState.privateKeyUri
    val pendingPublicKeyUri by pendingImportState.publicKeyUri
    val pendingImportLabel by pendingImportState.importLabel
    val publicKeyImportPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri == null) {
            pendingImportState.privateKeyUri.value = null
            pendingImportState.publicKeyUri.value = null
        } else {
            runCatching {
                appContext.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            pendingImportState.publicKeyUri.value = uri
        }
    }
    val privateKeyImportPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri == null) {
            pendingImportState.privateKeyUri.value = null
            pendingImportState.publicKeyUri.value = null
        } else {
            runCatching {
                appContext.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            pendingImportState.privateKeyUri.value = uri
            pendingImportState.publicKeyUri.value = null
            publicKeyImportPicker.launch(arrayOf("text/plain", "application/octet-stream", "*/*"))
        }
    }
    val connectionsDatabase = remember { ConnectionsDatabase(appContext) }
    val connectionsRepository = remember { ConnectionsRepository(connectionsDatabase) }
    val portForwardRepository = remember { PortForwardRepository(connectionsDatabase) }
    val vaultCredentialStore = remember(appContext) {
        com.surnameservers.ssh.security.VaultCredentialStore(
            appContext,
            ConnectionsDatabase.DEFAULT_PROFILE_ID,
        )
    }
    val sshKeyVault = remember(appContext) { SshKeyVault(appContext, ConnectionsDatabase.DEFAULT_PROFILE_ID) }
    val knownHostsStore = remember(appContext) { VaultKnownHostsStore(appContext, ConnectionsDatabase.DEFAULT_PROFILE_ID) }
    val scope = rememberCoroutineScope()
    val terminalIoGate = remember { TerminalIoGate() }
    val hosts = remember { mutableStateListOf<HostDraft>() }
    var hostsRefreshGeneration by remember { mutableStateOf(0) }
    var hostsLoaded by remember { mutableStateOf(false) }
    var hostsLoadError by remember { mutableStateOf<String?>(null) }
    suspend fun reloadHosts(): Boolean {
        val request = ++hostsRefreshGeneration
        try {
            val stored = withContext(Dispatchers.IO) { connectionsRepository.listHosts() }
            if (request == hostsRefreshGeneration) {
                hosts.clear()
                hosts.addAll(stored.map(SavedHost::toHostDraft))
                hostsLoaded = true
                hostsLoadError = null
                return true
            }
        } catch (error: Exception) {
            if (error is CancellationException) throw error
            if (request == hostsRefreshGeneration) hostsLoadError = error.message ?: "Could not load saved connections."
            throw error
        }
        return false
    }
    LaunchedEffect(connectionsRepository) {
        try {
            reloadHosts()
        } catch (error: CancellationException) {
            throw error
        } catch (_: Exception) {
            // reloadHosts records the failure for the retryable UI state.
        }
    }
    var selectedHostId by rememberSaveable { mutableStateOf<String?>(null) }
    var selectedHost by remember { mutableStateOf<HostDraft?>(null) }
    var quickKeyboardEnabled by rememberSaveable { mutableStateOf(true) }
    val terminalQuickKeyModifiers = remember { TerminalQuickKeyModifiers() }
    var terminalSession by remember { mutableStateOf<SshInteractiveSession?>(null) }
    var terminalHostId by remember { mutableStateOf<String?>(null) }
    var activePortForwarders by remember { mutableStateOf<Map<String, SshPortForwardHandle>>(emptyMap()) }
    var startingPortForwardIds by remember { mutableStateOf<Set<String>>(emptySet()) }
    var stoppingPortForwardIds by remember { mutableStateOf<Set<String>>(emptySet()) }
    var portForwardError by remember { mutableStateOf<String?>(null) }
    var terminalConnecting by remember { mutableStateOf(false) }
    var terminalConnectingHostId by remember { mutableStateOf<String?>(null) }
    var terminalConnectJob by remember { mutableStateOf<kotlinx.coroutines.Job?>(null) }
    var terminalStatus by remember { mutableStateOf("Disconnected") }
    var terminalOutputJob by remember { mutableStateOf<kotlinx.coroutines.Job?>(null) }
    var terminalError by remember { mutableStateOf<String?>(null) }
    var identityRecoveryError by remember { mutableStateOf<String?>(null) }
    var identityRecoveryInProgress by remember { mutableStateOf(false) }
    var identityRecoveryDismissed by remember { mutableStateOf(false) }
    var hostKeyPrompt by remember { mutableStateOf<HostKeyPrompt?>(null) }
    var fidoTransportPrompt by remember { mutableStateOf<FidoTransportPrompt?>(null) }
    var fidoPinPrompt by remember { mutableStateOf<FidoPinPrompt?>(null) }
    fun recoverPendingIdentityAssignments() {
        if (!vaultUnlocked || identityRecoveryInProgress) return
        identityRecoveryInProgress = true
        identityRecoveryDismissed = false
        // Invalidate any host read that began before the recovery transaction.
        hostsRefreshGeneration += 1
        scope.launch {
            try {
                withContext(Dispatchers.IO) {
                    synchronized(HostIdentityAssignmentLock.monitor) {
                        val existingIdentityIds = vaultCredentialStore.listIdentities().mapTo(mutableSetOf()) { it.id }
                        connectionsRepository.recoverPendingIdentityAssignmentDeletions(existingIdentityIds)
                    }
                }
                // Invalidate reads that may have started while recovery was running, then
                // publish the committed database state back into the current route.
                hostsRefreshGeneration += 1
                val published = reloadHosts()
                check(published) {
                    "The saved-connection refresh was superseded. Retry Vault recovery before connecting."
                }
                selectedHost = selectedHostId?.let { id -> hosts.firstOrNull { it.id == id } }
                identityRecoveryError = null
                identityRecoveryDismissed = false
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                identityRecoveryError = failure.message ?: "Could not recover pending Vault deletion state."
                identityRecoveryDismissed = false
            } finally {
                identityRecoveryInProgress = false
            }
        }
    }
    LaunchedEffect(page) {
        if (page == Page.CONNECTIONS || page == Page.HOST_DETAILS) {
            try {
                reloadHosts()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                // reloadHosts records the failure for the retryable UI state.
            }
            selectedHostId?.let { id -> selectedHost = hosts.firstOrNull { it.id == id } }
        }
    }
    LaunchedEffect(vaultUnlocked) {
        if (vaultUnlocked) recoverPendingIdentityAssignments()
    }

    fun launchTerminalIo(operation: suspend (SshInteractiveSession) -> Unit, onComplete: () -> Unit = {}) {
        scope.launch {
            val activeSession = terminalSession
            try {
                if (activeSession != null) {
                    terminalIoGate.run {
                        // Keyboard input and PTY resize callbacks can arrive rapidly. Serialize
                        // them and discard queued work if this session was replaced meanwhile.
                        if (terminalSession === activeSession) operation(activeSession)
                    }
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                if (activeSession != null && terminalSession === activeSession) {
                    terminalSession = null
                    terminalHostId = null
                    activePortForwarders = emptyMap()
                    terminalQuickKeyModifiers.clearTransients()
                    terminalError = failure.message ?: "The terminal connection was lost."
                    terminalStatus = "Connection lost"
                }
                if (activeSession != null) {
                    withContext(NonCancellable + Dispatchers.IO) { runCatching { activeSession.close() } }
                }
            } finally {
                onComplete()
            }
        }
    }

    val terminalEmulator = remember {
        TerminalEmulatorFactory.create(
            initialRows = 32,
            initialCols = 100,
            onKeyboardInput = { bytes ->
                val inputCopy = bytes.copyOf()
                launchTerminalIo({ session -> session.write(inputCopy) }) { inputCopy.fill(0) }
            },
            onResize = { dimensions ->
                if (dimensions.columns > 0 && dimensions.rows > 0) {
                    launchTerminalIo({ session -> session.resize(dimensions.columns, dimensions.rows) })
                }
            },
        )
    }
    DisposableEffect(terminalEmulator) {
        onDispose {
            terminalConnectJob?.cancel()
            val outputJob = terminalOutputJob
            outputJob?.cancel()
            hostKeyPrompt?.completion?.complete(false)
            fidoTransportPrompt?.completion?.complete(null)
            fidoPinPrompt?.completion?.complete(null)
            if (outputJob == null) {
                val sessionToClose = terminalSession
                terminalSession = null
                CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
                    try {
                        withContext(NonCancellable) { runCatching { sessionToClose?.close() } }
                    } finally {
                        withContext(Dispatchers.Main.immediate) { terminalEmulator.close() }
                    }
                }
            } else {
                // The output collector owns normal session teardown in its finally block.
                outputJob.invokeOnCompletion { terminalEmulator.close() }
            }
        }
    }
    var deletedHostIds by remember { mutableStateOf(emptySet<String>()) }
    var editingHostId by rememberSaveable { mutableStateOf<String?>(null) }
    var editingHost by remember { mutableStateOf<HostDraft?>(null) }
    var editorInstance by remember { mutableStateOf(0L) }
    var savingEditorInstance by remember { mutableStateOf<Long?>(null) }
    var completedEditorInstance by remember { mutableStateOf<Long?>(null) }
    var showDiscardVaultDialog by remember { mutableStateOf(false) }
    var discardDestination by remember { mutableStateOf<Page?>(null) }

    // Navigation destinations are saveable, but their host models are not.
    // Rehydrate edit/details state from stable IDs after the database load.
    LaunchedEffect(hostsLoaded, hostsLoadError, hosts.toList(), selectedHostId, editingHostId, deletedHostIds) {
        // A failed read is not authoritative evidence that a previously saved host was deleted.
        if (!hostsLoaded || hostsLoadError != null) return@LaunchedEffect

        if (selectedHostId == null && Page.HOST_DETAILS in stack) {
            // A restored details route without its required identity is invalid.
            selectedHost = null
            stack.removeAll { it == Page.HOST_DETAILS }
        } else {
            selectedHostId?.let { hostId ->
                if (hostId !in deletedHostIds) {
                    val restoredHost = hosts.firstOrNull { it.id == hostId }
                    selectedHost = restoredHost
                    if (restoredHost == null) {
                        selectedHostId = null
                        stack.removeAll { it == Page.HOST_DETAILS }
                    }
                }
            }
        }

        editingHostId?.let { hostId ->
            val restoredHost = hosts.firstOrNull { it.id == hostId }
            // Recovery refreshes persisted state, but must not overwrite an in-progress editor
            // draft (for example, a name changed while the Vault was locked).
            if (restoredHost == null) {
                editingHost = null
                editingHostId = null
                stack.removeAll { it == Page.ADD_HOST }
            } else if (editingHost == null) {
                editingHost = restoredHost
            }
        }
    }

    LaunchedEffect(page, editorInstance, completedEditorInstance) {
        if (
            completedEditorInstance == editorInstance &&
            stack.size > 1 &&
            stack.lastOrNull() == Page.ADD_HOST
        ) {
            completedEditorInstance = null
            editingHost = null
            editingHostId = null
            stack.removeAt(stack.lastIndex)
        }
    }
    val appearanceRepository = remember { AppearancePreferencesRepository(appContext) }
    var appearanceLoaded by remember { mutableStateOf(false) }
    var themeName by remember { mutableStateOf(AppThemeCatalog.first().name) }
    var themeVariant by remember { mutableStateOf(ThemeVariant.DARK) }
    var customAccentHex by remember { mutableStateOf("") }
    var customSecondaryHex by remember { mutableStateOf("") }
    var customTertiaryHex by remember { mutableStateOf("") }
    var customBackgroundHex by remember { mutableStateOf("") }
    var customSurfaceHex by remember { mutableStateOf("") }
    var translucency by remember { mutableStateOf(true) }
    var glowEnabled by remember { mutableStateOf(true) }
    var useSystemDynamicColors by remember { mutableStateOf(false) }
    var navigationStyle by remember { mutableStateOf(NavigationStyle.FLOATING_GLASS) }
    var terminalTheme by remember { mutableStateOf("Hacker (Soft Green)") }

    LaunchedEffect(appearanceRepository) {
        val saved = withContext(Dispatchers.IO) {
            runCatching {
                appearanceRepository.load(ConnectionsDatabase.DEFAULT_PROFILE_ID)
            }.getOrDefault(AppearanceSettings())
        }
        themeName = saved.themeName.takeIf { name -> AppThemeCatalog.any { it.name == name } }
            ?: AppThemeCatalog.first().name
        themeVariant = runCatching { ThemeVariant.valueOf(saved.themeVariant) }.getOrDefault(ThemeVariant.DARK)
        customAccentHex = saved.customPrimary
        customSecondaryHex = saved.customSecondary
        customTertiaryHex = saved.customTertiary
        customBackgroundHex = saved.customBackground
        customSurfaceHex = saved.customSurface
        translucency = saved.translucency
        glowEnabled = saved.glow
        useSystemDynamicColors = saved.systemDynamicColors
        navigationStyle = runCatching { NavigationStyle.valueOf(saved.navigationStyle) }
            .getOrDefault(NavigationStyle.FLOATING_GLASS)
        appearanceLoaded = true
    }

    LaunchedEffect(
        appearanceLoaded, themeName, themeVariant, customAccentHex, customSecondaryHex,
        customTertiaryHex, customBackgroundHex, customSurfaceHex, translucency, glowEnabled,
        useSystemDynamicColors, navigationStyle
    ) {
        if (!appearanceLoaded) return@LaunchedEffect
        withContext(Dispatchers.IO) {
            appearanceRepository.save(
                ConnectionsDatabase.DEFAULT_PROFILE_ID,
                AppearanceSettings(
                    themeName = themeName,
                    themeVariant = themeVariant.name,
                    customPrimary = customAccentHex,
                    customSecondary = customSecondaryHex,
                    customTertiary = customTertiaryHex,
                    customBackground = customBackgroundHex,
                    customSurface = customSurfaceHex,
                    translucency = translucency,
                    glow = glowEnabled,
                    systemDynamicColors = useSystemDynamicColors,
                    navigationStyle = navigationStyle.name
                )
            )
        }
    }

    val basePalette = appThemePalette(themeName, themeVariant)
    val customPalette = remember(
        themeName, themeVariant, customAccentHex, customSecondaryHex, customTertiaryHex,
        customBackgroundHex, customSurfaceHex
    ) {
        val customValues = listOf(
            customAccentHex, customSecondaryHex, customTertiaryHex, customBackgroundHex, customSurfaceHex
        )
        if (customValues.all(String::isBlank)) null else basePalette.copy(
            primary = normalizedThemeHex(customAccentHex) ?: basePalette.primary,
            secondary = normalizedThemeHex(customSecondaryHex) ?: basePalette.secondary,
            tertiary = normalizedThemeHex(customTertiaryHex) ?: basePalette.tertiary,
            background = normalizedThemeHex(customBackgroundHex) ?: basePalette.background,
            surface = normalizedThemeHex(customSurfaceHex) ?: basePalette.surface,
        )
    }

    fun navigate(target: Page) { if (stack.lastOrNull() != target) stack.add(target) }

    fun disconnectTerminal() {
        terminalQuickKeyModifiers.clearTransients()
        terminalConnectJob?.cancel()
        terminalConnectJob = null
        terminalConnecting = false
        terminalConnectingHostId = null
        hostKeyPrompt?.completion?.complete(false)
        hostKeyPrompt = null
        fidoTransportPrompt?.completion?.complete(null)
        fidoTransportPrompt = null
        fidoPinPrompt?.completion?.complete(null)
        fidoPinPrompt = null
        val previousOutputJob = terminalOutputJob
        terminalOutputJob = null
        val current = terminalSession
        terminalSession = null
        terminalHostId = null
        activePortForwarders = emptyMap()
        portForwardError = null
        terminalStatus = "Disconnected"
        // Cleanup must outlive this composable's remembered scope if the user navigates away
        // immediately after pressing Disconnect.
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            previousOutputJob?.cancelAndJoin()
            runCatching { current?.close() }
        }
    }

    fun isForwardBusy(ruleId: String): Boolean =
        activePortForwarders[ruleId]?.isActive == true ||
            ruleId in startingPortForwardIds || ruleId in stoppingPortForwardIds

    fun startPortForward(rule: SshPortForwardSpec) {
        val activeSession = terminalSession
        if (activeSession == null || terminalHostId != rule.hostId) {
            portForwardError = "Connect to this saved host before starting its forwarding rule."
            return
        }
        if (isForwardBusy(rule.id)) return
        portForwardError = null
        try {
            SshPortForwardPolicy.validate(rule)
        } catch (failure: Exception) {
            portForwardError = failure.message ?: "This forwarding rule is not valid."
            return
        }
        startingPortForwardIds = startingPortForwardIds + rule.id
        scope.launch {
            try {
                val handle = when (rule.type) {
                    SshPortForwardType.LOCAL -> activeSession.startLocalPortForward(
                        rule.bindHost, rule.bindPort, requireNotNull(rule.targetHost), requireNotNull(rule.targetPort),
                    )
                    SshPortForwardType.REMOTE -> activeSession.startRemotePortForward(
                        rule.bindHost, rule.bindPort, requireNotNull(rule.targetHost), requireNotNull(rule.targetPort),
                    )
                    SshPortForwardType.DYNAMIC -> activeSession.startDynamicPortForward(rule.bindHost, rule.bindPort)
                }
                if (terminalSession === activeSession && terminalHostId == rule.hostId) {
                    activePortForwarders = activePortForwarders + (rule.id to handle)
                    portForwardError = null
                } else {
                    handle.stop()
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                if (terminalSession === activeSession && terminalHostId == rule.hostId) {
                    portForwardError = failure.message ?: "Could not start the SSH port forward."
                }
            } finally {
                startingPortForwardIds = startingPortForwardIds - rule.id
            }
        }
    }

    fun stopPortForward(ruleId: String) {
        val activeSession = terminalSession ?: return
        val handle = activePortForwarders[ruleId] ?: return
        if (ruleId in stoppingPortForwardIds) return
        stoppingPortForwardIds = stoppingPortForwardIds + ruleId
        scope.launch {
            try {
                handle.stop()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                if (terminalSession === activeSession) {
                    portForwardError = failure.message ?: "Could not stop the SSH port forward."
                }
            } finally {
                if (activePortForwarders[ruleId] === handle && !handle.isActive) {
                    activePortForwarders = activePortForwarders - ruleId
                }
                stoppingPortForwardIds = stoppingPortForwardIds - ruleId
            }
        }
    }

    fun connectHost(host: HostDraft) {
        terminalQuickKeyModifiers.clearTransients()
        if (terminalConnectJob?.isActive == true) return
        if (terminalSession != null) {
            terminalError = "A terminal session is already active. Disconnect it before connecting to another host."
            navigate(Page.SESSION_TERMINAL)
            return
        }
        selectedHost = host
        selectedHostId = host.id
        terminalHostId = null
        activePortForwarders = emptyMap()
        portForwardError = null
        val previousOutputJob = terminalOutputJob
        terminalOutputJob = null
        terminalError = null
        terminalStatus = "Connecting with ${host.engineId}…"
        terminalConnecting = true
        terminalConnectingHostId = host.id
        navigate(Page.SESSION_TERMINAL)
        terminalConnectJob = scope.launch {
            previousOutputJob?.cancelAndJoin()
            terminalEmulator.clearScreen()
            var credential: SshCredential? = null
            var fidoReference: Fido2CredentialReference? = null
            var openedSession: SshInteractiveSession? = null
            var sessionAwaitingOwnership: SshInteractiveSession? = null
            try {
                check(vaultSession.isUnlocked() && !vaultManager.requiresPassphraseUpgrade) {
                    "Unlock the Vault before connecting with a saved identity."
                }
                val identityId = requireNotNull(host.identityId) {
                    "Assign one Vault identity to this connection before connecting."
                }
                val identity = withContext(Dispatchers.IO) {
                    vaultCredentialStore.listIdentities().firstOrNull { it.id == identityId }
                } ?: error("The selected Vault identity no longer exists. Edit the connection and choose another identity.")
                val engineId = runCatching { SshEngineId.valueOf(host.engineId) }
                    .getOrElse { error("The saved SSH engine selection is invalid. Edit the connection and choose an engine.") }
                credential = when (identity.credentialKind) {
                    VaultCredentialKind.TAILSCALE_SSH -> SshCredential.TailscaleSsh
                    VaultCredentialKind.PASSWORD ->
                        withContext(Dispatchers.IO) {
                            vaultCredentialStore.usePassword(identity.credentialId) { SshCredential.Password(it.clone()) }
                        }
                    VaultCredentialKind.SSH_KEY ->
                        withContext(Dispatchers.IO) {
                            sshKeyVault.usePrivateKey(identity.credentialId) { SshCredential.PrivateKey(it.copyOf()) }
                        }
                    VaultCredentialKind.FIDO2_REFERENCE -> {
                        check(engineId != SshEngineId.MWIEDE_JSCH) {
                            "The mwiede/JSch engine does not support this app's FIDO2 signer. Select cbssh or SSHJ explicitly; no fallback was attempted."
                        }
                        val reference = withContext(Dispatchers.IO) {
                            vaultCredentialStore.loadFido2Credential(identity.credentialId)
                        }
                        fidoReference = reference
                        val transportChoice = CompletableDeferred<YubiKeyTransport?>()
                        withContext(Dispatchers.Main.immediate) {
                            fidoTransportPrompt = FidoTransportPrompt(transportChoice)
                        }
                        val transport = transportChoice.await()
                            ?: error("YubiKey transport selection was cancelled.")
                        withContext(Dispatchers.Main.immediate) { fidoTransportPrompt = null }
                        val foregroundActivity = requireNotNull(activity) {
                            "A foreground activity is required for YubiKey authentication."
                        }
                        val controller = foregroundActivity.yubiKeyFido2Controller
                        SshCredential.Fido2(
                            algorithmName = reference.sshAlgorithm,
                            publicKeyBlob = reference.publicKeyBlob.copyOf(),
                            keyHandle = reference.credentialId.copyOf(),
                            requireUserVerification = reference.requiresUserVerification,
                            cancelSigning = { controller.cancelActiveOperation() },
                        ) { dataToSign ->
                            val pin = if (reference.requiresUserVerification) {
                                val pinChoice = CompletableDeferred<CharArray?>()
                                withContext(Dispatchers.Main.immediate) {
                                    fidoPinPrompt = FidoPinPrompt(pinChoice)
                                }
                                val suppliedPin = pinChoice.await()
                                    ?: error("YubiKey PIN entry was cancelled.")
                                withContext(Dispatchers.Main.immediate) { fidoPinPrompt = null }
                                suppliedPin
                            } else null
                            val signingData = dataToSign.copyOf()
                            try {
                                val signingRequest = OpenSshSecurityKeyRequest(
                                    credential = reference,
                                    dataToSign = signingData,
                                    transport = transport,
                                    requireUserVerification = reference.requiresUserVerification,
                                    pin = pin,
                                )
                                val signature = controller.sign(foregroundActivity, transport, signingRequest)
                                try {
                                    signature.toWireBlob()
                                } finally {
                                    signature.signature.fill(0)
                                }
                            } finally {
                                signingData.fill(0)
                                pin?.fill('\u0000')
                            }
                        }
                    }
                    VaultCredentialKind.PIV_REFERENCE ->
                        error("PIV integration is pending and cannot be used as an SSH identity.")
                }
                val approval = HostKeyApproval { remoteHost, remotePort, algorithm, fingerprint ->
                    val identityForTrust = VaultKnownHostsStore.canonicalHostIdentity(remoteHost, remotePort)
                    when (val decision = withContext(Dispatchers.IO) {
                        knownHostsStore.evaluate(identityForTrust, algorithm, fingerprint)
                    }) {
                        HostKeyTrustDecision.Trusted -> true
                        HostKeyTrustDecision.RejectChangedKey -> {
                            withContext(Dispatchers.Main.immediate) {
                                terminalError = "The server's host key changed. Connection blocked. Verify and replace it through Host key trust after checking the new fingerprint independently."
                            }
                            false
                        }
                        is HostKeyTrustDecision.RequiresUserApproval -> {
                            if (decision.reason == com.surnameservers.ssh.domain.ApprovalReason.IMPORTED_FINGERPRINT_MISMATCH) {
                                withContext(Dispatchers.Main.immediate) {
                                    terminalError = "The observed key differs from the imported fingerprint. Use Host key trust to replace it only after independent verification."
                                }
                                false
                            } else {
                                val pending = CompletableDeferred<Boolean>()
                                withContext(Dispatchers.Main.immediate) {
                                    hostKeyPrompt = HostKeyPrompt(identityForTrust, algorithm, fingerprint, decision.reason.name, pending)
                                }
                                val accepted = pending.await()
                                withContext(Dispatchers.Main.immediate) { hostKeyPrompt = null }
                                if (accepted) {
                                    withContext(Dispatchers.IO) {
                                        knownHostsStore.markVerified(identityForTrust, algorithm, fingerprint, true)
                                    }
                                    true
                                } else {
                                    withContext(Dispatchers.Main.immediate) {
                                        terminalError = "Host key was not approved. Authentication was not attempted."
                                    }
                                    false
                                }
                            }
                        }
                    }
                }
                val request = SshConnectionRequest(
                    host = host.address,
                    port = host.port.toInt(),
                    username = host.username,
                    credential = requireNotNull(credential),
                    hostKeyApproval = approval,
                    requireHybridKex = !host.allowClassicalKex,
                )
                val session = withContext(Dispatchers.IO) {
                    SshEngineFactory.create(engineId).connect(request).also {
                        // If withContext is cancelled while dispatching its result back to Main,
                        // the completed transport still needs an owner that can close it.
                        sessionAwaitingOwnership = it
                    }
                }
                openedSession = session
                sessionAwaitingOwnership = null
                // Authentication is complete. Clear transient credential material before the
                // long-lived interactive shell starts collecting output.
                when (val used = credential) {
                    is SshCredential.Password -> used.value.fill('\u0000')
                    is SshCredential.PrivateKey -> used.pkcs8.fill(0)
                    is SshCredential.Fido2 -> { used.publicKeyBlob.fill(0); used.keyHandle.fill(0) }
                    SshCredential.TailscaleSsh -> Unit
                    null -> Unit
                }
                credential = null
                fidoReference?.clearCredentialHandle()
                fidoReference = null
                terminalSession = session
                terminalHostId = host.id
                terminalConnecting = false
                terminalStatus = "Connected · ${host.username}@${host.address} · ${engineId}"
                val terminalSize = terminalEmulator.dimensions
                launchTerminalIo({ active -> active.resize(terminalSize.columns, terminalSize.rows) })
                val outputJob = scope.launch {
                    try {
                        session.output.collect { chunk ->
                            try {
                                terminalEmulator.writeInput(chunk)
                            } finally {
                                chunk.fill(0)
                            }
                        }
                        if (terminalSession === session) {
                            terminalSession = null
                            terminalHostId = null
                            activePortForwarders = emptyMap()
                            terminalStatus = "Remote shell closed"
                        }
                    } catch (failure: CancellationException) {
                        throw failure
                    } catch (failure: Exception) {
                        if (terminalSession === session) {
                            terminalSession = null
                            terminalHostId = null
                            activePortForwarders = emptyMap()
                            terminalError = failure.message ?: "The remote shell stream failed."
                            terminalStatus = "Connection lost"
                        }
                    } finally {
                        withContext(NonCancellable + Dispatchers.IO) { runCatching { session.close() } }
                        if (terminalHostId == host.id) {
                            terminalHostId = null
                            activePortForwarders = emptyMap()
                        }
                    }
                }
                terminalOutputJob = outputJob
                if (!outputJob.isActive && terminalSession === session) {
                    terminalSession = null
                    terminalStatus = "Terminal output could not start"
                    withContext(NonCancellable + Dispatchers.IO) { runCatching { session.close() } }
                }
            } catch (failure: CancellationException) {
                (openedSession ?: sessionAwaitingOwnership)?.let { failedSession ->
                    if (terminalSession === failedSession) terminalSession = null
                    withContext(NonCancellable + Dispatchers.IO) { runCatching { failedSession.close() } }
                }
                throw failure
            } catch (failure: Exception) {
                (openedSession ?: sessionAwaitingOwnership)?.let { failedSession ->
                    if (terminalSession === failedSession) terminalSession = null
                    withContext(NonCancellable + Dispatchers.IO) { runCatching { failedSession.close() } }
                }
                terminalError = terminalError ?: failure.message ?: "SSH connection failed."
                terminalStatus = "Connection failed"
            } finally {
                terminalConnecting = false
                if (terminalConnectingHostId == host.id) terminalConnectingHostId = null
                if (hostKeyPrompt != null) {
                    hostKeyPrompt?.completion?.complete(false)
                    hostKeyPrompt = null
                }
                fidoTransportPrompt?.completion?.complete(null)
                fidoTransportPrompt = null
                fidoPinPrompt?.completion?.complete(null)
                fidoPinPrompt = null
                terminalConnectJob = null
                fidoReference?.clearCredentialHandle()
                when (val used = credential) {
                    is SshCredential.Password -> used.value.fill('\u0000')
                    is SshCredential.PrivateKey -> used.pkcs8.fill(0)
                    is SshCredential.Fido2 -> { used.publicKeyBlob.fill(0); used.keyHandle.fill(0) }
                    SshCredential.TailscaleSsh -> Unit
                    null -> Unit
                }
            }
        }
    }
    fun openGroup(groupId: String) {
        if (page == Page.GROUP_DETAILS) {
            groupPath.add(groupId)
            stack.add(Page.GROUP_DETAILS)
        } else {
            groupPath.clear()
            groupPath.add(groupId)
            navigate(Page.GROUP_DETAILS)
        }
    }
    fun back() {
        if (stack.size > 1) {
            if (VaultFormNavigationState.hasUnsavedChanges) {
                discardDestination = null
                showDiscardVaultDialog = true
            } else if (page == Page.GROUP_DETAILS) {
                if (groupPath.isNotEmpty()) groupPath.removeAt(groupPath.lastIndex)
                stack.removeAt(stack.lastIndex)
            } else {
                stack.removeAt(stack.lastIndex)
            }
        }
    }
    fun root(target: Page) {
        groupPath.clear()
        stack.clear()
        stack.add(target)
    }
    fun returnToVaultOptions() {
        val vaultRootIndex = stack.indexOfLast { it == Page.VAULT }
        if (vaultRootIndex >= 0) {
            while (stack.lastIndex > vaultRootIndex) stack.removeAt(stack.lastIndex)
        } else {
            if (stack.size > 1) stack.removeAt(stack.lastIndex)
            if (stack.lastOrNull() != Page.VAULT) stack.add(Page.VAULT)
        }
    }
    LaunchedEffect(page, selectedHostId, deletedHostIds) {
        val visibleHostId = selectedHostId
        if (
            stack.lastOrNull() == Page.HOST_DETAILS &&
            visibleHostId != null &&
            visibleHostId in deletedHostIds
        ) {
            deletedHostIds = deletedHostIds - visibleHostId
            selectedHost = null
            selectedHostId = null
            back()
        }
    }
    fun retryHostLoad() {
        scope.launch {
            try {
                reloadHosts()
            } catch (error: CancellationException) {
                throw error
            } catch (_: Exception) {
                // reloadHosts records the failure for the retryable UI state.
            }
        }
    }

    // Keep the submitting editor alive until its database result is known.
    BackHandler(enabled = stack.size > 1 && !showDiscardVaultDialog) {
        if (page == Page.ADD_HOST && savingEditorInstance == editorInstance) {
            Toast.makeText(appContext, "The connection is still saving. Please wait before leaving this editor.", Toast.LENGTH_SHORT).show()
        } else {
            back()
        }
    }

    SshTheme(
        themeName = themeName,
        variant = themeVariant,
        customPalette = customPalette,
        useSystemDynamicColors = useSystemDynamicColors,
        translucentSurfaces = translucency
    ) {
        Scaffold(
            containerColor = MaterialTheme.colorScheme.background.copy(alpha = if (translucency) 0.92f else 1f),
            topBar = {
                if (page != Page.SESSION_TERMINAL || WindowInsets.ime.getBottom(LocalDensity.current) == 0) {
                    TopAppBar(
                        modifier = Modifier.themeGlow(MaterialTheme.colorScheme.primary, glowEnabled),
                        colors = TopAppBarDefaults.topAppBarColors(
                            containerColor = MaterialTheme.colorScheme.surface.copy(alpha = if (translucency) 0.90f else 1f)
                        ),
                        title = {
                            Column {
                                Text(if (page.root) "SSH" else page.title, fontWeight = FontWeight.SemiBold)
                                Text(
                                    if (page.root) "Private by design" else "Local-first · security focused",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        },
                        navigationIcon = {
                            if (!page.root) IconButton(
                                enabled = !(page == Page.ADD_HOST && savingEditorInstance == editorInstance),
                                onClick = ::back
                            ) {
                                Icon(Icons.Outlined.ArrowBack, contentDescription = "Back")
                            }
                        },
                        actions = {
                            if (identityRecoveryError != null && identityRecoveryDismissed && vaultUnlocked) {
                                TextButton(
                                    onClick = { recoverPendingIdentityAssignments() },
                                    enabled = !identityRecoveryInProgress,
                                ) {
                                    Text(if (identityRecoveryInProgress) "Recovering…" else "Retry recovery")
                                }
                            }
                            if (page.root) IconButton(onClick = { navigate(Page.SETTINGS) }) {
                                Icon(Icons.Outlined.Settings, contentDescription = "Settings")
                            } else IconButton(onClick = {
                                if (VaultFormNavigationState.hasUnsavedChanges) {
                                    discardDestination = Page.ABOUT
                                    showDiscardVaultDialog = true
                                } else {
                                    navigate(Page.ABOUT)
                                }
                            }) {
                                Icon(Icons.Outlined.HelpOutline, contentDescription = "About")
                            }
                        },
                    )
                }
            },
            bottomBar = {
                if (page.root) {
                    val barColor = MaterialTheme.colorScheme.surface.copy(alpha = if (translucency) 0.88f else 1f)
                    if (navigationStyle == NavigationStyle.FLOATING_GLASS) {
                        val navShape = RoundedCornerShape(28.dp)
                        Box(
                            Modifier.fillMaxWidth()
                                .padding(horizontal = 14.dp, vertical = 8.dp)
                                .shadow(18.dp, navShape)
                                .clip(navShape)
                                .themeGlow(MaterialTheme.colorScheme.primary, glowEnabled)
                        ) {
                            NavigationBar(containerColor = barColor, tonalElevation = 0.dp) {
                                RootNavigationItems(page, navigationStyle, vaultUnlocked, ::root)
                            }
                        }
                    } else {
                        NavigationBar(
                            modifier = Modifier,
                            containerColor = barColor,
                            tonalElevation = if (glowEnabled) 5.dp else 0.dp
                        ) {
                            RootNavigationItems(page, navigationStyle, vaultUnlocked, ::root)
                        }
                    }
                }
            }
        ) { padding ->
            when (page) {
                Page.CONNECTIONS -> ConnectionsPage(
                    hosts = hosts,
                    isLoading = !hostsLoaded && hostsLoadError == null,
                    loadError = hostsLoadError,
                    onRetry = ::retryHostLoad,
                    onAdd = { editingHost = null; editingHostId = null; editorInstance += 1; navigate(Page.ADD_HOST) },
                    onGroups = { navigate(Page.GROUPS) },
                    onHost = { selectedHost = it; selectedHostId = it.id; navigate(Page.HOST_DETAILS) },
                    modifier = Modifier.padding(padding)
                )
                Page.ACTIVE -> SimplePage(
                    "Active sessions",
                    "Active-session inventory is still being built. Start a live shell from a saved connection; nothing reconnects automatically.",
                    listOf(
                        NavItem("Session history", "Review previous session activity · preview", Page.SESSION_HISTORY),
                        NavItem("Session preferences", "Reconnect policy and terminal behavior", Page.SESSION_PREFERENCES),
                    ),
                    ::navigate,
                    Modifier.padding(padding)
                )
                Page.RESERVED -> SimplePage(
                    "Tools & workspace",
                    "Additional SSH workflows. These destinations are navigable previews until their underlying transport and file operations are implemented.",
                    listOf(
                        // File-transfer destinations are intentionally hidden until that milestone is resumed.
                        NavItem("Tunnels & forwarding", "Local, remote, and dynamic forwarding", Page.TUNNELS),
                        NavItem("Command library", "Saved commands and reusable snippets", Page.COMMAND_LIBRARY),
                        NavItem("Remote editor", "Edit existing remote files", Page.EDITOR),
                        NavItem("Backup & transfer", "Encrypted local export and import", Page.BACKUP),
                    ),
                    ::navigate,
                    Modifier.padding(padding)
                )
                Page.VAULT -> VaultGate(ConnectionsDatabase.DEFAULT_PROFILE_ID, Modifier.padding(padding), onUnlocked = ::returnToVaultOptions) { childModifier ->
                    VaultPage(ConnectionsDatabase.DEFAULT_PROFILE_ID, ::navigate, childModifier)
                }
                Page.ADD_HOST -> if (editingHostId != null && editingHost == null) {
                    HostRouteLoadingPage(
                        title = "Edit connection",
                        isLoading = !hostsLoaded,
                        loadError = hostsLoadError,
                        onRetry = ::retryHostLoad,
                        modifier = Modifier.padding(padding),
                    )
                } else AddHostPage(
                    initialHost = editingHost,
                    isSaving = savingEditorInstance == editorInstance,
                    onUnlockVault = { navigate(Page.VAULT) },
                    onDraftChange = { editingHost = it },
                    onCancel = { editingHost = null; editingHostId = null; editorInstance += 1; back() },
                    onSave = { draft ->
                        if (savingEditorInstance != editorInstance) {
                            val submittedEditorInstance = editorInstance
                            editingHost = draft
                            editingHostId = draft.id
                            savingEditorInstance = submittedEditorInstance
                            scope.launch {
                                try {
                                    val environment = HostEnvironment.valueOf(draft.environment.uppercase())
                                    val saved = withContext(Dispatchers.IO) {
                                        connectionsRepository.saveHost(
                                            name = draft.name, address = draft.address, username = draft.username,
                                            port = draft.port, environment = environment,
                                            identityId = draft.identityId,
                                            engineId = draft.engineId,
                                            allowClassicalKex = draft.allowClassicalKex,
                                            hostId = draft.id,
                                            identityAssignmentExplicitlyChanged = draft.identityAssignmentExplicitlyChanged,
                                            identityExists = { identityId ->
                                                vaultCredentialStore.listIdentities().any { it.id == identityId }
                                            },
                                        ).getOrThrow()
                                    }
                                    val savedDraft = saved.toHostDraft()
                                    // Publish the committed record before refreshing. If the read fails,
                                    // the stale inventory must not make this saved editor look deleted.
                                    hostsRefreshGeneration += 1
                                    hosts.removeAll { it.id == savedDraft.id }
                                    hosts.add(savedDraft)
                                    if (editorInstance == submittedEditorInstance && Page.ADD_HOST in stack) {
                                        selectedHost = savedDraft
                                        selectedHostId = savedDraft.id
                                        editingHost = savedDraft
                                        editingHostId = savedDraft.id
                                    }
                                    val refreshFailure = try {
                                        reloadHosts()
                                        null
                                    } catch (error: Exception) {
                                        if (error is CancellationException) throw error
                                        error
                                    }
                                    if (editorInstance == submittedEditorInstance && Page.ADD_HOST in stack) {
                                        if (refreshFailure != null) {
                                            Toast.makeText(appContext, "Connection saved, but the list could not refresh. Retry the save to update the existing host.", Toast.LENGTH_LONG).show()
                                        } else if (stack.lastOrNull() == Page.ADD_HOST) {
                                            editingHost = null
                                            editingHostId = null
                                            back()
                                        } else {
                                            completedEditorInstance = submittedEditorInstance
                                        }
                                    }
                                } catch (error: Exception) {
                                    if (error is CancellationException) throw error
                                    if (editorInstance == submittedEditorInstance) {
                                        Toast.makeText(appContext, error.message ?: "Could not save connection.", Toast.LENGTH_LONG).show()
                                    }
                                } finally {
                                    if (savingEditorInstance == submittedEditorInstance) savingEditorInstance = null
                                }
                            }
                        }
                    },
                    modifier = Modifier.padding(padding)
                )
                Page.HOST_DETAILS -> if (selectedHost == null) {
                    HostRouteLoadingPage(
                        title = "Connection details",
                        isLoading = !hostsLoaded,
                        loadError = hostsLoadError,
                        onRetry = ::retryHostLoad,
                        modifier = Modifier.padding(padding),
                    )
                } else HostDetailsPage(
                    host = selectedHost,
                    onEdit = { editingHost = selectedHost; editingHostId = selectedHost?.id; editorInstance += 1; navigate(Page.ADD_HOST) },
                    onTrust = { navigate(Page.HOST_TRUST) },
                    onTerminal = { navigate(Page.HOST_TERMINAL) },
                    onConnect = { selectedHost?.let(::connectHost) },
                    onTunnels = { navigate(Page.HOST_TUNNELS) },
                    onHealth = { navigate(Page.HOST_HEALTH) },
                    onDelete = {
                        val hostId = selectedHost?.id
                        if (hostId != null) scope.launch {
                            try {
                                withContext(Dispatchers.IO) { connectionsRepository.deleteHost(hostId) }
                                // A deleted host must not leave its authenticated SSH transport or
                                // any session-owned local, remote, or SOCKS listeners running.
                                if (terminalHostId == hostId || terminalConnectingHostId == hostId) disconnectTerminal()
                                hostsRefreshGeneration += 1
                                hosts.removeAll { it.id == hostId }
                                deletedHostIds = deletedHostIds + hostId
                                try {
                                    reloadHosts()
                                } catch (error: CancellationException) {
                                    throw error
                                } catch (error: Exception) {
                                    Toast.makeText(appContext, error.message ?: "Connection removed, but the list could not refresh.", Toast.LENGTH_LONG).show()
                                }
                            } catch (error: Exception) {
                                if (error is CancellationException) throw error
                                Toast.makeText(appContext, error.message ?: "Could not remove connection.", Toast.LENGTH_LONG).show()
                            }
                        }
                    },
                    modifier = Modifier.padding(padding)
                )
                Page.GROUPS -> GroupsPage(connectionsRepository, hosts.toList(), ::openGroup, Modifier.padding(padding))
                Page.GROUP_DETAILS -> GroupDetailPage(
                    repository = connectionsRepository,
                    hosts = hosts.toList(),
                    groupId = groupPath.lastOrNull(),
                    onOpenGroup = ::openGroup,
                    onOpenHost = { host ->
                        selectedHost = host
                        selectedHostId = host.id
                        navigate(Page.HOST_DETAILS)
                    },
                    modifier = Modifier.padding(padding)
                )
                Page.SETTINGS -> SettingsPage(::navigate, themeName, themeVariant, navigationStyle, useSystemDynamicColors, Modifier.padding(padding))
                Page.LICENSES -> LicensesPage(Modifier.padding(padding))
                Page.APPEARANCE -> AppearancePage(
                    themeName, themeVariant, navigationStyle, translucency, glowEnabled, useSystemDynamicColors,
                    onTheme = { navigate(Page.THEMES) },
                    onCustom = { navigate(Page.CUSTOM_THEME) },
                    onNavigation = { navigate(Page.NAVIGATION_THEME) },
                    onTranslucency = { translucency = it },
                    onGlow = { glowEnabled = it },
                    onSystemDynamic = { useSystemDynamicColors = it },
                    modifier = Modifier.padding(padding)
                )
                Page.THEMES -> ThemeCatalogPage(themeName, themeVariant, onSelect = { name, variant ->
                    themeName = name
                    themeVariant = variant
                    customAccentHex = ""
                    customSecondaryHex = ""
                    customTertiaryHex = ""
                    customBackgroundHex = ""
                    customSurfaceHex = ""
                    useSystemDynamicColors = false
                }, modifier = Modifier.padding(padding))
                Page.CUSTOM_THEME -> CustomThemePage(
                    customAccentHex, customSecondaryHex, customTertiaryHex, customBackgroundHex, customSurfaceHex,
                    onChange = { field, value ->
                        useSystemDynamicColors = false
                        when (field) {
                            "primary" -> customAccentHex = value
                            "secondary" -> customSecondaryHex = value
                            "tertiary" -> customTertiaryHex = value
                            "background" -> customBackgroundHex = value
                            "surface" -> customSurfaceHex = value
                        }
                    },
                    modifier = Modifier.padding(padding)
                )
                Page.NAVIGATION_THEME -> NavigationThemePage(
                    selected = navigationStyle,
                    onSelect = { navigationStyle = it },
                    modifier = Modifier.padding(padding)
                )
                Page.TERMINAL_APPEARANCE -> TerminalAppearancePage(terminalTheme, onSelect = { terminalTheme = it }, modifier = Modifier.padding(padding))
                Page.QUICK_KEYBOARD -> QuickKeyboardPage(
                    enabled = quickKeyboardEnabled,
                    onEnabledChange = { quickKeyboardEnabled = it },
                    modifier = Modifier.padding(padding),
                )
                Page.COMMAND_LIBRARY -> CommandLibraryPage(::navigate, Modifier.padding(padding))
                Page.EDITOR -> EditorPage(Modifier.padding(padding))
                Page.BACKUP -> BackupPage(Modifier.padding(padding))
                Page.SECURITY_AUDIT -> SecurityAuditPage(::navigate, Modifier.padding(padding))
                Page.VAULT_KEYS -> VaultGate(
                    ConnectionsDatabase.DEFAULT_PROFILE_ID,
                    Modifier.padding(padding),
                    onUnlocked = ::returnToVaultOptions,
                ) { childModifier ->
                    SshKeysPage(
                        modifier = childModifier,
                        pendingPrivateKeyUri = pendingPrivateKeyUri,
                        pendingPublicKeyUri = pendingPublicKeyUri,
                        pendingImportLabel = pendingImportLabel,
                        onPickImportFiles = { label ->
                            pendingImportState.importLabel.value = label
                            pendingImportState.privateKeyUri.value = null
                            pendingImportState.publicKeyUri.value = null
                            privateKeyImportPicker.launch(arrayOf("application/octet-stream", "application/x-pem-file", "*/*"))
                        },
                        onImportConsumed = {
                            pendingImportState.privateKeyUri.value = null
                            pendingImportState.publicKeyUri.value = null
                            pendingImportState.importLabel.value = ""
                        },
                    )
                }
                Page.VAULT_PASSWORDS -> VaultGate(
                    ConnectionsDatabase.DEFAULT_PROFILE_ID,
                    Modifier.padding(padding),
                    onUnlocked = ::returnToVaultOptions,
                ) { childModifier ->
                    VaultPasswordsPage(ConnectionsDatabase.DEFAULT_PROFILE_ID, childModifier)
                }
                Page.VAULT_IDENTITIES -> VaultGate(
                    ConnectionsDatabase.DEFAULT_PROFILE_ID,
                    Modifier.padding(padding),
                    onUnlocked = ::returnToVaultOptions,
                ) { childModifier ->
                    VaultIdentitiesPage(ConnectionsDatabase.DEFAULT_PROFILE_ID, childModifier)
                }
                Page.VAULT_ACCESS -> VaultGate(
                    ConnectionsDatabase.DEFAULT_PROFILE_ID,
                    Modifier.padding(padding),
                    onUnlocked = ::returnToVaultOptions,
                ) { childModifier ->
                    VaultAccessPage(ConnectionsDatabase.DEFAULT_PROFILE_ID, childModifier)
                }
                Page.HOST_TRUST -> VaultGate(
                    ConnectionsDatabase.DEFAULT_PROFILE_ID,
                    Modifier.padding(padding),
                    onUnlocked = ::returnToVaultOptions,
                ) { childModifier ->
                    VaultKnownHostsPage(ConnectionsDatabase.DEFAULT_PROFILE_ID, childModifier)
                }
                Page.HOST_TERMINAL -> NavigationPlaceholderPage(
                    "Terminal preferences",
                    "Preferences scoped to this saved host. The host inherits global defaults until you choose overrides.",
                    "Settings preview · no terminal session is started.",
                    listOf(
                        NavItem("Global terminal appearance", "Choose a terminal color palette", Page.TERMINAL_APPEARANCE),
                        NavItem("Quick keyboard", "Modifier keys and navigation shortcuts", Page.QUICK_KEYBOARD),
                        NavItem("Session preferences", "Reconnect and keepalive behavior", Page.SESSION_PREFERENCES),
                    ),
                    ::navigate,
                    Modifier.padding(padding)
                )
                Page.HOST_TUNNELS -> PortForwardingPage(
                    repository = portForwardRepository,
                    hostId = selectedHostId,
                    hostName = selectedHost?.name,
                    activeSessionHostId = terminalHostId,
                    startingIds = startingPortForwardIds,
                    stoppingIds = stoppingPortForwardIds,
                    isForwardBusy = ::isForwardBusy,
                    activeHandles = activePortForwarders,
                    onChooseHost = { root(Page.CONNECTIONS) },
                    onStart = ::startPortForward,
                    onStop = ::stopPortForward,
                    onConnect = { selectedHost?.let(::connectHost) },
                    externalError = portForwardError,
                    modifier = Modifier.padding(padding),
                )
                Page.HOST_HEALTH -> NavigationPlaceholderPage(
                    "Connection health",
                    "Diagnostics and health policy for this saved host.",
                    "Preview only · no network probes are sent.",
                    listOf(
                        NavItem("Timeout policy", "Connection and authentication timeouts", Page.SESSION_PREFERENCES),
                        NavItem("Host key trust", "Review verified fingerprints", Page.HOST_TRUST),
                    ),
                    ::navigate,
                    Modifier.padding(padding)
                )
                Page.SESSION_HISTORY -> NavigationPlaceholderPage(
                    "Session history",
                    "Previous SSH sessions will be listed here after transport integration.",
                    "No session history is fabricated or stored by this preview.",
                    listOf(NavItem("Session details", "Example detail screen and event timeline", Page.SESSION_DETAIL)),
                    ::navigate,
                    Modifier.padding(padding)
                )
                Page.SESSION_DETAIL -> NavigationPlaceholderPage(
                    "Session details",
                    "A session detail view will show its host, identity reference, timestamps, exit status, and user-visible events.",
                    "Sample session · not a real connection.",
                    listOf(
                        NavItem("Terminal", "Terminal screen layout preview", Page.SESSION_TERMINAL),
                        NavItem("Session preferences", "Reconnect and keepalive policy", Page.SESSION_PREFERENCES),
                    ),
                    ::navigate,
                    Modifier.padding(padding)
                )
                Page.SESSION_TERMINAL -> TerminalPage(
                    host = selectedHost,
                    status = terminalStatus,
                    error = terminalError,
                    isConnected = terminalSession != null,
                    isConnecting = terminalConnecting,
                    terminalEmulator = terminalEmulator,
                    quickKeyboardEnabled = quickKeyboardEnabled,
                    quickKeyModifiers = terminalQuickKeyModifiers,
                    onConnect = { selectedHost?.let(::connectHost) },
                    onDisconnect = ::disconnectTerminal,
                    modifier = Modifier.padding(padding),
                )
                Page.SESSION_PREFERENCES -> NavigationPlaceholderPage(
                    "Session preferences",
                    "Defaults for future SSH sessions. Automatic reconnect remains disabled by design.",
                    "Local preference preview · values are not persisted yet.",
                    listOf(
                        NavItem("Terminal appearance", "Choose a terminal palette", Page.TERMINAL_APPEARANCE),
                        NavItem("Quick keyboard", "Configure modifier and navigation keys", Page.QUICK_KEYBOARD),
                    ),
                    ::navigate,
                    Modifier.padding(padding)
                )
                // Deferred file-transfer previews are retained but intentionally unreachable from app navigation.
                Page.SFTP -> SimplePage(
                    "SFTP",
                    "Secure file transfer will use the authenticated SSH transport. These destinations are navigation previews only.",
                    listOf(
                        NavItem("Remote files", "Browse a remote directory", Page.SFTP_BROWSER),
                        NavItem("Transfer queue", "Review pending and completed transfers", Page.SFTP_QUEUE),
                    ),
                    ::navigate,
                    Modifier.padding(padding)
                )
                Page.SFTP_BROWSER -> NavigationPlaceholderPage(
                    "Remote files",
                    "A remote directory browser will appear here after SFTP transport is integrated.",
                    "Disconnected · no remote filesystem has been accessed.",
                    listOf(
                        NavItem("Example file details", "Preview metadata and safe file actions", Page.SFTP_FILE_DETAILS),
                        NavItem("Transfer queue", "View queued transfers", Page.SFTP_QUEUE),
                    ),
                    ::navigate,
                    Modifier.padding(padding)
                )
                Page.SFTP_FILE_DETAILS -> NavigationPlaceholderPage(
                    "File details",
                    "File metadata, permissions, ownership, and timestamps will be displayed here.",
                    "Example only · no remote file is selected.",
                    listOf(
                        NavItem("Remote files", "Return to the directory browser", Page.SFTP_BROWSER),
                        NavItem("Transfer queue", "Review transfer activity", Page.SFTP_QUEUE),
                    ),
                    ::navigate,
                    Modifier.padding(padding)
                )
                Page.SFTP_QUEUE -> NavigationPlaceholderPage(
                    "Transfer queue",
                    "Uploads and downloads will be listed with explicit progress, cancellation, and retry controls.",
                    "No transfers are running.",
                    listOf(
                        NavItem("Remote files", "Browse files", Page.SFTP_BROWSER),
                        NavItem("SFTP overview", "Return to SFTP tools", Page.SFTP),
                    ),
                    ::navigate,
                    Modifier.padding(padding)
                )
                Page.TUNNELS, Page.TUNNEL_CREATE, Page.TUNNEL_DETAILS -> PortForwardingPage(
                    repository = portForwardRepository,
                    hostId = selectedHostId,
                    hostName = selectedHost?.name,
                    activeSessionHostId = terminalHostId,
                    startingIds = startingPortForwardIds,
                    stoppingIds = stoppingPortForwardIds,
                    isForwardBusy = ::isForwardBusy,
                    activeHandles = activePortForwarders,
                    onChooseHost = { root(Page.CONNECTIONS) },
                    onStart = ::startPortForward,
                    onStop = ::stopPortForward,
                    onConnect = { selectedHost?.let(::connectHost) },
                    externalError = portForwardError,
                    modifier = Modifier.padding(padding),
                )
                Page.NETWORK_SETTINGS -> NavigationPlaceholderPage(
                    "Network settings",
                    "Network policy for future SSH transports. No network behavior is changed by these preview controls.",
                    "Local-only preview · no sockets are opened.",
                    listOf(NavItem("Tunnels & forwarding", "Review explicit forwarding rules", Page.TUNNELS)),
                    ::navigate,
                    Modifier.padding(padding)
                )
                Page.PRIVACY_SETTINGS -> NavigationPlaceholderPage(
                    "Privacy",
                    "SSH is designed to remain local-first with no mandatory account, telemetry, advertising, tracking, or cloud synchronization.",
                    "Informational preview · no background collection is introduced.",
                    listOf(NavItem("Security audit", "Review security capabilities and integration status", Page.SECURITY_AUDIT)),
                    ::navigate,
                    Modifier.padding(padding)
                )
                Page.DATA_SETTINGS -> NavigationPlaceholderPage(
                    "Data & storage",
                    "Review local data categories and encrypted export options.",
                    "Storage usage and automated cleanup are not yet measured.",
                    listOf(
                        NavItem("Backup & transfer", "Encrypted local export and import", Page.BACKUP),
                        NavItem("Vault access", "Review vault session and access controls", Page.VAULT_ACCESS),
                    ),
                    ::navigate,
                    Modifier.padding(padding)
                )
                Page.COMMAND_CATEGORIES -> SimplePage(
                    "Command categories",
                    "Browse curated command groups. Examples are inert text and never execute automatically.",
                    listOf(
                        NavItem("System inspection", "Read-only system information examples", Page.COMMAND_DETAIL),
                        NavItem("Storage and files", "Disk and filesystem examples", Page.COMMAND_DETAIL),
                        NavItem("Network diagnostics", "Socket and route inspection examples", Page.COMMAND_DETAIL),
                    ),
                    ::navigate,
                    Modifier.padding(padding)
                )
                Page.COMMAND_DETAIL -> NavigationPlaceholderPage(
                    "Command examples",
                    "Read-only shell examples for review before explicit insertion into a future terminal.",
                    "Preview only · commands are never executed from this screen.",
                    listOf(
                        NavItem("Edit command", "Preview command metadata and text", Page.COMMAND_EDITOR),
                        NavItem("Terminal preview", "See where an inserted command would appear", Page.SESSION_TERMINAL),
                    ),
                    ::navigate,
                    Modifier.padding(padding)
                )
                Page.COMMAND_EDITOR -> NavigationPlaceholderPage(
                    "Edit command",
                    "Command title, category, description, and command text will be editable here.",
                    "Preview only · changes are not saved.",
                    listOf(
                        NavItem("Command details", "Return to command information", Page.COMMAND_DETAIL),
                        NavItem("Command library", "Return to saved commands", Page.COMMAND_LIBRARY),
                    ),
                    ::navigate,
                    Modifier.padding(padding)
                )
                Page.ABOUT -> AboutPage(::navigate, Modifier.padding(padding))
            }
        }
        if (identityRecoveryError != null && !identityRecoveryDismissed) {
            AlertDialog(
                onDismissRequest = { identityRecoveryDismissed = true },
                title = { Text("Vault recovery needs attention") },
                text = {
                    Text(
                        identityRecoveryError.orEmpty() +
                            "\n\nSaved host assignments may remain unavailable until recovery succeeds. Retry while the Vault is unlocked."
                    )
                },
                confirmButton = {
                    Button(
                        onClick = { recoverPendingIdentityAssignments() },
                        enabled = vaultUnlocked && !identityRecoveryInProgress,
                    ) {
                        Text(if (identityRecoveryInProgress) "Recovering…" else "Retry recovery")
                    }
                },
                dismissButton = {
                    TextButton(onClick = { identityRecoveryDismissed = true }) { Text("Later") }
                },
            )
        }
        if (showDiscardVaultDialog) {
            AlertDialog(
                onDismissRequest = {
                    showDiscardVaultDialog = false
                    discardDestination = null
                },
                title = { Text("Discard unsaved changes?") },
                text = { Text("Your unsaved vault form entries will be discarded. Password drafts are not saved outside this screen.") },
                confirmButton = {
                    TextButton(onClick = {
                        showDiscardVaultDialog = false
                        VaultFormNavigationState.clear()
                        val destination = discardDestination
                        discardDestination = null
                        if (destination != null) navigate(destination) else back()
                    }) { Text("Discard") }
                },
                dismissButton = {
                    TextButton(onClick = {
                        showDiscardVaultDialog = false
                        discardDestination = null
                    }) { Text("Keep editing") }
                },
            )
        }
    }
    hostKeyPrompt?.let { prompt ->
        HostKeyApprovalDialog(
            prompt = prompt,
            onApprove = {
                prompt.completion.complete(true)
                hostKeyPrompt = null
            },
            onReject = {
                prompt.completion.complete(false)
                hostKeyPrompt = null
            },
        )
    }
    fidoTransportPrompt?.let { prompt ->
        FidoTransportDialog(
            prompt = prompt,
            onSelect = { transport ->
                prompt.completion.complete(transport)
                fidoTransportPrompt = null
            },
            onCancel = {
                prompt.completion.complete(null)
                fidoTransportPrompt = null
            },
        )
    }
    fidoPinPrompt?.let { prompt ->
        FidoPinDialog(
            prompt = prompt,
            onSubmit = { pin ->
                if (!prompt.completion.complete(pin)) pin.fill('\u0000')
                fidoPinPrompt = null
            },
            onCancel = {
                prompt.completion.complete(null)
                fidoPinPrompt = null
            },
        )
    }
}

@Composable
private fun RowScope.RootNavigationItems(
    page: Page,
    style: NavigationStyle,
    vaultUnlocked: Boolean,
    onSelect: (Page) -> Unit
) {
    listOf(Page.CONNECTIONS, Page.ACTIVE, Page.RESERVED, Page.VAULT).forEach { item ->
        val selected = page == item
        Column(
            modifier = Modifier.weight(1f).heightIn(min = 64.dp)
                .clip(RoundedCornerShape(22.dp))
                .background(if (selected) MaterialTheme.colorScheme.secondaryContainer else Color.Transparent)
                .clickable(role = Role.Tab) { onSelect(item) }
                .semantics { this.selected = selected }
                .padding(horizontal = 4.dp, vertical = 6.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Icon(
                imageVector = when (item) {
                    Page.CONNECTIONS -> Icons.Outlined.Terminal
                    Page.ACTIVE -> Icons.Outlined.Bolt
                    Page.RESERVED -> Icons.Outlined.MoreHoriz
                    else -> Icons.Outlined.Lock
                },
                contentDescription = if (item == Page.VAULT && !vaultUnlocked) "Unlock" else item.title,
                tint = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(22.dp)
            )
            if (style != NavigationStyle.COMPACT || (item == Page.VAULT && !vaultUnlocked)) {
                Text(
                    if (item == Page.VAULT && !vaultUnlocked) "Unlock" else item.title,
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                    color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

@Composable
private fun ConnectionsPage(
    hosts: List<HostDraft>,
    isLoading: Boolean,
    loadError: String?,
    onRetry: () -> Unit,
    onAdd: () -> Unit,
    onGroups: () -> Unit,
    onHost: (HostDraft) -> Unit,
    modifier: Modifier = Modifier
) {
    LazyColumn(modifier.fillMaxSize(), contentPadding = PaddingValues(start = 20.dp, top = 20.dp, end = 20.dp, bottom = 112.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        item { PageIntro("Your connections", "Saved hosts and groups. Assign a Vault identity before connecting.") }
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                FilledTonalButton(
                    onClick = onAdd,
                    enabled = !isLoading && loadError == null,
                    modifier = Modifier.weight(1f)
                ) { Icon(Icons.Outlined.Add, null); Text(" Add host") }
                OutlinedButton(onClick = onGroups, modifier = Modifier.weight(1f)) { Icon(Icons.Outlined.Group, null); Text(" Groups") }
            }
        }
        if (hosts.isEmpty()) {
            item {
                when {
                    loadError != null -> Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        InfoCard("Connections could not be loaded", loadError)
                        OutlinedButton(onClick = onRetry, modifier = Modifier.fillMaxWidth()) { Text("Retry loading connections") }
                    }
                    isLoading -> Text("Loading saved connections…", color = MaterialTheme.colorScheme.onSurfaceVariant)
                    else -> EmptyCard("No connections yet", "Add a host to begin building your connection library.", Icons.Outlined.Terminal, onAdd)
                }
            }
        } else {
            if (loadError != null) item {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Could not refresh connections: $loadError", Modifier.weight(1f), color = MaterialTheme.colorScheme.error)
                    TextButton(onClick = onRetry) { Text("Retry") }
                }
            }
            items(hosts) { host ->
                Card(onClick = { onHost(host) }) {
                    Row(Modifier.fillMaxWidth().padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Outlined.Terminal, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(30.dp))
                        Column(Modifier.weight(1f).padding(start = 12.dp)) {
                            Text(host.name, fontWeight = FontWeight.SemiBold)
                            Text("${host.username}@${host.address}:${host.port}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Text("${host.environment} · ${host.group}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.tertiary)
                        }
                        Text("Saved", color = MaterialTheme.colorScheme.tertiary, style = MaterialTheme.typography.labelSmall)
                        Icon(Icons.Outlined.ChevronRight, null)
                    }
                }
            }
        }
        item {
            Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer)) {
                Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Outlined.Shield, null)
                        Text("Security by default", Modifier.padding(start = 8.dp), fontWeight = FontWeight.SemiBold)
                    }
                    Text("Ed25519 · YubiKey FIDO2 · hybrid post-quantum key exchange", style = MaterialTheme.typography.titleMedium)
                    Text("Three SSH transports and a live shell path are integrated experimentally. Build, server interoperability, and hardware acceptance are still required before release.", style = MaterialTheme.typography.bodySmall)
                }
            }
        }
        item { Caption("Connections are stored locally. Network activity starts only when you tap Connect; strict host-key verification runs before authentication.") }
    }
}

@Composable
private fun AddHostPage(
    initialHost: HostDraft?,
    isSaving: Boolean,
    onCancel: () -> Unit,
    onSave: (HostDraft) -> Unit,
    onUnlockVault: () -> Unit,
    onDraftChange: (HostDraft) -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val profileId = ConnectionsDatabase.DEFAULT_PROFILE_ID
    val credentialStore = remember(context) { VaultCredentialStore(context, profileId) }
    val vaultSession = remember(profileId) { VaultSessionRegistry.forProfile(profileId) }
    val vaultManager = remember(context, profileId) { VaultKeyManager(context, profileId) }
    val vaultUnlocked by androidx.compose.runtime.produceState(
        vaultSession.isUnlocked() && !vaultManager.requiresPassphraseUpgrade,
        vaultSession,
        vaultManager,
    ) {
        while (true) {
            value = vaultSession.isUnlocked() && !vaultManager.requiresPassphraseUpgrade
            kotlinx.coroutines.delay(500)
        }
    }
    var identities by remember { mutableStateOf(emptyList<VaultIdentitySummary>()) }
    var identityId by remember(initialHost) { mutableStateOf(initialHost?.identityId) }
    var identityAssignmentExplicitlyChanged by remember(initialHost) {
        mutableStateOf(initialHost?.identityAssignmentExplicitlyChanged ?: false)
    }
    var engineId by remember(initialHost) { mutableStateOf(initialHost?.engineId ?: "CBSSH") }
    var allowClassicalKex by remember(initialHost) { mutableStateOf(initialHost?.allowClassicalKex ?: false) }
    var engineMenuExpanded by remember(initialHost) { mutableStateOf(false) }
    var identityMenuExpanded by remember { mutableStateOf(false) }
    var name by remember(initialHost) { mutableStateOf(initialHost?.name.orEmpty()) }
    var address by remember(initialHost) { mutableStateOf(initialHost?.address.orEmpty()) }
    var username by remember(initialHost) { mutableStateOf(initialHost?.username.orEmpty()) }
    var port by remember(initialHost) { mutableStateOf(initialHost?.port ?: "22") }
    var environment by remember(initialHost) { mutableStateOf(initialHost?.environment ?: "Personal") }

    LaunchedEffect(vaultUnlocked) {
        identities = if (vaultUnlocked) {
            withContext(Dispatchers.IO) {
                try {
                    credentialStore.listIdentities()
                } catch (failure: Exception) {
                    if (failure is kotlinx.coroutines.CancellationException) throw failure
                    emptyList()
                }
            }
        } else {
            emptyList()
        }
    }

    val selectedIdentity = identities.firstOrNull { it.id == identityId }
    val identityLabel = selectedIdentity?.label ?: when {
        identityId == null -> "No identity selected"
        vaultUnlocked -> "Saved identity unavailable"
        else -> "Identity saved · unlock vault to view"
    }
    fun currentDraft() = HostDraft(
        name = name.trim(),
        address = address.trim(),
        username = username.trim(),
        port = port,
        group = "Managed in Groups",
        environment = environment,
        identity = identityLabel,
        id = initialHost?.id,
        identityId = identityId,
        engineId = engineId,
        allowClassicalKex = allowClassicalKex,
        identityAssignmentExplicitlyChanged = identityAssignmentExplicitlyChanged,
    )
    val validation = ConnectionValidator.validate(name, address, username, port)
    val validationError = validation as? HostValidationResult.Invalid
    val nameError = validationError?.takeIf { it.field == HostValidationResult.Field.NAME }?.reason
    val addressError = validationError?.takeIf { it.field == HostValidationResult.Field.ADDRESS }?.reason
    val usernameError = validationError?.takeIf { it.field == HostValidationResult.Field.USERNAME }?.reason
    val portError = validationError?.takeIf { it.field == HostValidationResult.Field.PORT }?.reason
    val validHost = validation is HostValidationResult.Valid
    val engineKnown = engineId in setOf("CBSSH", "SSHJ", "MWIEDE_JSCH")
    LazyColumn(
        modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 20.dp, top = 20.dp, end = 20.dp, bottom = 112.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item { PageIntro("New connection", "Define the destination, select one Vault identity, and choose the SSH engine. Network access starts only from the saved connection's Connect action.") }
        item { OutlinedTextField(name, { name = it }, label = { Text("Connection name") }, modifier = Modifier.fillMaxWidth(), singleLine = true, enabled = !isSaving, isError = nameError != null, supportingText = { nameError?.let { Text(it) } }) }
        item { OutlinedTextField(address, { address = it }, label = { Text("Hostname or IP address") }, modifier = Modifier.fillMaxWidth(), singleLine = true, enabled = !isSaving, isError = addressError != null, supportingText = { addressError?.let { Text(it) } }) }
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(username, { username = it }, label = { Text("Username") }, modifier = Modifier.weight(1f), singleLine = true, enabled = !isSaving, isError = usernameError != null, supportingText = { usernameError?.let { Text(it) } })
                OutlinedTextField(port, { port = it.filter(Char::isDigit).take(5) }, label = { Text("Port") }, modifier = Modifier.width(100.dp), singleLine = true, enabled = !isSaving, isError = portError != null, supportingText = { portError?.let { Text(it) } })
            }
        }
        item { SectionLabel("Connection organization") }
        item { Caption("Host group membership is managed separately. A host may belong to multiple nested groups.") }
        item { ChoiceRow("Environment", environment, listOf("Personal", "Production", "Development", "Testing", "Staging"), enabled = !isSaving) { environment = it } }
        item { SectionLabel("Authentication") }
        item {
            Card {
                Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Vault identity", style = MaterialTheme.typography.titleMedium)
                    Text(identityLabel, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    if (vaultUnlocked) {
                        Box {
                            OutlinedButton(
                                onClick = { identityMenuExpanded = true },
                                enabled = !isSaving,
                                modifier = Modifier.fillMaxWidth(),
                            ) { Text(if (identityId == null) "Choose identity" else "Change identity") }
                            DropdownMenu(
                                expanded = identityMenuExpanded,
                                onDismissRequest = { identityMenuExpanded = false },
                            ) {
                                DropdownMenuItem(
                                    text = { Text("No identity") },
                                    onClick = { identityId = null; identityAssignmentExplicitlyChanged = true; identityMenuExpanded = false },
                                )
                                if (identityId != null && selectedIdentity == null) {
                                    DropdownMenuItem(
                                        text = { Text("Clear unavailable saved identity") },
                                        onClick = { identityId = null; identityAssignmentExplicitlyChanged = true; identityMenuExpanded = false },
                                    )
                                }
                                identities.forEach { identity ->
                                    DropdownMenuItem(
                                        text = { Text("${identity.label} · ${identity.credentialKind.label}") },
                                        onClick = { identityId = identity.id; identityAssignmentExplicitlyChanged = true; identityMenuExpanded = false }
                                    )
                                }
                            }
                        }
                        if (identities.isEmpty()) {
                            Text("No saved identities yet. Create one in Vault → Identities.", color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
                            OutlinedButton(
                                onClick = {
                                    onDraftChange(currentDraft())
                                    onUnlockVault()
                                },
                                enabled = !isSaving,
                                modifier = Modifier.fillMaxWidth(),
                            ) { Text("Open Vault identities") }
                        }
                    } else {
                        OutlinedButton(
                            onClick = {
                                onDraftChange(currentDraft())
                                onUnlockVault()
                            },
                            enabled = !isSaving,
                            modifier = Modifier.fillMaxWidth(),
                        ) { Text("Unlock vault to choose an identity") }
                    }
                }
            }
        }
        item { SectionLabel("SSH engine") }
        item {
            val engineLabels = listOf(
                "ConnectBot (cbssh)" to "CBSSH",
                "SSHJ" to "SSHJ",
                "JSch (mwiede)" to "MWIEDE_JSCH",
            )
            Box {
                OutlinedButton(
                    onClick = { engineMenuExpanded = true },
                    enabled = !isSaving,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(
                        "Engine for this connection: " +
                            (engineLabels.firstOrNull { it.second == engineId }?.first ?: "Unknown ($engineId)") +
                            "  ▾",
                    )
                }
                DropdownMenu(
                    expanded = engineMenuExpanded,
                    onDismissRequest = { engineMenuExpanded = false },
                ) {
                    engineLabels.forEach { (label, id) ->
                        DropdownMenuItem(
                            text = { Text(label) },
                            onClick = {
                                engineId = id
                                engineMenuExpanded = false
                            },
                            enabled = !isSaving,
                        )
                    }
                }
            }
            Caption("Default: ConnectBot cbssh. SSHJ and JSch are explicit alternatives. The selected engine never changes automatically.")
            if (!engineKnown) {
                Text("This connection contains an unknown engine ID. Select a supported engine explicitly before saving.", color = MaterialTheme.colorScheme.error)
            }
            if (engineId == "MWIEDE_JSCH") {
                Text("Compatibility warning: JSch does not provide hybrid post-quantum key exchange or this app's YubiKey FIDO2 signer.", color = MaterialTheme.colorScheme.error)
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Checkbox(
                    checked = allowClassicalKex,
                    onCheckedChange = { allowClassicalKex = it },
                )
                Text("Allow classical key exchange for this connection")
            }
            if (allowClassicalKex) {
                Text("Classical KEX weakens post-quantum protection. Enable this only for a server you trust that cannot negotiate ML-KEM.", color = MaterialTheme.colorScheme.error)
            } else {
                Caption("Secure default: require ML-KEM hybrid key exchange. The connection fails if the selected engine/runtime/server cannot negotiate it.")
            }
            if (selectedIdentity?.credentialKind == VaultCredentialKind.FIDO2_REFERENCE && engineId == SshEngineId.MWIEDE_JSCH.name) {
                Text("YubiKey FIDO2 is supported by cbssh and SSHJ, but not by mwiede/JSch. Select a supported engine explicitly.", color = MaterialTheme.colorScheme.error)
            }
        }
        item { SectionLabel("Connection behavior") }
        item { SettingRow("Reconnect", "Always manual", false, {}) }
        item { SettingRow("Host key verification", "Strict · approval required for unknown keys", true, {}) }
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedButton(enabled = !isSaving, onClick = onCancel, modifier = Modifier.weight(1f)) { Text("Cancel") }
                Button(
                    enabled = validHost && !isSaving && engineKnown && (engineId != "MWIEDE_JSCH" || allowClassicalKex),
                    onClick = { onSave(currentDraft()) },
                    modifier = Modifier.weight(1f),
                ) { Text(if (isSaving) "Saving…" else "Save host") }
            }
        }
        item { Caption("The selected identity is a reference to one encrypted Vault credential. Host records never contain private-key bytes or reusable passwords. Unsupported engine/identity combinations fail closed without credential fallback.") }
    }
}

@Composable
private fun HostDetailsPage(
    host: HostDraft?,
    onEdit: () -> Unit,
    onConnect: () -> Unit,
    onTrust: () -> Unit,
    onTerminal: () -> Unit,
    onTunnels: () -> Unit,
    onHealth: () -> Unit,
    onDelete: () -> Unit,
    modifier: Modifier = Modifier
) {
    var confirmDelete by remember(host?.id) { mutableStateOf(false) }
    LazyColumn(modifier.fillMaxSize(), contentPadding = PaddingValues(start = 20.dp, top = 20.dp, end = 20.dp, bottom = 112.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item { PageIntro(host?.name ?: "Connection", "Review host configuration and security. Connect opens a live SSH shell using the selected engine and Vault identity.") }
        item { InfoCard("Destination", "${host?.username}@${host?.address}:${host?.port}") }
        item { HostIdentityLabel(host) }
        item { InfoCard("Groups", "Manage memberships from Connections → Groups") }
        item { InfoCard("Environment", host?.environment ?: "Personal · customizable per host") }
        item { ActionRow("Terminal preferences", "Theme, quick keyboard, and session behavior", Icons.Outlined.Terminal, onTerminal) }
        item { ActionRow("Tunnels & forwarding", "Configure local, remote, and dynamic forwarding for this saved host", Icons.Outlined.Devices, onTunnels) }
        item { ActionRow("Connection health", "Timeouts, keepalive, and diagnostics · preview", Icons.Outlined.Bolt, onHealth) }
        item { ActionRow("Host key trust", "Review known-host and fingerprint policy", Icons.Outlined.Security, onTrust) }
        item { Button(onClick = onConnect, modifier = Modifier.fillMaxWidth()) { Text("Connect") } }
        item { Button(onClick = onEdit, modifier = Modifier.fillMaxWidth()) { Text("Edit connection") } }
        item { OutlinedButton(onClick = { confirmDelete = true }, modifier = Modifier.fillMaxWidth()) { Text("Remove saved connection") } }
        item { InfoCard("SSH engine", host?.engineId ?: "CBSSH") }
        item { InfoCard("Key exchange", if (host?.allowClassicalKex == true) "Classical compatibility enabled" else "ML-KEM hybrid required") }
        item { Caption("Connect uses the selected engine and saved Vault identity. Unknown host keys require an explicit fingerprint review; changed keys are rejected.") }
    }
    if (confirmDelete && host != null) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text("Remove saved connection?") },
            text = { Text("This permanently removes ${host.name} and its group memberships from this device. It does not affect the remote server.") },
            confirmButton = {
                TextButton(onClick = { confirmDelete = false; onDelete() }) { Text("Remove connection") }
            },
            dismissButton = {
                TextButton(onClick = { confirmDelete = false }) { Text("Cancel") }
            }
        )
    }
}

@Composable
private fun HostIdentityLabel(host: HostDraft?) {
    val context = LocalContext.current
    val profileId = ConnectionsDatabase.DEFAULT_PROFILE_ID
    val store = remember(context) { VaultCredentialStore(context, profileId) }
    val session = remember(profileId) { VaultSessionRegistry.forProfile(profileId) }
    val manager = remember(context, profileId) { VaultKeyManager(context, profileId) }
    val unlocked by androidx.compose.runtime.produceState(
        session.isUnlocked() && !manager.requiresPassphraseUpgrade,
        session,
        manager,
    ) {
        while (true) {
            value = session.isUnlocked() && !manager.requiresPassphraseUpgrade
            kotlinx.coroutines.delay(500)
        }
    }
    var label by remember(host?.identityId, unlocked) {
        mutableStateOf(
            when {
                host?.identityId == null -> "No identity selected"
                unlocked -> "Loading saved identity…"
                else -> "Identity assigned · unlock vault to view"
            },
        )
    }
    LaunchedEffect(host?.identityId, unlocked) {
        val identityId = host?.identityId
        label = when {
            identityId == null -> "No identity selected"
            !unlocked -> "Identity assigned · unlock vault to view"
            else -> withContext(Dispatchers.IO) {
                val identities = try {
                    store.listIdentities()
                } catch (failure: Exception) {
                    if (failure is kotlinx.coroutines.CancellationException) throw failure
                    emptyList()
                }
                identities.firstOrNull { it.id == identityId }
                    ?.let { "${it.label} · ${it.credentialKind.label}" }
                    ?: if (session.isUnlocked()) "Saved identity unavailable" else "Vault locked · unlock to view"
            }
        }
    }
    InfoCard("Identity", label)
}

private data class FidoTransportPrompt(
    val completion: CompletableDeferred<YubiKeyTransport?>,
)

private data class FidoPinPrompt(
    val completion: CompletableDeferred<CharArray?>,
)

@Composable
private fun FidoTransportDialog(
    prompt: FidoTransportPrompt,
    onSelect: (YubiKeyTransport) -> Unit,
    onCancel: () -> Unit,
) {
    var selected by remember(prompt) { mutableStateOf(YubiKeyTransport.USB) }
    AlertDialog(
        onDismissRequest = onCancel,
        title = { Text("Choose YubiKey connection") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    RadioButton(selected == YubiKeyTransport.USB, onClick = { selected = YubiKeyTransport.USB })
                    Text("USB / USB-C / OTG")
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    RadioButton(selected == YubiKeyTransport.NFC, onClick = { selected = YubiKeyTransport.NFC })
                    Text("NFC")
                }
            }
        },
        confirmButton = { Button(onClick = { onSelect(selected) }) { Text("Continue") } },
        dismissButton = { TextButton(onClick = onCancel) { Text("Cancel") } },
    )
}

@Composable
private fun FidoPinDialog(
    prompt: FidoPinPrompt,
    onSubmit: (CharArray) -> Unit,
    onCancel: () -> Unit,
) {
    var pin by remember(prompt) { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = { pin = ""; onCancel() },
        title = { Text("YubiKey FIDO2 PIN") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Enter the YubiKey PIN for this SSH signature. It is requested again for each signature and is never saved.")
                OutlinedTextField(
                    value = pin,
                    onValueChange = { pin = it.take(63) },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                    label = { Text("YubiKey PIN") },
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                )
            }
        },
        confirmButton = {
            Button(enabled = pin.isNotEmpty(), onClick = {
                val supplied = pin.toCharArray()
                pin = ""
                onSubmit(supplied)
            }) { Text("Use PIN") }
        },
        dismissButton = { TextButton(onClick = { pin = ""; onCancel() }) { Text("Cancel") } },
    )
}

private data class HostKeyPrompt(
    val host: String,
    val algorithm: String,
    val fingerprint: String,
    val reason: String,
    val completion: CompletableDeferred<Boolean>,
)

@Composable
private fun HostKeyApprovalDialog(
    prompt: HostKeyPrompt,
    onApprove: () -> Unit,
    onReject: () -> Unit,
) {
    var comparedOutOfBand by remember(prompt) { mutableStateOf(false) }
    AlertDialog(
        onDismissRequest = onReject,
        title = { Text("Verify server host key") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("The server at ${prompt.host} presented a host key that is not yet trusted.")
                Text("Algorithm: ${prompt.algorithm}")
                SelectionContainer {
                    Text("Fingerprint: ${prompt.fingerprint}", fontFamily = FontFamily.Monospace)
                }
                Text("Reason: ${prompt.reason}")
                Text(
                    "Compare this fingerprint with the server administrator or another trusted channel. Do not approve a fingerprint supplied only by the connection you are trying to verify.",
                    color = MaterialTheme.colorScheme.error,
                )
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(checked = comparedOutOfBand, onCheckedChange = { comparedOutOfBand = it })
                    Text("I independently verified this fingerprint.")
                }
            }
        },
        confirmButton = {
            Button(enabled = comparedOutOfBand, onClick = onApprove) { Text("Trust this host key") }
        },
        dismissButton = { TextButton(onClick = onReject) { Text("Reject") } },
    )
}

@Composable
private fun TerminalPage(
    host: HostDraft?,
    status: String,
    error: String?,
    isConnected: Boolean,
    isConnecting: Boolean,
    terminalEmulator: TerminalEmulator,
    quickKeyboardEnabled: Boolean,
    quickKeyModifiers: TerminalQuickKeyModifiers,
    onConnect: () -> Unit,
    onDisconnect: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val density = LocalDensity.current
    val imeVisible = WindowInsets.ime.getBottom(density) > 0
    Column(
        modifier.fillMaxSize().imePadding().padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        if (!imeVisible) {
            PageIntro(
                host?.name ?: "SSH terminal",
                "${host?.username}@${host?.address}:${host?.port} · ${host?.engineId ?: "CBSSH"} · ${if (host?.allowClassicalKex == true) "classical KEX allowed" else "ML-KEM required"}",
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    status,
                    modifier = Modifier.weight(1f),
                    color = if (isConnected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                )
                if (isConnected) {
                    OutlinedButton(onClick = onDisconnect) { Text("Disconnect") }
                } else {
                    Button(onClick = onConnect, enabled = host != null && !isConnecting) {
                        Text(if (isConnecting) "Connecting…" else "Connect")
                    }
                }
            }
            if (error != null) Text(error, color = MaterialTheme.colorScheme.error)
        }
        Card(
            modifier = Modifier.weight(1f).fillMaxWidth(),
            colors = CardDefaults.cardColors(containerColor = Color(0xFF101810)),
        ) {
            Terminal(
                terminalEmulator = terminalEmulator,
                modifier = Modifier.fillMaxSize(),
                keyboardEnabled = isConnected,
                showSoftKeyboard = isConnected,
                backgroundColor = Color(0xFF101810),
                foregroundColor = Color(0xFFE2E8E0),
                modifierManager = quickKeyModifiers,
            )
        }
        if (isConnected && quickKeyboardEnabled) {
            TerminalQuickKeyStrip(
                emulator = terminalEmulator,
                modifiers = quickKeyModifiers,
            )
        }
    }
}

@Composable
private fun GroupsPage(
    repository: ConnectionsRepository,
    hosts: List<HostDraft>,
    onOpenGroup: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val scope = rememberCoroutineScope()
    var groups by remember { mutableStateOf(emptyList<HostGroup>()) }
    var memberships by remember { mutableStateOf(emptyList<com.surnameservers.ssh.domain.HostGroupMembership>()) }
    var newGroup by remember { mutableStateOf("") }
    var parentGroupId by remember { mutableStateOf<String?>(null) }
    var isCreatingGroup by remember { mutableStateOf(false) }
    var groupsRefreshGeneration by remember { mutableStateOf(0) }
    var groupsLoaded by remember { mutableStateOf(false) }
    var groupsLoadError by remember { mutableStateOf<String?>(null) }
    var pendingMemberships by remember { mutableStateOf(emptySet<Pair<String, String>>()) }
    var pendingRemoval by remember { mutableStateOf<Pair<HostGroup, GroupDeletionDisposition>?>(null) }
    var childGroupDisposition by remember { mutableStateOf<ChildGroupDisposition?>(null) }
    var childGroupChoiceForIds by remember { mutableStateOf<Set<String>?>(null) }
    var isRemovingGroup by remember { mutableStateOf(false) }
    val context = LocalContext.current
    suspend fun refresh(): Boolean {
        val request = ++groupsRefreshGeneration
        return try {
            val result = withContext(Dispatchers.IO) { repository.readGroupsSnapshot() }
            if (request == groupsRefreshGeneration) {
                groups = result.first
                memberships = result.second
                if (parentGroupId != null && result.first.none { it.id == parentGroupId }) parentGroupId = null
                groupsLoaded = true
                groupsLoadError = null
            }
            true
        } catch (error: Exception) {
            if (error is CancellationException) throw error
            if (request == groupsRefreshGeneration) groupsLoadError = error.message ?: "Could not refresh groups."
            false
        }
    }
    LaunchedEffect(repository) { refresh() }
    LazyColumn(modifier.fillMaxSize(), contentPadding = PaddingValues(start = 20.dp, top = 20.dp, end = 20.dp, bottom = 112.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item { PageIntro("Host groups", "Groups can be nested, and a host can belong to more than one group. Removing a group never deletes its hosts.") }
        item { OutlinedTextField(newGroup, { newGroup = it }, label = { Text("New group name") }, modifier = Modifier.fillMaxWidth(), singleLine = true, enabled = !isCreatingGroup) }
        item {
            GroupParentPicker(groups = groups, selectedParentId = parentGroupId, enabled = !isCreatingGroup, onSelect = { parentGroupId = it })
        }
        item {
            Button(enabled = newGroup.isNotBlank() && !isCreatingGroup, onClick = {
                if (!isCreatingGroup) {
                    val submittedName = newGroup.trim()
                    val submittedParentGroupId = parentGroupId
                    isCreatingGroup = true
                    scope.launch {
                        try {
                            withContext(Dispatchers.IO) {
                                repository.createGroup(submittedName, submittedParentGroupId).getOrThrow()
                            }
                            newGroup = ""
                            refresh()
                        } catch (error: Exception) {
                            if (error is CancellationException) throw error
                            Toast.makeText(context, error.message ?: "Could not create group.", Toast.LENGTH_LONG).show()
                        } finally {
                            isCreatingGroup = false
                        }
                    }
                }
            }, modifier = Modifier.fillMaxWidth()) { Icon(Icons.Outlined.Add, null); Text(if (isCreatingGroup) " Creating…" else " Create group") }
        }
        if (groupsLoadError != null) item {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                InfoCard("Groups could not be refreshed", groupsLoadError ?: "Unknown error")
                OutlinedButton(onClick = { scope.launch { refresh() } }, modifier = Modifier.fillMaxWidth()) { Text("Retry loading groups") }
            }
        }
        if (groups.isEmpty() && groupsLoadError == null) item {
            if (groupsLoaded) EmptyCard("No groups yet", "Create a group to organize saved hosts.", Icons.Outlined.Group)
            else Text("Loading groups…", color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        items(groups, key = { it.id }) { group ->
            val count = memberships.count { it.groupId == group.id }
            val parent = groups.firstOrNull { it.id == group.parentGroupId }?.parentOptionLabel()
            Card {
                Column(Modifier.fillMaxWidth().padding(15.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Outlined.Group, null, tint = MaterialTheme.colorScheme.primary)
                        Column(Modifier.weight(1f).padding(start = 12.dp)) {
                            Text(group.name, fontWeight = FontWeight.SemiBold)
                            Text("${count} host membership(s)${parent?.let { " · inside $it" } ?: " · top level"}",
                                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                    ActionRow("Open group", "View child groups and host memberships", Icons.Outlined.ChevronRight) {
                        onOpenGroup(group.id)
                    }
                    if (hosts.isNotEmpty()) {
                        Text("Host membership", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        hosts.forEach { host ->
                            val hostId = host.id
                            val assigned = hostId != null && memberships.any { it.groupId == group.id && it.hostId == hostId }
                            val membershipKey = hostId?.let { it to group.id }
                            FilterChip(
                                selected = assigned,
                                enabled = membershipKey != null && membershipKey !in pendingMemberships,
                                onClick = {
                                    if (hostId != null && membershipKey != null && membershipKey !in pendingMemberships) {
                                        val pendingKey = membershipKey
                                        pendingMemberships = pendingMemberships + pendingKey
                                        scope.launch {
                                            try {
                                                withContext(Dispatchers.IO) {
                                                    if (assigned) repository.removeHostFromGroup(hostId, group.id)
                                                    else repository.addHostToGroup(hostId, group.id).getOrThrow()
                                                }
                                                // Invalidate snapshots started before this committed write, then
                                                // publish the committed membership before attempting a refresh.
                                                groupsRefreshGeneration += 1
                                                memberships = if (assigned) {
                                                    memberships.filterNot {
                                                        it.profileId == ConnectionsDatabase.DEFAULT_PROFILE_ID &&
                                                            it.groupId == group.id && it.hostId == hostId
                                                    }
                                                } else if (memberships.any {
                                                        it.groupId == group.id && it.hostId == hostId
                                                    }) {
                                                    memberships
                                                } else {
                                                    memberships + com.surnameservers.ssh.domain.HostGroupMembership(
                                                        ConnectionsDatabase.DEFAULT_PROFILE_ID,
                                                        group.id,
                                                        hostId,
                                                    )
                                                }
                                                refresh()
                                            } catch (error: Exception) {
                                                if (error is CancellationException) throw error
                                                Toast.makeText(context, error.message ?: "Could not update membership.", Toast.LENGTH_LONG).show()
                                            } finally {
                                                pendingMemberships = pendingMemberships - pendingKey
                                            }
                                        }
                                    }
                                },
                                label = { Text(host.name) }
                            )
                        }
                    }
                    Caption("Host records are never deleted by group removal. The confirmation step lets you choose what happens to this group's memberships and child groups.")
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        TextButton(enabled = !isRemovingGroup, onClick = {
                            pendingRemoval = group to GroupDeletionDisposition.DETACH_HOSTS_AND_REPARENT_CHILD_GROUPS
                            childGroupDisposition = null
                            childGroupChoiceForIds = null
                        }) { Text("Remove group, keep hosts") }
                        TextButton(enabled = !isRemovingGroup, onClick = {
                            pendingRemoval = group to GroupDeletionDisposition.MOVE_HOSTS_TO_PARENT
                            childGroupDisposition = null
                            childGroupChoiceForIds = null
                        }) { Text(if (group.parentGroupId == null) "Remove group & unassign hosts" else "Remove group & move hosts to parent") }
                    }
                }
            }
        }
        item { Caption("${hosts.size} saved host(s). Group membership is independent of host records and credentials.") }
    }
    val removalRequest = pendingRemoval
    if (removalRequest != null) {
        val (target, disposition) = removalRequest
        val childGroups = groups.filter { it.parentGroupId == target.id }
        val childGroupIds = childGroups.map { it.id }.toSet()
        LaunchedEffect(target.id, childGroupIds) {
            if (childGroupChoiceForIds != null && childGroupChoiceForIds != childGroupIds) {
                childGroupDisposition = null
                childGroupChoiceForIds = null
            }
        }
        val childChoiceIsCurrent = childGroupChoiceForIds == childGroupIds
        val parentName = groups.firstOrNull { it.id == target.parentGroupId }?.parentOptionLabel() ?: ROOT_GROUP_LABEL
        val membershipExplanation = when (disposition) {
            GroupDeletionDisposition.DETACH_HOSTS_AND_REPARENT_CHILD_GROUPS ->
                "This removes memberships in this group. Host records and memberships in other groups remain saved."
            GroupDeletionDisposition.MOVE_HOSTS_TO_PARENT -> if (target.parentGroupId == null) {
                "This group has no parent, so its memberships will be removed. Host records and memberships in other groups remain saved."
            } else {
                "This moves the group's host memberships into $parentName. Host records remain saved."
            }
            GroupDeletionDisposition.DELETE_ONLY_IF_EMPTY ->
                "This removes the group only if it has no hosts or child groups."
        }
        AlertDialog(
            onDismissRequest = {
                if (!isRemovingGroup) {
                    pendingRemoval = null
                    childGroupDisposition = null
                    childGroupChoiceForIds = null
                }
            },
            title = { Text("Remove ${target.name}?") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(membershipExplanation)
                    if (childGroups.isNotEmpty()) {
                        Text("Choose what happens to the ${childGroups.size} child group(s):")
                        if (target.parentGroupId == null) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                RadioButton(
                                    enabled = !isRemovingGroup,
                                    selected = childGroupDisposition == ChildGroupDisposition.MOVE_TO_ROOT && childChoiceIsCurrent,
                                    onClick = {
                                        childGroupDisposition = ChildGroupDisposition.MOVE_TO_ROOT
                                        childGroupChoiceForIds = childGroupIds
                                    }
                                )
                                Text("Keep child groups at the top level")
                            }
                        } else {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                RadioButton(
                                    enabled = !isRemovingGroup,
                                    selected = childGroupDisposition == ChildGroupDisposition.REPARENT_TO_PARENT && childChoiceIsCurrent,
                                    onClick = {
                                        childGroupDisposition = ChildGroupDisposition.REPARENT_TO_PARENT
                                        childGroupChoiceForIds = childGroupIds
                                    }
                                )
                                Text("Move child groups under $parentName")
                            }
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                RadioButton(
                                    enabled = !isRemovingGroup,
                                    selected = childGroupDisposition == ChildGroupDisposition.MOVE_TO_ROOT && childChoiceIsCurrent,
                                    onClick = {
                                        childGroupDisposition = ChildGroupDisposition.MOVE_TO_ROOT
                                        childGroupChoiceForIds = childGroupIds
                                    }
                                )
                                Text("Make child groups top-level")
                            }
                        }
                    } else {
                        Text("This group has no child groups to move.")
                    }
                }
            },
            confirmButton = {
                Button(
                    enabled = !isRemovingGroup && (
                        childGroups.isEmpty() ||
                            (childGroupDisposition != null && childChoiceIsCurrent)
                    ),
                    onClick = {
                        val selectedChildDisposition = childGroupDisposition ?: ChildGroupDisposition.REPARENT_TO_PARENT
                        isRemovingGroup = true
                        scope.launch {
                            try {
                                withContext(Dispatchers.IO) {
                                    repository.deleteGroup(
                                        target.id,
                                        disposition,
                                        expectedParentGroupId = target.parentGroupId,
                                        childGroupDisposition = selectedChildDisposition,
                                        expectedChildGroupIds = childGroups.map { it.id }.toSet(),
                                    ).getOrThrow()
                                }
                                pendingRemoval = null
                                childGroupDisposition = null
                                childGroupChoiceForIds = null
                                refresh()
                            } catch (error: Exception) {
                                if (error is CancellationException) throw error
                                pendingRemoval = null
                                childGroupDisposition = null
                                childGroupChoiceForIds = null
                                Toast.makeText(context, error.message ?: "Could not remove group.", Toast.LENGTH_LONG).show()
                                refresh()
                            } finally {
                                isRemovingGroup = false
                            }
                        }
                    }
                ) { Text(if (isRemovingGroup) "Removing…" else "Remove group") }
            },
            dismissButton = {
                TextButton(
                    enabled = !isRemovingGroup,
                    onClick = {
                        pendingRemoval = null
                        childGroupDisposition = null
                        childGroupChoiceForIds = null
                    }
                ) { Text("Cancel") }
            }
        )
    }
}

@Composable
private fun GroupDetailPage(
    repository: ConnectionsRepository,
    hosts: List<HostDraft>,
    groupId: String?,
    onOpenGroup: (String) -> Unit,
    onOpenHost: (HostDraft) -> Unit,
    modifier: Modifier = Modifier,
) {
    var groups by remember { mutableStateOf(emptyList<HostGroup>()) }
    var memberships by remember { mutableStateOf(emptyList<com.surnameservers.ssh.domain.HostGroupMembership>()) }
    var loading by remember { mutableStateOf(true) }
    var error by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(repository) {
        try {
            val snapshot = withContext(Dispatchers.IO) { repository.readGroupsSnapshot() }
            groups = snapshot.first
            memberships = snapshot.second
            error = null
        } catch (failure: Exception) {
            if (failure is CancellationException) throw failure
            error = failure.message ?: "Could not load this group."
        } finally {
            loading = false
        }
    }
    val group = groups.firstOrNull { it.id == groupId }
    val children = groups.filter { it.parentGroupId == groupId }
    val parent = groups.firstOrNull { it.id == group?.parentGroupId }
    val memberIds = memberships.filter { it.groupId == groupId }.map { it.hostId }.toSet()
    val members = hosts.filter { host -> host.id != null && host.id in memberIds }
    LazyColumn(
        modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 20.dp, top = 20.dp, end = 20.dp, bottom = 112.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item { PageIntro(group?.name ?: "Group details", "Browse this group, open child groups, and inspect saved host memberships.") }
        when {
            loading -> item { Caption("Loading group details…") }
            error != null -> item { InfoCard("Could not load group", error ?: "Unknown error") }
            group == null -> item { InfoCard("Group unavailable", "This group may have been removed. Return to Host groups and refresh the list.") }
            else -> {
                item { InfoCard("Parent group", parent?.name ?: "Top-level group") }
                item { SectionLabel("Child groups") }
                if (children.isEmpty()) item { Caption("No child groups.") }
                items(children, key = { it.id }) { child ->
                    ActionRow(child.name, "Open nested group", Icons.Outlined.Group) { onOpenGroup(child.id) }
                }
                item { SectionLabel("Host memberships") }
                if (members.isEmpty()) item { Caption("No saved hosts belong to this group.") }
                items(members, key = { it.id ?: it.name }) { host ->
                    ActionRow(host.name, "${host.username}@${host.address}:${host.port}", Icons.Outlined.Terminal) {
                        onOpenHost(host)
                    }
                }
                item { Caption("Group membership is organizational only. Opening a host does not initiate an SSH connection.") }
            }
        }
    }
}

@Composable
private fun VaultPage(profileId: String, navigate: (Page) -> Unit, modifier: Modifier = Modifier) {
    LazyColumn(
        modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 20.dp, top = 20.dp, end = 20.dp, bottom = 112.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item { VaultSessionTimer(profileId) }
        item { PageIntro("Vault", "Credentials stay under your control. Private keys are never exposed to UI components.") }
        item { ActionRow("SSH keys", "Comments · configurable RSA sizes · grouped warned legacy algorithms", Icons.Outlined.Key) { navigate(Page.VAULT_KEYS) } }
        item { ActionRow("Passwords & credentials", "Encrypted passwords and external authenticator references", Icons.Outlined.Lock) { navigate(Page.VAULT_PASSWORDS) } }
        item { ActionRow("Identities", "Reusable identities with exactly one credential", Icons.Outlined.Group) { navigate(Page.VAULT_IDENTITIES) } }
        item { ActionRow("Known hosts", "Encrypted fingerprints · explicit trust and changed-key handling", Icons.Outlined.Security) { navigate(Page.HOST_TRUST) } }
        item { ActionRow("Security & access", "Device authentication, passphrase, ten-minute foreground lease, and immediate background lock", Icons.Outlined.Shield) { navigate(Page.VAULT_ACCESS) } }
        item { SectionLabel("Integration status") }
        item { StatusCard("YubiKey FIDO2", "Experimental USB/NFC enrollment and cbssh/SSHJ signing integrated · real-device acceptance pending; JSch fails closed") }
        item { StatusCard("YubiKey PIV", "Separate capability · integration pending") }
        item { StatusCard("ML-KEM-768/X25519", "Hybrid KEX wired in cbssh/SSHJ · JSch requires explicit classical-KEX opt-in · server/device acceptance pending") }
        item { Caption("The local vault is encrypted and profile-scoped. FIDO2 signing and hybrid key exchange are wired to supported engines; real-device and server interoperability acceptance remain pending.") }
    }
}

@Composable
private fun SettingsPage(navigate: (Page) -> Unit, theme: String, variant: ThemeVariant, navigationStyle: NavigationStyle, systemDynamic: Boolean, modifier: Modifier = Modifier) {
    LazyColumn(modifier.fillMaxSize(), contentPadding = PaddingValues(start = 20.dp, top = 20.dp, end = 20.dp, bottom = 112.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        item { PageIntro("Settings", "Control app appearance, privacy, and security. Terminal controls will be added with the terminal milestone.") }
        item { ActionRow("Appearance", if (systemDynamic) "Android system colors" else "$theme · ${variant.label}", Icons.Outlined.ColorLens) { navigate(Page.APPEARANCE) } }
        item { ActionRow("Navigation", navigationStyle.label, Icons.Outlined.Tune) { navigate(Page.NAVIGATION_THEME) } }
        item { ActionRow("Quick keyboard", "Configure terminal modifier and navigation keys", Icons.Outlined.Keyboard) { navigate(Page.QUICK_KEYBOARD) } }
        item { ActionRow("Command library", "Saved commands, aliases, and macros", Icons.Outlined.Code) { navigate(Page.COMMAND_LIBRARY) } }
        item { ActionRow("Remote editor", "Existing files only · conflict-safe save", Icons.Outlined.Folder) { navigate(Page.EDITOR) } }
        item { ActionRow("Backup & transfer", "Encrypted file and QR transfer concepts", Icons.Outlined.Devices) { navigate(Page.BACKUP) } }
        item { ActionRow("Network", "Forwarding, timeout, and connection policy", Icons.Outlined.Devices) { navigate(Page.NETWORK_SETTINGS) } }
        item { ActionRow("Privacy", "Local-first behavior and security disclosures", Icons.Outlined.Shield) { navigate(Page.PRIVACY_SETTINGS) } }
        item { ActionRow("Data & storage", "Local data, backup, and retention", Icons.Outlined.Folder) { navigate(Page.DATA_SETTINGS) } }
        item { ActionRow("Security audit", "Review weak algorithms, trust, and credential protection", Icons.Outlined.Security) { navigate(Page.SECURITY_AUDIT) } }
        item { ActionRow("About", "Project origin, design principles, and acknowledgements", Icons.Outlined.HelpOutline) { navigate(Page.ABOUT) } }
        item { ActionRow("Licenses", "App license and third-party dependency notices", Icons.Outlined.Security) { navigate(Page.LICENSES) } }
    }
}


private data class DependencyLicense(
    val name: String,
    val version: String,
    val license: String,
    val scope: String = "Included in the app",
    val details: String
)

private val appDependencyLicenses = listOf(
    DependencyLicense("AndroidX Activity Compose", "1.13.0", "Apache License 2.0", details = "Android activity integration for Jetpack Compose."),
    DependencyLicense("Bouncy Castle (bcprov-jdk18on)", "1.87", "Bouncy Castle License", details = "Cryptographic provider used for cryptographic algorithms and key support."),
    DependencyLicense("ConnectBot sshlib", "0.6.16", "Apache License 2.0", details = "SSH transport engine."),
    DependencyLicense("ConnectBot termlib", "0.4.0", "Apache License 2.0", details = "Terminal emulation library."),
    DependencyLicense("SSHJ", "0.50.0", "Apache License 2.0", details = "SSH transport engine."),
    DependencyLicense("JSch (mwiede fork)", "2.28.10", "BSD 3-Clause License", details = "SSH transport engine."),
    DependencyLicense("Yubico YubiKit Android", "3.4.0", "Apache License 2.0", details = "Android USB/NFC authenticator integration."),
    DependencyLicense("Yubico YubiKit FIDO", "3.4.0", "Apache License 2.0", details = "FIDO2 protocol support."),
    DependencyLicense("Jetpack Compose Material 3", "managed by Compose BOM 2026.12.00", "Apache License 2.0", details = "Material 3 UI components."),
    DependencyLicense("Jetpack Compose Material Icons Extended", "managed by Compose BOM 2026.12.00", "Apache License 2.0", details = "Extended Material icon set."),
    DependencyLicense("Jetpack Compose UI", "managed by Compose BOM 2026.12.00", "Apache License 2.0", details = "Compose UI toolkit."),
    DependencyLicense("Jetpack Compose UI Tooling Preview", "managed by Compose BOM 2026.12.00", "Apache License 2.0", details = "Compose preview support."),
    DependencyLicense("Jetpack Compose UI Tooling", "managed by Compose BOM 2026.12.00", "Apache License 2.0", scope = "Debug only", details = "Developer tooling; included in debug builds only."),
    DependencyLicense("JUnit", "4.13.2", "Eclipse Public License 1.0", scope = "Tests only", details = "Unit-test framework; not packaged in production builds."),
    DependencyLicense("Apache MINA SSHD", "2.21.0", "Apache License 2.0", scope = "Tests only", details = "Embedded SSH server used by integration tests; not packaged in production builds."),
    DependencyLicense("Robolectric", "4.17", "MIT License", scope = "Tests only", details = "Android unit-test runtime; not packaged in production builds.")
)

@Composable
private fun AboutPage(
    navigate: (Page) -> Unit,
    modifier: Modifier = Modifier
) {
    val uriHandler = LocalUriHandler.current
    val context = LocalContext.current
    fun openLink(uri: String) {
        openExternalUriSafely(
            uri = uri,
            openUri = uriHandler::openUri,
            onUnavailable = {
                Toast.makeText(context, "No app is available to open this link.", Toast.LENGTH_LONG).show()
            }
        )
    }

    LazyColumn(
        modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 20.dp, top = 20.dp, end = 20.dp, bottom = 112.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item { PageIntro("About SSH", "Project origin, design principles, and acknowledgements.") }
        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        "Contrived by surNameServers using ChatGPT prompts, with GrapheneOS exploit protections, proper code hygiene, and Privacy By Design as the baselines.",
                        style = MaterialTheme.typography.bodyLarge
                    )
                    TextButton(onClick = { openLink("https://surnameservers.com") }) {
                        Text("surNameServers.com")
                    }
                }
            }
        }
        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("Make apps with ChatGPT", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                    Text("People can use ChatGPT to make apps.")
                    TextButton(onClick = { openLink("https://chatgpt.com") }) {
                        Text("ChatGPT")
                    }
                    Text(
                        "This app is not endorsed by or affiliated with OpenAI or ChatGPT.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text(
                        "\n\nMy pet ChatGPT's name is Orion.",
                        style = MaterialTheme.typography.bodyMedium
                    )
                }
            }
        }
        item {
            Text("More settings", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
            ActionRow("Privacy", "Local-first behavior and security disclosures", Icons.Outlined.Shield) {
                navigate(Page.PRIVACY_SETTINGS)
            }
            ActionRow("Data & storage", "Local data, backup, and retention", Icons.Outlined.Folder) {
                navigate(Page.DATA_SETTINGS)
            }
            ActionRow("Security audit", "Review weak algorithms, trust, and credential protection", Icons.Outlined.Security) {
                navigate(Page.SECURITY_AUDIT)
            }
        }
    }
}

@Composable
private fun LicensesPage(modifier: Modifier = Modifier) {
    val uriHandler = LocalUriHandler.current
    var expandedDependencies by remember { mutableStateOf(emptySet<String>()) }

    LazyColumn(
        modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 20.dp, top = 20.dp, end = 20.dp, bottom = 112.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item { PageIntro("Licenses", "The license for SSH and the licenses for its dependencies.") }
        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("SSH", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
                    Text("Apache License 2.0", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary)
                    Text(
                        "Apache License 2.0 lets you use, modify, and distribute SSH, including for commercial purposes. If you share the app or a modified version, include a copy of the license and keep the required notices. The license also includes a patent grant. See the full license for all terms.",
                        style = MaterialTheme.typography.bodyMedium
                    )
                    TextButton(onClick = { uriHandler.openUri("https://en.wikipedia.org/wiki/Apache_License") }) {
                        Text("Learn more about Apache 2.0 licensing on Wikipedia")
                    }
                    Text(
                        "The complete license text is available in the LICENSE file in the source repository.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
        item {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text("Dependencies", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
                Text(
                    "Libraries declared in the project. Debug and test tools are marked below.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
        items(appDependencyLicenses, key = { "${it.name}:${it.version}" }) { dependency ->
            val key = "${dependency.name}:${dependency.version}"
            val expanded = key in expandedDependencies
            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow)
            ) {
                Column {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable {
                                expandedDependencies = if (expanded) expandedDependencies - key else expandedDependencies + key
                            }
                            .padding(horizontal = 16.dp, vertical = 14.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                            Text(dependency.name, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Medium)
                            Text(
                                dependency.scope,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Icon(
                            imageVector = if (expanded) Icons.Outlined.ExpandLess else Icons.Outlined.ExpandMore,
                            contentDescription = if (expanded) "Collapse ${dependency.name}" else "Expand ${dependency.name}"
                        )
                    }
                    if (expanded) {
                        Column(
                            Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, bottom = 14.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Text("License: ${dependency.license}", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                            Text("Version: ${dependency.version}", style = MaterialTheme.typography.bodySmall)
                            Text(dependency.details, style = MaterialTheme.typography.bodyMedium)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun AppearancePage(
    theme: String,
    variant: ThemeVariant,
    navigationStyle: NavigationStyle,
    translucency: Boolean,
    glow: Boolean,
    systemDynamic: Boolean,
    onTheme: () -> Unit,
    onCustom: () -> Unit,
    onNavigation: () -> Unit,
    onTranslucency: (Boolean) -> Unit,
    onGlow: (Boolean) -> Unit,
    onSystemDynamic: (Boolean) -> Unit,
    modifier: Modifier = Modifier
) {
    val dynamicSupported = android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.S
    LazyColumn(modifier.fillMaxSize(), contentPadding = PaddingValues(start = 20.dp, top = 20.dp, end = 20.dp, bottom = 112.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item { PageIntro("Appearance", "App colors, surfaces, and navigation are independent from future terminal colors. Settings are saved locally for this app profile.") }
        item { ActionRow("App color profile", if (systemDynamic) "Android system colors · $theme fallback" else "$theme · ${variant.label}", Icons.Outlined.ColorLens, onTheme) }
        item { ActionRow("Custom color profile", "Edit primary, secondary, tertiary, background, and surface colors", Icons.Outlined.Tune, onCustom) }
        item { ActionRow("Navigation style", navigationStyle.label, Icons.Outlined.Settings, onNavigation) }
        item {
            SettingRow(
                "Android system colors",
                if (dynamicSupported) "Use the actual Android 12+ wallpaper-derived Monet color scheme."
                else "Available on Android 12 and newer; this device keeps the selected app profile.",
                systemDynamic,
                dynamicSupported,
                onSystemDynamic
            )
        }
        item { SettingRow("Translucent surfaces", "Use layered translucent app surfaces over the theme background. The activity stays opaque, so other apps and wallpaper are never revealed behind it.", translucency, onTranslucency) }
        item { SettingRow("Accent glow", "Add a restrained profile-colored glow to navigation and the app bar.", glow, onGlow) }
        item { PreviewCard() }
        item {
            Caption(
                if (dynamicSupported) "System colors come from Android's active wallpaper color scheme. Selecting a named profile or editing custom colors switches system colors off."
                else "This Android version does not expose the Monet dynamic color API; the selected named profile remains active."
            )
        }
    }
}

@Composable
private fun NavigationThemePage(
    selected: NavigationStyle,
    onSelect: (NavigationStyle) -> Unit,
    modifier: Modifier = Modifier
) {
    LazyColumn(modifier.fillMaxSize(), contentPadding = PaddingValues(start = 20.dp, top = 20.dp, end = 20.dp, bottom = 112.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item { PageIntro("Navigation theme", "Choose the app's bottom-navigation treatment. Android's system Back gesture and the top-left arrow use the same navigation stack and unsaved-change guard.") }
        items(NavigationStyle.entries) { style ->
            Card(
                onClick = { onSelect(style) },
                colors = CardDefaults.cardColors(
                    containerColor = if (selected == style) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.surface
                )
            ) {
                Row(Modifier.fillMaxWidth().padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(style.label, fontWeight = FontWeight.SemiBold)
                        Text(style.description, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    if (selected == style) Icon(Icons.Outlined.Check, null, tint = MaterialTheme.colorScheme.primary)
                }
            }
        }
        item { Caption("System gesture navigation remains controlled by Android. The app handles the dispatched Back event without replacing or intercepting edge-swipe touch input.") }
    }
}

@Composable
private fun ThemeCatalogPage(selected: String, variant: ThemeVariant, onSelect: (String, ThemeVariant) -> Unit, modifier: Modifier = Modifier) {
    var filter by remember { mutableStateOf("") }
    LazyColumn(modifier.fillMaxSize(), contentPadding = PaddingValues(start = 20.dp, top = 20.dp, end = 20.dp, bottom = 112.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        item { PageIntro("${AppThemeCatalog.size} app color profiles", "Choose a named profile with explicit light and dark color roles, or use Android's wallpaper-derived system palette in Appearance.") }
        item { ChoiceRow("Variant", variant.label, ThemeVariant.entries.map { it.label }) { label -> onSelect(selected, ThemeVariant.entries.first { it.label == label }) } }
        item { OutlinedTextField(filter, { filter = it }, label = { Text("Search themes") }, modifier = Modifier.fillMaxWidth(), singleLine = true) }
        items(AppThemeCatalog.filter { it.name.contains(filter, ignoreCase = true) }) { preset ->
            Card(onClick = { onSelect(preset.name, variant) }, colors = CardDefaults.cardColors(containerColor = if (selected == preset.name) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.surfaceContainer)) {
                Row(Modifier.fillMaxWidth().padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(38.dp).background(preset.dark.color(preset.dark.primary), CircleShape))
                    Column(Modifier.weight(1f).padding(start = 12.dp)) {
                        Text(preset.name, fontWeight = FontWeight.SemiBold)
                        Text("Light · Medium · Dark", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    if (selected == preset.name) Icon(Icons.Outlined.Check, null, tint = MaterialTheme.colorScheme.primary)
                }
            }
        }
    }
}

@Composable
private fun CustomThemePage(
    primary: String,
    secondary: String,
    tertiary: String,
    background: String,
    surface: String,
    onChange: (String, String) -> Unit,
    modifier: Modifier = Modifier
) {
    val fields = listOf(
        Triple("primary", "Primary / accent", primary),
        Triple("secondary", "Secondary", secondary),
        Triple("tertiary", "Tertiary", tertiary),
        Triple("background", "Background", background),
        Triple("surface", "Surface", surface)
    )
    LazyColumn(modifier.fillMaxSize(), contentPadding = PaddingValues(start = 20.dp, top = 20.dp, end = 20.dp, bottom = 112.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item { PageIntro("Custom color profile", "Set the main Material color roles directly. Leave any field empty to inherit that role from the selected named profile. Text colors and accent shades are adjusted automatically to maintain readable contrast.") }
        items(fields) { (key, label, value) ->
            val valid = value.isBlank() || normalizedThemeHex(value) != null
            OutlinedTextField(
                value = value,
                onValueChange = { onChange(key, it) },
                label = { Text(label) },
                placeholder = { Text("#RRGGBB") },
                isError = !valid,
                supportingText = { Text(if (valid) "Six-digit HEX color; blank inherits the base profile." else "Enter a six-digit HEX color such as #C4A7E7.") },
                modifier = Modifier.fillMaxWidth(),
                singleLine = true
            )
        }
        item {
            val previewColor = normalizedThemeHex(primary)?.let { Color(android.graphics.Color.parseColor(it)) }
                ?: MaterialTheme.colorScheme.primary
            Box(Modifier.fillMaxWidth().height(72.dp).background(previewColor, RoundedCornerShape(16.dp)))
        }
        item { Caption("Custom colors are saved locally and applied to buttons, selected states, surfaces, and navigation. Accent shades and foreground colors are adjusted for contrast; review the live preview for unusual combinations.") }
    }
}

private fun normalizedThemeHex(value: String): String? {
    val normalized = if (value.startsWith("#")) value else "#$value"
    return normalized.takeIf { Regex("^#[0-9A-Fa-f]{6}$").matches(it) }?.uppercase()
}

@Composable
private fun TerminalAppearancePage(selected: String, onSelect: (String) -> Unit, modifier: Modifier = Modifier) {
    val options = listOf("Hacker (Soft Green)", "Dracula", "Nord", "Gruvbox Dark", "Solarized Dark", "Solarized Light", "Tokyo Night", "Catppuccin Mocha", "GitHub Dark", "Monokai")
    LazyColumn(modifier.fillMaxSize(), contentPadding = PaddingValues(start = 20.dp, top = 20.dp, end = 20.dp, bottom = 112.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        item { PageIntro("Terminal appearance", "Terminal palettes are separate from app UI themes. New connections inherit this default unless a host overrides it.") }
        items(options) { option ->
            Card(onClick = { onSelect(option) }) {
                Row(Modifier.fillMaxWidth().padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(30.dp).background(if (option.contains("Green")) Color(0xFF8FBC8F) else Color(0xFF8B83B8), CircleShape))
                    Text(option, Modifier.weight(1f).padding(start = 12.dp))
                    if (selected == option) Icon(Icons.Outlined.Check, null, tint = MaterialTheme.colorScheme.primary)
                }
            }
        }
        item { TerminalPreview() }
    }
}

@Composable
private fun QuickKeyboardPage(
    enabled: Boolean,
    onEnabledChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
) {
    LazyColumn(
        modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 20.dp, top = 20.dp, end = 20.dp, bottom = 112.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            PageIntro(
                "Quick keyboard",
                "Show compact terminal keys while connected. The terminal resizes to make room for them and the Android keyboard.",
            )
        }
        item {
            SettingRow(
                "Show quick keyboard",
                "Provides Escape, Tab, modifiers, navigation, and common Ctrl shortcuts.",
                enabled,
                onEnabledChange,
            )
        }
        item { SectionLabel("Keys") }
        item {
            Text(
                "Esc · Tab · Ctrl · Alt · Shift · ↑ · Home · End",
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                style = MaterialTheme.typography.bodyMedium,
            )
        }
        item {
            Text(
                "Ctrl+C · Ctrl+D · Ctrl+Z · ← · ↓ · → · PgUp · PgDn · Del",
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                style = MaterialTheme.typography.bodyMedium,
            )
        }
    }
}

@Composable
private fun CommandLibraryPage(navigate: (Page) -> Unit, modifier: Modifier = Modifier) {
    val samples = listOf("System overview" to "uname -a && uptime", "Disk usage" to "df -h", "Memory" to "free -h", "Network sockets" to "ss -tulpn", "Recent services" to "systemctl --failed")
    var query by remember { mutableStateOf("") }
    LazyColumn(modifier.fillMaxSize(), contentPadding = PaddingValues(start = 20.dp, top = 20.dp, end = 20.dp, bottom = 112.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        item { PageIntro("Command library", "Save commands and aliases for quick insertion. Suggestions never execute automatically.") }
        item { OutlinedTextField(query, { query = it }, label = { Text("Search commands") }, modifier = Modifier.fillMaxWidth(), singleLine = true) }
        item { ActionRow("Browse categories", "System, storage, network, and administration", Icons.Outlined.Folder) { navigate(Page.COMMAND_CATEGORIES) } }
        item { Button(onClick = {}, modifier = Modifier.fillMaxWidth()) { Icon(Icons.Outlined.Add, null); Text(" Add command (preview)") } }
        items(samples.filter { it.first.contains(query, true) || it.second.contains(query, true) }) { (name, command) ->
            Card { Column(Modifier.padding(14.dp)) {
                Text(name, fontWeight = FontWeight.SemiBold)
                Text(command, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.primary)
                Text("Tap-to-insert behavior will be connected to the terminal later.", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            } }
        }
        item { Caption("Custom macros, parameters, categories, favorites, and explicit executable aliases are planned. No command is run from this preview.") }
    }
}

@Composable
private fun EditorPage(modifier: Modifier = Modifier) {
    var fileName by remember { mutableStateOf("sshd_config") }
    var content by remember { mutableStateOf("# Remote file editor preview\nPort 22\nPermitRootLogin no\nPasswordAuthentication no\n") }
    LazyColumn(modifier.fillMaxSize(), contentPadding = PaddingValues(start = 20.dp, top = 20.dp, end = 20.dp, bottom = 112.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item { PageIntro("Remote file editor", "A lightweight editor for existing remote files. No remote file or directory creation.") }
        item { OutlinedTextField(fileName, { fileName = it }, label = { Text("Open remote file") }, modifier = Modifier.fillMaxWidth(), singleLine = true) }
        item { OutlinedTextField(content, { content = it }, label = { Text("Editor preview") }, modifier = Modifier.fillMaxWidth(), minLines = 10) }
        item { Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { FilterChip(selected = true, onClick = {}, label = { Text("SSH config") }); FilterChip(selected = false, onClick = {}, label = { Text("JSON") }); FilterChip(selected = false, onClick = {}, label = { Text("YAML") }) } }
        item { Caption("Local text preview only. Real SSH reads, syntax diagnostics, draft recovery, save conflict checks, and explicit Save are not wired yet.") }
    }
}

@Composable
private fun BackupPage(modifier: Modifier = Modifier) {
    val items = listOf("Connection details", "Known-host fingerprints", "Groups and organization", "Terminal appearance", "Quick-keyboard layouts", "Tunnels and forwarding", "App settings")
    val selected = remember { mutableStateListOf<String>().apply { addAll(items) } }
    LazyColumn(modifier.fillMaxSize(), contentPadding = PaddingValues(start = 20.dp, top = 20.dp, end = 20.dp, bottom = 112.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        item { PageIntro("Backup & transfer", "Selective encrypted export and import. No cloud account or third-party sharing required.") }
        item { SectionLabel("Include in package") }
        items(items) { label -> Row(verticalAlignment = Alignment.CenterVertically) {
            androidx.compose.material3.Checkbox(checked = label in selected, onCheckedChange = { if (it) selected.add(label) else selected.remove(label) })
            Text(label)
        } }
        item { InfoCard("Encryption", "File exports always require a user-chosen passphrase. QR transfer uses password-protected or ephemeral authenticated encryption.") }
        item { InfoCard("Import safety", "Preview contents and choose add, skip, replace, or merge. Never silently overwrite.") }
        item { Caption("Export/import and QR encoding are design previews only. Reusable plaintext credentials are never placed in QR payloads.") }
    }
}

@Composable
private fun SecurityAuditPage(navigate: (Page) -> Unit, modifier: Modifier = Modifier) {
    val fido = InitialCapabilityPolicy.statusOf(SshCapability.FIDO2_SECURITY_KEY_AUTH)
    val pq = InitialCapabilityPolicy.statusOf(SshCapability.MLKEM768_X25519_KEX)
    LazyColumn(modifier.fillMaxSize(), contentPadding = PaddingValues(start = 20.dp, top = 20.dp, end = 20.dp, bottom = 112.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        item { PageIntro("Security audit", "A clear view of configuration risks and integration gates. This is not a live audit yet.") }
        item { StatusCard("Host-key verification", "Strict policy and encrypted known-host store enforced by all three SSH adapters · real-server/device verification pending") }
        item { StatusCard("Credential selection", "Single explicit credential per identity · saved-host identity assignment implemented") }
        item { StatusCard("YubiKey FIDO2", fido.name.replace('_', ' ')) }
        item { StatusCard("Hybrid KEX", pq.name.replace('_', ' ')) }
        item { StatusCard("Encrypted vault", "Implemented · profile-scoped encrypted records · ten-minute foreground lease · 20-character phrase policy") }
        item { ActionRow("Host key trust policy", "Unknown keys require approval; changed keys fail closed", Icons.Outlined.Security) { navigate(Page.HOST_TRUST) } }
    }
}

@Composable
private fun HostTrustPage(modifier: Modifier = Modifier) {
    LazyColumn(modifier.fillMaxSize(), contentPadding = PaddingValues(start = 20.dp, top = 20.dp, end = 20.dp, bottom = 112.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        item { PageIntro("Host key trust", "Trust is tied to the host identity and verified key fingerprint, never to an imported backup alone.") }
        item { StatusCard("Unknown host key", "Require explicit fingerprint review and approval") }
        item { StatusCard("Changed known key", "Hard fail · never offer silent replacement") }
        item { StatusCard("Imported fingerprint", "Clearly marked as imported; does not automatically become trusted") }
        item { Caption("Encrypted known-host storage, explicit imported/verified trust states, changed-key rejection, and replacement history are implemented. All three SSH adapters call the shared trust gate; real-server/device verification remains pending.") }
    }
}

@Composable
private fun VaultDetailPage(title: String, description: String, rows: List<String>, modifier: Modifier = Modifier) {
    LazyColumn(modifier.fillMaxSize(), contentPadding = PaddingValues(start = 20.dp, top = 20.dp, end = 20.dp, bottom = 112.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        item { PageIntro(title, description) }
        items(rows) { label -> Card { Row(Modifier.fillMaxWidth().padding(16.dp), verticalAlignment = Alignment.CenterVertically) { Text(label, Modifier.weight(1f)); Icon(Icons.Outlined.ChevronRight, null, tint = MaterialTheme.colorScheme.onSurfaceVariant) } } }
        item { Caption("These are planned interaction points. No credentials are created, imported, or stored from this page yet.") }
    }
}

@Composable
private fun SimplePage(
    title: String,
    description: String,
    links: List<NavItem>,
    navigate: (Page) -> Unit,
    modifier: Modifier = Modifier
) {
    LazyColumn(modifier.fillMaxSize(), contentPadding = PaddingValues(start = 20.dp, top = 20.dp, end = 20.dp, bottom = 112.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        item { PageIntro(title, description) }
        if (links.isEmpty()) {
            item { EmptyCard("Nothing to show yet", "This area will populate as the related SSH capability becomes available.", Icons.Outlined.MoreHoriz) }
        } else {
            items(links) { item ->
                Card(onClick = { navigate(item.page) }) {
                    Row(
                        Modifier.fillMaxWidth().padding(15.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(item.title, fontWeight = FontWeight.SemiBold)
                            Text(
                                item.subtitle,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                style = MaterialTheme.typography.bodySmall,
                            )
                        }
                        Icon(Icons.Outlined.ChevronRight, contentDescription = "Open ${item.title}")
                    }
                }
            }
        }
    }
}

@Composable
private fun NavigationPlaceholderPage(
    title: String,
    description: String,
    status: String,
    links: List<NavItem>,
    navigate: (Page) -> Unit,
    modifier: Modifier = Modifier,
) {
    LazyColumn(
        modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 20.dp, top = 20.dp, end = 20.dp, bottom = 112.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item { PageIntro(title, description) }
        item { InfoCard("Implementation status", status) }
        if (links.isNotEmpty()) {
            item { SectionLabel("Continue") }
            items(links) { item ->
                Card(onClick = { navigate(item.page) }) {
                    Row(
                        Modifier.fillMaxWidth().padding(15.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(item.title, fontWeight = FontWeight.SemiBold)
                            Text(
                                item.subtitle,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                style = MaterialTheme.typography.bodySmall,
                            )
                        }
                        Icon(Icons.Outlined.ChevronRight, contentDescription = "Open ${item.title}")
                    }
                }
            }
        }
        item { Caption("Placeholder navigation only. No SSH connection, remote command, file transfer, port binding, or credential operation is performed here.") }
    }
}

@Composable
private fun HostRouteLoadingPage(
    title: String,
    isLoading: Boolean,
    loadError: String?,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier.fillMaxSize().padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Text(title, style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
        Text(
            loadError ?: if (isLoading) "Loading saved connection…" else "This saved connection is no longer available.",
            color = if (loadError == null) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.error,
        )
        if (loadError != null) {
            Button(onClick = onRetry) { Text("Retry") }
        }
    }
}

@Composable
private fun PageIntro(title: String, description: String) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(title, style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
        Text(description, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun EmptyCard(title: String, detail: String, icon: androidx.compose.ui.graphics.vector.ImageVector, onClick: (() -> Unit)? = null) {
    Card { Column(Modifier.fillMaxWidth().padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Icon(icon, null, Modifier.size(36.dp), tint = MaterialTheme.colorScheme.primary)
        Text(title, style = MaterialTheme.typography.titleLarge)
        Text(detail, color = MaterialTheme.colorScheme.onSurfaceVariant)
        onClick?.let { action -> Button(onClick = action) { Text("Add connection") } }
    } }
}

@Composable
private fun ActionRow(title: String, subtitle: String, icon: androidx.compose.ui.graphics.vector.ImageVector, onClick: () -> Unit) {
    Card(onClick = onClick) {
        Row(Modifier.fillMaxWidth().padding(15.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(icon, null, tint = MaterialTheme.colorScheme.primary)
            Column(Modifier.weight(1f).padding(start = 12.dp)) {
                Text(title, fontWeight = FontWeight.SemiBold)
                Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Icon(Icons.Outlined.ChevronRight, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun InfoCard(title: String, detail: String) {
    Card { Column(Modifier.padding(15.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(title, fontWeight = FontWeight.SemiBold)
        Text(detail, color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium)
    } }
}

@Composable
private fun StatusCard(title: String, status: String) {
    Card { Row(Modifier.fillMaxWidth().padding(15.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(Icons.Outlined.Shield, null, tint = MaterialTheme.colorScheme.tertiary)
        Column(Modifier.weight(1f).padding(start = 12.dp)) {
            Text(title, fontWeight = FontWeight.SemiBold)
            Text(status, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    } }
}

@Composable
private fun SettingRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onChange: (Boolean) -> Unit
) = SettingRow(title, subtitle, checked, enabled = true, onChange = onChange)

@Composable
private fun SettingRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    enabled: Boolean,
    onChange: (Boolean) -> Unit
) {
    Card { Row(Modifier.fillMaxWidth().padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f).padding(end = 12.dp)) {
            Text(title, fontWeight = FontWeight.SemiBold)
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Switch(checked = checked, onCheckedChange = onChange, enabled = enabled)
    } }
}

private const val ROOT_GROUP_LABEL = "No parent (root)"

private fun HostGroup.parentOptionLabel(): String =
    "$name · [$id]"

@Composable
private fun GroupParentPicker(
    groups: List<HostGroup>,
    selectedParentId: String?,
    enabled: Boolean = true,
    onSelect: (String?) -> Unit,
) {
    var expanded by remember { mutableStateOf(false) }
    val selectedLabel = groups.firstOrNull { it.id == selectedParentId }
        ?.let { it.parentOptionLabel() } ?: ROOT_GROUP_LABEL
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text("Parent group", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
        TextButton(enabled = enabled, onClick = { expanded = true }) { Text(selectedLabel) }
        DropdownMenu(expanded = expanded && enabled, onDismissRequest = { expanded = false }) {
            DropdownMenuItem(text = { Text(ROOT_GROUP_LABEL) }, onClick = {
                onSelect(null)
                expanded = false
            })
            groups.forEach { group ->
                DropdownMenuItem(
                    text = { Text(group.parentOptionLabel()) },
                    enabled = enabled,
                    onClick = {
                        onSelect(group.id)
                        expanded = false
                    },
                )
            }
        }
    }
}

@Composable
private fun ChoiceRow(title: String, selected: String, options: List<String>, enabled: Boolean = true, onSelect: (String) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            options.forEach { option -> FilterChip(selected = option == selected, enabled = enabled, onClick = { onSelect(option) }, label = { Text(option) }) }
        }
    }
}

@Composable
private fun SectionLabel(text: String) {
    Text(text, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
}

@Composable
private fun Caption(text: String) {
    Text(text, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

@Composable
private fun PreviewCard() {
    Card { Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("Live preview", fontWeight = FontWeight.SemiBold)
        Text("A sample surface using the selected app theme.")
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Box(Modifier.weight(1f).height(34.dp).background(MaterialTheme.colorScheme.primary, RoundedCornerShape(10.dp)))
            Box(Modifier.weight(1f).height(34.dp).background(MaterialTheme.colorScheme.secondary, RoundedCornerShape(10.dp)))
            Box(Modifier.weight(1f).height(34.dp).background(MaterialTheme.colorScheme.tertiary, RoundedCornerShape(10.dp)))
        }
        FilledTonalButton(onClick = {}, modifier = Modifier.fillMaxWidth()) { Text("Sample action") }
    } }
}

@Composable
private fun TerminalPreview() {
    Card(colors = CardDefaults.cardColors(containerColor = Color(0xFF101810))) {
        Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text("user@server:~$ ", color = Color(0xFF9BCB8B))
            Text("uname -a", color = Color(0xFFE2E8E0))
            Text("Linux server 6.8.0 x86_64 GNU/Linux", color = Color(0xFF9BCB8B))
            Text("user@server:~$ ", color = Color(0xFF9BCB8B))
        }
    }
}
