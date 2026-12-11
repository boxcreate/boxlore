package cx.aswin.boxlore.campaign

import android.app.Application
import android.content.Intent
import androidx.test.core.app.ApplicationProvider
import cx.aswin.boxlore.core.analytics.AnalyticsHelper
import cx.aswin.boxlore.core.catalog.campaign.CampaignPageSignal
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * The campaign bridge: only boxlore.in's main frame on the campaign's own path is heard, nothing
 * but `hello` before the handshake, actions need a real activation and the resumed route, ids and
 * screens are allowlisted, and the session turns `ended`, `missing` and a silent page into states.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], application = Application::class)
@OptIn(ExperimentalCoroutinesApi::class)
class CampaignBridgeTest {
    private var now = 1_000_000L
    private val bridge = CampaignBridge("ipl-2027", { now }) { JsonObject(mapOf("schema" to JsonPrimitive(1))) }
    private val analytics = mutableListOf<Pair<String, Map<String, Any>>>()
    private lateinit var restoreAnalytics: () -> Unit

    @Before
    fun setUp() {
        restoreAnalytics = AnalyticsHelper.installRecordingSink(analytics)
    }

    @After
    fun tearDown() = restoreAnalytics()

    private fun send(
        json: String?,
        origin: String = CampaignBridgeProtocol.ORIGIN,
        mainFrame: Boolean = true,
        url: String = PAGE,
        resumed: Boolean = true,
    ) = bridge.receive(CampaignInbound(json, origin, mainFrame, url, resumed))

    private fun call(type: String, args: String = "{}", id: String = "c1") = """{"v":1,"id":"$id","type":"$type","args":$args}"""

    private fun hello(id: String = "ipl-2027", kind: String = "page") = send(call("hello", """{"kind":"$kind","campaignId":"$id"}""", "h1"))

    private fun errorOf(reply: String?): String? = reply?.let { Json.parseToJsonElement(it).jsonObject["error"]?.jsonPrimitive?.content }

    private fun okOf(reply: String?): Boolean = reply?.let { Json.parseToJsonElement(it).jsonObject["ok"]?.jsonPrimitive?.content } == "true"

    @Test
    fun `oversized, non-JSON, non-object and id-less messages are dropped, a bad envelope is unsupported`() {
        hello()
        assertEquals(CampaignBridgeResult.DROPPED, send("x".repeat(CampaignBridgeProtocol.MAX_MESSAGE_LENGTH + 1)))
        assertEquals(CampaignBridgeResult.DROPPED, send("not json"))
        assertEquals(CampaignBridgeResult.DROPPED, send("[1,2]"))
        assertEquals(CampaignBridgeResult.DROPPED, send("""{"v":1,"type":"close"}"""))
        assertEquals(CampaignBridgeResult.DROPPED, send("""{"v":1,"id":"has space","type":"close"}"""))
        assertEquals("unsupported", errorOf(send("""{"v":2,"id":"a","type":"close"}""").reply))
        assertEquals("unsupported", errorOf(send("""{"v":1,"id":"a","type":"close","args":[1]}""").reply))
        assertEquals("unsupported", errorOf(send(call("track", """{"event":"x"}""")).reply))
        assertEquals("unsupported", errorOf(send(call("somethingNew")).reply))
    }

    @Test
    fun `another origin, a sub-frame, another path or another host are dropped`() {
        assertEquals(CampaignBridgeResult.DROPPED, send(call("hello", """{"kind":"page","campaignId":"ipl-2027"}"""), origin = "https://evil.example"))
        assertEquals(CampaignBridgeResult.DROPPED, send(call("hello", """{"kind":"page","campaignId":"ipl-2027"}"""), mainFrame = false))
        assertEquals(CampaignBridgeResult.DROPPED, send(call("hello", """{"kind":"page","campaignId":"ipl-2027"}"""), url = "https://boxlore.in/share?type=podcast&id=1"))
        assertEquals(CampaignBridgeResult.DROPPED, send(call("hello", """{"kind":"page","campaignId":"ipl-2027"}"""), url = "https://boxlore.in/c/other/"))
        assertEquals(CampaignBridgeResult.DROPPED, send(call("hello", """{"kind":"page","campaignId":"ipl-2027"}"""), url = "https://boxlore.in:8443/c/ipl-2027/"))
        assertEquals(CampaignBridgeResult.DROPPED, send(call("hello", """{"kind":"page","campaignId":"ipl-2027"}"""), url = PLAIN_PAGE))
        assertNull(bridge.pageKind)
    }

