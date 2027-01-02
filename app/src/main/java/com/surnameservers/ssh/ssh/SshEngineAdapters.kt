package com.surnameservers.ssh.ssh

import com.jcraft.jsch.ChannelShell
import com.jcraft.jsch.ChannelDirectTCPIP
import io.ktor.utils.io.ByteChannel
import io.ktor.utils.io.cancel
import io.ktor.utils.io.readAvailable
import io.ktor.utils.io.writeFully
import kotlinx.coroutines.cancel
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.joinAll
import java.util.concurrent.CopyOnWriteArrayList
import net.schmizz.sshj.connection.channel.forwarded.RemotePortForwarder as SshjRemotePortForwarder
import net.schmizz.sshj.connection.channel.forwarded.ConnectListener
import net.schmizz.sshj.connection.channel.Channel as SshjChannel
import net.schmizz.sshj.connection.channel.OpenFailException
import net.schmizz.sshj.common.IOUtils
import net.schmizz.sshj.common.StreamCopier
import net.schmizz.concurrent.Event
import net.schmizz.sshj.connection.channel.direct.DirectConnection
import com.jcraft.jsch.HostKey
import com.jcraft.jsch.HostKeyRepository
import com.jcraft.jsch.JSch
import com.jcraft.jsch.Session as JschSession
import java.io.FilterInputStream
import java.io.FilterOutputStream
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.net.InetSocketAddress
import java.net.Socket
import java.net.SocketAddress
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.security.MessageDigest
import java.security.PublicKey
import java.util.Base64
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicReference
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import net.schmizz.sshj.DefaultConfig
import net.schmizz.sshj.common.SecurityUtils
import net.schmizz.sshj.SSHClient
import net.schmizz.sshj.common.Buffer
import net.schmizz.sshj.common.KeyType
import net.schmizz.sshj.userauth.keyprovider.KeyProvider
import com.hierynomus.sshj.userauth.fido.SecurityKeyPrivateKey
import com.hierynomus.sshj.userauth.fido.SecurityKeyPublicKey
import com.hierynomus.sshj.userauth.fido.SecurityKeySignatureData
import com.hierynomus.sshj.userauth.fido.SecurityKeySigner
import net.schmizz.sshj.connection.channel.direct.Session.Shell as SshjShell
import net.schmizz.sshj.transport.kex.MLKEM768X25519SHA256
import com.hierynomus.sshj.transport.kex.ExtInfoClientFactory
import net.schmizz.sshj.transport.DisconnectListener
import net.schmizz.sshj.transport.verification.HostKeyVerifier as SshjHostKeyVerifier
import org.connectbot.sshlib.AuthHandler
import org.connectbot.sshlib.AuthPublicKey
import org.connectbot.sshlib.KeyboardInteractiveCallback
import org.connectbot.sshlib.AuthResult
import org.connectbot.sshlib.ConnectResult
import org.connectbot.sshlib.HostKeyVerifier as CbHostKeyVerifier
import org.connectbot.sshlib.PublicKey as CbPublicKey
import org.connectbot.sshlib.SshClient as CbSshClient
import org.connectbot.sshlib.SshClientConfig
import org.connectbot.sshlib.SshSession as CbSshSession

/**
 * Runtime adapters for the three selectable JVM SSH engines. Each adapter uses the same
 * application-owned host-trust gate and the exact one credential selected by the connection.
 * No adapter retries with another credential or engine.
 *
 * These adapters expose raw terminal byte streams. The app-owned ConnectBot termlib component
 * handles VT/ANSI rendering, keyboard input, and terminal sizing above this boundary.
 */
object SshEngineFactory {
    fun create(id: SshEngineId): SshEngine = when (id) {
        SshEngineId.CBSSH -> CbSshEngine()
        SshEngineId.SSHJ -> SshjEngine()
        SshEngineId.MWIEDE_JSCH -> MwiedeJschEngine()
        SshEngineId.LIBSSH2 -> error("libssh2 is not one of the three supported JVM engines.")
    }
}

/** Cipher and extension ordering shared by the SSHJ adapter and its policy tests. */
internal object SshjAlgorithmPolicy {
    private val preferredCipherNames = listOf(
        "aes256-gcm@openssh.com",
        "aes128-gcm@openssh.com",
        "chacha20-poly1305@openssh.com",
        "aes256-ctr",
        "aes192-ctr",
        "aes128-ctr",
    )

    fun configure(config: DefaultConfig, requireHybridKex: Boolean) {
        // Reorder only ciphers that SSHJ has already verified as available on this
        // runtime. Preserve every other upstream cipher after the preferred list.
        val availableCiphers = config.getCipherFactories()
        val orderedCiphers = preferredCipherNames.mapNotNull { name ->
            availableCiphers.firstOrNull { it.name == name }
        } + availableCiphers.filterNot { it.name in preferredCipherNames }
        config.setCipherFactories(orderedCiphers)

        val availableKeyExchanges = config.getKeyExchangeFactories()
        // Compatibility mode deliberately avoids every X25519-based exchange.
        // SSHJ's JDK XDH provider fails during Curve25519DH.computeK on supported
        // Android/JVM runtimes; retain NIST ECDH and finite-field DH instead.
        val preferredClassicalKexNames = listOf(
            "ecdh-sha2-nistp256",
            "ecdh-sha2-nistp384",
            "ecdh-sha2-nistp521",
            "diffie-hellman-group16-sha512",
            "diffie-hellman-group14-sha256",
        )
        val extInfo = ExtInfoClientFactory()
        val remainingKeyExchanges = availableKeyExchanges.filterNot {
            it.name.contains("x25519", ignoreCase = true) ||
                it.name.contains("curve25519", ignoreCase = true) ||
                it.name.contains("mlkem", ignoreCase = true) ||
                it.name in preferredClassicalKexNames ||
                it.name == extInfo.name
        }
        val selectedKeyExchanges = if (requireHybridKex) {
            listOf(MLKEM768X25519SHA256.Factory(), extInfo)
        } else {
            preferredClassicalKexNames.mapNotNull { name ->
                availableKeyExchanges.firstOrNull { it.name == name }
            } + remainingKeyExchanges + extInfo
        }
        config.setKeyExchangeFactories(selectedKeyExchanges)
    }
}

/**
 * Owns every accepted SSHJ forwarded-tcpip channel and its destination socket for one remote rule.
 * Cancelling the remote listener prevents new channels; this registry closes already accepted ones.
 */
private class SshjRemoteForwardResources {
    class Connection(val channel: SshjChannel.Forwarded) {
        val socket = Socket()
        val finished = CountDownLatch(1)
    }

    private val lock = Any()
    private val connections = LinkedHashSet<Connection>()
    private var stopping = false

