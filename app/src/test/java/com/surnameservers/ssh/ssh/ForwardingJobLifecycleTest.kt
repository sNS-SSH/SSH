package com.surnameservers.ssh.ssh

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.supervisorScope
import kotlinx.coroutines.withTimeout
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.io.IOException
import java.util.concurrent.atomic.AtomicBoolean

class ForwardingJobLifecycleTest {
    @Test
    fun failedDirectionClosesItsPeerTransportImmediately() = runBlocking {
        supervisorScope {
            val closed = CompletableDeferred<Unit>()
            val job = async {
                throw IOException("stream failed")
            }
            job.closeTransportOnFailure { closed.complete(Unit) }

            withTimeout(3_000) { closed.await() }
            runCatching { job.await() }
            assertTrue(closed.isCompleted)
        }
    }

    @Test
    fun normallyCompletedDirectionPreservesHalfClosedTransport() = runBlocking {
        val closed = AtomicBoolean(false)
        val job = async { }
        job.await()
        job.closeTransportOnFailure { closed.set(true) }

        assertFalse(closed.get())
    }

    @Test
    fun cancelledDirectionClosesItsPeerTransport() = runBlocking {
        val closed = CompletableDeferred<Unit>()
        val job = async { awaitCancellation() }
        job.closeTransportOnFailure { closed.complete(Unit) }
        job.cancelAndJoin()

        withTimeout(3_000) { closed.await() }
        assertTrue(closed.isCompleted)
    }

    @Test
    fun remoteForwardHandleBecomesInactiveAfterPeerDisconnect() = runBlocking {
        var stopRequested = false
        val handle = ManagedSshPortForwardHandle("127.0.0.1", 2222) {
            stopRequested = true
        }

        handle.markInactiveAfterDisconnect()
        handle.stop()

        assertFalse(handle.isActive)
        assertFalse(stopRequested)
    }
}
