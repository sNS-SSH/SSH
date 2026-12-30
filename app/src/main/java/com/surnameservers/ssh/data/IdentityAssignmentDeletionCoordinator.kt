package com.surnameservers.ssh.data

/**
 * Coordinates the two stores without pretending they share a transaction.
 *
 * The Connections journal is committed first. If the Vault operation fails, surviving identities
 * are restored immediately when possible; otherwise the journal remains for unlock-time recovery.
 */
internal object IdentityAssignmentDeletionCoordinator {
    fun <T> execute(
        repository: ConnectionsRepository,
        identityIds: Collection<String>,
        profileId: String = ConnectionsDatabase.DEFAULT_PROFILE_ID,
        existingIdentityIds: () -> Set<String>,
        deleteFromVault: () -> T,
    ): T {
        val affectedIds = identityIds.distinct()
        repository.beginIdentityAssignmentDeletion(affectedIds, profileId)
        val result = try {
            deleteFromVault()
        } catch (failure: Exception) {
            runCatching {
                repository.recoverPendingIdentityAssignmentDeletions(existingIdentityIds(), profileId)
            }.onFailure { failure.addSuppressed(it) }
            throw failure
        }

        // The Vault commit is authoritative. If journal cleanup fails after that commit, do not
        // report the deletion as failed: the durable journal is safe to replay on the next unlock.
        runCatching { repository.finishIdentityAssignmentDeletion(affectedIds, profileId) }
        return result
    }
}
