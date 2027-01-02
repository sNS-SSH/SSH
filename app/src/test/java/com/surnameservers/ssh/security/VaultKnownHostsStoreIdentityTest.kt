package com.surnameservers.ssh.security

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Test

class VaultKnownHostsStoreIdentityTest {
    @Test
    fun normalizesHostnamePortAndBracketedHostnamePortToOneIdentity() {
        assertEquals("bastion.example.com", VaultKnownHostsStore.canonicalHostIdentity("bastion.example.com"))
        assertEquals("bastion.example.com", VaultKnownHostsStore.canonicalHostIdentity("bastion.example.com:22"))
        assertEquals("bastion.example.com", VaultKnownHostsStore.canonicalHostIdentity("[bastion.example.com]:22"))
        assertEquals("[bastion.example.com]:2222", VaultKnownHostsStore.canonicalHostIdentity("bastion.example.com:2222"))
        assertEquals("[bastion.example.com]:2222", VaultKnownHostsStore.canonicalHostIdentity("[BASTION.EXAMPLE.COM]:2222"))
        assertEquals("[bastion.example.com]:2222", VaultKnownHostsStore.canonicalHostIdentity("bastion.example.com", 2222))
    }

    @Test
    fun canonicalizesIpv6WithAndWithoutExplicitPort() {
        assertEquals("2001:db8::1", VaultKnownHostsStore.canonicalHostIdentity("2001:DB8::1"))
        assertEquals("2001:db8::1", VaultKnownHostsStore.canonicalHostIdentity("[2001:db8::1]:22"))
        assertEquals("[2001:db8::1]:2222", VaultKnownHostsStore.canonicalHostIdentity("[2001:db8::1]:2222"))
        assertEquals("[2001:db8::1]:2222", VaultKnownHostsStore.canonicalHostIdentity("2001:db8::1", 2222))
        assertEquals("2001:db8::1:2222", VaultKnownHostsStore.canonicalHostIdentity("2001:db8::1:2222"))
    }

    @Test
    fun rejectsOutOfRangePorts() {
        assertThrows(IllegalArgumentException::class.java) {
            VaultKnownHostsStore.canonicalHostIdentity("bastion.example.com:65536")
        }
    }
}
