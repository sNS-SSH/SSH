package com.surnameservers.ssh.ssh

import kotlinx.coroutines.async
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import java.io.DataInputStream
import java.io.IOException
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.net.ServerSocket
import java.net.Socket
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicReference

class DynamicSocksForwardingTest {
    @Test
    fun localListenerRelaysAndStops() = runBlocking {
        val port = freePort()
        val server = LocalSocketForwardingServer.start("127.0.0.1", port) { socket ->
            val value = socket.getInputStream().read()
            socket.getOutputStream().write(value)
            socket.getOutputStream().flush()
        }
        try {
            Socket("127.0.0.1", port).use { client ->
                client.soTimeout = 3_000
                client.getOutputStream().apply { write(0x42); flush() }
                assertEquals(0x42, client.getInputStream().read())
            }
        } finally {
            server.stop()
            server.stop()
        }
        assertFalse(server.isActive)
    }

    @Test
    fun stoppingListenerClosesAlreadyAcceptedClientSockets() = runBlocking {
        val port = freePort()
        val accepted = CompletableDeferred<Unit>()
        val server = LocalSocketForwardingServer.start("127.0.0.1", port) { socket ->
            accepted.complete(Unit)
            socket.getInputStream().read()
        }
        Socket("127.0.0.1", port).use { client ->
            client.soTimeout = 3_000
            withTimeout(3_000) { accepted.await() }
            server.stop()
            assertEquals(-1, client.getInputStream().read())
        }
        assertFalse(server.isActive)
    }

    @Test
    fun stopWaitsForEveryAcceptedClientRelayToReleaseItsSocket() = runBlocking {
        val port = freePort()
        val accepted = AtomicInteger()
        val completed = AtomicInteger()
        val bothAccepted = CompletableDeferred<Unit>()
        val server = LocalSocketForwardingServer.start("127.0.0.1", port) { socket ->
            if (accepted.incrementAndGet() == 2) bothAccepted.complete(Unit)
            try {
                socket.getInputStream().read()
                throw IOException("simulated relay failure during listener stop")
            } finally {
                completed.incrementAndGet()
            }
        }
        val clients = listOf(Socket("127.0.0.1", port), Socket("127.0.0.1", port))
        try {
            withTimeout(3_000) { bothAccepted.await() }
            server.stop()
            assertEquals(2, completed.get())
            assertFalse(server.isActive)
            assertNull(server.lastError.value)
        } finally {
            clients.forEach { runCatching { it.close() } }
            server.stop()
        }
    }

    @Test
    fun localListenerRejectsNonLoopbackBinding() {
        assertThrows(IllegalArgumentException::class.java) {
            runBlocking {
                LocalSocketForwardingServer.start("0.0.0.0", freePort()) { }
            }
        }
    }

    @Test
    fun localListenerPublishesPerClientForwardingErrors() = runBlocking {
        val port = freePort()
        val server = LocalSocketForwardingServer.start("127.0.0.1", port) {
            throw IOException("destination refused")
        }
        try {
            val observedError = async { server.lastError.filterNotNull().first() }
            Socket("127.0.0.1", port).use { it.soTimeout = 3_000 }
            assertEquals("destination refused", withTimeout(3_000) { observedError.await() })
            assertTrue(server.isActive)
        } finally {
            server.stop()
        }
    }

    @Test
    fun socks5ConnectSupportsDomainDestinations() = runBlocking {
        val port = freePort()
        val forwardedHost = AtomicReference<String?>()
        val forwardedPort = AtomicInteger(-1)
        val server = DynamicSocksForwardingServer.start("127.0.0.1", port) { socket, host, targetPort, onConnected ->
            forwardedHost.set(host)
            forwardedPort.set(targetPort)
            onConnected()
            val value = socket.getInputStream().read()
            socket.getOutputStream().write(value)
            socket.getOutputStream().flush()
        }
        try {
            Socket("127.0.0.1", port).use { client ->
                client.soTimeout = 3_000
                val input = client.getInputStream()
                val output = client.getOutputStream()
                output.write(byteArrayOf(5, 1, 0))
                output.flush()
                assertEquals(5, input.read())
                assertEquals(0, input.read())

                val host = "example.org".toByteArray(Charsets.UTF_8)
                output.write(byteArrayOf(5, 1, 0, 3, host.size.toByte()))
                output.write(host)
                output.write(byteArrayOf(0, 80))
                output.flush()

                assertEquals(5, input.read())
                assertEquals(0, input.read())
                val remainingReply = ByteArray(8)
                DataInputStream(input).readFully(remainingReply)

                output.write(0x41)
                output.flush()
                assertEquals(0x41, input.read())
            }
            assertEquals("example.org", forwardedHost.get())
            assertEquals(80, forwardedPort.get())
        } finally {
            server.stop()
        }
    }

