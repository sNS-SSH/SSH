package com.surnameservers.ssh.domain

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

class HostKeyTrustPolicyTest {
    private val verified = HostKeyRecord(
        hostIdentity = "server.example:22",
        algorithm = "ssh-ed25519",
        fingerprintSha256 = "SHA256:known",
        origin = HostKeyRecordOrigin.VERIFIED_ON_DEVICE,
    )

    @Test
    fun unknownHostRequiresExplicitApproval() {
        assertEquals(
            HostKeyTrustDecision.RequiresUserApproval(ApprovalReason.UNKNOWN_HOST),
            HostKeyTrustPolicy.evaluate(null, "server.example:22", "ssh-ed25519", "SHA256:new"),
        )
    }

    @Test
    fun matchingVerifiedKeyIsTrusted() {
        assertEquals(
            HostKeyTrustDecision.Trusted,
            HostKeyTrustPolicy.evaluate(verified, "server.example:22", "ssh-ed25519", "SHA256:known"),
        )
    }

    @Test
    fun changedVerifiedKeyIsRejected() {
        assertEquals(
            HostKeyTrustDecision.RejectChangedKey,
            HostKeyTrustPolicy.evaluate(verified, "server.example:22", "ssh-ed25519", "SHA256:changed"),
        )
    }

    @Test
    fun importedFingerprintStillRequiresApproval() {
        val imported = verified.copy(origin = HostKeyRecordOrigin.IMPORTED_UNVERIFIED)
        assertEquals(
            HostKeyTrustDecision.RequiresUserApproval(ApprovalReason.IMPORTED_FINGERPRINT),
            HostKeyTrustPolicy.evaluate(imported, "server.example:22", "ssh-ed25519", "SHA256:known"),
        )
    }
}
