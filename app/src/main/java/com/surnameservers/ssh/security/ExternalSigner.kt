package com.surnameservers.ssh.security

import android.app.Activity

/**
 * Signing-only boundary for authenticators. Implementations return OpenSSH security-key signature
 * metadata; they never return or export private-key material. CTAP2/FIDO2 and PIV remain separate.
 */
interface Fido2SshSigner {
    suspend fun sign(request: OpenSshSecurityKeyRequest): OpenSshSecurityKeySignature
}

interface YubiKeyPivSigner {
    suspend fun sign(request: PivSshSigningRequest): ByteArray
}

data class OpenSshSecurityKeyRequest(
    val credential: Fido2CredentialReference,
    /** Exact SSH user-authentication data supplied by the SSH engine. */
    val dataToSign: ByteArray,
    val transport: YubiKeyTransport,
    val requireUserVerification: Boolean = credential.requiresUserVerification,
    /** Supplied for this operation only; callers must clear their original array after use. */
    val pin: CharArray? = null,
)

data class PivSshSigningRequest(
    val keyReference: String,
    val algorithm: String,
    val dataToSign: ByteArray,
)

/** Concrete FIDO2 signer. The current app has no production SSH engine to call it yet. */
class YubiKeyFido2SshSigner(
    private val controller: YubiKeyFido2Controller,
    private val activityProvider: () -> Activity?,
) : Fido2SshSigner {
    override suspend fun sign(request: OpenSshSecurityKeyRequest): OpenSshSecurityKeySignature {
        val activity = activityProvider()
            ?: throw IllegalStateException("The app must be in the foreground to use a YubiKey.")
        return controller.sign(activity, request.transport, request)
    }
}
