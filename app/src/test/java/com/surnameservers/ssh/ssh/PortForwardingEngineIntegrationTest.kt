package com.surnameservers.ssh.ssh

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.channels.ReceiveChannel
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.withTimeout
import org.apache.sshd.common.cipher.BuiltinCiphers
import org.apache.sshd.server.SshServer
import org.apache.sshd.server.forward.AcceptAllForwardingFilter
import org.apache.sshd.server.forward.RejectAllForwardingFilter
import org.apache.sshd.server.keyprovider.SimpleGeneratorHostKeyProvider
import org.apache.sshd.server.shell.ProcessShellFactory
import org.junit.jupiter.api.Assertions.assertArrayEquals
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Assumptions.assumeTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.EnumSource
import java.io.Closeable
import java.io.DataInputStream
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket
import java.net.SocketException
import java.nio.file.Files
import java.util.concurrent.atomic.AtomicInteger
import kotlin.concurrent.thread

/**
 * Exercises the actual three SSH libraries against an embedded SSH server.
 *
 * These tests verify carried traffic, not merely that a local listener was opened.
 */
class PortForwardingEngineIntegrationTest {
    @Test
    fun everyEngineInteroperatesWithChaCha20Poly1305Peer() = runBlocking {
        val keyDirectory = Files.createTempDirectory("ssh-chacha-host-key")
        val server = newSshServer(keyDirectory.resolve("hostkey.ser")).apply {
            // Offer only ChaCha20-Poly1305 so a successful handshake proves that each
            // client can negotiate and use it in both directions.
            cipherFactories = listOf(BuiltinCiphers.cc20p1305_openssh)
        }
        try {
            server.start()
            for (engineId in supportedEngines) {
                val session = connect(server.port, engineId)
                val terminalOutput = Channel<ByteArray>(Channel.UNLIMITED)
                val outputJob = launch {
                    try {
                        session.output.collect { terminalOutput.send(it) }
                    } finally {
                        terminalOutput.close()
                    }
                }
                try {
                    assertTerminalRoundTrip(session, terminalOutput, "$engineId-chacha20-poly1305")
                } finally {
                    outputJob.cancelAndJoin()
                    session.close()
                }
            }
        } finally {
            runCatching { server.stop(true) }
            keyDirectory.toFile().deleteRecursively()
        }
    }

    @Test
    fun everyEngineCarriesLocalRemoteAndSocksTrafficOverItsAuthenticatedSession() = runBlocking {
        val keyDirectory = Files.createTempDirectory("ssh-forwarding-host-key")
        val server = newSshServer(keyDirectory.resolve("hostkey.ser"))
        val echo = EchoServer()
        try {
            server.start()
            for (engineId in supportedEngines) {
                val session = connect(server.port, engineId)
                try {
                    val local = session.startLocalPortForward(
                        bindHost = "127.0.0.1",
                        bindPort = freePort(),
                        targetHost = "127.0.0.1",
                        targetPort = echo.port,
                    )
                    try {
                        val localPayload = payload(engineId, "local")
                        assertArrayEquals(
                            echoed(localPayload),
                            exchange("127.0.0.1", local.boundPort, localPayload),
                        )
                        val concurrentPayloads = (0 until 3).map { index ->
                            payload(engineId, "local-concurrent-$index")
                        }
                        val concurrentResults = coroutineScope {
                            concurrentPayloads.map { bytes ->
                                async { exchange("127.0.0.1", local.boundPort, bytes) }
                            }.awaitAll()
                        }
                        concurrentPayloads.forEachIndexed { index, expected ->
                            assertArrayEquals(echoed(expected), concurrentResults[index])
                        }
                    } finally {
                        local.stop()
                    }

                    val dynamic = session.startDynamicPortForward(
                        bindHost = "127.0.0.1",
                        bindPort = freePort(),
                    )
                    try {
                        assertArrayEquals(
                            echoed(payload(engineId, "socks")),
                            socks5Exchange(dynamic.boundPort, echo.port, payload(engineId, "socks")),
                        )
                        assertArrayEquals(
                            echoed(payload(engineId, "socks-domain")),
                            socks5DomainExchange(
                                dynamic.boundPort,
                                "127.0.0.1",
                                echo.port,
                                payload(engineId, "socks-domain"),
                            ),
                        )
                    } finally {
                        dynamic.stop()
                    }

                    val remote = session.startRemotePortForward(
                        bindHost = "127.0.0.1",
                        bindPort = freePort(),
                        targetHost = "127.0.0.1",
                        targetPort = echo.port,
                    )
                    try {
                        assertTrue(remote.isActive)
                        assertArrayEquals(
                            echoed(payload(engineId, "remote")),
                            exchange("127.0.0.1", remote.boundPort, payload(engineId, "remote")),
                            "$engineId remote forwarding must preserve the reverse stream after client half-close",
                        )
                    } finally {
                        remote.stop()
                    }

                    val cleanupLocal = session.startLocalPortForward(
                        "127.0.0.1",
                        freePort(),
                        "127.0.0.1",
                        echo.port,
                    )
                    val cleanupDynamic = session.startDynamicPortForward("127.0.0.1", freePort())
                    val cleanupRemote = session.startRemotePortForward(
                        "127.0.0.1",
                        freePort(),
                        "127.0.0.1",
                        echo.port,
                    )
                    session.close()
                    assertFalse(cleanupLocal.isActive)
                    assertFalse(cleanupDynamic.isActive)
                    assertFalse(cleanupRemote.isActive)
                } finally {
                    session.close()
                }
            }
        } finally {
            echo.close()
            runCatching { server.stop(true) }
            keyDirectory.toFile().deleteRecursively()
        }
    }

