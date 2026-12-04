package com.example.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

enum class AppThemeMode(val wire: String, val displayName: String, val requiresPremium: Boolean) {
    DEFAULT_GREEN("DEFAULT_GREEN", "MovieBox Emerald", false),
    GOLDEN_ROYAL("GOLDEN_ROYAL", "Royal Golden (VIP)", true),
    AMOLED_BLACK("AMOLED_BLACK", "AMOLED Pitch Black", false),
    OCEAN_BLUE("OCEAN_BLUE", "Midnight Ocean", true);

    companion object {
        fun fromWire(raw: String?): AppThemeMode =
            entries.firstOrNull { it.wire.equals(raw?.trim(), ignoreCase = true) } ?: DEFAULT_GREEN
    }
}

data class AppThemePalette(
    val mode: AppThemeMode = AppThemeMode.DEFAULT_GREEN,
    val brand: Color = MovieBoxBrand,
    val brandBright: Color = MovieBoxBrandBright,
    val brandAccentEnd: Color = MovieBoxBrandBlue,
    val brandDarkBg: Color = MovieBoxBrandDarkBg,
    val navBarBg: Color = MovieBoxNavBarBg,
    val surfaceBg: Color = SurfaceDark,
    val cardBg: Color = SurfaceVariantDark,
    val border: Color = MovieBoxBorder,
    val background: Color = SpaceDark
)

val LocalGoldenThemeActive = staticCompositionLocalOf { false }
val LocalAppThemePalette = staticCompositionLocalOf { AppThemePalette() }

object ProphecySpacing {
    val xs = 4.dp
    val sm = 8.dp
    val md = 12.dp
    val lg = 16.dp
    val xl = 24.dp
    val xxl = 32.dp
}

object ProphecyRadius {
    val sm = 8.dp
    val md = 12.dp
    val lg = 16.dp
    val xl = 24.dp
}

private val ProphecyDarkColorScheme = darkColorScheme(
    primary = AccentIndigo,
    onPrimary = Color.White,
    primaryContainer = AccentIndigo.copy(alpha = 0.22f),
    onPrimaryContainer = TextPrimary,
    secondary = AccentCyan,
    onSecondary = SpaceDark,
    secondaryContainer = SurfaceVariantDark,
    onSecondaryContainer = TextPrimary,
    tertiary = AccentGold,
    onTertiary = SpaceDark,
    background = SpaceDark,
    onBackground = TextPrimary,
    surface = SurfaceDark,
    onSurface = TextPrimary,
    surfaceVariant = SurfaceVariantDark,
    onSurfaceVariant = TextSecondary,
    outline = SurfaceHighlight,
    error = ErrorRed,
    onError = Color.White
)

private val ProphecyLightColorScheme = lightColorScheme(
    primary = Color(0xFF07B84E),
    onPrimary = Color.White,
    primaryContainer = Color(0xFFDFF7E4),
    onPrimaryContainer = LightTextPrimary,
    secondary = Color(0xFF2166E5),
    onSecondary = Color.White,
    secondaryContainer = LightSurfaceVariant,
    onSecondaryContainer = LightTextPrimary,
    tertiary = Color(0xFFFFB800),
    onTertiary = Color.Black,
    background = LightBackground,
    onBackground = LightTextPrimary,
    surface = LightSurface,
    onSurface = LightTextPrimary,
    surfaceVariant = LightSurfaceVariant,
    onSurfaceVariant = LightTextSecondary,
    outline = LightDivider,
    error = Color(0xFFD63946),
    onError = Color.White
)

private val ProphecyGoldenColorScheme = darkColorScheme(
    primary = GoldenAccent,
    onPrimary = Color.Black,
    primaryContainer = GoldenAccent.copy(alpha = 0.26f),
    onPrimaryContainer = Color(0xFFFFF8E1),
    secondary = GoldenAccentBright,
    onSecondary = Color.Black,
    secondaryContainer = GoldenDarkBg,
    onSecondaryContainer = Color(0xFFFFF3C4),
    tertiary = AccentGold,
    onTertiary = Color.Black,
    background = Color(0xFF0E0B05),
    onBackground = TextPrimary,
    surface = Color(0xFF191409),
    onSurface = TextPrimary,
    surfaceVariant = Color(0xFF261E0D),
    onSurfaceVariant = Color(0xFFD6C79C),
    outline = GoldenBorder,
    error = ErrorRed,
    onError = Color.White
)

