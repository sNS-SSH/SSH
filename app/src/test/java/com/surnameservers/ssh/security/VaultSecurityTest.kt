package com.surnameservers.ssh.security

import java.security.MessageDigest
import java.util.concurrent.CountDownLatch
import java.util.concurrent.FutureTask
import java.util.concurrent.TimeUnit
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertArrayEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class VaultSecurityTest {
    @Test
    fun sessionExpiresAfterTenMinutesAndCanBeLockedImmediately() {
        var now = 10_000L
        val session = VaultSession(elapsedRealtime = { now })

        assertFalse(session.isUnlocked())
        session.installMasterKey(ByteArray(VaultSession.MASTER_KEY_BYTES) { 1 })
        assertTrue(session.isUnlocked())
        assertEquals(VaultSession.DEFAULT_TIMEOUT_MILLIS, session.remainingTimeMillis())

        now += 1_000L
        assertEquals(VaultSession.DEFAULT_TIMEOUT_MILLIS - 1_000L, session.remainingTimeMillis())

        now += VaultSession.DEFAULT_TIMEOUT_MILLIS - 1_000L - 1L
        assertTrue(session.isUnlocked())

        now += 1L
        assertFalse(session.isUnlocked())
        assertEquals(0L, session.remainingTimeMillis())

        session.installMasterKey(ByteArray(VaultSession.MASTER_KEY_BYTES) { 2 })
        assertTrue(session.isUnlocked())
        session.lock()
        assertFalse(session.isUnlocked())
    }

    @Test
    fun sessionOwnsAndClearsMasterKeyAtExpiryAndOnLock() {
        var now = 1_000L
        val session = VaultSession(elapsedRealtime = { now })
        val supplied = ByteArray(VaultSession.MASTER_KEY_BYTES) { 7 }

        session.installMasterKey(supplied)
        assertTrue(supplied.all { it == 0.toByte() })
        var workingCopy: ByteArray? = null
        session.withMasterKey { key ->
            workingCopy = key
            assertTrue(key.all { it == 7.toByte() })
        }
        assertTrue(requireNotNull(workingCopy).all { it == 0.toByte() })

        now += VaultSession.DEFAULT_TIMEOUT_MILLIS
        assertFalse(session.isUnlocked())
        try {
            session.requireUnlocked()
            throw AssertionError("Expected expired session rejection.")
        } catch (_: IllegalStateException) {
            assertTrue(true)
        }

        session.installMasterKey(ByteArray(VaultSession.MASTER_KEY_BYTES) { 9 })
        session.lock()
        assertFalse(session.isUnlocked())
    }

    @Test
    fun combinedDeviceEnvelopeAadSaltStaysStableWhenPassphraseKdfSaltRotates() {
        val originalKdfSalt = ByteArray(VaultPassphraseKdf.SALT_BYTES) { (it + 1).toByte() }
        val firstDeviceAadSalt = requireNotNull(resolveDeviceEnvelopeAadSalt(null, originalKdfSalt))
        val rotatedKdfSalt = ByteArray(VaultPassphraseKdf.SALT_BYTES) { (it + 31).toByte() }
        val secondDeviceAadSalt = requireNotNull(
            resolveDeviceEnvelopeAadSalt(firstDeviceAadSalt, rotatedKdfSalt),
        )

        assertArrayEquals(originalKdfSalt, firstDeviceAadSalt)
        assertArrayEquals(originalKdfSalt, secondDeviceAadSalt)
        assertFalse(secondDeviceAadSalt.contentEquals(rotatedKdfSalt))
        assertFalse(secondDeviceAadSalt === firstDeviceAadSalt)
    }

    @Test
    fun legacyCombinedVaultsFallBackToTheirOriginalKdfSaltForDeviceAad() {
        val legacyKdfSalt = ByteArray(VaultPassphraseKdf.SALT_BYTES) { (it + 7).toByte() }
        val deviceAadSalt = requireNotNull(resolveDeviceEnvelopeAadSalt(null, legacyKdfSalt))

        assertArrayEquals(legacyKdfSalt, deviceAadSalt)
        assertFalse(deviceAadSalt === legacyKdfSalt)
    }

    @Test
    fun legacyPhraseUpgradeBlocksCredentialAccessUntilThePhraseIsRewrapped() {
        val session = VaultSession(
            timeoutMillis = 10_000,
            elapsedRealtime = { 1_000L },
            scheduleExpiry = { _, _ -> ({}) },
        )
        session.installMasterKey(
            ByteArray(VaultSession.MASTER_KEY_BYTES),
            requiresPassphraseUpgrade = true,
        )
        assertTrue(session.isUnlocked())
        try {
            session.withMasterKey { it.size }
            throw AssertionError("Vault credential access must remain blocked during phrase upgrade.")
        } catch (_: IllegalStateException) {
            // Expected: only the phrase-rotation path may use the authenticated session.
        }
        session.requireUnlocked(allowPassphraseUpgrade = true)
        session.clearPassphraseUpgradeRequirement()
        assertTrue(session.withMasterKey { it.size == VaultSession.MASTER_KEY_BYTES })
        session.lock()
    }

    @Test
    fun scheduledExpiryClearsKeyAndStaleLeaseCannotClearReplacement() {
        var now = 1_000L
        val scheduledCallbacks = mutableListOf<() -> Unit>()
        val session = VaultSession(
            timeoutMillis = 250L,
            elapsedRealtime = { now },
            scheduleExpiry = { _, task ->
                scheduledCallbacks += task
                {}
            },
        )
        val field = VaultSession::class.java.getDeclaredField("masterKey").apply { isAccessible = true }

        session.installMasterKey(ByteArray(VaultSession.MASTER_KEY_BYTES) { 1 })
        now += 150L
        session.installMasterKey(ByteArray(VaultSession.MASTER_KEY_BYTES) { 2 })

        // Deliver the cancelled first lease's callback after replacement installation.
        scheduledCallbacks[0]()
        val replacement = field.get(session) as? ByteArray
        assertNotNull(replacement)
        assertArrayEquals(ByteArray(VaultSession.MASTER_KEY_BYTES) { 2 }, replacement)

        now += 250L
        scheduledCallbacks[1]()
        assertNull(field.get(session))
    }

    @Test
    fun unlockedStateCheckDoesNotWaitForLongMasterKeyOperation() {
        val session = VaultSession(elapsedRealtime = { 1_000L })
        session.installMasterKey(ByteArray(VaultSession.MASTER_KEY_BYTES) { 3 })
        val operationStarted = CountDownLatch(1)
        val releaseOperation = CountDownLatch(1)
        val operation = Thread {
            session.withMasterKey {
                operationStarted.countDown()
                releaseOperation.await(2, TimeUnit.SECONDS)
            }
        }
        operation.start()
        assertTrue(operationStarted.await(1, TimeUnit.SECONDS))

        val stateCheck = FutureTask { session.isUnlocked() }
        Thread(stateCheck).start()
        try {
            // This completes while withMasterKey still owns the session monitor.
            assertTrue(stateCheck.get(1, TimeUnit.SECONDS))
        } finally {
            releaseOperation.countDown()
            operation.join(1_000)
        }
    }

    @Test
    fun expiredStateCheckDoesNotWaitForLongMasterKeyOperation() {
        var now = 1_000L
        val session = VaultSession(elapsedRealtime = { now })
        session.installMasterKey(ByteArray(VaultSession.MASTER_KEY_BYTES) { 5 })
        val operationStarted = CountDownLatch(1)
        val releaseOperation = CountDownLatch(1)
        val operation = Thread {
            session.withMasterKey {
                operationStarted.countDown()
                releaseOperation.await(2, TimeUnit.SECONDS)
            }
        }
        operation.start()
        assertTrue(operationStarted.await(1, TimeUnit.SECONDS))
        now += VaultSession.DEFAULT_TIMEOUT_MILLIS

        val stateCheck = FutureTask { session.isUnlocked() }
        Thread(stateCheck).start()
        try {
            // The expired path must return without waiting for the monitor held above.
            assertFalse(stateCheck.get(1, TimeUnit.SECONDS))
        } finally {
            releaseOperation.countDown()
            operation.join(1_000)
        }
    }

    @Test
    fun staleAuthenticationFailureCannotRevokeNewerLease() {
        val session = VaultSession(elapsedRealtime = { 1_000L })
        val staleAttempt = session.beginAuthentication()
        val currentAttempt = session.beginAuthentication()
        session.installMasterKey(
            ByteArray(VaultSession.MASTER_KEY_BYTES) { 8 },
            expectedGeneration = currentAttempt,
        )

        session.lockIfAuthenticationGeneration(staleAttempt)
        assertTrue(session.isUnlocked())

        session.lockIfAuthenticationGeneration(currentAttempt)
        assertFalse(session.isUnlocked())
    }

    @Test
    fun staleUnlockCannotInstallMasterKeyAfterLifecycleLock() {
        val session = VaultSession()
        val generationAtUnlockStart = session.currentGeneration()
        session.lock()
        val lateKey = ByteArray(VaultSession.MASTER_KEY_BYTES) { 4 }

        try {
            session.installMasterKey(lateKey, generationAtUnlockStart)
            throw AssertionError("Expected stale unlock completion to be rejected.")
        } catch (_: IllegalStateException) {
            assertFalse(session.isUnlocked())
            assertTrue(lateKey.all { it == 0.toByte() })
        }
    }

    @Test
    fun staleVaultGenerationCannotReadOrPersistWithAReplacementLease() {
        val session = VaultSession(elapsedRealtime = { 1_000L })
        session.installMasterKey(ByteArray(VaultSession.MASTER_KEY_BYTES) { 1 })
        val originalGeneration = session.currentGeneration()

        session.lock()
        session.installMasterKey(ByteArray(VaultSession.MASTER_KEY_BYTES) { 2 })

        try {
            session.withMasterKey(originalGeneration) { error("A stale operation must not receive the replacement key.") }
            throw AssertionError("Expected stale Vault generation rejection.")
        } catch (_: IllegalStateException) {
            assertTrue(session.isUnlocked())
        }
        try {
            session.withLease(originalGeneration) { error("A stale operation must not commit.") }
            throw AssertionError("Expected stale Vault lease rejection.")
        } catch (_: IllegalStateException) {
            assertTrue(session.isUnlocked())
        }
        session.lock()
    }

    @Test
    fun cancelledVaultOperationCannotEnterItsCommitSection() {
        val guard = VaultOperationGuard()
        var committed = false
        guard.cancel()

        try {
            guard.commitIfActive { committed = true }
            throw AssertionError("Expected cancelled operation rejection.")
        } catch (_: java.util.concurrent.CancellationException) {
            assertFalse(committed)
        }
    }

    @Test
    fun inactiveCoroutineCannotEnterVaultCommitSection() {
        val guard = VaultOperationGuard()
        var committed = false

        try {
            guard.commitIfActive(isActive = { false }) { committed = true }
            throw AssertionError("Expected inactive coroutine rejection.")
        } catch (_: java.util.concurrent.CancellationException) {
            assertFalse(committed)
        }
    }

    @Test
    fun passphraseDerivationIsSaltedAndClearsInput() {
        val parameters = VaultKdfParameters()
        val saltA = ByteArray(VaultPassphraseKdf.SALT_BYTES) { 1 }
        val saltB = ByteArray(VaultPassphraseKdf.SALT_BYTES) { 2 }
        val firstInput = "correct horse battery staple".toCharArray()
        val secondInput = "correct horse battery staple".toCharArray()

        val first = VaultPassphraseKdf.derive(firstInput, saltA, parameters)
        val second = VaultPassphraseKdf.derive(secondInput, saltB, parameters)

        assertTrue(first.size == VaultPassphraseKdf.KEY_BYTES)
        assertFalse(MessageDigest.isEqual(first, second))
        assertTrue(firstInput.all { it == '\u0000' })
        assertTrue(secondInput.all { it == '\u0000' })

        first.fill(0)
        second.fill(0)
        saltA.fill(0)
        saltB.fill(0)
    }

    @Test
    fun passphraseDerivationRejectsShortPassphrasesAndInvalidSalt() {
        val shortPassphrase = "too short".toCharArray()
        try {
            VaultPassphraseKdf.derive(shortPassphrase, ByteArray(VaultPassphraseKdf.SALT_BYTES))
            throw AssertionError("Expected short passphrase rejection.")
        } catch (_: IllegalArgumentException) {
            assertTrue(shortPassphrase.all { it == '\u0000' })
        }

        val invalidSaltInput = "a sufficiently long passphrase".toCharArray()
        try {
            VaultPassphraseKdf.derive(invalidSaltInput, ByteArray(8))
            throw AssertionError("Expected invalid salt rejection.")
        } catch (_: IllegalArgumentException) {
            assertTrue(invalidSaltInput.all { it == '\u0000' })
        }
    }

    @Test
    fun newPassphrasesRequireTwentyCharactersWhileLegacyUnlockRemainsCompatible() {
        val tooShortForNewVault = "1234567890123456789".toCharArray()
        try {
            VaultPassphraseKdf.derive(
                tooShortForNewVault,
                ByteArray(VaultPassphraseKdf.SALT_BYTES),
            )
            throw AssertionError("Expected 19-character new passphrase rejection.")
        } catch (_: IllegalArgumentException) {
            assertTrue(tooShortForNewVault.all { it == '\u0000' })
        }

        val tenEmojiAreTenCharacters = "😀".repeat(10).toCharArray()
        try {
            VaultPassphraseKdf.derive(
                tenEmojiAreTenCharacters,
                ByteArray(VaultPassphraseKdf.SALT_BYTES),
            )
            throw AssertionError("Surrogate pairs must count as one Unicode character each.")
        } catch (_: IllegalArgumentException) {
            assertTrue(tenEmojiAreTenCharacters.all { it == '\u0000' })
        }

        val legacyPassphrase = "😀".repeat(6).toCharArray()
        val derived = VaultPassphraseKdf.derive(
            legacyPassphrase,
            ByteArray(VaultPassphraseKdf.SALT_BYTES) { 7 },
            minimumCharacters = VaultPassphraseKdf.MIN_LEGACY_PASSPHRASE_CHARACTERS,
        )
        assertEquals(VaultPassphraseKdf.KEY_BYTES, derived.size)
        assertTrue(legacyPassphrase.all { it == '\u0000' })
        derived.fill(0)
    }

    @Test
    fun kdfParametersRejectUnversionedResourceChanges() {
        try {
            VaultKdfParameters(memoryKiB = 128 * 1024, iterations = 3)
            throw AssertionError("Expected weak parameters to be rejected.")
        } catch (_: IllegalArgumentException) {
            assertTrue(true)
        }
    }
}
