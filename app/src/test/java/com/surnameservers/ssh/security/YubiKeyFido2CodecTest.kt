package com.surnameservers.ssh.security

import com.yubico.yubikit.fido.Cbor
import java.io.ByteArrayInputStream
import java.io.DataInputStream
import java.io.ByteArrayOutputStream
import java.io.DataOutputStream
import java.math.BigInteger
import java.nio.ByteBuffer
import java.nio.charset.StandardCharsets
import java.security.MessageDigest
import org.bouncycastle.asn1.ASN1EncodableVector
import org.bouncycastle.asn1.ASN1Integer
import org.bouncycastle.asn1.DERSequence
import org.junit.jupiter.api.Assertions.assertArrayEquals
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class YubiKeyFido2CodecTest {
    @Test
    fun credentialReferenceRoundTrips() {
        val reference = Fido2CredentialReference(
            algorithmId = -7,
            credentialId = byteArrayOf(1, 2, 3, 4, 5),
            publicKeyBlob = p256PublicKeyBlob(),
            requiresUserVerification = true,
        )

        val encoded = Fido2CredentialReferenceCodec.encode(reference)
        val decoded = Fido2CredentialReferenceCodec.decode(encoded.toCharArray())

        assertEquals(-7, decoded.algorithmId)
        assertArrayEquals(reference.credentialId, decoded.credentialId)
        assertArrayEquals(reference.publicKeyBlob, decoded.publicKeyBlob)
        assertEquals("ssh:", decoded.application)
        assertTrue(decoded.requiresUserVerification)
        assertTrue(decoded.authorizedKeysLine("work").startsWith("sk-ecdsa-sha2-nistp256@openssh.com "))
        assertFalse(encoded.contains("="))
    }

    @Test
    fun credentialCreationParserBuildsOpenSshP256PublicKeyBlob() {
        val credentialId = byteArrayOf(10, 20, 30, 40)
        val x = ByteArray(32) { (it + 1).toByte() }
        val y = ByteArray(32) { (it + 33).toByte() }
        val cose = mapOf<Any, Any>(
            1 to 2,
            3 to -7,
            -1 to 1,
            -2 to x,
            -3 to y,
        )

        val parsed = OpenSshSecurityKeyCodec.parseAttestedCredentialData(
            attestedData(credentialId, Cbor.encode(cose)),
        )

        assertEquals(-7, parsed.algorithmId)
        assertArrayEquals(credentialId, parsed.credentialId)
        assertTrue(parsed.authorizedKeysLine().startsWith("sk-ecdsa-sha2-nistp256@openssh.com "))
    }

    @Test
    fun credentialCreationParserBuildsOpenSshEd25519PublicKeyBlob() {
        val credentialId = byteArrayOf(4, 3, 2, 1)
        val publicKey = ByteArray(32) { (it * 3).toByte() }
        val cose = mapOf<Any, Any>(
            1 to 1,
            3 to -8,
            -1 to 6,
            -2 to publicKey,
        )

        val parsed = OpenSshSecurityKeyCodec.parseAttestedCredentialData(
            attestedData(credentialId, Cbor.encode(cose)),
        )

        assertEquals(-8, parsed.algorithmId)
        assertArrayEquals(credentialId, parsed.credentialId)
        assertTrue(parsed.authorizedKeysLine().startsWith("sk-ssh-ed25519@openssh.com "))
    }

    @Test
    fun credentialCreationRequiresVerifiedCredProtectOutput() {
        val credentialId = byteArrayOf(7, 8, 9)
        val x = ByteArray(32) { (it + 1).toByte() }
        val y = ByteArray(32) { (it + 33).toByte() }
        val cose = mapOf<Any, Any>(1 to 2, 3 to -7, -1 to 1, -2 to x, -3 to y)
        val extensionOutput = Cbor.encode(mapOf("credProtect" to 3))

        val parsed = OpenSshSecurityKeyCodec.parseAttestedCredentialData(
            attestedData(credentialId, Cbor.encode(cose), flags = 0xC5, extensions = extensionOutput),
            requireUserVerification = true,
        )

        assertTrue(parsed.requiresUserVerification)
    }

    @Test
    fun credentialCreationRejectsMissingCredProtectOutput() {
        assertThrows(IllegalArgumentException::class.java) {
            val x = ByteArray(32) { (it + 1).toByte() }
            val y = ByteArray(32) { (it + 33).toByte() }
            val cose = mapOf<Any, Any>(1 to 2, 3 to -7, -1 to 1, -2 to x, -3 to y)
            OpenSshSecurityKeyCodec.parseAttestedCredentialData(
                attestedData(byteArrayOf(1, 2), Cbor.encode(cose), flags = 0x45),
                requireUserVerification = true,
            )
        }
    }

    @Test
    fun publicKeyBlobRejectsUnexpectedApplicationIdentifier() {
        assertThrows(IllegalArgumentException::class.java) {
            OpenSshSecurityKeyCodec.validatePublicKeyBlob(
                p256PublicKeyBlob("https://example.com"),
                -7,
            )
        }
    }

    @Test
    fun signatureParserPreservesFlagsCounterAndOpenSshWireFormat() {
        val authenticatorData = assertionData(flags = 0x05, counter = 42)
        val derSignature = DERSequence(
            ASN1EncodableVector().apply {
                add(ASN1Integer(BigInteger.valueOf(123)))
                add(ASN1Integer(BigInteger.valueOf(456)))
            },
        ).encoded

        val result = OpenSshSecurityKeyCodec.signature(
            algorithmId = -7,
            authenticatorData = authenticatorData,
            authenticatorSignature = derSignature,
            expectedApplication = "ssh:",
            requireUserVerification = true,
        )

        assertEquals("sk-ecdsa-sha2-nistp256@openssh.com", result.algorithm)
        assertEquals(0x05, result.flags)
        assertEquals(42L, result.counter)

        val wire = DataInputStream(ByteArrayInputStream(result.toWireBlob()))
        assertEquals(result.algorithm, readSshString(wire))
        val inner = DataInputStream(ByteArrayInputStream(readSshBytes(wire)))
        assertArrayEquals(byteArrayOf(123), readSshBytes(inner))
        assertArrayEquals(byteArrayOf(1, (456).toByte()), readSshBytes(inner))
        assertEquals(0x05, wire.readUnsignedByte())
        assertEquals(42L, wire.readInt().toLong())
    }

    @Test
    fun signatureParserRejectsDifferentRpId() {
        assertThrows(IllegalArgumentException::class.java) {
            OpenSshSecurityKeyCodec.signature(
                algorithmId = -8,
                authenticatorData = assertionData(flags = 0x01, counter = 1, application = "https://example.com"),
                authenticatorSignature = ByteArray(64),
                expectedApplication = "ssh:",
                requireUserVerification = false,
            )
        }
    }

    @Test
    fun signatureParserRejectsMissingUserVerification() {
        assertThrows(IllegalArgumentException::class.java) {
            OpenSshSecurityKeyCodec.signature(
                algorithmId = -8,
                authenticatorData = assertionData(flags = 0x01, counter = 1),
                authenticatorSignature = ByteArray(64),
                expectedApplication = "ssh:",
                requireUserVerification = true,
            )
        }
    }

    private fun p256PublicKeyBlob(application: String = "ssh:"): ByteArray {
        val x = ByteArray(32) { (it + 1).toByte() }
        val y = ByteArray(32) { (it + 33).toByte() }
        val point = byteArrayOf(0x04) + x + y
        return ByteArrayOutputStream().use { bytes ->
            DataOutputStream(bytes).use { output ->
                writeSshString(output, "sk-ecdsa-sha2-nistp256@openssh.com".toByteArray(StandardCharsets.UTF_8))
                writeSshString(output, "nistp256".toByteArray(StandardCharsets.UTF_8))
                writeSshString(output, point)
                writeSshString(output, application.toByteArray(StandardCharsets.UTF_8))
            }
            bytes.toByteArray()
        }
    }

    private fun attestedData(
        credentialId: ByteArray,
        cosePublicKey: ByteArray,
        flags: Int = 0x41,
        extensions: ByteArray? = null,
    ): ByteArray {
        val rpIdHash = MessageDigest.getInstance("SHA-256").digest("ssh:".toByteArray(StandardCharsets.UTF_8))
        return ByteArrayOutputStream().use { bytes ->
            DataOutputStream(bytes).use { output ->
                output.write(rpIdHash)
                output.writeByte(flags)
                output.writeInt(0)
                output.write(ByteArray(16)) // AAGUID
                output.writeShort(credentialId.size)
                output.write(credentialId)
                output.write(cosePublicKey)
                extensions?.let(output::write)
            }
            bytes.toByteArray()
        }
    }

    private fun assertionData(flags: Int, counter: Int, application: String = "ssh:"): ByteArray {
        val rpIdHash = MessageDigest.getInstance("SHA-256").digest(application.toByteArray(StandardCharsets.UTF_8))
        return rpIdHash + byteArrayOf(flags.toByte()) + ByteBuffer.allocate(4).putInt(counter).array()
    }

    private fun writeSshString(output: DataOutputStream, bytes: ByteArray) {
        output.writeInt(bytes.size)
        output.write(bytes)
    }

    private fun readSshString(input: DataInputStream): String =
        String(readSshBytes(input), StandardCharsets.UTF_8)

    private fun readSshBytes(input: DataInputStream): ByteArray =
        ByteArray(input.readInt()).also(input::readFully)
}
