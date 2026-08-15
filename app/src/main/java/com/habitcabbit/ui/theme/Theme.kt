package com.habitcabbit.ui.theme

import android.app.Activity
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat

// ---- Garden palette ----------------------------------------------------------
// Habit Cabbit's identity: warm cream paper, carrot accent, garden green.
// Habits are things you grow. 🥕🌱

val Cream = Color(0xFFF7F2E7)        // light background
val CreamDeep = Color(0xFFF1EAD9)    // raised surfaces on cream
val CreamDeeper = Color(0xFFEBE2CC)
val Ink = Color(0xFF3A352C)          // text on cream
val InkFaint = Color(0xFF8A8171)     // secondary text
val Outline = Color(0xFFCBC0A8)

val Soil = Color(0xFF211D16)         // dark background (rich soil)
val SoilRaised = Color(0xFF2A251C)
val SoilRaisedMore = Color(0xFF332D22)
val Parchment = Color(0xFFE9E1CF)    // text on soil
val ParchmentFaint = Color(0xFFA69B85)
val OutlineDark = Color(0xFF564E3E)

// Accent choices (Themes screen). Each has a light-mode and dark-mode variant.
enum class Accent(val label: String, val light: Color, val dark: Color) {
    Carrot("Carrot", Color(0xFFD97E2F), Color(0xFFE89B55)),
    Clover("Clover", Color(0xFF5F8350), Color(0xFF8FAE7C)),
    Blossom("Blossom", Color(0xFFBC6E7E), Color(0xFFD89AA6)),
}

// Secondary stays garden-green regardless of accent (unless the accent IS green,
// in which case carrot steps in as the counterpoint).
private fun secondaryFor(a: Accent, dark: Boolean): Color = when (a) {
    Accent.Clover -> if (dark) Accent.Carrot.dark else Accent.Carrot.light
    else -> if (dark) Accent.Clover.dark else Accent.Clover.light
}

enum class ThemeMode { System, Light, Dark }

private fun gardenLight(accent: Accent) = lightColorScheme(
    primary = accent.light,
    onPrimary = Color(0xFFFFFBF2),
    primaryContainer = accent.light.copy(alpha = 0.16f).compositeOverCream(),
    onPrimaryContainer = Ink,
    secondary = secondaryFor(accent, dark = false),
    onSecondary = Cream,
    secondaryContainer = Color(0xFFDFE6D3),   // soft sage tint — selected chips
    onSecondaryContainer = Ink,
    tertiary = Color(0xFF9A7B4F),             // warm ochre — M3's third wheel, kept on-palette
    onTertiary = Cream,
    tertiaryContainer = Color(0xFFEEDFC4),    // time-picker period selector etc.
    onTertiaryContainer = Ink,
    background = Cream,
    onBackground = Ink,
    surface = Cream,
    onSurface = Ink,
    surfaceVariant = CreamDeep,
    onSurfaceVariant = InkFaint,
    // Menus/dialogs/text fields pull from the container roles — set them all,
    // or M3 defaults leak purple-tinted grays in (bukojo lesson).
    surfaceContainerLowest = Cream,
    surfaceContainerLow = CreamDeep,
    surfaceContainer = CreamDeep,
    surfaceContainerHigh = CreamDeeper,
    surfaceContainerHighest = CreamDeeper,
    outline = Outline,
    outlineVariant = Outline.copy(alpha = 0.5f),
    error = Color(0xFFA84F38),
    onError = Cream,
)

private fun gardenDark(accent: Accent) = darkColorScheme(
    primary = accent.dark,
    onPrimary = Soil,
    primaryContainer = SoilRaisedMore,
    onPrimaryContainer = Parchment,
    secondary = secondaryFor(accent, dark = true),
    onSecondary = Soil,
    secondaryContainer = Color(0xFF3E4433),   // deep moss — selected chips
    onSecondaryContainer = Parchment,
    tertiary = Color(0xFFC4A575),
    onTertiary = Soil,
    tertiaryContainer = Color(0xFF4A4130),    // time-picker period selector etc.
    onTertiaryContainer = Parchment,
    background = Soil,
    onBackground = Parchment,
    surface = Soil,
    onSurface = Parchment,
    surfaceVariant = SoilRaised,
    onSurfaceVariant = ParchmentFaint,
    surfaceContainerLowest = Soil,
    surfaceContainerLow = SoilRaised,
    surfaceContainer = SoilRaised,
    surfaceContainerHigh = SoilRaisedMore,
    surfaceContainerHighest = SoilRaisedMore,
    outline = OutlineDark,
    outlineVariant = OutlineDark.copy(alpha = 0.5f),
    error = Color(0xFFD98570),
    onError = Soil,
)

// Composite a translucent accent over cream so containers stay opaque.
private fun Color.compositeOverCream(): Color {
    val a = alpha
    return Color(
        red = red * a + Cream.red * (1 - a),
        green = green * a + Cream.green * (1 - a),
        blue = blue * a + Cream.blue * (1 - a),
    )
}

// Serif headlines give the paper-journal feel; body stays the system sans.
private val GardenTypography = Typography().let { t ->
    t.copy(
        headlineSmall = t.headlineSmall.copy(fontFamily = FontFamily.Serif, fontWeight = FontWeight.Bold),
        titleLarge = t.titleLarge.copy(fontFamily = FontFamily.Serif, fontWeight = FontWeight.Bold),
        titleMedium = t.titleMedium.copy(fontFamily = FontFamily.Serif, fontWeight = FontWeight.SemiBold),
        labelSmall = t.labelSmall.copy(letterSpacing = 1.2.sp),
    )
}

@Composable
fun HabitCabbitTheme(
    mode: ThemeMode,
    accent: Accent,
    content: @Composable () -> Unit,
) {
    val dark = when (mode) {
        ThemeMode.System -> isSystemInDarkTheme()
        ThemeMode.Light -> false
        ThemeMode.Dark -> true
    }
    val scheme = if (dark) gardenDark(accent) else gardenLight(accent)

    // Keep the system bars matching the chosen theme even when it overrides the
    // system setting (a values-night resource can't know about the in-app choice).
    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            val window = (view.context as Activity).window
            @Suppress("DEPRECATION") // fine pre-edge-to-edge; app doesn't draw behind bars
            run {
                window.statusBarColor = scheme.background.toArgb()
                window.navigationBarColor = scheme.background.toArgb()
            }
            WindowCompat.getInsetsController(window, view).apply {
                isAppearanceLightStatusBars = !dark
                isAppearanceLightNavigationBars = !dark
            }
        }
    }

    MaterialTheme(colorScheme = scheme, typography = GardenTypography, content = content)
}
