package com.surnameservers.ssh.security

import java.io.ByteArrayOutputStream
import java.math.BigInteger
import java.security.KeyPair
import java.security.KeyPairGenerator
import java.security.interfaces.DSAPublicKey
import java.security.interfaces.ECPublicKey
import java.security.interfaces.RSAPublicKey
import java.security.spec.ECGenParameterSpec
import java.util.Base64
import org.bouncycastle.jce.provider.BouncyCastleProvider

/**
 * User-authentication key algorithms. Legacy options remain available for interoperability,
 * but are deliberately separated from the recommended default in the UI.
 */
enum class SshKeyType(
    val id: String,
    val title: String,
    val legacy: Boolean,
    val warning: String?,
    internal val generator: String,
    internal val parameter: String? = null,
    internal val signature: String,
) {
    ED25519("ed25519", "Ed25519", false, null, "Ed25519", signature = "Ed25519"),
    RSA_3072("rsa-3072", "RSA 3072-bit", false, null, "RSA", "3072", "SHA512withRSA"),
    RSA_2048(
        "rsa-2048",
        "RSA 2048-bit",
        true,
        "RSA 2048-bit is retained for older servers. Prefer Ed25519 or RSA 3072-bit for new identities.",
        "RSA",
        "2048",
        "SHA256withRSA",
    ),
    ECDSA_P256(
        "ecdsa-p256",
        "ECDSA P-256",
        true,
        "ECDSA P-256 is kept for compatibility. Prefer Ed25519 unless a server or policy requires ECDSA.",
        "EC",
        "secp256r1",
        "SHA256withECDSA",
    ),
    ECDSA_P384(
        "ecdsa-p384",
        "ECDSA P-384",
        true,
        "ECDSA P-384 is kept for compatibility. Prefer Ed25519 unless a server or policy requires ECDSA.",
        "EC",
        "secp384r1",
        "SHA384withECDSA",
    ),
    ECDSA_P521(
        "ecdsa-p521",
        "ECDSA P-521",
        true,
        "ECDSA P-521 is kept for compatibility. Prefer Ed25519 unless a server or policy requires ECDSA.",
        "EC",
        "secp521r1",
        "SHA512withECDSA",
    ),
    DSA_1024(
        "dsa-1024",
        "DSA 1024-bit (ssh-dss)",
        true,
        "DSA is obsolete, limited to 1024-bit keys, and disabled by default in modern OpenSSH. Generate it only for a legacy system you control. It may not be accepted by your SSH server.",
        "DSA",
        "1024",
        "SHA1withDSA",
    );

    companion object {
        val recommended = entries.filterNot(SshKeyType::legacy)
        val legacyTypes = entries.filter(SshKeyType::legacy)

        fun fromId(id: String): SshKeyType =
            findById(id) ?: throw IllegalArgumentException("Unknown SSH key algorithm.")

        /** Returns null for records written by a newer app version. */
        fun findById(id: String): SshKeyType? = entries.firstOrNull { it.id == id }
    }

    val defaultKeySizeBits: Int
        get() = when (this) {
            ED25519 -> 256
            RSA_3072 -> 3072
            RSA_2048 -> 2048
            ECDSA_P256 -> 256
            ECDSA_P384 -> 384
            ECDSA_P521 -> 521
            DSA_1024 -> 1024
        }

    fun generate(keySizeBits: Int? = null): KeyPair {
        val generatorInstance = KeyPairGenerator.getInstance(generator, BouncyCastleProvider())
        if (generator == "RSA") {
            val requestedBits = keySizeBits ?: defaultKeySizeBits
            require(requestedBits in 2048..8192 && requestedBits % 256 == 0) {
                "RSA key size must be between 2048 and 8192 bits in 256-bit increments."
            }
            when (this) {
                RSA_3072 -> require(requestedBits >= 3072) {
                    "Recommended RSA keys must be at least 3072 bits. RSA 2048-bit generation remains in the acknowledged legacy section."
                }
                RSA_2048 -> require(requestedBits == 2048) {
                    "The legacy RSA 2048 entry is fixed at 2048 bits."
                }
                else -> Unit
            }
            generatorInstance.initialize(requestedBits)
        } else {
            require(keySizeBits == null || keySizeBits == defaultKeySizeBits) {
                "The selected SSH algorithm uses a fixed key size or named curve."
            }
            if (parameter != null) {
                if (generator == "EC") {
                    generatorInstance.initialize(ECGenParameterSpec(parameter))
                } else {
                    generatorInstance.initialize(parameter.toInt())
                }
            }
        }
        return generatorInstance.generateKeyPair()
    }

    fun openSshPublicKey(pair: KeyPair, comment: String = ""): String {
        val blob = when (this) {
            ED25519 -> {
                val raw = pair.public.encoded.takeLast(32).toByteArray()
                require(raw.size == 32) { "Unexpected Ed25519 public-key encoding." }
                SshWireWriter().apply {
                    string("ssh-ed25519")
                    string(raw)
                }.toByteArray()
            }
            RSA_3072, RSA_2048 -> {
                val key = pair.public as? RSAPublicKey
                    ?: error("The RSA provider returned an unexpected public-key type.")
                SshWireWriter().apply {
                    string("ssh-rsa")
                    mpInt(key.publicExponent)
                    mpInt(key.modulus)
                }.toByteArray()
            }
            ECDSA_P256, ECDSA_P384, ECDSA_P521 -> {
                val key = pair.public as? ECPublicKey
                    ?: error("The EC provider returned an unexpected public-key type.")
                val curve = when (this) {
                    ECDSA_P256 -> "nistp256"
                    ECDSA_P384 -> "nistp384"
                    else -> "nistp521"
                }
                val coordinateBytes = (key.params.curve.field.fieldSize + 7) / 8
                val point = ByteArray(1 + coordinateBytes * 2)
                point[0] = 0x04
                key.w.affineX.toFixedLength(coordinateBytes).copyInto(point, 1)
                key.w.affineY.toFixedLength(coordinateBytes).copyInto(point, 1 + coordinateBytes)
                SshWireWriter().apply {
                    string("ecdsa-sha2-$curve")
                    string(curve)
                    string(point)
                }.toByteArray()
            }
            DSA_1024 -> {
                val key = pair.public as? DSAPublicKey
                    ?: error("The DSA provider returned an unexpected public-key type.")
                SshWireWriter().apply {
                    string("ssh-dss")
                    mpInt(key.params.p)
                    mpInt(key.params.q)
                    mpInt(key.params.g)
                    mpInt(key.y)
                }.toByteArray()
            }
        }
        val encoded = Base64.getEncoder().encodeToString(blob)
        val normalizedComment = comment.trim()
        require(normalizedComment.length <= 255 && normalizedComment.none { Character.isISOControl(it) }) {
            "SSH key comments must contain at most 255 printable characters."
        }
        val algorithmName = when (this) {
            ED25519 -> "ssh-ed25519"
            RSA_3072, RSA_2048 -> "ssh-rsa"
            ECDSA_P256 -> "ecdsa-sha2-nistp256"
            ECDSA_P384 -> "ecdsa-sha2-nistp384"
            ECDSA_P521 -> "ecdsa-sha2-nistp521"
            DSA_1024 -> "ssh-dss"
        }
        return if (normalizedComment.isEmpty()) "$algorithmName $encoded" else "$algorithmName $encoded $normalizedComment"
    }
}