private val ProphecyAmoledColorScheme = ProphecyDarkColorScheme.copy(
    background = Color(0xFF000000),
    surface = Color(0xFF0B0C0E),
    surfaceVariant = Color(0xFF15171C)
)

private val ProphecyOceanColorScheme = ProphecyDarkColorScheme.copy(
    primary = Color(0xFF2563EB),
    secondary = Color(0xFF38BDF8),
    primaryContainer = Color(0xFF1E3A8A).copy(alpha = 0.35f),
    background = Color(0xFF080D18),
    surface = Color(0xFF101828),
    surfaceVariant = Color(0xFF182235)
)

@Composable
fun ProphecyVerseTheme(
    darkTheme: Boolean = true,
    goldenTheme: Boolean = false,
    themeMode: AppThemeMode = if (goldenTheme) AppThemeMode.GOLDEN_ROYAL else AppThemeMode.DEFAULT_GREEN,
    dynamicColor: Boolean = false,
    content: @Composable () -> Unit
) {
    val effectiveMode = if (goldenTheme) AppThemeMode.GOLDEN_ROYAL else themeMode
    val colorScheme = when {
        effectiveMode == AppThemeMode.GOLDEN_ROYAL -> ProphecyGoldenColorScheme
        effectiveMode == AppThemeMode.AMOLED_BLACK -> ProphecyAmoledColorScheme
        effectiveMode == AppThemeMode.OCEAN_BLUE -> ProphecyOceanColorScheme
        darkTheme -> ProphecyDarkColorScheme
        else -> ProphecyLightColorScheme
    }
    val palette = when (effectiveMode) {
        AppThemeMode.GOLDEN_ROYAL -> AppThemePalette(
            mode = effectiveMode,
            brand = GoldenAccent,
            brandBright = GoldenAccentBright,
            brandAccentEnd = Color(0xFFF59E0B),
            brandDarkBg = GoldenDarkBg,
            navBarBg = Color(0xFF141007),
            surfaceBg = Color(0xFF191409),
            cardBg = Color(0xFF261E0D),
            border = GoldenBorder,
            background = Color(0xFF0E0B05)
        )
        AppThemeMode.AMOLED_BLACK -> AppThemePalette(
            mode = effectiveMode,
            navBarBg = Color(0xFF050506),
            surfaceBg = Color(0xFF0B0C0E),
            cardBg = Color(0xFF15171C),
            background = Color(0xFF000000)
        )
        AppThemeMode.OCEAN_BLUE -> AppThemePalette(
            mode = effectiveMode,
            brand = Color(0xFF2563EB),
            brandBright = Color(0xFF38BDF8),
            brandAccentEnd = Color(0xFF818CF8),
            brandDarkBg = Color(0xFF0F1E3D),
            navBarBg = Color(0xFF0B111E),
            surfaceBg = Color(0xFF101828),
            cardBg = Color(0xFF182235),
            border = Color(0x3338BDF8),
            background = Color(0xFF080D18)
        )
        AppThemeMode.DEFAULT_GREEN -> AppThemePalette()
    }

    CompositionLocalProvider(
        LocalGoldenThemeActive provides (effectiveMode == AppThemeMode.GOLDEN_ROYAL),
        LocalAppThemePalette provides palette
    ) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = Typography,
            content = content
        )
    }
}

@Composable
fun MyApplicationTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    dynamicColor: Boolean = true,
    content: @Composable () -> Unit
) {
    ProphecyVerseTheme(
        darkTheme = darkTheme,
        goldenTheme = false,
        dynamicColor = dynamicColor,
        content = content
    )
}