    fun register(channel: SshjChannel.Forwarded): Connection? = synchronized(lock) {
        if (stopping) null else Connection(channel).also { connections.add(it) }
    }

    fun complete(connection: Connection) {
        synchronized(lock) { connections.remove(connection) }
        connection.finished.countDown()
    }

    suspend fun stopAndJoin() = withContext(NonCancellable + Dispatchers.IO) {
        val snapshot = synchronized(lock) {
            stopping = true
            connections.toList()
        }
        snapshot.forEach { connection ->
            runCatching { connection.socket.close() }
            runCatching { connection.channel.close() }
        }
        snapshot.forEach { connection ->
            check(connection.finished.await(10, TimeUnit.SECONDS)) {
                "An accepted SSHJ remote-forward connection did not finish during Stop."
            }
        }
    }
}

private class TrackedSshjRemoteConnectListener(
    private val destination: SocketAddress,
    private val resources: SshjRemoteForwardResources,
) : ConnectListener {
    override fun gotConnect(channel: SshjChannel.Forwarded) {
        val connection = resources.register(channel)
        if (connection == null) {
            channel.reject(
                OpenFailException.Reason.ADMINISTRATIVELY_PROHIBITED,
                "This remote forwarding rule is stopping.",
            )
            return
        }

        val socket = connection.socket
        try {
            socket.setSendBufferSize(channel.localMaxPacketSize)
            socket.setReceiveBufferSize(channel.remoteMaxPacketSize)
            socket.connect(destination, 30_000)
            channel.confirm()

            val socketToChannel = StreamCopier(
                socket.getInputStream(),
                channel.outputStream,
                channel.loggerFactory,
            ).bufSize(channel.remoteMaxPacketSize).spawnDaemon("remote-socket-to-ssh")
            val channelToSocket = StreamCopier(
                channel.inputStream,
                IOUtils.halfCloseOnCloseOutputStream(socket),
                channel.loggerFactory,
            ).bufSize(channel.localMaxPacketSize).spawnDaemon("remote-ssh-to-socket")

            Thread({
                try {
                    awaitCopy(socketToChannel)
                    awaitCopy(channelToSocket)
                } finally {
                    runCatching { channel.close() }
                    runCatching { socket.close() }
                    resources.complete(connection)
                }
            }, "sshj-remote-forward-monitor").apply {
                isDaemon = true
                start()
            }
        } catch (failure: IOException) {
            runCatching { socket.close() }
            runCatching { channel.close() }
            resources.complete(connection)
            throw failure
        } catch (failure: RuntimeException) {
            runCatching { socket.close() }
            runCatching { channel.close() }
            resources.complete(connection)
            throw failure
        }
    }

    private fun awaitCopy(event: Event<IOException>) {
        while (!event.tryAwait(1, TimeUnit.SECONDS)) {
            // Keep waiting until either stream direction completes or Stop closes its transport.
        }
    }
}

/**
 * JSch's forwarded-channel implementation closes the socket's output stream when SSH EOF arrives.
 * Wrap that stream so close() performs TCP shutdownOutput(), preserving the reverse response path.
 */
private class TrackedJschRemoteSocketFactory : com.jcraft.jsch.SocketFactory {
    private val lock = Any()
    private val sockets = LinkedHashSet<HalfCloseTrackedSocket>()
    private var stopping = false

    override fun createSocket(host: String, port: Int): Socket {
        val delegate = Socket()
        val socket = HalfCloseTrackedSocket(delegate, ::remove)
        synchronized(lock) {
            if (stopping) {
                socket.close()
                throw IOException("This remote forwarding rule is stopping.")
            }
            sockets += socket
        }
        return try {
            delegate.connect(InetSocketAddress(host, port), 30_000)
            check(!socket.isClosed) { "This remote forwarding rule stopped during destination connect." }
            socket
        } catch (failure: Throwable) {
            socket.close()
            throw failure
        }
    }

    override fun getInputStream(socket: Socket): InputStream = socket.getInputStream()

    override fun getOutputStream(socket: Socket): OutputStream = socket.getOutputStream()

    fun closeAll() {
        val snapshot = synchronized(lock) {
            stopping = true
            sockets.toList()
        }
        snapshot.forEach { runCatching { it.close() } }
        snapshot.forEach { socket ->
            check(socket.awaitChannelCleanup(5, TimeUnit.SECONDS)) {
                "An accepted JSch remote-forward channel did not release its socket streams during Stop."
            }
        }
    }

    private fun remove(socket: HalfCloseTrackedSocket) {
        synchronized(lock) { sockets.remove(socket) }
    }
}

private class HalfCloseTrackedSocket(
    private val delegate: Socket,
    private val onClosed: (HalfCloseTrackedSocket) -> Unit,
) : Socket() {
    private val inputClosed = CountDownLatch(1)
    private val inputRequested = AtomicBoolean(false)
    private val trackedInput by lazy(LazyThreadSafetyMode.SYNCHRONIZED) {
        try {
            object : FilterInputStream(delegate.getInputStream()) {
                override fun close() {
                    try {
                        super.close()
                    } finally {
                        try {
                            this@HalfCloseTrackedSocket.close()
                        } finally {
                            // Signal only after the underlying socket has been closed.
                            inputClosed.countDown()
                        }
                    }
                }
            }
        } catch (failure: IOException) {
            runCatching { this@HalfCloseTrackedSocket.close() }
            inputClosed.countDown()
            throw failure
        }
    }
    private val halfCloseOutput by lazy(LazyThreadSafetyMode.SYNCHRONIZED) {
        object : FilterOutputStream(delegate.getOutputStream()) {
            private val outputClosed = AtomicBoolean(false)

            override fun write(bytes: ByteArray, offset: Int, length: Int) {
                out.write(bytes, offset, length)
            }

            override fun close() {
                if (outputClosed.compareAndSet(false, true)) {
                    flush()
                    delegate.shutdownOutput()
                }
            }
        }
    }

    fun awaitChannelCleanup(timeout: Long, unit: TimeUnit): Boolean = inputClosed.await(timeout, unit)

    override fun getInputStream(): InputStream {
        inputRequested.set(true)
        return trackedInput
    }
    override fun getOutputStream(): OutputStream = halfCloseOutput
    override fun setTcpNoDelay(on: Boolean) = delegate.setTcpNoDelay(on)
    override fun isClosed(): Boolean = delegate.isClosed
    override fun isConnected(): Boolean = delegate.isConnected
    override fun getInetAddress() = delegate.inetAddress
    override fun getPort(): Int = delegate.port

    override fun close() {
        try {
            delegate.close()
        } finally {
            if (!inputRequested.get()) inputClosed.countDown()
            onClosed(this)
        }
    }
}

