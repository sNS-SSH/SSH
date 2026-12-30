package com.surnameservers.ssh.security

import android.content.Context
import android.content.SharedPreferences
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.nio.CharBuffer
import java.nio.charset.StandardCharsets
import java.util.UUID
import javax.crypto.Cipher
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

enum class VaultCredentialKind(val label: String) {
    SSH_KEY("SSH private key"),
    PASSWORD("Password"),
    FIDO2_REFERENCE("FIDO2 security-key reference"),
    PIV_REFERENCE("PIV security-key reference"),
    TAILSCALE_SSH("Tailscale SSH · username only"),
}

// Reserved UUID keeps older Vault readers (which only know PASSWORD) able to decode the
// identity record without aborting their entire identity scan. No password blob is stored.
const val TAILSCALE_SSH_CREDENTIAL_ID = "00000000-0000-4000-8000-000000000001"

internal object VaultIdentityKindCodec {
    fun storedKind(kind: VaultCredentialKind, credentialId: String): VaultCredentialKind =
        if (kind == VaultCredentialKind.TAILSCALE_SSH && credentialId == TAILSCALE_SSH_CREDENTIAL_ID) {
            VaultCredentialKind.PASSWORD
        } else kind

    fun decodedKind(storedKind: String, credentialId: String): VaultCredentialKind {
        val decoded = VaultCredentialKind.valueOf(storedKind)
        return if (decoded == VaultCredentialKind.PASSWORD && credentialId == TAILSCALE_SSH_CREDENTIAL_ID) {
            VaultCredentialKind.TAILSCALE_SSH
        } else decoded
    }
}

data class VaultCredentialSummary(
    val id: String,
    val label: String,
    val kind: VaultCredentialKind,
    val createdAtMillis: Long,
)

data class VaultIdentitySummary(
    val id: String,
    val label: String,
    val credentialId: String,
    val credentialKind: VaultCredentialKind,
    val createdAtMillis: Long,
)

/**
 * Encrypted password, external-authenticator reference, and identity repository.
 * All secret-bearing payloads use the same profile-scoped vault master key as SSH keys.
 */
