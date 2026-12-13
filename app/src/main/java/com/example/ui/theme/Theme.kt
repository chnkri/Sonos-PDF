package com.example.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ColorScheme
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

/**
 * Curated acoustic studio color themes users can switch between anytime inside the app.
 */
enum class AppThemePalette(
    val id: String,
    val displayName: String,
    val tagline: String,
    val swatchPrimary: Color,
    val swatchSecondary: Color,
    val swatchCanvas: Color
) {
    CYBER_SAPPHIRE(
        id = "cyber_sapphire",
        displayName = "Cyber Sapphire",
        tagline = "Electric blue & neon cyan on AMOLED black",
        swatchPrimary = SapphirePrimary,
        swatchSecondary = SapphireGlow,
        swatchCanvas = SapphireCanvas
    ),
    NEON_AMETHYST(
        id = "neon_amethyst",
        displayName = "Neon Amethyst",
        tagline = "Electric violet & magenta synthwave glow",
        swatchPrimary = AmethystPrimary,
        swatchSecondary = AmethystGlow,
        swatchCanvas = AmethystCanvas
    ),
    EMERALD_PULSE(
        id = "emerald_pulse",
        displayName = "Emerald Pulse",
        tagline = "Luminous emerald & cyber mint OLED",
        swatchPrimary = EmeraldPrimary,
        swatchSecondary = EmeraldGlow,
        swatchCanvas = EmeraldCanvas
    ),
    CRIMSON_VELVET(
        id = "crimson_velvet",
        displayName = "Crimson Velvet",
        tagline = "Ruby rose & ultraviolet cinema dark",
        swatchPrimary = CrimsonPrimary,
        swatchSecondary = CrimsonGlow,
        swatchCanvas = CrimsonCanvas
    ),
    OBSIDIAN_MONO(
        id = "obsidian_mono",
        displayName = "Obsidian Mono",
        tagline = "Stealth titanium silver & frost OLED",
        swatchPrimary = ObsidianPrimary,
        swatchSecondary = ObsidianSecondary,
        swatchCanvas = ObsidianCanvasPure
    ),
    EMBER_CORAL(
        id = "ember_coral",
        displayName = "Ember Coral",
        tagline = "Warm coral & amber studio glow",
        swatchPrimary = EmberCoralPrimary,
        swatchSecondary = EmberAmberGlow,
        swatchCanvas = ObsidianCanvas
    );

    companion object {
        val DEFAULT = CYBER_SAPPHIRE

        fun fromId(id: String?): AppThemePalette {
            return entries.firstOrNull { it.id == id } ?: DEFAULT
        }
    }
}

@Immutable
data class StudioAccentPalette(
    val gradientStart: Color,
    val gradientEnd: Color,
    val onGradient: Color,
    val highlightAccent: Color,
    val successAccent: Color
)

val LocalStudioAccents = staticCompositionLocalOf {
    StudioAccentPalette(
        gradientStart = SapphirePrimary,
        gradientEnd = SapphireGlow,
        onGradient = Color.White,
        highlightAccent = SapphireSecondary,
        successAccent = StudioSuccess
    )
}

