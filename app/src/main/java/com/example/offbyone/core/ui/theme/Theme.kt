package com.example.offbyone.core.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

enum class ThemeMode {
    SYSTEM,
    LIGHT,
    DARK
}

@Immutable
data class SemanticColors(
    val easyDot: Color,
    val easyText: Color,
    val easyContainer: Color,
    val mediumDot: Color,
    val mediumText: Color,
    val mediumContainer: Color,
    val hardDot: Color,
    val hardText: Color,
    val hardContainer: Color,
    val ac: Color,
    val acContainer: Color,
    val wa: Color,
    val waContainer: Color,
    val tle: Color,
    val tleContainer: Color,
    val reCe: Color,
    val reCeContainer: Color,
    val heatmapLevels: List<Color>,
    val streakAccent: Color,
    val streakText: Color,
    val streakContainer: Color,
    val heroStart: Color,
    val heroEnd: Color,
    val heroAccent: Color,
    val mintSuccess: Color,
    val hairlineStrong: Color,
    val surfaceElevated: Color,
    val heroGlow: Color,
    val heroOnSurface: Color,
    val heroOnSurfaceMuted: Color,
    val dotGrid: Color,
    val hardShadow: Color,
    val isDark: Boolean,
    val codeSurface: Color = surfaceElevated
) {
    val re: Color get() = reCe
    val reContainer: Color get() = reCeContainer
    val heatmapRamp: List<Color> get() = heatmapLevels
}

val LocalSemanticColors = staticCompositionLocalOf { LightSemanticColors }
val LocalCodeFontSize = staticCompositionLocalOf { 14 }

private val LightSemanticColors = SemanticColors(
    easyDot = EasyDotLight,
    easyText = EasyTextLight,
    easyContainer = EasyContainerLight,
    mediumDot = MediumDotLight,
    mediumText = MediumTextLight,
    mediumContainer = MediumContainerLight,
    hardDot = HardDotLight,
    hardText = HardTextLight,
    hardContainer = HardContainerLight,
    ac = AcTextLight,
    acContainer = AcContainerLight,
    wa = WaTextLight,
    waContainer = WaContainerLight,
    tle = TleTextLight,
    tleContainer = TleContainerLight,
    reCe = ReCeTextLight,
    reCeContainer = ReCeContainerLight,
    heatmapLevels = listOf(HeatmapLight0, HeatmapLight1, HeatmapLight2, HeatmapLight3, HeatmapLight4),
    streakAccent = StreakAmberLight,
    streakText = StreakTextLight,
    streakContainer = StreakContainerLight,
    heroStart = HeroTicketSurfaceLight,
    heroEnd = Color(0xFFFFF1DE),
    heroAccent = HeroTicketBorderLight,
    mintSuccess = EasyDotLight,
    hairlineStrong = WorkbenchLightOutlineStrong,
    surfaceElevated = WorkbenchLightSurfaceMid,
    heroGlow = HeroGlowLight,
    heroOnSurface = HeroInkPrimaryLight,
    heroOnSurfaceMuted = HeroInkMutedLight,
    dotGrid = WorkbenchLightDotGrid,
    hardShadow = WorkbenchLightHardShadow,
    isDark = false
)

private val DarkSemanticColors = SemanticColors(
    easyDot = EasyDotDark,
    easyText = EasyTextDark,
    easyContainer = EasyContainerDark,
    mediumDot = MediumDotDark,
    mediumText = MediumTextDark,
    mediumContainer = MediumContainerDark,
    hardDot = HardDotDark,
    hardText = HardTextDark,
    hardContainer = HardContainerDark,
    ac = AcTextDark,
    acContainer = AcContainerDark,
    wa = WaTextDark,
    waContainer = WaContainerDark,
    tle = TleTextDark,
    tleContainer = TleContainerDark,
    reCe = ReCeTextDark,
    reCeContainer = ReCeContainerDark,
    heatmapLevels = listOf(HeatmapDark0, HeatmapDark1, HeatmapDark2, HeatmapDark3, HeatmapDark4),
    streakAccent = StreakAmberDark,
    streakText = StreakTextDark,
    streakContainer = StreakContainerDark,
    heroStart = HeroTicketSurfaceDark,
    heroEnd = Color(0xFF1E222E),
    heroAccent = HeroTicketBorderDark,
    mintSuccess = EasyDotDark,
    hairlineStrong = WorkbenchDarkOutlineStrong,
    surfaceElevated = WorkbenchDarkSurfaceMid,
    heroGlow = HeroGlowDark,
    heroOnSurface = HeroInkPrimary,
    heroOnSurfaceMuted = HeroInkMuted,
    dotGrid = WorkbenchDarkDotGrid,
    hardShadow = WorkbenchDarkHardShadow,
    isDark = true
)

