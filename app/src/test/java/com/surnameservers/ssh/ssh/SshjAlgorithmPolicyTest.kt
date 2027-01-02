package com.surnameservers.ssh.ssh

import net.schmizz.sshj.DefaultConfig
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue

class SshjAlgorithmPolicyTest {
    @Test
    fun `cipher policy reorders available ciphers without dropping compatibility`() {
        val config = DefaultConfig()
        val originalNames = config.getCipherFactories().map { it.name }
        val preferredNames = listOf(
            "aes256-gcm@openssh.com",
            "aes128-gcm@openssh.com",
            "chacha20-poly1305@openssh.com",
            "aes256-ctr",
            "aes192-ctr",
            "aes128-ctr",
        )

        SshjAlgorithmPolicy.configure(config, requireHybridKex = false)

        val actualNames = config.getCipherFactories().map { it.name }
        val expectedPreferred = preferredNames.filter { it in originalNames }
        assertEquals(originalNames.toSet(), actualNames.toSet())
        assertEquals(expectedPreferred, actualNames.filter { it in preferredNames })
    }

    @Test
    fun `classical key exchange excludes X25519 when compatibility mode is selected`() {
        val config = DefaultConfig()

        SshjAlgorithmPolicy.configure(config, requireHybridKex = false)

        val actualNames = config.getKeyExchangeFactories().map { it.name }
        assertFalse(actualNames.any { it.contains("x25519") || it.contains("curve25519") })
        assertTrue("ecdh-sha2-nistp256" in actualNames)
        assertTrue("ext-info-c" in actualNames)
    }

    @Test
    fun `hybrid key exchange retains RFC 8308 extension advertisement`() {
        val config = DefaultConfig()

        SshjAlgorithmPolicy.configure(config, requireHybridKex = true)

        assertEquals(
            listOf("mlkem768x25519-sha256", "ext-info-c"),
            config.getKeyExchangeFactories().map { it.name },
        )
    }
}
