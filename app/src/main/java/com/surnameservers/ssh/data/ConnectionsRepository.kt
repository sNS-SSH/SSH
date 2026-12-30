package com.surnameservers.ssh.data

import android.content.ContentValues
import android.database.sqlite.SQLiteDatabase
import com.surnameservers.ssh.domain.*
import java.util.UUID

enum class GroupDeletionDisposition { DETACH_HOSTS_AND_REPARENT_CHILD_GROUPS, MOVE_HOSTS_TO_PARENT, DELETE_ONLY_IF_EMPTY }
enum class ChildGroupDisposition { REPARENT_TO_PARENT, MOVE_TO_ROOT }
class GroupNotEmptyException : IllegalStateException("The group still contains hosts or child groups.")
class InvalidGroupMoveException : IllegalArgumentException("The requested move would create an invalid group hierarchy.")
class GroupParentChangedException : IllegalStateException("The group parent changed. Refresh the group and confirm the removal again.")
class GroupChildrenChangedException : IllegalStateException("The child groups changed. Refresh and choose their disposition again.")

/**
 * Serializes host identity assignment with identity deletion in this process. Both operations
 * validate and commit while holding this same lock, preventing stale references from racing in.
 */
object HostIdentityAssignmentLock {
    val monitor = Any()
}

class ConnectionsRepository(private val helper: ConnectionsDatabase) {
    fun listHosts(profileId: String = ConnectionsDatabase.DEFAULT_PROFILE_ID): List<SavedHost> =
        helper.readableDatabase.rawQuery(
            "SELECT id,profile_id,name,address,username,port,environment,identity_id,created_at,updated_at,engine_id,legacy_kex_enabled FROM hosts WHERE profile_id=? ORDER BY name COLLATE NOCASE",
            arrayOf(profileId),
        ).use { c -> buildList { while (c.moveToNext()) add(SavedHost(
            c.getString(0),c.getString(1),c.getString(2),c.getString(3),c.getString(4),c.getInt(5),
            HostEnvironment.valueOf(c.getString(6)),c.getString(7),c.getLong(8),c.getLong(9),c.getString(10),c.getInt(11) != 0)) } }

    fun listGroups(profileId: String = ConnectionsDatabase.DEFAULT_PROFILE_ID): List<HostGroup> =
        queryGroups(helper.readableDatabase, profileId)

    fun listMemberships(profileId: String = ConnectionsDatabase.DEFAULT_PROFILE_ID): List<HostGroupMembership> =
        queryMemberships(helper.readableDatabase, profileId)

    /** True when a saved host in this profile still references the given vault identity. */
    fun isIdentityAssigned(
        identityId: String,
        profileId: String = ConnectionsDatabase.DEFAULT_PROFILE_ID,
    ): Boolean = helper.readableDatabase.rawQuery(
        "SELECT 1 FROM hosts WHERE profile_id=? AND identity_id=? LIMIT 1",
        arrayOf(profileId, identityId),
    ).use { it.moveToFirst() }

    /** Clears every saved-host reference to an identity without deleting the host itself. */
    fun clearIdentityAssignments(
        identityId: String,
        profileId: String = ConnectionsDatabase.DEFAULT_PROFILE_ID,
    ): Int {
        val db = helper.writableDatabase
        db.beginTransaction()
        try {
            val changed = db.update(
                "hosts",
                ContentValues().apply {
                    putNull("identity_id")
                    put("updated_at", System.currentTimeMillis())
                },
                "profile_id=? AND identity_id=?",
                arrayOf(profileId, identityId),
            )
            db.setTransactionSuccessful()
            return changed
        } finally {
            db.endTransaction()
        }
    }

