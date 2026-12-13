package cx.aswin.boxlore.servercards

import android.app.Application
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import cx.aswin.boxlore.core.analytics.AnalyticsHelper
import cx.aswin.boxlore.core.model.ServerCard
import cx.aswin.boxlore.core.model.ServerCardButton
import cx.aswin.boxlore.core.model.ServerCardColor
import cx.aswin.boxlore.core.model.ServerCardPlace
import cx.aswin.boxlore.navigation.AppLinkTargets
import cx.aswin.boxlore.navigation.LinkedScreen
import cx.aswin.boxlore.navigation.isOpenableLink
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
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
 * acted on only once its link opened, and the app reads the stored cards at start, asks the server once
 * the startup gate opens, and asks again on coming back after 30 minutes away.
 */
@OptIn(ExperimentalCoroutinesApi::class)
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
    fun `a tap counts as acted only once its link opened`() {
        val tried = mutableListOf<String>()
        val opens = { link: String, settled: (Boolean) -> Unit ->
            val opened = tried.add(link) && link.startsWith("https://")
            settled(opened)
            opened
        }
        assertTrue(openCardButton(card, ServerCardPlace.PLAYER, 1, links, opens))
        assertFalse(openCardButton(card, ServerCardPlace.PLAYER, 0, links, opens))
        assertFalse(openCardButton(card, ServerCardPlace.PLAYER, 2, links) { _, _ -> error("no third button") })
        assertEquals(listOf("https://boxlore.in/yearinreview", "boxlore://explore"), tried)
        val acted = "feature_announcement_action" to mapOf("action" to "acted", "surface" to "card", "place" to "player", "card_id" to "yir-2026", "rev" to 3, "button" to 1)
        assertEquals(listOf(acted), events)

        // A player link answers later: it counts only if the player opened in the end.
        var later: ((Boolean) -> Unit)? = null
        val waits = { _: String, settled: (Boolean) -> Unit ->
            later = settled
            true
        }
        assertTrue(openCardButton(card, ServerCardPlace.PLAYER, 1, links, waits))
        later!!(false)
        assertTrue(openCardButton(card, ServerCardPlace.PLAYER, 1, links, waits))
        assertEquals(listOf(acted), events)
        later!!(true)
        assertEquals(listOf(acted, acted), events)
    }

    @Test
    fun `through the real router a web link counts at once and a player link only once the player opened`() {
        var pending: ((Boolean) -> Unit)? = null
        val player = LinkedScreen(
            canOpen = { true },
            open = { true },
            openThen = { settled ->
                pending = settled
                true
            },
        )
        val targets = links.copy(openExternal = { true }, player = player)
        val routed = card.copy(buttons = listOf(ServerCardButton("Play", "boxlore://player"), ServerCardButton("Read", "https://boxlore.in/yearinreview")))

        assertTrue(openCardButton(routed, ServerCardPlace.HOME_TOP, 1, targets))
        assertEquals(1, events.size)
        assertTrue(openCardButton(routed, ServerCardPlace.HOME_TOP, 0, targets))
        pending!!(false)
        assertEquals("no session to bring back: nothing opened", 1, events.size)
        assertTrue(openCardButton(routed, ServerCardPlace.HOME_TOP, 0, targets))
        pending!!(true)
        assertEquals(2, events.size)
    }

    @Test
    fun `the stored cards come first, the server waits for the startup gate, and only a long absence asks again`() = runTest {
        val asked = mutableListOf<Boolean>()
        val gate = CompletableDeferred<Unit>()
        var now = 0L
        val owner = object : LifecycleOwner {
            val registry = LifecycleRegistry.createUnsafe(this)
            override val lifecycle: Lifecycle get() = registry
        }
        owner.registry.currentState = Lifecycle.State.RESUMED
        ServerCardsStartup({ network -> asked += network }, this, { gate.await() }) { now }.start(owner.lifecycle)
        runCurrent()
        assertEquals("the stored copy, no request", listOf(false), asked)

        gate.complete(Unit)
        runCurrent()
        assertEquals(listOf(false, true), asked)

        owner.registry.currentState = Lifecycle.State.CREATED
        now = ServerCardsStartup.AWAY_MS - 1
        owner.registry.currentState = Lifecycle.State.RESUMED
        runCurrent()
        assertEquals("a short absence", listOf(false, true), asked)

        owner.registry.currentState = Lifecycle.State.CREATED
        now += ServerCardsStartup.AWAY_MS
        owner.registry.currentState = Lifecycle.State.RESUMED
        runCurrent()
        assertEquals(listOf(false, true, true), asked)
    }

    @Test
    fun `coming back after 30 minutes away asks again`() {
        assertFalse(ServerCardsStartup.returnRefreshes(stoppedAtMs = 0L, nowMs = ServerCardsStartup.AWAY_MS - 1))
        assertTrue(ServerCardsStartup.returnRefreshes(stoppedAtMs = 0L, nowMs = ServerCardsStartup.AWAY_MS))
    }
}