    @Test
    fun `nothing but hello is heard before a hello naming this campaign, and a navigation starts over`() {
        assertEquals(CampaignBridgeResult.DROPPED, send(call("ready")))
        assertEquals(CampaignBridgeResult.DROPPED, send(call("close")))
        assertEquals(CampaignBridgeResult.DROPPED, hello(id = "another-campaign"))
        assertEquals(CampaignEffect.Hello(CampaignPageKind.PAGE), hello().effect)
        assertEquals(CampaignEffect.Ready, send(call("ready")).effect)

        bridge.onMainFrameNavigation()

        assertEquals(CampaignBridgeResult.DROPPED, send(call("close")))
    }

    @Test
    fun `hello and ready work while preloaded, actions wait for the resumed route`() {
        assertEquals(CampaignEffect.Hello(CampaignPageKind.PAGE), send(call("hello", """{"kind":"page","campaignId":"ipl-2027"}"""), resumed = false).effect)
        assertEquals(CampaignEffect.Ready, send(call("ready"), resumed = false).effect)
        assertEquals(CampaignBridgeResult.DROPPED, send(call("close"), resumed = false))
        assertEquals(CampaignEffect.Close, send(call("close")).effect)
    }

    @Test
    fun `gated calls need an activation, spend it, and expire after a second`() {
        hello()
        val open = call("openScreen", """{"screen":"podcast","id":"123"}""")
        assertEquals("not_allowed", errorOf(send(open).reply))

        bridge.onActivation()
        assertEquals(CampaignEffect.Navigate("podcast/123?entryPoint=campaign"), send(open).effect)

        now += CampaignRateLimits.ACTION_SPACING_MS
        assertEquals("not_allowed", errorOf(send(open).reply))

        bridge.onActivation()
        now += CampaignGestureGate.WINDOW_MS + 1
        assertEquals("not_allowed", errorOf(send(open).reply))

        // A tap left unused on one document never carries over to the next; a tap there still works.
        now += CampaignRateLimits.ACTION_SPACING_MS
        bridge.onActivation()
        bridge.onMainFrameNavigation()
        hello()
        assertEquals("not_allowed", errorOf(send(open).reply))
        bridge.onActivation()
        assertEquals(CampaignEffect.Navigate("podcast/123?entryPoint=campaign"), send(open).effect)
    }

    @Test
    fun `screens map to allowlisted routes and tabs close the page`() {
        hello()
        fun open(args: String): CampaignEffect? {
            now += CampaignRateLimits.ACTION_SPACING_MS
            bridge.onActivation()
            return send(call("openScreen", args)).effect
        }
        assertEquals(CampaignEffect.Navigate("podcast/42?entryPoint=campaign"), open("""{"screen":"podcast","id":"42"}"""))
        assertEquals(
            CampaignEffect.Navigate("episode/7?entryPoint=campaign&autoplay=false&podcastId=42"),
            open("""{"screen":"episode","id":"7","podcastId":"42"}"""),
        )
        assertEquals(CampaignEffect.Navigate("briefing"), open("""{"screen":"briefing"}"""))
        assertEquals(CampaignEffect.SwitchTab("explore?entryPoint=campaign"), open("""{"screen":"explore"}"""))
        assertEquals(CampaignEffect.SwitchTab("library"), open("""{"screen":"library"}"""))
        assertEquals(CampaignEffect.SwitchTab("learn"), open("""{"screen":"learn"}"""))
    }

    @Test
    fun `addresses, extra queries, bad ids and unknown screens are invalid`() {
        hello()
        listOf(
            """{"screen":"podcast","id":"https://evil.example"}""",
            """{"screen":"podcast","id":"42?x=1"}""",
            """{"screen":"podcast","id":"42&genre=x"}""",
            """{"screen":"podcast","id":"1234567890123"}""",
            """{"screen":"podcast"}""",
            """{"screen":"episode","id":"7","podcastId":"rss:abc"}""",
            """{"screen":"settings"}""",
            """{"screen":"boxlore://debug"}""",
        ).forEach { args ->
            bridge.onActivation()
            assertEquals(args, "invalid_args", errorOf(send(call("openScreen", args)).reply))
        }
    }

    @Test
    fun `play opens the episode page with autoplay so Back returns to the page`() {
        hello()
        bridge.onActivation()
        assertEquals(
            CampaignEffect.Navigate("episode/7?entryPoint=campaign&autoplay=true&podcastId=42"),
            send(call("playEpisode", """{"episodeId":"7","podcastId":"42"}""")).effect,
        )
    }