private fun fingerprint(blob: ByteArray): String =
    "SHA256:" + Base64.getEncoder().withoutPadding()
        .encodeToString(MessageDigest.getInstance("SHA-256").digest(blob))

private fun pemBytesFromPkcs8(bytes: ByteArray): ByteArray {
    val encoded = Base64.getMimeEncoder(64, byteArrayOf(0x0a)).encode(bytes)
    val prefix = "-----BEGIN PRIVATE KEY-----\n".toByteArray(Charsets.US_ASCII)
    val suffix = "\n-----END PRIVATE KEY-----".toByteArray(Charsets.US_ASCII)
    return ByteArray(prefix.size + encoded.size + suffix.size).also { pem ->
        prefix.copyInto(pem, 0)
        encoded.copyInto(pem, prefix.size)
        suffix.copyInto(pem, prefix.size + encoded.size)
        encoded.fill(0)
        prefix.fill(0)
        suffix.fill(0)
    }
}

private fun pemFromPkcs8(bytes: ByteArray): String {
    val pemBytes = pemBytesFromPkcs8(bytes)
    return try {
        String(pemBytes, Charsets.US_ASCII)
    } finally {
        pemBytes.fill(0)
    }
}

private suspend fun authenticateCbssh(client: CbSshClient, request: SshConnectionRequest) {
    val result = when (val credential = request.credential) {
        is SshCredential.Password -> client.authenticatePassword(request.username, String(credential.value))
        SshCredential.TailscaleSsh -> client.authenticatePassword(
            TailscaleSshAuth.username(request.username),
            TailscaleSshAuth.DUMMY_PASSWORD,
        )
        is SshCredential.PrivateKey -> client.authenticatePublicKey(request.username, pemFromPkcs8(credential.pkcs8))
        is SshCredential.Fido2 -> client.authenticate(request.username, object : AuthHandler {
            override suspend fun onPublicKeysNeeded(): List<AuthPublicKey> =
                listOf(AuthPublicKey(credential.algorithmName, credential.publicKeyBlob))

            override suspend fun onSignatureRequest(key: AuthPublicKey, dataToSign: ByteArray): ByteArray? {
                require(
                    key.algorithmName == credential.algorithmName &&
                        key.publicKeyBlob.contentEquals(credential.publicKeyBlob),
                ) { "The SSH server requested a signature for an unexpected security key." }
                return credential.sign(dataToSign)
            }

            override suspend fun onKeyboardInteractivePrompt(
                name: String,
                instruction: String,
                prompts: List<KeyboardInteractiveCallback.Prompt>,
            ): List<String>? = null

            override suspend fun onPasswordNeeded(): String? = null
        })
    }
    check(result is AuthResult.Success) { "SSH authentication failed: $result" }
}

/**
 * Run a blocking SSH library call on IO and disconnect its transport immediately when the
 * caller is cancelled. Thread interruption alone is not reliable for socket-backed SSH calls.
 */
private suspend fun <T> cancellableIo(
    cancelTransport: () -> Unit,
    block: () -> T,
): T = suspendCancellableCoroutine { continuation ->
    continuation.invokeOnCancellation {
        // Disconnect on IO: SSH library close methods can block and must never run on the UI thread.
        Dispatchers.IO.dispatch(continuation.context, Runnable { runCatching(cancelTransport) })
    }
    Dispatchers.IO.dispatch(continuation.context, Runnable {
        if (!continuation.isActive) return@Runnable
        try {
            val result = block()
            if (continuation.isActive) {
                runCatching { continuation.resume(result) }
                    .onFailure { runCatching(cancelTransport) }
            } else {
                runCatching(cancelTransport)
            }
        } catch (failure: Throwable) {
            if (continuation.isActive) {
                runCatching { continuation.resumeWithException(failure) }
            }
        }
    })
}

private class CbSshEngine : SshEngine {
    override val id = SshEngineId.CBSSH

    override suspend fun connect(request: SshConnectionRequest): SshInteractiveSession {
        val verifier = object : CbHostKeyVerifier {
            override suspend fun verify(key: CbPublicKey): Boolean =
                request.hostKeyApproval.verify(
                    request.host,
                    request.port,
                    key.type,
                    fingerprint(key.encoded),
                )
        }
        val config = SshClientConfig {
            host = request.host
            port = request.port
            hostKeyVerifier = verifier
            // Prefer AES-GCM for the default Android path. Keep OpenSSH ChaCha20-Poly1305
            // available as a fallback, but don't make every session depend on that
            // implementation when the peer supports AES-GCM.
            encryptionAlgorithms = "aes256-gcm@openssh.com,aes128-gcm@openssh.com," +
                "chacha20-poly1305@openssh.com,aes256-ctr,aes128-ctr"
            // Interactive host-key approval can legitimately take longer than a fixed handshake window.
            handshakeTimeoutMs = 0L
            kexAlgorithms = if (request.requireHybridKex) {
                "mlkem768x25519-sha256,kex-strict-c-v00@openssh.com,ext-info-c"
            } else {
                "mlkem768x25519-sha256,curve25519-sha256,curve25519-sha256@libssh.org," +
                    "ecdh-sha2-nistp256,ecdh-sha2-nistp384,ecdh-sha2-nistp521," +
                    "diffie-hellman-group14-sha256,diffie-hellman-group16-sha512," +
                    "kex-strict-c-v00@openssh.com,ext-info-c"
            }
        }
        val client = CbSshClient(config)
        try {
            when (val result = client.connect()) {
                ConnectResult.Success -> Unit
                is ConnectResult.HostKeyRejected -> throw IllegalStateException(
                    "CBSSH host key was rejected for ${request.host}:${request.port}.",
                )
                is ConnectResult.AlgorithmMismatch -> throw IllegalStateException(
                    "CBSSH algorithm negotiation failed for ${request.host}:${request.port}: ${result.message}",
                )
                is ConnectResult.TransportError -> throw IllegalStateException(
                    "CBSSH transport failed for ${request.host}:${request.port}: " +
                        (result.cause.message ?: result.cause.javaClass.simpleName),
                    result.cause,
                )
                is ConnectResult.ProtocolError -> throw IllegalStateException(
                    "CBSSH protocol negotiation failed for ${request.host}:${request.port}: ${result.message}",
                    result.cause,
                )
            }
            authenticateCbssh(client, request)
            val session = checkNotNull(client.openSession()) { "The server did not open an SSH session." }
            check(session.requestPty(request.terminalType, request.columns, request.rows)) {
                "The server rejected the terminal PTY request."
            }
            check(session.requestShell()) { "The server rejected the interactive shell request." }
            return CbsshTerminalSession(client, session)
        } catch (failure: Throwable) {
            withContext(NonCancellable + Dispatchers.IO) { runCatching { client.disconnect() } }
            throw failure
        }
    }
}

