package com.surnameservers.ssh.security

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import java.nio.ByteBuffer
import java.security.KeyFactory
import java.security.KeyPairGenerator
import java.security.KeyStore
import java.security.SecureRandom
import java.security.Signature
import java.security.spec.PKCS8EncodedKeySpec
import java.security.spec.X509EncodedKeySpec
import java.util.UUID
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.SecretKeySpec
import javax.crypto.spec.GCMParameterSpec
import org.bouncycastle.jce.provider.BouncyCastleProvider
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Profile-scoped encrypted SSH key-record store.
 *
 * Current records are AES-GCM encrypted with the vault master key and require an unlocked
 * VaultSession. Legacy v1 records remain encrypted with the original Android Keystore alias
 * until they are migrated after successful vault authentication. Device hardware-backing
 * describes only the separate key protecting the vault hierarchy, never the SSH keypair.
 * Do not connect this signing API to the production SSH engine until protocol-specific
 * signature framing, host-trust integration, and negative-path tests are complete.
 */
class SshKeyVault(context: Context, profileId: String = DEFAULT_PROFILE_ID) {
    private val normalizedProfileId = profileId.also {
        require(it.matches(Regex("[A-Za-z0-9_-]{1,64}"))) { "Invalid local profile identifier." }
    }
    private val session = VaultSessionRegistry.forProfile(normalizedProfileId)
    private val keyManager = VaultKeyManager(context.applicationContext, normalizedProfileId, session)
    private val credentialStore = VaultCredentialStore(context.applicationContext, normalizedProfileId, session)
    private val preferences = context.applicationContext.getSharedPreferences(
        if (normalizedProfileId == DEFAULT_PROFILE_ID) PREFERENCES else "$PREFERENCES.$normalizedProfileId",
        Context.MODE_PRIVATE,
    )
    // Preserve the original default-profile alias so existing encrypted keys remain readable.
    // Every additional profile receives an independent Android Keystore wrapping key.
    private val wrappingKeyAlias = if (normalizedProfileId == DEFAULT_PROFILE_ID) {
        DEFAULT_WRAPPING_KEY_ALIAS
    } else {
        "ssh.keyvault.${profileNamespace(normalizedProfileId)}.v1"
    }

    val revision: StateFlow<Long> = inventoryRevision.asStateFlow()

    data class KeySummary(
        val id: String,
        val label: String,
        val publicKey: String,
        val fingerprint: String,
        val createdAtMillis: Long,
        val wrappingKeyHardwareBacked: Boolean,
        val wrappingKeyAvailable: Boolean = true,
        val algorithm: SshKeyType = SshKeyType.ED25519,
        val deviceAuthenticationKeyUsed: Boolean = false,
        val legacyEncryptedRecord: Boolean = false,
        val keySizeBits: Int = 0,
    )

    fun listKeys(): List<KeySummary> {
        val legacyWrappingKeyAvailable = runCatching { findExistingWrappingKeyOrNull() != null }.getOrDefault(false)
        val snapshots = synchronized(vaultLock) {
            preferences.getStringSet(KEY_IDS, emptySet()).orEmpty().mapNotNull { id ->
                val label = preferences.getString(labelKey(id), null) ?: return@mapNotNull null
                val publicKey = preferences.getString(publicKeyKey(id), null) ?: return@mapNotNull null
                val fingerprint = preferences.getString(fingerprintKey(id), null) ?: return@mapNotNull null
                val createdAt = preferences.getLong(createdKey(id), 0L)
                val algorithmId = preferences.getString(algorithmKey(id), SshKeyType.ED25519.id)
                    ?: SshKeyType.ED25519.id
                // A newer app may have written an algorithm this version does not know.
                // Skip only that record; one unknown key must not break the entire inventory.
                val algorithm = SshKeyType.findById(algorithmId) ?: return@mapNotNull null
                val recordVersion = preferences.getInt(encryptionVersionKey(id), LEGACY_RECORD_VERSION)
                KeySummary(
                    id, label, publicKey, fingerprint, createdAt, false,
                    wrappingKeyAvailable = if (recordVersion == LEGACY_RECORD_VERSION) {
                        legacyWrappingKeyAvailable
                    } else {
                        keyManager.isConfigured
                    },
                    algorithm = algorithm,
                    deviceAuthenticationKeyUsed = keyManager.protectionMode?.requiresDeviceAuthentication == true,
                    legacyEncryptedRecord = recordVersion == LEGACY_RECORD_VERSION,
                    keySizeBits = preferences.getInt(keySizeKey(id), algorithm.defaultKeySizeBits),
                )
            }
        }
        if (snapshots.isEmpty()) return emptyList()

        // Hardware backing describes the device-authentication key protecting the vault hierarchy,
        // never the master-key-encrypted record itself. Legacy v1 records instead depend on the
        // original Android Keystore alias, checked individually above.
        val securityLevel = keyManager.deviceKeySecurityLevel
        return snapshots.map { summary ->
            val legacyRecord = preferences.getInt(encryptionVersionKey(summary.id), LEGACY_RECORD_VERSION) == LEGACY_RECORD_VERSION
            summary.copy(
                wrappingKeyHardwareBacked = !legacyRecord && (
                    securityLevel == DeviceKeySecurityLevel.STRONGBOX ||
                        securityLevel == DeviceKeySecurityLevel.TRUSTED_ENVIRONMENT
                    ),
            )
        }.sortedByDescending { it.createdAtMillis }
    }