    // SSHJ may omit ChaCha20 on a clean JVM when the app disables provider registration.
    @ParameterizedTest
    @EnumSource(value = SshEngineId::class, names = ["CBSSH", "MWIEDE_JSCH"])
    fun carriesLocalForwardOverChaCha20WithOpenSsh(engineId: SshEngineId) = runBlocking {
        val port = System.getenv("SSH_TEST_CHACHA20_PORT")
        assumeTrue(port != null, "Requires the loopback OpenSSH fixture configured with only ChaCha20-Poly1305")
        val fingerprint = checkNotNull(System.getenv("SSH_TEST_CHACHA20_HOST_KEY")) {
            "Set SSH_TEST_CHACHA20_HOST_KEY to the OpenSSH fixture's SHA256 host key fingerprint"
        }
        EchoServer().use { echo ->
            val session = connect(
                checkNotNull(port).toInt(),
                engineId,
                hostKeyApproval = HostKeyApproval { _, _, _, actual -> actual == fingerprint },
            )
            try {
                val forward = session.startLocalPortForward("127.0.0.1", freePort(), "127.0.0.1", echo.port)
                try {
                    val bytes = payload(engineId, "chacha20-local")
                    assertArrayEquals(echoed(bytes), exchange("127.0.0.1", forward.boundPort, bytes))
                } finally {
                    forward.stop()
                }
            } finally {
                session.close()
            }
        }
    }

    @Test
    fun jschLocalForwardReceivesBannerBeforeClientWrites() = runBlocking {
        val banner = "destination ready\r\n".toByteArray(Charsets.UTF_8)
        val keyDirectory = Files.createTempDirectory("ssh-forwarding-banner-host-key")
        val server = newSshServer(keyDirectory.resolve("hostkey.ser"))
        val destination = EchoServer(banner)
        try {
            server.start()
            val session = connect(server.port, SshEngineId.MWIEDE_JSCH)
            try {
                val forward = session.startLocalPortForward(
                    "127.0.0.1",
                    freePort(),
                    "127.0.0.1",
                    destination.port,
                )
                try {
                    withContext(Dispatchers.IO) {
                        Socket("127.0.0.1", forward.boundPort).use { client ->
                            client.soTimeout = 5_000
                            val input = DataInputStream(client.getInputStream())
                            val received = ByteArray(banner.size)
                            input.readFully(received)
                            assertArrayEquals(banner, received)
                            client.shutdownOutput()
                            assertArrayEquals(ECHO_TRAILER, input.readBytes())
                        }
                    }
                } finally {
                    forward.stop()
                }
            } finally {
                session.close()
            }
        } finally {
            destination.close()
            runCatching { server.stop(true) }
            keyDirectory.toFile().deleteRecursively()
        }
    }

