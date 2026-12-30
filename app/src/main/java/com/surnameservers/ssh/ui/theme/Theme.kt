package com.surnameservers.ssh.ui.theme

import android.os.Build
import androidx.core.view.WindowInsetsControllerCompat
import android.graphics.drawable.ColorDrawable
import androidx.activity.compose.LocalActivity
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb

enum class ThemeVariant(val label: String) { LIGHT("Light"), MEDIUM("Medium"), DARK("Dark") }

enum class NavigationStyle(val label: String, val description: String) {
    STANDARD("Standard", "Full-width Android navigation bar"),
    FLOATING_GLASS("Floating glass", "Inset translucent navigation with depth"),
    COMPACT("Compact", "Icon-only destinations with a quieter selection treatment")
}

/** Explicit Material roles from named color profiles, not hue-generated approximations. */
data class ThemePalette(
    val primary: String,
    val onPrimary: String,
    val primaryContainer: String,
    val onPrimaryContainer: String,
    val secondary: String,
    val tertiary: String,
    val background: String,
    val onBackground: String,
    val surface: String,
    val onSurface: String,
    val surfaceVariant: String,
    val onSurfaceVariant: String,
    val outline: String,
    val error: String = "#CF6679"
) {
    fun color(value: String): Color = Color(android.graphics.Color.parseColor(value))
}

data class AppThemePreset(
    val name: String,
    val light: ThemePalette,
    val dark: ThemePalette,
    val source: String
)

private fun palette(
    primary: String, onPrimary: String, primaryContainer: String, onPrimaryContainer: String,
    secondary: String, tertiary: String, background: String, onBackground: String,
    surface: String, onSurface: String, surfaceVariant: String, onSurfaceVariant: String,
    outline: String, error: String = "#CF6679"
) = ThemePalette(
    primary, onPrimary, primaryContainer, onPrimaryContainer, secondary, tertiary,
    background, onBackground, surface, onSurface, surfaceVariant, onSurfaceVariant, outline, error
)

/**
 * Profile values use published palette tokens as color data. No upstream artwork, stylesheets,
 * fonts, or implementation code are bundled. "System" is supplied separately by Android Monet.
 */
