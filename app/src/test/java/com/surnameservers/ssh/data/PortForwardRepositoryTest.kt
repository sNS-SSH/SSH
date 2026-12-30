package com.surnameservers.ssh.data

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteConstraintException
import com.surnameservers.ssh.domain.HostEnvironment
import com.surnameservers.ssh.domain.SshPortForwardPolicy
import com.surnameservers.ssh.ssh.SshPortForwardSpec
import com.surnameservers.ssh.ssh.SshPortForwardType
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class PortForwardRepositoryTest {
    private val context: Context
        get() = RuntimeEnvironment.getApplication()

    @After
    fun cleanDatabase() {
        context.deleteDatabase(DATABASE_NAME)
    }

    @Test
    fun savesAndReloadsRulesAndCascadesOnHostDeletion() {
        val helper = ConnectionsDatabase(context, databaseVersion = 3)
        val db = helper.writableDatabase
        insertHost(db, "default", "host-1")
        val repository = PortForwardRepository(helper)
        val saved = repository.save(localRule())

        assertTrue(saved.id.isNotBlank())
        assertEquals(listOf(saved), repository.listForHost("host-1"))

        helper.close()
        val reopened = ConnectionsDatabase(context, databaseVersion = 3)
        val reopenedRepository = PortForwardRepository(reopened)
        assertEquals(listOf(saved), reopenedRepository.listForHost("host-1"))

        reopened.writableDatabase.delete(
            "hosts",
            "profile_id=? AND id=?",
            arrayOf("default", "host-1"),
        )
        assertTrue(reopenedRepository.listForHost("host-1").isEmpty())
        reopened.close()
    }

    @Test
    fun updatesAnExistingRuleWithoutChangingItsIdentity() {
        val helper = ConnectionsDatabase(context, databaseVersion = 3)
        insertHost(helper.writableDatabase, "default", "host-1")
        val repository = PortForwardRepository(helper)
        val saved = repository.save(localRule())
        val updated = repository.save(saved.copy(name = "renamed-web", bindPort = 18081))

        assertEquals(saved.id, updated.id)
        assertEquals("renamed-web", repository.listForHost("host-1").single().name)
        assertEquals(18081, repository.listForHost("host-1").single().bindPort)
        helper.close()
    }

    @Test
    fun staleUpdateCannotRecreateADeletedRule() {
        val helper = ConnectionsDatabase(context, databaseVersion = 3)
        insertHost(helper.writableDatabase, "default", "host-1")
        val repository = PortForwardRepository(helper)
        val saved = repository.save(localRule())
        repository.delete(saved.id)

        assertThrows(IllegalStateException::class.java) {
            repository.save(saved.copy(name = "stale-editor"))
        }
        assertTrue(repository.listForHost("host-1").isEmpty())
        helper.close()
    }

    @Test
    fun creatingTheSameDraftTwiceProducesDistinctRuleIds() {
        val helper = ConnectionsDatabase(context, databaseVersion = 3)
        insertHost(helper.writableDatabase, "default", "host-1")
        val repository = PortForwardRepository(helper)
        val draft = localRule()
        val first = repository.save(draft)
        val second = repository.save(draft)

        assertTrue(first.id != second.id)
        assertEquals(2, repository.listForHost("host-1").size)
        helper.close()
    }

    @Test
    fun rejectsRuleThatReferencesAHostInAnotherProfile() {
        val helper = ConnectionsDatabase(context)
        val db = helper.writableDatabase
        db.insertOrThrow(
            "profiles",
            null,
            ContentValues().apply {
                put("id", "other")
                put("display_name", "Other")
                put("created_at", 1L)
            },
        )
        insertHost(db, "default", "host-1")

        assertThrows(SQLiteConstraintException::class.java) {
            PortForwardRepository(helper).save(localRule(), profileId = "other")
        }
        helper.close()
    }

    @Test
    fun schemaCreationIsIdempotentOnEveryOpenWithoutChangingVersionThree() {
        val first = ConnectionsDatabase(context, databaseVersion = 3)
        assertEquals(3, first.writableDatabase.version)
        first.close()

        val second = ConnectionsDatabase(context, databaseVersion = 3)
        val db = second.writableDatabase
        assertEquals(3, db.version)
        val tableExists = db.rawQuery(
            "SELECT 1 FROM sqlite_master WHERE type='table' AND name='ssh_port_forwards'",
            null,
        ).use { it.moveToFirst() }
        assertTrue(tableExists)
        second.close()
    }

    private fun localRule() = SshPortForwardSpec(
        id = "",
        hostId = "host-1",
        name = "local-web",
        type = SshPortForwardType.LOCAL,
        bindHost = "127.0.0.1",
        bindPort = 18080,
        targetHost = "127.0.0.1",
        targetPort = 80,
    ).also(SshPortForwardPolicy::validate)

    private fun insertHost(db: android.database.sqlite.SQLiteDatabase, profileId: String, hostId: String) {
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
                put("identity_id", null as String?)
                put("engine_id", "CBSSH")
                put("legacy_kex_enabled", 0)
                put("created_at", 1L)
                put("updated_at", 1L)
            },
        )
    }

    private companion object {
        const val DATABASE_NAME = "connections.db"
    }
}
