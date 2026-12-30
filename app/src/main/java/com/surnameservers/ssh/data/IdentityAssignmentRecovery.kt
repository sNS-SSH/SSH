package com.surnameservers.ssh.data

/**
 * Restores only snapshots whose identities survived a failed Vault deletion.
 * The callback restores only hosts that remain unassigned.
 */
internal fun restoreAssignmentsForExistingIdentities(
    assignmentSnapshots: Map<String, List<String>>,
    existingIdentityIds: Set<String>,
    restore: (identityId: String, hostIds: List<String>) -> Unit,
) {
    assignmentSnapshots.forEach { (identityId, hostIds) ->
        if (identityId in existingIdentityIds && hostIds.isNotEmpty()) {
            restore(identityId, hostIds)
        }
    }
}