private class CbsshTerminalSession(
    private val client: CbSshClient,
    private val session: CbSshSession,
) : SshInteractiveSession {
    private val closed = AtomicBoolean(false)
    private val forwarderLock = Any()
    private val activeForwarders = CopyOnWriteArrayList<SshPortForwardHandle>()
    private val disconnectMonitor = CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
        client.disconnectedFlow.first()
        if (closed.compareAndSet(false, true)) {
            withContext(NonCancellable + Dispatchers.IO) {
                stopTrackedForwarders(afterDisconnect = true)
                runCatching { session.close() }
                runCatching { client.disconnect() }
            }
        }
    }

    private suspend fun track(handle: SshPortForwardHandle): SshPortForwardHandle {
        val added = synchronized(forwarderLock) {
            if (closed.get()) false else {
                activeForwarders += handle
                true
            }
        }
        if (!added) {
            withContext(NonCancellable) { runCatching { handle.stop() } }
            error("The SSH session closed while the forwarding listener was starting.")
        }
        return handle
    }

    private suspend fun stopTrackedForwarders(afterDisconnect: Boolean = false) {
        val snapshot = synchronized(forwarderLock) {
            activeForwarders.toList().also { activeForwarders.clear() }
        }
        snapshot.forEach { handle ->
            if (afterDisconnect && handle is ManagedSshPortForwardHandle) {
                // The SSH peer is gone; the remote listener no longer exists and no stop
                // request can be delivered. Local listeners still need explicit teardown.
                handle.markInactiveAfterDisconnect()
            } else {
                runCatching { handle.stop() }
            }
        }
    }

    override suspend fun startLocalPortForward(
        bindHost: String,
        bindPort: Int,
        targetHost: String,
        targetPort: Int,
    ): SshPortForwardHandle = track(
        LocalSocketForwardingServer.start(bindHost, bindPort) { socket ->
            forwardDirectTcp(socket, targetHost, targetPort)
        },
    )

    override suspend fun startDynamicPortForward(
        bindHost: String,
        bindPort: Int,
    ): SshPortForwardHandle = track(
        DynamicSocksForwardingServer.start(bindHost, bindPort) { socket, host, port, onConnected ->
            forwardDirectTcp(socket, host, port, onConnected)
        },
    )

    override suspend fun startRemotePortForward(
        bindHost: String,
        bindPort: Int,
        targetHost: String,
        targetPort: Int,
    ): SshPortForwardHandle {
        val forwarder = client.remotePortForward(bindHost, bindPort, targetHost, targetPort)
            ?: error("The SSH server rejected the remote port-forward request.")
        return track(
            ManagedSshPortForwardHandle(forwarder.boundHost, forwarder.boundPort) {
                forwarder.stop()
            },
        )
    }

    private suspend fun forwardDirectTcp(
        socket: Socket,
        targetHost: String,
        targetPort: Int,
        onConnected: () -> Unit = {},
    ) = coroutineScope {
        val toSsh = ByteChannel(autoFlush = true)
        val fromSsh = ByteChannel(autoFlush = true)
        val streamForwarder = client.forwardStream(
            toSsh,
            fromSsh,
            targetHost,
            targetPort,
            socket.inetAddress.hostAddress ?: "127.0.0.1",
            socket.port,
        ) ?: error("The SSH server refused the direct-tcpip channel to $targetHost:$targetPort.")
        try {
            onConnected()
            val upstream = launch(Dispatchers.IO) {
                val input = socket.getInputStream()
                val buffer = ByteArray(16 * 1024)
                try {
                    while (true) {
                        val count = input.read(buffer)
                        if (count < 0) break
                        if (count > 0) toSsh.writeFully(buffer, 0, count)
                    }
                } finally {
                    buffer.fill(0)
                    runCatching { toSsh.close() }
                }
            }
            val downstream = launch(Dispatchers.IO) {
                val output = socket.getOutputStream()
                val buffer = ByteArray(16 * 1024)
                try {
                    while (true) {
                        val count = fromSsh.readAvailable(buffer, 0, buffer.size)
                        if (count < 0) break
                        if (count > 0) {
                            output.write(buffer, 0, count)
                            output.flush()
                        }
                    }
                } finally {
                    buffer.fill(0)
                    runCatching { socket.shutdownOutput() }
                }
            }
            upstream.closeTransportOnFailure {
                runCatching { socket.close() }
                runCatching { toSsh.cancel() }
                runCatching { fromSsh.cancel() }
            }
            downstream.closeTransportOnFailure {
                runCatching { socket.close() }
                runCatching { toSsh.cancel() }
                runCatching { fromSsh.cancel() }
            }
            try {
                joinAll(upstream, downstream)
            } finally {
                upstream.cancelAndJoin()
                downstream.cancelAndJoin()
            }
        } finally {
            withContext(NonCancellable + Dispatchers.IO) {
                runCatching { streamForwarder.stop() }
                runCatching { toSsh.cancel() }
                runCatching { fromSsh.cancel() }
                runCatching { socket.close() }
            }
        }
    }

    override val output: Flow<ByteArray> = channelFlow {
        val stdout = launch {
            for (chunk in session.stdout) send(chunk.copyOf())
        }
        val stderr = launch {
            for (chunk in session.stderr) send(chunk.copyOf())
        }
        try {
            stdout.join()
            stderr.join()
        } finally {
            withContext(NonCancellable + Dispatchers.IO) { runCatching { close() } }
        }
    }

    override suspend fun write(data: ByteArray) {
        session.write(data)
    }

    override suspend fun resize(columns: Int, rows: Int) {
        session.resizeTerminal(columns, rows, 0, 0)
    }

    override suspend fun close() {
        if (!closed.compareAndSet(false, true)) return
        withContext(NonCancellable + Dispatchers.IO) {
            disconnectMonitor.cancelAndJoin()
            stopTrackedForwarders()
            try {
                session.close()
            } finally {
                client.disconnect()
            }
        }
    }
}

private interface ClearableKeyProvider : KeyProvider {
    fun clear()
}

