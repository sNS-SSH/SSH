package com.surnameservers.ssh.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ExternalUriLauncherTest {
    @Test
    fun reportsUnavailableHandlerWhenUriCannotBeOpened() {
        var unavailableReported = false

        openExternalUriSafely(
            uri = "https://example.com",
            openUri = { throw IllegalArgumentException("No handler available") },
            onUnavailable = { unavailableReported = true }
        )

        assertTrue(unavailableReported)
    }

    @Test
    fun opensUriWithoutReportingUnavailableHandler() {
        var openedUri: String? = null
        var unavailableReported = false

        openExternalUriSafely(
            uri = "https://example.com",
            openUri = { openedUri = it },
            onUnavailable = { unavailableReported = true }
        )

        assertEquals("https://example.com", openedUri)
        assertTrue(!unavailableReported)
    }
}
