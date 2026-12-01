package app.hourglass.ui.theme

import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext

/** Colors people pick for their goals. Chosen to read well on light and dark backgrounds. */
object GoalPalette {
    private val colors = longArrayOf(
        0xFF4F7CFF, // blue
        0xFF2EAD6B, // green
        0xFFF29A38, // orange
        0xFFE0567A, // rose
        0xFF8A63D2, // purple
        0xFF1FA7A8, // teal
        0xFFD4A72C, // amber
        0xFF6B7A8F, // slate
    )
    val size: Int get() = colors.size
    fun argb(index: Int): Int = colors[index.mod(colors.size)].toInt()
    fun color(index: Int): Color = Color(colors[index.mod(colors.size)])
}

private val LightColors = lightColorScheme(
    primary = Color(0xFF3A57C4),
    secondary = Color(0xFF8C5E12),
    tertiary = Color(0xFF2E7D5B),
)

private val DarkColors = darkColorScheme(
    primary = Color(0xFFB6C4FF),
    secondary = Color(0xFFF4BF6A),
    tertiary = Color(0xFF8CD5B0),
)

/** Status colors for ahead / behind, tuned for the current light or dark theme. */
object StatusColors {
    val good: Color
        @Composable @ReadOnlyComposable get() = if (isSystemInDarkTheme()) Color(0xFF81C995) else Color(0xFF1E7B45)
    val warn: Color
        @Composable @ReadOnlyComposable get() = if (isSystemInDarkTheme()) Color(0xFFFFB68A) else Color(0xFFB4501A)
}

@Composable
fun HourglassTheme(content: @Composable () -> Unit) {
    val dark = isSystemInDarkTheme()
    val context = LocalContext.current
    val colors = when {
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.S ->
            if (dark) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        dark -> DarkColors
        else -> LightColors
    }
    MaterialTheme(colorScheme = colors, content = content)
}
