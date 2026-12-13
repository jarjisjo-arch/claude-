package app.hourglass.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import app.hourglass.R

/*
 * "Dune Night": the design system made in Google Stitch. A quiet desert night: deep midnight
 * surfaces, glowing sand-gold, Sora for titles and every big number, Manrope for the rest.
 * The app is always dark.
 */

/** The color tokens. Screens use these through [Hg.colors]. */
@Immutable
data class HgColors(
    val isDark: Boolean,
    /** The page itself. */
    val canvas: Color,
    /** Cards and sheets. */
    val surface: Color,
    /** Things on cards: icon tiles, chips, fields. */
    val raised: Color,
    /** The empty part of progress bars. */
    val track: Color,
    val hairline: Color,
    val hairlineStrong: Color,
    val text: Color,
    val textSecondary: Color,
    val textTertiary: Color,
    /** Sand: links, small highlights, the locked state. */
    val accent: Color,
    /** Main buttons. */
    val primary: Color,
    val onPrimary: Color,
    val good: Color,
    val warn: Color,
    val danger: Color,
    val scrim: Color,
    /** The hourglass's outline. */
    val glass: Color,
)

val DuneNight = HgColors(
    isDark = true,
    canvas = Color(0xFF0E1226),
    surface = Color(0xFF1A1E33),
    raised = Color(0xFF25293E),
    track = Color(0xFF303449),
    hairline = Color(0x10FFFFFF),
    hairlineStrong = Color(0x26FFFFFF),
    text = Color(0xFFDEE1FD),
    textSecondary = Color(0xFFA3A8C3),
    textTertiary = Color(0xFF6E7491),
    accent = Color(0xFFF4B860),
    primary = Color(0xFFF4B860),
    onPrimary = Color(0xFF1A1408),
    good = Color(0xFF66DABC),
    warn = Color(0xFFFFAFA0),
    danger = Color(0xFFFF8C7E),
    scrim = Color(0xB3060818),
    glass = Color(0x4DDEE1FD),
)

/** Colors people pick for their goals. The order matches the colorIndex saved with each goal. */
object GoalPalette {
    private val colors = longArrayOf(
        0xFFF4B860, // sand
        0xFFFFAFA0, // coral
        0xFF66DABC, // mint
        0xFF8FB8FF, // sky
        0xFFB8A4FF, // violet
        0xFFFF9EC7, // rose
        0xFF5CCFE0, // teal
        0xFFB5DB74, // leaf
    )
    private val names = listOf(
        R.string.color_sand, R.string.color_coral, R.string.color_mint, R.string.color_sky,
        R.string.color_violet, R.string.color_rose, R.string.color_teal, R.string.color_leaf,
    )
    val size: Int get() = colors.size
    fun argb(index: Int): Int = colors[index.mod(colors.size)].toInt()
    fun color(index: Int): Color = Color(colors[index.mod(colors.size)])
    /** The color's name, as a string resource. */
    fun nameRes(index: Int): Int = names[index.mod(names.size)]

    /** The goal's color for text and thin lines. */
    @Suppress("UNUSED_PARAMETER")
    fun ink(index: Int, colors: HgColors): Color = color(index)
}

/** Text and icons drawn on top of a goal color. */
val OnGoalColor = Color(0xFF17120A)

/*
 * Each font pairs a Latin face with an Arabic one: Android draws every letter the Latin font
 * doesn't have (Arabic letters and digits) with the Arabic font, so Latin text always looks the
 * same and Arabic text, in either language, gets a face drawn for it.
 */
private val Sora = FontFamily(
    PairedFont(R.font.sora_light, R.font.plex_arabic_medium, FontWeight.Light),
    PairedFont(R.font.sora_semibold, R.font.plex_arabic_semibold, FontWeight.SemiBold),
    PairedFont(R.font.sora_bold, R.font.plex_arabic_bold, FontWeight.Bold),
)
private val Manrope = FontFamily(
    PairedFont(R.font.manrope_medium, R.font.plex_arabic_medium, FontWeight.Medium),
    PairedFont(R.font.manrope_semibold, R.font.plex_arabic_semibold, FontWeight.SemiBold),
    PairedFont(R.font.manrope_bold, R.font.plex_arabic_bold, FontWeight.Bold),
    PairedFont(R.font.manrope_extrabold, R.font.plex_arabic_bold, FontWeight.ExtraBold),
)

private val tight = LineHeightStyle(LineHeightStyle.Alignment.Center, LineHeightStyle.Trim.None)

/** Sora, for titles and numbers. Its digits all take the same width, so clocks don't jiggle. */
private fun display(weight: FontWeight, size: Int, line: Int, tracking: Double = 0.0) = TextStyle(
    fontFamily = Sora,
    fontWeight = weight,
    fontSize = size.sp,
    lineHeight = line.sp,
    letterSpacing = tracking.em,
    lineHeightStyle = tight,
    fontFeatureSettings = "tnum",
)

private fun sans(weight: FontWeight, size: Int, line: Int, tracking: Double = 0.0) = TextStyle(
    fontFamily = Manrope,
    fontWeight = weight,
    fontSize = size.sp,
    lineHeight = line.sp,
    letterSpacing = tracking.em,
    lineHeightStyle = tight,
)

/**
 * The type scale from the Stitch design.
 *
 * Right-to-left (Arabic) screens use it without the tightened spacing of the big styles: Android
 * doesn't space Arabic letters anyway, and measuring Arabic with negative spacing makes short lines
 * wrap in the middle of a word.
 */
