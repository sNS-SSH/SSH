package com.surnameservers.ssh.ssh

import com.hierynomus.sshj.userauth.fido.SecurityKeySignatureData
import java.io.ByteArrayOutputStream
import java.io.DataOutputStream
import java.math.BigInteger
import org.bouncycastle.asn1.ASN1Integer
import org.bouncycastle.asn1.ASN1Primitive
import org.bouncycastle.asn1.ASN1Sequence
import org.junit.jupiter.api.Assertions.assertArrayEquals
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Test

class SshjFido2SignatureAdapterTest {
    @Test
    fun decodesEd25519SignatureAndAuthenticatorMetadata() {
        val signature = ByteArray(64) { (it + 1).toByte() }
        val wire = sshSignatureBlob("sk-ssh-ed25519@openssh.com", signature, flags = 0x01, counter = 17)

        val decoded = decodeSshjSecurityKeySignature(wire, "sk-ssh-ed25519@openssh.com")

        assertEquals(0x01, decoded.flags.toInt() and 0xff)
        assertEquals(17L, decoded.counter)
        assertArrayEquals(signature, decoded.signature)
    }

    @Test
    fun convertsEcdsaSshMpintsBackToDerWithoutLosingUnsignedHighBitValues() {
        val r = byteArrayOf(0x00, 0x80.toByte())
        val s = byteArrayOf(0x7f)
        val inner = ByteArrayOutputStream().use { bytes ->
            DataOutputStream(bytes).use { output ->
                output.writeInt(r.size)
                output.write(r)
                output.writeInt(s.size)
                output.write(s)
            }
            bytes.toByteArray()
        }
        val wire = sshSignatureBlob("sk-ecdsa-sha2-nistp256@openssh.com", inner, flags = 0x05, counter = 0xffff_fffeL)

        val decoded = decodeSshjSecurityKeySignature(wire, "sk-ecdsa-sha2-nistp256@openssh.com")
        val sequence = ASN1Sequence.getInstance(ASN1Primitive.fromByteArray(decoded.signature))

        assertEquals(0x05, decoded.flags.toInt() and 0xff)
        assertEquals(0xffff_fffeL, decoded.counter)
        assertEquals(BigInteger("128"), ASN1Integer.getInstance(sequence.getObjectAt(0)).value)
        assertEquals(BigInteger("127"), ASN1Integer.getInstance(sequence.getObjectAt(1)).value)
    }

    @Test
    fun rejectsUnexpectedAlgorithmAndTrailingBytes() {
        val wire = sshSignatureBlob("sk-ssh-ed25519@openssh.com", ByteArray(64), flags = 0x01, counter = 1)
        assertThrows(IllegalArgumentException::class.java) {
            decodeSshjSecurityKeySignature(wire, "sk-ecdsa-sha2-nistp256@openssh.com")
        }
        assertThrows(IllegalArgumentException::class.java) {
            decodeSshjSecurityKeySignature(wire + byteArrayOf(0), "sk-ssh-ed25519@openssh.com")
        }
    }

    private fun sshSignatureBlob(
        algorithm: String,
        innerSignature: ByteArray,
        flags: Int,
        counter: Long,
    ): ByteArray = ByteArrayOutputStream().use { bytes ->
        DataOutputStream(bytes).use { output ->
            val algorithmBytes = algorithm.toByteArray(Charsets.UTF_8)
            output.writeInt(algorithmBytes.size)
            output.write(algorithmBytes)
            output.writeInt(innerSignature.size)
            output.write(innerSignature)
            output.writeByte(flags)
            output.writeInt(counter.toInt())
        }
        bytes.toByteArray()
    }
}
