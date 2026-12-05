package com.scanforge.ai.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

object FolioColors {
    val ObsidianBg = Color(0xFF070B12)
    val ObsidianSurface = Color(0xFF0C121E)
    val ObsidianCard = Color(0xFF0F172A)
    val ObsidianCardElevated = Color(0xFF162033)
    val GlassBorder = Color(0xFF1E293B)
    val GlassBorderBright = Color(0xFF334155)

    val CyberMint = Color(0xFF00F5D4)
    val ElectricAzure = Color(0xFF38BDF8)
    val AuroraViolet = Color(0xFFA855F7)

    val TextPrimary = Color(0xFFF1F5F9)
    val TextSecondary = Color(0xFF94A3B8)
    val TextMuted = Color(0xFF64748B)
}

object FolioBrushes {
    val AuroraSpectrum = Brush.linearGradient(
        colors = listOf(
            FolioColors.CyberMint,
            FolioColors.ElectricAzure,
            FolioColors.AuroraViolet
        )
    )

    val MintAzure = Brush.linearGradient(
        colors = listOf(
            FolioColors.CyberMint,
            FolioColors.ElectricAzure
        )
    )

    val GlassCardFill = Brush.verticalGradient(
        colors = listOf(
            FolioColors.ObsidianCardElevated.copy(alpha = 0.72f),
            FolioColors.ObsidianCard.copy(alpha = 0.88f)
        )
    )

    val SubtleAuroraBorder = Brush.linearGradient(
        colors = listOf(
            FolioColors.CyberMint.copy(alpha = 0.42f),
            FolioColors.ElectricAzure.copy(alpha = 0.28f),
            FolioColors.AuroraViolet.copy(alpha = 0.36f)
        )
    )
}

private val DarkColors = darkColorScheme(
    primary = FolioColors.CyberMint,
    onPrimary = Color(0xFF03231E),
    primaryContainer = Color(0xFF0D3B38),
    onPrimaryContainer = Color(0xFFA7F3D0),
    secondary = FolioColors.ElectricAzure,
    onSecondary = Color(0xFF052438),
    secondaryContainer = Color(0xFF0F2B44),
    onSecondaryContainer = Color(0xFFBAE6FD),
    tertiary = FolioColors.AuroraViolet,
    onTertiary = Color(0xFF280B42),
    tertiaryContainer = Color(0xFF2E164A),
    onTertiaryContainer = Color(0xFFE9D5FF),
    background = FolioColors.ObsidianBg,
    onBackground = FolioColors.TextPrimary,
    surface = FolioColors.ObsidianSurface,
    onSurface = FolioColors.TextPrimary,
    surfaceVariant = FolioColors.ObsidianCard,
    onSurfaceVariant = FolioColors.TextSecondary,
    outline = FolioColors.GlassBorderBright,
    outlineVariant = FolioColors.GlassBorder
)

private val FolioTypography = Typography(
    headlineSmall = TextStyle(
        fontWeight = FontWeight.Bold,
        fontSize = 22.sp,
        lineHeight = 28.sp,
        letterSpacing = (-0.3).sp
    ),
    titleLarge = TextStyle(
        fontWeight = FontWeight.Bold,
        fontSize = 20.sp,
        lineHeight = 26.sp,
        letterSpacing = (-0.2).sp
    ),
    titleMedium = TextStyle(
        fontWeight = FontWeight.SemiBold,
        fontSize = 16.sp,
        lineHeight = 22.sp,
        letterSpacing = 0.sp
    ),
    bodyMedium = TextStyle(
        fontWeight = FontWeight.Normal,
        fontSize = 14.sp,
        lineHeight = 20.sp
    ),
    bodySmall = TextStyle(
        fontWeight = FontWeight.Normal,
        fontSize = 12.sp,
        lineHeight = 16.sp
    ),
    labelMedium = TextStyle(
        fontWeight = FontWeight.Medium,
        fontSize = 12.sp,
        lineHeight = 16.sp,
        letterSpacing = 0.2.sp
    ),
    labelSmall = TextStyle(
        fontWeight = FontWeight.Medium,
        fontSize = 11.sp,
        lineHeight = 14.sp,
        letterSpacing = 0.3.sp
    )
)

@Composable
fun ScanForgeTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = DarkColors,
        typography = FolioTypography,
        content = content
    )
}
