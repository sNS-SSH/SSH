package com.surnameservers.ssh

import com.surnameservers.ssh.ssh.*
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class SshEngineSelectionPolicyTest {
    @Test
    fun allThreeUserApprovedRuntimeAdaptersAreSelectableButRemainExperimental() {
        assertEquals(
            listOf(SshEngineId.CBSSH, SshEngineId.SSHJ, SshEngineId.MWIEDE_JSCH),
            SshEngineCatalog.selectable.map { it.id },
        )
        assertEquals(SshEngineId.CBSSH, SshEngineCatalog.defaultEngine)
        SshEngineCatalog.selectable.forEach { engine ->
            assertEquals(EngineIntegrationStatus.EXPERIMENTAL, engine.integrationStatus)
            val result = SshEngineSelectionPolicy.selectPinned(
                engine = engine,
                verifiedCapabilities = emptySet(),
                requiredCapabilities = emptySet(),
                sessionActive = false,
                currentEngine = null,
            )
            assertEquals(EngineSelectionDecision.Selected(engine.id), result)
        }
    }

    @Test
    fun upstreamFeaturesDoNotSatisfyRequiredRuntimeCapabilities() {
        val cbssh = SshEngineCatalog.find(SshEngineId.CBSSH)
        val result = SshEngineSelectionPolicy.selectPinned(
            engine = cbssh,
            verifiedCapabilities = emptySet(),
            requiredCapabilities = setOf(EngineCapability.MLKEM768_X25519_KEX),
            sessionActive = false,
            currentEngine = null,
        )
        assertTrue(result is EngineSelectionDecision.Rejected)
    }

    @Test
    fun activeSessionCannotSwitchEngines() {
        val engine = SshEngineCatalog.find(SshEngineId.CBSSH).copy(
            integrationStatus = EngineIntegrationStatus.DEVICE_VERIFIED
        )
        val result = SshEngineSelectionPolicy.selectPinned(
            engine = engine,
            verifiedCapabilities = setOf(EngineCapability.ED25519_USER_AUTH),
            requiredCapabilities = setOf(EngineCapability.ED25519_USER_AUTH),
            sessionActive = true,
            currentEngine = SshEngineId.SSHJ,
        )
        assertEquals(
            EngineSelectionDecision.Rejected("Disconnect before changing the SSH engine."),
            result,
        )
    }

    @Test
    fun missingRequiredCapabilityFailsClosed() {
        val engine = SshEngineCatalog.find(SshEngineId.SSHJ).copy(
            integrationStatus = EngineIntegrationStatus.DEVICE_VERIFIED
        )
        val result = SshEngineSelectionPolicy.selectPinned(
            engine = engine,
            verifiedCapabilities = setOf(EngineCapability.ED25519_USER_AUTH),
            requiredCapabilities = setOf(
                EngineCapability.ED25519_USER_AUTH,
                EngineCapability.MLKEM768_X25519_KEX,
            ),
            sessionActive = false,
            currentEngine = null,
        )
        assertTrue(result is EngineSelectionDecision.Rejected)
    }

    @Test
    fun satisfiedPinnedEngineCanBeSelectedWhenVerified() {
        val engine = SshEngineCatalog.find(SshEngineId.CBSSH).copy(
            integrationStatus = EngineIntegrationStatus.DEVICE_VERIFIED
        )
        val result = SshEngineSelectionPolicy.selectPinned(
            engine = engine,
            verifiedCapabilities = setOf(EngineCapability.ED25519_USER_AUTH),
            requiredCapabilities = setOf(EngineCapability.ED25519_USER_AUTH),
            sessionActive = false,
            currentEngine = null,
        )
        assertEquals(EngineSelectionDecision.Selected(SshEngineId.CBSSH), result)
    }

    @Test
    fun perConnectionOverrideTakesPrecedenceOverAppDefault() {
        val settings = ConnectionEngineSettings(
            appDefault = SshEnginePreference.Pinned(SshEngineId.CBSSH),
            connectionOverride = SshEnginePreference.Pinned(SshEngineId.SSHJ),
        )
        assertEquals(
            SshEnginePreference.Pinned(SshEngineId.SSHJ),
            settings.effectivePreference(),
        )
    }

    @Test
    fun cbsshIsTheDefaultAndConnectionCanInheritIt() {
        val settings = ConnectionEngineSettings()
        assertEquals(SshEnginePreference.Pinned(SshEngineId.CBSSH), settings.effectivePreference())
    }
}
