package cx.aswin.boxlore.feature.player.v2.logic

import cx.aswin.boxlore.core.model.Chapter
import cx.aswin.boxlore.core.prefs.FullPlayerStyle
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class PlayerStyleLogicTest {
    private val minute = 60_000L
    private fun chapter(start: Double) = Chapter(startTime = start, title = "At $start")

    @Test
    fun `each saved style has its look, while Standard, bunpod, unknown names and video have none`() {
        assertEquals(PlayerLook.SHAPES, expressivePlayerLook(FullPlayerStyle.SHAPES, isVideo = false))
        assertEquals(PlayerLook.STACK, expressivePlayerLook(FullPlayerStyle.STACK, isVideo = false))
        assertEquals(PlayerLook.HEADLINE, expressivePlayerLook(FullPlayerStyle.HEADLINE, isVideo = false))
        assertEquals(PlayerLook.STAGE, expressivePlayerLook(FullPlayerStyle.STAGE, isVideo = false))
        assertEquals(PlayerLook.WHEEL, expressivePlayerLook(FullPlayerStyle.WHEEL, isVideo = false))
        listOf(FullPlayerStyle.STANDARD, FullPlayerStyle.BUNPOD, "from a newer version").forEach { assertNull(expressivePlayerLook(it, isVideo = false)) }
        assertNull(expressivePlayerLook(FullPlayerStyle.WHEEL, isVideo = true))
    }

    @Test
    fun `time left counts a started minute as a whole one`() {
        assertEquals(30, remainingMinutes(30 * minute, 0L))
        assertEquals(30, remainingMinutes(30 * minute, 1L))
        assertEquals(1, remainingMinutes(30 * minute, 30 * minute - 1L))
        assertEquals(0, remainingMinutes(30 * minute, 40 * minute))
        assertEquals(0, remainingMinutes(0L, 5 * minute))
    }

    @Test
    fun `chapter marks leave out the start and anything past the end`() {
        assertEquals(listOf(0.25f, 0.5f), chapterFractions(listOf(chapter(0.0), chapter(15.0), chapter(30.0), chapter(90.0)), minute))
        assertEquals(emptyList<Float>(), chapterFractions(listOf(chapter(15.0)), 0L))
    }

    @Test
    fun `Stage changes shape with each chapter, or six times across an episode without them`() {
        val chapters = listOf(chapter(0.0), chapter(15.0), chapter(30.0))
        assertEquals(listOf(0, 1, 2), listOf(0L, 15_000L, 59_000L).map { stageShapeStep(chapters, it, minute) })
        assertEquals(listOf(0, 3, 5), listOf(0L, 30_000L, minute).map { stageShapeStep(emptyList(), it, minute) })
        assertEquals(0, stageShapeStep(emptyList(), 30_000L, 0L))
    }

    @Test
    fun `one swipe counts once, and not at all when the page scrolled or the finger went the other way`() {
        val swipe = PlayerSwipe(threshold = 50f)
        assertFalse(swipe.drag(consumedY = 0f, availableY = -30f))
        assertTrue(swipe.drag(consumedY = 0f, availableY = -30f))
        assertFalse(swipe.drag(consumedY = 0f, availableY = -80f))
        swipe.reset()
        assertFalse(swipe.drag(consumedY = -5f, availableY = -80f))
        swipe.reset()
        assertFalse(swipe.drag(consumedY = 0f, availableY = 80f))
        val down = PlayerSwipe(threshold = 50f, upward = false)
        assertTrue(down.drag(consumedY = 0f, availableY = 80f))
        assertFalse(down.flick(velocityY = 900f, least = 300f))
        down.reset()
        down.drag(consumedY = 0f, availableY = 20f)
        assertFalse(down.flick(velocityY = 100f, least = 300f))
        assertFalse(down.flick(velocityY = -900f, least = 300f))
        assertTrue(down.flick(velocityY = 900f, least = 300f))
    }

    @Test
    fun `a title parts into a headline and its explanation, only after real words`() {
        assertEquals(HeadlineWords("The 2027 Reset", "7 Questions to Ask"), headlineWords("The 2027 Reset: 7 Questions to Ask"))
        assertEquals(HeadlineWords("Are we alone?", "The search for life"), headlineWords("Are we alone? The search for life"))
        assertEquals(HeadlineWords("#482 | Dr. Andrew Huberman", "The Science of Sleep"), headlineWords("#482 | Dr. Andrew Huberman: The Science of Sleep"))
        assertEquals(HeadlineWords("Planet Money", "The price of eggs"), headlineWords(keepDashesWithWords("Planet Money - The price of eggs")))
        assertEquals(HeadlineWords("S2E4: Radiolab", "The living room"), headlineWords("S2E4: Radiolab : The living room"))
        assertEquals(HeadlineWords("Is it real?!", "What we found"), headlineWords("Is it real?! What we found"))
        assertEquals(HeadlineWords("深夜の科学", "宇宙はどこまで続く"), headlineWords("深夜の科学：宇宙はどこまで続く"))
        // A number is no headline, "9:30" and "Long-form" are one word, a long first part leaves no room, and a stub explains nothing.
        listOf(
            "Ep. 12: Rain", "Episode 45 - The missing ledger", "Up at 9:30 with Long-form talk", "Freedom from the known", "Why now?", "Rain", "",
            "What the ocean floor sounds like when nobody is there: a story", "The $9 million typo | NPR",
        ).forEach { assertEquals(HeadlineWords(it), headlineWords(it)) }
    }

    @Test
    fun `a dash between words stays with the word before it when the title wraps`() {
        assertEquals("The Podcast\u00A0- 12/22/26", keepDashesWithWords("The Podcast - 12/22/26"))
        assertEquals("4pm ET\u00A0| Headlines\u00A0– NPR", keepDashesWithWords("4pm ET | Headlines – NPR"))
        assertEquals("Long-form talk", keepDashesWithWords("Long-form talk"))
    }
}
