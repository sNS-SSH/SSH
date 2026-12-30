package com.surnameservers.ssh.ui

/**
 * Opens an external URI without allowing a missing URI handler to crash the UI.
 */
internal fun openExternalUriSafely(
    uri: String,
    openUri: (String) -> Unit,
    onUnavailable: () -> Unit
) {
    try {
        openUri(uri)
    } catch (_: IllegalArgumentException) {
        onUnavailable()
    }
}