    fun containsKey(id: String): Boolean {
        if (!isValidId(id)) return false
        return preferences.getStringSet(KEY_IDS, emptySet()).orEmpty().contains(id) &&
            SshKeyType.findById(
                preferences.getString(algorithmKey(id), SshKeyType.ED25519.id) ?: SshKeyType.ED25519.id,
            ) != null
    }

    fun currentSessionGeneration(): Long = session.currentGeneration()

    fun generateEd25519(label: String): KeySummary =
        generateKey(label, SshKeyType.ED25519, acknowledgeLegacyRisk = false)

    /**
     * Generates a selected key type and stores its private material only as an encrypted record.
     * Legacy algorithms require explicit acknowledgement at the vault API boundary as well as UI.
     */
    fun generateKey(
        label: String,
        type: SshKeyType,
        acknowledgeLegacyRisk: Boolean = false,
        keySizeBits: Int? = null,
        comment: String = "",
        expectedSessionGeneration: Long? = null,
    ): KeySummary {
        require(!type.legacy || acknowledgeLegacyRisk) {
            "Legacy key generation requires explicit acknowledgement of its compatibility and security warning."
        }
        val normalizedLabel = validateLabel(label)
        val normalizedComment = validateComment(comment)
        val pair = try {
            type.generate(keySizeBits)
        } catch (error: Exception) {
            throw IllegalStateException("Could not generate ${type.title}.", error)
        }
        val privateBytes = pair.private.encoded
            ?: throw IllegalStateException("The cryptographic provider did not expose an encodable private key.")
        try {
            val publicLine = type.openSshPublicKey(pair, normalizedComment)
            val actualKeySizeBits = (pair.public as? java.security.interfaces.RSAPublicKey)
                ?.modulus?.bitLength() ?: type.defaultKeySizeBits
            return persist(
                normalizedLabel, privateBytes, publicLine, type, actualKeySizeBits,
                expectedSessionGeneration,
            )
        } finally {
            privateBytes.fill(0)
        }
    }

    /**
     * Imports a PKCS#8 Ed25519 private key and its matching single-line OpenSSH public key.
     * The pair is cryptographically checked before the encrypted record is committed.
     */
    fun importEd25519Pkcs8(label: String, privateKeyBytes: ByteArray, publicKeyDocument: String): KeySummary {
        val normalizedLabel = validateLabel(label)
        require(privateKeyBytes.isNotEmpty() && privateKeyBytes.size <= MAX_PRIVATE_KEY_BYTES) {
            "Private-key file is empty or too large."
        }
        val publicKey = Ed25519OpenSshCodec.parsePublicKey(publicKeyDocument)
        val derBytes = Ed25519OpenSshCodec.decodePkcs8(privateKeyBytes)
        try {
            val privateKey = try {
                KeyFactory.getInstance(ED25519, ED25519_PROVIDER)
                    .generatePrivate(PKCS8EncodedKeySpec(derBytes))
            } catch (error: Exception) {
                throw IllegalArgumentException(
                    "Unsupported private key. Choose an Ed25519 PKCS#8 PRIVATE KEY file.",
                    error,
                )
            }
            val publicKeyObject = KeyFactory.getInstance(ED25519, ED25519_PROVIDER)
                .generatePublic(X509EncodedKeySpec(Ed25519OpenSshCodec.x509EncodedPublicKey(publicKey.rawPublic)))
            verifyPair(privateKey, publicKeyObject)
            return persist(normalizedLabel, derBytes, publicKey.openSshLine, SshKeyType.ED25519, SshKeyType.ED25519.defaultKeySizeBits)
        } finally {
            derBytes.fill(0)
        }
    }

