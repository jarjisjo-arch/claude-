package app.hourglass.ui.theme

import android.content.Context
import android.graphics.Typeface
import androidx.annotation.FontRes
import androidx.compose.ui.text.font.AndroidFont
import androidx.compose.ui.text.font.FontLoadingStrategy
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import android.graphics.fonts.Font as PlatformFont
import android.graphics.fonts.FontFamily as PlatformFontFamily
import android.graphics.fonts.FontStyle as PlatformFontStyle

/**
 * A font made of two: [latin] first, then [arabic] for every letter [latin] doesn't have, then the
 * phone's own fonts. Loaded straight away from the app's resources, like a plain resource font.
 */
class PairedFont(
    @FontRes private val latin: Int,
    @FontRes private val arabic: Int,
    override val weight: FontWeight,
) : AndroidFont(FontLoadingStrategy.Blocking, Loader, FontVariation.Settings()) {
    override val style: FontStyle = FontStyle.Normal

    private fun load(context: Context): Typeface {
        val res = context.resources
        fun family(@FontRes id: Int) = PlatformFontFamily.Builder(PlatformFont.Builder(res, id).build()).build()
        return Typeface.CustomFallbackBuilder(family(latin))
            .addCustomFallback(family(arabic))
            .setSystemFallback("sans-serif")
            .setStyle(PlatformFontStyle(weight.weight, PlatformFontStyle.FONT_SLANT_UPRIGHT))
            .build()
    }

    override fun equals(other: Any?): Boolean =
        other is PairedFont && latin == other.latin && arabic == other.arabic && weight == other.weight

    override fun hashCode(): Int = (latin * 31 + arabic) * 31 + weight.hashCode()

    override fun toString(): String = "PairedFont(latin=$latin, arabic=$arabic, weight=$weight)"

    private object Loader : TypefaceLoader {
        override fun loadBlocking(context: Context, font: AndroidFont): Typeface = (font as PairedFont).load(context)

        override suspend fun awaitLoad(context: Context, font: AndroidFont): Typeface = loadBlocking(context, font)
    }
}