val AppThemeCatalog: List<AppThemePreset> = listOf(
    AppThemePreset("Catppuccin Mocha",
        palette("#8839EF","#FFFFFF","#EADCFB","#30164E","#179299","#FE640B","#EFF1F5","#4C4F69","#E6E9EF","#4C4F69","#DCE0E8","#5C5F77","#8C8FA1"),
        palette("#CBA6F7","#1E1E2E","#45475A","#F5E0DC","#89DCEB","#FAB387","#1E1E2E","#CDD6F4","#181825","#CDD6F4","#313244","#BAC2DE","#6C7086"),
        "Catppuccin palette tokens"),
    AppThemePreset("Dracula",
        palette("#6441A5","#FFFFFF","#E7DDF5","#282A36","#018786","#FFB86C","#F8F8F2","#282A36","#FFFFFF","#282A36","#E8E6F0","#44475A","#8B88A1"),
        palette("#BD93F9","#282A36","#44475A","#F8F8F2","#8BE9FD","#FFB86C","#282A36","#F8F8F2","#21222C","#F8F8F2","#44475A","#D7D7E2","#6272A4"),
        "Dracula color specification"),
    AppThemePreset("Nord",
        palette("#5E81AC","#FFFFFF","#D8E2F0","#2E3440","#81A1C1","#B48EAD","#ECEFF4","#2E3440","#E5E9F0","#2E3440","#D8DEE9","#4C566A","#7B8798"),
        palette("#88C0D0","#2E3440","#3B4252","#ECEFF4","#81A1C1","#B48EAD","#2E3440","#ECEFF4","#3B4252","#ECEFF4","#434C5E","#D8DEE9","#616E88"),
        "Nord palette"),
    AppThemePreset("Gruvbox",
        palette("#B57614","#282828","#F2E5BC","#3C3836","#689D6A","#D79921","#FBF1C7","#3C3836","#F9F5D7","#3C3836","#EBDBB2","#504945","#928374"),
        palette("#FABD2F","#282828","#504945","#FBF1C7","#8EC07C","#FE8019","#282828","#EBDBB2","#3C3836","#EBDBB2","#504945","#D5C4A1","#928374"),
        "Gruvbox palette"),
    AppThemePreset("Solarized",
        palette("#268BD2","#FFFFFF","#D5EAF7","#073642","#2AA198","#B58900","#FDF6E3","#586E75","#EEE8D5","#586E75","#E7DFC9","#657B83","#93A1A1"),
        palette("#268BD2","#002B36","#073642","#EEE8D5","#2AA198","#B58900","#002B36","#839496","#073642","#EEE8D5","#073642","#93A1A1","#586E75"),
        "Solarized palette"),
    AppThemePreset("Tokyo Night",
        palette("#34548A","#FFFFFF","#D6E2FA","#1F2335","#0F4B6E","#8C4351","#D5D6DB","#343B58","#E1E2E7","#343B58","#C4C8DA","#565F89","#8990B3"),
        palette("#7AA2F7","#1A1B26","#3D59A1","#C0CAF5","#7DCFFF","#BB9AF7","#1A1B26","#C0CAF5","#24283B","#C0CAF5","#292E42","#A9B1D6","#565F89"),
        "Tokyo Night palette"),
    AppThemePreset("Rosé Pine",
        palette("#907AA9","#FFFFFF","#E9E1EF","#26233A","#56949F","#EA9A97","#FAF4ED","#575279","#F2E9E1","#575279","#F2E9E1","#797593","#9893A5"),
        palette("#C4A7E7","#191724","#403D52","#E0DEF4","#9CCFD8","#EBBCBA","#191724","#E0DEF4","#1F1D2E","#E0DEF4","#26233A","#908CAA","#6E6A86"),
        "Rosé Pine palette"),
    AppThemePreset("One Dark",
        palette("#4078F2","#FFFFFF","#DFE8FB","#282C34","#0184BC","#C18401","#FAFAFA","#383A42","#F0F0F0","#383A42","#E5E5E6","#696C77","#A0A1A7"),
        palette("#61AFEF","#282C34","#3E4451","#E6E6E6","#56B6C2","#E5C07B","#282C34","#ABB2BF","#21252B","#ABB2BF","#2C313A","#9DA5B4","#5C6370"),
        "One Dark palette"),
    AppThemePreset("Monokai",
        palette("#75715E","#FFFFFF","#E8E6DD","#272822","#66D9EF","#A6E22E","#F8F8F2","#272822","#F1F1E8","#272822","#E8E8DD","#49483E","#90908A"),
        palette("#A6E22E","#272822","#49483E","#F8F8F2","#66D9EF","#FD971F","#272822","#F8F8F2","#1E1F1C","#F8F8F2","#3E3D32","#CFCFC2","#75715E"),
        "Monokai palette"),
    AppThemePreset("GitHub",
        palette("#0969DA","#FFFFFF","#DDF4FF","#0550AE","#1F883D","#8250DF","#FFFFFF","#1F2328","#F6F8FA","#1F2328","#EAEEF2","#59636E","#818B98"),
        palette("#4493F8","#FFFFFF","#1F3A5F","#DCEBFF","#3FB950","#AB7DF8","#0D1117","#E6EDF3","#161B22","#E6EDF3","#21262D","#9198A1","#484F58"),
        "GitHub Primer color tokens"),
    AppThemePreset("Everforest",
        palette("#8DAA70","#2D353B","#E2E8C0","#374247","#7FBBB3","#D699B6","#FDF6E3","#5C6A72","#F4F0D9","#5C6A72","#EAE4C8","#708089","#A7B0A0"),
        palette("#A7C080","#2D353B","#3D484D","#D3C6AA","#83C092","#DBBC7F","#2D353B","#D3C6AA","#343F44","#D3C6AA","#3D484D","#9DA9A0","#859289"),
        "Everforest palette"),
    AppThemePreset("Kanagawa",
        palette("#54546D","#FFFFFF","#E5E5EE","#1F1F28","#4D699B","#C0A36E","#F2ECBC","#54546D","#E7E3C8","#54546D","#E5E1C5","#727169","#A6A69C"),
        palette("#7E9CD8","#1F1F28","#2D4F67","#DCD7BA","#7FB4CA","#DCA561","#1F1F28","#DCD7BA","#2A2A37","#DCD7BA","#363646","#C8C093","#727169"),
        "Kanagawa palette")
)

private fun relativeLuminance(hex: String): Double {
    val color = android.graphics.Color.parseColor(hex)
    fun linear(channel: Int): Double {
        val value = channel / 255.0
        return if (value <= 0.04045) value / 12.92 else Math.pow((value + 0.055) / 1.055, 2.4)
    }
    return 0.2126 * linear(android.graphics.Color.red(color)) +
        0.7152 * linear(android.graphics.Color.green(color)) +
        0.0722 * linear(android.graphics.Color.blue(color))
}

