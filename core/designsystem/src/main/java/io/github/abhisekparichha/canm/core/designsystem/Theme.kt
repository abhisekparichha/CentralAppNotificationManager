package io.github.abhisekparichha.canm.core.designsystem

import android.app.Activity
import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat
import io.github.abhisekparichha.canm.core.model.ThemePreference

/**
 * Tonal surface hierarchy inspired by Material 3 Expressive (UX Design Award | Product 2026)
 * with restrained, high-contrast calm suitable for a privacy-first utility.
 */
private val FallbackLightScheme = lightColorScheme(
    primary = Color(0xFF1A5E59),
    onPrimary = Color.White,
    primaryContainer = Color(0xFFCDE9E5),
    onPrimaryContainer = Color(0xFF062C29),
    secondary = Color(0xFF476360),
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFDAE9E7),
    onSecondaryContainer = Color(0xFF162B29),
    tertiary = Color(0xFF4B5F7A),
    onTertiary = Color.White,
    tertiaryContainer = Color(0xFFD9E4F5),
    onTertiaryContainer = Color(0xFF142740),
    background = Color(0xFFF3F6F5),
    onBackground = Color(0xFF141818),
    surface = Color(0xFFF3F6F5),
    onSurface = Color(0xFF141818),
    surfaceContainerLowest = Color(0xFFFFFFFF),
    surfaceContainerLow = Color(0xFFF9FBFA),
    surfaceContainer = Color(0xFFECF0EF),
    surfaceContainerHigh = Color(0xFFE5EAE9),
    surfaceContainerHighest = Color(0xFFDEE4E3),
    surfaceVariant = Color(0xFFE3E9E8),
    onSurfaceVariant = Color(0xFF3E4948),
    outline = Color(0xFFC4CDCC),
    outlineVariant = Color(0xFFD8DFDE),
    error = Color(0xFFAD2B22),
    errorContainer = Color(0xFFFCE8E6),
    onErrorContainer = Color(0xFF601410)
)

private val FallbackDarkScheme = darkColorScheme(
    primary = Color(0xFF83C9C1),
    onPrimary = Color(0xFF07312E),
    primaryContainer = Color(0xFF154945),
    onPrimaryContainer = Color(0xFFCDE9E5),
    secondary = Color(0xFFAFC7C4),
    onSecondary = Color(0xFF1D3331),
    secondaryContainer = Color(0xFF283D3B),
    onSecondaryContainer = Color(0xFFDAE9E7),
    tertiary = Color(0xFFB3C7E6),
    onTertiary = Color(0xFF1B304D),
    tertiaryContainer = Color(0xFF2B415E),
    onTertiaryContainer = Color(0xFFD9E4F5),
    background = Color(0xFF0E1212),
    onBackground = Color(0xFFE7ECEC),
    surface = Color(0xFF0E1212),
    onSurface = Color(0xFFE7ECEC),
    surfaceContainerLowest = Color(0xFF0A0D0D),
    surfaceContainerLow = Color(0xFF151A1A),
    surfaceContainer = Color(0xFF1A2020),
    surfaceContainerHigh = Color(0xFF212828),
    surfaceContainerHighest = Color(0xFF293131),
    surfaceVariant = Color(0xFF202727),
    onSurfaceVariant = Color(0xFFB4BFBE),
    outline = Color(0xFF3A4443),
    outlineVariant = Color(0xFF283030),
    error = Color(0xFFF2B8B5),
    errorContainer = Color(0xFF531B17),
    onErrorContainer = Color(0xFFFCE8E6)
)

private val TrueBlackScheme = FallbackDarkScheme.copy(
    background = Color.Black,
    surface = Color.Black,
    surfaceContainerLowest = Color.Black,
    surfaceContainerLow = Color(0xFF0E0F0F),
    surfaceContainer = Color(0xFF141616),
    surfaceContainerHigh = Color(0xFF1B1E1E),
    surfaceContainerHighest = Color(0xFF222626),
    surfaceVariant = Color(0xFF171A1A),
    outline = Color(0xFF303535),
    outlineVariant = Color(0xFF202424)
)

/**
 * Emphasized typescale inspired by Material 3 Expressive (2026) and Tide Guide (ADA 2026):
 * bold tabular numerals for glanceable figures, calm readable body hierarchy.
 */
val CanmTypography = Typography(
    displayMedium = TextStyle(
        fontSize = 36.sp,
        lineHeight = 42.sp,
        fontWeight = FontWeight.Bold,
        letterSpacing = (-0.8).sp,
        fontFeatureSettings = "tnum"
    ),
    displaySmall = TextStyle(
        fontSize = 28.sp,
        lineHeight = 34.sp,
        fontWeight = FontWeight.SemiBold,
        letterSpacing = (-0.5).sp,
        fontFeatureSettings = "tnum"
    ),
    headlineSmall = TextStyle(
        fontSize = 24.sp,
        lineHeight = 30.sp,
        fontWeight = FontWeight.SemiBold,
        letterSpacing = (-0.3).sp
    ),
    titleLarge = TextStyle(
        fontSize = 20.sp,
        lineHeight = 26.sp,
        fontWeight = FontWeight.SemiBold,
        letterSpacing = (-0.2).sp
    ),
    titleMedium = TextStyle(
        fontSize = 15.sp,
        lineHeight = 21.sp,
        fontWeight = FontWeight.SemiBold
    ),
    bodyLarge = TextStyle(
        fontSize = 15.sp,
        lineHeight = 22.sp
    ),
    bodyMedium = TextStyle(
        fontSize = 14.sp,
        lineHeight = 20.sp
    ),
    labelLarge = TextStyle(
        fontSize = 13.sp,
        lineHeight = 18.sp,
        fontWeight = FontWeight.SemiBold,
        fontFeatureSettings = "tnum"
    ),
    labelMedium = TextStyle(
        fontSize = 12.sp,
        lineHeight = 16.sp,
        fontWeight = FontWeight.Medium,
        fontFeatureSettings = "tnum"
    )
)

@Composable
fun CanmTheme(
    themePreference: ThemePreference = ThemePreference.SYSTEM,
    dynamicColor: Boolean = false,
    content: @Composable () -> Unit
) {
    val context = LocalContext.current
    val view = LocalView.current
    val useDark = when (themePreference) {
        ThemePreference.SYSTEM -> isSystemInDarkTheme()
        ThemePreference.LIGHT -> false
        ThemePreference.DARK, ThemePreference.BLACK -> true
    }

    val colorScheme = when {
        themePreference == ThemePreference.BLACK -> TrueBlackScheme
        dynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S -> {
            if (useDark) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        }
        useDark -> FallbackDarkScheme
        else -> FallbackLightScheme
    }

    if (!view.isInEditMode) {
        SideEffect {
            val window = (view.context as? Activity)?.window ?: return@SideEffect
            val controller = WindowCompat.getInsetsController(window, view)
            controller.isAppearanceLightStatusBars = !useDark
            controller.isAppearanceLightNavigationBars = !useDark
        }
    }

    MaterialTheme(
        colorScheme = colorScheme,
        typography = CanmTypography,
        content = content
    )
}
