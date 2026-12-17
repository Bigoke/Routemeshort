package za.co.houtenhuiz.routemeshort.ui

import android.app.Activity
import android.graphics.Typeface
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat
import za.co.houtenhuiz.routemeshort.data.ThemeMode

// Colours taken from South African road signs: guidance green, white, and warning orange
val SignGreen = Color(0xFF00694B)
val Doubt = Color(0xFFC25700)

private val light = lightColorScheme(
    primary = SignGreen, onPrimary = Color.White, primaryContainer = Color(0xFFD3EBE1), onPrimaryContainer = Color(0xFF00281B),
    secondary = Color(0xFF45524C), onSecondary = Color.White, secondaryContainer = Color(0xFFE1E8E4), onSecondaryContainer = Color(0xFF17211C),
    background = Color(0xFFF7F9F8), onBackground = Color(0xFF131816), surface = Color(0xFFF7F9F8), onSurface = Color(0xFF131816),
    surfaceVariant = Color(0xFFE6ECE9), onSurfaceVariant = Color(0xFF4A5650), outline = Color(0xFF7A8780), outlineVariant = Color(0xFFD2DAD6),
    surfaceContainerLowest = Color.White, surfaceContainerLow = Color.White, surfaceContainer = Color(0xFFEFF3F1), surfaceContainerHigh = Color(0xFFE9EEEB), surfaceContainerHighest = Color(0xFFE2E8E5),
    tertiary = Doubt, onTertiary = Color.White, tertiaryContainer = Color(0xFFFFE3CC), onTertiaryContainer = Color(0xFF5A2800), error = Color(0xFFB3261E),
)
private val dark = darkColorScheme(
    primary = Color(0xFF5CC9A0), onPrimary = Color(0xFF00301F), primaryContainer = Color(0xFF0B4A35), onPrimaryContainer = Color(0xFFCDEFE0),
    secondary = Color(0xFFB5C3BC), onSecondary = Color(0xFF1F2A25), secondaryContainer = Color(0xFF2B3631), onSecondaryContainer = Color(0xFFDCE6E1),
    background = Color(0xFF0F1311), onBackground = Color(0xFFE6ECE9), surface = Color(0xFF0F1311), onSurface = Color(0xFFE6ECE9),
    surfaceVariant = Color(0xFF29312D), onSurfaceVariant = Color(0xFFAFBBB5), outline = Color(0xFF7F8C85), outlineVariant = Color(0xFF333C38),
    surfaceContainerLowest = Color(0xFF0B0E0D), surfaceContainerLow = Color(0xFF171C1A), surfaceContainer = Color(0xFF1B211E), surfaceContainerHigh = Color(0xFF232A27), surfaceContainerHighest = Color(0xFF2C3430),
    tertiary = Color(0xFFFFB27A), onTertiary = Color(0xFF4A2100), tertiaryContainer = Color(0xFF5A2E0A), onTertiaryContainer = Color(0xFFFFDCC2), error = Color(0xFFFFB4AB),
)

val LocalDark = compositionLocalOf { false }

/** Narrow figures, like those on a distance sign. */
val Sign = FontFamily(Typeface.create("sans-serif-condensed", Typeface.BOLD))
val TimeStyle = TextStyle(fontFamily = Sign, fontSize = 21.sp, lineHeight = 24.sp, fontFeatureSettings = "tnum")

@Composable
fun AppTheme(mode: ThemeMode, content: @Composable () -> Unit) {
    val isDark = when (mode) { ThemeMode.SYSTEM -> isSystemInDarkTheme(); ThemeMode.DARK -> true; ThemeMode.LIGHT -> false }
    val base = Typography()
    val view = LocalView.current
    LaunchedEffect(isDark) {
        val w = (view.context as? Activity)?.window ?: return@LaunchedEffect
        WindowCompat.getInsetsController(w, view).run { isAppearanceLightStatusBars = !isDark; isAppearanceLightNavigationBars = !isDark }
    }
    MaterialTheme(
        colorScheme = if (isDark) dark else light,
        shapes = Shapes(small = RoundedCornerShape(6.dp), medium = RoundedCornerShape(10.dp), large = RoundedCornerShape(14.dp), extraLarge = RoundedCornerShape(20.dp)),
        typography = base.copy(
            titleLarge = base.titleLarge.copy(fontWeight = FontWeight.SemiBold), titleMedium = base.titleMedium.copy(fontWeight = FontWeight.SemiBold),
        ),
    ) { CompositionLocalProvider(LocalDark provides isDark) { content() } }
}