    /**
     * Atomically journals every current host assignment and clears those references.
     * The journal survives process death until the corresponding Vault deletion commits.
     */
    fun beginIdentityAssignmentDeletion(
        identityIds: Collection<String>,
        profileId: String = ConnectionsDatabase.DEFAULT_PROFILE_ID,
    ): Map<String, List<String>> {
        val db = helper.writableDatabase
        db.beginTransaction()
        try {
            val snapshots = linkedMapOf<String, List<String>>()
            identityIds.distinct().forEach { identityId ->
                val hostIds = db.rawQuery(
                    "SELECT id FROM hosts WHERE profile_id=? AND identity_id=? ORDER BY id",
                    arrayOf(profileId, identityId),
                ).use { cursor -> buildList { while (cursor.moveToNext()) add(cursor.getString(0)) } }
                snapshots[identityId] = hostIds
                val now = System.currentTimeMillis()
                hostIds.forEach { hostId ->
                    db.insertOrThrow(
                        "identity_assignment_deletion_journal",
                        null,
                        ContentValues().apply {
                            put("profile_id", profileId)
                            put("identity_id", identityId)
                            put("host_id", hostId)
                            put("created_at", now)
                        },
                    )
                    db.insertWithOnConflict(
                        "identity_assignment_deletion_journal_write_guard",
                        null,
                        ContentValues().apply {
                            put("profile_id", profileId)
                            put("host_id", hostId)
                        },
                        SQLiteDatabase.CONFLICT_REPLACE,
                    )
                }
                db.update(
                    "hosts",
                    ContentValues().apply {
                        putNull("identity_id")
                        put("updated_at", now)
                    },
                    "profile_id=? AND identity_id=?",
                    arrayOf(profileId, identityId),
                )
                hostIds.forEach { hostId ->
                    db.delete(
                        "identity_assignment_deletion_journal_write_guard",
                        "profile_id=? AND host_id=?",
                        arrayOf(profileId, hostId),
                    )
                }
            }
            db.setTransactionSuccessful()
            return snapshots
        } finally {
            db.endTransaction()
        }
    }