    @Test
    fun everyEngineClosesAcceptedSocketsWhenAnIndividualRuleStops() = runBlocking {
        val echo = EchoServer()
        val keyDirectory = Files.createTempDirectory("ssh-forwarding-stop-host-key")
        val server = newSshServer(keyDirectory.resolve("hostkey.ser"))
        try {
            server.start()
            for (engineId in supportedEngines) {
                val session = connect(server.port, engineId)
                try {
                    val local = session.startLocalPortForward(
                        "127.0.0.1",
                        freePort(),
                        "127.0.0.1",
                        echo.port,
                    )
                    val localBefore = echo.acceptedConnections
                    val localClient = Socket("127.0.0.1", local.boundPort).apply { soTimeout = 5_000 }
                    try {
                        awaitEchoConnection(echo, localBefore)
                        local.stop()
                        assertSocketReachesEof(localClient, "$engineId local")
                    } finally {
                        localClient.close()
                        local.stop()
                    }

                    val dynamic = session.startDynamicPortForward("127.0.0.1", freePort())
                    val socksBefore = echo.acceptedConnections
                    val socksClient = Socket("127.0.0.1", dynamic.boundPort).apply { soTimeout = 5_000 }
                    try {
                        val input = java.io.DataInputStream(socksClient.getInputStream())
                        val output = socksClient.getOutputStream()
                        output.write(byteArrayOf(0x05, 0x01, 0x00))
                        output.flush()
                        assertTrue(input.readUnsignedByte() == 0x05 && input.readUnsignedByte() == 0x00)
                        output.write(
                            byteArrayOf(
                                0x05, 0x01, 0x00, 0x01,
                                127, 0, 0, 1,
                                (echo.port ushr 8).toByte(),
                                echo.port.toByte(),
                            ),
                        )
                        output.flush()
                        val reply = ByteArray(10)
                        input.readFully(reply)
                        assertEqualsSocksSuccess(reply, "$engineId dynamic")
                        awaitEchoConnection(echo, socksBefore)
                        dynamic.stop()
                        assertSocketReachesEof(socksClient, "$engineId dynamic")
                    } finally {
                        socksClient.close()
                        dynamic.stop()
                    }

                    val remote = session.startRemotePortForward(
                        "127.0.0.1",
                        freePort(),
                        "127.0.0.1",
                        echo.port,
                    )
                    val remoteBefore = echo.acceptedConnections
                    val remoteClient = Socket("127.0.0.1", remote.boundPort).apply { soTimeout = 5_000 }
                    try {
                        awaitEchoConnection(echo, remoteBefore)
                        remote.stop()
                        assertSocketReachesEof(remoteClient, "$engineId remote")
                    } finally {
                        remoteClient.close()
                        remote.stop()
                    }
                } finally {
                    session.close()
                }
            }
        } finally {
            echo.close()
            runCatching { server.stop(true) }
            keyDirectory.toFile().deleteRecursively()
        }
    }

    @Test
    fun everyEngineStopsAllForwardersAfterAnUnexpectedServerDisconnect() = runBlocking {
        val echo = EchoServer()
        try {
            for (engineId in supportedEngines) {
                val keyDirectory = Files.createTempDirectory("ssh-forwarding-disconnect-$engineId")
                val server = newSshServer(keyDirectory.resolve("hostkey.ser"))
                var session: SshInteractiveSession? = null
                var outputJob: kotlinx.coroutines.Job? = null
                try {
                    server.start()
                    val activeSession = connect(server.port, engineId)
                    session = activeSession
                    outputJob = launch { activeSession.output.collect { } }
                    val handles = listOf(
                        activeSession.startLocalPortForward(
                            "127.0.0.1",
                            freePort(),
                            "127.0.0.1",
                            echo.port,
                        ),
                        activeSession.startDynamicPortForward("127.0.0.1", freePort()),
                        activeSession.startRemotePortForward(
                            "127.0.0.1",
                            freePort(),
                            "127.0.0.1",
                            echo.port,
                        ),
                    )

                    server.stop(true)
                    withTimeout(10_000) {
                        while (handles.any { it.isActive }) delay(25)
                    }
                    handles.forEach { assertFalse(it.isActive, "$engineId retained a forward after server disconnect") }
                } finally {
                    outputJob?.cancelAndJoin()
                    runCatching { session?.close() }
                    runCatching { server.stop(true) }
                    keyDirectory.toFile().deleteRecursively()
                }
            }
        } finally {
            echo.close()
        }
    }

