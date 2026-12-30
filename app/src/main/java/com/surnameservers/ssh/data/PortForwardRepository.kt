package com.surnameservers.ssh.data

import android.content.ContentValues
import com.surnameservers.ssh.ssh.SshPortForwardSpec
import com.surnameservers.ssh.ssh.SshPortForwardType
import com.surnameservers.ssh.domain.SshPortForwardPolicy
import java.util.UUID

class PortForwardRepository(private val helper: ConnectionsDatabase) {
    fun listForHost(
        hostId: String,
        profileId: String = ConnectionsDatabase.DEFAULT_PROFILE_ID,
    ): List<SshPortForwardSpec> {
        val result = mutableListOf<SshPortForwardSpec>()
        helper.readableDatabase.rawQuery(
            """
            SELECT id, host_id, name, type, bind_host, bind_port, target_host, target_port, remote_exposure_acknowledged
            FROM ssh_port_forwards WHERE profile_id=? AND host_id=? ORDER BY name COLLATE NOCASE, created_at
            """.trimIndent(),
            arrayOf(profileId, hostId),
        ).use { cursor ->
            while (cursor.moveToNext()) {
                result += SshPortForwardSpec(
                    id = cursor.getString(0),
                    hostId = cursor.getString(1),
                    name = cursor.getString(2),
                    type = SshPortForwardType.valueOf(cursor.getString(3)),
                    bindHost = cursor.getString(4),
                    bindPort = cursor.getInt(5),
                    targetHost = cursor.getString(6),
                    targetPort = if (cursor.isNull(7)) null else cursor.getInt(7),
                    remoteExposureAcknowledged = cursor.getInt(8) != 0,
                )
            }
        }
        return result
    }

    fun save(
        rule: SshPortForwardSpec,
        profileId: String = ConnectionsDatabase.DEFAULT_PROFILE_ID,
    ): SshPortForwardSpec {
        SshPortForwardPolicy.validate(rule)
        val name = rule.name.trim()
        val now = System.currentTimeMillis()
        val isNew = rule.id.isBlank()
        val id = if (isNew) UUID.randomUUID().toString() else rule.id
        val saved = rule.copy(id = id, name = name)
        val values = ContentValues().apply {
            put("id", id)
            put("profile_id", profileId)
            put("host_id", saved.hostId)
            put("name", saved.name)
            put("type", saved.type.name)
            put("bind_host", saved.bindHost)
            put("bind_port", saved.bindPort)
            if (saved.targetHost == null) putNull("target_host") else put("target_host", saved.targetHost)
            if (saved.targetPort == null) putNull("target_port") else put("target_port", saved.targetPort)
            put("remote_exposure_acknowledged", if (saved.remoteExposureAcknowledged) 1 else 0)
            put("updated_at", now)
        }
        val db = helper.writableDatabase
        if (isNew) {
            values.put("created_at", now)
            db.insertOrThrow("ssh_port_forwards", null, values)
        } else {
            check(db.update("ssh_port_forwards", values, "profile_id=? AND id=?", arrayOf(profileId, id)) == 1) {
                "Forwarding rule no longer exists. Refresh and try again."
            }
        }
        return saved
    }

    fun delete(
        id: String,
        profileId: String = ConnectionsDatabase.DEFAULT_PROFILE_ID,
    ) {
        helper.writableDatabase.delete(
            "ssh_port_forwards",
            "profile_id=? AND id=?",
            arrayOf(profileId, id),
        )
    }

}
