package cx.aswin.boxlore.feature.history.insights

import android.app.Application
import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Amounts, days and hours as each language writes them. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], application = Application::class)
class InsightsWordingTest {
    private val portuguese = Locale.forLanguageTag("pt-BR")

    @Test
    fun hoursRoundToHalvesFromAnHourAndAHalf() {
        assertNull(InsightsWording.halfHours(90 * MINUTE - 1, Locale.ENGLISH))
        assertEquals("1½", InsightsWording.halfHours(90 * MINUTE, Locale.ENGLISH))
        assertEquals("1½", InsightsWording.halfHours(104 * MINUTE, Locale.GERMAN))
        assertEquals("2", InsightsWording.halfHours(105 * MINUTE, Locale.ENGLISH))
        assertEquals("2,5", InsightsWording.halfHours(150 * MINUTE, Locale.FRENCH))
        assertEquals("2,5", InsightsWording.halfHours(150 * MINUTE, portuguese))
    }

    @Test
    fun aDayOfTheMonthEndsAsItsLanguageSaysIt() {
        val english = listOf(1, 2, 3, 4, 11, 12, 13, 21, 22, 23, 30, 31).map { InsightsWording.dayOfMonth(it, Locale.ENGLISH) }

        assertEquals(listOf("1st", "2nd", "3rd", "4th", "11th", "12th", "13th", "21st", "22nd", "23rd", "30th", "31st"), english)
        assertEquals(listOf("1er", "2"), listOf(1, 2).map { InsightsWording.dayOfMonth(it, Locale.FRENCH) })
        assertEquals("1", InsightsWording.dayOfMonth(1, Locale.GERMAN))
    }

    @Test
    fun anHourFollowsTheClockTheListenerUses() {
        // Newer Android versions put a narrow no-break space before am and pm.
        fun hour(hour: Int, is24Hour: Boolean, locale: Locale) = InsightsWording.hour(hour, is24Hour, locale).replace(Regex("[\\u202F\\u00A0]"), " ")

        assertEquals(listOf("12 am", "2 am", "12 pm", "11 pm"), listOf(0, 2, 12, 23).map { hour(it, is24Hour = false, Locale.US) })
        assertEquals(listOf("00:00", "02:00", "23:00"), listOf(0, 2, 23).map { hour(it, is24Hour = true, Locale.GERMANY) })
    }

    private companion object {
        const val MINUTE = 60_000L
    }
}
