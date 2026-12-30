package com.surnameservers.ssh.ssh

import kotlinx.coroutines.flow.Flow

/**
 * Application-owned transport boundary. UI, persistence, and host trust never depend on
 * a concrete SSH library.
 */
interface SshEngine {
    val id: SshEngineId
    suspend fun connect(request: SshConnectionRequest): SshInteractiveSession
}

data class SshConnectionRequest(
    val host: String,
    val port: Int,
    val username: String,
    val credential: SshCredential,
    val hostKeyApproval: HostKeyApproval,
    val terminalType: String = "xterm-256color",
    val columns: Int = 100,
    val rows: Int = 32,
    /** Require ML-KEM hybrid key exchange; no classical fallback unless explicitly opted in. */
    val requireHybridKex: Boolean = true,
)

sealed interface SshCredential {
    /** Explicit Tailscale SSH authentication; no static SSH password or key is stored. */
    data object TailscaleSsh : SshCredential
    /** The caller owns and must clear the supplied array after connect returns. */
    data class Password(val value: CharArray) : SshCredential
    /** Unencrypted PKCS#8 private-key bytes supplied only for this connection. */
    data class PrivateKey(val pkcs8: ByteArray) : SshCredential
    /** A non-exportable FIDO2 key. The signer returns an OpenSSH-encoded security-key signature. */
    data class Fido2(
        val algorithmName: String,
        val publicKeyBlob: ByteArray,
        val keyHandle: ByteArray,
        val requireUserVerification: Boolean,
        /** Cancels an in-flight CTAP2 operation when SSHJ's synchronous signer is interrupted. */
        val cancelSigning: () -> Unit,
        val sign: suspend (ByteArray) -> ByteArray,
    ) : SshCredential
}

/**
 * Implementations must reject changed keys. Unknown keys are surfaced to the UI and may only
 * proceed after an explicit user comparison/approval. Fingerprints use OpenSSH SHA256 format.
 */
fun interface HostKeyApproval {
    suspend fun verify(host: String, port: Int, algorithm: String, fingerprintSha256: String): Boolean
}

/** A live interactive SSH shell. It does not reconnect automatically. */
interface SshInteractiveSession : SshPortForwardingSession {
    val output: Flow<ByteArray>
    suspend fun write(data: ByteArray)
    suspend fun resize(columns: Int, rows: Int)
    suspend fun close()
}

data class EngineCapabilities(
    val engineName: String,
    val ed25519Authentication: Boolean,
    val ed25519HostKeys: Boolean,
    val fidoSecurityKeyWireSupport: Boolean,
    val mlKem768X25519KeyExchange: Boolean,
    val hybridMlDsaEd25519Signatures: Boolean,
)

/** Tailscale SSH's documented compatibility path for clients that mishandle `none` auth. */
internal object TailscaleSshAuth {
    const val USERNAME_SUFFIX = "+password"
    const val DUMMY_PASSWORD = "tailscale-ssh"
    fun username(value: String): String {
        require(value.isNotBlank() && value == value.trim()) {
            "Enter a non-empty host username without leading or trailing whitespace."
        }
        require(!value.endsWith(USERNAME_SUFFIX)) {
            "Enter the normal host username; the Tailscale compatibility suffix is added automatically."
        }
        return value + USERNAME_SUFFIX
    }
}
