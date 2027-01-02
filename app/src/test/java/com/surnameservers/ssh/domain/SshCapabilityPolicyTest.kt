package com.surnameservers.ssh.domain

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

class SshCapabilityPolicyTest {
    @Test
    fun fido2IsARequiredProductGate() {
        assertEquals(
            CapabilityStatus.REQUIRED,
            InitialCapabilityPolicy.statusOf(SshCapability.FIDO2_SECURITY_KEY_AUTH)
        )
    }

    @Test
    fun hybridPostQuantumKexIsARequiredProductGate() {
        assertEquals(
            CapabilityStatus.REQUIRED,
            InitialCapabilityPolicy.statusOf(SshCapability.MLKEM768_X25519_KEX)
        )
    }

    @Test
    fun allYubiKeyPathsHaveIndependentIntegrationGates() {
        listOf(
            SshCapability.YUBIKEY_USB,
            SshCapability.YUBIKEY_NFC,
            SshCapability.YUBIKEY_PIV,
        ).forEach { capability ->
            assertEquals(
                CapabilityStatus.INTEGRATION_PENDING,
                InitialCapabilityPolicy.statusOf(capability)
            )
        }
    }

    @Test
    fun pivHasItsOwnIntegrationGate() {
        assertEquals(
            CapabilityStatus.INTEGRATION_PENDING,
            InitialCapabilityPolicy.statusOf(SshCapability.YUBIKEY_PIV)
        )
    }
}
