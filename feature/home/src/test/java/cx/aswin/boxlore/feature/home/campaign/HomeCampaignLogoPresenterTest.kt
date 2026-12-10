package cx.aswin.boxlore.feature.home.campaign

import androidx.compose.ui.graphics.ImageBitmap
import cx.aswin.boxlore.core.catalog.campaign.ActiveCampaign
import cx.aswin.boxlore.core.catalog.campaign.CampaignHint
import cx.aswin.boxlore.feature.home.campaign.CampaignLogoFixtures.campaign
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertSame
import org.junit.jupiter.api.Test
import org.mockito.Mockito.mock

/**
 * Home's campaign logo is decided at presentation boundaries: decoded while Home's caches restore,
 * shown with the first snapshot only if its art is ready (the splash never waits), and changed only
 * when Home starts again, never while it is on screen.
 */
class HomeCampaignLogoPresenterTest {
    private val art = CampaignLogoArt(mock(ImageBitmap::class.java), null, null, null)
    private val source = FakeHomeCampaigns()
    private val decodes = mutableMapOf<Int, CompletableDeferred<CampaignLogoArt?>>()
    private val firstSnapshot = CompletableDeferred<Unit>()
    private val tracked = mutableListOf<ActiveCampaign>()

    private fun TestScope.presenter(): HomeCampaignLogoPresenter {
        val dispatcher = StandardTestDispatcher(testScheduler)
        return HomeCampaignLogoPresenter(
            scope = backgroundScope,
            firstSnapshot = { firstSnapshot.await() },
            decoder = { campaign -> decodes.getOrPut(campaign.key.rev) { CompletableDeferred() }.await() },
            decodeDispatcher = dispatcher,
            onFirstShown = { tracked += it },
        ).also { it.start(source) }
    }

    private fun decoded(rev: Int, result: CampaignLogoArt? = art) {
        decodes.getOrPut(rev) { CompletableDeferred() }.complete(result)
    }

    @Test
    fun `a campaign decoded before Home's first snapshot shows with it`() = runTest {
        source.active.value = campaign()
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
    fun `art not decoded in time keeps the wordmark for that boundary`() = runTest {
        source.active.value = campaign()
        val presenter = presenter()
        runCurrent()
        firstSnapshot.complete(Unit)
        runCurrent()
        assertNull(presenter.logo.value, "the first snapshot never waits for the art")

        decoded(1)
        runCurrent()
        presenter.onHomeStarted()
        assertNull(presenter.logo.value, "a late decode never pops in")

        // The next boundary brings the campaign again; decoded by the time Home starts, it shows.
        source.active.value = campaign(rev = 2)
        decoded(2)
        runCurrent()
        assertNull(presenter.logo.value, "never while Home is on screen")
        presenter.onHomeStarted()
        assertEquals(2, presenter.logo.value?.campaign?.key?.rev)
    }

    @Test
    fun `a withdrawn campaign leaves when Home starts again, not mid-view`() = runTest {
        source.active.value = campaign()
        val presenter = presenter()
        decoded(1)
        runCurrent()
        firstSnapshot.complete(Unit)
        runCurrent()
        assertNotNull(presenter.logo.value)

        source.active.value = null
        runCurrent()
        assertNotNull(presenter.logo.value, "still on screen until the next boundary")
        presenter.onHomeStarted()
        assertNull(presenter.logo.value)
    }

    @Test
    fun `offline at the boundary, art that fails or a campaign without a logo keep the wordmark`() = runTest {
        source.online = false
        source.active.value = campaign()
        val presenter = presenter()
        decoded(1)
        runCurrent()
        firstSnapshot.complete(Unit)
        runCurrent()
        assertNull(presenter.logo.value, "offline at start")

        source.online = true
        source.active.value = campaign(rev = 2)
        decoded(2, result = null)
        runCurrent()
        presenter.onHomeStarted()
        assertNull(presenter.logo.value, "the still didn't decode")

        source.active.value = campaign(rev = 3, withLogo = false)
        runCurrent()
        presenter.onHomeStarted()
        assertNull(presenter.logo.value, "a hero-only campaign")
        assertEquals(setOf(1, 2), decodes.keys, "a campaign with no logo decodes nothing")
    }

    @Test
    fun `shown is reported once per boundary and only the first time per id, rev and entry`() = runTest {
        source.active.value = campaign()
        val presenter = presenter()
        decoded(1)
        runCurrent()
        firstSnapshot.complete(Unit)
        runCurrent()
        val first = presenter.logo.value!!
        presenter.onLogoShown(first)
        presenter.onLogoShown(first)
        runCurrent()
        assertEquals(listOf(campaign()), tracked)
        assertEquals(1, source.shownMarks.size)

        // The same campaign at a later boundary: Home asks again, the repository has it already.
        source.active.value = campaign().copy(pageTitle = "Same campaign, next boundary")
        decodes[1] = CompletableDeferred(art)
        runCurrent()
        presenter.onHomeStarted()
        presenter.onLogoShown(presenter.logo.value!!)
        runCurrent()
        assertEquals(1, tracked.size)
    }

    @Test
    fun `the hint shows at most twice per campaign version and never after a tap`() = runTest {
        source.active.value = campaign()
        val presenter = presenter()
        decoded(1)
        runCurrent()
        firstSnapshot.complete(Unit)
        runCurrent()
        val logo = presenter.logo.value!!
        presenter.onHintReady(logo)
        presenter.onHintReady(logo)
        runCurrent()
        assertEquals(CampaignHintStep.SHOW, logo.hint)
        assertEquals(listOf(CampaignHint.SHOWING), source.hintEvents, "asked once per boundary")

        // Two more boundaries with the same version: one more showing, then none.
        val steps = (2..3).map { boundary ->
            source.active.value = campaign().copy(pageTitle = "boundary $boundary")
            decodes[1] = CompletableDeferred(art)
            runCurrent()
            presenter.onHomeStarted()
            val next = presenter.logo.value!!
            presenter.onHintReady(next)
            runCurrent()
            next.hint
        }
        assertEquals(listOf(CampaignHintStep.SHOW, CampaignHintStep.DONE), steps)
    }

    @Test
    fun `a tap opens the campaign and retires its hint`() = runTest {
        source.active.value = campaign()
        val presenter = presenter()
        decoded(1)
        runCurrent()
        firstSnapshot.complete(Unit)
        runCurrent()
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
    fun `counts never go to a campaign the repository has moved past`() = runTest {
        source.active.value = campaign()
        val presenter = presenter()
        decoded(1)
        runCurrent()
        firstSnapshot.complete(Unit)
        runCurrent()
        val logo = presenter.logo.value!!
        source.active.value = campaign(rev = 2)
        runCurrent()

        presenter.onLogoShown(logo)
        presenter.onHintReady(logo)
        presenter.onLogoClick(logo)
        runCurrent()
        assertEquals(emptyList<String>(), source.shownMarks)
        assertEquals(emptyList<CampaignHint>(), source.hintEvents)
        assertEquals(CampaignHintStep.DONE, logo.hint)
    }
}