    @Test
    fun everyEngineHonorsServerSideForwardingDenials() = runBlocking {
        val keyDirectory = Files.createTempDirectory("ssh-forwarding-denied-host-key")
        val server = newSshServer(
            keyDirectory.resolve("hostkey.ser"),
            allowForwarding = false,
        )
        val echo = EchoServer()
        try {
            server.start()
            for (engineId in supportedEngines) {
                val session = connect(server.port, engineId)
                val terminalOutput = Channel<ByteArray>(Channel.UNLIMITED)
                val outputJob = launch {
                    try {
                        session.output.collect { terminalOutput.send(it) }
                    } finally {
                        terminalOutput.close()
                    }
                }
                try {
                    val local = session.startLocalPortForward(
                        "127.0.0.1",
                        freePort(),
                        "127.0.0.1",
                        echo.port,
                    )
                    val observedError = async { local.lastError.filterNotNull().first() }
                    try {
                        runCatching {
                            Socket("127.0.0.1", local.boundPort).use { socket ->
                                socket.soTimeout = 5_000
                                socket.getInputStream().read()
                            }
                        }
                        val message = withTimeout(5_000) { observedError.await() }
                        val normalizedMessage = message.lowercase()
                        assertTrue(
                            listOf("forward", "prohibit", "refus", "den", "reject")
                                .any(normalizedMessage::contains),
                            "$engineId reported an unrelated direct-tcpip failure: $message",
                        )
                        assertTerminalRoundTrip(session, terminalOutput, "$engineId-after-direct-denial")
                    } finally {
                        observedError.cancelAndJoin()
                        local.stop()
                    }

                    val remoteFailure = runCatching {
                        session.startRemotePortForward(
                            "127.0.0.1",
                            freePort(),
                            "127.0.0.1",
                            echo.port,
                        )
                    }.exceptionOrNull()
                    assertNotNull(remoteFailure, "$engineId accepted a server-denied remote listener")
                    val remoteFailureText = generateSequence(remoteFailure) { it.cause }
                        .joinToString(" ") { it.toString() }
                        .lowercase()
                    assertTrue(
                        listOf("forward", "prohibit", "refus", "den", "reject")
                            .any(remoteFailureText::contains),
                        "$engineId failed for a reason other than remote-forward denial: $remoteFailureText",
                    )
                    assertTerminalRoundTrip(session, terminalOutput, "$engineId-after-remote-denial")
                } finally {
                    outputJob.cancelAndJoin()
                    session.close()
                }
            }
        } finally {
            runCatching { server.stop(true) }
            echo.close()
            keyDirectory.toFile().deleteRecursively()
        }
    }

    @Test
    fun everyEngineRejectsAnUnapprovedHostKey() = runBlocking {
        val keyDirectory = Files.createTempDirectory("ssh-forwarding-rejected-host-key")
        val server = newSshServer(keyDirectory.resolve("hostkey.ser"))
        try {
            server.start()
            for (engineId in supportedEngines) {
                val attempt = runCatching {
                    connect(server.port, engineId, HostKeyApproval { _, _, _, _ -> false })
                }
                attempt.getOrNull()?.close()
                assertNotNull(
                    attempt.exceptionOrNull(),
                    "$engineId accepted a host key that the user rejected",
                )
            }
        } finally {
            runCatching { server.stop(true) }
            keyDirectory.toFile().deleteRecursively()
        }
    }