    @Test
    fun `share names only the page or a show, the app builds the boxlore link`() {
        hello()
        bridge.onActivation()
        assertEquals(CampaignEffect.Share(CampaignShare.Page), send(call("share", """{"kind":"page","url":"https://evil.example"}""")).effect)
        now += CampaignRateLimits.ACTION_SPACING_MS
        bridge.onActivation()
        assertEquals(CampaignEffect.Share(CampaignShare.Podcast("42")), send(call("share", """{"kind":"podcast","id":"42"}""")).effect)
        now += CampaignRateLimits.ACTION_SPACING_MS
        bridge.onActivation()
        assertEquals("invalid_args", errorOf(send(call("share", """{"kind":"url","url":"https://evil.example"}""")).reply))

        val intents = mutableListOf<Intent>()
        val host = CampaignRouteHost(testCampaign(), navigate = {}, close = {}, switchTab = {}, startActivity = { intents += it })
        host.perform(CampaignEffect.Share(CampaignShare.Page))
        host.perform(CampaignEffect.Share(CampaignShare.Podcast("42")))

        val shared = intents.map { it.getParcelableExtra(Intent.EXTRA_INTENT, Intent::class.java)?.getStringExtra(Intent.EXTRA_TEXT) }
        assertEquals(listOf("https://boxlore.in/c/ipl-2027/", "https://boxlore.in/share?type=podcast&id=42"), shared)
        assertEquals(
            listOf("page", "podcast"),
            analytics.filter { it.first == "share_content" }.map { (_, props) ->
                assertEquals("campaign", props["surface"])
                assertEquals("ipl-2027", props["campaign_id"])
                props["content_type"]
            },
        )
    }

    @Test
    fun `an ended or missing page can only close`() {
        hello(kind = "ended")
        bridge.onActivation()
        assertEquals("not_allowed", errorOf(send(call("openScreen", """{"screen":"podcast","id":"1"}""")).reply))
        assertEquals("not_allowed", errorOf(send(call("ready")).reply))
        assertEquals(CampaignEffect.Close, send(call("close")).effect)

        bridge.onMainFrameNavigation()
        // The shared missing page can't name the campaign; the path gate already matched it.
        assertEquals(CampaignEffect.Hello(CampaignPageKind.MISSING), send(call("hello", """{"kind":"missing"}""")).effect)
    }

    @Test
    fun `rate limits hold for messages and for actions`() {
        hello()
        assertEquals(CampaignEffect.Close, send(call("close")).effect)
        assertEquals("rate_limited", errorOf(send(call("close")).reply))
        repeat(CampaignRateLimits.MAX_MESSAGES - 3) { assertTrue(okOf(send(call("getEnvironment")).reply)) }
        assertEquals("rate_limited", errorOf(send(call("getEnvironment")).reply))
        // An envelope of another version spends from the same budget.
        assertEquals("rate_limited", errorOf(send("""{"v":2,"id":"x","type":"close"}""").reply))
        now += CampaignRateLimits.MESSAGE_WINDOW_MS
        assertTrue(okOf(send(call("getEnvironment")).reply))
    }

    @Test
    fun `the session turns ended, missing and a silent page into native states, logged once per open`() {
        val scope = TestScope(StandardTestDispatcher())
        val context = ApplicationProvider.getApplicationContext<Application>()
        fun session(events: RecordingCampaignEvents, pages: FakeCampaignPages) =
            CampaignPageSession(testCampaign(), pages, scope, events) { now }.apply {
                attach(context)
                start(online = true)
            }

        val endedEvents = RecordingCampaignEvents()
        val endedPages = FakeCampaignPages()
        val ended = session(endedEvents, endedPages)
        endedPages.created.single().hello(kind = "ended")
        assertEquals(CampaignPageStatus.ENDED, ended.state.value)
        assertEquals(listOf(CampaignPageSignal.ENDED), endedEvents.signals)
        assertEquals(listOf(CampaignFailure.ENDED), endedEvents.failures)

        val missingEvents = RecordingCampaignEvents()
        val missingPages = FakeCampaignPages()
        val missing = session(missingEvents, missingPages)
        missingPages.created.single().post("""{"v":1,"id":"h","type":"hello","args":{"kind":"missing"}}""")
        assertEquals(CampaignPageStatus.UNAVAILABLE, missing.state.value)
        assertEquals(listOf(CampaignPageSignal.MISSING), missingEvents.signals)

        val silentEvents = RecordingCampaignEvents()
        val silentPages = FakeCampaignPages()
        val silent = session(silentEvents, silentPages)
        silentPages.created.single().listener.onMainFrameFinished()
        scope.advanceTimeBy(CampaignPageSession.HANDSHAKE_TIMEOUT_MS - 1)
        scope.runCurrent()
        assertEquals(CampaignPageStatus.LOADING, silent.state.value)
        scope.advanceTimeBy(2)
        scope.runCurrent()
        assertEquals(CampaignPageStatus.ERROR, silent.state.value)
        silent.retry(context, online = true)
        silentPages.created.single().listener.onMainFrameFailed(CampaignFailure.HTTP_ERROR)
        assertEquals(listOf(CampaignFailure.NO_HANDSHAKE), silentEvents.failures)
    }

