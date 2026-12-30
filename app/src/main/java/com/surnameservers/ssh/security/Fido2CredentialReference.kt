package com.surnameservers.ssh.security

import com.yubico.yubikit.fido.Cbor
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.nio.ByteBuffer
import java.nio.charset.StandardCharsets
import java.util.Base64
import org.bouncycastle.asn1.ASN1Integer
import org.bouncycastle.asn1.ASN1Primitive
import org.bouncycastle.asn1.ASN1Sequence

/**
 * Non-exportable FIDO2 credential metadata. The credential ID is an authenticator handle, not
 * private-key material; it is stored only inside the encrypted vault reference.
 */
data class Fido2CredentialReference(
    val algorithmId: Int,
    val credentialId: ByteArray,
    val publicKeyBlob: ByteArray,
    val application: String = OPENSSH_APPLICATION,
    val requiresUserVerification: Boolean,
) {
    val sshAlgorithm: String
        get() = OpenSshSecurityKeyCodec.algorithmName(algorithmId)

    fun clearCredentialHandle() = credentialId.fill(0)

    fun authorizedKeysLine(comment: String = "SSH YubiKey"): String {
        val safeComment = comment.filterNot(Char::isISOControl).take(64)
        val encoded = Base64.getEncoder().encodeToString(publicKeyBlob)
        return if (safeComment.isBlank()) "$sshAlgorithm $encoded" else "$sshAlgorithm $encoded $safeComment"
    }

    companion object {
        const val OPENSSH_APPLICATION = "ssh:"
    }
}

/** Versioned serialization for storage inside VaultCredentialStore's encrypted reference envelope. */
object Fido2CredentialReferenceCodec {
    private const val VERSION = 1
    private const val MAX_CREDENTIAL_ID_BYTES = 512
    private const val MAX_PUBLIC_KEY_BLOB_BYTES = 160

    fun encode(reference: Fido2CredentialReference): String {
        require(reference.application == Fido2CredentialReference.OPENSSH_APPLICATION) {
            "Only OpenSSH security-key credentials are supported."
        }
        OpenSshSecurityKeyCodec.algorithmName(reference.algorithmId)
        require(reference.credentialId.isNotEmpty() && reference.credentialId.size <= MAX_CREDENTIAL_ID_BYTES)
        require(reference.publicKeyBlob.isNotEmpty() && reference.publicKeyBlob.size <= MAX_PUBLIC_KEY_BLOB_BYTES)
        OpenSshSecurityKeyCodec.validatePublicKeyBlob(reference.publicKeyBlob, reference.algorithmId)

        val bytes = ByteArrayOutputStream().use { buffer ->
            DataOutputStream(buffer).use { output ->
                output.writeInt(VERSION)
                output.writeInt(reference.algorithmId)
                output.writeUTF(reference.application)
                output.writeBoolean(reference.requiresUserVerification)
                output.writeInt(reference.credentialId.size)
                output.write(reference.credentialId)
                output.writeInt(reference.publicKeyBlob.size)
                output.write(reference.publicKeyBlob)
            }
            buffer.toByteArray()
        }
        return try {
            Base64.getUrlEncoder().withoutPadding().encodeToString(bytes).also { encoded ->
                require(encoded.length <= 1024) { "YubiKey credential reference exceeds the vault's storage limit." }
            }
        } finally {
            bytes.fill(0)
        }
    }