    private suspend fun awaitEchoConnection(echo: EchoServer, previousCount: Int) {
        withTimeout(5_000) {
            while (echo.acceptedConnections <= previousCount) delay(10)
        }
    }

    private suspend fun assertSocketReachesEof(socket: Socket, label: String) {
        val firstByte = withContext(Dispatchers.IO) {
            socket.soTimeout = 1_000
            socket.getInputStream().read()
        }
        assertEquals(
            -1,
            firstByte,
            "$label accepted socket was not already at EOF when Stop returned",
        )
    }

    private fun assertEqualsSocksSuccess(reply: ByteArray, label: String) {
        assertTrue(reply[1].toInt() == 0, "$label SOCKS5 CONNECT was not accepted")
    }

    private suspend fun assertTerminalRoundTrip(
        session: SshInteractiveSession,
        terminalOutput: ReceiveChannel<ByteArray>,
        label: String,
    ) {
        val marker = "ssh-forwarding-terminal-alive:$label"
        session.write("$marker\n".toByteArray(Charsets.UTF_8))
        val received = withTimeout(5_000) {
            val collected = StringBuilder()
            while (!collected.contains(marker)) {
                collected.append(terminalOutput.receive().toString(Charsets.UTF_8))
            }
            collected.toString()
        }
        assertTrue(
            received.contains(marker),
            "The SSH session did not carry terminal traffic after a forwarding denial: $label",
        )
    }

    private suspend fun connect(
        port: Int,
        engineId: SshEngineId,
        hostKeyApproval: HostKeyApproval = HostKeyApproval { _, _, _, _ -> true },
    ): SshInteractiveSession {
        val password = "integration-test-password".toCharArray()
        return try {
            withTimeout(20_000) {
                SshEngineFactory.create(engineId).connect(
                    SshConnectionRequest(
                        host = "127.0.0.1",
                        port = port,
                        username = "integration",
                        credential = SshCredential.Password(password),
                        hostKeyApproval = hostKeyApproval,
                        requireHybridKex = false,
                    ),
                )
            }
        } finally {
            password.fill('\u0000')
        }
    }

    private suspend fun exchange(host: String, port: Int, bytes: ByteArray): ByteArray =
        withContext(Dispatchers.IO) {
            Socket().use { socket ->
                socket.connect(InetSocketAddress(host, port), 5_000)
                socket.soTimeout = 10_000
                socket.getOutputStream().write(bytes)
                socket.shutdownOutput()
                socket.getInputStream().readBytes()
            }
        }

    private suspend fun socks5Exchange(proxyPort: Int, destinationPort: Int, bytes: ByteArray): ByteArray =
        withContext(Dispatchers.IO) {
            Socket("127.0.0.1", proxyPort).use { socket ->
                socket.soTimeout = 10_000
                val input = java.io.DataInputStream(socket.getInputStream())
                val output = socket.getOutputStream()

                output.write(byteArrayOf(0x05, 0x01, 0x00))
                output.flush()
                check(input.readUnsignedByte() == 0x05 && input.readUnsignedByte() == 0x00) {
                    "SOCKS5 server did not select no-authentication."
                }

                output.write(
                    byteArrayOf(
                        0x05, 0x01, 0x00, 0x01,
                        127, 0, 0, 1,
                        (destinationPort ushr 8).toByte(),
                        destinationPort.toByte(),
                    ),
                )
                output.flush()
                val reply = ByteArray(10)
                input.readFully(reply)
                check(reply[1].toInt() == 0) { "SOCKS5 CONNECT failed with reply ${reply[1].toInt() and 0xff}." }

                output.write(bytes)
                socket.shutdownOutput()
                input.readBytes()
            }
        }