private fun sshjFido2KeyProvider(credential: SshCredential.Fido2): ClearableKeyProvider {
    require(credential.algorithmName == "sk-ecdsa-sha2-nistp256@openssh.com" ||
        credential.algorithmName == "sk-ssh-ed25519@openssh.com") {
        "Unsupported OpenSSH YubiKey security-key algorithm."
    }
    val publicKeyBuffer = Buffer.PlainBuffer(credential.publicKeyBlob)
    val encodedAlgorithm = publicKeyBuffer.readString()
    require(encodedAlgorithm == credential.algorithmName) {
        "The saved YubiKey public key does not match its credential metadata."
    }
    val keyType = KeyType.fromString(encodedAlgorithm)
    require(keyType == KeyType.SK_ECDSA || keyType == KeyType.SK_ED25519) {
        "SSHJ cannot use this YubiKey public-key type."
    }
    val publicKey = keyType.readPubKeyFromBuffer(publicKeyBuffer) as? SecurityKeyPublicKey
        ?: error("SSHJ did not decode the OpenSSH security-key public key.")
    require(publicKeyBuffer.available() == 0) { "The saved YubiKey public key contains trailing data." }
    val keyHandle = credential.keyHandle.copyOf()
    require(keyHandle.isNotEmpty() && keyHandle.size <= 512) { "The saved YubiKey credential handle is malformed." }
    val requiredFlags = 0x01 or (if (credential.requireUserVerification) 0x04 else 0)
    val signer = SecurityKeySigner { signingRequest ->
        require(signingRequest.getKeyTypeName() == credential.algorithmName &&
            signingRequest.getApplication() == "ssh:" &&
            signingRequest.getKeyHandle().contentEquals(keyHandle)) {
            "SSHJ requested a signature for a different YubiKey credential."
        }
        require((signingRequest.getMinFlags().toInt() and requiredFlags) == requiredFlags) {
            "SSHJ did not preserve the saved YubiKey user-verification policy."
        }
        val dataToSign = signingRequest.getData()
            ?: throw java.io.IOException("SSHJ did not provide the original SSH data to the YubiKey signer.")
        val wireSignature = try {
            runBlocking { credential.sign(dataToSign) }
        } finally {
            dataToSign.fill(0)
        }
        try {
            decodeSshjSecurityKeySignature(wireSignature, credential.algorithmName)
        } finally {
            wireSignature.fill(0)
        }
    }
    val privateKey = SecurityKeyPrivateKey(
        credential.algorithmName,
        publicKey,
        requiredFlags.toByte(),
        keyHandle,
        signer,
    )
    return object : ClearableKeyProvider {
        override fun getPrivate(): java.security.PrivateKey = privateKey
        override fun getPublic(): PublicKey = publicKey
        override fun getType(): KeyType = keyType
        override fun clear() = keyHandle.fill(0)
    }
}

internal fun decodeSshjSecurityKeySignature(
    wireBlob: ByteArray,
    expectedAlgorithm: String,
): SecurityKeySignatureData {
    val input = java.io.DataInputStream(java.io.ByteArrayInputStream(wireBlob))
    fun readSshString(): ByteArray {
        val length = input.readInt()
        require(length in 1..4096 && length <= input.available()) { "Malformed YubiKey SSH signature." }
        return ByteArray(length).also(input::readFully)
    }
    val algorithmBytes = readSshString()
    val algorithm = String(algorithmBytes, Charsets.UTF_8)
    val innerSignature = try {
        readSshString()
    } finally {
        algorithmBytes.fill(0)
    }
    try {
        val flags = input.readUnsignedByte()
        val counter = input.readInt().toLong() and 0xffff_ffffL
        require(input.available() == 0) { "YubiKey SSH signature contains trailing data." }
        require(algorithm == expectedAlgorithm) { "YubiKey returned an unexpected SSH signature algorithm." }
        return when (algorithm) {
            "sk-ecdsa-sha2-nistp256@openssh.com" -> {
                val ecdsa = java.io.DataInputStream(java.io.ByteArrayInputStream(innerSignature))
                fun readMpint(): ByteArray {
                    val length = ecdsa.readInt()
                    require(length in 1..128 && length <= ecdsa.available()) { "Malformed YubiKey ECDSA signature." }
                    return ByteArray(length).also(ecdsa::readFully)
                }
                val r = readMpint()
                val s = try { readMpint() } catch (failure: Throwable) { r.fill(0); throw failure }
                try {
                    require(ecdsa.available() == 0) { "YubiKey ECDSA signature contains trailing data." }
                    SecurityKeySignatureData.ecdsa(flags.toByte(), counter, r, s)
                } finally {
                    r.fill(0)
                    s.fill(0)
                }
            }
            "sk-ssh-ed25519@openssh.com" ->
                SecurityKeySignatureData.ed25519(flags.toByte(), counter, innerSignature)
            else -> throw IllegalArgumentException("Unsupported YubiKey SSH signature algorithm.")
        }
    } finally {
        innerSignature.fill(0)
    }
}

private class SshjEngine : SshEngine {
    override val id = SshEngineId.SSHJ

    override suspend fun connect(request: SshConnectionRequest): SshInteractiveSession =
        withContext(Dispatchers.IO) {
            // The app deliberately avoids SSHJ's default global BouncyCastle registration.
            SecurityUtils.setRegisterBouncyCastle(false)
            val config = DefaultConfig()
            if (request.requireHybridKex) {
                check(MLKEM768X25519SHA256.isSupported()) {
                    "This runtime cannot provide ML-KEM-768. Enable the explicit classical-KEX compatibility option for this host or use a runtime with ML-KEM support."
                }
            }
            SshjAlgorithmPolicy.configure(config, request.requireHybridKex)
            val client = SSHClient(config)
            client.addHostKeyVerifier(object : SshjHostKeyVerifier {
                override fun verify(hostname: String, port: Int, key: PublicKey): Boolean {
                    val type = KeyType.fromKey(key)
                    if (type == KeyType.UNKNOWN) return false
                    val buffer = Buffer.PlainBuffer()
                    buffer.putPublicKey(key)
                    val end = buffer.rpos() + buffer.available()
                    val blob = buffer.array().copyOfRange(buffer.rpos(), end)
                    return runBlocking {
                        request.hostKeyApproval.verify(hostname, port, type.toString(), fingerprint(blob))
                    }
                }

                override fun findExistingAlgorithms(hostname: String, port: Int): MutableList<String> =
                    mutableListOf()
            })
            try {
                client.setConnectTimeout(30_000)
                // Keep socket reads unbounded while the synchronous host-key verifier awaits user approval.
                client.setTimeout(0)
                cancellableIo({ client.disconnect() }) { client.connect(request.host, request.port) }
                // The interactive host-key callback has completed; bound authentication reads now.
                client.setTimeout(30_000)
                when (val credential = request.credential) {
                    SshCredential.TailscaleSsh -> {
                        val compatibilityPassword = TailscaleSshAuth.DUMMY_PASSWORD.toCharArray()
                        try {
                            cancellableIo({ client.disconnect() }) {
                                client.authPassword(TailscaleSshAuth.username(request.username), compatibilityPassword)
                            }
                        } finally {
                            compatibilityPassword.fill('\u0000')
                        }
                    }
                    is SshCredential.Password -> {
                        val passwordCopy = credential.value.clone()
                        try {
                            cancellableIo({ client.disconnect() }) { client.authPassword(request.username, passwordCopy) }
                        } finally {
                            passwordCopy.fill('\u0000')
                        }
                    }
                    is SshCredential.PrivateKey -> {
                        val provider = client.loadKeys(pemFromPkcs8(credential.pkcs8), null, null)
                        cancellableIo({ client.disconnect() }) { client.authPublickey(request.username, provider) }
                    }
                    is SshCredential.Fido2 -> {
                        val provider = sshjFido2KeyProvider(credential)
                        try {
                            cancellableIo({
                                runCatching { client.disconnect() }
                                credential.cancelSigning()
                            }) {
                                client.authPublickey(request.username, provider)
                            }
                        } finally {
                            provider.clear()
                        }
                    }
                }
                val sshSession = cancellableIo({ client.disconnect() }) { client.startSession() }
                cancellableIo({ client.disconnect() }) { sshSession.allocatePTY(request.terminalType, request.columns, request.rows, 0, 0, emptyMap()) }
                val shell = cancellableIo({ client.disconnect() }) { sshSession.startShell() }
                // The connected shell must not inherit the short handshake/authentication deadline.
                client.setTimeout(0)
                SshjTerminalSession(client, sshSession, shell)
            } catch (failure: Throwable) {
                withContext(NonCancellable + Dispatchers.IO) { runCatching { client.disconnect() } }
                throw failure
            }
        }
}

