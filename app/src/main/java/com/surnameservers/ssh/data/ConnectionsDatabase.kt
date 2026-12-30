package com.surnameservers.ssh.data

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper

class ConnectionsDatabase internal constructor(
    context: Context,
    databaseVersion: Int = DATABASE_VERSION,
) : SQLiteOpenHelper(
    context.applicationContext,
    DATABASE_NAME,
    null,
    databaseVersion,
) {
    override fun onConfigure(db: SQLiteDatabase) {
        super.onConfigure(db)
        db.setForeignKeyConstraintsEnabled(true)
    }

    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL(
            """
            CREATE TABLE profiles (
                id TEXT PRIMARY KEY NOT NULL,
                display_name TEXT NOT NULL,
                created_at INTEGER NOT NULL
            )
            """.trimIndent(),
        )
        db.execSQL(
            """
            CREATE TABLE hosts (
                id TEXT PRIMARY KEY NOT NULL,
                profile_id TEXT NOT NULL,
                name TEXT NOT NULL,
                address TEXT NOT NULL,
                username TEXT NOT NULL,
                port INTEGER NOT NULL CHECK(port BETWEEN 1 AND 65535),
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
        db.execSQL(
            """
            CREATE TABLE host_groups (
                id TEXT PRIMARY KEY NOT NULL,
                profile_id TEXT NOT NULL,
                name TEXT NOT NULL,
                parent_group_id TEXT,
                FOREIGN KEY(profile_id) REFERENCES profiles(id) ON DELETE CASCADE,
                FOREIGN KEY(profile_id, parent_group_id)
                    REFERENCES host_groups(profile_id, id) ON DELETE RESTRICT,
                UNIQUE(profile_id, id)
            )
            """.trimIndent(),
        )
        db.execSQL(
            """
            CREATE TABLE host_group_memberships (
                profile_id TEXT NOT NULL,
                group_id TEXT NOT NULL,
                host_id TEXT NOT NULL,
                PRIMARY KEY(profile_id, group_id, host_id),
                FOREIGN KEY(profile_id, group_id)
                    REFERENCES host_groups(profile_id, id) ON DELETE CASCADE,
                FOREIGN KEY(profile_id, host_id)
                    REFERENCES hosts(profile_id, id) ON DELETE CASCADE
            )
            """.trimIndent(),
        )
        db.execSQL("CREATE INDEX idx_hosts_profile_name ON hosts(profile_id, name COLLATE NOCASE)")
        db.execSQL("CREATE INDEX idx_groups_profile_parent ON host_groups(profile_id, parent_group_id)")
        db.execSQL("CREATE INDEX idx_memberships_host ON host_group_memberships(profile_id, host_id)")
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS identity_assignment_deletion_journal (
                profile_id TEXT NOT NULL,
                identity_id TEXT NOT NULL,
                host_id TEXT NOT NULL,
                created_at INTEGER NOT NULL,
                PRIMARY KEY(profile_id, identity_id, host_id),
                FOREIGN KEY(profile_id) REFERENCES profiles(id) ON DELETE CASCADE,
                FOREIGN KEY(profile_id, host_id) REFERENCES hosts(profile_id, id) ON DELETE CASCADE
            )
            """.trimIndent(),
        )
        db.execSQL("CREATE INDEX IF NOT EXISTS idx_identity_deletion_journal ON identity_assignment_deletion_journal(profile_id, identity_id)")
        db.execSQL("CREATE INDEX IF NOT EXISTS idx_identity_deletion_journal_profile_host ON identity_assignment_deletion_journal(profile_id, host_id)")
        db.execSQL(
            "INSERT INTO profiles(id, display_name, created_at) VALUES('default', 'Default', strftime('%s','now') * 1000)",
        )
    }

    private fun createIdentityAssignmentDeletionJournal(db: SQLiteDatabase) {
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS identity_assignment_deletion_journal (
                profile_id TEXT NOT NULL,
                identity_id TEXT NOT NULL,
                host_id TEXT NOT NULL,
                created_at INTEGER NOT NULL,
                PRIMARY KEY(profile_id, identity_id, host_id),
                FOREIGN KEY(profile_id) REFERENCES profiles(id) ON DELETE CASCADE,
                FOREIGN KEY(profile_id, host_id) REFERENCES hosts(profile_id, id) ON DELETE CASCADE
            )
            """.trimIndent(),
        )
        db.execSQL("CREATE INDEX IF NOT EXISTS idx_identity_deletion_journal ON identity_assignment_deletion_journal(profile_id, identity_id)")
        db.execSQL("CREATE INDEX IF NOT EXISTS idx_identity_deletion_journal_profile_host ON identity_assignment_deletion_journal(profile_id, host_id)")
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS identity_assignment_deletion_journal_write_guard (
                profile_id TEXT NOT NULL,
                host_id TEXT NOT NULL,
                PRIMARY KEY(profile_id, host_id)
            )
            """.trimIndent(),
        )

        // Install all journal triggers atomically. Replacing the UPDATE trigger is required
        // because CREATE TRIGGER IF NOT EXISTS would retain an older predicate on existing DBs.
        db.beginTransaction()
        try {
            db.execSQL("DROP TRIGGER IF EXISTS hosts_invalidate_identity_deletion_journal_update")
            db.execSQL("DROP TRIGGER IF EXISTS hosts_block_legacy_update_with_pending_identity_recovery")
            db.execSQL(
                """
                CREATE TRIGGER hosts_invalidate_identity_deletion_journal_update
                AFTER UPDATE ON hosts
                WHEN NOT EXISTS (
                    SELECT 1 FROM identity_assignment_deletion_journal_write_guard
                    WHERE profile_id=NEW.profile_id AND host_id=NEW.id
                )
                BEGIN
                    DELETE FROM identity_assignment_deletion_journal
                    WHERE profile_id=NEW.profile_id AND host_id=NEW.id;
                END
                """.trimIndent(),
            )
            // Unguarded legacy host saves invalidate pending recovery and proceed. Current-app
            // writes use the per-host guard so unrelated edits preserve the recovery snapshot.
            db.execSQL(
                """
                CREATE TRIGGER IF NOT EXISTS hosts_invalidate_identity_deletion_journal_insert
                AFTER INSERT ON hosts
                BEGIN
                    DELETE FROM identity_assignment_deletion_journal
                    WHERE profile_id=NEW.profile_id AND host_id=NEW.id;
                END
                """.trimIndent(),
            )
            db.execSQL(
                """
                CREATE TRIGGER IF NOT EXISTS hosts_invalidate_identity_deletion_journal_delete
                AFTER DELETE ON hosts
                BEGIN
                    DELETE FROM identity_assignment_deletion_journal
                    WHERE profile_id=OLD.profile_id AND host_id=OLD.id;
                END
                """.trimIndent(),
            )
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    override fun onOpen(db: SQLiteDatabase) {
        super.onOpen(db)
        // Keep user_version at 3: older installed v3 builds have no onDowngrade handler.
        // Additive triggers invalidate stale recovery rows even when an older v3 client edits hosts.
        createIdentityAssignmentDeletionJournal(db)
    
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS ssh_port_forwards (
                id TEXT PRIMARY KEY NOT NULL,
                profile_id TEXT NOT NULL,
                host_id TEXT NOT NULL,
                name TEXT NOT NULL,
                type TEXT NOT NULL CHECK(type IN ('LOCAL', 'REMOTE', 'DYNAMIC')),
                bind_host TEXT NOT NULL,
                bind_port INTEGER NOT NULL CHECK(bind_port BETWEEN 1 AND 65535),
                target_host TEXT,
                target_port INTEGER CHECK(target_port IS NULL OR target_port BETWEEN 1 AND 65535),
                remote_exposure_acknowledged INTEGER NOT NULL DEFAULT 0 CHECK(remote_exposure_acknowledged IN (0, 1)),
                created_at INTEGER NOT NULL,
                updated_at INTEGER NOT NULL,
                FOREIGN KEY(profile_id) REFERENCES profiles(id) ON DELETE CASCADE,
                FOREIGN KEY(profile_id, host_id) REFERENCES hosts(profile_id, id) ON DELETE CASCADE
            )
            """.trimIndent(),
        )
        db.execSQL("CREATE INDEX IF NOT EXISTS idx_ssh_forwards_host ON ssh_port_forwards(profile_id, host_id, name COLLATE NOCASE)")
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        // Schema changes must be additive, versioned migrations. Never drop user connection data.
        if (oldVersion < 2) {
            db.execSQL("ALTER TABLE hosts ADD COLUMN engine_id TEXT NOT NULL DEFAULT 'CBSSH'")
        }
        if (oldVersion < 3) {
            db.execSQL("ALTER TABLE hosts ADD COLUMN legacy_kex_enabled INTEGER NOT NULL DEFAULT 0")
        }
    }

    override fun onDowngrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        // Older app versions ignore this additive table. Clear recovery metadata before any
        // downgrade so later host edits cannot be overwritten by a stale restoration snapshot.
        val journalExists = db.rawQuery(
            "SELECT 1 FROM sqlite_master WHERE type='table' AND name='identity_assignment_deletion_journal'",
            null,
        ).use { it.moveToFirst() }
        if (journalExists) db.delete("identity_assignment_deletion_journal", null, null)
        val writeGuardExists = db.rawQuery(
            "SELECT 1 FROM sqlite_master WHERE type='table' AND name='identity_assignment_deletion_journal_write_guard'",
            null,
        ).use { it.moveToFirst() }
        if (writeGuardExists) db.delete("identity_assignment_deletion_journal_write_guard", null, null)
        // Retain every host, group, membership, and column. SQLiteOpenHelper updates user_version.
    }

    companion object {
        private const val DATABASE_NAME = "connections.db"
        private const val DATABASE_VERSION = 3
        const val DEFAULT_PROFILE_ID = "default"
    }
}
