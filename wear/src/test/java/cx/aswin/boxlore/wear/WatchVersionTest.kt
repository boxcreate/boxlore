package cx.aswin.boxlore.wear

import cx.aswin.boxlore.wear.net.WatchServer
import java.io.File
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

/** The watch app is released with the phone app; its version must follow the phone's without anyone editing it. */
class WatchVersionTest {
    private val phoneBuild = File("../app/build.gradle.kts").readText()

    private fun phone(pattern: String): String = Regex(pattern, RegexOption.MULTILINE).find(phoneBuild)!!.groupValues[1]

    @Test
    fun `the watch carries the phone's version name`() {
        assertEquals(phone("""^\s*versionName\s*=\s*"([^"]+)"\s*$"""), BuildConfig.VERSION_NAME)
    }

    // boxlore's API reads the build the phone, the watch and the TV share, not each app's own Play version code.
    @Test
    fun `the watch tells the API it is a watch on the phone's release number`() {
        val releaseCode = phone("""^\s*versionCode\s*=\s*(\d+)\s*$""").toInt()
        assertEquals(releaseCode, BuildConfig.BOXLORE_RELEASE_CODE)
        assertEquals("form=watch;build=$releaseCode;caps=1", WatchServer.clientIdentity().headerValue())
    }

    // Google Play takes each version code once per app, and the watch app and the phone app are one app there.
    @Test
    fun `the watch's version code is the phone's plus a million, so the two never collide`() {
        assertEquals(1_000_000 + phone("""^\s*versionCode\s*=\s*(\d+)\s*$""").toInt(), BuildConfig.VERSION_CODE)
    }
}