private class SshjTerminalSession(
    private val client: SSHClient,
    private val sshSession: net.schmizz.sshj.connection.channel.direct.Session,
    private val shell: SshjShell,
) : SshInteractiveSession {
    private val closed = AtomicBoolean(false)
    private val forwarderLock = Any()
    private val activeForwarders = CopyOnWriteArrayList<SshPortForwardHandle>()
    private val disconnectScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    init {
        // SSHJ reports unexpected EOF and server-initiated disconnects on its transport reader.
        // Observe that event directly so local listeners and accepted sockets are closed even
        // when the terminal output flow is not being collected by the UI.
        client.connection.transport.setDisconnectListener(
            DisconnectListener { _, _ ->
                if (closed.compareAndSet(false, true)) {
                    disconnectScope.launch {
                        try {
                            withContext(NonCancellable + Dispatchers.IO) {
                                stopTrackedForwarders(afterDisconnect = true)
                                runCatching { shell.close() }
                                runCatching { sshSession.close() }
                                runCatching { client.disconnect() }
                            }
                        } finally {
                            disconnectScope.cancel()
                        }
                    }
                }
            },
        )
    }

    private suspend fun track(handle: SshPortForwardHandle): SshPortForwardHandle {
        val added = synchronized(forwarderLock) {
            if (closed.get()) false else {
                activeForwarders += handle
                true
            }
        }
        if (!added) {
            withContext(NonCancellable) { runCatching { handle.stop() } }
            error("The SSH session closed while the forwarding listener was starting.")
        }
        return handle
    }

    private suspend fun stopTrackedForwarders(afterDisconnect: Boolean = false) {
        val snapshot = synchronized(forwarderLock) {
            activeForwarders.toList().also { activeForwarders.clear() }
        }
        snapshot.forEach { handle ->
            if (afterDisconnect && handle is ManagedSshPortForwardHandle) {
                // Stop the app-owned accepted-channel/socket registry first. The remote cancel
                // request will fail on a dead transport, so force the handle inactive afterward.
                runCatching { handle.stop() }
                handle.markInactiveAfterDisconnect()
            } else {
                runCatching { handle.stop() }
            }
        }
    }

    override suspend fun startLocalPortForward(
        bindHost: String,
        bindPort: Int,
        targetHost: String,
        targetPort: Int,
    ): SshPortForwardHandle = track(
        LocalSocketForwardingServer.start(bindHost, bindPort) { socket ->
            forwardDirectTcp(socket, targetHost, targetPort)
        },
    )

    override suspend fun startDynamicPortForward(
        bindHost: String,
        bindPort: Int,
    ): SshPortForwardHandle = track(
        DynamicSocksForwardingServer.start(bindHost, bindPort) { socket, host, port, onConnected ->
            forwardDirectTcp(socket, host, port, onConnected)
        },
    )

    override suspend fun startRemotePortForward(
        bindHost: String,
        bindPort: Int,
        targetHost: String,
        targetPort: Int,
    ): SshPortForwardHandle {
        val remoteForwarder = client.remotePortForwarder
        val requested = SshjRemotePortForwarder.Forward(bindHost, bindPort)
        val resources = SshjRemoteForwardResources()
        val bound = try {
            cancellableIo({ client.disconnect() }) {
                remoteForwarder.bind(
                    requested,
                    TrackedSshjRemoteConnectListener(InetSocketAddress(targetHost, targetPort), resources),
                )
            }
        } catch (failure: Throwable) {
            resources.stopAndJoin()
            throw failure
        }
        return track(
            ManagedSshPortForwardHandle(bound.address, bound.port) {
                withContext(NonCancellable + Dispatchers.IO) {
                    try {
                        resources.stopAndJoin()
                    } finally {
                        remoteForwarder.cancel(bound)
                    }
                }
            },
        )
    }

    private suspend fun forwardDirectTcp(
        socket: Socket,
        targetHost: String,
        targetPort: Int,
        onConnected: () -> Unit = {},
    ) = coroutineScope {
        val direct = DirectConnection(client.connection, targetHost, targetPort)
        try {
            cancellableIo({ runCatching { direct.close() } }) { direct.open() }
            onConnected()
            val upstream = launch(Dispatchers.IO) {
                socket.getInputStream().copyTo(direct.outputStream)
                runCatching { direct.outputStream.close() }
            }
            val downstream = launch(Dispatchers.IO) {
                direct.inputStream.copyTo(socket.getOutputStream())
                runCatching { socket.shutdownOutput() }
            }
            upstream.closeTransportOnFailure {
                runCatching { socket.close() }
                runCatching { direct.close() }
            }
            downstream.closeTransportOnFailure {
                runCatching { socket.close() }
                runCatching { direct.close() }
            }
            try {
                joinAll(upstream, downstream)
            } finally {
                upstream.cancelAndJoin()
                downstream.cancelAndJoin()
            }
        } finally {
            withContext(NonCancellable + Dispatchers.IO) {
                runCatching { direct.close() }
                runCatching { socket.close() }
            }
        }
    }

    override val output: Flow<ByteArray> = channelFlow {
        val stdout = launch(Dispatchers.IO) {
            pump(shell.inputStream, this@channelFlow::send) { closed.get() }
        }
        val stderr = launch(Dispatchers.IO) {
            pump(shell.errorStream, this@channelFlow::send) { closed.get() }
        }
        try {
            stdout.join()
            stderr.join()
        } finally {
            withContext(NonCancellable + Dispatchers.IO) { runCatching { close() } }
        }
    }

    override suspend fun write(data: ByteArray) {
        cancellableIo({ client.disconnect() }) {
            shell.outputStream.apply {
                write(data)
                flush()
            }
        }
    }

    override suspend fun resize(columns: Int, rows: Int) {
        cancellableIo({ client.disconnect() }) { shell.changeWindowDimensions(columns, rows, 0, 0) }
    }

    override suspend fun close() {
        if (!closed.compareAndSet(false, true)) return
        withContext(NonCancellable + Dispatchers.IO) {
            disconnectScope.cancel()
            stopTrackedForwarders()
            runCatching { shell.close() }
            runCatching { sshSession.close() }
            client.disconnect()
        }
    }
}

