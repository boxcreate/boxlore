package cx.aswin.boxlore.feature.home.campaign

import cx.aswin.boxlore.core.catalog.campaign.CampaignPillLayout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** The pill's fit maths at the slot widths Home gives it, and the contrast rules for its edge and words. */
class CampaignPillFitTest {
    private fun art(layout: CampaignPillLayout = CampaignPillLayout.ART, aspect: Double = 5.0, title: Boolean = false, thumbnail: Boolean = false) =
        PillContent(layout, aspect, safeStart = 0.10, safeEnd = 0.90, hasTitle = title, hasThumbnail = thumbnail)

    private fun assertBox(expected: PillBox, actual: PillBox?) {
        val box = requireNotNull(actual)
        listOf(expected.x to box.x, expected.y to box.y, expected.width to box.width, expected.height to box.height)
            .forEach { (want, got) -> assertEquals("$expected vs $box", want, got, 0.01f) }
    }

    @Test fun `ART centres the words' safe area in the content zone and scales only where it must`() {
        // 328dp: the 288dp safe area is wider than the 252dp zone, so the art scales to 63dp tall.
        assertBox(PillBox(-15.5f, 4.5f, 315f, 63f), CampaignPillFit.layout(328f, art()).art)
        // 380dp: full height, 12dp of the art's fade margin cropped at the start.
        assertBox(PillBox(-12f, 0f, 360f, 72f), CampaignPillFit.layout(380f, art()).art)
        assertBox(PillBox(74f, 0f, 360f, 72f), CampaignPillFit.layout(552f, art()).art)
        assertBox(PillBox(141.5f, 0f, 360f, 72f), CampaignPillFit.layout(687f, art()).art)
        assertBox(PillBox(218f, 0f, 360f, 72f), CampaignPillFit.layout(840f, art()).art)
        for (width in listOf(328f, 380f, 552f, 687f, 840f)) {
            val geometry = CampaignPillFit.layout(width, art())
            assertEquals(PillLook.ART, geometry.look)
            val art = requireNotNull(geometry.art)
            val safeStart = art.x + art.width * 0.10f
            val safeEnd = art.x + art.width * 0.90f
            assertTrue("$width: the words start in the zone", safeStart >= CampaignPillFit.CONTENT_START - 0.01f)
            assertTrue("$width: the words stop 8dp before the ×", safeEnd <= width - CampaignPillFit.CLOSE_LANE + 0.01f)
            assertBox(PillBox(width - 52f, 20f, 32f, 32f), geometry.close)
        }
    }

    @Test fun `art that would scale below 0_8 shows compact with a thumbnail and a title, else no pill`() {
        // 8:1 art: its safe area is 460.8dp at full height.
        assertEquals(PillLook.NONE, CampaignPillFit.layout(328f, art(aspect = 8.0)).look)
        assertEquals(PillLook.NONE, CampaignPillFit.layout(328f, art(aspect = 8.0, thumbnail = true)).look)
        assertEquals(PillLook.COMPACT, CampaignPillFit.layout(328f, art(aspect = 8.0, thumbnail = true, title = true)).look)
        assertEquals(PillLook.ART, CampaignPillFit.layout(552f, art(aspect = 8.0)).look)
        // Exactly 0.8 still draws the art.
        assertEquals(PillLook.ART, CampaignPillFit.layout(0.8f * 460.8f + 76f, art(aspect = 8.0)).look)
    }

    @Test fun `ART_TEXT pins the art to the end and keeps the words clear of its subject, up to 420dp`() {
        val content = art(CampaignPillLayout.ART_TEXT, title = true)
        val phone = CampaignPillFit.layout(380f, content)
        assertEquals(PillLook.ART_TEXT, phone.look)
        assertBox(PillBox(20f, 0f, 360f, 72f), phone.art)
        assertBox(PillBox(24f, 0f, 224f, 72f), phone.text)
        assertEquals(256f, phone.scrimEnd!!, 0.01f)
        assertEquals(172f, CampaignPillFit.layout(328f, content).text!!.width, 0.01f)
        assertEquals(420f, CampaignPillFit.layout(840f, content).text!!.width, 0.01f)
        assertEquals("no title: drawn as art", PillLook.ART, CampaignPillFit.layout(380f, art(CampaignPillLayout.ART_TEXT)).look)
    }

