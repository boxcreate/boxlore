package cx.aswin.boxlore.core.designsystem.briefing

import android.content.Context
import android.content.res.Configuration
import cx.aswin.boxlore.core.designsystem.R
import java.util.Locale
import java.util.TimeZone
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/** The Brief's date and time left, in the listener's language. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class BriefingTextTest {
    @Test fun `the badge shows the day and short month`() {
        assertEquals("30" to "Oct", briefingBadgeDate("2026-10-30", Locale.US))
        assertEquals("5" to "déc.", briefingBadgeDate("2026-12-05", Locale.FRANCE))
        assertNull(briefingBadgeDate("not-a-date", Locale.US))
    }

    @Test fun `the date is the edition's own day in every time zone`() {
        val zone = TimeZone.getDefault()
        try {
            for (id in listOf("Pacific/Honolulu", "Pacific/Kiritimati")) {
                TimeZone.setDefault(TimeZone.getTimeZone(id))
                assertEquals(id, "Oct 30", briefingDisplayDate("2026-10-30", Locale.US))
            }
        } finally {
            TimeZone.setDefault(zone)
        }
        assertEquals("not-a-date", briefingDisplayDate("not-a-date", Locale.US))
    }

    @Test fun `one minute left agrees in every language`() {
        val expected = mapOf(
            "en" to listOf("1 min left", "6 min left"),
            "de" to listOf("Noch 1 min", "Noch 6 min"),
            "es" to listOf("Queda 1 min", "Quedan 6 min"),
            "fr" to listOf("1 min restante", "6 min restantes"),
            "pt-BR" to listOf("Falta 1 min", "Faltam 6 min"),
        )
        for ((language, texts) in expected) {
            val resources = localized(language).resources
            assertEquals(language, texts, listOf(1, 6).map { resources.getQuantityString(R.plurals.briefing_time_left, it, "$it min") })
        }
    }

    private fun localized(language: String): Context {
        val context = RuntimeEnvironment.getApplication()
        return context.createConfigurationContext(Configuration(context.resources.configuration).apply { setLocale(Locale.forLanguageTag(language)) })
    }
}