class VaultCredentialStore(
    context: Context,
    private val profileId: String,
    private val session: VaultSession = VaultSessionRegistry.forProfile(profileId),
) {
    private val preferences = context.applicationContext.getSharedPreferences(
        "ssh_vault_credentials.${profileNamespace(profileId)}",
        Context.MODE_PRIVATE,
    )

    init {
        require(profileId.matches(Regex("[A-Za-z0-9_-]{1,64}"))) { "Invalid local profile identifier." }
    }

    fun listPasswords(): List<VaultCredentialSummary> = listCredentialSummaries(
        KEY_PASSWORD_IDS,
        VaultCredentialKind.PASSWORD,
    )

    fun addPassword(label: String, password: CharArray): VaultCredentialSummary {
        val cleanLabel = try {
            validateLabel(label)
        } catch (failure: Exception) {
            password.fill('\u0000')
            throw failure
        }
        if (password.isEmpty() || password.size > MAX_SECRET_CHARACTERS) {
            password.fill('\u0000')
            throw IllegalArgumentException("Password must contain 1–$MAX_SECRET_CHARACTERS characters.")
        }
        val id = UUID.randomUUID().toString()
        val createdAt = System.currentTimeMillis()
        var secretBytes: ByteArray? = null
        var envelope: ByteArray? = null
        try {
            val encoded = StandardCharsets.UTF_8.encode(CharBuffer.wrap(password))
            secretBytes = ByteArray(encoded.remaining()).also(encoded::get)
            if (encoded.hasArray()) encoded.array().fill(0)
            envelope = session.withMasterKey { masterKey ->
                encrypt(masterKey, secretBytes!!, aad("password", id))
            }
            synchronized(storeLock) {
                val previous = preferences.getStringSet(KEY_PASSWORD_IDS, emptySet()).orEmpty().toMutableSet()
                val next = previous.toMutableSet().apply { add(id) }
                val keys = arrayOf(passwordBlobKey(id), passwordLabelKey(id), passwordCreatedKey(id), KEY_PASSWORD_IDS)
                val snapshot = snapshotPreferences(*keys)
                val editor = preferences.edit()
                    .putString(passwordBlobKey(id), encode(envelope!!))
                    .putString(passwordLabelKey(id), cleanLabel)
                    .putLong(passwordCreatedKey(id), createdAt)
                    .putStringSet(KEY_PASSWORD_IDS, next)
                commitOrRestore(editor, snapshot, "Could not save the encrypted password.")
            }
            return VaultCredentialSummary(id, cleanLabel, VaultCredentialKind.PASSWORD, createdAt)
        } finally {
            password.fill('\u0000')
            secretBytes?.fill(0)
            envelope?.fill(0)
        }
    }

    /** Supplies a short-lived char array to the caller and clears it immediately afterwards. */
    fun <T> usePassword(id: String, block: (CharArray) -> T): T = session.withMasterKey { masterKey ->
        require(validId(id)) { "Invalid credential identifier." }
        val encoded = preferences.getString(passwordBlobKey(id), null)
            ?: throw IllegalArgumentException("The selected password credential does not exist.")
        val envelope = decode(encoded)
        var clearBytes: ByteArray? = null
        var clearChars: CharArray? = null
        try {
            clearBytes = decrypt(masterKey, envelope, aad("password", id))
            val decoded = StandardCharsets.UTF_8.decode(java.nio.ByteBuffer.wrap(clearBytes))
            clearChars = CharArray(decoded.remaining()).also(decoded::get)
            block(clearChars)
        } finally {
            envelope.fill(0)
            clearBytes?.fill(0)
            clearChars?.fill('\u0000')
        }
    }

    fun deletePassword(id: String) = session.withMasterKey {
        synchronized(storeLock) {
            require(validId(id)) { "Invalid credential identifier." }
            check(listIdentities().none {
                it.credentialKind == VaultCredentialKind.PASSWORD && it.credentialId == id
            }) { "This password is assigned to an identity. Remove or change that identity first." }
            val ids = preferences.getStringSet(KEY_PASSWORD_IDS, emptySet()).orEmpty().toMutableSet()
            check(ids.remove(id)) { "The selected password credential does not exist." }
            val keys = arrayOf(passwordBlobKey(id), passwordLabelKey(id), passwordCreatedKey(id), KEY_PASSWORD_IDS)
            val snapshot = snapshotPreferences(*keys)
            val editor = preferences.edit()
                .remove(passwordBlobKey(id))
                .remove(passwordLabelKey(id))
                .remove(passwordCreatedKey(id))
                .putStringSet(KEY_PASSWORD_IDS, ids)
            commitOrRestore(editor, snapshot, "Could not delete the password credential.")
        }
    }

    /** Deletes a saved password and every identity that explicitly references it. */
    fun deletePasswordAndIdentities(id: String): List<String> = session.withMasterKey {
        synchronized(storeLock) {
            require(validId(id)) { "Invalid credential identifier." }
            val passwordIds = preferences.getStringSet(KEY_PASSWORD_IDS, emptySet()).orEmpty().toMutableSet()
            check(passwordIds.remove(id)) { "The selected password credential does not exist." }
            val identities = listIdentities().filter {
                it.credentialKind == VaultCredentialKind.PASSWORD && it.credentialId == id
            }
            val identityIds = preferences.getStringSet(KEY_IDENTITY_IDS, emptySet()).orEmpty().toMutableSet()
            identities.forEach { identity ->
                check(identityIds.remove(identity.id)) { "An assigned identity changed during deletion. Refresh and retry." }
            }
            val keys = buildList {
                add(passwordBlobKey(id)); add(passwordLabelKey(id)); add(passwordCreatedKey(id)); add(KEY_PASSWORD_IDS)
                add(KEY_IDENTITY_IDS)
                identities.forEach { add(identityBlobKey(it.id)); add(identityCreatedKey(it.id)) }
            }.toTypedArray()
            val snapshot = snapshotPreferences(*keys)
            val editor = preferences.edit()
                .remove(passwordBlobKey(id))
                .remove(passwordLabelKey(id))
                .remove(passwordCreatedKey(id))
                .putStringSet(KEY_PASSWORD_IDS, passwordIds)
                .putStringSet(KEY_IDENTITY_IDS, identityIds)
            identities.forEach { identity ->
                editor.remove(identityBlobKey(identity.id)).remove(identityCreatedKey(identity.id))
            }
            commitOrRestore(editor, snapshot, "Could not delete the password and its assigned identities.")
            identities.map { it.id }
        }
    }

    fun addExternalReference(
        label: String,
        kind: VaultCredentialKind,
        reference: String,
    ): VaultCredentialSummary {
        require(kind == VaultCredentialKind.FIDO2_REFERENCE || kind == VaultCredentialKind.PIV_REFERENCE) {
            "Only external authenticator references can use this operation."
        }
        val cleanLabel = validateLabel(label)
        require(reference.isNotBlank() && reference.length <= MAX_REFERENCE_LENGTH) {
            "External authenticator reference is empty or too long."
        }
        val id = UUID.randomUUID().toString()
        val createdAt = System.currentTimeMillis()
        val payload = encodeExternalReference(cleanLabel, reference)
        var envelope: ByteArray? = null
        try {
            envelope = session.withMasterKey { masterKey -> encrypt(masterKey, payload, aad(kind.name, id)) }
            synchronized(storeLock) {
                val ids = preferences.getStringSet(KEY_EXTERNAL_IDS, emptySet()).orEmpty().toMutableSet()
                ids.add(id)
                val keys = arrayOf(externalBlobKey(id), externalKindKey(id), externalCreatedKey(id), KEY_EXTERNAL_IDS)
                val snapshot = snapshotPreferences(*keys)
                val editor = preferences.edit()
                    .putString(externalBlobKey(id), encode(envelope!!))
                    .putString(externalKindKey(id), kind.name)
                    .putLong(externalCreatedKey(id), createdAt)
                    .putStringSet(KEY_EXTERNAL_IDS, ids)
                commitOrRestore(editor, snapshot, "Could not save the external authenticator reference.")
            }
            return VaultCredentialSummary(id, cleanLabel, kind, createdAt)
        } finally {
            payload.fill(0)
            envelope?.fill(0)
        }
    }

    fun listExternalReferences(): List<VaultCredentialSummary> = session.withMasterKey { masterKey ->
        val ids = preferences.getStringSet(KEY_EXTERNAL_IDS, emptySet()).orEmpty()
        ids.mapNotNull { id ->
            val kind = preferences.getString(externalKindKey(id), null)
                ?.let { runCatching { VaultCredentialKind.valueOf(it) }.getOrNull() }
                ?: return@mapNotNull null
            if (kind != VaultCredentialKind.FIDO2_REFERENCE && kind != VaultCredentialKind.PIV_REFERENCE) {
                return@mapNotNull null
            }
            val envelope = preferences.getString(externalBlobKey(id), null)?.let(::decode)
                ?: return@mapNotNull null
            var payload: ByteArray? = null
            try {
                payload = decrypt(masterKey, envelope, aad(kind.name, id))
                val (label, _) = decodeExternalReference(payload!!)
                VaultCredentialSummary(
                    id,
                    label,
                    kind,
                    preferences.getLong(externalCreatedKey(id), 0L),
                )
            } finally {
                envelope.fill(0)
                payload?.fill(0)
            }
        }
    }

    /**
     * Supplies an external authenticator reference as a short-lived character array.
     * The callback must not retain it; the array is cleared immediately after the callback returns.
     */
    fun <T> useExternalReference(
        id: String,
        expectedKind: VaultCredentialKind,
        block: (CharArray) -> T,
    ): T = session.withMasterKey { masterKey ->
        synchronized(storeLock) {
        require(validId(id)) { "Invalid external credential identifier." }
        require(
            expectedKind == VaultCredentialKind.FIDO2_REFERENCE ||
                expectedKind == VaultCredentialKind.PIV_REFERENCE,
        ) { "Only external authenticator references can use this operation." }
        val kind = preferences.getString(externalKindKey(id), null)
            ?.let { runCatching { VaultCredentialKind.valueOf(it) }.getOrNull() }
            ?: throw IllegalArgumentException("The external credential reference does not exist.")
        require(kind == expectedKind) { "The selected external credential has a different authenticator type." }
        val encoded = preferences.getString(externalBlobKey(id), null)
            ?: throw IllegalArgumentException("The external credential reference does not exist.")
        val envelope = decode(encoded)
        val payload = decrypt(masterKey, envelope, aad(kind.name, id))
        try {
            val (_, reference) = decodeExternalReference(payload)
            val referenceChars = reference.toCharArray()
            try {
                block(referenceChars)
            } finally {
                referenceChars.fill('\u0000')
            }
        } finally {
            envelope.fill(0)
            payload.fill(0)
        }
        }
    }

    /** Loads a FIDO2 reference for one signing operation. The caller must clear its handle. */
    fun loadFido2Credential(id: String): Fido2CredentialReference =
        useExternalReference(id, VaultCredentialKind.FIDO2_REFERENCE) { encoded ->
            Fido2CredentialReferenceCodec.decode(encoded)
        }

    fun deleteExternalReference(id: String) = session.withMasterKey {
        synchronized(storeLock) {
            require(validId(id)) { "Invalid external credential identifier." }
            val kind = preferences.getString(externalKindKey(id), null)
                ?.let { runCatching { VaultCredentialKind.valueOf(it) }.getOrNull() }
                ?: throw IllegalArgumentException("The external credential reference does not exist.")
            check(kind == VaultCredentialKind.FIDO2_REFERENCE || kind == VaultCredentialKind.PIV_REFERENCE) {
                "The selected credential is not an external authenticator reference."
            }
            check(listIdentities().none { it.credentialKind == kind && it.credentialId == id }) {
                "This authenticator reference is assigned to an identity. Remove or change that identity first."
            }
            val ids = preferences.getStringSet(KEY_EXTERNAL_IDS, emptySet()).orEmpty().toMutableSet()
            val previousBlob = preferences.getString(externalBlobKey(id), null)
            val previousKind = preferences.getString(externalKindKey(id), null)
            val previousCreated = preferences.getLong(externalCreatedKey(id), 0L)
            check(ids.remove(id)) { "The selected external credential reference does not exist." }
            if (!preferences.edit()
                .remove(externalBlobKey(id))
                .remove(externalKindKey(id))
                .remove(externalCreatedKey(id))
                .putStringSet(KEY_EXTERNAL_IDS, ids)
                .commit()
            ) {
                val rollback = preferences.edit().putStringSet(KEY_EXTERNAL_IDS, ids + id)
                if (previousBlob != null) rollback.putString(externalBlobKey(id), previousBlob)
                if (previousKind != null) rollback.putString(externalKindKey(id), previousKind)
                rollback.putLong(externalCreatedKey(id), previousCreated)
                check(rollback.commit()) { "External-reference deletion failed and its rollback also failed." }
                error("Could not delete the external authenticator reference.")
            }
        }
    }



    fun listIdentities(): List<VaultIdentitySummary> = session.withMasterKey { masterKey ->
        val ids = preferences.getStringSet(KEY_IDENTITY_IDS, emptySet()).orEmpty()
        ids.mapNotNull { id ->
            val envelope = preferences.getString(identityBlobKey(id), null)?.let(::decode)
                ?: return@mapNotNull null
            var payload: ByteArray? = null
            try {
                payload = decrypt(masterKey, envelope, aad("identity", id))
                val identity = decodeIdentity(id, payload!!)
                identity.copy(createdAtMillis = preferences.getLong(identityCreatedKey(id), 0L))
            } finally {
                envelope.fill(0)
                payload?.fill(0)
            }
        }
    }

    fun isCredentialReferenced(kind: VaultCredentialKind, credentialId: String): Boolean =
        session.withMasterKey {
            synchronized(storeLock) {
                listIdentities().any { it.credentialKind == kind && it.credentialId == credentialId }
            }
        }



    fun createIdentity(
        label: String,
        credentialId: String,
        credentialKind: VaultCredentialKind,
        keyVault: SshKeyVault,
    ): VaultIdentitySummary = session.withMasterKey { masterKey ->
        synchronized(storeLock) {
            val cleanLabel = validateLabel(label)
            val validCredentialId = if (credentialKind == VaultCredentialKind.TAILSCALE_SSH) {
                credentialId == TAILSCALE_SSH_CREDENTIAL_ID
            } else validId(credentialId)
            require(validCredentialId) { "Invalid credential identifier." }
            val exists = when (credentialKind) {
                VaultCredentialKind.SSH_KEY -> keyVault.containsKey(credentialId)
                VaultCredentialKind.PASSWORD -> preferences.getString(passwordBlobKey(credentialId), null) != null
                VaultCredentialKind.FIDO2_REFERENCE, VaultCredentialKind.PIV_REFERENCE ->
                    preferences.getString(externalBlobKey(credentialId), null) != null &&
                        preferences.getString(externalKindKey(credentialId), null) == credentialKind.name
                VaultCredentialKind.TAILSCALE_SSH -> credentialId == TAILSCALE_SSH_CREDENTIAL_ID
            }
            require(exists) { "Choose an existing credential from this profile's vault." }

            val id = UUID.randomUUID().toString()
            val createdAt = System.currentTimeMillis()
            if (credentialKind == VaultCredentialKind.TAILSCALE_SSH) {
                check(preferences.getString(passwordBlobKey(credentialId), null) == null) {
                    "The reserved Tailscale identity identifier is already used by a saved password."
                }
            }
            val payload = encodeIdentity(cleanLabel, credentialId, credentialKind)
            var envelope: ByteArray? = null
            try {
                envelope = encrypt(masterKey, payload, aad("identity", id))
                val ids = preferences.getStringSet(KEY_IDENTITY_IDS, emptySet()).orEmpty().toMutableSet()
                ids.add(id)
                val keys = arrayOf(identityBlobKey(id), identityCreatedKey(id), KEY_IDENTITY_IDS)
                val snapshot = snapshotPreferences(*keys)
                val editor = preferences.edit()
                    .putString(identityBlobKey(id), encode(envelope))
                    .putLong(identityCreatedKey(id), createdAt)
                    .putStringSet(KEY_IDENTITY_IDS, ids)
                commitOrRestore(editor, snapshot, "Could not save the identity.")
                VaultIdentitySummary(id, cleanLabel, credentialId, credentialKind, createdAt)
            } finally {
                payload.fill(0)
                envelope?.fill(0)
            }
        }
    }



    fun deleteIdentity(id: String) {
        session.requireUnlocked()
        require(validId(id)) { "Invalid identity identifier." }
        synchronized(storeLock) {
            val ids = preferences.getStringSet(KEY_IDENTITY_IDS, emptySet()).orEmpty().toMutableSet()
            check(ids.remove(id)) { "The selected identity does not exist." }
            val keys = arrayOf(identityBlobKey(id), identityCreatedKey(id), KEY_IDENTITY_IDS)
            val snapshot = snapshotPreferences(*keys)
            val editor = preferences.edit()
                .remove(identityBlobKey(id))
                .remove(identityCreatedKey(id))
                .putStringSet(KEY_IDENTITY_IDS, ids)
            commitOrRestore(editor, snapshot, "Could not delete the identity.")
        }
    }

    private fun snapshotPreferences(vararg keys: String): Map<String, Any?> =
        keys.associateWith { preferences.all[it] }

    private fun commitOrRestore(
        editor: SharedPreferences.Editor,
        previous: Map<String, Any?>,
        failureMessage: String,
    ) {
        if (editor.commit()) return
        val rollback = preferences.edit()
        previous.forEach { (key, value) ->
            when (value) {
                null -> rollback.remove(key)
                is String -> rollback.putString(key, value)
                is Boolean -> rollback.putBoolean(key, value)
                is Int -> rollback.putInt(key, value)
                is Long -> rollback.putLong(key, value)
                is Float -> rollback.putFloat(key, value)
                is Set<*> -> rollback.putStringSet(key, value.filterIsInstance<String>().toSet())
                else -> error("Unsupported SharedPreferences value while restoring $key.")
            }
        }
        check(rollback.commit()) { "$failureMessage In-memory rollback also failed." }
        error("$failureMessage Previous credential state was restored.")
    }

    private fun listCredentialSummaries(idsKey: String, kind: VaultCredentialKind): List<VaultCredentialSummary> {
        val ids = preferences.getStringSet(idsKey, emptySet()).orEmpty()
        return ids.mapNotNull { id ->
            val label = preferences.getString(passwordLabelKey(id), null) ?: return@mapNotNull null
            VaultCredentialSummary(id, label, kind, preferences.getLong(passwordCreatedKey(id), 0L))
        }.sortedByDescending { it.createdAtMillis }
    }

    private fun encrypt(masterKey: ByteArray, plain: ByteArray, associatedData: ByteArray): ByteArray {
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, SecretKeySpec(masterKey, "AES"))
        cipher.updateAAD(associatedData)
        val ciphertext = cipher.doFinal(plain)
        return try {
            ByteArray(cipher.iv.size + ciphertext.size).also {
                cipher.iv.copyInto(it)
                ciphertext.copyInto(it, cipher.iv.size)
            }
        } finally {
            ciphertext.fill(0)
        }
    }

    private fun decrypt(masterKey: ByteArray, envelope: ByteArray, associatedData: ByteArray): ByteArray {
        require(envelope.size > GCM_IV_BYTES) { "Encrypted vault record is malformed." }
        val iv = envelope.copyOfRange(0, GCM_IV_BYTES)
        val ciphertext = envelope.copyOfRange(GCM_IV_BYTES, envelope.size)
        return try {
            Cipher.getInstance(TRANSFORMATION).run {
                init(Cipher.DECRYPT_MODE, SecretKeySpec(masterKey, "AES"), GCMParameterSpec(GCM_TAG_BITS, iv))
                updateAAD(associatedData)
                doFinal(ciphertext)
            }
        } finally {
            iv.fill(0)
            ciphertext.fill(0)
        }
    }

    private fun encodeIdentity(label: String, credentialId: String, kind: VaultCredentialKind): ByteArray =
        ByteArrayOutputStream().use { bytes ->
            DataOutputStream(bytes).use { out ->
                out.writeInt(RECORD_VERSION)
                out.writeUTF(label)
                out.writeUTF(credentialId)
                out.writeUTF(VaultIdentityKindCodec.storedKind(kind, credentialId).name)
            }
            bytes.toByteArray()
        }

    private fun decodeIdentity(id: String, payload: ByteArray): VaultIdentitySummary =
        DataInputStream(ByteArrayInputStream(payload)).use { input ->
            require(input.readInt() == RECORD_VERSION) { "Unsupported identity record version." }
            val label = input.readUTF()
            val credentialId = input.readUTF()
            val kind = VaultIdentityKindCodec.decodedKind(input.readUTF(), credentialId)
            val validCredentialId = if (kind == VaultCredentialKind.TAILSCALE_SSH) {
                credentialId == TAILSCALE_SSH_CREDENTIAL_ID
            } else validId(credentialId)
            require(validCredentialId && input.available() == 0) { "Identity record is malformed." }
            VaultIdentitySummary(id, label, credentialId, kind, 0L)
        }

    private fun encodeExternalReference(label: String, reference: String): ByteArray =
        ByteArrayOutputStream().use { bytes ->
            DataOutputStream(bytes).use { out ->
                out.writeInt(RECORD_VERSION)
                out.writeUTF(label)
                out.writeUTF(reference)
            }
            bytes.toByteArray()
        }

    private fun decodeExternalReference(payload: ByteArray): Pair<String, String> =
        DataInputStream(ByteArrayInputStream(payload)).use { input ->
            require(input.readInt() == RECORD_VERSION) { "Unsupported external credential record version." }
            val label = input.readUTF()
            val reference = input.readUTF()
            require(reference.isNotBlank() && input.available() == 0) { "External credential record is malformed." }
            label to reference
        }

    private fun aad(kind: String, id: String): ByteArray =
        "ssh-vault-credential|$profileId|$kind|$id|v1".toByteArray(Charsets.UTF_8)

    private fun validateLabel(label: String): String = label.trim().also {
        require(it.isNotEmpty() && it.length <= MAX_LABEL_LENGTH && it.none(Char::isISOControl)) {
            "Credential names must contain 1–$MAX_LABEL_LENGTH printable characters."
        }
    }

    private fun validId(id: String): Boolean = id.matches(Regex("[0-9a-fA-F-]{36}"))
    private fun encode(bytes: ByteArray): String = java.util.Base64.getEncoder().encodeToString(bytes)
    private fun decode(value: String): ByteArray = java.util.Base64.getDecoder().decode(value)
    private fun passwordBlobKey(id: String) = "password.blob.$id"
    private fun passwordLabelKey(id: String) = "password.label.$id"
    private fun passwordCreatedKey(id: String) = "password.created.$id"
    private fun externalBlobKey(id: String) = "external.blob.$id"
    private fun externalKindKey(id: String) = "external.kind.$id"
    private fun externalCreatedKey(id: String) = "external.created.$id"
    private fun identityBlobKey(id: String) = "identity.blob.$id"
    private fun identityCreatedKey(id: String) = "identity.created.$id"

    private fun profileNamespace(value: String): String =
        java.security.MessageDigest.getInstance("SHA-256")
            .digest(value.toByteArray(Charsets.UTF_8))
            .take(12)
            .joinToString("") { "%02x".format(it) }

    companion object {
        private const val TRANSFORMATION = "AES/GCM/NoPadding"
        private const val GCM_IV_BYTES = 12
        private const val GCM_TAG_BITS = 128
        private const val RECORD_VERSION = 1
        private const val MAX_LABEL_LENGTH = 64
        private const val MAX_SECRET_CHARACTERS = 4096
        private const val MAX_REFERENCE_LENGTH = 1024
        private const val KEY_PASSWORD_IDS = "password.ids"
        private const val KEY_EXTERNAL_IDS = "external.ids"
        private const val KEY_IDENTITY_IDS = "identity.ids"
        private val storeLock = Any()
    }
}
