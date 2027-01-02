package com.surnameservers.ssh.domain

import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test

class ConnectionValidatorTest {
    @Test fun acceptsDnsIpv4AndIpv6Addresses() {
        listOf("server.example.com","192.0.2.10","2001:db8::1","::1",
            "2001:db8:0:0:0:0:0:1","::ffff:192.0.2.1").forEach {
            assertTrue(ConnectionValidator.isValidAddress(it), "Expected valid: $it")
        }
    }
    @Test fun rejectsMalformedAddressesWithoutDnsLookup() {
        listOf("","bad host","-bad.example","256.1.1.1","192.168.1","2001:::1",
            "a..b","host.example/","1:2:3:4:5:6:7:8:",":1:2:3:4:5:6:7:8"," :1:2:3:4:5:6:7:8").forEach {
            assertFalse(ConnectionValidator.isValidAddress(it), "Expected invalid: $it")
        }
    }
    @Test fun rejectsMalformedIpv4TailsAndSignedOctets() {
        listOf(
            "192.0.2.1::",
            "::ffff:192.+0.2.1",
            "::ffff:192.-1.2.1",
            "192。0。2。999",
            "::１",
        ).forEach {
            assertFalse(ConnectionValidator.isValidAddress(it), "Expected invalid: $it")
        }
        assertTrue(ConnectionValidator.isValidAddress("::192.0.2.1"))
        assertTrue(ConnectionValidator.isValidAddress("::ffff:192.0.2.1"))
    }

    @Test fun duplicateNamesStayWithinTheHostNameLimit() {
        val duplicate = ConnectionValidator.duplicateName("x".repeat(80))
        assertEquals(80, duplicate.length)
        assertEquals(HostValidationResult.Valid, ConnectionValidator.validate(duplicate, "host.example", "admin", "22"))
        val emojiBoundary = ConnectionValidator.duplicateName("x".repeat(74) + "😀")
        assertEquals("x".repeat(74) + " copy", emojiBoundary)
        assertEquals(HostValidationResult.Valid, ConnectionValidator.validate(emojiBoundary, "host.example", "admin", "22"))
    }

    @Test fun validatesPortBoundariesAndRequiredFields() {
        assertEquals(HostValidationResult.Valid,ConnectionValidator.validate("prod","host.example","admin","1"))
        assertEquals(HostValidationResult.Valid,ConnectionValidator.validate("prod","host.example","admin","65535"))
        assertTrue(ConnectionValidator.validate("prod","host.example","admin","0") is HostValidationResult.Invalid)
        assertTrue(ConnectionValidator.validate("prod","host.example","admin","65536") is HostValidationResult.Invalid)
        assertTrue(ConnectionValidator.validate("","host.example","admin","22") is HostValidationResult.Invalid)
        assertTrue(ConnectionValidator.validate("prod","host.example","bad user","22") is HostValidationResult.Invalid)
    }
}
