package com.surnameservers.ssh.security

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class SshKeyTypeTest {
    @Test
    fun recommendedCatalogContainsModernDefaultsOnly() {
        assertEquals(listOf(SshKeyType.ED25519, SshKeyType.RSA_3072), SshKeyType.recommended)
        assertTrue(SshKeyType.legacyTypes.all { it.warning?.isNotBlank() == true })
    }

    @Test
    fun everySupportedTypeProducesAnOpenSshPublicKeyAndFingerprint() {
        SshKeyType.entries.forEach { type ->
            val pair = type.generate()
            val publicLine = type.openSshPublicKey(pair)
            val expectedPrefix = when (type) {
                SshKeyType.ED25519 -> "ssh-ed25519 "
                SshKeyType.RSA_3072, SshKeyType.RSA_2048 -> "ssh-rsa "
                SshKeyType.ECDSA_P256 -> "ecdsa-sha2-nistp256 "
                SshKeyType.ECDSA_P384 -> "ecdsa-sha2-nistp384 "
                SshKeyType.ECDSA_P521 -> "ecdsa-sha2-nistp521 "
                SshKeyType.DSA_1024 -> "ssh-dss "
            }
            assertTrue(publicLine.startsWith(expectedPrefix), "$type must encode the correct SSH key algorithm")
            assertTrue(sshPublicKeyFingerprint(publicLine).startsWith("SHA256:"))
        }
    }

    @Test
    fun rsaKeySizeIsConfigurableButRecommendedAndLegacyBoundariesAreEnforced() {
        val pair = SshKeyType.RSA_3072.generate(4096)
        val publicKey = pair.public as java.security.interfaces.RSAPublicKey
        assertEquals(4096, publicKey.modulus.bitLength())

        try {
            SshKeyType.RSA_3072.generate(2048)
            throw AssertionError("Recommended RSA must not allow legacy 2048-bit generation.")
        } catch (_: IllegalArgumentException) {
            assertTrue(true)
        }
    }

    @Test
    fun publicKeyCommentIsAppendedWithoutChangingFingerprintMaterial() {
        val pair = SshKeyType.ED25519.generate()
        val withoutComment = SshKeyType.ED25519.openSshPublicKey(pair)
        val withComment = SshKeyType.ED25519.openSshPublicKey(pair, "workstation@example test")
        assertTrue(withComment.endsWith(" workstation@example test"))
        assertEquals(sshPublicKeyFingerprint(withoutComment), sshPublicKeyFingerprint(withComment))
    }

    @Test
    fun unknownStoredAlgorithmDoesNotBreakInventoryLookup() {
        assertEquals(null, SshKeyType.findById("future-algorithm-v99"))
        assertEquals(SshKeyType.ED25519, SshKeyType.fromId(SshKeyType.ED25519.id))
    }

    @Test
    fun legacyDsaIsExplicitlyMarkedAsObsolete() {
        assertTrue(SshKeyType.DSA_1024.legacy)
        assertTrue(SshKeyType.DSA_1024.warning!!.contains("obsolete"))
        assertTrue(SshKeyType.DSA_1024.warning!!.contains("disabled by default"))
    }
}