    /** Removes completed deletion journal entries after the Vault commit succeeds. */
    fun finishIdentityAssignmentDeletion(
        identityIds: Collection<String>,
        profileId: String = ConnectionsDatabase.DEFAULT_PROFILE_ID,
    ) {
        val db = helper.writableDatabase
        db.beginTransaction()
        try {
            identityIds.distinct().forEach { identityId ->
                db.delete(
                    "identity_assignment_deletion_journal",
                    "profile_id=? AND identity_id=?",
                    arrayOf(profileId, identityId),
                )
            }
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    /**
     * Recovers an interrupted deletion. If the identity still exists in Vault, restore only
     * hosts that remain unassigned. If it no longer exists, retain the cleared state. In both
     * cases remove the journal entry so recovery is idempotent.
     */
    fun recoverPendingIdentityAssignmentDeletions(
        existingIdentityIds: Set<String>,
        profileId: String = ConnectionsDatabase.DEFAULT_PROFILE_ID,
    ) {
        val db = helper.writableDatabase
        db.beginTransaction()
        try {
            val pendingIds = db.rawQuery(
                "SELECT DISTINCT identity_id FROM identity_assignment_deletion_journal WHERE profile_id=?",
                arrayOf(profileId),
            ).use { cursor -> buildList { while (cursor.moveToNext()) add(cursor.getString(0)) } }
            pendingIds.forEach { identityId ->
                if (identityId in existingIdentityIds) {
                    val hostIds = db.rawQuery(
                        "SELECT host_id FROM identity_assignment_deletion_journal WHERE profile_id=? AND identity_id=?",
                        arrayOf(profileId, identityId),
                    ).use { cursor -> buildList { while (cursor.moveToNext()) add(cursor.getString(0)) } }
                    restoreAssignmentsForExistingIdentities(
                        mapOf(identityId to hostIds),
                        existingIdentityIds,
                    ) { restoreIdentityId, restoreHostIds ->
                        restoreHostIds.distinct().chunked(900).forEach { chunk ->
                            val placeholders = chunk.joinToString(",") { "?" }
                            db.update(
                                "hosts",
                                ContentValues().apply {
                                    put("identity_id", restoreIdentityId)
                                    put("updated_at", System.currentTimeMillis())
                                },
                                "profile_id=? AND id IN ($placeholders) AND identity_id IS NULL",
                                arrayOf(profileId, *chunk.toTypedArray()),
                            )
                        }
                    }
                }
                db.delete(
                    "identity_assignment_deletion_journal",
                    "profile_id=? AND identity_id=?",
                    arrayOf(profileId, identityId),
                )
            }
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    /** Reads hierarchy and memberships from one SQLite snapshot. */
    fun readGroupsSnapshot(
        profileId: String = ConnectionsDatabase.DEFAULT_PROFILE_ID,
    ): Pair<List<HostGroup>, List<HostGroupMembership>> {
        val db = helper.readableDatabase
        db.beginTransaction()
        try {
            val snapshot = queryGroups(db, profileId) to queryMemberships(db, profileId)
            db.setTransactionSuccessful()
            return snapshot
        } finally {
            db.endTransaction()
        }
    }

    fun saveHost(
        name: String,
        address: String,
        username: String,
        port: String,
        environment: HostEnvironment,
        identityId: String? = null,
        engineId: String = "CBSSH",
        allowClassicalKex: Boolean = false,
        hostId: String? = null,
        profileId: String = ConnectionsDatabase.DEFAULT_PROFILE_ID,
        identityAssignmentExplicitlyChanged: Boolean = false,
        identityExists: (String) -> Boolean = { false },
    ): Result<SavedHost> {
        if (engineId !in setOf("CBSSH", "SSHJ", "MWIEDE_JSCH")) {
            return Result.failure(IllegalArgumentException("Choose one of the supported SSH engines."))
        }
        if (engineId == "MWIEDE_JSCH" && !allowClassicalKex) {
            return Result.failure(IllegalArgumentException("JSch requires explicit per-host approval to allow classical key exchange."))
        }
        val validation = ConnectionValidator.validate(name,address,username,port)
        if (validation !is HostValidationResult.Valid) {
            return Result.failure(IllegalArgumentException((validation as HostValidationResult.Invalid).reason))
        }
        return runCatching {
            synchronized(HostIdentityAssignmentLock.monitor) {
                val db = helper.writableDatabase
                db.beginTransaction()
                try {
                    val existing = hostId?.let { findHost(db, profileId, it) }
                    if (hostId != null && existing == null) {
                        error("Host no longer exists. Refresh the connection before editing.")
                    }
                    // A draft may have been opened while deletion recovery temporarily left the
                    // host unassigned. If its selector was untouched, retain the assignment now
                    // stored in SQLite rather than writing the draft's stale null value.
                    val effectiveIdentityId = if (
                        existing != null && !identityAssignmentExplicitlyChanged
                    ) existing.identityId else identityId
                    if (effectiveIdentityId != null) {
                        check(identityExists(effectiveIdentityId)) {
                            "The selected Vault identity no longer exists. Clear it or choose another identity before saving."
                        }
                    }
                    // Only an explicit identity action supersedes a pending recovery snapshot.
                    if (existing != null &&
                        (existing.identityId != effectiveIdentityId || identityAssignmentExplicitlyChanged)
                    ) {
                        db.delete(
                            "identity_assignment_deletion_journal",
                            "profile_id=? AND host_id=?",
                            arrayOf(profileId, existing.id),
                        )
                    }
                    val now = System.currentTimeMillis()
                    val host = SavedHost(
                        existing?.id ?: UUID.randomUUID().toString(), profileId, name.trim(), address.trim(),
                        username.trim(), port.toInt(), environment, effectiveIdentityId, existing?.createdAtEpochMs ?: now, now, engineId, allowClassicalKex,
                    )
                    val values = hostValues(host)
                    if (existing == null) {
                        db.insertOrThrow("hosts", null, values)
                    } else {
                        // The UPDATE trigger invalidates snapshots for unguarded legacy-v3 writes.
                        // Guard a current-app edit whose identity selector was untouched so an
                        // unrelated edit does not discard a recoverable assignment.
                        val preserveRecovery = existing.identityId == effectiveIdentityId &&
                            !identityAssignmentExplicitlyChanged
                        if (preserveRecovery) {
                            db.insertWithOnConflict(
                                "identity_assignment_deletion_journal_write_guard",
                                null,
                                ContentValues().apply {
                                    put("profile_id", profileId)
                                    put("host_id", existing.id)
                                },
                                SQLiteDatabase.CONFLICT_REPLACE,
                            )
                        }
                        try {
                            check(db.update("hosts", values, "id=? AND profile_id=?", arrayOf(host.id, profileId)) == 1) {
                                "Host no longer exists."
                            }
                        } finally {
                            if (preserveRecovery) {
                                db.delete(
                                    "identity_assignment_deletion_journal_write_guard",
                                    "profile_id=? AND host_id=?",
                                    arrayOf(profileId, existing.id),
                                )
                            }
                        }
                    }
                    db.setTransactionSuccessful()
                    host
                } finally {
                    db.endTransaction()
                }
            }
        }
    }

    fun createGroup(name:String,parentGroupId:String?=null,
                    profileId:String=ConnectionsDatabase.DEFAULT_PROFILE_ID):Result<HostGroup> {
        val clean=name.trim()
        if(clean.isEmpty() || clean.length>80 || clean.any(Char::isISOControl))
            return Result.failure(IllegalArgumentException("Group name must be 1–80 printable characters."))
        return runCatching {
            val db = helper.writableDatabase
            if (parentGroupId != null && listGroups(profileId).none { it.id == parentGroupId }) {
                throw IllegalArgumentException("Parent group does not exist in this profile.")
            }
            val group = HostGroup(UUID.randomUUID().toString(), profileId, clean, parentGroupId)
            db.insertOrThrow("host_groups", null, ContentValues().apply {
                put("id", group.id); put("profile_id", profileId); put("name", clean)
                if (parentGroupId == null) putNull("parent_group_id") else put("parent_group_id", parentGroupId)
            })
            group
        }
    }

    fun moveGroup(groupId:String,newParentGroupId:String?,profileId:String=ConnectionsDatabase.DEFAULT_PROFILE_ID):Result<Unit> =
        runCatching {
            val db = helper.writableDatabase
            db.beginTransaction()
            try {
                val groups = queryGroups(db, profileId)
                if (groups.none { it.id == groupId } || !GroupTreePolicy.canMove(groupId, newParentGroupId, groups)) {
                    throw InvalidGroupMoveException()
                }
                val values = ContentValues().apply {
                    if (newParentGroupId == null) putNull("parent_group_id") else put("parent_group_id", newParentGroupId)
                }
                check(db.update("host_groups", values, "id=? AND profile_id=?", arrayOf(groupId, profileId)) == 1) {
                    "Group no longer exists."
                }
                db.setTransactionSuccessful()
            } finally {
                db.endTransaction()
            }
        }

    fun addHostToGroup(hostId:String,groupId:String,profileId:String=ConnectionsDatabase.DEFAULT_PROFILE_ID):Result<Unit> =
        runCatching {
            helper.writableDatabase.insertWithOnConflict("host_group_memberships",null,ContentValues().apply {
                put("profile_id",profileId);put("group_id",groupId);put("host_id",hostId)
            },SQLiteDatabase.CONFLICT_IGNORE)
            Unit
        }

    fun removeHostFromGroup(hostId:String,groupId:String,profileId:String=ConnectionsDatabase.DEFAULT_PROFILE_ID) {
        helper.writableDatabase.delete("host_group_memberships","profile_id=? AND group_id=? AND host_id=?",
            arrayOf(profileId,groupId,hostId))
    }

    /** Copies host settings and group membership, but never carries the identity or trust state over. */
    fun duplicateHost(hostId: String, profileId: String = ConnectionsDatabase.DEFAULT_PROFILE_ID): Result<SavedHost> =
        runCatching {
            val original = findHost(helper.readableDatabase, profileId, hostId)
                ?: throw IllegalArgumentException("Host does not exist.")
            val now = System.currentTimeMillis()
            val duplicateName = ConnectionValidator.duplicateName(original.name)
            val validation = ConnectionValidator.validate(
                duplicateName,
                original.address,
                original.username,
                original.port.toString(),
            )
            if (validation !is HostValidationResult.Valid) {
                throw IllegalStateException("The saved host cannot be duplicated because its configuration is no longer valid.")
            }
            val duplicate = original.copy(
                id = UUID.randomUUID().toString(),
                name = duplicateName,
                identityId = null,
                createdAtEpochMs = now,
                updatedAtEpochMs = now,
            )
            val db = helper.writableDatabase
            db.beginTransaction()
            try {
                db.insertOrThrow("hosts", null, hostValues(duplicate))
                db.rawQuery(
                    "SELECT group_id FROM host_group_memberships WHERE profile_id=? AND host_id=?",
                    arrayOf(profileId, hostId),
                ).use { cursor ->
                    while (cursor.moveToNext()) {
                        db.insertOrThrow("host_group_memberships", null, ContentValues().apply {
                            put("profile_id", profileId)
                            put("group_id", cursor.getString(0))
                            put("host_id", duplicate.id)
                        })
                    }
                }
                db.setTransactionSuccessful()
            } finally {
                db.endTransaction()
            }
            duplicate
        }

    /** Requires an explicit disposition; deleting a group never deletes its host records. */
    fun deleteGroup(
        groupId: String,
        disposition: GroupDeletionDisposition,
        expectedParentGroupId: String?,
        profileId: String = ConnectionsDatabase.DEFAULT_PROFILE_ID,
        childGroupDisposition: ChildGroupDisposition,
        expectedChildGroupIds: Set<String>,
    ): Result<Unit> {
        return runCatching {
            val db = helper.writableDatabase
            db.beginTransaction()
            try {
                val group = queryGroups(db, profileId).firstOrNull { it.id == groupId } ?: error("Group does not exist.")
                if (group.parentGroupId != expectedParentGroupId) throw GroupParentChangedException()
                val hasHosts=db.rawQuery("SELECT 1 FROM host_group_memberships WHERE profile_id=? AND group_id=? LIMIT 1",
                    arrayOf(profileId,groupId)).use { it.moveToFirst() }
                val currentChildGroupIds = queryGroups(db, profileId)
                    .filter { it.parentGroupId == groupId }
                    .map { it.id }
                    .toSet()
                if (currentChildGroupIds != expectedChildGroupIds) throw GroupChildrenChangedException()
                val hasChildren = currentChildGroupIds.isNotEmpty()
                val childDestination = when (childGroupDisposition) {
                    ChildGroupDisposition.REPARENT_TO_PARENT -> group.parentGroupId
                    ChildGroupDisposition.MOVE_TO_ROOT -> null
                }
                when(disposition) {
                    GroupDeletionDisposition.DELETE_ONLY_IF_EMPTY ->
                        if(hasHosts || hasChildren) throw GroupNotEmptyException()
                    GroupDeletionDisposition.DETACH_HOSTS_AND_REPARENT_CHILD_GROUPS -> {
                        db.delete("host_group_memberships","profile_id=? AND group_id=?",arrayOf(profileId,groupId))
                        reparentChildren(db, groupId, childDestination, profileId)
                    }
                    GroupDeletionDisposition.MOVE_HOSTS_TO_PARENT -> {
                        if(group.parentGroupId!=null) db.execSQL(
                            "INSERT OR IGNORE INTO host_group_memberships(profile_id,group_id,host_id) SELECT profile_id,?,host_id FROM host_group_memberships WHERE profile_id=? AND group_id=?",
                            arrayOf(group.parentGroupId,profileId,groupId))
                        db.delete("host_group_memberships","profile_id=? AND group_id=?",arrayOf(profileId,groupId))
                        reparentChildren(db, groupId, childDestination, profileId)
                    }
                }
                check(db.delete("host_groups","profile_id=? AND id=?",arrayOf(profileId,groupId))==1)
                db.setTransactionSuccessful()
            } finally { db.endTransaction() }
        }
    }

    fun deleteHost(hostId:String,profileId:String=ConnectionsDatabase.DEFAULT_PROFILE_ID) {
        helper.writableDatabase.delete("hosts","profile_id=? AND id=?",arrayOf(profileId,hostId))
    }

    private fun queryGroups(db: SQLiteDatabase, profileId: String): List<HostGroup> =
        db.rawQuery(
            "SELECT id,profile_id,name,parent_group_id FROM host_groups WHERE profile_id=? ORDER BY name COLLATE NOCASE",
            arrayOf(profileId),
        ).use { c ->
            buildList {
                while (c.moveToNext()) add(HostGroup(c.getString(0), c.getString(1), c.getString(2), c.getString(3)))
            }
        }

    private fun queryMemberships(db: SQLiteDatabase, profileId: String): List<HostGroupMembership> =
        db.rawQuery(
            "SELECT profile_id,group_id,host_id FROM host_group_memberships WHERE profile_id=?",
            arrayOf(profileId),
        ).use { c ->
            buildList {
                while (c.moveToNext()) add(HostGroupMembership(c.getString(0), c.getString(1), c.getString(2)))
            }
        }

    private fun reparentChildren(db:SQLiteDatabase,id:String,parent:String?,profile:String) {
        val values=ContentValues().apply { if(parent==null) putNull("parent_group_id") else put("parent_group_id",parent) }
        db.update("host_groups",values,"profile_id=? AND parent_group_id=?",arrayOf(profile,id))
    }

    private fun hostValues(h:SavedHost)=ContentValues().apply {
        put("id",h.id);put("profile_id",h.profileId);put("name",h.name);put("address",h.address)
        put("username",h.username);put("port",h.port);put("environment",h.environment.name);put("engine_id",h.engineId);put("legacy_kex_enabled",if(h.allowClassicalKex) 1 else 0)
        if(h.identityId==null) putNull("identity_id") else put("identity_id",h.identityId)
        put("created_at",h.createdAtEpochMs);put("updated_at",h.updatedAtEpochMs)
    }

    private fun findHost(db:SQLiteDatabase,profile:String,id:String):SavedHost? =
        db.rawQuery("SELECT id,profile_id,name,address,username,port,environment,identity_id,created_at,updated_at,engine_id,legacy_kex_enabled FROM hosts WHERE profile_id=? AND id=?",
            arrayOf(profile,id)).use { c ->
            if(!c.moveToFirst()) null else SavedHost(c.getString(0),c.getString(1),c.getString(2),c.getString(3),
                c.getString(4),c.getInt(5),HostEnvironment.valueOf(c.getString(6)),c.getString(7),c.getLong(8),c.getLong(9),c.getString(10),c.getInt(11) != 0)
        }
}
