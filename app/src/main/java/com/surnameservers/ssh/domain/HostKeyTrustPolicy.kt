package com.surnameservers.ssh.domain

enum class HostKeyRecordOrigin {
    VERIFIED_ON_DEVICE,
    IMPORTED_UNVERIFIED,
}

data class HostKeyRecord(
    val hostIdentity: String,
    val algorithm: String,
    val fingerprintSha256: String,
    val origin: HostKeyRecordOrigin,
)

sealed interface HostKeyTrustDecision {
    data object Trusted : HostKeyTrustDecision
    data class RequiresUserApproval(val reason: ApprovalReason) : HostKeyTrustDecision
    data object RejectChangedKey : HostKeyTrustDecision
}

enum class ApprovalReason {
    UNKNOWN_HOST,
    IMPORTED_FINGERPRINT,
    IMPORTED_FINGERPRINT_MISMATCH,
}

/**
 * Pure policy: this function never writes trust records or accepts keys.
 * The caller must display the fingerprint and obtain an explicit user decision.
 */
object HostKeyTrustPolicy {
    fun evaluate(
        existing: HostKeyRecord?,
        observedHostIdentity: String,
        observedAlgorithm: String,
        observedFingerprintSha256: String,
    ): HostKeyTrustDecision {
        if (existing == null || existing.hostIdentity != observedHostIdentity) {
            return HostKeyTrustDecision.RequiresUserApproval(ApprovalReason.UNKNOWN_HOST)
        }

        val sameKey = existing.algorithm == observedAlgorithm &&
            existing.fingerprintSha256 == observedFingerprintSha256

        return when {
            existing.origin == HostKeyRecordOrigin.VERIFIED_ON_DEVICE && sameKey ->
                HostKeyTrustDecision.Trusted

            existing.origin == HostKeyRecordOrigin.VERIFIED_ON_DEVICE ->
                HostKeyTrustDecision.RejectChangedKey

            sameKey ->
                HostKeyTrustDecision.RequiresUserApproval(ApprovalReason.IMPORTED_FINGERPRINT)

            else ->
                HostKeyTrustDecision.RequiresUserApproval(ApprovalReason.IMPORTED_FINGERPRINT_MISMATCH)
        }
    }
}