private fun darkSchemeFor(palette: AppThemePalette): ColorScheme = when (palette) {
    AppThemePalette.CYBER_SAPPHIRE -> darkColorScheme(
        primary = SapphirePrimary,
        onPrimary = OnSapphireDark,
        primaryContainer = SapphireContainerDark,
        onPrimaryContainer = OnSapphireContainerDark,
        secondary = SapphireSecondary,
        onSecondary = OnSapphireSecondaryDark,
        secondaryContainer = SapphireSecondaryContainerDark,
        onSecondaryContainer = OnSapphireSecondaryContainerDark,
        tertiary = SapphireTertiary,
        onTertiary = OnSapphireTertiaryDark,
        tertiaryContainer = SapphireTertiaryContainerDark,
        onTertiaryContainer = OnSapphireTertiaryContainerDark,
        background = SapphireCanvas,
        onBackground = SapphireInk,
        surface = SapphireSurface,
        onSurface = SapphireInk,
        surfaceVariant = SapphireSurfaceElevated,
        onSurfaceVariant = SapphireMutedInk,
        outline = SapphireOutline,
        outlineVariant = SapphireOutlineVariant,
        inverseSurface = SapphireSurfaceElevated,
        inverseOnSurface = SapphireInk
    )

    AppThemePalette.NEON_AMETHYST -> darkColorScheme(
        primary = AmethystPrimary,
        onPrimary = OnAmethystDark,
        primaryContainer = AmethystContainerDark,
        onPrimaryContainer = OnAmethystContainerDark,
        secondary = AmethystSecondary,
        onSecondary = OnAmethystSecondaryDark,
        secondaryContainer = AmethystSecondaryContainerDark,
        onSecondaryContainer = OnAmethystSecondaryContainerDark,
        tertiary = AmethystTertiary,
        onTertiary = OnAmethystTertiaryDark,
        tertiaryContainer = AmethystTertiaryContainerDark,
        onTertiaryContainer = OnAmethystTertiaryContainerDark,
        background = AmethystCanvas,
        onBackground = AmethystInk,
        surface = AmethystSurface,
        onSurface = AmethystInk,
        surfaceVariant = AmethystSurfaceElevated,
        onSurfaceVariant = AmethystMutedInk,
        outline = AmethystOutline,
        outlineVariant = AmethystOutlineVariant,
        inverseSurface = AmethystSurfaceElevated,
        inverseOnSurface = AmethystInk
    )

    AppThemePalette.EMERALD_PULSE -> darkColorScheme(
        primary = EmeraldPrimary,
        onPrimary = OnEmeraldDark,
        primaryContainer = EmeraldContainerDark,
        onPrimaryContainer = OnEmeraldContainerDark,
        secondary = EmeraldSecondary,
        onSecondary = OnEmeraldSecondaryDark,
        secondaryContainer = EmeraldSecondaryContainerDark,
        onSecondaryContainer = OnEmeraldSecondaryContainerDark,
        tertiary = EmeraldTertiary,
        onTertiary = OnEmeraldTertiaryDark,
        tertiaryContainer = EmeraldTertiaryContainerDark,
        onTertiaryContainer = OnEmeraldTertiaryContainerDark,
        background = EmeraldCanvas,
        onBackground = EmeraldInk,
        surface = EmeraldSurface,
        onSurface = EmeraldInk,
        surfaceVariant = EmeraldSurfaceElevated,
        onSurfaceVariant = EmeraldMutedInk,
        outline = EmeraldOutline,
        outlineVariant = EmeraldOutlineVariant,
        inverseSurface = EmeraldSurfaceElevated,
        inverseOnSurface = EmeraldInk
    )

    AppThemePalette.CRIMSON_VELVET -> darkColorScheme(
        primary = CrimsonPrimary,
        onPrimary = OnCrimsonDark,
        primaryContainer = CrimsonContainerDark,
        onPrimaryContainer = OnCrimsonContainerDark,
        secondary = CrimsonSecondary,
        onSecondary = OnCrimsonSecondaryDark,
        secondaryContainer = CrimsonSecondaryContainerDark,
        onSecondaryContainer = OnCrimsonSecondaryContainerDark,
        tertiary = CrimsonTertiary,
        onTertiary = OnCrimsonTertiaryDark,
        tertiaryContainer = CrimsonTertiaryContainerDark,
        onTertiaryContainer = OnCrimsonTertiaryContainerDark,
        background = CrimsonCanvas,
        onBackground = CrimsonInk,
        surface = CrimsonSurface,
        onSurface = CrimsonInk,
        surfaceVariant = CrimsonSurfaceElevated,
        onSurfaceVariant = CrimsonMutedInk,
        outline = CrimsonOutline,
        outlineVariant = CrimsonOutlineVariant,
        inverseSurface = CrimsonSurfaceElevated,
        inverseOnSurface = CrimsonInk
    )

    AppThemePalette.OBSIDIAN_MONO -> darkColorScheme(
        primary = ObsidianPrimary,
        onPrimary = OnObsidianDark,
        primaryContainer = ObsidianContainerDark,
        onPrimaryContainer = OnObsidianContainerDark,
        secondary = ObsidianSecondary,
        onSecondary = OnObsidianSecondaryDark,
        secondaryContainer = ObsidianSecondaryContainerDark,
        onSecondaryContainer = OnObsidianSecondaryContainerDark,
        tertiary = ObsidianTertiary,
        onTertiary = OnObsidianTertiaryDark,
        tertiaryContainer = ObsidianTertiaryContainerDark,
        onTertiaryContainer = OnObsidianTertiaryContainerDark,
        background = ObsidianCanvasPure,
        onBackground = ObsidianInk,
        surface = ObsidianSurface,
        onSurface = ObsidianInk,
        surfaceVariant = ObsidianSurfaceElevated,
        onSurfaceVariant = ObsidianMutedInk,
        outline = ObsidianOutline,
        outlineVariant = ObsidianOutlineVariant,
        inverseSurface = ObsidianSurfaceElevated,
        inverseOnSurface = ObsidianInk
    )

    AppThemePalette.EMBER_CORAL -> darkColorScheme(
        primary = EmberCoralPrimary,
        onPrimary = OnEmberDark,
        primaryContainer = EmberContainerDark,
        onPrimaryContainer = OnEmberContainerDark,
        secondary = NeonCyanSecondary,
        onSecondary = OnNeonCyanDark,
        secondaryContainer = CyanContainerDark,
        onSecondaryContainer = OnCyanContainerDark,
        tertiary = ElectricVioletTertiary,
        onTertiary = OnVioletDark,
        tertiaryContainer = VioletContainerDark,
        onTertiaryContainer = OnVioletContainerDark,
        background = ObsidianCanvas,
        onBackground = StarlightInk,
        surface = MidnightCard,
        onSurface = StarlightInk,
        surfaceVariant = MidnightCardElevated,
        onSurfaceVariant = MistSlateInk,
        outline = NeonHairline,
        outlineVariant = SubtleHairline,
        inverseSurface = MidnightCardElevated,
        inverseOnSurface = StarlightInk
    )
}