    @Test
    fun `an online load that stays silent times out, and a crashed renderer is rebuilt once on Try again`() {
        val scope = TestScope(StandardTestDispatcher())
        val context = ApplicationProvider.getApplicationContext<Application>()
        val events = RecordingCampaignEvents()
        val pages = FakeCampaignPages()
        val session = CampaignPageSession(testCampaign(), pages, scope, events) { now }
        session.attach(context)
        session.start(online = true)
        val first = pages.created.single()

        scope.advanceTimeBy(CampaignPageSession.LOAD_TIMEOUT_MS - 1)
        scope.runCurrent()
        assertEquals(CampaignPageStatus.LOADING, session.state.value)
        scope.advanceTimeBy(2)
        scope.runCurrent()
        assertEquals(CampaignPageStatus.ERROR, session.state.value)
        assertEquals(listOf(CampaignFailure.TIMEOUT), events.failures)

        session.retry(context, online = true)
        first.listener.onMainFrameFailed(CampaignFailure.RENDERER_GONE)
        assertTrue(first.destroyed)
        assertFalse(session.hasPage)
        assertEquals(0, session.pageGeneration.value)

        session.retry(context, online = true)
        val second = pages.created.last()
        assertEquals(2, pages.created.size)
        assertEquals(1, session.pageGeneration.value)
        assertEquals(2, first.loads.size)
        assertEquals(1, second.loads.size)
        assertTrue(session.attach(context) === second.view)
        second.handshake()
        assertEquals(CampaignPageStatus.READY, session.state.value)

        // Offline, a cached load that never answers still ends, in the offline state; one that shows stays shown.
        val cached = CampaignPageSession(testCampaign(), pages, scope, events) { now }
        cached.attach(context)
        cached.start(online = false)
        scope.advanceTimeBy(CampaignPageSession.LOAD_TIMEOUT_MS - 1)
        scope.runCurrent()
        assertEquals(CampaignPageStatus.LOADING, cached.state.value)
        scope.advanceTimeBy(2)
        scope.runCurrent()
        assertEquals(CampaignPageStatus.OFFLINE, cached.state.value)
        val shown = CampaignPageSession(testCampaign(), pages, scope, events) { now }
        shown.attach(context)
        shown.start(online = false)
        pages.created.last().handshake()
        scope.advanceTimeBy(CampaignPageSession.LOAD_TIMEOUT_MS + 1)
        scope.runCurrent()
        assertEquals(CampaignPageStatus.READY, shown.state.value)
    }

