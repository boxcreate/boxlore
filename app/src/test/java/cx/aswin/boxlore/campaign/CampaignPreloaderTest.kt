package cx.aswin.boxlore.campaign

import android.app.Application
import android.content.ComponentCallbacks2
import androidx.test.core.app.ApplicationProvider
import cx.aswin.boxlore.core.catalog.campaign.CampaignOpensIn
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.serialization.json.JsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * One campaign page is prepared ahead of a tap only when it is cheap (startup done, an entry shown,
 * Home idle, an unmetered network, no low-RAM phone or saver mode), with its images blocked, and it
 * goes on memory pressure, after two minutes in the background, or when the campaign changes.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], application = Application::class)
@OptIn(ExperimentalCoroutinesApi::class)
class CampaignPreloaderTest {
    private val scope = TestScope(StandardTestDispatcher())
    private val pages = FakeCampaignPages()
    private val preloader =
        CampaignPreloader(ApplicationProvider.getApplicationContext(), scope) { campaign ->
            CampaignPageSession(campaign, pages, scope, RecordingCampaignEvents())
        }
    private val ready =
        CampaignPreloadConditions(
            startupReady = true,
            entryShown = true,
            homeIdleMs = CampaignPreloadConditions.HOME_IDLE_MS,
            unmetered = true,
            lowRamDevice = false,
            dataSaver = false,
            batterySaver = false,
        )
    private val campaign = testCampaign()

    private fun preload(conditions: CampaignPreloadConditions = ready, online: Boolean = true) =
        preloader.preload(campaign, JsonObject(emptyMap()), conditions, online)

    @Test
    fun `nothing is prepared unless every condition allows it, nor for a page that opens in the browser`() {
        listOf(
            ready.copy(startupReady = false),
            ready.copy(entryShown = false),
            ready.copy(homeIdleMs = CampaignPreloadConditions.HOME_IDLE_MS - 1),
            ready.copy(unmetered = false),
            ready.copy(lowRamDevice = true),
            ready.copy(dataSaver = true),
            ready.copy(batterySaver = true),
        ).forEach { conditions ->
            assertFalse(conditions.toString(), conditions.allowPreload())
            preload(conditions)
        }
        preload(online = false)
        val inBrowser = testCampaign(pageUrl = "https://example.com/season", opensIn = CampaignOpensIn.BROWSER)
        preloader.preload(inBrowser, JsonObject(emptyMap()), ready, online = true)
        assertTrue(pages.created.isEmpty())
        assertNull(preloader.preparedKey)
    }

    @Test
    fun `one page is prepared and loaded with images blocked, and handed over once`() {
        preload()
        preload()
        val page = pages.created.single()
        assertEquals(1, page.loads.size)
        assertFalse(page.imagesAllowed)

        val session = preloader.take(campaign.key)
        assertNotNull(session)
        assertNull(preloader.take(campaign.key))
        assertTrue(session!!.hasPage)
        assertFalse(page.destroyed)
        assertSame(campaign, session.campaign)
    }

    @Test
    fun `memory pressure releases the prepared page, mild trims don't`() {
        preload()
        @Suppress("DEPRECATION")
        preloader.onTrimMemory(ComponentCallbacks2.TRIM_MEMORY_RUNNING_MODERATE)
        assertNotNull(preloader.preparedKey)

        preloader.onTrimMemory(ComponentCallbacks2.TRIM_MEMORY_UI_HIDDEN)
        assertNull(preloader.preparedKey)
        assertTrue(pages.created.single().destroyed)

        preload()
        @Suppress("DEPRECATION")
        preloader.onTrimMemory(ComponentCallbacks2.TRIM_MEMORY_RUNNING_LOW)
        assertNull(preloader.preparedKey)
    }

    @Test
    fun `two minutes in the background release it, coming back sooner keeps it`() {
        preload()
        preloader.onAppBackground()
        scope.advanceTimeBy(CampaignPreloader.BACKGROUND_RELEASE_MS - 1)
        scope.runCurrent()
        preloader.onAppForeground()
        scope.advanceTimeBy(CampaignPreloader.BACKGROUND_RELEASE_MS)
        scope.runCurrent()
        assertNotNull(preloader.preparedKey)

        preloader.onAppBackground()
        scope.advanceTimeBy(CampaignPreloader.BACKGROUND_RELEASE_MS + 1)
        scope.runCurrent()
        assertNull(preloader.preparedKey)
        assertTrue(pages.created.single().destroyed)
    }

    @Test
    fun `a new or withdrawn campaign releases a page prepared for the old one`() {
        preload()
        preloader.onActiveCampaigns(listOf(campaign))
        assertNotNull(preloader.preparedKey)

        preloader.onActiveCampaigns(listOf(testCampaign(rev = 2)))
        assertNull(preloader.preparedKey)

        preload()
        preloader.onActiveCampaigns(emptyList())
        assertNull(preloader.preparedKey)
        assertTrue(pages.created.all { it.destroyed })
    }

    @Test
    fun `a page the web view can't build is not kept`() {
        pages.failCreation = true
        preload()
        assertNull(preloader.preparedKey)
    }
}
