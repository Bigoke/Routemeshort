package za.co.houtenhuiz.routemeshort.ui

import android.app.Activity
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat
import za.co.houtenhuiz.routemeshort.R
import za.co.houtenhuiz.routemeshort.data.ThemeMode

// Colours taken from South African road signs: guidance green, white, and warning orange
val SignGreen = Color(0xFF00694B)
val DeepGreen = Color(0xFF003D2C)
val Mint = Color(0xFF5CC9A0)
val Doubt = Color(0xFFC25700)
val SignFill = Brush.linearGradient(listOf(Color(0xFF007A57), Color(0xFF004A36)))

private val light = lightColorScheme(
    primary = SignGreen, onPrimary = Color.White, primaryContainer = Color(0xFFDDF1E8), onPrimaryContainer = Color(0xFF00281B),
    secondary = Color(0xFF45524C), onSecondary = Color.White, secondaryContainer = Color(0xFFDDE8E3), onSecondaryContainer = Color(0xFF17211C),
    background = Color(0xFFF3F5F4), onBackground = Color(0xFF0E1412), surface = Color(0xFFF3F5F4), onSurface = Color(0xFF0E1412),
    surfaceVariant = Color(0xFFE6EBE8), onSurfaceVariant = Color(0xFF55615B), outline = Color(0xFF7A8780), outlineVariant = Color(0xFFE2E7E4),
    surfaceContainerLowest = Color.White, surfaceContainerLow = Color.White, surfaceContainer = Color.White, surfaceContainerHigh = Color(0xFFF6F8F7), surfaceContainerHighest = Color(0xFFEBEFED),
    tertiary = Doubt, onTertiary = Color.White, tertiaryContainer = Color(0xFFFFE6D2), onTertiaryContainer = Color(0xFF552500), error = Color(0xFFB3261E), scrim = Color.Black,
)
private val dark = darkColorScheme(
    primary = Mint, onPrimary = Color(0xFF00301F), primaryContainer = Color(0xFF0B4A35), onPrimaryContainer = Color(0xFFCDEFE0),
    secondary = Color(0xFFB5C3BC), onSecondary = Color(0xFF1F2A25), secondaryContainer = Color(0xFF2B3731), onSecondaryContainer = Color(0xFFDCE6E1),
    background = Color(0xFF0C100E), onBackground = Color(0xFFE8EEEB), surface = Color(0xFF0C100E), onSurface = Color(0xFFE8EEEB),
    surfaceVariant = Color(0xFF29312D), onSurfaceVariant = Color(0xFFAEBAB4), outline = Color(0xFF7F8C85), outlineVariant = Color(0xFF2A322E),
    surfaceContainerLowest = Color(0xFF080B0A), surfaceContainerLow = Color(0xFF161C19), surfaceContainer = Color(0xFF181E1B), surfaceContainerHigh = Color(0xFF212926), surfaceContainerHighest = Color(0xFF2B3430),
    tertiary = Color(0xFFFFB27A), onTertiary = Color(0xFF4A2100), tertiaryContainer = Color(0xFF4B2709), onTertiaryContainer = Color(0xFFFFDCC2), error = Color(0xFFFFB4AB), scrim = Color.Black,
)

val LocalDark = compositionLocalOf { false }

/** Overpass, drawn after the lettering on highway signs. */
val Sign = FontFamily(
    Font(R.font.overpass_regular, FontWeight.Normal), Font(R.font.overpass_semibold, FontWeight.SemiBold),
    Font(R.font.overpass_bold, FontWeight.Bold), Font(R.font.overpass_extrabold, FontWeight.ExtraBold),
)
private fun st(size: Int, line: Int, w: FontWeight = FontWeight.Normal, gap: Double = 0.0) = TextStyle(
    fontFamily = Sign, fontSize = size.sp, lineHeight = line.sp, fontWeight = w, letterSpacing = gap.sp,
    platformStyle = PlatformTextStyle(false), lineHeightStyle = LineHeightStyle(LineHeightStyle.Alignment.Center, LineHeightStyle.Trim.None),
)
val TimeStyle = st(21, 25, FontWeight.Bold).copy(fontFeatureSettings = "tnum")

private val type = Typography(
    displaySmall = st(36, 42, FontWeight.ExtraBold, -0.6), headlineLarge = st(32, 38, FontWeight.ExtraBold, -0.5), headlineMedium = st(30, 36, FontWeight.ExtraBold, -0.6), headlineSmall = st(24, 30, FontWeight.Bold, -0.2),
    titleLarge = st(21, 27, FontWeight.Bold), titleMedium = st(17, 23, FontWeight.Bold), titleSmall = st(14, 19, FontWeight.Bold),
    bodyLarge = st(16, 23), bodyMedium = st(14, 20), bodySmall = st(13, 18), labelLarge = st(15, 20, FontWeight.Bold), labelMedium = st(12, 16, FontWeight.Bold, 0.2), labelSmall = st(11, 15, FontWeight.SemiBold),
)

@Composable
fun AppTheme(mode: ThemeMode, content: @Composable () -> Unit) {
    val isDark = when (mode) { ThemeMode.SYSTEM -> isSystemInDarkTheme(); ThemeMode.DARK -> true; ThemeMode.LIGHT -> false }
    val view = LocalView.current
    LaunchedEffect(isDark) {
        val w = (view.context as? Activity)?.window ?: return@LaunchedEffect
        WindowCompat.getInsetsController(w, view).run { isAppearanceLightStatusBars = !isDark; isAppearanceLightNavigationBars = !isDark }
    }
    MaterialTheme(
        colorScheme = if (isDark) dark else light, typography = type,
        shapes = Shapes(extraSmall = RoundedCornerShape(8.dp), small = RoundedCornerShape(10.dp), medium = RoundedCornerShape(14.dp), large = RoundedCornerShape(20.dp), extraLarge = RoundedCornerShape(28.dp)),
    ) { CompositionLocalProvider(LocalDark provides isDark) { content() } }
}