    /**
     * Supplies the selected key's decrypted PKCS#8 bytes to one synchronous authentication adapter.
     * The callback must not retain the input; the decrypted bytes are zeroed before this returns.
     */
    fun <T> usePrivateKey(id: String, block: (ByteArray) -> T): T = session.withMasterKey { masterKey ->
        synchronized(vaultLock) {
            require(isValidId(id)) { "Invalid key identifier." }
            val encoded = preferences.getString(privateBlobKey(id), null)
                ?: throw IllegalArgumentException("The selected SSH key does not exist.")
            val envelope = try {
                java.util.Base64.getDecoder().decode(encoded)
            } catch (error: IllegalArgumentException) {
                throw IllegalStateException("The encrypted SSH key record is corrupted.", error)
            }
            require(envelope.size > GCM_IV_BYTES) { "The encrypted SSH key record is malformed." }
            val algorithmId = preferences.getString(algorithmKey(id), SshKeyType.ED25519.id)
                ?: SshKeyType.ED25519.id
            val algorithm = SshKeyType.findById(algorithmId)
                ?: throw IllegalStateException("This key uses an SSH algorithm unsupported by this app version.")
            val recordVersion = preferences.getInt(encryptionVersionKey(id), LEGACY_RECORD_VERSION)
            check(recordVersion == LEGACY_RECORD_VERSION || recordVersion == CURRENT_RECORD_VERSION) {
                "This SSH key uses an unsupported encrypted-record version."
            }
            val wrappingKey = if (recordVersion == LEGACY_RECORD_VERSION) {
                findExistingWrappingKeyOrNull()
                    ?: throw IllegalStateException("The legacy Android Keystore wrapping key is unavailable.")
            } else {
                SecretKeySpec(masterKey, "AES")
            }
            val iv = envelope.copyOfRange(0, GCM_IV_BYTES)
            val ciphertext = envelope.copyOfRange(GCM_IV_BYTES, envelope.size)
            var privateBytes: ByteArray? = null
            try {
                val cipher = Cipher.getInstance(TRANSFORMATION)
                cipher.init(Cipher.DECRYPT_MODE, wrappingKey, GCMParameterSpec(GCM_TAG_BITS, iv))
                cipher.updateAAD(if (recordVersion == LEGACY_RECORD_VERSION) legacyAad(id, algorithm) else aad(id, algorithm))
                val decrypted = cipher.doFinal(ciphertext)
                privateBytes = decrypted
                block(decrypted)
            } catch (error: Exception) {
                throw IllegalStateException("Could not unlock the selected SSH key.", error)
            } finally {
                envelope.fill(0)
                iv.fill(0)
                ciphertext.fill(0)
                privateBytes?.fill(0)
            }
        }
    }

