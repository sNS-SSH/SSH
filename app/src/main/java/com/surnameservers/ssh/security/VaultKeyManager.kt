package com.surnameservers.ssh.security

import android.content.Context
import android.os.Build
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyInfo
import android.security.keystore.KeyProperties
import android.security.keystore.StrongBoxUnavailableException
import java.security.KeyStore
import java.security.SecureRandom

import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.SecretKeyFactory
import javax.crypto.Mac
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

internal fun resolveDeviceEnvelopeAadSalt(
    storedDeviceAadSalt: ByteArray?,
    legacyKdfSalt: ByteArray?,
): ByteArray? = storedDeviceAadSalt?.copyOf() ?: legacyKdfSalt?.copyOf()

enum class VaultProtectionMode(val title: String, val requiresDeviceAuthentication: Boolean, val requiresPassphrase: Boolean) {
    DEVICE("Device authentication", true, false),
    PASSPHRASE("Vault passphrase", false, true),
    COMBINED("Device authentication + passphrase", true, true),
}

enum class DeviceKeySecurityLevel(val label: String) {
    STRONGBOX("StrongBox hardware-backed"),
    TRUSTED_ENVIRONMENT("TEE hardware-backed"),
    SOFTWARE("Android Keystore software-backed"),
    UNAVAILABLE("Device key unavailable"),
}

/**
 * Profile-scoped envelope-key manager. COMBINED mode is cryptographically AND:
 * device authentication unwraps one random share, the passphrase unwraps another,
 * and HKDF combines both. Neither factor alone can reconstruct the vault master key.
 */
