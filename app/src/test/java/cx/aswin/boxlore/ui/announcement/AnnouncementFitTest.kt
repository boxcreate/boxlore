package cx.aswin.boxlore.ui.announcement

import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import cx.aswin.boxlore.core.prefs.UserPreferencesRepository.Announcement
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** How a message shares out its panel's room; [AnnouncementRenderTest] checks the same in drawn panels. */
class AnnouncementFitTest {
    private val alert = Announcement("News", "Exact **copy**", null, null, null, false, 1, "ANNOUNCEMENT")

    @Test fun `the header fits the room above the buttons and grows for Echo, and a picture keeps its 16 by 9 in any window`() {
        val url = "https://example.org/a.png"
        val words = 142.dp

        // A release card's three stacked buttons, or the same in one row.
        fun room(height: Dp) = AnnouncementRoom(height, stackedButtons = 192.dp, rowButtons = 68.dp, words = words)

        fun fit(height: Dp, art: Dp = 140.dp, picture: Boolean = false) = announcementFit(room(height), art, minArt = art * ANNOUNCEMENT_HEADER_MIN_SCALE, picture)

        assertEquals(AnnouncementFit(140.dp, compactButtons = false), fit(600.dp))
        assertEquals(196.dp, fit(600.dp, art = 196.dp).art)
        assertEquals("No bound, full art", 140.dp, fit(Dp.Infinity).art)
        assertEquals("Only https pictures count", null, AnnouncementParts.of(alert.copy(imageUrl = "http://example.org/a.png")).imageUrl)
        assertEquals("A picture that failed to load no longer counts", null, AnnouncementParts.of(alert.copy(imageUrl = url), imageFailed = true).imageUrl)
        // Less room shrinks the art so the words keep theirs, then drops it for the label row, then puts the buttons in one row.
        val smaller = fit(460.dp)
        assertTrue("Smaller art: $smaller", !smaller.compactButtons && smaller.art!! < 140.dp && smaller.art + ANNOUNCEMENT_LABEL_HANG + words + 192.dp <= 460.dp)
        assertEquals(AnnouncementFit(art = null, compactButtons = false), fit(400.dp))
        assertEquals(AnnouncementFit(art = null, compactButtons = true), fit(300.dp))
        // A picture always sits under the label row and goes to one row of buttons sooner, to keep a picture's minimum;
        // in a panel too short for that and the words, it follows the words.
        assertEquals(AnnouncementFit(art = null, compactButtons = false), fit(600.dp, picture = true))
        assertEquals(AnnouncementFit(art = null, compactButtons = true), fit(440.dp, picture = true))
        assertEquals(AnnouncementFit(art = null, compactButtons = true, pictureAfterWords = true), fit(300.dp, picture = true))
        // A picture takes what the words and buttons leave, within its share of the window and never below its minimum.
        assertEquals(915.dp * ANNOUNCEMENT_PICTURE_MAX_WINDOW_SHARE, announcementPictureRoom(room(900.dp), fit(900.dp, picture = true), 915.dp))
        assertEquals(400.dp - 68.dp - 56.dp - words, announcementPictureRoom(room(400.dp), fit(400.dp, picture = true), 915.dp))
        // Full screen's label row keeps a gap under the status bar; the picture leaves room for it too.
        assertEquals(400.dp - 68.dp - 56.dp - 8.dp - words, announcementPictureRoom(room(400.dp), fit(400.dp, picture = true), 915.dp, labelRowGap = 8.dp))
        assertEquals(300.dp - 68.dp - 56.dp, announcementPictureRoom(room(300.dp), fit(300.dp, picture = true), 915.dp))
        assertEquals(ANNOUNCEMENT_PICTURE_MIN_HEIGHT, announcementPictureRoom(room(180.dp), fit(180.dp, picture = true), 915.dp))
        // A banner takes the whole width at 16:9 while that fits, else a narrower 16:9; a cover keeps the width.
        assertEquals(DpSize(352.dp, 198.dp), announcementPictureSize(cover = false, width = 352.dp, maxHeight = 366.dp))
        assertEquals(DpSize(288.dp, 162.dp), announcementPictureSize(cover = false, width = 528.dp, maxHeight = 162.dp))
        assertEquals(DpSize(352.dp, ANNOUNCEMENT_COVER_PANEL_HEIGHT), announcementPictureSize(cover = true, width = 352.dp, maxHeight = 366.dp))
        assertEquals(DpSize(352.dp, 100.dp), announcementPictureSize(cover = true, width = 352.dp, maxHeight = 100.dp))
        // Full screen, the art is about two fifths of the panel while the words have room, and runs under a phone's status bar.
        val art = announcementFullScreenArt(915.dp)
        assertEquals(art, announcementFit(room(915.dp), art, 137.dp).art)
        val full = announcementFullScreenHeader(AnnouncementKind.QUESTION, art, topInset = 24.dp)
        assertTrue(full.bottomCornersOnly)
        assertEquals(24.dp, full.topInset)
        assertEquals(art + 24.dp, full.height)
        assertTrue("Echo stays within a phone's width", 220 * full.scale <= 330f)
        // In a short panel it shrinks below its usual floor rather than push the words out.
        val oneAction = AnnouncementRoom(412.dp, stackedButtons = 130.dp, rowButtons = 68.dp, words = words)
        assertEquals(AnnouncementFit(412.dp - 130.dp - words - ANNOUNCEMENT_LABEL_HANG, compactButtons = false), announcementFit(oneAction, announcementFullScreenArt(412.dp), 98.dp))
    }
}