    /**
     * Produces a provider-format signature without returning private-key bytes to callers.
     * ECDSA and DSA signatures still require SSH-specific framing before protocol use.
     * This method is not yet authorized for production SSH-engine integration.
     */
    fun sign(id: String, payload: ByteArray): ByteArray = session.withMasterKey { masterKey ->
        synchronized(vaultLock) {
            require(isValidId(id)) { "Invalid key identifier." }
            val encodedEnvelope = preferences.getString(privateBlobKey(id), null)
                ?: throw IllegalArgumentException("The selected SSH key does not exist.")
            val envelope = try {
                java.util.Base64.getDecoder().decode(encodedEnvelope)
            } catch (error: IllegalArgumentException) {
                throw IllegalStateException("The encrypted SSH key record is corrupted.", error)
            }
            require(envelope.size > GCM_IV_BYTES) { "The encrypted SSH key record is malformed." }
            val algorithmId = preferences.getString(algorithmKey(id), SshKeyType.ED25519.id)
                ?: SshKeyType.ED25519.id
            val algorithm = SshKeyType.findById(algorithmId)
                ?: throw IllegalStateException("This key uses an SSH algorithm unsupported by this app version.")
            val recordVersion = preferences.getInt(encryptionVersionKey(id), LEGACY_RECORD_VERSION)
            check(recordVersion == LEGACY_RECORD_VERSION || recordVersion == CURRENT_RECORD_VERSION) {
                "This SSH key uses an unsupported encrypted-record version."
            }
            val wrappingKey = if (recordVersion == LEGACY_RECORD_VERSION) {
                findExistingWrappingKeyOrNull()
                    ?: throw IllegalStateException("The legacy Android Keystore wrapping key is unavailable.")
            } else {
                SecretKeySpec(masterKey, "AES")
            }
            val iv = envelope.copyOfRange(0, GCM_IV_BYTES)
            val ciphertext = envelope.copyOfRange(GCM_IV_BYTES, envelope.size)
            var privateBytes: ByteArray? = null
            try {
                val cipher = Cipher.getInstance(TRANSFORMATION)
                cipher.init(Cipher.DECRYPT_MODE, wrappingKey, GCMParameterSpec(GCM_TAG_BITS, iv))
                cipher.updateAAD(if (recordVersion == LEGACY_RECORD_VERSION) legacyAad(id, algorithm) else aad(id, algorithm))
                privateBytes = cipher.doFinal(ciphertext)
                val privateKeyFactory = KeyFactory.getInstance(algorithm.generator, ED25519_PROVIDER)
                val privateKey = privateKeyFactory.generatePrivate(PKCS8EncodedKeySpec(privateBytes))
                val signer = Signature.getInstance(algorithm.signature, ED25519_PROVIDER)
                signer.run {
                    initSign(privateKey)
                    update(payload)
                    sign()
                }
            } catch (error: Exception) {
                throw IllegalStateException("Could not unlock or use the selected SSH key.", error)
            } finally {
                envelope.fill(0)
                iv.fill(0)
                ciphertext.fill(0)
                privateBytes?.fill(0)
            }
        }
    }