    fun decode(encoded: CharArray): Fido2CredentialReference {
        val encodedBytes = StandardCharsets.US_ASCII.encode(java.nio.CharBuffer.wrap(encoded))
        val inputText = ByteArray(encodedBytes.remaining()).also(encodedBytes::get)
        val decoded = try {
            Base64.getUrlDecoder().decode(inputText)
        } finally {
            inputText.fill(0)
            if (encodedBytes.hasArray()) encodedBytes.array().fill(0)
        }
        try {
            return DataInputStream(ByteArrayInputStream(decoded)).use { input ->
                require(input.readInt() == VERSION) { "Unsupported YubiKey credential reference version." }
                val algorithmId = input.readInt()
                OpenSshSecurityKeyCodec.algorithmName(algorithmId)
                val application = input.readUTF()
                require(application == Fido2CredentialReference.OPENSSH_APPLICATION) {
                    "Unsupported FIDO2 application identifier."
                }
                val requireUv = input.readBoolean()
                val credentialLength = input.readInt()
                require(credentialLength in 1..MAX_CREDENTIAL_ID_BYTES) { "Malformed FIDO2 credential handle." }
                val credentialId = ByteArray(credentialLength)
                try {
                    input.readFully(credentialId)
                    val publicKeyLength = input.readInt()
                    require(publicKeyLength in 1..MAX_PUBLIC_KEY_BLOB_BYTES) { "Malformed FIDO2 public key." }
                    val publicKeyBlob = ByteArray(publicKeyLength).also(input::readFully)
                    OpenSshSecurityKeyCodec.validatePublicKeyBlob(publicKeyBlob, algorithmId)
                    require(input.available() == 0) { "FIDO2 credential reference contains trailing data." }
                    Fido2CredentialReference(
                        algorithmId = algorithmId,
                        credentialId = credentialId,
                        publicKeyBlob = publicKeyBlob,
                        application = application,
                        requiresUserVerification = requireUv,
                    )
                } catch (failure: Throwable) {
                    credentialId.fill(0)
                    throw failure
                }
            }
        } finally {
            decoded.fill(0)
        }
    }
}

/** OpenSSH security-key wire-format helpers. */
object OpenSshSecurityKeyCodec {
    const val USER_PRESENCE_FLAG = 0x01
    const val USER_VERIFICATION_FLAG = 0x04
    private const val ATTESTED_CREDENTIAL_FLAG = 0x40
    private const val EXTENSION_DATA_FLAG = 0x80

    fun algorithmName(algorithmId: Int): String = when (algorithmId) {
        -7 -> "sk-ecdsa-sha2-nistp256@openssh.com"
        -8 -> "sk-ssh-ed25519@openssh.com"
        else -> throw IllegalArgumentException("Unsupported OpenSSH FIDO2 algorithm: $algorithmId")
    }