class VaultKeyManager(
    context: Context,
    val profileId: String,
    private val session: VaultSession = VaultSessionRegistry.forProfile(profileId),
) {
    private val preferences = context.applicationContext.getSharedPreferences(
        "ssh_vault_security.${profileNamespace(profileId)}",
        Context.MODE_PRIVATE,
    )
    private val deviceKeyAlias = "ssh.vault.device.${profileNamespace(profileId)}.v1"

    init {
        require(profileId.matches(Regex("[A-Za-z0-9_-]{1,64}"))) { "Invalid local profile identifier." }
    }

    val isConfigured: Boolean get() = preferences.getBoolean(KEY_CONFIGURED, false)

    val requiresPassphraseUpgrade: Boolean
        get() = preferences.getBoolean(KEY_PASSPHRASE_UPGRADE_REQUIRED, false)

    val protectionMode: VaultProtectionMode?
        get() = preferences.getString(KEY_MODE, null)?.let { stored ->
            VaultProtectionMode.entries.firstOrNull { it.name == stored }
                ?: throw IllegalStateException("This vault uses an unsupported protection mode.")
        }

    val deviceKeySecurityLevel: DeviceKeySecurityLevel
        get() {
            if (!preferences.getBoolean(KEY_DEVICE_KEY_REQUIRED, false)) return DeviceKeySecurityLevel.UNAVAILABLE
            val key = runCatching { findDeviceKey() }.getOrNull()
                ?: return DeviceKeySecurityLevel.UNAVAILABLE
            return runCatching {
                val factory = SecretKeyFactory.getInstance(key.algorithm, ANDROID_KEYSTORE)
                val info = factory.getKeySpec(key, KeyInfo::class.java) as KeyInfo
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    when (info.securityLevel) {
                        KeyProperties.SECURITY_LEVEL_STRONGBOX -> DeviceKeySecurityLevel.STRONGBOX
                        KeyProperties.SECURITY_LEVEL_TRUSTED_ENVIRONMENT -> DeviceKeySecurityLevel.TRUSTED_ENVIRONMENT
                        else -> DeviceKeySecurityLevel.SOFTWARE
                    }
                } else if (info.isInsideSecureHardware) {
                    DeviceKeySecurityLevel.TRUSTED_ENVIRONMENT
                } else {
                    DeviceKeySecurityLevel.SOFTWARE
                }
            }.getOrDefault(DeviceKeySecurityLevel.UNAVAILABLE)
        }

    /** Call before showing the OS authentication prompt during setup. */
    fun prepareDeviceAuthenticationKey() {
        if (findDeviceKey() != null) return
        try {
            generateDeviceKey(preferStrongBox = true)
        } catch (_: StrongBoxUnavailableException) {
            // StrongBox is optional; the actual protection tier is reported to the user.
            generateDeviceKey(preferStrongBox = false)
        }
    }

    fun beginAuthentication(): Long = session.beginAuthentication()

    fun lockIfAuthenticationGeneration(generation: Long) =
        session.lockIfAuthenticationGeneration(generation)

    fun configure(
        mode: VaultProtectionMode,
        passphrase: CharArray? = null,
        expectedSessionGeneration: Long = session.currentGeneration(),
    ) {
        if (isConfigured) {
            passphrase?.fill('\u0000')
            throw IllegalStateException("The vault is already configured.")
        }
        if (mode.requiresPassphrase != (passphrase != null)) {
            passphrase?.fill('\u0000')
            throw IllegalArgumentException("The selected vault protection mode requires a matching passphrase choice.")
        }
        if (mode.requiresDeviceAuthentication) {
            val deviceKeyAvailable = try {
                findDeviceKey() != null
            } catch (failure: Exception) {
                passphrase?.fill('\u0000')
                throw failure
            }
            if (!deviceKeyAvailable) {
                passphrase?.fill('\u0000')
                throw IllegalStateException("Prepare device authentication before configuring this vault.")
            }
        }

        val random = SecureRandom()
        val vaultSalt = ByteArray(VAULT_SALT_BYTES).also(random::nextBytes)
        val kdfSalt = if (mode.requiresPassphrase) ByteArray(VaultPassphraseKdf.SALT_BYTES).also(random::nextBytes) else null
        val parameters = VaultKdfParameters()
        var masterKey: ByteArray? = null
        var deviceShare: ByteArray? = null
        var passphraseShare: ByteArray? = null
        var passphraseKey: ByteArray? = null
        var deviceEnvelope: ByteArray? = null
        var passphraseEnvelope: ByteArray? = null

        try {
            when (mode) {
                VaultProtectionMode.DEVICE -> {
                    masterKey = randomBytes(MASTER_KEY_BYTES)
                    deviceEnvelope = encryptWithDeviceKey(masterKey, aad("device-master", mode, parameters, vaultSalt, kdfSalt))
                }
                VaultProtectionMode.PASSPHRASE -> {
                    masterKey = randomBytes(MASTER_KEY_BYTES)
                    passphraseKey = VaultPassphraseKdf.derive(requireNotNull(passphrase), requireNotNull(kdfSalt), parameters)
                    passphraseEnvelope = encrypt(passphraseKey, masterKey, aad("passphrase-master", mode, parameters, vaultSalt, kdfSalt))
                }
                VaultProtectionMode.COMBINED -> {
                    deviceShare = randomBytes(MASTER_KEY_BYTES)
                    passphraseShare = randomBytes(MASTER_KEY_BYTES)
                    masterKey = combineShares(deviceShare, passphraseShare, vaultSalt)
                    passphraseKey = VaultPassphraseKdf.derive(requireNotNull(passphrase), requireNotNull(kdfSalt), parameters)
                    deviceEnvelope = encryptWithDeviceKey(deviceShare, aad("device-share", mode, parameters, vaultSalt, kdfSalt))
                    passphraseEnvelope = encrypt(passphraseKey, passphraseShare, aad("passphrase-share", mode, parameters, vaultSalt, kdfSalt))
                }
            }

            val editor = preferences.edit()
                .putBoolean(KEY_CONFIGURED, true)
                .putString(KEY_MODE, mode.name)
                .putString(KEY_VAULT_SALT, encode(vaultSalt))
                .putBoolean(KEY_DEVICE_KEY_REQUIRED, mode.requiresDeviceAuthentication)
                .putBoolean(KEY_PASSPHRASE_UPGRADE_REQUIRED, false)
                .putInt(KEY_KDF_VERSION, parameters.version)
                .putInt(KEY_KDF_MEMORY, parameters.memoryKiB)
                .putInt(KEY_KDF_ITERATIONS, parameters.iterations)
                .putInt(KEY_KDF_PARALLELISM, parameters.parallelism)
            deviceEnvelope?.let { editor.putString(KEY_DEVICE_ENVELOPE, encode(it)) }
            passphraseEnvelope?.let { editor.putString(KEY_PASSPHRASE_ENVELOPE, encode(it)) }
            kdfSalt?.let { editor.putString(KEY_KDF_SALT, encode(it)) }
            if (mode == VaultProtectionMode.COMBINED) {
                editor.putString(KEY_DEVICE_AAD_SALT, encode(requireNotNull(kdfSalt)))
            }
            val previousPreferences = preferences.all
            if (!editor.commit()) {
                val rollback = preferences.edit().clear()
                previousPreferences.forEach { (key, value) ->
                    when (value) {
                        is String -> rollback.putString(key, value)
                        is Boolean -> rollback.putBoolean(key, value)
                        is Int -> rollback.putInt(key, value)
                        is Long -> rollback.putLong(key, value)
                        is Float -> rollback.putFloat(key, value)
                        is Set<*> -> rollback.putStringSet(key, value.filterIsInstance<String>().toSet())
                    }
                }
                check(rollback.commit()) {
                    "Vault setup could not be saved and its in-memory rollback also failed. Do not close the app; retry setup."
                }
                error("Could not save vault protection metadata. Previous setup state was restored.")
            }
            session.installMasterKey(requireNotNull(masterKey), expectedSessionGeneration)
        } finally {
            passphrase?.fill('\u0000')
            masterKey?.fill(0)
            deviceShare?.fill(0)
            passphraseShare?.fill(0)
            passphraseKey?.fill(0)
            vaultSalt.fill(0)
            kdfSalt?.fill(0)
            deviceEnvelope?.fill(0)
            passphraseEnvelope?.fill(0)
        }
    }

    /** Call only after the OS authentication prompt succeeds for device-protected modes. */
    fun unlock(
        passphrase: CharArray? = null,
        expectedSessionGeneration: Long = session.currentGeneration(),
    ) {
        var masterKey: ByteArray? = null
        var deviceShare: ByteArray? = null
        var passphraseShare: ByteArray? = null
        var passphraseKey: ByteArray? = null
        var vaultSalt: ByteArray? = null
        var kdfSalt: ByteArray? = null
        var deviceAadSalt: ByteArray? = null
        var deviceEnvelope: ByteArray? = null
        var passphraseEnvelope: ByteArray? = null
        try {
            check(isConfigured) { "The vault has not been configured." }
            val mode = protectionMode ?: error("Vault protection mode is missing.")
            require(mode.requiresPassphrase == (passphrase != null)) {
                "Enter a passphrase for this vault protection mode."
            }
            val passphraseNeedsUpgrade = mode.requiresPassphrase && (
                VaultPassphraseKdf.characterCount(requireNotNull(passphrase)) < VaultPassphraseKdf.MIN_PASSPHRASE_CHARACTERS ||
                    requiresPassphraseUpgrade
                )

            vaultSalt = decodeRequired(KEY_VAULT_SALT)
            val parameters = VaultKdfParameters(
                version = preferences.getInt(KEY_KDF_VERSION, VaultKdfParameters.CURRENT_VERSION),
                memoryKiB = preferences.getInt(KEY_KDF_MEMORY, 64 * 1024),
                iterations = preferences.getInt(KEY_KDF_ITERATIONS, 3),
                parallelism = preferences.getInt(KEY_KDF_PARALLELISM, 1),
            )
            if (mode.requiresPassphrase) {
                kdfSalt = decodeRequired(KEY_KDF_SALT)
                if (mode == VaultProtectionMode.COMBINED) {
                    val storedDeviceAadSalt = preferences.getString(KEY_DEVICE_AAD_SALT, null)?.let { java.util.Base64.getDecoder().decode(it) }
                    deviceAadSalt = try {
                        resolveDeviceEnvelopeAadSalt(storedDeviceAadSalt, kdfSalt)
                    } finally {
                        storedDeviceAadSalt?.fill(0)
                    }
                }
                passphraseKey = VaultPassphraseKdf.derive(
                    requireNotNull(passphrase), kdfSalt, parameters,
                    minimumCharacters = VaultPassphraseKdf.MIN_LEGACY_PASSPHRASE_CHARACTERS,
                )
            }
            when (mode) {
                VaultProtectionMode.DEVICE -> {
                    deviceEnvelope = decodeRequired(KEY_DEVICE_ENVELOPE)
                    masterKey = decryptWithDeviceKey(
                        deviceEnvelope,
                        aad("device-master", mode, parameters, vaultSalt, kdfSalt),
                    )
                }
                VaultProtectionMode.PASSPHRASE -> {
                    passphraseEnvelope = decodeRequired(KEY_PASSPHRASE_ENVELOPE)
                    masterKey = decrypt(
                        requireNotNull(passphraseKey),
                        passphraseEnvelope,
                        aad("passphrase-master", mode, parameters, vaultSalt, kdfSalt),
                    )
                }
                VaultProtectionMode.COMBINED -> {
                    deviceEnvelope = decodeRequired(KEY_DEVICE_ENVELOPE)
                    passphraseEnvelope = decodeRequired(KEY_PASSPHRASE_ENVELOPE)
                    deviceShare = decryptWithDeviceKey(
                        deviceEnvelope,
                        aad("device-share", mode, parameters, vaultSalt, deviceAadSalt),
                    )
                    passphraseShare = decrypt(
                        requireNotNull(passphraseKey),
                        passphraseEnvelope,
                        aad("passphrase-share", mode, parameters, vaultSalt, kdfSalt),
                    )
                    masterKey = combineShares(deviceShare, passphraseShare, vaultSalt)
                }
            }
            require(masterKey?.size == MASTER_KEY_BYTES) { "The vault master key is malformed." }
            if (passphraseNeedsUpgrade) {
                check(preferences.edit().putBoolean(KEY_PASSPHRASE_UPGRADE_REQUIRED, true).commit()) {
                    "Could not record the required vault passphrase upgrade. The vault remains locked."
                }
            }
            session.installMasterKey(
                requireNotNull(masterKey),
                expectedSessionGeneration,
                requiresPassphraseUpgrade = passphraseNeedsUpgrade,
            )
        } catch (error: Exception) {
            // Revoke only this attempt's lease. A stale completion must not lock a newer
            // authentication attempt that has already installed its own master key.
            session.lockIfAuthenticationGeneration(expectedSessionGeneration)
            throw IllegalStateException(
                "Could not unlock the vault. Check the passphrase and device authentication, or verify that vault data is intact.",
                error,
            )
        } finally {
            passphrase?.fill('\u0000')
            masterKey?.fill(0)
            deviceShare?.fill(0)
            passphraseShare?.fill(0)
            passphraseKey?.fill(0)
            vaultSalt?.fill(0)
            kdfSalt?.fill(0)
            deviceAadSalt?.fill(0)
            deviceEnvelope?.fill(0)
            passphraseEnvelope?.fill(0)
        }
    }

    /**
     * Re-wraps the existing passphrase-protected master key/share without changing the vault
     * master key or device-authentication envelope. Existing phrases below 20 Unicode code points
     * remain usable for authentication only so users can safely upgrade without losing access.
     */
    fun changePassphrase(
        currentPassphrase: CharArray,
        newPassphrase: CharArray,
        operationGuard: VaultOperationGuard = VaultOperationGuard(),
        operationIsActive: () -> Boolean = { true },
    ) {
        var vaultSalt: ByteArray? = null
        var oldSalt: ByteArray? = null
        var deviceAadSalt: ByteArray? = null
        var newSalt: ByteArray? = null
        var oldKey: ByteArray? = null
        var newKey: ByteArray? = null
        var envelope: ByteArray? = null
        var payload: ByteArray? = null
        var newEnvelope: ByteArray? = null
        try {
            session.requireUnlocked(allowPassphraseUpgrade = true)
            val expectedSessionGeneration = session.currentGeneration()
            check(isConfigured) { "The vault has not been configured." }
            val mode = protectionMode ?: error("Vault protection mode is missing.")
            require(mode.requiresPassphrase) { "This vault uses device-only protection and has no vault passphrase to change." }
            require(VaultPassphraseKdf.characterCount(newPassphrase) >= VaultPassphraseKdf.MIN_PASSPHRASE_CHARACTERS) {
                "New vault passphrases must contain at least ${VaultPassphraseKdf.MIN_PASSPHRASE_CHARACTERS} characters."
            }
            val parameters = VaultKdfParameters(
                version = preferences.getInt(KEY_KDF_VERSION, VaultKdfParameters.CURRENT_VERSION),
                memoryKiB = preferences.getInt(KEY_KDF_MEMORY, 64 * 1024),
                iterations = preferences.getInt(KEY_KDF_ITERATIONS, 3),
                parallelism = preferences.getInt(KEY_KDF_PARALLELISM, 1),
            )
            vaultSalt = decodeRequired(KEY_VAULT_SALT)
            oldSalt = decodeRequired(KEY_KDF_SALT)
            if (mode == VaultProtectionMode.COMBINED) {
                // Existing vaults used KEY_KDF_SALT for both envelopes. Preserve that
                // original device AAD salt while rotating only the passphrase KDF salt.
                val storedDeviceAadSalt = preferences.getString(KEY_DEVICE_AAD_SALT, null)?.let { java.util.Base64.getDecoder().decode(it) }
                deviceAadSalt = try {
                    resolveDeviceEnvelopeAadSalt(storedDeviceAadSalt, oldSalt)
                } finally {
                    storedDeviceAadSalt?.fill(0)
                }
            }
            oldKey = VaultPassphraseKdf.derive(
                currentPassphrase, oldSalt, parameters,
                minimumCharacters = VaultPassphraseKdf.MIN_LEGACY_PASSPHRASE_CHARACTERS,
            )
            val purpose = if (mode == VaultProtectionMode.PASSPHRASE) "passphrase-master" else "passphrase-share"
            envelope = decodeRequired(KEY_PASSPHRASE_ENVELOPE)
            payload = decrypt(oldKey, envelope, aad(purpose, mode, parameters, vaultSalt, oldSalt))
            check(payload.size == VaultSession.MASTER_KEY_BYTES) { "The existing passphrase envelope has an invalid payload size." }
            newSalt = randomBytes(VaultPassphraseKdf.SALT_BYTES)
            newKey = VaultPassphraseKdf.derive(newPassphrase, newSalt, parameters)
            newEnvelope = encrypt(newKey, payload, aad(purpose, mode, parameters, vaultSalt, newSalt))

            session.withLease(expectedSessionGeneration) {
                operationGuard.commitIfActive(operationIsActive) {
                    val previous = preferences.all
                    val editor = preferences.edit()
                        .putString(KEY_KDF_SALT, encode(newSalt))
                        .putString(KEY_PASSPHRASE_ENVELOPE, encode(newEnvelope))
                        .putBoolean(KEY_PASSPHRASE_UPGRADE_REQUIRED, false)
                    if (mode == VaultProtectionMode.COMBINED) {
                        editor.putString(KEY_DEVICE_AAD_SALT, encode(requireNotNull(deviceAadSalt)))
                    }
                    check(operationIsActive()) {
                        "The passphrase change was cancelled before it could be saved."
                    }
                    val saved = editor.commit()
                    if (!saved) {
                        val rollback = preferences.edit().clear()
                        previous.forEach { (key, value) ->
                            when (value) {
                                is String -> rollback.putString(key, value)
                                is Boolean -> rollback.putBoolean(key, value)
                                is Int -> rollback.putInt(key, value)
                                is Long -> rollback.putLong(key, value)
                                is Float -> rollback.putFloat(key, value)
                                is Set<*> -> rollback.putStringSet(key, value.filterIsInstance<String>().toSet())
                            }
                        }
                        if (!rollback.commit()) {
                            session.lock()
                            error("Passphrase change could not be saved and rollback failed. The vault was locked to protect the session. Keep the app open and do not clear its data.")
                        }
                        error("Could not save the new vault passphrase. The previous protection data was restored.")
                    }
                    session.clearPassphraseUpgradeRequirement()
                }
            }
        } finally {
            currentPassphrase.fill('\u0000')
            newPassphrase.fill('\u0000')
            vaultSalt?.fill(0)
            oldSalt?.fill(0)
            deviceAadSalt?.fill(0)
            newSalt?.fill(0)
            oldKey?.fill(0)
            newKey?.fill(0)
            envelope?.fill(0)
            payload?.fill(0)
            newEnvelope?.fill(0)
        }
    }

    fun lock() = session.lock()

    private fun generateDeviceKey(preferStrongBox: Boolean) {
        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, ANDROID_KEYSTORE)
        val builder = KeyGenParameterSpec.Builder(
            deviceKeyAlias,
            KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT,
        )
            .setKeySize(256)
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setRandomizedEncryptionRequired(true)
            .setUserAuthenticationRequired(true)
            .setUnlockedDeviceRequired(true)

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            builder.setUserAuthenticationParameters(
                DEVICE_AUTH_WINDOW_SECONDS,
                KeyProperties.AUTH_BIOMETRIC_STRONG or KeyProperties.AUTH_DEVICE_CREDENTIAL,
            )
        } else {
            @Suppress("DEPRECATION")
            builder.setUserAuthenticationValidityDurationSeconds(DEVICE_AUTH_WINDOW_SECONDS)
        }
        if (preferStrongBox && Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            builder.setIsStrongBoxBacked(true)
        }
        generator.init(builder.build())
        generator.generateKey()
    }

    private fun findDeviceKey(): SecretKey? =
        KeyStore.getInstance(ANDROID_KEYSTORE).run {
            load(null)
            getKey(deviceKeyAlias, null) as? SecretKey
        }

    private fun encryptWithDeviceKey(plain: ByteArray, associatedData: ByteArray): ByteArray =
        encrypt(requireNotNull(findDeviceKey()) { "The device vault key is unavailable." }, plain, associatedData)

    private fun decryptWithDeviceKey(envelope: ByteArray, associatedData: ByteArray): ByteArray =
        decrypt(requireNotNull(findDeviceKey()) { "The device vault key is unavailable." }, envelope, associatedData)

    private fun encrypt(key: ByteArray, plain: ByteArray, associatedData: ByteArray): ByteArray =
        encrypt(SecretKeySpec(key, "AES"), plain, associatedData)

    private fun encrypt(key: SecretKey, plain: ByteArray, associatedData: ByteArray): ByteArray {
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, key)
        cipher.updateAAD(associatedData)
        val ciphertext = cipher.doFinal(plain)
        return try {
            ByteArray(cipher.iv.size + ciphertext.size).also { envelope ->
                cipher.iv.copyInto(envelope)
                ciphertext.copyInto(envelope, cipher.iv.size)
            }
        } finally {
            ciphertext.fill(0)
        }
    }

    private fun decrypt(key: ByteArray, envelope: ByteArray, associatedData: ByteArray): ByteArray =
        decrypt(SecretKeySpec(key, "AES"), envelope, associatedData)

    private fun decrypt(key: SecretKey, envelope: ByteArray, associatedData: ByteArray): ByteArray {
        require(envelope.size > GCM_IV_BYTES) { "Vault envelope is malformed." }
        val iv = envelope.copyOfRange(0, GCM_IV_BYTES)
        val ciphertext = envelope.copyOfRange(GCM_IV_BYTES, envelope.size)
        return try {
            Cipher.getInstance(TRANSFORMATION).run {
                init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(GCM_TAG_BITS, iv))
                updateAAD(associatedData)
                doFinal(ciphertext)
            }
        } finally {
            iv.fill(0)
            ciphertext.fill(0)
        }
    }

    private fun combineShares(device: ByteArray, passphrase: ByteArray, salt: ByteArray): ByteArray {
        require(device.size == MASTER_KEY_BYTES && passphrase.size == MASTER_KEY_BYTES)
        val input = device + passphrase
        val mac = Mac.getInstance(HMAC_SHA256)
        val prk = mac.run {
            init(SecretKeySpec(salt, HMAC_SHA256))
            doFinal(input)
        }
        return try {
            Mac.getInstance(HMAC_SHA256).run {
                init(SecretKeySpec(prk, HMAC_SHA256))
                update("SSH vault combined master key v1".toByteArray(Charsets.UTF_8))
                update(1.toByte())
                doFinal().copyOf(MASTER_KEY_BYTES)
            }
        } finally {
            input.fill(0)
            prk.fill(0)
        }
    }

    private fun aad(
        purpose: String,
        mode: VaultProtectionMode,
        parameters: VaultKdfParameters,
        vaultSalt: ByteArray,
        kdfSalt: ByteArray?,
    ): ByteArray = listOf(
        "ssh-vault",
        profileId,
        purpose,
        mode.name,
        parameters.version.toString(),
        parameters.memoryKiB.toString(),
        parameters.iterations.toString(),
        parameters.parallelism.toString(),
        encode(vaultSalt),
        kdfSalt?.let(::encode).orEmpty(),
        "v1",
    ).joinToString("|").toByteArray(Charsets.UTF_8)
    private fun decodeRequired(key: String): ByteArray =
        java.util.Base64.getDecoder().decode(preferences.getString(key, null) ?: error("Vault protection data is incomplete."))
    private fun encode(value: ByteArray): String = java.util.Base64.getEncoder().encodeToString(value)
    private fun randomBytes(size: Int): ByteArray = ByteArray(size).also(SecureRandom()::nextBytes)

    private fun profileNamespace(value: String): String =
        java.security.MessageDigest.getInstance("SHA-256")
            .digest(value.toByteArray(Charsets.UTF_8))
            .take(12)
            .joinToString("") { "%02x".format(it) }

    companion object {
        private const val ANDROID_KEYSTORE = "AndroidKeyStore"
        private const val TRANSFORMATION = "AES/GCM/NoPadding"
        private const val HMAC_SHA256 = "HmacSHA256"
        private const val MASTER_KEY_BYTES = 32
        private const val VAULT_SALT_BYTES = 32
        private const val GCM_IV_BYTES = 12
        private const val GCM_TAG_BITS = 128
        private const val DEVICE_AUTH_WINDOW_SECONDS = 60
        private const val KEY_CONFIGURED = "configured"
        private const val KEY_MODE = "mode"
        private const val KEY_VAULT_SALT = "vault_salt"
        private const val KEY_DEVICE_KEY_REQUIRED = "device_key_required"
        private const val KEY_DEVICE_ENVELOPE = "device_envelope"
        private const val KEY_PASSPHRASE_ENVELOPE = "passphrase_envelope"
        private const val KEY_KDF_SALT = "kdf_salt"
        private const val KEY_KDF_VERSION = "kdf_version"
        private const val KEY_KDF_MEMORY = "kdf_memory_kib"
        private const val KEY_KDF_ITERATIONS = "kdf_iterations"
        private const val KEY_KDF_PARALLELISM = "kdf_parallelism"
        private const val KEY_PASSPHRASE_UPGRADE_REQUIRED = "passphrase_upgrade_required"
        private const val KEY_DEVICE_AAD_SALT = "device_aad_salt"
    }
}