private fun lightSchemeFor(palette: AppThemePalette): ColorScheme = when (palette) {
    AppThemePalette.CYBER_SAPPHIRE -> lightColorScheme(
        primary = Color(0xFF1D4ED8),
        onPrimary = Color.White,
        primaryContainer = Color(0xFFDBEAFE),
        onPrimaryContainer = Color(0xFF0A1D56),
        secondary = Color(0xFF0D9488),
        onSecondary = Color.White,
        secondaryContainer = Color(0xFFCCFBF1),
        onSecondaryContainer = Color(0xFF042F2E),
        tertiary = Color(0xFF6D28D9),
        onTertiary = Color.White,
        tertiaryContainer = Color(0xFFEDE9FE),
        onTertiaryContainer = Color(0xFF2E1065),
        background = DaylightBackground,
        onBackground = DaylightInk,
        surface = DaylightSurface,
        onSurface = DaylightInk,
        surfaceVariant = DaylightSurfaceVariant,
        onSurfaceVariant = DaylightMutedInk,
        outline = DaylightOutline,
        outlineVariant = DaylightOutlineVariant
    )

    AppThemePalette.NEON_AMETHYST -> lightColorScheme(
        primary = Color(0xFF7E22CE),
        onPrimary = Color.White,
        primaryContainer = Color(0xFFF3E8FF),
        onPrimaryContainer = Color(0xFF3B0764),
        secondary = Color(0xFF0284C7),
        onSecondary = Color.White,
        secondaryContainer = Color(0xFFE0F2FE),
        onSecondaryContainer = Color(0xFF082F49),
        tertiary = Color(0xFFDB2777),
        onTertiary = Color.White,
        tertiaryContainer = Color(0xFFFCE7F3),
        onTertiaryContainer = Color(0xFF500724),
        background = DaylightBackground,
        onBackground = DaylightInk,
        surface = DaylightSurface,
        onSurface = DaylightInk,
        surfaceVariant = DaylightSurfaceVariant,
        onSurfaceVariant = DaylightMutedInk,
        outline = DaylightOutline,
        outlineVariant = DaylightOutlineVariant
    )

    AppThemePalette.EMERALD_PULSE -> lightColorScheme(
        primary = Color(0xFF047857),
        onPrimary = Color.White,
        primaryContainer = Color(0xFFD1FAE5),
        onPrimaryContainer = Color(0xFF022C22),
        secondary = Color(0xFF0E7490),
        onSecondary = Color.White,
        secondaryContainer = Color(0xFFCFFAFE),
        onSecondaryContainer = Color(0xFF083344),
        tertiary = Color(0xFF4F46E5),
        onTertiary = Color.White,
        tertiaryContainer = Color(0xFFE0E7FF),
        onTertiaryContainer = Color(0xFF1E1B4B),
        background = DaylightBackground,
        onBackground = DaylightInk,
        surface = DaylightSurface,
        onSurface = DaylightInk,
        surfaceVariant = DaylightSurfaceVariant,
        onSurfaceVariant = DaylightMutedInk,
        outline = DaylightOutline,
        outlineVariant = DaylightOutlineVariant
    )

    AppThemePalette.CRIMSON_VELVET -> lightColorScheme(
        primary = Color(0xFFBE123C),
        onPrimary = Color.White,
        primaryContainer = Color(0xFFFFE4E6),
        onPrimaryContainer = Color(0xFF4C0519),
        secondary = Color(0xFF0284C7),
        onSecondary = Color.White,
        secondaryContainer = Color(0xFFE0F2FE),
        onSecondaryContainer = Color(0xFF082F49),
        tertiary = Color(0xFFA21CAF),
        onTertiary = Color.White,
        tertiaryContainer = Color(0xFFFAE8FF),
        onTertiaryContainer = Color(0xFF4A044E),
        background = DaylightBackground,
        onBackground = DaylightInk,
        surface = DaylightSurface,
        onSurface = DaylightInk,
        surfaceVariant = DaylightSurfaceVariant,
        onSurfaceVariant = DaylightMutedInk,
        outline = DaylightOutline,
        outlineVariant = DaylightOutlineVariant
    )

    AppThemePalette.OBSIDIAN_MONO -> lightColorScheme(
        primary = Color(0xFF1E293B),
        onPrimary = Color.White,
        primaryContainer = Color(0xFFE2E8F0),
        onPrimaryContainer = Color(0xFF0F172A),
        secondary = Color(0xFF0284C7),
        onSecondary = Color.White,
        secondaryContainer = Color(0xFFE0F2FE),
        onSecondaryContainer = Color(0xFF082F49),
        tertiary = Color(0xFF475569),
        onTertiary = Color.White,
        tertiaryContainer = Color(0xFFF1F5F9),
        onTertiaryContainer = Color(0xFF0F172A),
        background = DaylightBackground,
        onBackground = DaylightInk,
        surface = DaylightSurface,
        onSurface = DaylightInk,
        surfaceVariant = DaylightSurfaceVariant,
        onSurfaceVariant = DaylightMutedInk,
        outline = DaylightOutline,
        outlineVariant = DaylightOutlineVariant
    )

    AppThemePalette.EMBER_CORAL -> lightColorScheme(
        primary = Color(0xFFD94423),
        onPrimary = Color.White,
        primaryContainer = Color(0xFFFFDBD1),
        onPrimaryContainer = Color(0xFF3D0C00),
        secondary = Color(0xFF007A67),
        onSecondary = Color.White,
        secondaryContainer = Color(0xFFC5F4EB),
        onSecondaryContainer = Color(0xFF00261F),
        tertiary = Color(0xFF6B3FD9),
        onTertiary = Color.White,
        tertiaryContainer = Color(0xFFEADDFF),
        onTertiaryContainer = Color(0xFF22005D),
        background = DaylightBackground,
        onBackground = DaylightInk,
        surface = DaylightSurface,
        onSurface = DaylightInk,
        surfaceVariant = DaylightSurfaceVariant,
        onSurfaceVariant = DaylightMutedInk,
        outline = DaylightOutline,
        outlineVariant = DaylightOutlineVariant
    )
}

