package com.surnameservers.ssh.security

import java.nio.ByteBuffer
import java.util.Base64

/**
 * Strict, provider-independent encoding helpers for OpenSSH Ed25519 public keys and PKCS#8 PEM.
 * No Android APIs are used so parsing can be covered by local JVM unit tests.
 */
internal object Ed25519OpenSshCodec {
    data class ParsedPublicKey(val rawPublic: ByteArray, val openSshLine: String)

    private const val SSH_TYPE = "ssh-ed25519"
    private const val PUBLIC_BYTES = 32
    private val X509_PREFIX = byteArrayOf(
        0x30, 0x2a, 0x30, 0x05, 0x06, 0x03, 0x2b, 0x65, 0x70, 0x03, 0x21, 0x00,
    )

    fun decodePkcs8(input: ByteArray): ByteArray {
        val begin = "-----BEGIN PRIVATE KEY-----".toByteArray(Charsets.US_ASCII)
        val end = "-----END PRIVATE KEY-----".toByteArray(Charsets.US_ASCII)
        fun startsAt(marker: ByteArray, offset: Int): Boolean =
            offset >= 0 && offset + marker.size <= input.size &&
                marker.indices.all { input[offset + it] == marker[it] }

        val first = input.indexOfFirst { !it.toInt().toChar().isWhitespace() }
        if (first < 0 || !startsAt("-----BEGIN".toByteArray(Charsets.US_ASCII), first)) {
            return input.copyOf()
        }
        require(startsAt(begin, first)) {
            "Only unencrypted PKCS#8 Ed25519 PRIVATE KEY PEM files are supported."
        }
        val bodyStart = first + begin.size
        var endOffset = -1
        for (index in bodyStart..input.size - end.size) {
            if (startsAt(end, index)) {
                endOffset = index
                break
            }
        }
        require(endOffset >= 0) { "The PKCS#8 PEM end marker is missing." }
        require(input.copyOfRange(endOffset + end.size, input.size).all { it.toInt().toChar().isWhitespace() }) {
            "Unexpected data follows the PKCS#8 PEM end marker."
        }
        val body = ByteArray(endOffset - bodyStart)
        var count = 0
        for (index in bodyStart until endOffset) {
            val value = input[index]
            if (!value.toInt().toChar().isWhitespace()) body[count++] = value
        }
        val compact = body.copyOf(count)
        body.fill(0)
        return try {
            Base64.getDecoder().decode(compact)
        } catch (error: IllegalArgumentException) {
            throw IllegalArgumentException("The PKCS#8 PEM file is malformed.", error)
        } finally {
            compact.fill(0)
        }
    }

    fun parsePublicKey(document: String): ParsedPublicKey {
        val line = document.trim()
        require(!line.contains('\n') && !line.contains('\r')) {
            "Choose a file containing exactly one OpenSSH public-key line."
        }
        val fields = line.split(Regex("\\s+"))
        require(fields.size >= 2 && fields[0] == SSH_TYPE) {
            "Choose an OpenSSH ssh-ed25519 public-key file."
        }
        val blob = try {
            Base64.getDecoder().decode(fields[1])
        } catch (error: IllegalArgumentException) {
            throw IllegalArgumentException("The OpenSSH public key is not valid Base64.", error)
        }
        val buffer = ByteBuffer.wrap(blob)
        val type = readSshString(buffer)
        require(type.contentEquals(SSH_TYPE.toByteArray(Charsets.US_ASCII))) {
            "The selected public key is not Ed25519."
        }
        val raw = readSshString(buffer)
        require(raw.size == PUBLIC_BYTES && !buffer.hasRemaining()) {
            "The OpenSSH Ed25519 public-key blob is malformed."
        }
        return ParsedPublicKey(raw, encodePublicKey(raw))
    }

    fun encodePublicKey(rawPublic: ByteArray): String {
        require(rawPublic.size == PUBLIC_BYTES) { "An Ed25519 public key must contain 32 bytes." }
        val type = SSH_TYPE.toByteArray(Charsets.US_ASCII)
        val blob = ByteBuffer.allocate(4 + type.size + 4 + rawPublic.size)
            .putInt(type.size)
            .put(type)
            .putInt(rawPublic.size)
            .put(rawPublic)
            .array()
        return "$SSH_TYPE ${Base64.getEncoder().encodeToString(blob)}"
    }

    fun x509EncodedPublicKey(rawPublic: ByteArray): ByteArray {
        require(rawPublic.size == PUBLIC_BYTES) { "An Ed25519 public key must contain 32 bytes." }
        return X509_PREFIX + rawPublic
    }


    private fun readSshString(buffer: ByteBuffer): ByteArray {
        require(buffer.remaining() >= 4) { "Malformed OpenSSH public-key blob." }
        val size = buffer.int
        require(size >= 0 && size <= buffer.remaining()) { "Malformed OpenSSH public-key field length." }
        return ByteArray(size).also(buffer::get)
    }
}
