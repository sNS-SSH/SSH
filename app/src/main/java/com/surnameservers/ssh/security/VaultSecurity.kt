package com.surnameservers.ssh.security

import android.os.SystemClock
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.nio.CharBuffer
import java.nio.charset.StandardCharsets
import org.bouncycastle.crypto.generators.Argon2BytesGenerator
import org.bouncycastle.crypto.params.Argon2Parameters

/**
 * Versioned Argon2id parameters for the vault passphrase wrapper.
 *
 * 64 MiB, three iterations, and one lane are intentionally conservative for a mobile
 * device while remaining substantially more expensive than a fast general-purpose hash.
 * Store these values with vault metadata and version any future parameter change.
 */
data class VaultKdfParameters(
    val version: Int = CURRENT_VERSION,
    val memoryKiB: Int = 64 * 1024,
    val iterations: Int = 3,
    val parallelism: Int = 1,
) {
    init {
        require(version == CURRENT_VERSION) { "Unsupported vault KDF parameter version." }
        // Version 1 parameters are fixed so untrusted preference edits cannot force
        // unexpectedly expensive Argon2 work before the envelope authentication check.
        require(memoryKiB == MEMORY_KIB) { "Unsupported vault KDF memory cost." }
        require(iterations == ITERATIONS) { "Unsupported vault KDF iteration count." }
        require(parallelism == PARALLELISM) { "Unsupported vault KDF parallelism." }
    }

    companion object {
        const val CURRENT_VERSION = 1
        const val MEMORY_KIB = 64 * 1024
        const val ITERATIONS = 3
        const val PARALLELISM = 1
    }
}

/** Consumes and clears the supplied passphrase array before returning a 256-bit Argon2id key. */
object VaultPassphraseKdf {
    const val SALT_BYTES = 16
    const val KEY_BYTES = 32
    private const val ARGON2_VERSION_13 = Argon2Parameters.ARGON2_VERSION_13

    fun characterCount(passphrase: CharArray): Int =
        Character.codePointCount(passphrase, 0, passphrase.size)

    fun characterCount(passphrase: CharSequence): Int =
        Character.codePointCount(passphrase, 0, passphrase.length)

    fun derive(
        passphrase: CharArray,
        salt: ByteArray,
        parameters: VaultKdfParameters = VaultKdfParameters(),
        minimumCharacters: Int = MIN_PASSPHRASE_CHARACTERS,
    ): ByteArray {
        try {
            require(minimumCharacters in MIN_LEGACY_PASSPHRASE_CHARACTERS..MAX_PASSPHRASE_CHARACTERS)
            // The legacy 12-unit floor preserves phrases created before the 20-code-point
            // policy, including supplementary Unicode characters represented by surrogate pairs.
            val suppliedLength = if (minimumCharacters == MIN_LEGACY_PASSPHRASE_CHARACTERS) {
                passphrase.size
            } else {
                characterCount(passphrase)
            }
            require(suppliedLength >= minimumCharacters) {
                "Vault passphrases must contain at least $minimumCharacters characters."
            }
            require(passphrase.size <= MAX_PASSPHRASE_CHARACTERS) { "Vault passphrase is too long." }
            require(salt.size == SALT_BYTES) { "Vault passphrase salt must contain $SALT_BYTES bytes." }

            val encoded = StandardCharsets.UTF_8.encode(CharBuffer.wrap(passphrase))
            val passphraseBytes = ByteArray(encoded.remaining())
            encoded.get(passphraseBytes)
            if (encoded.hasArray()) encoded.array().fill(0)

            return try {
                val argonParameters = Argon2Parameters.Builder(Argon2Parameters.ARGON2_id)
                    .withVersion(ARGON2_VERSION_13)
                    .withSalt(salt)
                    .withMemoryAsKB(parameters.memoryKiB)
                    .withIterations(parameters.iterations)
                    .withParallelism(parameters.parallelism)
                    .build()
                val generator = Argon2BytesGenerator().apply { init(argonParameters) }
                ByteArray(KEY_BYTES).also { generator.generateBytes(passphraseBytes, it) }
            } finally {
                passphraseBytes.fill(0)
            }
        } finally {
            passphrase.fill('\u0000')
        }
    }
    const val MIN_PASSPHRASE_CHARACTERS = 20
    const val MIN_LEGACY_PASSPHRASE_CHARACTERS = 12
    const val MAX_PASSPHRASE_CHARACTERS = 1024
}