private fun accentsFor(palette: AppThemePalette, darkTheme: Boolean): StudioAccentPalette = when (palette) {
    AppThemePalette.CYBER_SAPPHIRE -> StudioAccentPalette(
        gradientStart = if (darkTheme) SapphirePrimary else Color(0xFF1D4ED8),
        gradientEnd = if (darkTheme) SapphireGlow else Color(0xFF0284C7),
        onGradient = Color.White,
        highlightAccent = if (darkTheme) SapphireSecondary else Color(0xFF0D9488),
        successAccent = if (darkTheme) SapphireSecondary else Color(0xFF059669)
    )
    AppThemePalette.NEON_AMETHYST -> StudioAccentPalette(
        gradientStart = if (darkTheme) AmethystPrimary else Color(0xFF7E22CE),
        gradientEnd = if (darkTheme) AmethystGlow else Color(0xFFDB2777),
        onGradient = Color.White,
        highlightAccent = if (darkTheme) AmethystSecondary else Color(0xFF0284C7),
        successAccent = if (darkTheme) Color(0xFF34D399) else Color(0xFF059669)
    )
    AppThemePalette.EMERALD_PULSE -> StudioAccentPalette(
        gradientStart = if (darkTheme) EmeraldPrimary else Color(0xFF047857),
        gradientEnd = if (darkTheme) EmeraldGlow else Color(0xFF0891B2),
        onGradient = if (darkTheme) Color(0xFF021A12) else Color.White,
        highlightAccent = if (darkTheme) EmeraldSecondary else Color(0xFF0E7490),
        successAccent = if (darkTheme) EmeraldPrimary else Color(0xFF059669)
    )
    AppThemePalette.CRIMSON_VELVET -> StudioAccentPalette(
        gradientStart = if (darkTheme) CrimsonPrimary else Color(0xFFBE123C),
        gradientEnd = if (darkTheme) CrimsonGlow else Color(0xFFA21CAF),
        onGradient = Color.White,
        highlightAccent = if (darkTheme) CrimsonSecondary else Color(0xFF0284C7),
        successAccent = if (darkTheme) Color(0xFF34D399) else Color(0xFF059669)
    )
    AppThemePalette.OBSIDIAN_MONO -> StudioAccentPalette(
        gradientStart = if (darkTheme) ObsidianPrimary else Color(0xFF1E293B),
        gradientEnd = if (darkTheme) ObsidianGlow else Color(0xFF475569),
        onGradient = if (darkTheme) Color(0xFF090B10) else Color.White,
        highlightAccent = if (darkTheme) ObsidianSecondary else Color(0xFF0284C7),
        successAccent = if (darkTheme) Color(0xFF34D399) else Color(0xFF059669)
    )
    AppThemePalette.EMBER_CORAL -> StudioAccentPalette(
        gradientStart = if (darkTheme) EmberCoralPrimary else Color(0xFFD94423),
        gradientEnd = if (darkTheme) EmberAmberGlow else Color(0xFFD97706),
        onGradient = Color.White,
        highlightAccent = if (darkTheme) NeonCyanSecondary else Color(0xFF007A67),
        successAccent = if (darkTheme) NeonCyanSecondary else Color(0xFF059669)
    )
}

private val FolioVoiceShapes = Shapes(
    extraSmall = RoundedCornerShape(10.dp),
    small = RoundedCornerShape(14.dp),
    medium = RoundedCornerShape(18.dp),
    large = RoundedCornerShape(24.dp),
    extraLarge = RoundedCornerShape(30.dp)
)

@Composable
fun FolioVoiceTheme(
    darkTheme: Boolean = true,
    palette: AppThemePalette = AppThemePalette.DEFAULT,
    content: @Composable () -> Unit
) {
    val colorScheme = if (darkTheme) darkSchemeFor(palette) else lightSchemeFor(palette)
    val accents = accentsFor(palette, darkTheme)

    CompositionLocalProvider(LocalStudioAccents provides accents) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = FolioVoiceTypography,
            shapes = FolioVoiceShapes,
            content = content
        )
    }
}
