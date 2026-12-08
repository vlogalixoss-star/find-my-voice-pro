package com.example.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import com.example.data.local.ThemePreference

data class GlassTokens(
    val isDark: Boolean,
    val lowPowerVisuals: Boolean,
    val bgTop: Color,
    val bgBottom: Color,
    val cardFill: Color,
    val cardFillElevated: Color,
    val borderHighlight: Color,
    val borderSubtle: Color,
    val accentCyan: Color,
    val accentViolet: Color,
    val glowPrimary: Color,
    val glowSecondary: Color,
    val textPrimary: Color,
    val textSecondary: Color
)

val LocalGlassTokens = staticCompositionLocalOf {
    darkGlassTokens(lowPower = false)
}

private fun darkGlassTokens(lowPower: Boolean) = GlassTokens(
    isDark = true,
    lowPowerVisuals = lowPower,
    bgTop = MidnightDeep,
    bgBottom = Color(0xFF0A1026),
    cardFill = Color(0xB8111936),
    cardFillElevated = Color(0xCC182348),
    borderHighlight = Color(0x66FFFFFF),
    borderSubtle = Color(0x2E8BE9FD),
    accentCyan = LuminousCyan,
    accentViolet = ElectricViolet,
    glowPrimary = Color(0x4D22E4FF),
    glowSecondary = Color(0x459D4EDD),
    textPrimary = SoftWhiteGlow,
    textSecondary = MutedSlateText
)

private fun lightGlassTokens(lowPower: Boolean) = GlassTokens(
    isDark = false,
    lowPowerVisuals = lowPower,
    bgTop = Color(0xFFE9F1FF),
    bgBottom = Color(0xFFF6F2FF),
    cardFill = Color(0xCCFFFFFF),
    cardFillElevated = Color(0xE6FFFFFF),
    borderHighlight = Color(0xFFFFFFFF),
    borderSubtle = Color(0x400066CC),
    accentCyan = Color(0xFF0088CC),
    accentViolet = LightElectricPurple,
    glowPrimary = Color(0x2E0088CC),
    glowSecondary = Color(0x267C3AED),
    textPrimary = LightInk,
    textSecondary = LightMutedInk
)

private val DarkScheme = darkColorScheme(
    primary = LuminousCyan,
    onPrimary = Color(0xFF04131E),
    secondary = ElectricViolet,
    onSecondary = Color.White,
    tertiary = EmeraldPulse,
    background = MidnightDeep,
    onBackground = SoftWhiteGlow,
    surface = MidnightSurface,
    onSurface = SoftWhiteGlow,
    surfaceVariant = MidnightElevated,
    onSurfaceVariant = MutedSlateText,
    error = CrimsonAlert,
    onError = Color.White
)

private val LightScheme = lightColorScheme(
    primary = LightPrimaryBlue,
    onPrimary = Color.White,
    secondary = LightElectricPurple,
    onSecondary = Color.White,
    tertiary = Color(0xFF059669),
    background = LightFrostBg,
    onBackground = LightInk,
    surface = LightFrostSurface,
    onSurface = LightInk,
    surfaceVariant = Color(0xFFE0EAFF),
    onSurfaceVariant = LightMutedInk,
    error = Color(0xFFDC2626),
    onError = Color.White
)

@Composable
fun FindMyVoiceTheme(
    themePreference: ThemePreference = ThemePreference.DARK,
    lowPowerVisuals: Boolean = false,
    content: @Composable () -> Unit
) {
    val isDark = when (themePreference) {
        ThemePreference.DARK -> true
        ThemePreference.LIGHT -> false
        ThemePreference.SYSTEM -> isSystemInDarkTheme()
    }
    val tokens = if (isDark) darkGlassTokens(lowPowerVisuals) else lightGlassTokens(lowPowerVisuals)
    val colorScheme = if (isDark) DarkScheme else LightScheme

    CompositionLocalProvider(LocalGlassTokens provides tokens) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = Typography,
            content = content
        )
    }
}