    @Test
    fun socks5ConnectSupportsIpv4Destinations() = runBlocking {
        val port = freePort()
        val forwardedHost = CompletableDeferred<String>()
        val forwardedPort = CompletableDeferred<Int>()
        val server = DynamicSocksForwardingServer.start("127.0.0.1", port) { _, host, targetPort, onConnected ->
            forwardedHost.complete(host)
            forwardedPort.complete(targetPort)
            onConnected()
        }
        try {
            Socket("127.0.0.1", port).use { client ->
                client.soTimeout = 3_000
                val input = DataInputStream(client.getInputStream())
                val output = client.getOutputStream()
                output.write(byteArrayOf(5, 1, 0))
                output.flush()
                assertEquals(5, input.readUnsignedByte())
                assertEquals(0, input.readUnsignedByte())

                output.write(byteArrayOf(5, 1, 0, 1, 127, 0, 0, 1, 0, 80))
                output.flush()
                assertEquals(5, input.readUnsignedByte())
                assertEquals(0, input.readUnsignedByte())
                input.readFully(ByteArray(8))
            }
            assertEquals("127.0.0.1", withTimeout(3_000) { forwardedHost.await() })
            assertEquals(80, withTimeout(3_000) { forwardedPort.await() })
        } finally {
            server.stop()
        }
    }

    @Test
    fun socks5ConnectSupportsIpv6Destinations() = runBlocking {
        val port = freePort()
        val forwardedHost = CompletableDeferred<String>()
        val server = DynamicSocksForwardingServer.start("127.0.0.1", port) { _, host, _, onConnected ->
            forwardedHost.complete(host)
            onConnected()
        }
        try {
            Socket("127.0.0.1", port).use { client ->
                client.soTimeout = 3_000
                val input = DataInputStream(client.getInputStream())
                val output = client.getOutputStream()
                output.write(byteArrayOf(5, 1, 0))
                output.flush()
                assertEquals(5, input.readUnsignedByte())
                assertEquals(0, input.readUnsignedByte())

                val loopback = ByteArray(16).also { it[15] = 1 }
                output.write(byteArrayOf(5, 1, 0, 4))
                output.write(loopback)
                output.write(byteArrayOf(0, 80))
                output.flush()
                assertEquals(5, input.readUnsignedByte())
                assertEquals(0, input.readUnsignedByte())
                input.readFully(ByteArray(8))
            }
            val decoded = java.net.InetAddress.getByName(withTimeout(3_000) { forwardedHost.await() })
            assertTrue(decoded.isLoopbackAddress)
        } finally {
            server.stop()
        }
    }

    @Test
    fun socks5RejectsUnsupportedAddressType() = runBlocking {
        val port = freePort()
        var forwarded = false
        val server = DynamicSocksForwardingServer.start("127.0.0.1", port) { _, _, _, _ ->
            forwarded = true
        }
        try {
            Socket("127.0.0.1", port).use { client ->
                client.soTimeout = 3_000
                val input = DataInputStream(client.getInputStream())
                val output = client.getOutputStream()
                output.write(byteArrayOf(5, 1, 0))
                output.flush()
                assertEquals(5, input.readUnsignedByte())
                assertEquals(0, input.readUnsignedByte())
                output.write(byteArrayOf(5, 1, 0, 9))
                output.flush()
                assertEquals(5, input.readUnsignedByte())
                assertEquals(8, input.readUnsignedByte())
                input.readFully(ByteArray(8))
            }
            assertFalse(forwarded)
        } finally {
            server.stop()
        }
    }

    @Test
    fun socks5MalformedReservedFieldClosesOnlyTheClient() = runBlocking {
        val port = freePort()
        val server = DynamicSocksForwardingServer.start("127.0.0.1", port) { _, _, _, _ -> }
        try {
            val observedError = async { server.lastError.filterNotNull().first() }
            Socket("127.0.0.1", port).use { client ->
                client.soTimeout = 3_000
                val input = DataInputStream(client.getInputStream())
                val output = client.getOutputStream()
                output.write(byteArrayOf(5, 1, 0))
                output.flush()
                assertEquals(5, input.readUnsignedByte())
                assertEquals(0, input.readUnsignedByte())
                output.write(byteArrayOf(5, 1, 1, 1, 127, 0, 0, 1, 0, 80))
                output.flush()
                assertEquals(-1, input.read())
            }
            assertTrue(withTimeout(3_000) { observedError.await() }.contains("Invalid SOCKS5 request"))
            assertTrue(server.isActive)
        } finally {
            server.stop()
        }
    }

    @Test
    fun socks5RejectsUnsupportedBindCommand() = runBlocking {
        val port = freePort()
        var forwarded = false
        val server = DynamicSocksForwardingServer.start("127.0.0.1", port) { _, _, _, _ ->
            forwarded = true
        }
        try {
            Socket("127.0.0.1", port).use { client ->
                client.soTimeout = 3_000
                val input = client.getInputStream()
                val output = client.getOutputStream()
                output.write(byteArrayOf(5, 1, 0))
                output.flush()
                assertEquals(5, input.read())
                assertEquals(0, input.read())
                output.write(byteArrayOf(5, 2, 0, 1, 127, 0, 0, 1, 0, 80))
                output.flush()
                assertEquals(5, input.read())
                assertEquals(7, input.read())
            }
            assertFalse(forwarded)
        } finally {
            server.stop()
        }
    }

    @Test
    fun socks5RequiresNoAuthenticationMethod() = runBlocking {
        val port = freePort()
        val server = DynamicSocksForwardingServer.start("127.0.0.1", port) { _, _, _, _ -> }
        try {
            Socket("127.0.0.1", port).use { client ->
                client.soTimeout = 3_000
                client.getOutputStream().apply {
                    write(byteArrayOf(5, 1, 2))
                    flush()
                }
                assertEquals(5, client.getInputStream().read())
                assertEquals(255, client.getInputStream().read())
            }
        } finally {
            server.stop()
        }
    }

    private fun freePort(): Int = ServerSocket(0).use { it.localPort }
}
