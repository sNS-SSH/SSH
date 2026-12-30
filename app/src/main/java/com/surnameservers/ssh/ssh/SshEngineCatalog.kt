package com.surnameservers.ssh.ssh

/**
 * Stable product identifiers. These are not dependency coordinates and do not imply that an
 * implementation is integrated or safe to use yet.
 */
enum class SshEngineId {
    CBSSH,
    SSHJ,
    MWIEDE_JSCH,
    LIBSSH2,
}

enum class EngineIntegrationStatus {
    NOT_INTEGRATED,
    EXPERIMENTAL,
    DEVICE_VERIFIED,
}

enum class EngineCapability {
    ED25519_USER_AUTH,
    ED25519_HOST_KEYS,
    OPENSSH_FIDO_SECURITY_KEY_WIRE,
    MLKEM768_X25519_KEX,
    SFTP,
    PORT_FORWARDING,
    CONFIGURABLE_LEGACY_ALGORITHMS,
}

data class SshEngineDescriptor(
    val id: SshEngineId,
    val displayName: String,
    val role: String,
    val integrationStatus: EngineIntegrationStatus,
    /** Upstream-documented capabilities only; never treated as app-verified support. */
    val upstreamCapabilities: Set<EngineCapability>,
    val limitations: List<String>,
)

object SshEngineCatalog {
    val candidates = listOf(
        SshEngineDescriptor(
            id = SshEngineId.CBSSH,
            displayName = "ConnectBot SSH (cbssh)",
            role = "Default interactive SSH engine",
            integrationStatus = EngineIntegrationStatus.EXPERIMENTAL,
            upstreamCapabilities = setOf(
                EngineCapability.ED25519_USER_AUTH,
                EngineCapability.ED25519_HOST_KEYS,
                EngineCapability.OPENSSH_FIDO_SECURITY_KEY_WIRE,
                EngineCapability.MLKEM768_X25519_KEX,
                EngineCapability.SFTP,
                EngineCapability.PORT_FORWARDING,
            ),
            limitations = listOf(
                "Password, Vault software-key, and YubiKey FIDO2 USB/NFC authentication are wired through cbssh AuthHandler; hardware/server acceptance remains pending.",
                "The terminal uses ConnectBot termlib/libvterm for VT/ANSI rendering; native ABI and real-device terminal behavior still require validation.",
                "Runtime integration is experimental until Android builds and real-server/device acceptance pass.",
            ),
        ),
        SshEngineDescriptor(
            id = SshEngineId.SSHJ,
            displayName = "SSHJ",
            role = "Selectable modern compatibility engine",
            integrationStatus = EngineIntegrationStatus.EXPERIMENTAL,
            upstreamCapabilities = setOf(
                EngineCapability.ED25519_USER_AUTH,
                EngineCapability.ED25519_HOST_KEYS,
                EngineCapability.OPENSSH_FIDO_SECURITY_KEY_WIRE,
                EngineCapability.MLKEM768_X25519_KEX,
                EngineCapability.SFTP,
                EngineCapability.PORT_FORWARDING,
                EngineCapability.CONFIGURABLE_LEGACY_ALGORITHMS,
            ),
            limitations = listOf(
                "Password, Vault software-key, and app YubiKey FIDO2 USB/NFC authentication are wired through SSHJ SecurityKeySigner; hardware/server acceptance remains pending.",
                "ML-KEM requires a platform JCA provider; the app does not globally register BouncyCastle.",
                "Runtime integration is experimental until Android builds and real-server/device acceptance pass.",
            ),
        ),
        SshEngineDescriptor(
            id = SshEngineId.MWIEDE_JSCH,
            displayName = "JSch (mwiede fork)",
            role = "Selectable classical-KEX compatibility engine (explicit opt-in)",
            integrationStatus = EngineIntegrationStatus.EXPERIMENTAL,
            upstreamCapabilities = setOf(
                EngineCapability.ED25519_USER_AUTH,
                EngineCapability.ED25519_HOST_KEYS,
                EngineCapability.SFTP,
                EngineCapability.PORT_FORWARDING,
                EngineCapability.CONFIGURABLE_LEGACY_ALGORITHMS,
            ),
            limitations = listOf(
                "Password and Vault software-key shell authentication are implemented.",
                "FIDO2 signing and post-quantum negotiation are not provided by this app adapter.",
                "Runtime integration is experimental until Android builds and real-server/device acceptance pass.",
            ),
        ),
        SshEngineDescriptor(
            id = SshEngineId.LIBSSH2,
            displayName = "libssh2",
            role = "Deferred native specialist",
            integrationStatus = EngineIntegrationStatus.NOT_INTEGRATED,
            upstreamCapabilities = setOf(
                EngineCapability.ED25519_USER_AUTH,
                EngineCapability.ED25519_HOST_KEYS,
                EngineCapability.SFTP,
                EngineCapability.PORT_FORWARDING,
                EngineCapability.CONFIGURABLE_LEGACY_ALGORITHMS,
            ),
            limitations = listOf(
                "Would require JNI/NDK, native ABI coverage, and native-memory security review.",
                "Not justified unless JVM candidates fail a material requirement.",
            ),
        ),
    )

    val defaultEngine: SshEngineId = SshEngineId.CBSSH

    val selectable = candidates.filter { it.id in setOf(SshEngineId.CBSSH, SshEngineId.SSHJ, SshEngineId.MWIEDE_JSCH) }

    fun find(id: SshEngineId): SshEngineDescriptor = candidates.first { it.id == id }
}

/** Engine choice is a connection preference; the renderer is deliberately a different setting. */
sealed interface SshEnginePreference {
    data object Automatic : SshEnginePreference
    data class Pinned(val engineId: SshEngineId) : SshEnginePreference
}

data class ConnectionEngineSettings(
    val appDefault: SshEnginePreference = SshEnginePreference.Pinned(SshEngineCatalog.defaultEngine),
    val connectionOverride: SshEnginePreference? = null,
) {
    fun effectivePreference(): SshEnginePreference = connectionOverride ?: appDefault
}

sealed interface EngineSelectionDecision {
    data class Selected(val engineId: SshEngineId) : EngineSelectionDecision
    data class Rejected(val reason: String) : EngineSelectionDecision
}

object SshEngineSelectionPolicy {
    /**
     * Integrated and experimental adapters may be selected explicitly. Release capability claims
     * still require device verification; required capabilities are checked against app-verified
     * capabilities supplied by the runtime, never the upstream catalog.
     */
    fun selectPinned(
        engine: SshEngineDescriptor,
        verifiedCapabilities: Set<EngineCapability>,
        requiredCapabilities: Set<EngineCapability>,
        sessionActive: Boolean,
        currentEngine: SshEngineId?,
    ): EngineSelectionDecision {
        if (sessionActive && currentEngine != engine.id) {
            return EngineSelectionDecision.Rejected(
                "Disconnect before changing the SSH engine."
            )
        }
        if (engine.integrationStatus == EngineIntegrationStatus.NOT_INTEGRATED) {
            return EngineSelectionDecision.Rejected(
                "${engine.displayName} has no runtime adapter."
            )
        }
        val missing = requiredCapabilities - verifiedCapabilities
        if (missing.isNotEmpty()) {
            return EngineSelectionDecision.Rejected(
                "${engine.displayName} cannot satisfy required security capabilities: " +
                    missing.joinToString()
            )
        }
        return EngineSelectionDecision.Selected(engine.id)
    }
}
