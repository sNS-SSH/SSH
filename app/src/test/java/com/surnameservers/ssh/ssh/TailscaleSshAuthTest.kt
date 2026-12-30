package com.surnameservers.ssh.ssh

import org.junit.Assert.assertEquals
import org.junit.Test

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
