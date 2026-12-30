package com.surnameservers.ssh.data

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteException
import com.surnameservers.ssh.domain.HostEnvironment
import com.surnameservers.ssh.ssh.SshPortForwardSpec
import com.surnameservers.ssh.ssh.SshPortForwardType
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class ConnectionsDatabaseRecoveryTest {
    private val context: Context
        get() = RuntimeEnvironment.getApplication()

    @After
    fun cleanDatabase() {
        context.deleteDatabase(DATABASE_NAME)
    }

    @Test
    fun migratesEveryPreviousSchemaVersionToVersionThreeWithoutLosingHostAssignments() {
        for (oldVersion in 1..3) {
            context.deleteDatabase(DATABASE_NAME)
            val legacy = context.openOrCreateDatabase(DATABASE_NAME, Context.MODE_PRIVATE, null)
            legacy.execSQL(
                """
                CREATE TABLE profiles (
                    id TEXT PRIMARY KEY NOT NULL,
                    display_name TEXT NOT NULL,
                    created_at INTEGER NOT NULL
                )
                """.trimIndent(),
            )
            legacy.execSQL(
                """
                CREATE TABLE hosts (
                    id TEXT PRIMARY KEY NOT NULL,
                    profile_id TEXT NOT NULL,
                    name TEXT NOT NULL,
                    address TEXT NOT NULL,
                    username TEXT NOT NULL,
                    port INTEGER NOT NULL,
                    environment TEXT NOT NULL,
                    identity_id TEXT,
                    ${if (oldVersion >= 2) "engine_id TEXT NOT NULL DEFAULT 'CBSSH'," else ""}
                    ${if (oldVersion >= 3) "legacy_kex_enabled INTEGER NOT NULL DEFAULT 0," else ""}
                    created_at INTEGER NOT NULL,
                    updated_at INTEGER NOT NULL,
                    FOREIGN KEY(profile_id) REFERENCES profiles(id) ON DELETE CASCADE,
                    UNIQUE(profile_id, id)
                )
                """.trimIndent(),
            )
            legacy.execSQL("INSERT INTO profiles(id, display_name, created_at) VALUES('default', 'Default', 1)")
            legacy.execSQL(
                """
                INSERT INTO hosts(
                    id, profile_id, name, address, username, port, environment, identity_id, created_at, updated_at
                ) VALUES('host-1', 'default', 'Host', '192.0.2.10', 'ubuntu', 22, 'PERSONAL', 'identity-a', 1, 1)
                """.trimIndent(),
            )
            legacy.version = oldVersion
            legacy.close()

            val upgraded = ConnectionsDatabase(context)
            val db = upgraded.writableDatabase

            assertEquals(3, db.version)
            assertTrue(tableExists(db, "identity_assignment_deletion_journal"))
            assertTrue(tableExists(db, "identity_assignment_deletion_journal_write_guard"))
            assertEquals(listOf("profile_id", "host_id"), indexColumns(db, "idx_identity_deletion_journal_profile_host"))
            assertTrue(columnNames(db, "hosts").contains("engine_id"))
            assertTrue(columnNames(db, "hosts").contains("legacy_kex_enabled"))
            assertEquals("identity-a", hostIdentity(db, "default", "host-1"))
            upgraded.close()
        }
    }


    @Test
    fun openingPopulatedSchemaV3DatabaseCreatesForwardingTableWithoutChangingExistingHosts() {
        context.deleteDatabase(DATABASE_NAME)
        val legacy = context.openOrCreateDatabase(DATABASE_NAME, Context.MODE_PRIVATE, null)
        legacy.execSQL(
            """
            CREATE TABLE profiles (
                id TEXT PRIMARY KEY NOT NULL,
                display_name TEXT NOT NULL,
                created_at INTEGER NOT NULL
            )
            """.trimIndent(),
        )
        legacy.execSQL(
            """
            CREATE TABLE hosts (
                id TEXT PRIMARY KEY NOT NULL,
                profile_id TEXT NOT NULL,
                name TEXT NOT NULL,
                address TEXT NOT NULL,
                username TEXT NOT NULL,
                port INTEGER NOT NULL,
                environment TEXT NOT NULL,
                identity_id TEXT,
                engine_id TEXT NOT NULL DEFAULT 'CBSSH',
                legacy_kex_enabled INTEGER NOT NULL DEFAULT 0,
                created_at INTEGER NOT NULL,
                updated_at INTEGER NOT NULL,
                FOREIGN KEY(profile_id) REFERENCES profiles(id) ON DELETE CASCADE,
                UNIQUE(profile_id, id)
            )
            """.trimIndent(),
        )
        legacy.execSQL("INSERT INTO profiles(id, display_name, created_at) VALUES('default', 'Default', 1)")
        legacy.execSQL(
            """
            INSERT INTO hosts(
                id, profile_id, name, address, username, port, environment, identity_id,
                engine_id, legacy_kex_enabled, created_at, updated_at
            ) VALUES(
                'host-1', 'default', 'Existing host', '192.0.2.10', 'ubuntu', 22,
                'PERSONAL', 'identity-a', 'CBSSH', 0, 1, 1
            )
            """.trimIndent(),
        )
        legacy.version = 3
        legacy.close()

        context.openOrCreateDatabase(DATABASE_NAME, Context.MODE_PRIVATE, null).use { beforeOpen ->
            assertFalse(tableExists(beforeOpen, "ssh_port_forwards"))
            assertEquals("Existing host", beforeOpen.rawQuery(
                "SELECT name FROM hosts WHERE profile_id=? AND id=?",
                arrayOf("default", "host-1"),
            ).use { cursor -> assertTrue(cursor.moveToFirst()); cursor.getString(0) })
        }

        ConnectionsDatabase(context).use { current ->
            val db = current.writableDatabase
            assertEquals(3, db.version)
            assertTrue(tableExists(db, "ssh_port_forwards"))

            val repository = PortForwardRepository(current)
            val saved = repository.save(
                SshPortForwardSpec(
                    id = "",
                    hostId = "host-1",
                    name = "Local web",
                    type = SshPortForwardType.LOCAL,
                    bindHost = "127.0.0.1",
                    bindPort = 18080,
                    targetHost = "127.0.0.1",
                    targetPort = 8080,
                ),
            )

            assertTrue(saved.id.isNotBlank())
            assertEquals(listOf(saved), repository.listForHost("host-1"))
            assertEquals("Existing host", db.rawQuery(
                "SELECT name FROM hosts WHERE profile_id=? AND id=?",
                arrayOf("default", "host-1"),
            ).use { cursor -> assertTrue(cursor.moveToFirst()); cursor.getString(0) })
            assertEquals("identity-a", hostIdentity(db, "default", "host-1"))
        }
    }

    @Test
    fun versionThreeClientCanOpenDatabaseAfterJournalIsAddedWithoutSchemaVersionBump() {
        context.deleteDatabase(DATABASE_NAME)
        val latest = ConnectionsDatabase(context, databaseVersion = 4)
        val latestDb = latest.writableDatabase
        insertHost(latestDb, "default", "host-1", "identity-a")
        ConnectionsRepository(latest).beginIdentityAssignmentDeletion(listOf("identity-a"))
        assertEquals(1, journalCount(latestDb, "default"))
        latestDb.insertOrThrow(
            "identity_assignment_deletion_journal_write_guard",
            null,
            ContentValues().apply {
                put("profile_id", "default")
                put("host_id", "host-1")
            },
        )
        latest.close()

        val legacy = ConnectionsDatabase(context, databaseVersion = 3)
        val legacyDb = legacy.writableDatabase
        assertEquals(3, legacyDb.version)
        assertTrue(tableExists(legacyDb, "identity_assignment_deletion_journal"))
        assertTrue(tableExists(legacyDb, "identity_assignment_deletion_journal_write_guard"))
        assertEquals(0, journalCount(legacyDb, "default"))
        assertEquals(0, writeGuardCount(legacyDb, "default"))
        assertNull(hostIdentity(legacyDb, "default", "host-1"))
        legacy.close()

        val current = ConnectionsDatabase(context)
        val currentDb = current.writableDatabase
        assertEquals(3, currentDb.version)
        assertTrue(tableExists(currentDb, "identity_assignment_deletion_journal"))
        assertEquals(0, journalCount(currentDb, "default"))
        assertNull(hostIdentity(currentDb, "default", "host-1"))
        current.close()

        // Emulate the shipped v3 SQLiteOpenHelper, which has no onDowngrade override.
        val historicalClient = LegacyVersionThreeConnectionsDatabase(context)
        val historicalDb = historicalClient.writableDatabase
        assertEquals(3, historicalDb.version)
        assertEquals("host-1", hostId(historicalDb, "default", "host-1"))
        assertNull(hostIdentity(historicalDb, "default", "host-1"))
        historicalClient.close()
    }

    @Test
    fun historicalV3IdentityChangeInvalidatesPendingDeletionSnapshotThroughDatabaseTrigger() {
        val current = freshDatabase()
        val currentDb = current.writableDatabase
        insertHost(currentDb, "default", "host-1", "identity-old")
        val repository = ConnectionsRepository(current)
        repository.beginIdentityAssignmentDeletion(listOf("identity-old"))
        assertEquals(1, journalCount(currentDb, "default"))
        current.close()

        // This helper represents the shipped v3 app: it does not know about the journal or triggers.
        val legacyClient = LegacyVersionThreeConnectionsDatabase(context)
        val legacyDb = legacyClient.writableDatabase
        legacyDb.update(
            "hosts",
            ContentValues().apply {
                put("name", "Renamed by old app")
                put("identity_id", "identity-new")
                put("updated_at", 2L)
            },
            "profile_id=? AND id=?",
            arrayOf("default", "host-1"),
        )
        assertEquals(0, journalCount(legacyDb, "default"))
        legacyClient.close()

        val upgraded = ConnectionsDatabase(context)
        val upgradedRepository = ConnectionsRepository(upgraded)
        upgradedRepository.recoverPendingIdentityAssignmentDeletions(setOf("identity-old"))

        assertEquals("Renamed by old app", upgraded.readableDatabase.rawQuery(
            "SELECT name FROM hosts WHERE profile_id=? AND id=?",
            arrayOf("default", "host-1"),
        ).use { it.moveToFirst(); it.getString(0) })
        assertEquals("identity-new", hostIdentity(upgraded.readableDatabase, "default", "host-1"))
        assertEquals(0, journalCount(upgraded.readableDatabase, "default"))
        upgraded.close()
    }

    @Test
    fun historicalV3ExplicitNullSaveInvalidatesPendingRecoveryAndProceeds() {
        val current = freshDatabase()
        val currentDb = current.writableDatabase
        insertHost(currentDb, "default", "host-1", "identity-old")
        ConnectionsRepository(current).beginIdentityAssignmentDeletion(listOf("identity-old"))
        current.close()

        val legacyClient = LegacyVersionThreeConnectionsDatabase(context)
        val legacyDb = legacyClient.writableDatabase
        val updatedRows = legacyDb.update(
            "hosts",
            ContentValues().apply {
                put("name", "Saved without identity by old app")
                putNull("identity_id")
                put("updated_at", 2L)
            },
            "profile_id=? AND id=?",
            arrayOf("default", "host-1"),
        )
        assertEquals(1, updatedRows)
        assertEquals(0, journalCount(legacyDb, "default"))
        assertEquals("Saved without identity by old app", legacyDb.rawQuery(
            "SELECT name FROM hosts WHERE profile_id=? AND id=?",
            arrayOf("default", "host-1"),
        ).use { it.moveToFirst(); it.getString(0) })
        legacyClient.close()

        val upgraded = ConnectionsDatabase(context)
        ConnectionsRepository(upgraded).recoverPendingIdentityAssignmentDeletions(setOf("identity-old"))

        assertNull(hostIdentity(upgraded.readableDatabase, "default", "host-1"))
        assertEquals(0, journalCount(upgraded.readableDatabase, "default"))
        upgraded.close()
    }

    @Test
    fun openingReplacesRetainedUpdateTrigger() {
        val current = freshDatabase()
        insertHost(current.writableDatabase, "default", "host-1", "identity-old")
        ConnectionsRepository(current).beginIdentityAssignmentDeletion(listOf("identity-old"))
        current.close()

        // Recreate the trigger definition from the earlier PR build. The next current-app open
        // must replace it, not let CREATE TRIGGER IF NOT EXISTS retain its old predicate.
        val legacyDatabase = context.openOrCreateDatabase(DATABASE_NAME, Context.MODE_PRIVATE, null)
        legacyDatabase.execSQL("DROP TRIGGER IF EXISTS hosts_invalidate_identity_deletion_journal_update")
        legacyDatabase.execSQL(
            """
            CREATE TRIGGER hosts_invalidate_identity_deletion_journal_update
            AFTER UPDATE ON hosts
            WHEN OLD.identity_id IS NOT NULL
                AND OLD.identity_id IS NOT NEW.identity_id
                AND NOT EXISTS (
                    SELECT 1 FROM identity_assignment_deletion_journal_write_guard
                    WHERE profile_id=NEW.profile_id AND host_id=NEW.id
                )
            BEGIN
                DELETE FROM identity_assignment_deletion_journal
                WHERE profile_id=NEW.profile_id AND host_id=NEW.id;
            END
            """.trimIndent(),
        )
        legacyDatabase.close()

        ConnectionsDatabase(context).use { currentBuild ->
            val db = currentBuild.writableDatabase
            assertEquals(3, db.version)
        }

        val historicalClient = LegacyVersionThreeConnectionsDatabase(context)
        val legacyDb = historicalClient.writableDatabase
        val updatedRows = legacyDb.update(
            "hosts",
            ContentValues().apply {
                put("name", "Legacy assigned identity")
                put("identity_id", "identity-new")
                put("updated_at", 3L)
            },
            "profile_id=? AND id=?",
            arrayOf("default", "host-1"),
        )
        assertEquals(1, updatedRows)
        // The obsolete predicate ignored assignment changes from NULL.
        assertEquals(0, journalCount(legacyDb, "default"))
        historicalClient.close()

        val recovered = ConnectionsDatabase(context)
        ConnectionsRepository(recovered).recoverPendingIdentityAssignmentDeletions(setOf("identity-old"))
        assertEquals("identity-new", hostIdentity(recovered.readableDatabase, "default", "host-1"))
        recovered.close()
    }

    @Test
    fun openingRemovesRetainedBlockerSoLegacyNullSaveInvalidatesPendingRecovery() {
        freshDatabase().use { current ->
            insertHost(current.writableDatabase, "default", "host-1", "identity-old")
            ConnectionsRepository(current).beginIdentityAssignmentDeletion(listOf("identity-old"))
        }

        context.openOrCreateDatabase(DATABASE_NAME, Context.MODE_PRIVATE, null).use { legacyDatabase ->
            legacyDatabase.execSQL(
                """
                CREATE TRIGGER hosts_block_legacy_update_with_pending_identity_recovery
                BEFORE UPDATE ON hosts
                WHEN EXISTS (
                    SELECT 1 FROM identity_assignment_deletion_journal
                    WHERE profile_id=OLD.profile_id AND host_id=OLD.id
                )
                    AND OLD.identity_id IS NULL
                    AND NEW.identity_id IS NULL
                    AND NOT EXISTS (
                        SELECT 1 FROM identity_assignment_deletion_journal_write_guard
                        WHERE profile_id=OLD.profile_id AND host_id=OLD.id
                    )
                BEGIN
                    SELECT RAISE(ABORT, 'Pending Vault identity recovery');
                END
                """.trimIndent(),
            )
            assertNull(hostIdentity(legacyDatabase, "default", "host-1"))
            assertEquals(1, journalCount(legacyDatabase, "default"))
            val blockedSave = assertThrows(SQLiteException::class.java) {
                saveHostWithoutIdentity(legacyDatabase)
            }
            assertTrue(blockedSave.message.orEmpty().contains("Pending Vault identity recovery"))
            assertEquals(1, journalCount(legacyDatabase, "default"))
        }

        ConnectionsDatabase(context).use { currentBuild ->
            val db = currentBuild.writableDatabase
            assertEquals(3, db.version)
            val retainedBlock = db.rawQuery(
                "SELECT 1 FROM sqlite_master WHERE type='trigger' AND name=?",
                arrayOf("hosts_block_legacy_update_with_pending_identity_recovery"),
            ).use { it.moveToFirst() }
            assertFalse(retainedBlock)
        }

        LegacyVersionThreeConnectionsDatabase(context).use { legacyClient ->
            val db = legacyClient.writableDatabase
            assertNull(hostIdentity(db, "default", "host-1"))
            assertEquals(1, journalCount(db, "default"))
            assertEquals(1, saveHostWithoutIdentity(db))
            assertEquals(0, journalCount(db, "default"))
            assertNull(hostIdentity(db, "default", "host-1"))
            assertEquals("Legacy saved without identity", db.rawQuery(
                "SELECT name FROM hosts WHERE profile_id=? AND id=?",
                arrayOf("default", "host-1"),
            ).use { it.moveToFirst(); it.getString(0) })
        }
    }

    @Test
    fun recoversAssignmentsAfterDatabaseReopenAndKeepsOtherProfilesIsolated() {
        val first = freshDatabase()
        val firstDb = first.writableDatabase
        firstDb.execSQL("INSERT INTO profiles(id, display_name, created_at) VALUES('other', 'Other', 1)")
        insertHost(firstDb, "default", "host-default", "identity-a")
        insertHost(firstDb, "other", "host-other", "identity-a")

        ConnectionsRepository(first).beginIdentityAssignmentDeletion(listOf("identity-a"), "default")
        assertNull(hostIdentity(firstDb, "default", "host-default"))
        assertEquals("identity-a", hostIdentity(firstDb, "other", "host-other"))
        first.close()

        val reopened = ConnectionsDatabase(context)
        val repository = ConnectionsRepository(reopened)
        repository.recoverPendingIdentityAssignmentDeletions(setOf("identity-a"), "default")

        assertEquals("identity-a", hostIdentity(reopened.readableDatabase, "default", "host-default"))
        assertEquals("identity-a", hostIdentity(reopened.readableDatabase, "other", "host-other"))
        assertEquals(0, journalCount(reopened.readableDatabase, "default"))
        reopened.close()
    }

    @Test
    fun deletedIdentityIsNotRestoredAfterInterruptedDeletion() {
        val helper = freshDatabase()
        val db = helper.writableDatabase
        insertHost(db, "default", "host-1", "identity-deleted")
        val repository = ConnectionsRepository(helper)

        repository.beginIdentityAssignmentDeletion(listOf("identity-deleted"))
        repository.recoverPendingIdentityAssignmentDeletions(emptySet())

        assertNull(hostIdentity(db, "default", "host-1"))
        assertEquals(0, journalCount(db, "default"))
        helper.close()
    }

    @Test
    fun recoveryDoesNotOverwriteAHostThatWasReassignedInTheMeantime() {
        val helper = freshDatabase()
        val db = helper.writableDatabase
        insertHost(db, "default", "host-1", "identity-old")
        val repository = ConnectionsRepository(helper)

        repository.beginIdentityAssignmentDeletion(listOf("identity-old"))
        db.update(
            "hosts",
            ContentValues().apply { put("identity_id", "identity-new") },
            "id=? AND profile_id=?",
            arrayOf("host-1", "default"),
        )
        repository.recoverPendingIdentityAssignmentDeletions(setOf("identity-old"))

        assertEquals("identity-new", hostIdentity(db, "default", "host-1"))
        helper.close()
    }

    @Test
    fun unrelatedHostEditPreservesPendingRecoveryForSurvivingIdentity() {
        val helper = freshDatabase()
        val db = helper.writableDatabase
        insertHost(db, "default", "host-1", "identity-old")
        val repository = ConnectionsRepository(helper)

        repository.beginIdentityAssignmentDeletion(listOf("identity-old"))
        repository.saveHost(
            name = "Renamed host",
            address = "192.0.2.10",
            username = "ubuntu",
            port = "22",
            environment = HostEnvironment.PERSONAL,
            identityId = null,
            hostId = "host-1",
        ).getOrThrow()
        assertEquals(1, journalCount(db, "default"))

        repository.recoverPendingIdentityAssignmentDeletions(setOf("identity-old"))

        assertEquals("identity-old", hostIdentity(db, "default", "host-1"))
        assertEquals(0, journalCount(db, "default"))
        helper.close()
    }

    @Test
    fun staleNullDraftDoesNotClearAnAssignmentRecoveredAfterEditorOpened() {
        val helper = freshDatabase()
        val db = helper.writableDatabase
        insertHost(db, "default", "host-1", "identity-old")
        val repository = ConnectionsRepository(helper)

        repository.beginIdentityAssignmentDeletion(listOf("identity-old"))
        val draftIdentityId = hostIdentity(db, "default", "host-1")
        assertNull(draftIdentityId)
        repository.recoverPendingIdentityAssignmentDeletions(setOf("identity-old"))
        assertEquals("identity-old", hostIdentity(db, "default", "host-1"))

        repository.saveHost(
            name = "Renamed after recovery",
            address = "192.0.2.10",
            username = "ubuntu",
            port = "22",
            environment = HostEnvironment.PERSONAL,
            identityId = draftIdentityId,
            hostId = "host-1",
            identityAssignmentExplicitlyChanged = false,
            identityExists = { it == "identity-old" },
        ).getOrThrow()

        assertEquals("identity-old", hostIdentity(db, "default", "host-1"))
        assertEquals("Renamed after recovery", repository.listHosts().single().name)
        helper.close()
    }

    @Test
    fun explicitNoIdentitySaveCancelsPendingRecoveryInTheSameTransaction() {
        val helper = freshDatabase()
        val db = helper.writableDatabase
        insertHost(db, "default", "host-1", "identity-old")
        val repository = ConnectionsRepository(helper)

        repository.beginIdentityAssignmentDeletion(listOf("identity-old"))
        repository.saveHost(
            name = "Host",
            address = "192.0.2.10",
            username = "ubuntu",
            port = "22",
            environment = HostEnvironment.PERSONAL,
            identityId = null,
            hostId = "host-1",
            identityAssignmentExplicitlyChanged = true,
        ).getOrThrow()
        repository.recoverPendingIdentityAssignmentDeletions(setOf("identity-old"))

        assertNull(hostIdentity(db, "default", "host-1"))
        assertEquals(0, journalCount(db, "default"))
        helper.close()
    }

    @Test
    fun failedVaultCommitRestoresHostAssignmentsForSurvivingIdentities() {
        val helper = freshDatabase()
        val db = helper.writableDatabase
        insertHost(db, "default", "host-1", "identity-a")
        val repository = ConnectionsRepository(helper)

        val result = runCatching {
            IdentityAssignmentDeletionCoordinator.execute(
                repository = repository,
                identityIds = listOf("identity-a"),
                existingIdentityIds = { setOf("identity-a") },
                deleteFromVault = { throw IllegalStateException("injected Vault commit failure") },
            )
        }

        assertTrue(result.isFailure)
        assertEquals("identity-a", hostIdentity(db, "default", "host-1"))
        assertEquals(0, journalCount(db, "default"))
        helper.close()
    }

    @Test
    fun failedJournalInsertRollsBackHostUnassignment() {
        val helper = freshDatabase()
        val db = helper.writableDatabase
        insertHost(db, "default", "host-1", "identity-a")
        db.execSQL(
            """
            CREATE TRIGGER reject_identity_journal_insert
            BEFORE INSERT ON identity_assignment_deletion_journal
            BEGIN
                SELECT RAISE(ABORT, 'injected journal failure');
            END
            """.trimIndent(),
        )
        val repository = ConnectionsRepository(helper)

        val result = runCatching {
            repository.beginIdentityAssignmentDeletion(listOf("identity-a"))
        }

        assertTrue(result.isFailure)
        assertEquals("identity-a", hostIdentity(db, "default", "host-1"))
        assertEquals(0, journalCount(db, "default"))
        helper.close()
    }

    @Test
    fun assigningAnotherIdentityCancelsTheOldPendingRecoverySnapshot() {
        val helper = freshDatabase()
        val db = helper.writableDatabase
        insertHost(db, "default", "host-1", "identity-old")
        val repository = ConnectionsRepository(helper)

        repository.beginIdentityAssignmentDeletion(listOf("identity-old"))
        repository.saveHost(
            name = "Host",
            address = "192.0.2.10",
            username = "ubuntu",
            port = "22",
            environment = HostEnvironment.PERSONAL,
            identityId = "identity-new",
            hostId = "host-1",
            identityAssignmentExplicitlyChanged = true,
            identityExists = { it == "identity-new" },
        ).getOrThrow()
        repository.recoverPendingIdentityAssignmentDeletions(setOf("identity-old"))

        assertEquals("identity-new", hostIdentity(db, "default", "host-1"))
        assertEquals(0, journalCount(db, "default"))
        helper.close()
    }

    @Test
    fun journalCleanupFailureDoesNotMisreportACommittedVaultDeletion() {
        val helper = freshDatabase()
        val db = helper.writableDatabase
        insertHost(db, "default", "host-1", "identity-a")
        db.execSQL(
            """
            CREATE TRIGGER reject_identity_journal_delete
            BEFORE DELETE ON identity_assignment_deletion_journal
            BEGIN
                SELECT RAISE(ABORT, 'injected journal cleanup failure');
            END
            """.trimIndent(),
        )
        val repository = ConnectionsRepository(helper)

        val result = IdentityAssignmentDeletionCoordinator.execute(
            repository = repository,
            identityIds = listOf("identity-a"),
            existingIdentityIds = { emptySet() },
            deleteFromVault = { "vault-deleted" },
        )

        assertEquals("vault-deleted", result)
        assertNull(hostIdentity(db, "default", "host-1"))
        assertEquals(1, journalCount(db, "default"))
        helper.close()
    }

    private fun saveHostWithoutIdentity(db: SQLiteDatabase): Int =
        db.update(
            "hosts",
            ContentValues().apply {
                put("name", "Legacy saved without identity")
                putNull("identity_id")
            },
            "profile_id=? AND id=?",
            arrayOf("default", "host-1"),
        )

    private fun freshDatabase(): ConnectionsDatabase {
        context.deleteDatabase(DATABASE_NAME)
        return ConnectionsDatabase(context).also { it.writableDatabase }
    }

    private fun insertHost(db: SQLiteDatabase, profileId: String, hostId: String, identityId: String) {
        db.insertOrThrow(
            "hosts",
            null,
            ContentValues().apply {
                put("id", hostId)
                put("profile_id", profileId)
                put("name", hostId)
                put("address", "192.0.2.10")
                put("username", "ubuntu")
                put("port", 22)
                put("environment", HostEnvironment.PERSONAL.name)
                put("identity_id", identityId)
                put("engine_id", "CBSSH")
                put("legacy_kex_enabled", 0)
                put("created_at", 1L)
                put("updated_at", 1L)
            },
        )
    }

    private fun hostId(db: SQLiteDatabase, profileId: String, hostId: String): String? =
        db.rawQuery("SELECT id FROM hosts WHERE profile_id=? AND id=?", arrayOf(profileId, hostId)).use { cursor ->
            assertTrue("Expected host $hostId in profile $profileId", cursor.moveToFirst())
            cursor.getString(0)
        }

    private fun hostIdentity(db: SQLiteDatabase, profileId: String, hostId: String): String? =
        db.rawQuery(
            "SELECT identity_id FROM hosts WHERE profile_id=? AND id=?",
            arrayOf(profileId, hostId),
        ).use { cursor ->
            assertTrue("Expected host $hostId in profile $profileId", cursor.moveToFirst())
            if (cursor.isNull(0)) null else cursor.getString(0)
        }

    private fun journalCount(db: SQLiteDatabase, profileId: String): Int =
        db.rawQuery(
            "SELECT COUNT(*) FROM identity_assignment_deletion_journal WHERE profile_id=?",
            arrayOf(profileId),
        ).use { cursor -> cursor.moveToFirst(); cursor.getInt(0) }

    private fun writeGuardCount(db: SQLiteDatabase, profileId: String): Int =
        db.rawQuery(
            "SELECT COUNT(*) FROM identity_assignment_deletion_journal_write_guard WHERE profile_id=?",
            arrayOf(profileId),
        ).use { cursor -> cursor.moveToFirst(); cursor.getInt(0) }

    private fun tableExists(db: SQLiteDatabase, table: String): Boolean =
        db.rawQuery(
            "SELECT 1 FROM sqlite_master WHERE type='table' AND name=?",
            arrayOf(table),
        ).use { it.moveToFirst() }

    private fun indexColumns(db: SQLiteDatabase, index: String): List<String> =
        db.rawQuery("SELECT name FROM pragma_index_info(?) ORDER BY seqno", arrayOf(index)).use { cursor ->
            buildList {
                while (cursor.moveToNext()) add(cursor.getString(cursor.getColumnIndexOrThrow("name")))
            }
        }

    private fun columnNames(db: SQLiteDatabase, table: String): Set<String> =
        db.rawQuery("PRAGMA table_info($table)", null).use { cursor ->
            buildSet {
                while (cursor.moveToNext()) add(cursor.getString(cursor.getColumnIndexOrThrow("name")))
            }
        }

    private class LegacyVersionThreeConnectionsDatabase(context: Context) :
        android.database.sqlite.SQLiteOpenHelper(context, DATABASE_NAME, null, 3) {
        override fun onCreate(db: SQLiteDatabase) = error("Legacy helper must only open an existing database")
        override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) = Unit
    }

    private companion object {
        const val DATABASE_NAME = "connections.db"
    }
}
