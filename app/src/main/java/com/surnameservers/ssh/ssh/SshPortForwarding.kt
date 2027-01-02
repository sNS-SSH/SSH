package com.surnameservers.ssh.ssh

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.io.DataInputStream
import java.io.DataOutputStream
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket
import java.net.SocketException
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicReference

/**
 * A failed/cancelled forwarding direction must close its blocking peer transport immediately.
 * Otherwise the sibling may remain stuck in a blocking socket read while coroutineScope waits
 * for it, preventing the enclosing finally block from closing the transport.
 */
internal fun Job.closeTransportOnFailure(closeTransport: () -> Unit) {
    invokeOnCompletion { cause ->
        if (cause != null) runCatching(closeTransport)
    }
}

enum class SshPortForwardType { LOCAL, REMOTE, DYNAMIC }

data class SshPortForwardSpec(
    val id: String,
    val hostId: String,
    val name: String,
    val type: SshPortForwardType,
    val bindHost: String,
    val bindPort: Int,
    val targetHost: String?,
    val targetPort: Int?,
    val remoteExposureAcknowledged: Boolean = false,
)

interface SshPortForwardHandle {
    val boundHost: String
    val boundPort: Int
    val isActive: Boolean
    val lastError: StateFlow<String?>
    suspend fun stop()
}

interface SshPortForwardingSession {
    suspend fun startLocalPortForward(
        bindHost: String,
        bindPort: Int,
        targetHost: String,
        targetPort: Int,
    ): SshPortForwardHandle

    suspend fun startRemotePortForward(
        bindHost: String,
        bindPort: Int,
        targetHost: String,
        targetPort: Int,
    ): SshPortForwardHandle

    suspend fun startDynamicPortForward(
        bindHost: String,
        bindPort: Int,
    ): SshPortForwardHandle
}

internal class ManagedSshPortForwardHandle(
    override val boundHost: String,
    override val boundPort: Int,
    private val stopAction: suspend () -> Unit,
) : SshPortForwardHandle {
    private val active = AtomicBoolean(true)
    private val errorState = MutableStateFlow<String?>(null)
    override val lastError: StateFlow<String?> = errorState.asStateFlow()
    override val isActive: Boolean get() = active.get()

    /** The peer has disconnected, so a remote listener is no longer active even if stop cannot be sent. */
    internal fun markInactiveAfterDisconnect() {
        active.set(false)
    }

    override suspend fun stop() {
        if (!active.compareAndSet(true, false)) return
        try {
            stopAction()
        } catch (failure: Throwable) {
            active.set(true)
            throw failure
        }
    }
}

