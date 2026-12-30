package com.surnameservers.ssh.data.preferences

import android.content.Context

/**
 * Non-secret appearance preferences, isolated by the app's local profile identifier.
 * This repository intentionally stores no credentials, host trust, or vault metadata.
 */
data class AppearanceSettings(
    val themeName: String = "Catppuccin Mocha",
    val themeVariant: String = "DARK",
    val customPrimary: String = "",
    val customSecondary: String = "",
    val customTertiary: String = "",
    val customBackground: String = "",
    val customSurface: String = "",
    val translucency: Boolean = true,
    val glow: Boolean = true,
    val systemDynamicColors: Boolean = false,
    val navigationStyle: String = "FLOATING_GLASS"
)

class AppearancePreferencesRepository(context: Context) {
    private val appContext = context.applicationContext

    fun load(profileId: String): AppearanceSettings {
        val preferences = appContext.getSharedPreferences(preferencesName(profileId), Context.MODE_PRIVATE)
        return AppearanceSettings(
            themeName = preferences.getString(KEY_THEME_NAME, "Catppuccin Mocha") ?: "Catppuccin Mocha",
            themeVariant = preferences.getString(KEY_THEME_VARIANT, "DARK") ?: "DARK",
            customPrimary = preferences.getString(KEY_CUSTOM_PRIMARY, "") ?: "",
            customSecondary = preferences.getString(KEY_CUSTOM_SECONDARY, "") ?: "",
            customTertiary = preferences.getString(KEY_CUSTOM_TERTIARY, "") ?: "",
            customBackground = preferences.getString(KEY_CUSTOM_BACKGROUND, "") ?: "",
            customSurface = preferences.getString(KEY_CUSTOM_SURFACE, "") ?: "",
            translucency = preferences.getBoolean(KEY_TRANSLUCENCY, true),
            glow = preferences.getBoolean(KEY_GLOW, true),
            systemDynamicColors = preferences.getBoolean(KEY_SYSTEM_DYNAMIC, false),
            navigationStyle = preferences.getString(KEY_NAVIGATION_STYLE, "FLOATING_GLASS") ?: "FLOATING_GLASS"
        )
    }

    fun save(profileId: String, settings: AppearanceSettings) {
        appContext.getSharedPreferences(preferencesName(profileId), Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_THEME_NAME, settings.themeName)
            .putString(KEY_THEME_VARIANT, settings.themeVariant)
            .putString(KEY_CUSTOM_PRIMARY, settings.customPrimary)
            .putString(KEY_CUSTOM_SECONDARY, settings.customSecondary)
            .putString(KEY_CUSTOM_TERTIARY, settings.customTertiary)
            .putString(KEY_CUSTOM_BACKGROUND, settings.customBackground)
            .putString(KEY_CUSTOM_SURFACE, settings.customSurface)
            .putBoolean(KEY_TRANSLUCENCY, settings.translucency)
            .putBoolean(KEY_GLOW, settings.glow)
            .putBoolean(KEY_SYSTEM_DYNAMIC, settings.systemDynamicColors)
            .putString(KEY_NAVIGATION_STYLE, settings.navigationStyle)
            .apply()
    }

    private fun preferencesName(profileId: String): String {
        require(profileId.isNotBlank()) { "Profile identifier must not be blank." }
        return "appearance_$profileId"
    }

    private companion object {
        const val KEY_THEME_NAME = "theme_name"
        const val KEY_THEME_VARIANT = "theme_variant"
        const val KEY_CUSTOM_PRIMARY = "custom_primary"
        const val KEY_CUSTOM_SECONDARY = "custom_secondary"
        const val KEY_CUSTOM_TERTIARY = "custom_tertiary"
        const val KEY_CUSTOM_BACKGROUND = "custom_background"
        const val KEY_CUSTOM_SURFACE = "custom_surface"
        const val KEY_TRANSLUCENCY = "translucency"
        const val KEY_GLOW = "glow"
        const val KEY_SYSTEM_DYNAMIC = "system_dynamic"
        const val KEY_NAVIGATION_STYLE = "navigation_style"
    }
}