    private fun newSshServer(
        hostKeyPath: java.nio.file.Path,
        allowForwarding: Boolean = true,
    ): SshServer =
        SshServer.setUpDefaultServer().apply {
            // This suite exercises forwarding behavior across SSH engines, not cipher interoperability.
            // Keep the embedded Apache SSHD fixture on AES-GCM rather than letting its ChaCha20
            // implementation determine whether every forwarding integration test can run.
            cipherFactories = listOf(BuiltinCiphers.aes256gcm, BuiltinCiphers.aes128gcm)
            host = "127.0.0.1"
            port = 0
            keyPairProvider = SimpleGeneratorHostKeyProvider(hostKeyPath)
            passwordAuthenticator = { username, password, _ ->
                username == "integration" && password == "integration-test-password"
            }
            shellFactory = ProcessShellFactory("cat", "cat")
            forwardingFilter = if (allowForwarding) {
                AcceptAllForwardingFilter.INSTANCE
            } else {
                RejectAllForwardingFilter.INSTANCE
            }
            // sshlib 0.6.17's ChaCha20Poly1305Cipher throws TransportException in the JVM
            // test environment. Remove it from the server offer so all three engines fall back
            // to an AES cipher, which works correctly under Robolectric.
            cipherFactories = cipherFactories.filterNot { it.name == "chacha20-poly1305@openssh.com" }
        }

    private class EchoServer(private val banner: ByteArray? = null) : Closeable {
        private val server = ServerSocket()
        private val accepted = AtomicInteger()
        private val acceptThread: Thread

        val port: Int
            get() = server.localPort

        val acceptedConnections: Int
            get() = accepted.get()

        init {
            server.reuseAddress = false
            server.bind(InetSocketAddress(InetAddress.getByName("127.0.0.1"), 0), 32)
            acceptThread = thread(name = "ssh-forwarding-echo-accept", isDaemon = true) {
                while (!server.isClosed) {
                    val socket = try {
                        server.accept()
                    } catch (_: SocketException) {
                        break
                    }
                    accepted.incrementAndGet()
                    thread(name = "ssh-forwarding-echo-client", isDaemon = true) {
                        socket.use { client ->
                            val output = client.getOutputStream()
                            banner?.let {
                                output.write(it)
                                output.flush()
                            }
                            client.getInputStream().copyTo(output)
                            // Prove the reverse direction remains usable after the client half-closes.
                            output.write(ECHO_TRAILER)
                            output.flush()
                        }
                    }
                }
            }
        }

        override fun close() {
            runCatching { server.close() }
            acceptThread.join(3_000)
        }
    }

    private fun freePort(): Int =
        ServerSocket(0, 1, InetAddress.getByName("127.0.0.1")).use { it.localPort }

    private suspend fun socks5DomainExchange(
        proxyPort: Int,
        destinationHost: String,
        destinationPort: Int,
        bytes: ByteArray,
    ): ByteArray = withContext(Dispatchers.IO) {
        Socket("127.0.0.1", proxyPort).use { socket ->
            socket.soTimeout = 10_000
            val input = java.io.DataInputStream(socket.getInputStream())
            val output = socket.getOutputStream()
            output.write(byteArrayOf(0x05, 0x01, 0x00))
            output.flush()
            check(input.readUnsignedByte() == 0x05 && input.readUnsignedByte() == 0x00)
            val host = destinationHost.toByteArray(Charsets.UTF_8)
            require(host.size in 1..255)
            output.write(byteArrayOf(0x05, 0x01, 0x00, 0x03, host.size.toByte()))
            output.write(host)
            output.write(byteArrayOf((destinationPort ushr 8).toByte(), destinationPort.toByte()))
            output.flush()
            val reply = ByteArray(10)
            input.readFully(reply)
            check(reply[1].toInt() == 0) {
                "SOCKS5 domain CONNECT failed with reply ${reply[1].toInt() and 0xff}."
            }
            output.write(bytes)
            socket.shutdownOutput()
            input.readBytes()
        }
    }

    private fun echoed(payload: ByteArray): ByteArray = payload + ECHO_TRAILER

    private fun payload(engineId: SshEngineId, direction: String): ByteArray =
        "forwarded traffic:$engineId:$direction".toByteArray(Charsets.UTF_8)

    private companion object {
        val ECHO_TRAILER = "\nserver-half-close-complete".toByteArray(Charsets.UTF_8)
        val supportedEngines = listOf(
            SshEngineId.CBSSH,
            SshEngineId.SSHJ,
            SshEngineId.MWIEDE_JSCH,
        )
    }
}
