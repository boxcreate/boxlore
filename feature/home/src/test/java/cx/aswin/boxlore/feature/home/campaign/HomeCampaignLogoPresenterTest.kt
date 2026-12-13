package cx.aswin.boxlore.feature.home.campaign

import androidx.compose.ui.graphics.ImageBitmap
import cx.aswin.boxlore.core.catalog.campaign.ActiveCampaign
import cx.aswin.boxlore.core.catalog.campaign.CampaignHint
import cx.aswin.boxlore.feature.home.campaign.CampaignLogoFixtures.campaign
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNotSame
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertSame
import org.junit.jupiter.api.Test
import org.mockito.Mockito.mock

/**
 * Home's campaign logo follows the repository's presentation boundaries: decoded while Home's caches
 * restore, shown with the first snapshot only if its art is ready (the splash never waits), and
 * changed only when a boundary arrives, even one that keeps the same campaign.
 */
class HomeCampaignLogoPresenterTest {
    private val art = CampaignLogoArt(mock(ImageBitmap::class.java), null, null, null)
    private val source = FakeHomeCampaigns()
    private val decodes = mutableMapOf<Int, CompletableDeferred<CampaignLogoArt?>>()
    private val decodeCalls = mutableListOf<Int>()
    private val firstSnapshot = CompletableDeferred<Unit>()
    private val tracked = mutableListOf<ActiveCampaign>()

    private fun TestScope.presenter(): HomeCampaignLogoPresenter {
        val dispatcher = StandardTestDispatcher(testScheduler)
        return HomeCampaignLogoPresenter(
            scope = backgroundScope,
            firstSnapshot = { firstSnapshot.await() },
            decoder = { campaign ->
                decodeCalls += campaign.key.rev
                decodes.getOrPut(campaign.key.rev) { CompletableDeferred() }.await()
            },
            decodeDispatcher = dispatcher,
            onFirstShown = { tracked += it },
        ).also { it.start(source) }
    }

    private fun decoded(rev: Int, result: CampaignLogoArt? = art) {
        decodes.getOrPut(rev) { CompletableDeferred() }.complete(result)
    }

    /** A presenter showing [campaign] from Home's first snapshot. */
    private fun TestScope.shown(campaign: ActiveCampaign = campaign()): HomeCampaignLogoPresenter {
        source.present(campaign)
        val presenter = presenter()
        decoded(campaign.key.rev)
        runCurrent()
        firstSnapshot.complete(Unit)
        runCurrent()
        assertNotNull(presenter.logo.value)
        return presenter
    }

    @Test
    fun `a campaign decoded before Home's first snapshot shows with it`() = runTest {
        source.present(campaign())
        val presenter = presenter()
        decoded(1)
        runCurrent()
        assertNull(presenter.logo.value, "nothing before the first snapshot")

        firstSnapshot.complete(Unit)
        runCurrent()
        assertEquals(campaign(), presenter.logo.value?.campaign)
        assertSame(art, presenter.logo.value?.art)
    }

    @Test
    fun `late art keeps the wordmark for that boundary, and the same campaign shows at the next`() = runTest {
        source.present(campaign())
        val presenter = presenter()
        runCurrent()
        firstSnapshot.complete(Unit)
        runCurrent()
        assertNull(presenter.logo.value, "the first snapshot never waits for the art")

        decoded(1)
        runCurrent()
        assertNull(presenter.logo.value, "a late decode never pops in between boundaries")

        // The repository presents an equal campaign at its next boundary (a long absence).
        source.present(campaign())
        runCurrent()
        assertSame(art, presenter.logo.value?.art)
        assertEquals(listOf(1), decodeCalls, "the late decode is reused, not repeated")
    }

    @Test
    fun `a boundary after the first snapshot swaps the logo once its art is ready, within the grace`() = runTest {
        val presenter = shown()
        val first = presenter.logo.value

        source.present(campaign(rev = 2))
        runCurrent()
        assertSame(first, presenter.logo.value, "no second swap while the new art decodes")
        decoded(2)
        runCurrent()
        assertEquals(2, presenter.logo.value?.campaign?.key?.rev)

        source.present(campaign(rev = 3))
        advanceTimeBy(HomeCampaignLogoPresenter.BOUNDARY_GRACE_MS + 1)
        assertNull(presenter.logo.value, "art not ready in time keeps the wordmark for that boundary")
        decoded(3)
        runCurrent()
        assertNull(presenter.logo.value, "and never pops in afterwards")
        source.present(campaign(rev = 3))
        runCurrent()
        assertEquals(3, presenter.logo.value?.campaign?.key?.rev)
    }

