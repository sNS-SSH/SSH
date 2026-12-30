package com.surnameservers.ssh.security

import android.content.Context
import com.surnameservers.ssh.domain.ApprovalReason
import com.surnameservers.ssh.domain.HostKeyRecord
import com.surnameservers.ssh.domain.HostKeyRecordOrigin
import com.surnameservers.ssh.domain.HostKeyTrustDecision
import com.surnameservers.ssh.domain.HostKeyTrustPolicy
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.util.Locale
import java.util.UUID
import javax.crypto.Cipher
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

data class KnownHostEntry(
    val id: String,
    val record: HostKeyRecord,
    val createdAtMillis: Long,
    val previousFingerprints: List<Pair<String, String>>,
)

/** Persistent, encrypted known-host records. Imported fingerprints never become verified implicitly. */
class VaultKnownHostsStore(
    context: Context,
    private val profileId: String,
    private val session: VaultSession = VaultSessionRegistry.forProfile(profileId),
) {
    private val preferences = context.applicationContext.getSharedPreferences(
        "ssh_vault_known_hosts.${profileNamespace(profileId)}",
        Context.MODE_PRIVATE,
    )

    init {
        require(profileId.matches(Regex("[A-Za-z0-9_-]{1,64}"))) { "Invalid local profile identifier." }
    }

    fun list(): List<KnownHostEntry> = session.withMasterKey { masterKey ->
        preferences.getStringSet(KEY_IDS, emptySet()).orEmpty().map { id ->
            val encoded = preferences.getString(blobKey(id), null)
                ?: throw IllegalStateException("A known-host index entry has no encrypted record.")
            val envelope = decode(encoded)
            var payload: ByteArray? = null
            try {
                payload = decrypt(masterKey, envelope, aad(id))
                decodeEntry(id, payload!!)
            } finally {
                envelope.fill(0)
                payload?.fill(0)
            }
        }.sortedBy { it.record.hostIdentity }
    }

    fun evaluate(
        hostIdentity: String,
        observedAlgorithm: String,
        observedFingerprintSha256: String,
    ): HostKeyTrustDecision = session.withMasterKey {
        synchronized(storeLock) {
            val host = normalizeHostIdentity(hostIdentity)
            validateAlgorithm(observedAlgorithm)
            validateFingerprint(observedFingerprintSha256)
            val existing = list().firstOrNull { it.record.hostIdentity == host }?.record
            HostKeyTrustPolicy.evaluate(existing, host, observedAlgorithm, observedFingerprintSha256)
        }
    }

    fun importUnverified(
        hostIdentity: String,
        algorithm: String,
        fingerprintSha256: String,
    ): KnownHostEntry = session.withMasterKey {
        synchronized(storeLock) {
            val host = normalizeHostIdentity(hostIdentity)
            validateAlgorithm(algorithm)
            validateFingerprint(fingerprintSha256)
            val existing = list().firstOrNull { it.record.hostIdentity == host }
            if (existing != null) {
                require(
                    existing.record.algorithm == algorithm &&
                        existing.record.fingerprintSha256 == fingerprintSha256 &&
                        existing.record.origin == HostKeyRecordOrigin.IMPORTED_UNVERIFIED,
                ) { "A known-host record already exists. Use explicit verification or changed-key replacement." }
                existing
            } else {
                save(
                    id = UUID.randomUUID().toString(),
                    record = HostKeyRecord(host, algorithm, fingerprintSha256, HostKeyRecordOrigin.IMPORTED_UNVERIFIED),
                    createdAtMillis = System.currentTimeMillis(),
                    history = emptyList(),
                )
            }
        }
    }

    fun markVerified(
        hostIdentity: String,
        algorithm: String,
        fingerprintSha256: String,
        userConfirmedOutOfBandComparison: Boolean,
    ): KnownHostEntry = session.withMasterKey {
        synchronized(storeLock) {
            require(userConfirmedOutOfBandComparison) {
                "Verify the fingerprint through a trusted independent channel before marking it verified."
            }
            val host = normalizeHostIdentity(hostIdentity)
            validateAlgorithm(algorithm)
            validateFingerprint(fingerprintSha256)
            val existing = list().firstOrNull { it.record.hostIdentity == host }
            if (existing != null) {
                require(
                    existing.record.algorithm == algorithm &&
                        existing.record.fingerprintSha256 == fingerprintSha256,
                ) {
                    "The fingerprint differs from the saved record. Changed keys require the separate replacement action."
                }
                if (existing.record.origin == HostKeyRecordOrigin.VERIFIED_ON_DEVICE) {
                    existing
                } else {
                    save(
                        existing.id,
                        existing.record.copy(origin = HostKeyRecordOrigin.VERIFIED_ON_DEVICE),
                        existing.createdAtMillis,
                        existing.previousFingerprints,
                    )
                }
            } else {
                save(
                    UUID.randomUUID().toString(),
                    HostKeyRecord(host, algorithm, fingerprintSha256, HostKeyRecordOrigin.VERIFIED_ON_DEVICE),
                    System.currentTimeMillis(),
                    emptyList(),
                )
            }
        }
    }

    fun replaceChangedKey(
        hostIdentity: String,
        algorithm: String,
        newFingerprintSha256: String,
        userConfirmedOutOfBandComparison: Boolean,
    ): KnownHostEntry = session.withMasterKey {
        synchronized(storeLock) {
            require(userConfirmedOutOfBandComparison) {
                "Verify the new fingerprint through a trusted independent channel before replacing a host key."
            }
            val host = normalizeHostIdentity(hostIdentity)
            validateAlgorithm(algorithm)
            validateFingerprint(newFingerprintSha256)
            val existing = list().firstOrNull { it.record.hostIdentity == host }
                ?: throw IllegalArgumentException("There is no existing host key to replace.")
            require(
                existing.record.algorithm != algorithm ||
                    existing.record.fingerprintSha256 != newFingerprintSha256,
            ) { "The supplied fingerprint matches the existing record; no replacement is needed." }
            val history = (existing.previousFingerprints + (
                existing.record.algorithm to existing.record.fingerprintSha256
            )).takeLast(MAX_HISTORY_ENTRIES)
            save(
                existing.id,
                HostKeyRecord(host, algorithm, newFingerprintSha256, HostKeyRecordOrigin.VERIFIED_ON_DEVICE),
                existing.createdAtMillis,
                history,
            )
        }
    }

    fun delete(id: String) = session.withMasterKey {
        synchronized(storeLock) {
            require(validId(id)) { "Invalid known-host identifier." }
            val ids = preferences.getStringSet(KEY_IDS, emptySet()).orEmpty().toMutableSet()
            val previous = preferences.getString(blobKey(id), null)
            check(ids.remove(id)) { "The selected known-host record does not exist." }
            if (!preferences.edit().remove(blobKey(id)).putStringSet(KEY_IDS, ids).commit()) {
                val rollback = preferences.edit().putStringSet(KEY_IDS, ids + id)
                if (previous == null) rollback.remove(blobKey(id)) else rollback.putString(blobKey(id), previous)
                check(rollback.commit()) { "Known-host deletion failed and its rollback also failed." }
                error("Could not persist known-host deletion.")
            }
        }
    }

    private fun save(
        id: String,
        record: HostKeyRecord,
        createdAtMillis: Long,
        history: List<Pair<String, String>>,
    ): KnownHostEntry = session.withMasterKey { masterKey ->
        val payload = encodeEntry(record, createdAtMillis, history)
        var envelope: ByteArray? = null
        try {
            envelope = encrypt(masterKey, payload, aad(id))
            synchronized(storeLock) {
                val previousIds = preferences.getStringSet(KEY_IDS, emptySet()).orEmpty().toMutableSet()
                val nextIds = previousIds.toMutableSet().apply { add(id) }
                val previousBlob = preferences.getString(blobKey(id), null)
                val editor = preferences.edit()
                    .putString(blobKey(id), encode(envelope!!))
                    .putStringSet(KEY_IDS, nextIds)
                if (!editor.commit()) {
                    val rollback = preferences.edit().putStringSet(KEY_IDS, previousIds)
                    if (previousBlob == null) rollback.remove(blobKey(id)) else rollback.putString(blobKey(id), previousBlob)
                    check(rollback.commit()) { "Known-host save failed and its rollback also failed." }
                    error("Could not save the encrypted known-host record.")
                }
            }
            KnownHostEntry(id, record, createdAtMillis, history)
        } finally {
            payload.fill(0)
            envelope?.fill(0)
        }
    }

    private fun encodeEntry(
        record: HostKeyRecord,
        createdAtMillis: Long,
        history: List<Pair<String, String>>,
    ): ByteArray = ByteArrayOutputStream().use { bytes ->
        DataOutputStream(bytes).use { out ->
            out.writeInt(RECORD_VERSION)
            out.writeUTF(record.hostIdentity)
            out.writeUTF(record.algorithm)
            out.writeUTF(record.fingerprintSha256)
            out.writeUTF(record.origin.name)
            out.writeLong(createdAtMillis)
            out.writeInt(history.size)
            history.forEach { (algorithm, fingerprint) ->
                out.writeUTF(algorithm)
                out.writeUTF(fingerprint)
            }
        }
        bytes.toByteArray()
    }

    private fun decodeEntry(id: String, payload: ByteArray): KnownHostEntry =
        DataInputStream(ByteArrayInputStream(payload)).use { input ->
            require(input.readInt() == RECORD_VERSION) { "Unsupported known-host record version." }
            val host = normalizeHostIdentity(input.readUTF())
            val algorithm = input.readUTF().also(::validateAlgorithm)
            val fingerprint = input.readUTF().also(::validateFingerprint)
            val origin = HostKeyRecordOrigin.valueOf(input.readUTF())
            val createdAt = input.readLong()
            val count = input.readInt()
            require(count in 0..MAX_HISTORY_ENTRIES) { "Known-host fingerprint history is malformed." }
            val history = List(count) {
                val previousAlgorithm = input.readUTF().also(::validateAlgorithm)
                val previousFingerprint = input.readUTF().also(::validateFingerprint)
                previousAlgorithm to previousFingerprint
            }
            require(input.available() == 0) { "Known-host record has unexpected trailing data." }
            KnownHostEntry(id, HostKeyRecord(host, algorithm, fingerprint, origin), createdAt, history)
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
        require(envelope.size > GCM_IV_BYTES) { "Encrypted known-host record is malformed." }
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

    private fun normalizeHostIdentity(value: String): String = canonicalHostIdentity(value)

    private fun validateAlgorithm(value: String) {
        require(value.matches(Regex("[A-Za-z0-9@._+-]{1,128}"))) { "Invalid SSH host-key algorithm." }
    }

    private fun validateFingerprint(value: String) {
        require(value.matches(Regex("SHA256:[A-Za-z0-9+/]{43}"))) { "Enter a valid SHA-256 OpenSSH fingerprint." }
    }

    private fun aad(id: String): ByteArray =
        "ssh-vault-known-host|$profileId|$id|v1".toByteArray(Charsets.UTF_8)

    private fun blobKey(id: String) = "known_host.blob.$id"
    private fun encode(bytes: ByteArray): String = java.util.Base64.getEncoder().encodeToString(bytes)
    private fun decode(value: String): ByteArray = java.util.Base64.getDecoder().decode(value)
    private fun validId(id: String): Boolean = id.matches(Regex("[0-9a-fA-F-]{36}"))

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
        private const val MAX_HISTORY_ENTRIES = 20
        private const val MAX_HOST_IDENTITY_LENGTH = 255
        private const val KEY_IDS = "known_host.ids"
        private val storeLock = Any()

        /**
         * Canonical form shared by imported fingerprints and live SSH host-key callbacks:
         * default-port identities use the bare host; non-default ports use [host]:port.
         */
        fun canonicalHostIdentity(value: String): String {
            val raw = value.trim().lowercase(Locale.ROOT)
            require(raw.isNotEmpty() && raw.none(Char::isISOControl)) {
                "Host identity must contain printable characters."
            }

            val host: String
            val port: Int?
            if (raw.startsWith("[")) {
                val closingBracket = raw.indexOf(']')
                require(closingBracket > 1) {
                    "Use [IPv6] or [host]:port for bracketed host identities."
                }
                host = raw.substring(1, closingBracket)
                val suffix = raw.substring(closingBracket + 1)
                if (suffix.isEmpty()) {
                    port = null
                } else {
                    require(suffix.startsWith(":")) {
                        "Use [IPv6] or [host]:port for bracketed host identities."
                    }
                    val portText = suffix.substring(1)
                    require(portText.isNotEmpty() && portText.all(Char::isDigit)) {
                        "Host port must be a number."
                    }
                    port = portText.toIntOrNull()
                    require(port != null) { "Host port must be a number." }
                }
            } else if (raw.count { it == ':' } == 1) {
                val portText = raw.substringAfterLast(':')
                require(portText.isNotEmpty() && portText.all(Char::isDigit)) {
                    "Use [IPv6] when an IPv6 address includes an explicit port."
                }
                host = raw.substringBeforeLast(':')
                port = portText.toIntOrNull()
                require(port != null) { "Host port must be a number." }
            } else {
                // Multiple unbracketed colons are an IPv6 literal, not an unambiguous host:port pair.
                host = raw
                port = null
            }

            require(host.isNotEmpty() && host.length <= MAX_HOST_IDENTITY_LENGTH &&
                host.none { it == '[' || it == ']' || it.isWhitespace() || it.isISOControl() }) {
                "Host identity must contain a valid hostname or IP address."
            }
            if (port != null) require(port in 1..65535) { "Host port must be between 1 and 65535." }

            val canonical = if (port == null || port == 22) host else "[$host]:$port"
            require(canonical.length <= MAX_HOST_IDENTITY_LENGTH) {
                "Host identity must contain 1–$MAX_HOST_IDENTITY_LENGTH printable characters."
            }
            return canonical
        }

        fun canonicalHostIdentity(host: String, port: Int): String {
            require(port in 1..65535) { "Host port must be between 1 and 65535." }
            val unwrappedHost = host.trim().removePrefix("[").removeSuffix("]")
            val identity = if (port == 22) unwrappedHost else "[$unwrappedHost]:$port"
            return canonicalHostIdentity(identity)
        }
    }
}