    /**
     * Parses the authenticatorData returned by makeCredential and constructs an OpenSSH public-key
     * blob. Attestation certificates are intentionally not retained.
     */
    fun parseAttestedCredentialData(
        authenticatorData: ByteArray,
        requireUserVerification: Boolean = false,
    ): Fido2CredentialReference {
        require(authenticatorData.size >= 55) { "YubiKey returned truncated authenticator data." }
        val flags = authenticatorData[32].toInt() and 0xff
        require(flags and OpenSshSecurityKeyCodec.USER_PRESENCE_FLAG != 0) {
            "YubiKey did not confirm user presence during credential creation."
        }
        val expectedRpIdHash = java.security.MessageDigest.getInstance("SHA-256")
            .digest(Fido2CredentialReference.OPENSSH_APPLICATION.toByteArray(StandardCharsets.UTF_8))
        require(authenticatorData.copyOfRange(0, 32).contentEquals(expectedRpIdHash)) {
            "YubiKey created a credential for a different application."
        }
        require(flags and ATTESTED_CREDENTIAL_FLAG != 0) { "YubiKey did not return attested credential data." }

        val credentialLength = ((authenticatorData[53].toInt() and 0xff) shl 8) or
            (authenticatorData[54].toInt() and 0xff)
        val credentialStart = 55
        val coseStart = credentialStart + credentialLength
        require(credentialLength in 1..512 && coseStart < authenticatorData.size) {
            "YubiKey returned a malformed credential handle."
        }
        val credentialId = authenticatorData.copyOfRange(credentialStart, coseStart)
        var retainCredentialId = false
        try {
        val buffer = ByteBuffer.wrap(authenticatorData)
        buffer.position(coseStart)
        val coseKey = Cbor.decodeFrom(buffer) as? Map<*, *>
            ?: throw IllegalArgumentException("YubiKey returned an invalid COSE public key.")
        val extensionOutput = if (flags and EXTENSION_DATA_FLAG != 0) {
            Cbor.decodeFrom(buffer) as? Map<*, *>
                ?: throw IllegalArgumentException("YubiKey returned malformed FIDO2 extension data.")
        } else {
            emptyMap<Any, Any>()
        }
        require(!buffer.hasRemaining()) { "YubiKey returned trailing authenticator data." }
        if (requireUserVerification) {
            require(flags and USER_VERIFICATION_FLAG != 0) {
                "YubiKey did not confirm user verification during credential creation."
            }
            require((extensionOutput["credProtect"] as? Number)?.toInt() == 3) {
                "YubiKey did not enforce the required credential-protection policy."
            }
        }

        val algorithmId = (coseKey[3] as? Number)?.toInt()
            ?: throw IllegalArgumentException("YubiKey public key has no COSE algorithm.")
        val publicKeyBlob = when (algorithmId) {
            -7 -> {
                require((coseKey[1] as? Number)?.toInt() == 2 &&
                    (coseKey[-1] as? Number)?.toInt() == 1) {
                    "YubiKey returned an unexpected P-256 public key."
                }
                val x = coseKey[-2] as? ByteArray
                    ?: throw IllegalArgumentException("YubiKey P-256 key is missing its X coordinate.")
                val y = coseKey[-3] as? ByteArray
                    ?: throw IllegalArgumentException("YubiKey P-256 key is missing its Y coordinate.")
                require(x.size == 32 && y.size == 32) { "YubiKey returned an invalid P-256 point." }
                val point = byteArrayOf(0x04) + x + y
                sshBlob {
                    writeSshString(algorithmName(algorithmId))
                    writeSshString("nistp256")
                    writeSshString(point)
                    writeSshString(Fido2CredentialReference.OPENSSH_APPLICATION)
                }
            }
            -8 -> {
                require((coseKey[1] as? Number)?.toInt() == 1 &&
                    (coseKey[-1] as? Number)?.toInt() == 6) {
                    "YubiKey returned an unexpected Ed25519 public key."
                }
                val x = coseKey[-2] as? ByteArray
                    ?: throw IllegalArgumentException("YubiKey Ed25519 key is missing its public value.")
                require(x.size == 32) { "YubiKey returned an invalid Ed25519 public key." }
                sshBlob {
                    writeSshString(algorithmName(algorithmId))
                    writeSshString(x)
                    writeSshString(Fido2CredentialReference.OPENSSH_APPLICATION)
                }
            }
            else -> throw IllegalArgumentException("YubiKey selected an unsupported OpenSSH FIDO2 algorithm.")
        }

        val result = Fido2CredentialReference(
            algorithmId = algorithmId,
            credentialId = credentialId,
            publicKeyBlob = publicKeyBlob,
            requiresUserVerification = requireUserVerification,
        )
        retainCredentialId = true
        return result
        } finally {
            if (!retainCredentialId) credentialId.fill(0)
        }
    }

    fun validatePublicKeyBlob(blob: ByteArray, algorithmId: Int) {
        require(blob.size in 1..160) { "Malformed OpenSSH FIDO2 public key blob." }
        DataInputStream(ByteArrayInputStream(blob)).use { input ->
            val algorithm = readSshString(input)
            require(algorithm == algorithmName(algorithmId)) { "Malformed OpenSSH FIDO2 public key type." }
            when (algorithmId) {
                -7 -> {
                    require(readSshString(input) == "nistp256") { "Malformed OpenSSH P-256 curve identifier." }
                    val point = readSshBytes(input)
                    require(point.size == 65 && point[0] == 0x04.toByte()) {
                        "Malformed OpenSSH P-256 public point."
                    }
                }
                -8 -> {
                    require(readSshBytes(input).size == 32) { "Malformed OpenSSH Ed25519 public key." }
                }
                else -> throw IllegalArgumentException("Unsupported OpenSSH FIDO2 algorithm.")
            }
            require(readSshString(input) == Fido2CredentialReference.OPENSSH_APPLICATION) {
                "OpenSSH FIDO2 public key has an unexpected application identifier."
            }
            require(input.available() == 0) { "OpenSSH FIDO2 public key contains trailing data." }
        }
    }

    private fun readSshString(input: DataInputStream): String =
        String(readSshBytes(input), StandardCharsets.UTF_8)

    private fun readSshBytes(input: DataInputStream): ByteArray {
        val length = input.readInt()
        require(length in 0..input.available()) { "Malformed OpenSSH public-key string." }
        return ByteArray(length).also(input::readFully)
    }

