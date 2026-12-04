package app.hourglass.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** Colors people pick for their goals: bright enough for the night theme, deep enough for the light one. */
object GoalPalette {
    private val colors = longArrayOf(
        0xFFF2B33D, // sand
        0xFFFF7A66, // coral
        0xFF2FBF8F, // mint
        0xFF4C9BFF, // sky
        0xFF9A7BFF, // violet
        0xFFFF6FAA, // rose
        0xFF20B3BD, // teal
        0xFF8CC63F, // leaf
    )
    val size: Int get() = colors.size
    fun argb(index: Int): Int = colors[index.mod(colors.size)].toInt()
    fun color(index: Int): Color = Color(colors[index.mod(colors.size)])
}

/** Text and icons drawn on top of a goal color. */
val OnGoalColor = Color(0xFF16130C)

// Night sky with sand: the dark theme.
private val Night = darkColorScheme(
    primary = Color(0xFFF2C46B),
    onPrimary = Color(0xFF2B1F00),
    primaryContainer = Color(0xFF3B3018),
    onPrimaryContainer = Color(0xFFFFE3AA),
    secondary = Color(0xFFA9B7FF),
    onSecondary = Color(0xFF101A45),
    secondaryContainer = Color(0xFF41361C),
    onSecondaryContainer = Color(0xFFFFE3AA),
    tertiary = Color(0xFF7FD8B5),
    background = Color(0xFF0D111D),
    onBackground = Color(0xFFF2EFE8),
    surface = Color(0xFF0D111D),
    onSurface = Color(0xFFF2EFE8),
    surfaceVariant = Color(0xFF262D45),
    onSurfaceVariant = Color(0xFFA3ABC1),
    surfaceContainerLowest = Color(0xFF090C16),
    surfaceContainerLow = Color(0xFF121726),
    surfaceContainer = Color(0xFF171D30),
    surfaceContainerHigh = Color(0xFF1D2439),
    surfaceContainerHighest = Color(0xFF242C45),
    outline = Color(0xFF48516C),
    outlineVariant = Color(0xFF2A3149),
    error = Color(0xFFFF8F84),
    onError = Color(0xFF3E0702),
)

// Warm paper with sand: the light theme.
private val Paper = lightColorScheme(
    primary = Color(0xFF9A6A00),
    onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFFFFE3A6),
    onPrimaryContainer = Color(0xFF2F2000),
    secondary = Color(0xFF3E57C9),
    onSecondary = Color(0xFFFFFFFF),
    secondaryContainer = Color(0xFFF7E2B5),
    onSecondaryContainer = Color(0xFF332300),
    tertiary = Color(0xFF1D7A59),
    background = Color(0xFFF7F2EA),
    onBackground = Color(0xFF1C1E26),
    surface = Color(0xFFF7F2EA),
    onSurface = Color(0xFF1C1E26),
    surfaceVariant = Color(0xFFEAE2D4),
    onSurfaceVariant = Color(0xFF636674),
    surfaceContainerLowest = Color(0xFFFFFFFF),
    surfaceContainerLow = Color(0xFFFCF8F2),
    surfaceContainer = Color(0xFFFFFFFF),
    surfaceContainerHigh = Color(0xFFF2EBDF),
    surfaceContainerHighest = Color(0xFFEAE1D2),
    outline = Color(0xFFB5AC9C),
    outlineVariant = Color(0xFFDDD4C4),
    error = Color(0xFFB3261E),
    onError = Color(0xFFFFFFFF),
)

private val base = Typography()
private val HourglassType = Typography(
    displayLarge = base.displayLarge.copy(fontWeight = FontWeight.SemiBold, fontFeatureSettings = "tnum"),
    displayMedium = base.displayMedium.copy(fontWeight = FontWeight.SemiBold, fontFeatureSettings = "tnum"),
    displaySmall = base.displaySmall.copy(fontWeight = FontWeight.SemiBold, fontFeatureSettings = "tnum"),
    headlineLarge = base.headlineLarge.copy(fontWeight = FontWeight.SemiBold),
    headlineMedium = base.headlineMedium.copy(fontWeight = FontWeight.SemiBold),
    headlineSmall = base.headlineSmall.copy(fontWeight = FontWeight.SemiBold),
    titleLarge = base.titleLarge.copy(fontWeight = FontWeight.SemiBold),
    titleMedium = base.titleMedium.copy(fontWeight = FontWeight.SemiBold, fontSize = 17.sp),
    titleSmall = base.titleSmall.copy(fontWeight = FontWeight.SemiBold),
    labelLarge = base.labelLarge.copy(fontWeight = FontWeight.SemiBold, fontSize = 15.sp),
)

private val HourglassShapes = Shapes(
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(20.dp),
    large = RoundedCornerShape(28.dp),
    extraLarge = RoundedCornerShape(32.dp),
)

/** Status colors for ahead / behind, tuned for the current theme. */
object StatusColors {
    val good: Color
        @Composable @ReadOnlyComposable get() = if (isSystemInDarkTheme()) Color(0xFF7FD8B5) else Color(0xFF1D7A59)
    val warn: Color
        @Composable @ReadOnlyComposable get() = if (isSystemInDarkTheme()) Color(0xFFFFB38A) else Color(0xFFB4501A)
}

/** Big clock numbers that don't jiggle as they count. */
val ClockStyle = TextStyle(fontFeatureSettings = "tnum")

@Composable
fun HourglassTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = if (isSystemInDarkTheme()) Night else Paper,
        typography = HourglassType,
        shapes = HourglassShapes,
        content = content,
    )
}