private fun readableForeground(hex: String): Color =
    if (relativeLuminance(hex) > 0.179) Color.Black else Color.White

private fun contrastRatio(first: String, second: String): Double {
    val a = relativeLuminance(first)
    val b = relativeLuminance(second)
    return (maxOf(a, b) + 0.05) / (minOf(a, b) + 0.05)
}

private fun contrastAccent(accent: String, background: String): String {
    if (contrastRatio(accent, background) >= 4.5) return accent
    val target = if (relativeLuminance(background) > 0.179) "#000000" else "#FFFFFF"
    for (step in 1..100) {
        val candidate = blendHex(accent, target, step / 100f)
        if (contrastRatio(candidate, background) >= 4.5) return candidate
    }
    return target
}

private fun blendHex(from: String, toward: String, amount: Float): String {
    val first = android.graphics.Color.parseColor(from)
    val second = android.graphics.Color.parseColor(toward)
    fun channel(a: Int, b: Int) = (a * (1f - amount) + b * amount).toInt().coerceIn(0, 255)
    return "#%02X%02X%02X".format(
        channel(android.graphics.Color.red(first), android.graphics.Color.red(second)),
        channel(android.graphics.Color.green(first), android.graphics.Color.green(second)),
        channel(android.graphics.Color.blue(first), android.graphics.Color.blue(second))
    )
}

fun appThemePalette(name: String, variant: ThemeVariant): ThemePalette {
    val preset = AppThemeCatalog.firstOrNull { it.name == name } ?: AppThemeCatalog.first()
    return when (variant) {
        ThemeVariant.LIGHT -> preset.light
        ThemeVariant.DARK -> preset.dark
        ThemeVariant.MEDIUM -> preset.dark.copy(
            background = blendHex(preset.dark.background, preset.dark.surface, 0.42f),
            surface = blendHex(preset.dark.surface, preset.dark.surfaceVariant, 0.38f),
            surfaceVariant = blendHex(preset.dark.surfaceVariant, preset.dark.onSurface, 0.07f)
        )
    }
}