    /**
     * Re-encrypts existing key records under the new vault master key after the first unlock.
     * Unknown future algorithms are left untouched and hidden from this app version; their
     * legacy wrapping key is retained so a newer version can migrate them later.
     */
    fun migrateLegacyRecordsIfNeeded(): List<String> = session.withMasterKey { masterKey ->
        synchronized(vaultLock) {
            val ids = preferences.getStringSet(KEY_IDS, emptySet()).orEmpty()
            val legacyIds = ids.filter { preferences.getInt(encryptionVersionKey(it), LEGACY_RECORD_VERSION) == LEGACY_RECORD_VERSION }
            if (legacyIds.isEmpty()) return@synchronized emptyList()

            val legacyKey = findExistingWrappingKeyOrNull()
            val editor = preferences.edit()
            val previousEnvelopes = linkedMapOf<String, String>()
            val failedLabels = mutableListOf<String>()
            var changed = false
            for (id in legacyIds) {
                val label = preferences.getString(labelKey(id), id) ?: id
                val algorithmId = preferences.getString(algorithmKey(id), SshKeyType.ED25519.id)
                    ?: SshKeyType.ED25519.id
                val algorithm = SshKeyType.findById(algorithmId) ?: continue
                val encoded = preferences.getString(privateBlobKey(id), null)
                if (encoded == null || legacyKey == null) {
                    failedLabels += label
                    continue
                }
                var envelope: ByteArray? = null
                var iv: ByteArray? = null
                var ciphertext: ByteArray? = null
                var privateBytes: ByteArray? = null
                var encrypted: ByteArray? = null
                var newEnvelope: ByteArray? = null
                try {
                    envelope = java.util.Base64.getDecoder().decode(encoded)
                    require(envelope.size > GCM_IV_BYTES) { "Legacy encrypted key record is malformed." }
                    iv = envelope.copyOfRange(0, GCM_IV_BYTES)
                    ciphertext = envelope.copyOfRange(GCM_IV_BYTES, envelope.size)

                    val decryptCipher = Cipher.getInstance(TRANSFORMATION)
                    decryptCipher.init(Cipher.DECRYPT_MODE, legacyKey, GCMParameterSpec(GCM_TAG_BITS, iv))
                    decryptCipher.updateAAD(legacyAad(id, algorithm))
                    privateBytes = decryptCipher.doFinal(ciphertext)

                    val encryptCipher = Cipher.getInstance(TRANSFORMATION)
                    encryptCipher.init(Cipher.ENCRYPT_MODE, SecretKeySpec(masterKey, "AES"))
                    encryptCipher.updateAAD(aad(id, algorithm))
                    encrypted = encryptCipher.doFinal(privateBytes)
                    newEnvelope = ByteArray(encryptCipher.iv.size + encrypted.size).also {
                        encryptCipher.iv.copyInto(it)
                        encrypted.copyInto(it, encryptCipher.iv.size)
                    }
                    previousEnvelopes[id] = encoded
                    editor.putString(privateBlobKey(id), java.util.Base64.getEncoder().encodeToString(newEnvelope))
                    editor.putInt(encryptionVersionKey(id), CURRENT_RECORD_VERSION)
                    changed = true
                } catch (_: Exception) {
                    // Preserve this legacy ciphertext and continue migrating independent records.
                    failedLabels += label
                } finally {
                    envelope?.fill(0)
                    iv?.fill(0)
                    ciphertext?.fill(0)
                    privateBytes?.fill(0)
                    encrypted?.fill(0)
                    newEnvelope?.fill(0)
                }
            }
            if (changed && !editor.commit()) {
                // SharedPreferences mutates its in-memory map even when commit() reports disk failure.
                val rollback = preferences.edit()
                previousEnvelopes.forEach { (id, oldEnvelope) ->
                    rollback.putString(privateBlobKey(id), oldEnvelope)
                    rollback.remove(encryptionVersionKey(id))
                }
                check(rollback.commit()) {
                    "Vault migration failed and its in-memory rollback also failed. Do not close the app; retry migration."
                }
                error("Could not commit the vault key migration. Original encrypted records were restored.")
            }
            val remainingLegacy = preferences.getStringSet(KEY_IDS, emptySet()).orEmpty().any {
                preferences.getInt(encryptionVersionKey(it), LEGACY_RECORD_VERSION) == LEGACY_RECORD_VERSION
            }
            if (!remainingLegacy) {
                runCatching {
                    KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }.deleteEntry(wrappingKeyAlias)
                }
            }
            failedLabels.distinct()
        }
    }

    fun deleteKey(id: String) = session.withMasterKey {
        synchronized(vaultLock) {
        require(isValidId(id)) { "Invalid key identifier." }
        check(!credentialStore.isCredentialReferenced(VaultCredentialKind.SSH_KEY, id)) {
            "This key is assigned to an identity. Remove or change that identity before deleting the key."
        }
        val previousIds = preferences.getStringSet(KEY_IDS, emptySet()).orEmpty().toMutableSet()
        val previousPrivate = preferences.getString(privateBlobKey(id), null)
        val previousLabel = preferences.getString(labelKey(id), null)
        val previousPublic = preferences.getString(publicKeyKey(id), null)
        val previousFingerprint = preferences.getString(fingerprintKey(id), null)
        val previousCreated = preferences.getLong(createdKey(id), 0L)
        val previousAlgorithm = preferences.getString(algorithmKey(id), null)
        val previousKeySizePresent = preferences.contains(keySizeKey(id))
        val previousKeySize = preferences.getInt(keySizeKey(id), 0)
        val previousEncryptionVersion = preferences.getInt(encryptionVersionKey(id), LEGACY_RECORD_VERSION)
        val remaining = previousIds.toMutableSet().apply { remove(id) }
        val saved = preferences.edit()
            .remove(privateBlobKey(id))
            .remove(labelKey(id))
            .remove(publicKeyKey(id))
            .remove(fingerprintKey(id))
            .remove(createdKey(id))
            .remove(algorithmKey(id))
            .remove(keySizeKey(id))
            .remove(encryptionVersionKey(id))
            .putStringSet(KEY_IDS, remaining)
            .commit()
        if (!saved) {
            // SharedPreferences applies failed commits to its in-memory map; restore the prior record.
            val rollback = preferences.edit()
                .putString(privateBlobKey(id), previousPrivate)
                .putString(labelKey(id), previousLabel)
                .putString(publicKeyKey(id), previousPublic)
                .putString(fingerprintKey(id), previousFingerprint)
                .putLong(createdKey(id), previousCreated)
                .putString(algorithmKey(id), previousAlgorithm)
                .putInt(encryptionVersionKey(id), previousEncryptionVersion)
                .putStringSet(KEY_IDS, previousIds)
            if (previousKeySizePresent) rollback.putInt(keySizeKey(id), previousKeySize)
            else rollback.remove(keySizeKey(id))
            check(rollback.commit()) { "Could not restore the saved SSH key metadata after a failed deletion." }
            inventoryRevision.value++
            error("Could not persist the key deletion. The saved key was restored in the local inventory.")
        }
        inventoryRevision.value++
        }
    }

    private fun persist(
        label: String,
        privateBytes: ByteArray,
        publicKey: String,
        algorithm: SshKeyType,
        keySizeBits: Int,
        expectedSessionGeneration: Long? = null,
    ): KeySummary = session.withMasterKey(expectedSessionGeneration) { masterKey ->
        synchronized(vaultLock) {
            val id = UUID.randomUUID().toString()
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(Cipher.ENCRYPT_MODE, SecretKeySpec(masterKey, "AES"))
            cipher.updateAAD(aad(id, algorithm))
            val encrypted = cipher.doFinal(privateBytes)
            val envelope = ByteArray(cipher.iv.size + encrypted.size).also {
                cipher.iv.copyInto(it)
                encrypted.copyInto(it, cipher.iv.size)
            }
            try {
                val fingerprint = sshPublicKeyFingerprint(publicKey)
                val createdAt = System.currentTimeMillis()
                val securityLevel = keyManager.deviceKeySecurityLevel
                val hardwareBacked = securityLevel == DeviceKeySecurityLevel.STRONGBOX ||
                    securityLevel == DeviceKeySecurityLevel.TRUSTED_ENVIRONMENT
                val previousIds = preferences.getStringSet(KEY_IDS, emptySet()).orEmpty().toMutableSet()
                val ids = previousIds.toMutableSet().apply { add(id) }
                val saved = preferences.edit()
                    .putString(privateBlobKey(id), java.util.Base64.getEncoder().encodeToString(envelope))
                    .putString(labelKey(id), label)
                    .putString(publicKeyKey(id), publicKey)
                    .putString(fingerprintKey(id), fingerprint)
                    .putLong(createdKey(id), createdAt)
                    .putString(algorithmKey(id), algorithm.id)
                    .putInt(keySizeKey(id), keySizeBits)
                    .putInt(encryptionVersionKey(id), CURRENT_RECORD_VERSION)
                    .putStringSet(KEY_IDS, ids)
                    .commit()
                if (!saved) {
                    preferences.edit()
                        .remove(privateBlobKey(id))
                        .remove(labelKey(id))
                        .remove(publicKeyKey(id))
                        .remove(fingerprintKey(id))
                        .remove(createdKey(id))
                        .remove(algorithmKey(id))
                        .remove(keySizeKey(id))
                        .remove(encryptionVersionKey(id))
                        .putStringSet(KEY_IDS, previousIds)
                        .commit()
                    inventoryRevision.value++
                    error("Could not save the encrypted SSH key.")
                }
                inventoryRevision.value++
                KeySummary(
                    id, label, publicKey, fingerprint, createdAt, hardwareBacked,
                    algorithm = algorithm,
                    deviceAuthenticationKeyUsed = keyManager.protectionMode?.requiresDeviceAuthentication == true,
                    keySizeBits = keySizeBits,
                )
            } finally {
                envelope.fill(0)
                encrypted.fill(0)
            }
        }
    }

    /**
     * The process-wide lock is shared by every vault instance in this process. It covers
     * Keystore alias creation and the complete SharedPreferences index read-modify-write.
     */
    private fun findExistingWrappingKeyOrNull(): SecretKey? {
        val keyStore = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
        val key = keyStore.getKey(wrappingKeyAlias, null) ?: return null
        return key as? SecretKey
            ?: throw IllegalStateException("The Android Keystore wrapping-key alias is not an AES secret key.")
    }

    private fun verifyPair(privateKey: java.security.PrivateKey, publicKey: java.security.PublicKey) {
        val challenge = ByteArray(32).also(SecureRandom()::nextBytes)
        try {
            val signature = Signature.getInstance(ED25519, ED25519_PROVIDER).run {
                initSign(privateKey)
                update(challenge)
                sign()
            }
            try {
                val verified = Signature.getInstance(ED25519, ED25519_PROVIDER).run {
                    initVerify(publicKey)
                    update(challenge)
                    verify(signature)
                }
                require(verified) { "The selected public and private keys do not match." }
            } finally {
                signature.fill(0)
            }
        } finally {
            challenge.fill(0)
        }
    }

    private fun validateLabel(value: String): String = value.trim().also {
        require(it.isNotEmpty() && it.length <= MAX_LABEL_LENGTH) {
            "Give this key a name of 1–$MAX_LABEL_LENGTH characters."
        }
    }

    private fun validateComment(value: String): String = value.trim().also {
        require(it.length <= MAX_COMMENT_LENGTH && it.none { Character.isISOControl(it) }) {
            "SSH key comments must contain at most $MAX_COMMENT_LENGTH printable characters."
        }
    }

    private fun legacyAad(id: String, algorithm: SshKeyType) =
        "$id|${if (algorithm == SshKeyType.ED25519) ED25519 else algorithm.id}".toByteArray(Charsets.UTF_8)

    private fun aad(id: String, algorithm: SshKeyType) =
        "ssh-key-record|$normalizedProfileId|$id|${algorithm.id}|v2".toByteArray(Charsets.UTF_8)
    private fun isValidId(id: String) = id.matches(Regex("[0-9a-fA-F-]{36}"))
    private fun privateBlobKey(id: String) = "private.$id"
    private fun labelKey(id: String) = "label.$id"
    private fun publicKeyKey(id: String) = "public.$id"
    private fun fingerprintKey(id: String) = "fingerprint.$id"
    private fun createdKey(id: String) = "created.$id"
    private fun algorithmKey(id: String) = "algorithm.$id"
    private fun keySizeKey(id: String) = "key_size_bits.$id"
    private fun encryptionVersionKey(id: String) = "encryption_version.$id"

    companion object {
        private const val PREFERENCES = "ssh_key_vault_metadata"
        private const val DEFAULT_PROFILE_ID = "default"
        private fun profileNamespace(profileId: String): String =
            java.security.MessageDigest.getInstance("SHA-256")
                .digest(profileId.toByteArray(Charsets.UTF_8))
                .take(12)
                .joinToString("") { "%02x".format(it) }
        private const val KEY_IDS = "key_ids"
        private const val LEGACY_RECORD_VERSION = 1
        private const val CURRENT_RECORD_VERSION = 2
        private const val ANDROID_KEYSTORE = "AndroidKeyStore"
        private const val DEFAULT_WRAPPING_KEY_ALIAS = "ssh.keyvault.aes.v1"
        private const val TRANSFORMATION = "AES/GCM/NoPadding"
        private const val ED25519 = "Ed25519"
        private const val MAX_PRIVATE_KEY_BYTES = 64 * 1024
        private const val MAX_LABEL_LENGTH = 64
        private const val MAX_COMMENT_LENGTH = 255
        private const val GCM_IV_BYTES = 12
        private const val GCM_TAG_BITS = 128
        private val vaultLock = Any()
        private val inventoryRevision = MutableStateFlow(0L)
        private val ED25519_PROVIDER = BouncyCastleProvider()
    }
}