private val LightColorScheme = lightColorScheme(
    primary = WorkbenchLightPrimary,
    onPrimary = WorkbenchLightOnPrimary,
    primaryContainer = WorkbenchLightPrimaryContainer,
    onPrimaryContainer = WorkbenchLightOnPrimaryContainer,
    secondary = WorkbenchLightSecondary,
    onSecondary = WorkbenchLightOnSecondary,
    secondaryContainer = WorkbenchLightSecondaryContainer,
    onSecondaryContainer = WorkbenchLightOnSecondaryContainer,
    tertiary = StreakAmberLight,
    onTertiary = Color.White,
    tertiaryContainer = StreakContainerLight,
    onTertiaryContainer = StreakTextLight,
    background = WorkbenchLightBackground,
    onBackground = WorkbenchLightOnSurface,
    surface = WorkbenchLightSurfaceLow,
    onSurface = WorkbenchLightOnSurface,
    surfaceVariant = WorkbenchLightSurfaceMid,
    onSurfaceVariant = WorkbenchLightOnSurfaceVariant,
    surfaceContainerLowest = WorkbenchLightBackground,
    surfaceContainerLow = WorkbenchLightSurfaceLow,
    surfaceContainer = WorkbenchLightSurfaceMid,
    surfaceContainerHigh = WorkbenchLightSurfaceHigh,
    surfaceContainerHighest = Color(0xFFD6D2C6),
    outline = WorkbenchLightOutlineStrong,
    outlineVariant = WorkbenchLightOutline,
    error = HardDotLight,
    onError = Color.White,
    errorContainer = HardContainerLight,
    onErrorContainer = HardTextLight
)

private val DarkColorScheme = darkColorScheme(
    primary = WorkbenchDarkPrimary,
    onPrimary = WorkbenchDarkOnPrimary,
    primaryContainer = WorkbenchDarkPrimaryContainer,
    onPrimaryContainer = WorkbenchDarkOnPrimaryContainer,
    secondary = WorkbenchDarkSecondary,
    onSecondary = WorkbenchDarkOnSecondary,
    secondaryContainer = WorkbenchDarkSecondaryContainer,
    onSecondaryContainer = WorkbenchDarkOnSecondaryContainer,
    tertiary = StreakAmberDark,
    onTertiary = Color(0xFF1A1200),
    tertiaryContainer = StreakContainerDark,
    onTertiaryContainer = StreakTextDark,
    background = WorkbenchDarkBackground,
    onBackground = WorkbenchDarkOnSurface,
    surface = WorkbenchDarkSurfaceLow,
    onSurface = WorkbenchDarkOnSurface,
    surfaceVariant = WorkbenchDarkSurfaceMid,
    onSurfaceVariant = WorkbenchDarkOnSurfaceVariant,
    surfaceContainerLowest = Color(0xFF07080A),
    surfaceContainerLow = WorkbenchDarkSurfaceLow,
    surfaceContainer = WorkbenchDarkSurfaceMid,
    surfaceContainerHigh = WorkbenchDarkSurfaceHigh,
    surfaceContainerHighest = Color(0xFF2E3340),
    outline = WorkbenchDarkOutlineStrong,
    outlineVariant = WorkbenchDarkOutline,
    error = HardDotDark,
    onError = Color(0xFF2B0711),
    errorContainer = HardContainerDark,
    onErrorContainer = HardTextDark
)

// Crisp, technical machined radii — sharp enough to feel like a real instrument, never generic bubbly AI cards
private val OffByOneShapes = Shapes(
    extraSmall = RoundedCornerShape(4.dp),
    small = RoundedCornerShape(8.dp),
    medium = RoundedCornerShape(12.dp),
    large = RoundedCornerShape(14.dp),
    extraLarge = RoundedCornerShape(16.dp)
)

@Composable
fun OffByOneTheme(
    themeMode: ThemeMode = ThemeMode.DARK,
    codeFontSizeSp: Int = 14,
    content: @Composable () -> Unit
) {
    val useDark = when (themeMode) {
        ThemeMode.DARK -> true
        ThemeMode.LIGHT -> false
        ThemeMode.SYSTEM -> isSystemInDarkTheme()
    }

    val colorScheme = if (useDark) DarkColorScheme else LightColorScheme
    val semantics = if (useDark) DarkSemanticColors else LightSemanticColors

    CompositionLocalProvider(
        LocalSemanticColors provides semantics,
        LocalCodeFontSize provides codeFontSizeSp
    ) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = OffByOneTypography,
            shapes = OffByOneShapes,
            content = content
        )
    }
}
