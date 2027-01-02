package com.surnameservers.ssh.ui.theme

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class ThemePaletteTest {
    @Test
    fun namedProfilesHaveUniqueStableNames() {
        val names = AppThemeCatalog.map { it.name }
        assertEquals(12, names.size)
        assertEquals(names.size, names.toSet().size)
    }

    @Test
    fun everyProfileDefinesValidMaterialColorTokens() {
        AppThemeCatalog.forEach { profile ->
            assertTrue("${profile.name} must document its palette source", profile.source.isNotBlank())
            listOf(profile.light, profile.dark).forEach { palette ->
                listOf(
                    palette.primary,
                    palette.onPrimary,
                    palette.primaryContainer,
                    palette.onPrimaryContainer,
                    palette.secondary,
                    palette.tertiary,
                    palette.background,
                    palette.onBackground,
                    palette.surface,
                    palette.onSurface,
                    palette.surfaceVariant,
                    palette.onSurfaceVariant,
                    palette.outline,
                    palette.error
                ).forEach { token ->
                    assertTrue("${profile.name} contains invalid color token: $token", Regex("^#[0-9A-Fa-f]{6}$").matches(token))
                }
            }
            assertFalse("${profile.name} must define distinct light and dark backgrounds", profile.light.background.equals(profile.dark.background, ignoreCase = true))
        }
    }

    @Test
    fun profileCatalogDoesNotGenerateSyntheticAuroraEntries() {
        assertTrue(AppThemeCatalog.none { it.name.startsWith("Aurora ") })
    }
}
