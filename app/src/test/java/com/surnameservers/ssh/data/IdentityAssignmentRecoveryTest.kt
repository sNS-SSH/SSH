package com.surnameservers.ssh.data

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

class IdentityAssignmentRecoveryTest {
    @Test
    fun restoresOnlyAssignmentsWhoseIdentitiesSurvivedDeletion() {
        val snapshots = mapOf(
            "identity-kept" to listOf("host-a", "host-b"),
            "identity-deleted" to listOf("host-c"),
            "identity-empty" to emptyList(),
        )
        val restored = linkedMapOf<String, List<String>>()

        restoreAssignmentsForExistingIdentities(
            assignmentSnapshots = snapshots,
            existingIdentityIds = setOf("identity-kept", "identity-empty"),
        ) { identityId, hostIds ->
            restored[identityId] = hostIds
        }

        assertEquals(mapOf("identity-kept" to listOf("host-a", "host-b")), restored)
    }
}