internal fun sshPublicKeyFingerprint(openSshLine: String): String {
    val fields = openSshLine.trim().split(Regex("\\s+"))
    require(fields.size >= 2) { "Malformed OpenSSH public key." }
    val blob = Base64.getDecoder().decode(fields[1])
    val digest = java.security.MessageDigest.getInstance("SHA-256").digest(blob)
    return "SHA256:" + Base64.getEncoder().withoutPadding().encodeToString(digest)
}

private fun BigInteger.toFixedLength(length: Int): ByteArray {
    val raw = toByteArray()
    val unsigned = if (raw.size > 1 && raw[0] == 0.toByte()) raw.copyOfRange(1, raw.size) else raw
    require(unsigned.size <= length) { "EC coordinate exceeds the selected curve size." }
    return ByteArray(length).also { unsigned.copyInto(it, length - unsigned.size) }
}

private class SshWireWriter {
    private val output = ByteArrayOutputStream()

    fun string(value: String) = string(value.toByteArray(Charsets.US_ASCII))

    fun string(value: ByteArray) {
        output.write(ByteArray(4).also {
            val size = value.size
            it[0] = (size ushr 24).toByte()
            it[1] = (size ushr 16).toByte()
            it[2] = (size ushr 8).toByte()
            it[3] = size.toByte()
        })
        output.write(value)
    }

    fun mpInt(value: BigInteger) {
        require(value.signum() >= 0) { "SSH public-key integers must be non-negative." }
        string(value.toByteArray())
    }

    fun toByteArray(): ByteArray = output.toByteArray()
}
