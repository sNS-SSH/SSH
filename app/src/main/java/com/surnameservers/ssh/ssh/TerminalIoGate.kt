package com.surnameservers.ssh.ssh

import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * Serializes operations on one interactive terminal session.
 *
 * Terminal keyboard callbacks and PTY resize callbacks can be emitted independently by the
 * UI. SSH libraries do not all guarantee that concurrent writes/resizes are safe, so callers
 * share one gate for the lifetime of the terminal.
 */
class TerminalIoGate {
    private val mutex = Mutex()

    suspend fun run(operation: suspend () -> Unit) {
        mutex.withLock { operation() }
    }
}
