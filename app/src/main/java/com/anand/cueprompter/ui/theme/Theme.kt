package com.anand.cueprompter.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import androidx.compose.material3.Typography

object CueColors {
    val Background = Color(0xFF0A0A0C)
    val Surface = Color(0xFF131317)
    val SurfaceElevated = Color(0xFF1C1C22)
    val Border = Color(0xFF282830)
    val Accent = Color(0xFFFFE500)
    val AccentMuted = Color(0x33FFE500)
    val TextPrimary = Color(0xFFF5F5F7)
    val TextSecondary = Color(0xFF9CA3AF)
    val RecordRed = Color(0xFFEF4444)
    val VoiceGreen = Color(0xFF10B981)
}

private val CueDarkScheme = darkColorScheme(
    primary = CueColors.Accent,
    onPrimary = Color.Black,
    secondary = CueColors.VoiceGreen,
    onSecondary = Color.Black,
    background = CueColors.Background,
    onBackground = CueColors.TextPrimary,
    surface = CueColors.Surface,
    onSurface = CueColors.TextPrimary,
    surfaceVariant = CueColors.SurfaceElevated,
    onSurfaceVariant = CueColors.TextSecondary,
    outline = CueColors.Border,
    error = CueColors.RecordRed,
)

private val CueTypography = Typography(
    headlineMedium = TextStyle(
        fontWeight = FontWeight.Bold,
        fontSize = 24.sp,
        letterSpacing = (-0.5).sp,
        color = CueColors.TextPrimary
    ),
    titleMedium = TextStyle(
        fontWeight = FontWeight.SemiBold,
        fontSize = 17.sp,
        color = CueColors.TextPrimary
    ),
    bodyMedium = TextStyle(
        fontWeight = FontWeight.Normal,
        fontSize = 15.sp,
        lineHeight = 22.sp,
        color = CueColors.TextPrimary
    ),
    labelMedium = TextStyle(
        fontWeight = FontWeight.Medium,
        fontSize = 12.sp,
        letterSpacing = 0.3.sp,
        color = CueColors.TextSecondary
    )
)

@Composable
fun CueTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = CueDarkScheme,
        typography = CueTypography,
        content = content
    )
}
