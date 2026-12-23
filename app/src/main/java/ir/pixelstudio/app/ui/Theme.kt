package ir.pixelstudio.app.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import ir.pixelstudio.app.R
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

// One calm palette for the whole app: neutral ink surfaces + one warm amber accent.
private val DarkColors = darkColorScheme(
    primary = Color(0xFFFFB454),
    onPrimary = Color(0xFF2A1800),
    primaryContainer = Color(0xFF4A2F00),
    onPrimaryContainer = Color(0xFFFFDDB3),
    secondary = Color(0xFF9DCBFF),
    onSecondary = Color(0xFF00325A),
    background = Color(0xFF0E0D12),
    onBackground = Color(0xFFEDEAF2),
    surface = Color(0xFF17161D),
    onSurface = Color(0xFFEDEAF2),
    surfaceVariant = Color(0xFF24222D),
    onSurfaceVariant = Color(0xFFB9B4C4),
    outline = Color(0xFF8A8596),
    outlineVariant = Color(0xFF34323F),
    error = Color(0xFFFF8A8A),
    onError = Color(0xFF3A0B0B),
    errorContainer = Color(0xFF3B1D1D),
    onErrorContainer = Color(0xFFFFDADA),
)

private val LightColors = lightColorScheme(
    primary = Color(0xFF8A4300),
    onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFFFFE2C2),
    onPrimaryContainer = Color(0xFF2A1500),
    secondary = Color(0xFF00658C),
    onSecondary = Color(0xFFFFFFFF),
    background = Color(0xFFFAF8F5),
    onBackground = Color(0xFF1C1B1F),
    surface = Color(0xFFFFFFFF),
    onSurface = Color(0xFF1C1B1F),
    surfaceVariant = Color(0xFFF0EEE9),
    onSurfaceVariant = Color(0xFF5B5762),
    outline = Color(0xFF7F7A86),
    outlineVariant = Color(0xFFDDD9E0),
    error = Color(0xFFB3261E),
    onError = Color(0xFFFFFFFF),
    errorContainer = Color(0xFFFCE6E4),
    onErrorContainer = Color(0xFF410E0B),
)

// Bundled Vazirmatn (SIL OFL-1.1): consistent Persian rendering on every phone.
private val Vazirmatn = FontFamily(
    Font(R.font.vazirmatn_regular, FontWeight.Normal),
    Font(R.font.vazirmatn_regular, FontWeight.Medium),
    Font(R.font.vazirmatn_bold, FontWeight.SemiBold),
    Font(R.font.vazirmatn_bold, FontWeight.Bold),
)

// One readable Persian-friendly sans style with calm line heights.
private val AppTypography = Typography(
    headlineSmall = TextStyle(
        fontFamily = Vazirmatn,
        fontWeight = FontWeight.Bold,
        fontSize = 22.sp,
        lineHeight = 30.sp,
    ),
    titleLarge = TextStyle(
        fontFamily = Vazirmatn,
        fontWeight = FontWeight.Bold,
        fontSize = 19.sp,
        lineHeight = 28.sp,
    ),
    titleMedium = TextStyle(
        fontFamily = Vazirmatn,
        fontWeight = FontWeight.SemiBold,
        fontSize = 16.sp,
        lineHeight = 26.sp,
    ),
    bodyLarge = TextStyle(
        fontFamily = Vazirmatn,
        fontWeight = FontWeight.Normal,
        fontSize = 15.sp,
        lineHeight = 25.sp,
    ),
    bodyMedium = TextStyle(
        fontFamily = Vazirmatn,
        fontWeight = FontWeight.Normal,
        fontSize = 14.sp,
        lineHeight = 23.sp,
    ),
    bodySmall = TextStyle(
        fontFamily = Vazirmatn,
        fontWeight = FontWeight.Normal,
        fontSize = 12.5.sp,
        lineHeight = 20.sp,
    ),
    labelLarge = TextStyle(
        fontFamily = Vazirmatn,
        fontWeight = FontWeight.SemiBold,
        fontSize = 14.sp,
        lineHeight = 20.sp,
    ),
    labelMedium = TextStyle(
        fontFamily = Vazirmatn,
        fontWeight = FontWeight.Medium,
        fontSize = 12.5.sp,
        lineHeight = 18.sp,
    ),
    labelSmall = TextStyle(
        fontFamily = Vazirmatn,
        fontWeight = FontWeight.Medium,
        fontSize = 11.5.sp,
        lineHeight = 16.sp,
    ),
)

// One radius language: 16dp cards/sheets, 12dp controls/chips, 14dp segments.
private val AppShapes = Shapes(
    extraSmall = RoundedCornerShape(10.dp),
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(20.dp),
    extraLarge = RoundedCornerShape(24.dp),
)

@Composable
fun PixelStudioTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = if (isSystemInDarkTheme()) DarkColors else LightColors,
        typography = AppTypography,
        shapes = AppShapes,
        content = content,
    )
}
