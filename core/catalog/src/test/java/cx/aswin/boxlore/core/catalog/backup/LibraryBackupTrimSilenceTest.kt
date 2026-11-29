package cx.aswin.boxlore.core.catalog.backup

import com.google.gson.Gson
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test

/** The app's trim silence and Mark old episodes played settings travel in a library backup; an older backup leaves them as they are. */
class LibraryBackupTrimSilenceTest {
    private val gson = Gson()

    @Test
    fun `gson round trips trim silence`() {
        val parsed = gson.fromJson(gson.toJson(GlobalPreferencesBackup(trimSilenceEnabled = true)), GlobalPreferencesBackup::class.java)
        assertEquals(true, parsed.trimSilenceEnabled)
        val off = gson.fromJson(gson.toJson(GlobalPreferencesBackup(trimSilenceEnabled = false)), GlobalPreferencesBackup::class.java)
        assertEquals(false, off.trimSilenceEnabled)
    }

    @Test
    fun `gson round trips mark old episodes played`() {
        for (on in listOf(true, false)) {
            val parsed = gson.fromJson(gson.toJson(GlobalPreferencesBackup(markOldEpisodesPlayed = on)), GlobalPreferencesBackup::class.java)
            assertEquals(on, parsed.markOldEpisodesPlayed)
        }
    }

    @Test
    fun `an older backup has no trim silence setting to restore`() {
        val parsed = gson.fromJson("""{"skipBeginningMs":30000}""", GlobalPreferencesBackup::class.java)
        assertNull(parsed.trimSilenceEnabled)
        assertNull(parsed.markOldEpisodesPlayed)
    }
}