private class MwiedeJschEngine : SshEngine {
    override val id = SshEngineId.MWIEDE_JSCH

    override suspend fun connect(request: SshConnectionRequest): SshInteractiveSession =
        withContext(Dispatchers.IO) {
            require(!request.requireHybridKex) {
                "mwiede/JSch does not implement the required ML-KEM hybrid key exchange. Enable the explicit classical-KEX compatibility option for this host or select cbssh/SSHJ."
            }
            val jsch = JSch()
            val sessionUsername = if (request.credential == SshCredential.TailscaleSsh) {
                TailscaleSshAuth.username(request.username)
            } else request.username
            val session = jsch.getSession(sessionUsername, request.host, request.port)
            val connectingSocket = AtomicReference<Socket?>()
            session.setSocketFactory(object : com.jcraft.jsch.SocketFactory {
                override fun createSocket(host: String, port: Int): Socket =
                    Socket().also { socket ->
                        connectingSocket.set(socket)
                        socket.connect(InetSocketAddress(host, port), 30_000)
                    }

                override fun getInputStream(socket: Socket): InputStream = socket.getInputStream()

                override fun getOutputStream(socket: Socket): OutputStream = socket.getOutputStream()
            })
            session.setTimeout(0)
            val repository = object : HostKeyRepository {
                override fun check(host: String, key: ByteArray): Int {
                    val parsed = try {
                        HostKey(host, key)
                    } catch (_: Exception) {
                        return HostKeyRepository.NOT_INCLUDED
                    }
                    val blob = try {
                        Base64.getDecoder().decode(parsed.key)
                    } catch (_: Exception) {
                        return HostKeyRepository.NOT_INCLUDED
                    }
                    val accepted = runBlocking {
                        request.hostKeyApproval.verify(
                            request.host,
                            request.port,
                            parsed.type,
                            fingerprint(blob),
                        )
                    }
                    if (accepted) {
                        // Start the SSH authentication read deadline only after user trust approval.
                        session.setTimeout(30_000)
                        return HostKeyRepository.OK
                    }
                    return HostKeyRepository.NOT_INCLUDED
                }

                override fun add(hostkey: HostKey, ui: com.jcraft.jsch.UserInfo?) = Unit
                override fun remove(host: String?, type: String?) = Unit
                override fun remove(host: String?, type: String?, key: ByteArray?) = Unit
                override fun getKnownHostsRepositoryID(): String = "vault-known-hosts"
                override fun getHostKey(): Array<HostKey> = emptyArray()
                override fun getHostKey(host: String?, type: String?): Array<HostKey> = emptyArray()
            }
            jsch.hostKeyRepository = repository
            // The custom socket factory bounds TCP connect separately; connect(0) does not impose
            // a socket read deadline across the interactive host-key callback.
            session.setConfig("StrictHostKeyChecking", "yes")
            session.setConfig(
                "kex",
                "curve25519-sha256,curve25519-sha256@libssh.org,ecdh-sha2-nistp256,ecdh-sha2-nistp384,ecdh-sha2-nistp521,diffie-hellman-group14-sha256,diffie-hellman-group16-sha512",
            )
            session.setConfig(
                "server_host_key",
                "ssh-ed25519,ecdsa-sha2-nistp256,ecdsa-sha2-nistp384,ecdsa-sha2-nistp521,rsa-sha2-512,rsa-sha2-256",
            )
            session.setConfig(
                "PubkeyAcceptedAlgorithms",
                "ssh-ed25519,ecdsa-sha2-nistp256,ecdsa-sha2-nistp384,ecdsa-sha2-nistp521,rsa-sha2-512,rsa-sha2-256",
            )
            session.setConfig(
                "cipher.s2c",
                "aes256-gcm@openssh.com,aes128-gcm@openssh.com,chacha20-poly1305@openssh.com,aes256-ctr,aes192-ctr,aes128-ctr",
            )
            session.setConfig(
                "cipher.c2s",
                "aes256-gcm@openssh.com,aes128-gcm@openssh.com,chacha20-poly1305@openssh.com,aes256-ctr,aes192-ctr,aes128-ctr",
            )
            session.setConfig(
                "mac.s2c",
                "hmac-sha2-512-etm@openssh.com,hmac-sha2-256-etm@openssh.com,hmac-sha2-512,hmac-sha2-256",
            )
            session.setConfig(
                "mac.c2s",
                "hmac-sha2-512-etm@openssh.com,hmac-sha2-256-etm@openssh.com,hmac-sha2-512,hmac-sha2-256",
            )
            session.setConfig("compression.s2c", "none")
            session.setConfig("compression.c2s", "none")
            if (request.credential == SshCredential.TailscaleSsh) {
                // The Tailscale +password compatibility path must send password auth explicitly.
                session.setConfig("PreferredAuthentications", "password")
            }
            session.serverAliveInterval = 30_000
            try {
                when (val credential = request.credential) {
                    SshCredential.TailscaleSsh -> {
                        val compatibilityPassword = TailscaleSshAuth.DUMMY_PASSWORD.toByteArray(Charsets.UTF_8)
                        try {
                            session.setPassword(compatibilityPassword)
                        } finally {
                            compatibilityPassword.fill(0)
                        }
                    }
                    is SshCredential.Password -> {
                        val encodedPassword = Charsets.UTF_8.encode(java.nio.CharBuffer.wrap(credential.value))
                        val passwordBytes = ByteArray(encodedPassword.remaining()).also(encodedPassword::get)
                        try {
                            session.setPassword(passwordBytes)
                        } finally {
                            passwordBytes.fill(0)
                            if (encodedPassword.hasArray()) encodedPassword.array().fill(0)
                        }
                    }
                    is SshCredential.PrivateKey -> {
                        val pemBytes = pemBytesFromPkcs8(credential.pkcs8)
                        try {
                            jsch.addIdentity("vault-selected-key", pemBytes, null, null)
                        } finally {
                            pemBytes.fill(0)
                        }
                    }
                    is SshCredential.Fido2 -> error("The mwiede JSch adapter does not support the app's FIDO2 signer. Choose cbssh or SSHJ for this identity; no fallback was attempted.")
                }
                cancellableIo({
                    runCatching { connectingSocket.get()?.close() }
                    runCatching { session.disconnect() }
                }) { session.connect(0) }
                val channel = cancellableIo({ session.disconnect() }) { session.openChannel("shell") as ChannelShell }
                channel.setPtyType(request.terminalType)
                channel.setPtySize(request.columns, request.rows, 0, 0)
                val input = channel.inputStream
                val error = channel.extInputStream
                val output = channel.outputStream
                cancellableIo({ session.disconnect() }) { channel.connect(30_000) }
                session.setTimeout(0)
                JschTerminalSession(session, channel, input, error, output)
            } catch (failure: Throwable) {
                withContext(NonCancellable + Dispatchers.IO) {
                    runCatching { connectingSocket.get()?.close() }
                    runCatching { session.disconnect() }
                }
                throw failure
            }
        }
}

