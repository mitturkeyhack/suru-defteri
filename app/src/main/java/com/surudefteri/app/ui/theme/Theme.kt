package com.surudefteri.app.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

// Onaylı tasarım: koyu çayır yeşili + kehribar turuncu + krem. Güneş altında okunaklı.
val Meadow = Color(0xFF2E6B4F)
val MeadowDark = Color(0xFF1F3D30)
val MeadowSoft = Color(0xFFE6EFE8)
val Wheat = Color(0xFFE08A1E)
val WheatSoft = Color(0xFFFBE9D2)
val WheatInk = Color(0xFF1C1306)
val Cream = Color(0xFFF4F1EA)
val Paper = Color(0xFFFFFFFF)
val Soil = Color(0xFF1C2420)
val SoilDim = Color(0xFF5C665F)
val Line = Color(0xFFD9D3C6)
val Alert = Color(0xFFB3541E)
val Night = Color(0xFF111612)
val NightCard = Color(0xFF1C241F)

private val scheme = lightColorScheme(
    primary = Meadow,
    onPrimary = Color.White,
    primaryContainer = MeadowSoft,
    onPrimaryContainer = MeadowDark,
    secondary = Wheat,
    onSecondary = Soil,
    secondaryContainer = WheatSoft,
    onSecondaryContainer = Soil,
    background = Cream,
    onBackground = Soil,
    surface = Cream,
    onSurface = Soil,
    surfaceVariant = Paper,
    onSurfaceVariant = SoilDim,
    surfaceContainer = Paper,
    surfaceContainerHigh = Color(0xFFF3ECDD),
    surfaceContainerHighest = Line,
    outline = Line,
    outlineVariant = Line,
    error = Alert,
)

private val base = Typography()
private val typography = base.copy(
    displaySmall = base.displaySmall.copy(fontWeight = FontWeight.Bold),
    headlineMedium = base.headlineMedium.copy(fontWeight = FontWeight.Bold, letterSpacing = (-0.5).sp),
    titleLarge = base.titleLarge.copy(fontWeight = FontWeight.Bold),
    titleMedium = base.titleMedium.copy(fontWeight = FontWeight.SemiBold),
    labelLarge = base.labelLarge.copy(fontWeight = FontWeight.SemiBold),
)

@Composable
fun SuruTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = scheme, typography = typography, content = content)
}