    @Test
    fun `a plain page never gets the bridge and shows once it has loaded and named itself, with the same failure states`() {
        val scope = TestScope(StandardTestDispatcher())
        val context = ApplicationProvider.getApplicationContext<Application>()
        val events = RecordingCampaignEvents()
        val pages = FakeCampaignPages()
        // Written without the trailing slash; the host redirects it to PLAIN_PAGE.
        val session = CampaignPageSession(testCampaign(pageUrl = PLAIN_PAGE.removeSuffix("/")), pages, scope, events) { now }
        session.attach(context)
        session.start(online = true)
        val page = pages.created.single()
        assertFalse(page.bridged)

        page.url = PLAIN_PAGE
        page.declaredUrl = PLAIN_PAGE
        page.pageColor = PAGE_COLOR
        page.listener.onMainFrameStarted()
        page.hello()
        page.ready()
        assertTrue(page.sent.isEmpty())
        assertEquals(CampaignPageStatus.LOADING, session.state.value)
        page.listener.onMainFrameFinished()
        assertEquals(CampaignPageStatus.READY, session.state.value)
        assertEquals(PAGE_COLOR, session.pageColor.value)
        page.scrollsUp = true
        assertTrue(session.canScrollUp)
        session.bindHost(RecordingCampaignHost())
        page.listener.onActivation()
        page.post(call("openScreen", """{"screen":"podcast","id":"9"}"""))
        assertTrue(page.sent.isEmpty())
        // The page changes its colour as it plays: read again while its route is resumed, the last one kept
        // while it names none, and left alone once the route is covered.
        page.pageColor = NIGHT
        scope.advanceTimeBy(CampaignPageSession.PAGE_COLOR_INTERVAL_MS + 1)
        assertEquals(NIGHT, session.pageColor.value)
        page.pageColor = null
        scope.advanceTimeBy(CampaignPageSession.PAGE_COLOR_INTERVAL_MS)
        assertEquals(NIGHT, session.pageColor.value)
        session.bindHost(null)
        page.pageColor = PAGE_COLOR
        scope.advanceTimeBy(CampaignPageSession.PAGE_COLOR_INTERVAL_MS * 3)
        assertEquals(NIGHT, session.pageColor.value)

        session.retry(context, online = false)
        // A new load forgets the last document's colour until it shows again.
        assertNull(session.pageColor.value)
        page.listener.onMainFrameFailed(CampaignFailure.OFFLINE)
        page.listener.onMainFrameFinished()
        assertEquals(CampaignPageStatus.OFFLINE, session.state.value)
        session.retry(context, online = true)
        scope.advanceTimeBy(CampaignPageSession.LOAD_TIMEOUT_MS + 1)
        scope.runCurrent()
        assertEquals(CampaignPageStatus.ERROR, session.state.value)
        assertEquals(listOf(CampaignFailure.OFFLINE), events.failures)
    }

    @Test
    fun `a plain page that ends up elsewhere or doesn't name itself never shows`() {
        val scope = TestScope(StandardTestDispatcher())
        val context = ApplicationProvider.getApplicationContext<Application>()
        val events = RecordingCampaignEvents()
        val pages = FakeCampaignPages()
        val session = CampaignPageSession(testCampaign(pageUrl = PLAIN_PAGE), pages, scope, events) { now }
        session.attach(context)
        session.start(online = true)
        val page = pages.created.single()

        // Finished somewhere else, even a page that names itself as the campaign's.
        page.url = "https://boxlore.in/c/ipl-2027/"
        page.declaredUrl = PLAIN_PAGE
        page.listener.onMainFrameFinished()
        assertEquals(CampaignPageStatus.LOADING, session.state.value)
        scope.advanceTimeBy(CampaignPageSession.HANDSHAKE_TIMEOUT_MS + 1)
        scope.runCurrent()
        assertEquals(CampaignPageStatus.ERROR, session.state.value)
        assertEquals(listOf(CampaignFailure.NO_HANDSHAKE), events.failures)

        // On its own address, but the document is the web player's answer to an unknown path.
        session.retry(context, online = true)
        page.declaredUrl = null
        page.listener.onMainFrameFinished()
        assertEquals(CampaignPageStatus.UNAVAILABLE, session.state.value)
        session.retry(context, online = true)
        page.declaredUrl = "https://boxlore.in/"
        page.listener.onMainFrameFinished()
        assertEquals(CampaignPageStatus.UNAVAILABLE, session.state.value)
        assertEquals(listOf(CampaignPageSignal.MISSING, CampaignPageSignal.MISSING), events.signals)
        assertEquals(listOf(CampaignFailure.NO_HANDSHAKE), events.failures)
    }

    @Test
    fun `page actions reach only a bound host`() {
        val scope = TestScope(StandardTestDispatcher())
        val pages = FakeCampaignPages()
        val session = CampaignPageSession(testCampaign(), pages, scope, RecordingCampaignEvents()) { now }
        session.attach(ApplicationProvider.getApplicationContext())
        session.start(online = true)
        val page = pages.created.single()
        assertTrue(page.bridged)
        page.handshake()
        page.listener.onActivation()
        page.post(call("openScreen", """{"screen":"podcast","id":"9"}"""))

        val host = RecordingCampaignHost()
        session.bindHost(host)
        page.listener.onActivation()
        page.post(call("openScreen", """{"screen":"podcast","id":"9"}""", id = "c2"))

        assertEquals(listOf<CampaignEffect>(CampaignEffect.Navigate("podcast/9?entryPoint=campaign")), host.effects)
    }

    private companion object {
        const val PAGE = "https://boxlore.in/c/ipl-2027/"
        const val PLAIN_PAGE = "https://boxlore.in/yearinreview/"
        const val PAGE_COLOR = 0xFFEEEAE1.toInt()
        const val NIGHT = 0xFF17151D.toInt()
    }
}