    fun signature(
        algorithmId: Int,
        authenticatorData: ByteArray,
        authenticatorSignature: ByteArray,
        expectedApplication: String,
        requireUserVerification: Boolean,
    ): OpenSshSecurityKeySignature {
        require(expectedApplication == Fido2CredentialReference.OPENSSH_APPLICATION) {
            "Only the OpenSSH security-key application is supported."
        }
        require(authenticatorData.size >= 37) { "YubiKey returned truncated assertion data." }
        val expectedRpIdHash = java.security.MessageDigest.getInstance("SHA-256")
            .digest(expectedApplication.toByteArray(StandardCharsets.UTF_8))
        require(authenticatorData.copyOfRange(0, 32).contentEquals(expectedRpIdHash)) {
            "YubiKey assertion was for a different application."
        }
        val flags = authenticatorData[32].toInt() and 0xff
        require(flags and USER_PRESENCE_FLAG != 0) { "YubiKey did not confirm user presence." }
        if (requireUserVerification) {
            require(flags and USER_VERIFICATION_FLAG != 0) { "YubiKey did not confirm PIN/user verification." }
        }
        val counter = ByteBuffer.wrap(authenticatorData, 33, 4).int.toLong() and 0xffff_ffffL
        val sshSignature = when (algorithmId) {
            -7 -> encodeEcdsaSignature(authenticatorSignature)
            -8 -> {
                require(authenticatorSignature.size == 64) { "YubiKey returned an invalid Ed25519 signature." }
                authenticatorSignature.copyOf()
            }
            else -> throw IllegalArgumentException("Unsupported OpenSSH FIDO2 algorithm.")
        }
        return OpenSshSecurityKeySignature(
            algorithm = algorithmName(algorithmId),
            signature = sshSignature,
            flags = flags,
            counter = counter,
        )
    }

    private fun encodeEcdsaSignature(derSignature: ByteArray): ByteArray {
        val sequence = ASN1Sequence.getInstance(ASN1Primitive.fromByteArray(derSignature))
        require(sequence.size() == 2) { "YubiKey returned a malformed ECDSA signature." }
        val rValue = ASN1Integer.getInstance(sequence.getObjectAt(0)).value
        val sValue = ASN1Integer.getInstance(sequence.getObjectAt(1)).value
        require(rValue.signum() > 0 && sValue.signum() > 0) {
            "YubiKey returned invalid ECDSA signature integers."
        }
        val r = rValue.toByteArray()
        val s = sValue.toByteArray()
        return sshBlob {
            writeSshString(r)
            writeSshString(s)
        }
    }

    private fun sshBlob(block: DataOutputStream.() -> Unit): ByteArray =
        ByteArrayOutputStream().use { bytes ->
            DataOutputStream(bytes).use(block)
            bytes.toByteArray()
        }

    private fun DataOutputStream.writeSshString(value: String) =
        writeSshString(value.toByteArray(StandardCharsets.UTF_8))

    private fun DataOutputStream.writeSshString(value: ByteArray) {
        writeInt(value.size)
        write(value)
    }
}

data class OpenSshSecurityKeySignature(
    val algorithm: String,
    /** Inner signature bytes: raw Ed25519 or the SSH mpint-pair encoding for ECDSA. */
    val signature: ByteArray,
    val flags: Int,
    val counter: Long,
) {
    fun toWireBlob(): ByteArray {
        require(flags in 0..255 && counter in 0..0xffff_ffffL) { "Invalid FIDO2 authenticator metadata." }
        require(
            algorithm == OpenSshSecurityKeyCodec.algorithmName(-7) ||
                algorithm == OpenSshSecurityKeyCodec.algorithmName(-8),
        ) { "Unsupported OpenSSH security-key signature algorithm." }
        require(signature.isNotEmpty()) { "Empty OpenSSH security-key signature." }
        return ByteArrayOutputStream().use { bytes ->
            DataOutputStream(bytes).use { output ->
                fun writeString(value: ByteArray) {
                    output.writeInt(value.size)
                    output.write(value)
                }
                writeString(algorithm.toByteArray(StandardCharsets.UTF_8))
                writeString(signature)
                output.writeByte(flags)
                output.writeInt(counter.toInt())
            }
            bytes.toByteArray()
        }
    }
}
