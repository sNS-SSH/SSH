package com.surnameservers.ssh.domain

import com.surnameservers.ssh.ssh.SshPortForwardSpec
import com.surnameservers.ssh.ssh.SshPortForwardType
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Test

class SshPortForwardPolicyTest {
    private fun rule(
        type: SshPortForwardType = SshPortForwardType.LOCAL,
        bindHost: String = "127.0.0.1",
        bindPort: Int = 8080,
        targetHost: String? = "127.0.0.1",
        targetPort: Int? = 80,
        acknowledged: Boolean = false,
    ) = SshPortForwardSpec(
        id = "forward-1",
        hostId = "host-1",
        name = "Test forward",
        type = type,
        bindHost = bindHost,
        bindPort = bindPort,
        targetHost = targetHost,
        targetPort = targetPort,
        remoteExposureAcknowledged = acknowledged,
    )

    @Test
    fun acceptsLoopbackLocalForward() {
        SshPortForwardPolicy.validate(rule())
    }

    @Test
    fun rejectsLocalListenerExposedOnAllInterfaces() {
        assertThrows(IllegalArgumentException::class.java) {
            SshPortForwardPolicy.validate(rule(bindHost = "0.0.0.0"))
        }
    }

    @Test
    fun acceptsDynamicSocksWithoutFixedDestination() {
        SshPortForwardPolicy.validate(
            rule(
                type = SshPortForwardType.DYNAMIC,
                bindPort = 1080,
                targetHost = null,
                targetPort = null,
            ),
        )
    }

    @Test
    fun rejectsDynamicSocksWithFixedDestination() {
        assertThrows(IllegalArgumentException::class.java) {
            SshPortForwardPolicy.validate(
                rule(type = SshPortForwardType.DYNAMIC, bindPort = 1080),
            )
        }
    }

    @Test
    fun remoteWildcardListenerRequiresExplicitExposureAcknowledgement() {
        assertThrows(IllegalArgumentException::class.java) {
            SshPortForwardPolicy.validate(
                rule(
                    type = SshPortForwardType.REMOTE,
                    bindHost = "0.0.0.0",
                    bindPort = 18080,
                ),
            )
        }
        SshPortForwardPolicy.validate(
            rule(
                type = SshPortForwardType.REMOTE,
                bindHost = "0.0.0.0",
                bindPort = 18080,
                acknowledged = true,
            ),
        )
    }

    @Test
    fun rejectsMalformedDestinationAddressesWithoutDnsLookup() {
        listOf("bad host", "https://example.com", "host/path", "256.1.1.1", "2001:::1").forEach { invalid ->
            assertThrows(IllegalArgumentException::class.java, {
                SshPortForwardPolicy.validate(rule(targetHost = invalid))
            }, "$invalid must be rejected")
        }
        listOf("example.com", "service.internal", "192.0.2.10", "2001:db8::10").forEach { valid ->
            SshPortForwardPolicy.validate(rule(targetHost = valid))
        }
    }

    @Test
    fun rejectsInvalidListeningAndDestinationPorts() {
        assertThrows(IllegalArgumentException::class.java) {
            SshPortForwardPolicy.validate(rule(bindPort = 65536))
        }
        assertThrows(IllegalArgumentException::class.java) {
            SshPortForwardPolicy.validate(rule(targetPort = 0))
        }
    }
}