    @Test fun `several pills share the slot without costing any of them the look it has alone`() {
        fun row(width: Float, tablet: Boolean = false, vararg contents: PillContent = arrayOf(art(), art())) = CampaignPillFit.row(width, contents.toList(), tablet)
        assertEquals("a 412dp phone: the next one peeks", PillRowFit(PillRowLook.SWIPED, 344f), row(380f))
        // A 360dp phone: 292dp would leave no room for the words, so no peek.
        assertEquals(PillRowFit(PillRowLook.SWIPED, 328f), row(328f))
        assertEquals("a tablet's column beside the player", PillRowFit(PillRowLook.SIDE_BY_SIDE, 335f), row(678f, tablet = true))
        assertEquals(PillRowFit(PillRowLook.STACKED, 552f), row(552f, tablet = true))
        assertEquals("8:1 art only fits the full column", PillRowFit(PillRowLook.STACKED, 678f), row(678f, tablet = true, art(aspect = 8.0), art()))
        for (width in listOf(288f, 328f, 380f, 552f, 678f, 840f)) {
            val contents = listOf(art(), art(aspect = 8.0, thumbnail = true, title = true))
            val fit = CampaignPillFit.row(width, contents, tablet = width > 500f)
            contents.forEach { assertEquals("$width", CampaignPillFit.layout(width, it).look, CampaignPillFit.layout(fit.width, it).look) }
        }
    }

    @Test fun `COMPACT puts a 56dp thumbnail 8dp in and the words up to the × lane`() {
        val geometry = CampaignPillFit.layout(380f, PillContent(CampaignPillLayout.COMPACT, 1.0, 0.0, 1.0, hasTitle = true, hasThumbnail = true))
        assertEquals(PillLook.COMPACT, geometry.look)
        assertBox(PillBox(8f, 8f, 56f, 56f), geometry.thumbnail)
        assertBox(PillBox(76f, 0f, 244f, 72f), geometry.text)
    }

    @Test fun `the dark edge colour goes only with the dark art`() {
        val light = 0xF4E9D8
        val dark = 0x120B18
        assertEquals(dark, PillContrast.edgeColor(light, dark, darkTheme = true, hasDarkArt = true))
        assertEquals("the light art in the dark theme keeps the colour it fades to", light, PillContrast.edgeColor(light, dark, darkTheme = true, hasDarkArt = false))
        assertEquals(light, PillContrast.edgeColor(light, dark, darkTheme = false, hasDarkArt = true))
        assertEquals("no dark colour given", light, PillContrast.edgeColor(light, null, darkTheme = true, hasDarkArt = true))
    }

    @Test fun `a dark edge gets an outline on a dark page only, and words fall back to the better of white or black`() {
        val edge = 0x120B18
        assertTrue("dark page", PillContrast.needsEdgeStroke(edge, page = 0x141218))
        assertTrue("Pure black", PillContrast.needsEdgeStroke(edge, page = 0x000000))
        assertFalse("light page", PillContrast.needsEdgeStroke(edge, page = 0xFEF7FF))
        assertTrue("pale art on a light page", PillContrast.needsEdgeStroke(0xF8F4F8, page = 0xFEF7FF))
        assertEquals(21.0, PillContrast.ratio(0xFFFFFF, 0x000000), 0.01)
        assertEquals("a readable colour is kept", 0xFFD1E8, PillContrast.textColor(edge, 0xFFD1E8))
        assertEquals("an unreadable one gives way to white", 0xFFFFFF, PillContrast.textColor(edge, 0x301A30))
        assertEquals("black on a pale edge", 0x000000, PillContrast.textColor(0xFFE9A8, null))
    }
}