/** A loopback-first TCP listener whose accepted sockets are carried through the owning SSH session. */
internal class LocalSocketForwardingServer private constructor(
    private val server: ServerSocket,
    private val forward: suspend (Socket) -> Unit,
) : SshPortForwardHandle {
    private val active = AtomicBoolean(true)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val socketLock = Any()
    private val sockets = ConcurrentHashMap.newKeySet<Socket>()
    private val errorState = MutableStateFlow<String?>(null)
    override val lastError: StateFlow<String?> = errorState.asStateFlow()
    private val acceptJob: Job = scope.launch {
        try {
            while (isActive && active.get()) {
                val socket = try {
                    server.accept()
                } catch (closed: SocketException) {
                    if (server.isClosed) break else throw closed
                }

                // Coordinate registration with stop(): an accept already in flight when the
                // listener closes must not escape the teardown snapshot.
                val registered = synchronized(socketLock) {
                    active.get() && !server.isClosed && sockets.add(socket)
                }
                if (!registered) {
                    runCatching { socket.close() }
                    break
                }

                scope.launch {
                    try {
                        errorState.value = null
                        socket.tcpNoDelay = true
                        forward(socket)
                    } catch (cancelled: CancellationException) {
                        throw cancelled
                    } catch (failure: Exception) {
                        // Closing accepted sockets is part of intentional Stop/disconnect. Do not
                        // surface the resulting read/channel exception as a failed user transfer.
                        if (active.get() && !server.isClosed) {
                            errorState.value = failure.message ?: "A forwarded client connection failed."
                        }
                        // Per-client failures do not tear down the listener or SSH session.
                    } finally {
                        synchronized(socketLock) { sockets.remove(socket) }
                        runCatching { socket.close() }
                    }
                }
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: Exception) {
            // Closing the listening socket is the normal way to stop a blocking accept.
            // Do not report that intentional shutdown as a listener failure.
            if (!active.get() || server.isClosed) return@launch
            // An accept-loop failure must not leave a bound socket behind while the UI
            // considers the handle stopped and offers Start again.
            errorState.value = failure.message ?: "The forwarding listener stopped unexpectedly."
            val socketsToClose = synchronized(socketLock) {
                active.set(false)
                sockets.toList().also { sockets.clear() }
            }
            withContext(Dispatchers.IO) {
                runCatching { server.close() }
                socketsToClose.forEach { runCatching { it.close() } }
            }
            scope.cancel()
        }
    }

    override val boundHost: String = server.inetAddress.hostAddress ?: "127.0.0.1"
    override val boundPort: Int = server.localPort
    override val isActive: Boolean get() = active.get() && !server.isClosed && acceptJob.isActive

    override suspend fun stop() {
        val socketsToClose = synchronized(socketLock) {
            active.set(false)
            sockets.toList().also { sockets.clear() }
        }
        withContext(Dispatchers.IO) {
            runCatching { server.close() }
            socketsToClose.forEach { runCatching { it.close() } }
        }
        acceptJob.cancelAndJoin()
        scope.cancel()
        // Wait until every accepted-client relay has observed socket closure and released its
        // SSH channel. Cancelling the scope alone does not wait for blocking IO children to exit.
        scope.coroutineContext[Job]?.join()
    }

    companion object {
        suspend fun start(
            bindHost: String,
            bindPort: Int,
            forward: suspend (Socket) -> Unit,
        ): LocalSocketForwardingServer {
            val created = AtomicReference<LocalSocketForwardingServer?>()
            return try {
                withContext(Dispatchers.IO) {
                    require(bindHost in setOf("127.0.0.1", "localhost", "::1")) {
                        "Local and SOCKS5 listeners may bind only to this device's loopback interface."
                    }
                    require(bindPort in 1..65535) { "Local listening port must be between 1 and 65535." }
                    val address = InetAddress.getByName(bindHost)
                    val server = ServerSocket()
                    try {
                        server.reuseAddress = false
                        server.bind(InetSocketAddress(address, bindPort), 32)
                        LocalSocketForwardingServer(server, forward).also(created::set)
                    } catch (failure: Exception) {
                        runCatching { server.close() }
                        throw failure
                    }
                }
            } catch (cancelled: CancellationException) {
                withContext(NonCancellable + Dispatchers.IO) {
                    created.get()?.let { runCatching { it.stop() } }
                }
                throw cancelled
            }
        }
    }
}

/** Minimal SOCKS5 CONNECT server. It deliberately offers no authentication and no UDP/BIND support. */
internal class DynamicSocksForwardingServer private constructor(
    private val listener: LocalSocketForwardingServer,
) : SshPortForwardHandle by listener {
    companion object {
        suspend fun start(
            bindHost: String,
            bindPort: Int,
            forward: suspend (Socket, String, Int, () -> Unit) -> Unit,
        ): DynamicSocksForwardingServer {
            val listener = LocalSocketForwardingServer.start(bindHost, bindPort) forwardClient@{ socket ->
                socket.soTimeout = 15_000
                val input = DataInputStream(socket.getInputStream())
                val output = DataOutputStream(socket.getOutputStream())

                val version = input.readUnsignedByte()
                val methodCount = input.readUnsignedByte()
                require(version == 5 && methodCount in 1..32) { "Invalid SOCKS5 greeting." }
                val methods = ByteArray(methodCount)
                input.readFully(methods)
                if (0x00.toByte() !in methods) {
                    output.write(byteArrayOf(0x05, 0xff.toByte()))
                    output.flush()
                    return@forwardClient
                }
                output.write(byteArrayOf(0x05, 0x00))
                output.flush()

                val requestVersion = input.readUnsignedByte()
                val command = input.readUnsignedByte()
                val reserved = input.readUnsignedByte()
                val addressType = input.readUnsignedByte()
                require(requestVersion == 5 && reserved == 0) { "Invalid SOCKS5 request." }
                if (command != 1) {
                    writeReply(output, 0x07)
                    return@forwardClient
                }
                val host = when (addressType) {
                    1 -> InetAddress.getByAddress(ByteArray(4).also(input::readFully)).hostAddress
                    3 -> {
                        val length = input.readUnsignedByte()
                        require(length > 0) { "SOCKS5 domain name is empty." }
                        ByteArray(length).also(input::readFully).toString(Charsets.UTF_8)
                    }
                    4 -> InetAddress.getByAddress(ByteArray(16).also(input::readFully)).hostAddress
                    else -> {
                        writeReply(output, 0x08)
                        return@forwardClient
                    }
                }
                val port = input.readUnsignedShort()
                require(host.isNotBlank() && host.length <= 253 && host.none(Char::isISOControl) && port in 1..65535) {
                    "Invalid SOCKS5 destination."
                }
                socket.soTimeout = 0
                var replied = false
                try {
                    forward(socket, host, port) {
                        writeReply(output, 0x00)
                        replied = true
                    }
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (failure: Exception) {
                    if (!replied) runCatching { writeReply(output, 0x05) }
                    throw failure
                }
            }
            return DynamicSocksForwardingServer(listener)
        }

        private fun writeReply(output: DataOutputStream, reply: Int) {
            output.write(byteArrayOf(0x05, reply.toByte(), 0x00, 0x01, 0x00, 0x00, 0x00, 0x00, 0x00, 0x00))
            output.flush()
        }
    }
}
