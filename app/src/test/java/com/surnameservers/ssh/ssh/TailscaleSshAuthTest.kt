package com.surnameservers.ssh.ssh

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

class TailscaleSshAuthTest {
    @Test
    fun addsTailscaleCompatibilitySuffixWithoutChangingStoredUsername() {
        assertEquals("ubuntu+password", TailscaleSshAuth.username("ubuntu"))
    }

    @Test(expected = IllegalArgumentException::class)
    fun rejectsAlreadySuffixedUsernameToAvoidDoubleEncoding() {
        TailscaleSshAuth.username("ubuntu+password")
    }

    @Test(expected = IllegalArgumentException::class)
    fun rejectsBlankUsername() {
        TailscaleSshAuth.username("   ")
    }

    @Test(expected = IllegalArgumentException::class)
    fun rejectsUsernameWithLeadingOrTrailingWhitespace() {
        TailscaleSshAuth.username(" ubuntu ")
    }
}