private class JschTerminalSession(
    private val session: JschSession,
    private val channel: ChannelShell,
    private val input: InputStream,
    private val error: InputStream,
    private val outputStream: OutputStream,
) : SshInteractiveSession {
    private val closed = AtomicBoolean(false)
    private val forwarderLock = Any()
    private val activeForwarders = CopyOnWriteArrayList<SshPortForwardHandle>()

    private suspend fun track(handle: SshPortForwardHandle): SshPortForwardHandle {
        val added = synchronized(forwarderLock) {
            if (closed.get()) false else {
                activeForwarders += handle
                true
            }
        }
        if (!added) {
            withContext(NonCancellable) { runCatching { handle.stop() } }
            error("The SSH session closed while the forwarding listener was starting.")
        }
        return handle
    }

    private suspend fun stopTrackedForwarders() {
        val snapshot = synchronized(forwarderLock) {
            activeForwarders.toList().also { activeForwarders.clear() }
        }
        snapshot.forEach { runCatching { it.stop() } }
    }

    override suspend fun startLocalPortForward(
        bindHost: String,
        bindPort: Int,
        targetHost: String,
        targetPort: Int,
    ): SshPortForwardHandle = track(
        LocalSocketForwardingServer.start(bindHost, bindPort) { socket ->
            forwardDirectTcp(socket, targetHost, targetPort)
        },
    )

    override suspend fun startDynamicPortForward(
        bindHost: String,
        bindPort: Int,
    ): SshPortForwardHandle = track(
        DynamicSocksForwardingServer.start(bindHost, bindPort) { socket, host, port, onConnected ->
            forwardDirectTcp(socket, host, port, onConnected)
        },
    )

    override suspend fun startRemotePortForward(
        bindHost: String,
        bindPort: Int,
        targetHost: String,
        targetPort: Int,
    ): SshPortForwardHandle {
        val remoteSockets = TrackedJschRemoteSocketFactory()
        cancellableIo({ session.disconnect() }) {
            session.setPortForwardingR(bindHost, bindPort, targetHost, targetPort, remoteSockets)
        }
        return track(
            ManagedSshPortForwardHandle(bindHost, bindPort) {
                withContext(NonCancellable + Dispatchers.IO) {
                    try {
                        remoteSockets.closeAll()
                    } finally {
                        session.delPortForwardingR(bindHost, bindPort)
                    }
                }
            },
        )
    }

    private suspend fun forwardDirectTcp(
        socket: Socket,
        targetHost: String,
        targetPort: Int,
        onConnected: () -> Unit = {},
    ) = coroutineScope {
        val direct = withContext(Dispatchers.IO) {
            session.openChannel("direct-tcpip") as ChannelDirectTCPIP
        }
        try {
            direct.setHost(targetHost)
            direct.setPort(targetPort)
            direct.setOrgIPAddress(socket.inetAddress.hostAddress ?: "127.0.0.1")
            direct.setOrgPort(socket.port)
            // Install the receive pipe before the server can send any channel data.
            val remoteInput = direct.inputStream
            val remoteOutput = direct.outputStream
            cancellableIo({ direct.disconnect() }) { direct.connect(30_000) }
            onConnected()
            val upstream = launch(Dispatchers.IO) {
                socket.getInputStream().copyTo(remoteOutput)
                runCatching { remoteOutput.close() }
            }
            val downstream = launch(Dispatchers.IO) {
                remoteInput.copyTo(socket.getOutputStream())
                runCatching { socket.shutdownOutput() }
            }
            upstream.closeTransportOnFailure {
                runCatching { socket.close() }
                runCatching { direct.disconnect() }
            }
            downstream.closeTransportOnFailure {
                runCatching { socket.close() }
                runCatching { direct.disconnect() }
            }
            try {
                joinAll(upstream, downstream)
            } finally {
                upstream.cancelAndJoin()
                downstream.cancelAndJoin()
            }
        } finally {
            withContext(NonCancellable + Dispatchers.IO) {
                runCatching { direct.disconnect() }
                runCatching { socket.close() }
            }
        }
    }

    override val output: Flow<ByteArray> = channelFlow {
        val stdout = launch(Dispatchers.IO) { pump(input, this@channelFlow::send) }
        val stderr = launch(Dispatchers.IO) { pump(error, this@channelFlow::send) }
        try {
            stdout.join()
            stderr.join()
        } finally {
            withContext(NonCancellable + Dispatchers.IO) { runCatching { close() } }
        }
    }

    override suspend fun write(data: ByteArray) {
        cancellableIo({ session.disconnect() }) {
            outputStream.write(data)
            outputStream.flush()
        }
    }

    override suspend fun resize(columns: Int, rows: Int) {
        cancellableIo({ session.disconnect() }) { channel.setPtySize(columns, rows, 0, 0) }
    }

    override suspend fun close() {
        if (!closed.compareAndSet(false, true)) return
        withContext(NonCancellable + Dispatchers.IO) {
            stopTrackedForwarders()
            runCatching { channel.disconnect() }
            runCatching { session.disconnect() }
        }
    }
}

private suspend fun pump(
    input: InputStream,
    emit: suspend (ByteArray) -> Unit,
    isExpectedDisconnect: () -> Boolean = { false },
) {
    val buffer = ByteArray(4096)
    try {
        while (true) {
            val count = input.read(buffer)
            if (count < 0) break
            if (count > 0) emit(buffer.copyOf(count))
        }
    } catch (failure: IOException) {
        // An expected SSH transport disconnect completes terminal output normally. Preserve
        // unrelated read failures so callers can still observe genuine I/O errors.
        if (!isExpectedDisconnect()) throw failure
    } finally {
        buffer.fill(0)
        runCatching { input.close() }
    }
}
