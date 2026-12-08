package app.hourglass.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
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
 * "Sand & Dusk": the design system from the Figma file. Warm night and warm paper, sand as the
 * accent, a soft serif (Fraunces) for numbers and titles and a rounded sans (Manrope) for the rest.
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

val NightColors = HgColors(
    isDark = true,
    canvas = Color(0xFF0D0C12),
    surface = Color(0xFF17151D),
    raised = Color(0xFF221F29),
    track = Color(0xFF2C2835),
    hairline = Color(0x14FFFFFF),
    hairlineStrong = Color(0x2EFFFFFF),
    text = Color(0xFFF6F1E9),
    textSecondary = Color(0xFFABA5B4),
    textTertiary = Color(0xFF6F697A),
    accent = Color(0xFFF4B65C),
    primary = Color(0xFFF4B65C),
    onPrimary = Color(0xFF1A1308),
    good = Color(0xFF74D6A9),
    warn = Color(0xFFFFB079),
    danger = Color(0xFFFF8E84),
    scrim = Color(0xA805040A),
    glass = Color(0x33FFFFFF),
)

val DayColors = HgColors(
    isDark = false,
    canvas = Color(0xFFF4EEE5),
    surface = Color(0xFFFFFCF7),
    raised = Color(0xFFEFE8DD),
    track = Color(0xFFE5DCCD),
    hairline = Color(0x141E1912),
    hairlineStrong = Color(0x2E1E1912),
    text = Color(0xFF1E1912),
    textSecondary = Color(0xFF6F6558),
    textTertiary = Color(0xFFA2978A),
    accent = Color(0xFFA8650A),
    primary = Color(0xFF1E1912),
    onPrimary = Color(0xFFFFF9F0),
    good = Color(0xFF1E8A5C),
    warn = Color(0xFFB4541D),
    danger = Color(0xFFB42A20),
    scrim = Color(0x661E1912),
    glass = Color(0x381E1912),
)

