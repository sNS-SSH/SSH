package com.surnameservers.ssh.security

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

class VaultIdentityKindCodecTest {
    @Test
    fun tailscaleIdentityUsesLegacyPasswordWireKindAndDecodesToNewKind() {
        val stored = VaultIdentityKindCodec.storedKind(
            VaultCredentialKind.TAILSCALE_SSH,
            TAILSCALE_SSH_CREDENTIAL_ID,
        )

        assertEquals(VaultCredentialKind.PASSWORD, stored)
        assertEquals(
            VaultCredentialKind.TAILSCALE_SSH,
            VaultIdentityKindCodec.decodedKind(stored.name, TAILSCALE_SSH_CREDENTIAL_ID),
        )
    }

    @Test
    fun ordinaryPasswordIdentityKeepsItsExistingWireKind() {
        val credentialId = "123e4567-e89b-42d3-a456-426614174000"
        assertEquals(
            VaultCredentialKind.PASSWORD,
            VaultIdentityKindCodec.storedKind(VaultCredentialKind.PASSWORD, credentialId),
        )
        assertEquals(
            VaultCredentialKind.PASSWORD,
            VaultIdentityKindCodec.decodedKind("PASSWORD", credentialId),
        )
    }
}