    @Test
    fun `a withdrawn campaign leaves at its boundary, with Home already on screen`() = runTest {
        val presenter = shown()
        source.present(null)
        runCurrent()
        assertNull(presenter.logo.value)
    }

    @Test
    fun `art that fails or a campaign without a logo keep the wordmark, and a failed decode is tried again`() = runTest {
        source.present(campaign())
        val presenter = presenter()
        decoded(1, result = null)
        runCurrent()
        firstSnapshot.complete(Unit)
        runCurrent()
        assertNull(presenter.logo.value, "the still didn't decode")

        decodes[1] = CompletableDeferred(art)
        source.present(campaign())
        runCurrent()
        assertNotNull(presenter.logo.value, "decoded again at the next boundary")

        source.present(campaign(rev = 3, withLogo = false))
        runCurrent()
        assertNull(presenter.logo.value, "a hero-only campaign")
        assertEquals(listOf(1, 1), decodeCalls, "a campaign with no logo decodes nothing")
    }

    @Test
    fun `shown is reported once per boundary and only the first time per id, rev and entry`() = runTest {
        val presenter = shown()
        val first = presenter.logo.value!!
        presenter.onLogoShown(first)
        presenter.onLogoShown(first)
        runCurrent()
        assertEquals(listOf(campaign()), tracked)
        assertEquals(1, source.shownMarks.size)

        // The same campaign at a later boundary: a new logo, and the repository has the mark already.
        source.present(campaign())
        runCurrent()
        val next = presenter.logo.value!!
        assertNotSame(first, next)
        presenter.onLogoShown(next)
        runCurrent()
        assertEquals(1, tracked.size)
    }

    @Test
    fun `the hint shows at most twice per campaign version and never after a tap`() = runTest {
        val presenter = shown()
        val logo = presenter.logo.value!!
        presenter.onHintReady(logo)
        presenter.onHintReady(logo)
        runCurrent()
        assertEquals(CampaignHintStep.SHOW, logo.hint)
        assertEquals(listOf(CampaignHint.SHOWING), source.hintEvents, "asked once per boundary")

        // Two more boundaries keeping the same campaign: one more showing, then none.
        val steps = (2..3).map {
            source.present(campaign())
            runCurrent()
            val next = presenter.logo.value!!
            presenter.onHintReady(next)
            runCurrent()
            next.hint
        }
        assertEquals(listOf(CampaignHintStep.SHOW, CampaignHintStep.DONE), steps)
    }

    @Test
    fun `a campaign without a hint never shows one or counts a showing`() = runTest {
        val presenter = shown(campaign(tapHint = null))
        val logo = presenter.logo.value!!
        presenter.onHintReady(logo)
        runCurrent()

        assertEquals(CampaignHintStep.DONE, logo.hint)
        assertEquals(emptyList<CampaignHint>(), source.hintEvents)
    }

    @Test
    fun `a tap opens the campaign and retires its hint`() = runTest {
        val presenter = shown()
        val logo = presenter.logo.value!!

        assertEquals(campaign(), presenter.onLogoClick(logo))
        runCurrent()
        assertEquals(CampaignHintStep.DONE, logo.hint)
        assertEquals(listOf(CampaignHint.TAPPED), source.hintEvents)

        presenter.onHintReady(logo)
        runCurrent()
        assertEquals(listOf(CampaignHint.TAPPED), source.hintEvents, "no hint after a tap")
    }

    @Test
    fun `a logo the repository has moved past opens nothing and counts nothing`() = runTest {
        val presenter = shown()
        val logo = presenter.logo.value!!
        // The next boundary withdrew it; its replacement is still decoding, so the old logo is drawn.
        source.present(campaign(rev = 2))
        runCurrent()
        assertSame(logo, presenter.logo.value)

        presenter.onLogoShown(logo)
        presenter.onHintReady(logo)
        assertNull(presenter.onLogoClick(logo), "a stale logo never opens a withdrawn page")
        runCurrent()
        assertEquals(emptyList<String>(), source.shownMarks)
        assertEquals(emptyList<CampaignHint>(), source.hintEvents)
        assertEquals(CampaignHintStep.DONE, logo.hint)
    }
}
