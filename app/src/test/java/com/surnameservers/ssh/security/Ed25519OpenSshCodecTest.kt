package com.surnameservers.ssh.security

import java.nio.ByteBuffer
import java.util.Base64
import java.security.KeyPairGenerator
import java.security.Signature
import org.bouncycastle.jce.provider.BouncyCastleProvider
import org.junit.jupiter.api.Assertions.assertArrayEquals
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Test

class Ed25519OpenSshCodecTest {
    @Test
    fun bundledProviderCanGenerateAndVerifyEd25519Signatures() {
        val provider = BouncyCastleProvider()
        val pair = KeyPairGenerator.getInstance("Ed25519", provider).generateKeyPair()
        val payload = "SSH user authentication".toByteArray()
        val signature = Signature.getInstance("Ed25519", provider).run {
            initSign(pair.private)
            update(payload)
            sign()
        }
        val verified = Signature.getInstance("Ed25519", provider).run {
            initVerify(pair.public)
            update(payload)
            verify(signature)
        }
        org.junit.Assert.assertTrue(verified)
    }

    @Test
    fun parsesAndCanonicalizesSingleEd25519PublicKeyLine() {
        val raw = ByteArray(32) { it.toByte() }
        val encoded = Ed25519OpenSshCodec.encodePublicKey(raw) + " workstation"
        val parsed = Ed25519OpenSshCodec.parsePublicKey(encoded)

        assertArrayEquals(raw, parsed.rawPublic)
        assertEquals(Ed25519OpenSshCodec.encodePublicKey(raw), parsed.openSshLine)
        assertEquals(32, Ed25519OpenSshCodec.x509EncodedPublicKey(raw).takeLast(32).size)
    }

    @Test
    fun rejectsSecondLineEvenWhenFirstLineIsValid() {
        val valid = Ed25519OpenSshCodec.encodePublicKey(ByteArray(32))
        assertThrows(IllegalArgumentException::class.java) {
            Ed25519OpenSshCodec.parsePublicKey("$valid\nssh-ed25519 AAAA second")
        }
    }

    @Test
    fun rejectsMalformedBase64PublicKey() {
        assertThrows(IllegalArgumentException::class.java) {
            Ed25519OpenSshCodec.parsePublicKey("ssh-ed25519 !!!")
        }
    }

    @Test
    fun rejectsOversizedSshStringLength() {
        val type = "ssh-ed25519".toByteArray(Charsets.US_ASCII)
        val malformed = ByteBuffer.allocate(4 + type.size + 4)
            .putInt(type.size).put(type).putInt(Int.MAX_VALUE).array()
        val document = "ssh-ed25519 " + Base64.getEncoder().encodeToString(malformed)
        assertThrows(IllegalArgumentException::class.java) {
            Ed25519OpenSshCodec.parsePublicKey(document)
        }
    }

    @Test
    fun decodesUnencryptedPkcs8Pem() {
        val der = byteArrayOf(1, 2, 3, 4, 5)
        val pem = "-----BEGIN PRIVATE KEY-----\n" +
            Base64.getEncoder().encodeToString(der) +
            "\n-----END PRIVATE KEY-----\n"
        assertArrayEquals(der, Ed25519OpenSshCodec.decodePkcs8(pem.toByteArray(Charsets.US_ASCII)))
    }

    @Test
    fun rejectsWrongPemMarker() {
        val pem = "-----BEGIN OPENSSH PRIVATE KEY-----\nAAAA\n-----END OPENSSH PRIVATE KEY-----"
        assertThrows(IllegalArgumentException::class.java) {
            Ed25519OpenSshCodec.decodePkcs8(pem.toByteArray(Charsets.US_ASCII))
        }
    }

    @Test
    fun rejectsMalformedPemBase64() {
        val pem = "-----BEGIN PRIVATE KEY-----\n%%%\n-----END PRIVATE KEY-----"
        assertThrows(IllegalArgumentException::class.java) {
            Ed25519OpenSshCodec.decodePkcs8(pem.toByteArray(Charsets.US_ASCII))
        }
    }
}
