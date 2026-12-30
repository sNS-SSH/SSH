package com.surnameservers.ssh.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

/** Shared dirty-state signal so system Back and the app-bar Back use the same discard guard. */
internal object VaultFormNavigationState {
    var hasUnsavedChanges by mutableStateOf(false)
        private set

    fun update(isDirty: Boolean) {
        hasUnsavedChanges = isDirty
    }

    fun clear() {
        hasUnsavedChanges = false
    }
}
