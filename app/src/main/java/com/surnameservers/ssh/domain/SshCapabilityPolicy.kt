package com.surnameservers.ssh.domain

/**
 * Product-level capability states are intentionally separate from library feature lists.
 * A capability becomes AVAILABLE only after Android integration and acceptance tests pass.
 */
enum class CapabilityStatus { REQUIRED, INTEGRATION_PENDING, DEFERRED, UNSUPPORTED }

enum class SshCapability {
    ED25519_USER_AUTH,
    ED25519_HOST_KEYS,
    FIDO2_SECURITY_KEY_AUTH,
    YUBIKEY_USB,
    YUBIKEY_NFC,
    YUBIKEY_PIV,
    MLKEM768_X25519_KEX,
    SNTRUP761_X25519_KEX,
    MLDSA44_ED25519_SIGNATURES,
}

data class CapabilityDecision(
    val capability: SshCapability,
    val status: CapabilityStatus,
    val explanation: String,
)

object InitialCapabilityPolicy {
    // cbssh is the default experimental runtime engine. SSHJ and mwiede/JSch are selectable
    // experimental alternatives. Upstream capability lists are not negotiated-algorithm evidence.
    val decisions = listOf(
        CapabilityDecision(SshCapability.ED25519_USER_AUTH, CapabilityStatus.REQUIRED,
            "Default user-authentication algorithm; three adapters are implemented, but server/device verification is pending."),
        CapabilityDecision(SshCapability.ED25519_HOST_KEYS, CapabilityStatus.REQUIRED,
            "Modern host-key baseline; all three adapters call the shared strict trust gate; interoperability tests are pending."),
        CapabilityDecision(SshCapability.FIDO2_SECURITY_KEY_AUTH, CapabilityStatus.REQUIRED,
            "YubiKey FIDO2/OpenSSH security-key authentication is a release gate."),
        CapabilityDecision(SshCapability.YUBIKEY_USB, CapabilityStatus.INTEGRATION_PENDING,
            "YubiKit USB-HID CTAP2 discovery and OpenSSH signer are wired to cbssh and SSHJ; real-key acceptance tests remain. JSch does not support this app signer and fails closed."),
        CapabilityDecision(SshCapability.YUBIKEY_NFC, CapabilityStatus.INTEGRATION_PENDING,
            "YubiKit NFC/APDU CTAP2 discovery and OpenSSH signer are wired to cbssh and SSHJ; real-key acceptance tests remain. JSch does not support this app signer and fails closed."),
        CapabilityDecision(SshCapability.YUBIKEY_PIV, CapabilityStatus.INTEGRATION_PENDING,
            "PIV is a separate smart-card capability with its own integration acceptance-test gate, independent of FIDO2; real-card acceptance remains pending."),
        CapabilityDecision(SshCapability.MLKEM768_X25519_KEX, CapabilityStatus.REQUIRED,
            "Required hybrid ML-KEM key exchange by default; a per-host classical compatibility opt-in is explicit and persisted."),
        CapabilityDecision(SshCapability.SNTRUP761_X25519_KEX, CapabilityStatus.INTEGRATION_PENDING,
            "Secondary hybrid KEX candidate; verify actual engine negotiation."),
        CapabilityDecision(SshCapability.MLDSA44_ED25519_SIGNATURES, CapabilityStatus.INTEGRATION_PENDING,
            "Hybrid host/user signatures are separate from hybrid key exchange."),
    )

    fun statusOf(capability: SshCapability): CapabilityStatus =
        decisions.first { it.capability == capability }.status
}
