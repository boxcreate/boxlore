package cx.aswin.boxlore.feature.home.components

import androidx.compose.runtime.saveable.SaverScope
import cx.aswin.boxlore.core.catalog.campaign.CampaignHeroPosition
import cx.aswin.boxlore.core.testing.TestFixtures
import cx.aswin.boxlore.feature.home.HeroType
import cx.aswin.boxlore.feature.home.HomeSectionsUiState
import cx.aswin.boxlore.feature.home.SmartHeroItem
import org.junit.Assert.assertEquals
import org.junit.Test

/** Where the campaign slide sits among the hero items, and how the saved hero card moves when it comes or goes. */
class HeroPagesTest {
    private fun item(type: HeroType) = SmartHeroItem(type, TestFixtures.podcast(id = type.name, title = type.name, imageUrl = ""), type.name)

    private val spotlight = listOf(item(HeroType.SPOTLIGHT), item(HeroType.SPOTLIGHT))

    @Test fun `first puts the slide first, with or without a Resume card`() {
        assertEquals(0, HeroPages.promoSlot(listOf(item(HeroType.RESUME)) + spotlight, CampaignHeroPosition.FIRST))
        assertEquals(0, HeroPages.promoSlot(spotlight, CampaignHeroPosition.FIRST))
    }

    @Test fun `after_resume follows a leading Resume card or collection, else goes first`() {
        assertEquals(1, HeroPages.promoSlot(listOf(item(HeroType.RESUME)) + spotlight, CampaignHeroPosition.AFTER_RESUME))
        assertEquals(1, HeroPages.promoSlot(listOf(item(HeroType.RESUME_GRID)) + spotlight, CampaignHeroPosition.AFTER_RESUME))
        assertEquals(0, HeroPages.promoSlot(listOf(item(HeroType.NEW_EPISODES_GRID)) + spotlight, CampaignHeroPosition.AFTER_RESUME))
        assertEquals(0, HeroPages.promoSlot(spotlight + item(HeroType.RESUME), CampaignHeroPosition.AFTER_RESUME))
        // Before the items load (the skeleton), no Resume card is known.
        assertEquals(0, HeroPages.promoSlot(emptyList(), CampaignHeroPosition.AFTER_RESUME))
    }

    @Test fun `a slide the listener's rules moved to the end is the last page, whatever its position`() {
        assertEquals(3, HeroPages.promoSlot(listOf(item(HeroType.RESUME)) + spotlight, CampaignHeroPosition.AFTER_RESUME, atEnd = true))
        assertEquals(2, HeroPages.promoSlot(spotlight, CampaignHeroPosition.FIRST, atEnd = true))
        assertEquals(0, HeroPages.promoSlot(emptyList(), CampaignHeroPosition.FIRST, atEnd = true))
    }

    @Test fun `hero item positions never count the slide`() {
        val pages = HeroPages(itemCount = 3, promoAt = 1)
        assertEquals(4, pages.size)
        assertEquals(listOf(0, 1, 2), (0 until pages.size).filterNot(pages::isPromo).map(pages::itemIndex))
        assertEquals(listOf(0, 2, 3), (0 until 3).map(pages::pageOf))
        assertEquals(1, HeroPages(itemCount = 0, promoAt = 0).size)
        assertEquals(listOf(0, 1, 2), (0 until 3).map(HeroPages(3, null)::itemIndex))
    }

    @Test fun `up-next pages skip the slide and wrap round`() {
        val pages = HeroPages(itemCount = 4, promoAt = 1)
        assertEquals(listOf(2, 3, 4), pages.nextItemPages(page = 0, count = 3))
        assertEquals(listOf(2, 3, 4), pages.nextItemPages(page = 1, count = 3))
        assertEquals(listOf(0, 2, 3), pages.nextItemPages(page = 4, count = 3))
        assertEquals(emptyList<Int>(), HeroPages(itemCount = 0, promoAt = 0).nextItemPages(0, 3))
    }

    @Test fun `Marquee stays on the slide as long as on a Spotlight card, or until its animation has played`() {
        val pages = HeroPages(itemCount = spotlight.size, promoAt = 0)
        assertEquals(marqueeDwellMillis(spotlight[0]), marqueePageDwellMillis(spotlight, pages, 0))
        assertEquals(marqueeDwellMillis(spotlight[1]), marqueePageDwellMillis(spotlight, pages, 2))
        assertEquals("a short play keeps the usual stay", marqueeDwellMillis(spotlight[0]), marqueePageDwellMillis(spotlight, pages, 0, promoPlayMillis = 2_000))
        assertEquals("three 5 s loops", 15_000L, marqueePageDwellMillis(spotlight, pages, 0, promoPlayMillis = 15_000))
        assertEquals("only the slide waits for it", marqueeDwellMillis(spotlight[0]), marqueePageDwellMillis(spotlight, pages, 1, promoPlayMillis = 15_000))
    }

