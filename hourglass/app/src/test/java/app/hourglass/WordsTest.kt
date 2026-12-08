package app.hourglass

import android.content.Context
import android.content.res.Configuration
import android.content.res.Resources
import androidx.test.core.app.ApplicationProvider
import app.hourglass.data.RepeatEvery
import app.hourglass.data.TaskDraft
import app.hourglass.data.TaskRepeat
import app.hourglass.logic.HOUR
import app.hourglass.logic.MINUTE
import app.hourglass.logic.formatDuration
import app.hourglass.logic.formatHours
import app.hourglass.logic.formatHoursDecimal
import app.hourglass.logic.ordinal
import app.hourglass.logic.repeatSentence
import app.hourglass.logic.shortText
import app.hourglass.ui.formatDayMonth
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.time.DayOfWeek.MONDAY
import java.time.DayOfWeek.SUNDAY
import java.time.LocalDate
import java.util.Locale

/** The app's words in English and Arabic: repeat rules, ordinals, durations and plurals. */
@RunWith(RobolectricTestRunner::class)
class WordsTest {
    private val ar = Locale.forLanguageTag("ar")
    private val wednesday = LocalDate.parse("2026-12-09").toEpochDay()
    private val daily = TaskRepeat(RepeatEvery.DAY)
    private val weekly = TaskRepeat(RepeatEvery.WEEK)

    private fun res(locale: Locale): Resources {
        val app = ApplicationProvider.getApplicationContext<Context>()
        val config = Configuration(app.resources.configuration).apply { setLocale(locale) }
        return app.createConfigurationContext(config).resources
    }

    @Test
    fun repeatWordsInEnglish() {
        val en = res(Locale.ENGLISH)
        assertEquals("Every day", daily.shortText(en, MONDAY))
        assertEquals("Every week", weekly.shortText(en, MONDAY))
        assertEquals("Weekdays", TaskRepeat(RepeatEvery.WEEK, days = listOf(5, 1, 2, 3, 4)).shortText(en, MONDAY))
        assertEquals("Mon, Wed, Fri", TaskRepeat(RepeatEvery.WEEK, days = listOf(5, 3, 1)).shortText(en, MONDAY))
        assertEquals("in the order the week starts", "Sun, Wed", TaskRepeat(RepeatEvery.WEEK, days = listOf(3, 7)).shortText(en, SUNDAY))
        assertEquals("Every month", TaskRepeat(RepeatEvery.MONTH, monthDay = 3).shortText(en, MONDAY))

        fun sentence(draft: TaskDraft) = draft.repeatSentence(en, MONDAY)
        val wed = TaskDraft(title = "x", dueEpochDay = wednesday)
        assertNull(sentence(wed))
        assertEquals("Every Wednesday", sentence(wed.copy(repeat = weekly)))
        assertEquals("Every week, any day", sentence(wed.copy(repeat = weekly, wholeWeek = true)))
        assertEquals("Every Mon, Wed and Fri", sentence(wed.copy(repeat = TaskRepeat(RepeatEvery.WEEK, days = listOf(1, 3, 5)))))
        assertEquals("Every weekday, Monday to Friday", sentence(wed.copy(repeat = TaskRepeat(RepeatEvery.WEEK, days = listOf(1, 2, 3, 4, 5)))))
        assertEquals("Every month on the 2nd", sentence(wed.copy(repeat = TaskRepeat(RepeatEvery.MONTH, monthDay = 2))))
        assertEquals(
            "Every month on the 31st, or the last day of shorter months",
            sentence(wed.copy(repeat = TaskRepeat(RepeatEvery.MONTH, monthDay = 31))),
        )
        assertEquals(
            listOf("1st", "2nd", "3rd", "4th", "11th", "12th", "13th", "21st", "22nd", "23rd", "31st"),
            listOf(1, 2, 3, 4, 11, 12, 13, 21, 22, 23, 31).map { ordinal(en, it) },
        )
    }

    @Test
    fun repeatWordsInArabic() {
        val r = res(ar)
        assertEquals("كل يوم", daily.shortText(r, MONDAY))
        assertEquals("كل أسبوع", weekly.shortText(r, MONDAY))
        val wed = TaskDraft(title = "x", dueEpochDay = wednesday)
        assertEquals("كل يوم الأربعاء", wed.copy(repeat = weekly).repeatSentence(r, MONDAY))
        assertEquals(
            "أيام الاثنين، الأربعاء والجمعة",
            wed.copy(repeat = TaskRepeat(RepeatEvery.WEEK, days = listOf(1, 3, 5))).repeatSentence(r, MONDAY),
        )
        // Arabic has no ordinal endings: "on day 2", in Arabic digits.
        assertEquals("كل شهر في اليوم ٢", wed.copy(repeat = TaskRepeat(RepeatEvery.MONTH, monthDay = 2)).repeatSentence(r, MONDAY))
    }

    @Test
    fun durationsInEachLanguage() {
        val ms = 12 * HOUR + 30 * MINUTE
        assertEquals("12h 30m", formatDuration(ms, Locale.ENGLISH))
        assertEquals("45m", formatDuration(45 * MINUTE, Locale.ENGLISH))
        assertEquals("3h", formatHours(3, Locale.ENGLISH))
        assertEquals("3.4h", formatHoursDecimal(3 * HOUR + 24 * MINUTE, Locale.ENGLISH))
        assertEquals("١٢ س ٣٠ د", formatDuration(ms, ar))
        assertEquals("٤٥ د", formatDuration(45 * MINUTE, ar))
        assertEquals("٣ س", formatHours(3, ar))
        assertEquals("٣٫٤ س", formatHoursDecimal(3 * HOUR + 24 * MINUTE, ar))
    }

    @Test
    fun datesUseTheLanguagesDigits() {
        val saved = Locale.getDefault()
        try {
            Locale.setDefault(Locale.UK)
            assertEquals("3 Dec", formatDayMonth(LocalDate.parse("2026-12-03")))
            Locale.setDefault(ar)
            assertEquals("٣ ديسمبر", formatDayMonth(LocalDate.parse("2026-12-03")))
        } finally {
            Locale.setDefault(saved)
        }
    }

    @Test
    fun arabicPluralsUseEveryForm() {
        val r = res(ar)
        fun breaks(n: Int) = r.getQuantityString(R.plurals.n_breaks, n, n)
        assertEquals("استراحة واحدة", breaks(1))
        assertEquals("استراحتان", breaks(2))
        assertEquals("٣ استراحات", breaks(3))
        assertEquals("١١ استراحة", breaks(11))
        assertEquals("١٠٠ استراحة", breaks(100))
        val en = res(Locale.ENGLISH)
        assertEquals("1 break", en.getQuantityString(R.plurals.n_breaks, 1, 1))
        assertEquals("2 breaks", en.getQuantityString(R.plurals.n_breaks, 2, 2))
    }
}