/** Colors people pick for their goals. The order matches the colorIndex saved with each goal. */
object GoalPalette {
    private val colors = longArrayOf(
        0xFFF4B65C, // sand
        0xFFFF8A70, // coral
        0xFF5BD6A4, // mint
        0xFF6CA9FF, // sky
        0xFFA98CFF, // violet
        0xFFFF7EB0, // rose
        0xFF3CC8D0, // teal
        0xFFA6D65B, // leaf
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

    /** The goal's color for text and thin lines: as is at night, deepened on paper so it stays readable. */
    fun ink(index: Int, colors: HgColors): Color =
        if (colors.isDark) color(index) else lerp(color(index), Color(0xFF1E1912), 0.45f)
}

/** Text and icons drawn on top of a goal color. */
val OnGoalColor = Color(0xFF17120A)

/*
 * Each font pairs a Latin face with an Arabic one: Android draws every letter the Latin font
 * doesn't have (Arabic letters and digits) with the Arabic font, so Latin text always looks the
 * same and Arabic text, in either language, gets a face drawn for it.
 */
private val FrauncesDisplay = FontFamily(PairedFont(R.font.fraunces_display, R.font.markazi_semibold, FontWeight.SemiBold))
private val FrauncesTitle = FontFamily(PairedFont(R.font.fraunces_title, R.font.markazi_semibold, FontWeight.SemiBold))
private val Manrope = FontFamily(
    PairedFont(R.font.manrope_medium, R.font.plex_arabic_medium, FontWeight.Medium),
    PairedFont(R.font.manrope_semibold, R.font.plex_arabic_semibold, FontWeight.SemiBold),
    PairedFont(R.font.manrope_bold, R.font.plex_arabic_bold, FontWeight.Bold),
    PairedFont(R.font.manrope_extrabold, R.font.plex_arabic_bold, FontWeight.ExtraBold),
)

private val tight = LineHeightStyle(LineHeightStyle.Alignment.Center, LineHeightStyle.Trim.None)

private fun serif(display: Boolean, size: Int, line: Int, tracking: Double = 0.0) = TextStyle(
    fontFamily = if (display) FrauncesDisplay else FrauncesTitle,
    fontWeight = FontWeight.SemiBold,
    fontSize = size.sp,
    lineHeight = line.sp,
    letterSpacing = tracking.em,
    lineHeightStyle = tight,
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
 * The type scale from the Figma file.
 *
 * Right-to-left (Arabic) screens use it without the tightened spacing of the big serif styles:
 * Android doesn't space Arabic letters anyway, and measuring Arabic with negative spacing makes
 * short lines wrap in the middle of a word.
 */
class HgType private constructor(tighten: Boolean) {
    private val k = if (tighten) 1.0 else 0.0

    val hero = serif(display = true, size = 76, line = 80, tracking = -0.03 * k)
    val displayLarge = serif(display = true, size = 48, line = 52, tracking = -0.02 * k)
    val titleLarge = serif(display = false, size = 34, line = 40, tracking = -0.01 * k)
    val titleMedium = serif(display = false, size = 26, line = 32)
    val titleSmall = sans(FontWeight.Bold, 17, 22)
    val bodyLarge = sans(FontWeight.Medium, 16, 24)
    val bodyMedium = sans(FontWeight.Medium, 14, 20)
    val bodySmall = sans(FontWeight.SemiBold, 12, 16)
    val labelLarge = sans(FontWeight.Bold, 15, 20)
    val labelMedium = sans(FontWeight.Bold, 13, 16)
    /** Write the text in capitals. */
    val overline = sans(FontWeight.ExtraBold, 11, 14, tracking = 0.1)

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

val LocalHgColors = staticCompositionLocalOf { NightColors }

/** Status colors for ahead / behind, tuned for the current theme. */
object StatusColors {
    val good: Color
        @Composable @ReadOnlyComposable get() = Hg.colors.good
    val warn: Color
        @Composable @ReadOnlyComposable get() = Hg.colors.warn
}

// Material's own components (date and time pickers, dialogs, text fields) in the same colors.
private fun materialColors(c: HgColors) = if (c.isDark) {
    darkColorScheme(
        primary = c.accent,
        onPrimary = c.onPrimary,
        primaryContainer = Color(0xFF3A2D19),
        onPrimaryContainer = Color(0xFFFFE2B5),
        secondary = c.accent,
        onSecondary = c.onPrimary,
        secondaryContainer = Color(0xFF3A2D19),
        onSecondaryContainer = Color(0xFFFFE2B5),
        tertiary = c.good,
        background = c.canvas,
        onBackground = c.text,
        surface = c.surface,
        onSurface = c.text,
        surfaceVariant = c.raised,
        onSurfaceVariant = c.textSecondary,
        surfaceTint = Color.Transparent,
        surfaceContainerLowest = c.canvas,
        surfaceContainerLow = Color(0xFF131118),
        surfaceContainer = c.surface,
        surfaceContainerHigh = c.surface,
        surfaceContainerHighest = c.raised,
        outline = Color(0xFF4A4554),
        outlineVariant = Color(0xFF2E2A36),
        error = c.danger,
        onError = Color(0xFF3E0702),
        scrim = Color(0xFF05040A),
    )
} else {
    lightColorScheme(
        primary = c.accent,
        onPrimary = Color.White,
        primaryContainer = Color(0xFFF6DDB4),
        onPrimaryContainer = Color(0xFF3A2400),
        secondary = c.accent,
        onSecondary = Color.White,
        secondaryContainer = Color(0xFFF6DDB4),
        onSecondaryContainer = Color(0xFF3A2400),
        tertiary = c.good,
        background = c.canvas,
        onBackground = c.text,
        surface = c.surface,
        onSurface = c.text,
        surfaceVariant = c.raised,
        onSurfaceVariant = c.textSecondary,
        surfaceTint = Color.Transparent,
        surfaceContainerLowest = Color.White,
        surfaceContainerLow = Color(0xFFFAF5EE),
        surfaceContainer = c.surface,
        surfaceContainerHigh = c.surface,
        surfaceContainerHighest = c.raised,
        outline = Color(0xFFB9AE9F),
        outlineVariant = Color(0xFFE2D9CB),
        error = c.danger,
        onError = Color.White,
        scrim = Color(0xFF1E1912),
    )
}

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

@Composable
fun HourglassTheme(dark: Boolean = isSystemInDarkTheme(), content: @Composable () -> Unit) {
    val colors = if (dark) NightColors else DayColors
    CompositionLocalProvider(LocalHgColors provides colors) {
        MaterialTheme(
            colorScheme = materialColors(colors),
            typography = MaterialType,
            shapes = MaterialShapes,
            content = content,
        )
    }
}