@Suppress("DEPRECATION")
@Composable
fun SshTheme(
    themeName: String = "Catppuccin Mocha",
    variant: ThemeVariant = ThemeVariant.DARK,
    customPalette: ThemePalette? = null,
    useSystemDynamicColors: Boolean = false,
    translucentSurfaces: Boolean = true,
    content: @Composable () -> Unit
) {
    val activity = LocalActivity.current
    val context = activity
    val sourcePalette = customPalette ?: appThemePalette(themeName, variant)
    val basePalette = sourcePalette.copy(
        primary = contrastAccent(sourcePalette.primary, sourcePalette.background),
        secondary = contrastAccent(sourcePalette.secondary, sourcePalette.background),
        tertiary = contrastAccent(sourcePalette.tertiary, sourcePalette.background)
    )
    val isLight = variant == ThemeVariant.LIGHT
    val secondaryContainerHex = blendHex(basePalette.background, basePalette.secondary, if (isLight) 0.14f else 0.24f)
    val tertiaryContainerHex = blendHex(basePalette.background, basePalette.tertiary, if (isLight) 0.14f else 0.24f)
    val surfaceContainerLowestHex = blendHex(basePalette.surface, basePalette.background, if (isLight) 0.18f else 0.04f)
    val surfaceContainerLowHex = blendHex(basePalette.surface, basePalette.surfaceVariant, 0.18f)
    val surfaceContainerHex = blendHex(basePalette.surface, basePalette.surfaceVariant, 0.35f)
    val surfaceContainerHighHex = blendHex(basePalette.surface, basePalette.surfaceVariant, 0.52f)
    val surfaceContainerHighestHex = blendHex(basePalette.surface, basePalette.surfaceVariant, 0.68f)
    val scheme = if (useSystemDynamicColors && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && context != null) {
        if (isLight) dynamicLightColorScheme(context) else dynamicDarkColorScheme(context)
    } else if (isLight) {
        lightColorScheme(
            primary = basePalette.color(basePalette.primary),
            onPrimary = readableForeground(basePalette.primary),
            primaryContainer = basePalette.color(basePalette.primaryContainer),
            onPrimaryContainer = readableForeground(basePalette.primaryContainer),
            secondary = basePalette.color(basePalette.secondary),
            onSecondary = readableForeground(basePalette.secondary),
            tertiary = basePalette.color(basePalette.tertiary),
            onTertiary = readableForeground(basePalette.tertiary),
            secondaryContainer = basePalette.color(secondaryContainerHex),
            onSecondaryContainer = readableForeground(secondaryContainerHex),
            tertiaryContainer = basePalette.color(tertiaryContainerHex),
            onTertiaryContainer = readableForeground(tertiaryContainerHex),
            surfaceContainerLowest = basePalette.color(surfaceContainerLowestHex),
            surfaceContainerLow = basePalette.color(surfaceContainerLowHex),
            surfaceContainer = basePalette.color(surfaceContainerHex),
            surfaceContainerHigh = basePalette.color(surfaceContainerHighHex),
            surfaceContainerHighest = basePalette.color(surfaceContainerHighestHex),
            background = basePalette.color(basePalette.background),
            onBackground = readableForeground(basePalette.background),
            surface = basePalette.color(basePalette.surface),
            onSurface = readableForeground(basePalette.surface),
            surfaceVariant = basePalette.color(basePalette.surfaceVariant),
            onSurfaceVariant = readableForeground(basePalette.surfaceVariant),
            outline = basePalette.color(basePalette.outline),
            error = basePalette.color(contrastAccent(basePalette.error, basePalette.background)),
            onError = readableForeground(contrastAccent(basePalette.error, basePalette.background))
        )
    } else {
        darkColorScheme(
            primary = basePalette.color(basePalette.primary),
            onPrimary = readableForeground(basePalette.primary),
            primaryContainer = basePalette.color(basePalette.primaryContainer),
            onPrimaryContainer = readableForeground(basePalette.primaryContainer),
            secondary = basePalette.color(basePalette.secondary),
            onSecondary = readableForeground(basePalette.secondary),
            tertiary = basePalette.color(basePalette.tertiary),
            onTertiary = readableForeground(basePalette.tertiary),
            secondaryContainer = basePalette.color(secondaryContainerHex),
            onSecondaryContainer = readableForeground(secondaryContainerHex),
            tertiaryContainer = basePalette.color(tertiaryContainerHex),
            onTertiaryContainer = readableForeground(tertiaryContainerHex),
            surfaceContainerLowest = basePalette.color(surfaceContainerLowestHex),
            surfaceContainerLow = basePalette.color(surfaceContainerLowHex),
            surfaceContainer = basePalette.color(surfaceContainerHex),
            surfaceContainerHigh = basePalette.color(surfaceContainerHighHex),
            surfaceContainerHighest = basePalette.color(surfaceContainerHighestHex),
            background = basePalette.color(basePalette.background),
            onBackground = readableForeground(basePalette.background),
            surface = basePalette.color(basePalette.surface),
            onSurface = readableForeground(basePalette.surface),
            surfaceVariant = basePalette.color(basePalette.surfaceVariant),
            onSurfaceVariant = readableForeground(basePalette.surfaceVariant),
            outline = basePalette.color(basePalette.outline),
            error = basePalette.color(contrastAccent(basePalette.error, basePalette.background)),
            onError = readableForeground(contrastAccent(basePalette.error, basePalette.background))
        )
    }

    SideEffect {
        if (activity != null) {
            val window = activity.window
            // Keep the activity opaque. App surfaces blend over the theme background rather
            // than revealing another app or wallpaper through a full-screen translucent window.
            window.setBackgroundDrawable(ColorDrawable(scheme.background.toArgb()))
            val systemBarColor = if (translucentSurfaces) android.graphics.Color.TRANSPARENT else scheme.surface.toArgb()
            window.statusBarColor = systemBarColor
            window.navigationBarColor = systemBarColor
            WindowInsetsControllerCompat(window, window.decorView).apply {
                isAppearanceLightStatusBars = isLight
                isAppearanceLightNavigationBars = isLight
            }
        }
    }

    MaterialTheme(colorScheme = scheme) {
        CompositionLocalProvider(androidx.compose.material3.LocalContentColor provides scheme.onSurface) {
            content()
        }
    }
}

fun Modifier.themeGlow(color: Color, enabled: Boolean): Modifier = if (!enabled) this else drawBehind {
    drawRect(
        brush = Brush.radialGradient(
            colors = listOf(color.copy(alpha = 0.18f), color.copy(alpha = 0.05f), Color.Transparent),
            center = Offset(size.width / 2f, size.height),
            radius = size.maxDimension * 1.15f
        )
    )
}
