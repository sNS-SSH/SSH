package com.surnameservers.ssh.ssh

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Test

class TailscaleSshAuthTest {
    @Test
    fun addsTailscaleCompatibilitySuffixWithoutChangingStoredUsername() {
        assertEquals("ubuntu+password", TailscaleSshAuth.username("ubuntu"))
    }

    @Test
    fun rejectsAlreadySuffixedUsernameToAvoidDoubleEncoding() {
        assertThrows(IllegalArgumentException::class.java) {
            TailscaleSshAuth.username("ubuntu+password")
        }
    }

    @Test
    fun rejectsBlankUsername() {
        assertThrows(IllegalArgumentException::class.java) {
            TailscaleSshAuth.username("   ")
        }
    }

    @Test
    fun rejectsUsernameWithLeadingOrTrailingWhitespace() {
        assertThrows(IllegalArgumentException::class.java) {
            TailscaleSshAuth.username(" ubuntu ")
        }
    }
}