class HgType private constructor(tighten: Boolean) {
    private val k = if (tighten) 1.0 else 0.0

    /** Big clocks, in Sora's light weight. */
    val hero = display(FontWeight.Light, 64, 70, tracking = -0.02 * k)
    val displayLarge = display(FontWeight.SemiBold, 44, 50, tracking = -0.025 * k)
    val titleLarge = display(FontWeight.SemiBold, 32, 38, tracking = -0.02 * k)
    val titleMedium = display(FontWeight.SemiBold, 26, 32, tracking = -0.015 * k)
    val titleSmall = display(FontWeight.SemiBold, 17, 22)
    val bodyLarge = sans(FontWeight.Medium, 16, 24)
    val bodyMedium = sans(FontWeight.Medium, 14, 20)
    val bodySmall = sans(FontWeight.SemiBold, 12, 16)
    val labelLarge = sans(FontWeight.Bold, 15, 20)
    val labelMedium = sans(FontWeight.Bold, 13, 16)
    /** Write the text in capitals. */
    val overline = sans(FontWeight.Bold, 11, 14, tracking = 0.14)

    companion object {
        val LeftToRight = HgType(tighten = true)
        val RightToLeft = HgType(tighten = false)
    }
}

/** Shortcuts for screens: `Hg.colors.text`, `Hg.type.titleLarge`. */
object Hg {
    val colors: HgColors
        @Composable @ReadOnlyComposable get() = LocalHgColors.current
    val type: HgType
        @Composable @ReadOnlyComposable get() =
            if (LocalLayoutDirection.current == LayoutDirection.Rtl) HgType.RightToLeft else HgType.LeftToRight
}

val LocalHgColors = staticCompositionLocalOf { DuneNight }

/** Status colors for ahead / behind, tuned for the current theme. */
object StatusColors {
    val good: Color
        @Composable @ReadOnlyComposable get() = Hg.colors.good
    val warn: Color
        @Composable @ReadOnlyComposable get() = Hg.colors.warn
}

// Material's own components (date and time pickers, dialogs, text fields) in the same colors.
private fun materialColors(c: HgColors) = darkColorScheme(
    primary = c.accent,
    onPrimary = c.onPrimary,
    primaryContainer = Color(0xFF3B3328),
    onPrimaryContainer = Color(0xFFFFDDB2),
    secondary = c.accent,
    onSecondary = c.onPrimary,
    secondaryContainer = Color(0xFF3B3328),
    onSecondaryContainer = Color(0xFFFFDDB2),
    tertiary = c.good,
    background = c.canvas,
    onBackground = c.text,
    surface = c.surface,
    onSurface = c.text,
    surfaceVariant = c.raised,
    onSurfaceVariant = c.textSecondary,
    surfaceTint = Color.Transparent,
    surfaceContainerLowest = c.canvas,
    surfaceContainerLow = Color(0xFF161A2E),
    surfaceContainer = c.surface,
    surfaceContainerHigh = c.surface,
    surfaceContainerHighest = c.raised,
    outline = Color(0xFF4A4F6A),
    outlineVariant = Color(0xFF2E3249),
    error = c.danger,
    onError = Color(0xFF3E0702),
    scrim = Color(0xFF05060F),
)

private val MaterialType = Typography(
    displayLarge = HgType.LeftToRight.hero.copy(fontSize = 57.sp, lineHeight = 64.sp),
    displayMedium = HgType.LeftToRight.displayLarge.copy(fontSize = 45.sp, lineHeight = 52.sp),
    displaySmall = HgType.LeftToRight.displayLarge.copy(fontSize = 36.sp, lineHeight = 44.sp),
    headlineLarge = HgType.LeftToRight.titleLarge.copy(fontSize = 32.sp, lineHeight = 40.sp),
    headlineMedium = HgType.LeftToRight.titleMedium.copy(fontSize = 28.sp, lineHeight = 36.sp),
    headlineSmall = HgType.LeftToRight.titleMedium.copy(fontSize = 24.sp, lineHeight = 32.sp),
    titleLarge = HgType.LeftToRight.titleMedium.copy(fontSize = 22.sp, lineHeight = 28.sp),
    titleMedium = HgType.LeftToRight.titleSmall.copy(fontSize = 16.sp),
    titleSmall = HgType.LeftToRight.labelLarge.copy(fontSize = 14.sp),
    bodyLarge = HgType.LeftToRight.bodyLarge,
    bodyMedium = HgType.LeftToRight.bodyMedium,
    bodySmall = HgType.LeftToRight.bodySmall,
    labelLarge = HgType.LeftToRight.labelLarge.copy(fontSize = 14.sp),
    labelMedium = HgType.LeftToRight.labelMedium.copy(fontSize = 12.sp),
    labelSmall = HgType.LeftToRight.bodySmall.copy(fontSize = 11.sp),
)

private val MaterialShapes = Shapes(
    extraSmall = RoundedCornerShape(10.dp),
    small = RoundedCornerShape(14.dp),
    medium = RoundedCornerShape(20.dp),
    large = RoundedCornerShape(28.dp),
    extraLarge = RoundedCornerShape(32.dp),
)

/** The app's look. Dune Night is a dark design, so the app stays dark whatever the phone's setting. */
@Composable
fun HourglassTheme(content: @Composable () -> Unit) {
    CompositionLocalProvider(LocalHgColors provides DuneNight) {
        MaterialTheme(
            colorScheme = materialColors(DuneNight),
            typography = MaterialType,
            shapes = MaterialShapes,
            content = content,
        )
    }
}
