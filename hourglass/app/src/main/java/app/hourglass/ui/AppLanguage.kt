package app.hourglass.ui

import android.app.Activity
import android.app.Application
import android.app.LocaleManager
import android.content.Context
import android.content.res.Configuration
import android.content.res.Resources
import android.os.Build
import android.os.LocaleList
import android.view.ContextThemeWrapper
import java.util.Locale

/**
 * The app's own language: the phone's, English or Arabic.
 *
 * Android 13 and newer keep the choice themselves (it also shows in the phone's settings, under
 * the app's language) and redraw the app in it. Older versions keep it here, in a small
 * preferences file, and every screen and the app's notifications are set to it as they start.
 */
object AppLanguage {
    /** The languages the app is translated into, each with its name in that language. */
    val choices: List<Pair<String, String>> = listOf("en" to "English", "ar" to "العربية")

    private const val PREFS = "language"
    private const val KEY = "tag"

    private val modern get() = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU

    /** "" when the app follows the phone's language, otherwise "en" or "ar". */
    fun current(context: Context): String =
        if (modern) {
            val locales = context.getSystemService(LocaleManager::class.java)?.applicationLocales
            if (locales == null || locales.isEmpty) "" else locales[0].language
        } else {
            stored(context)
        }

    /** Switches the app to [tag] ("" for the phone's language). The open screen redraws in it. */
    fun set(activity: Activity, tag: String) {
        if (tag == current(activity)) return
        if (modern) {
            activity.getSystemService(LocaleManager::class.java)?.applicationLocales =
                if (tag.isEmpty()) LocaleList.getEmptyLocaleList() else LocaleList.forLanguageTags(tag)
        } else {
            activity.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString(KEY, tag).commit()
            applyToApp(activity.application)
            activity.recreate()
        }
    }

    /**
     * Android 12 and older: call from a screen's attachBaseContext, after super, so the screen is
     * drawn in the chosen language (and right to left for Arabic), also after the phone's dark mode
     * or text size changes.
     */
    fun applyTo(activity: ContextThemeWrapper, base: Context) {
        if (modern) return
        val locale = chosen(base) ?: return
        activity.applyOverrideConfiguration(Configuration().apply { setLocale(locale) })
    }

    /**
     * Android 12 and older: sets the app-wide language, used by notifications, the block screen's
     * service and number formats. Call when the app starts and when the phone's settings change.
     */
    fun applyToApp(app: Application) {
        if (modern) return
        val locale = chosen(app) ?: Resources.getSystem().configuration.locales[0]
        Locale.setDefault(locale)
        val res = app.resources
        val config = Configuration(res.configuration).apply { setLocale(locale) }
        @Suppress("DEPRECATION")
        res.updateConfiguration(config, res.displayMetrics)
    }

    private fun stored(context: Context): String =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY, "").orEmpty()

    private fun chosen(context: Context): Locale? = stored(context).takeIf { it.isNotEmpty() }?.let(Locale::forLanguageTag)
}