/**
 * In-memory vault session. Only successful key-manager unlocks may install a master key.
 * The lease is intentionally not persisted and every expiry/lock clears the in-memory bytes.
 */
class VaultSession(
    private val timeoutMillis: Long = DEFAULT_TIMEOUT_MILLIS,
    private val elapsedRealtime: () -> Long = SystemClock::elapsedRealtime,
    private val scheduleExpiry: (Long, () -> Unit) -> (() -> Unit) = { delayMillis, task ->
        val future = expiryScheduler.schedule({ task() }, delayMillis, TimeUnit.MILLISECONDS)
        val cancel: () -> Unit = { future.cancel(false) }
        cancel
    },
) {
    @Volatile
    private var expiresAtMillis: Long = 0L
    private var masterKey: ByteArray? = null
    private var leaseGeneration: Long = 0L
    private var cancelExpiryTask: (() -> Unit)? = null
    private var authenticationLeaseOwner: Long? = null
    @Volatile
    private var passphraseUpgradeRequired: Boolean = false

    init {
        require(timeoutMillis in 1L..MAX_TIMEOUT_MILLIS) { "Invalid vault session timeout." }
    }

    @Synchronized
    fun currentGeneration(): Long = leaseGeneration

    /** Invalidates any prior lease and returns the unique generation owned by this auth attempt. */
    @Synchronized
    fun beginAuthentication(): Long {
        lock()
        return leaseGeneration
    }

    /**
     * Revoke only the lease (or pre-install state) belonging to this authentication attempt.
     * A stale attempt must never clear a newer attempt's successfully installed key.
     */
    @Synchronized
    fun lockIfAuthenticationGeneration(expectedGeneration: Long) {
        if (leaseGeneration == expectedGeneration || authenticationLeaseOwner == expectedGeneration) {
            lock()
        }
    }

    @Synchronized
    fun installMasterKey(
        key: ByteArray,
        expectedGeneration: Long? = null,
        requiresPassphraseUpgrade: Boolean = false,
    ) {
        require(key.size == MASTER_KEY_BYTES) { "Vault master keys must contain 32 bytes." }
        if (expectedGeneration != null && leaseGeneration != expectedGeneration) {
            key.fill(0)
            throw IllegalStateException("The vault was locked before authentication completed. Unlock again in the foreground.")
        }
        clearMasterKey()
        masterKey = key.copyOf()
        key.fill(0)
        passphraseUpgradeRequired = requiresPassphraseUpgrade
        expiresAtMillis = Math.addExact(elapsedRealtime(), timeoutMillis)
        val lease = ++leaseGeneration
        authenticationLeaseOwner = expectedGeneration
        val expiry = expiresAtMillis
        cancelExpiryTask?.invoke()
        cancelExpiryTask = scheduleExpiry(timeoutMillis) {
            synchronized(this) {
                if (leaseGeneration == lease && expiresAtMillis == expiry) {
                    lock()
                }
            }
        }
    }

    /** Remaining absolute lease time for the visible countdown; never extends the lease. */
    fun remainingTimeMillis(): Long {
        val expiry = expiresAtMillis
        if (expiry == 0L) return 0L
        return (expiry - elapsedRealtime()).coerceAtLeast(0L)
    }

    fun isUnlocked(): Boolean {
        // The common, unexpired path reads only the volatile deadline. In particular,
        // UI polling must not wait behind a long withMasterKey operation such as migration.
        val expiry = expiresAtMillis
        if (expiry == 0L) return false
        if (elapsedRealtime() < expiry) return true

        // Re-read the volatile deadline in case a replacement lease was installed
        // after the initial read. Expiry cleanup remains the scheduled task's job;
        // taking the session monitor here could block UI polling behind key operations.
        val currentExpiry = expiresAtMillis
        return currentExpiry != 0L && elapsedRealtime() < currentExpiry
    }

    @Synchronized
    fun <T> withMasterKey(expectedGeneration: Long? = null, block: (ByteArray) -> T): T {
        check(isUnlocked()) { "The vault is locked. Authenticate to continue." }
        requireUnlocked()
        if (expectedGeneration != null) {
            check(leaseGeneration == expectedGeneration) {
                "The vault session changed while this operation was running. Retry after unlocking."
            }
        }
        val copy = masterKey?.copyOf()
            ?: throw IllegalStateException("The vault session has no unlocked master key.")
        return try {
            block(copy)
        } finally {
            copy.fill(0)
        }
    }

    /** Runs a short commit while the originating unlocked lease is still current. */
    @Synchronized
    fun <T> withLease(expectedGeneration: Long, block: () -> T): T {
        requireUnlocked(allowPassphraseUpgrade = true)
        check(leaseGeneration == expectedGeneration) {
            "The vault locked or changed before this operation could be saved."
        }
        return block()
    }

    @Synchronized
    fun requireUnlocked(allowPassphraseUpgrade: Boolean = false) {
        check(isUnlocked()) { "The vault is locked. Authenticate to continue." }
        check(masterKey != null) { "The vault master key is not available in this session." }
        check(allowPassphraseUpgrade || !passphraseUpgradeRequired) {
            "Upgrade the vault encryption phrase before using vault credentials."
        }
    }

    @Synchronized
    fun clearPassphraseUpgradeRequirement() {
        passphraseUpgradeRequired = false
    }

    @Synchronized
    fun lock() {
        leaseGeneration++
        // Publish the locked state before clearing key material so lock-free readers fail closed.
        expiresAtMillis = 0L
        cancelExpiryTask?.invoke()
        cancelExpiryTask = null
        passphraseUpgradeRequired = false
        clearMasterKey()
    }

    private fun clearMasterKey() {
        masterKey?.fill(0)
        masterKey = null
        authenticationLeaseOwner = null
    }

    companion object {
        const val DEFAULT_TIMEOUT_MILLIS = 600_000L
        const val MASTER_KEY_BYTES = 32
        private const val MAX_TIMEOUT_MILLIS = 600_000L
        private val expiryScheduler = Executors.newSingleThreadScheduledExecutor { task ->
            Thread(task, "ssh-vault-session-expiry").apply { isDaemon = true }
        }
    }
}

/**
 * Serializes cancellation against a credential-preference commit. If cancellation wins,
 * the operation cannot commit; if the commit wins, it completes as one atomic outcome.
 */
class VaultOperationGuard {
    private var cancelled = false

    @Synchronized
    fun cancel() {
        cancelled = true
    }

    @Synchronized
    fun <T> commitIfActive(isActive: () -> Boolean = { true }, block: () -> T): T {
        if (cancelled || !isActive()) {
            throw java.util.concurrent.CancellationException("The operation was cancelled before it could be saved.")
        }
        return block()
    }
}

/** One in-memory session per local app profile; never persisted across process death. */
object VaultSessionRegistry {
    private val sessions = java.util.concurrent.ConcurrentHashMap<String, VaultSession>()

    fun forProfile(profileId: String): VaultSession {
        require(profileId.matches(Regex("[A-Za-z0-9_-]{1,64}"))) { "Invalid local profile identifier." }
        return sessions.computeIfAbsent(profileId) { VaultSession() }
    }

    fun lockAll() {
        sessions.values.forEach(VaultSession::lock)
    }
}
