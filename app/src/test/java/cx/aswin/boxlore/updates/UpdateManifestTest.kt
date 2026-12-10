package cx.aswin.boxlore.updates

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class UpdateManifestTest {
    @Test fun `manifest round trips with listener copy intact and accepts future optional fields`() {
        val manifest = updateManifest().copy(notes = "• Better playback\n• Faster startup")
        assertEquals(manifest, UpdateManifest.parse(manifest.encode()))
        assertEquals(manifest, UpdateManifest.parse(manifest.encode().dropLast(1) + ",\"future\":true}"))
    }

    @Test fun `untrusted URLs cannot supply an installer or release notes`() {
        for (url in listOf(
            "http://github.com/boxcreate/boxlore/releases/download/v1/a.apk",
            "https://github.com.evil.example/boxcreate/boxlore/releases/download/v1/a.apk",
            "https://github.com/other/repo/releases/download/v1/a.apk",
            "https://github.com/boxcreate/boxlore/releases/download/../a.apk",
            "https://github.com/boxcreate/boxlore/releases/download/%2e%2e/a.apk",
            "https://user@github.com/boxcreate/boxlore/releases/download/v1/a.apk",
        )) {
            assertThrows(IllegalArgumentException::class.java) { updateManifest().copy(apkUrl = url).validate() }
        }
        assertThrows(IllegalArgumentException::class.java) { updateManifest().copy(notesUrl = "https://example.com").validate() }
    }

    // Regression: a schema 2 manifest failed every check, so a build could never be offered a later update.
    @Test fun `a newer schema keeps the v1 fields and checks and ignores what it adds`() {
        val newer = updateManifest().copy(schemaVersion = 2)
        val wire = newer.encode().dropLast(1) + ",\"rollout\":{\"percent\":50}}"

        assertEquals(newer, UpdateManifest.parse(wire))
        assertThrows(IllegalArgumentException::class.java) { UpdateManifest.parse(wire.replace("\"cx.aswin.boxlore\"", "\"other.app\"")) }
    }

    @Test fun `over-long notes and upcoming changes are cut at a line break instead of failing`() {
        val notes = "• A line of release notes\n".repeat(1_000) + "• The last line"
        val upcoming = "• Coming next\n".repeat(500)

        val trimmed = updateManifest().copy(notes = notes, upcoming = upcoming).validate()

        assertTrue(trimmed.notes.length <= 24_000 && notes.startsWith(trimmed.notes + "\n"))
        assertTrue(trimmed.upcoming.length <= 6_000 && upcoming.startsWith(trimmed.upcoming + "\n"))
        assertEquals("a".repeat(24_000), updateManifest().copy(notes = "a".repeat(24_001)).validate().notes)
        // The cut never keeps half of an emoji.
        assertEquals("a".repeat(23_999), updateManifest().copy(notes = "a".repeat(23_999) + "\uD83D\uDE00").validate().notes)
        assertEquals(updateManifest(), updateManifest().validate())
    }

    @Test fun `missing integrity bounds unsupported schema and wrong package fail closed`() {
        for (manifest in listOf(
            updateManifest().copy(schemaVersion = 0),
            updateManifest().copy(packageName = "other.app"),
            updateManifest().copy(apkSha256 = "missing"),
            updateManifest().copy(apkBytes = 0),
            updateManifest().copy(apkBytes = 513L * 1024 * 1024),
            updateManifest().copy(versionCode = -1),
        )) {
            assertThrows(IllegalArgumentException::class.java) { manifest.validate() }
        }
    }
}
