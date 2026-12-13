package cx.aswin.boxlore.servercards

import android.app.Application
import cx.aswin.boxlore.core.analytics.AnalyticsHelper
import cx.aswin.boxlore.core.model.ServerCard
import cx.aswin.boxlore.core.model.ServerCardButton
import cx.aswin.boxlore.core.model.ServerCardColor
import cx.aswin.boxlore.core.model.ServerCardPlace
import cx.aswin.boxlore.navigation.AppLinkTargets
import cx.aswin.boxlore.navigation.isOpenableLink
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * The app's side of server cards: a button keeps only a link the shared router opens, a tap counts as
 * acted on only when its link opened, and coming back after 30 minutes away asks again.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class ServerCardsAppTest {
    private val events = mutableListOf<Pair<String, Map<String, Any>>>()
    private lateinit var restore: () -> Unit
    private val links = AppLinkTargets(handleDeepLink = { false }, canOpenLink = { false }, canNavigate = { false }, navigate = {}, openExternal = { false }, openUpdater = {})

    private val card = ServerCard(
        id = "yir-2026",
        rev = 3,
        place = ServerCardPlace.HOME_TOP,
        color = ServerCardColor.SURFACE,
        title = "Your year",
        body = null,
        image = null,
        buttons = listOf(ServerCardButton("Open", "boxlore://explore"), ServerCardButton("Read", "https://boxlore.in/yearinreview")),
        dismissible = true,
    )

    @Before
    fun setUp() {
        restore = AnalyticsHelper.installRecordingSink(events)
    }

    @After
    fun tearDown() = restore()

    @Test
    fun `buttons keep only links the router opens`() {
        assertTrue(isOpenableLink("boxlore://explore"))
        assertTrue(isOpenableLink("https://boxlore.in/yearinreview"))
        assertTrue(isOpenableLink("podcast/920666"))
        assertFalse("not a screen boxlore has", isOpenableLink("boxlore://yearinreview"))
        assertFalse(isOpenableLink("debug"))
        assertFalse(isOpenableLink("javascript:alert(1)"))
    }

    @Test
    fun `a tap counts as acted only when its link opened`() {
        val tried = mutableListOf<String>()

        val opens = { link: String -> tried.add(link) && link.startsWith("https://") }
        assertTrue(openCardButton(card, ServerCardPlace.PLAYER, 1, links, opens))
        assertFalse(openCardButton(card, ServerCardPlace.PLAYER, 0, links, opens))
        assertFalse(openCardButton(card, ServerCardPlace.PLAYER, 2, links) { error("no third button") })

        assertEquals(listOf("https://boxlore.in/yearinreview", "boxlore://explore"), tried)
        assertEquals(
            listOf("feature_announcement_action" to mapOf("action" to "acted", "surface" to "card", "place" to "player", "card_id" to "yir-2026", "rev" to 3, "button" to 1)),
            events,
        )
    }

    @Test
    fun `coming back after 30 minutes away asks again`() {
        assertFalse(ServerCardsStartup.returnRefreshes(stoppedAtMs = 0L, nowMs = ServerCardsStartup.AWAY_MS - 1))
        assertTrue(ServerCardsStartup.returnRefreshes(stoppedAtMs = 0L, nowMs = ServerCardsStartup.AWAY_MS))
    }
}
