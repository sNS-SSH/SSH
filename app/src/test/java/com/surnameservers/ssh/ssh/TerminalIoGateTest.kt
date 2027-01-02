package com.surnameservers.ssh.ssh

import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import java.util.concurrent.atomic.AtomicInteger

class TerminalIoGateTest {
    @Test
    fun operationsOnOneTerminalNeverRunConcurrently() = runBlocking {
        val gate = TerminalIoGate()
        val active = AtomicInteger(0)
        val maximumActive = AtomicInteger(0)

        suspend fun operation() {
            val now = active.incrementAndGet()
            maximumActive.updateAndGet { previous -> maxOf(previous, now) }
            try {
                delay(25)
            } finally {
                active.decrementAndGet()
            }
        }

        val first = async { gate.run { operation() } }
        val second = async { gate.run { operation() } }
        val third = async { gate.run { operation() } }
        first.await()
        second.await()
        third.await()

        assertEquals(1, maximumActive.get())
        assertEquals(0, active.get())
    }
}