    @Test fun `the saved card stays the same card as the slide comes, moves and goes`() {
        // Added at 0 or 1: every page from the slot on moves forward one.
        assertEquals(1, HeroPages.shiftIndex(0, from = null, to = 0))
        assertEquals(3, HeroPages.shiftIndex(2, from = null, to = 1))
        assertEquals(0, HeroPages.shiftIndex(0, from = null, to = 1))
        // Removed: later pages move back one, never below the slot, and the slide's page shows the card after it.
        assertEquals(1, HeroPages.shiftIndex(2, from = 1, to = null))
        assertEquals(1, HeroPages.shiftIndex(1, from = 1, to = null))
        assertEquals(0, HeroPages.shiftIndex(0, from = 0, to = null))
        assertEquals(0, HeroPages.shiftIndex(1, from = 0, to = null))
        assertEquals(0, HeroPages.shiftIndex(0, from = 1, to = null))
        // Moved (a Resume card arrived or went): the listener on a show stays on it, and on the slide stays on the slide.
        assertEquals(2, HeroPages.shiftIndex(2, from = 0, to = 1))
        assertEquals(0, HeroPages.shiftIndex(1, from = 0, to = 1))
        assertEquals(1, HeroPages.shiftIndex(0, from = 0, to = 1))
        assertEquals(0, HeroPages.shiftIndex(1, from = 1, to = 0))
        // Sent to the end: the listener on it sees the card after it, as when it goes; others keep theirs.
        assertEquals(0, HeroPages.shiftIndex(0, from = 0, to = 4, leaveSlide = true))
        assertEquals(1, HeroPages.shiftIndex(2, from = 0, to = 4, leaveSlide = true))
    }

    @Test fun `a listener on a slide at the end stays on it as the hero's items change round it`() {
        val sections = HomeSectionsUiState.initial()
        sections.syncHeroPromo(4, atEnd = true)
        sections.heroIndex.intValue = 4
        sections.syncHeroPromo(5, atEnd = true)
        assertEquals("a new hero item before it", 5, sections.heroIndex.intValue)
        sections.syncHeroPromo(3, atEnd = true)
        assertEquals("two fewer", 3, sections.heroIndex.intValue)

        // After Resume with Resume the only item: slot 1 is also the hero's end, and the slide is not sent anywhere.
        val resume = HomeSectionsUiState.initial()
        resume.syncHeroPromo(1)
        resume.heroIndex.intValue = 1
        resume.syncHeroPromo(2)
        assertEquals(2, resume.heroIndex.intValue)
    }

    @Test fun `Undo brings a listener moved off the slide by its × back onto it, and only them`() {
        for (closed in listOf<Pair<Int?, Boolean>>(4 to true, null to false)) {
            val sections = HomeSectionsUiState.initial()
            sections.syncHeroPromo(0, key = "slide")
            sections.syncHeroPromo(closed.first, atEnd = closed.second, key = "slide".takeIf { closed.first != null })
            assertEquals("$closed: the card after it", 0, sections.heroIndex.intValue)
            sections.syncHeroPromo(0, key = "slide")
            assertEquals("$closed: Undo, back on the slide", 0, sections.heroIndex.intValue)
        }

        val swiped = HomeSectionsUiState.initial()
        swiped.syncHeroPromo(0, key = "slide")
        swiped.syncHeroPromo(4, atEnd = true, key = "slide")
        swiped.heroIndex.intValue = 2
        swiped.syncHeroPromo(0, key = "slide")
        assertEquals("moved on since: keeps their show", 3, swiped.heroIndex.intValue)

        val other = HomeSectionsUiState.initial()
        other.syncHeroPromo(0, key = "slide")
        other.syncHeroPromo(null)
        other.syncHeroPromo(0, key = "another campaign")
        assertEquals("a different slide arriving keeps their show", 1, other.heroIndex.intValue)
    }

    @Test fun `Home's saved card follows the slide, also after a process-death restore`() {
        val sections = HomeSectionsUiState.initial()
        // The first hero Home shows starts on its first page, the slide.
        sections.syncHeroPromo(0)
        assertEquals(0, sections.heroIndex.intValue)
        sections.heroIndex.intValue = 2
        sections.syncHeroPromo(0)
        assertEquals("no change, no move", 2, sections.heroIndex.intValue)

        val saved = with(HomeSectionsUiState.Saver) { SaverScope { true }.save(sections) }!!
        val restored = HomeSectionsUiState.Saver.restore(saved)!!
        assertEquals(2, restored.heroIndex.intValue)
        // The campaign ended at the boundary the restore came back to: the same show, one page back.
        restored.syncHeroPromo(null)
        assertEquals(1, restored.heroIndex.intValue)
        // A new campaign at the next boundary: the same show, one page on.
        restored.syncHeroPromo(0)
        assertEquals(2, restored.heroIndex.intValue)
    }

    @Test fun `a Home without the slide at first keeps its card when the slide arrives`() {
        val sections = HomeSectionsUiState.initial()
        sections.syncHeroPromo(null)
        sections.heroIndex.intValue = 1
        sections.syncHeroPromo(0)
        assertEquals(2, sections.heroIndex.intValue)
    }
}
