package cx.aswin.boxlore.campaign

import android.app.Application
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.click
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.test.core.app.ApplicationProvider
import cx.aswin.boxlore.core.designsystem.layout.BoxloreFold
import cx.aswin.boxlore.core.designsystem.layout.BoxloreFoldOrientation
import cx.aswin.boxlore.core.designsystem.layout.BoxloreFoldState
import cx.aswin.boxlore.core.designsystem.layout.BoxloreLayoutBounds
import cx.aswin.boxlore.core.designsystem.layout.BoxloreWindowLayout
import cx.aswin.boxlore.core.designsystem.layout.LocalBoxloreWindowLayout
import cx.aswin.boxlore.core.designsystem.theme.BoxLoreTheme
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * The campaign page host keeps one page through every window change while it is open: across the
 * 600dp width and 480dp height gates, the 840dp split width, portrait and landscape, and tabletop
 * and flat, in both directions. The page is created once, never before its entry is resumed, and a
 * preloaded page attaches without another creation. Each change pushes a new environment; Try
 * again loads once, on a new page after a renderer crash; an offline open loads only the cache and
 * shows the offline state at once.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "w1300dp-h1300dp-mdpi", application = Application::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class CampaignPageHostAdaptiveTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private val pages = FakeCampaignPages()
    private val events = RecordingCampaignEvents()
    private val window = mutableStateOf(BoxloreWindowLayout(360f, 740f))
    private val lifecycle = object : LifecycleOwner {
        val registry = LifecycleRegistry.createUnsafe(this)
        override val lifecycle: Lifecycle get() = registry
    }
    private var closes = 0

    private val fold = BoxloreFold(BoxloreFoldState.HalfOpened, BoxloreFoldOrientation.Horizontal, BoxloreLayoutBounds(0f, 410f, 673f, 431f), true, true)

    /** Phone → either side of each gate → split → short → portrait tablet → tabletop → flat → phone. */
    private val transitions = listOf(
        BoxloreWindowLayout(599f, 900f),
        BoxloreWindowLayout(600f, 900f),
        BoxloreWindowLayout(839f, 600f),
        BoxloreWindowLayout(840f, 600f),
        BoxloreWindowLayout(1280f, 800f),
        BoxloreWindowLayout(1280f, 479f),
        BoxloreWindowLayout(1280f, 480f),
        BoxloreWindowLayout(800f, 1280f),
        BoxloreWindowLayout(673f, 841f, listOf(fold)),
        BoxloreWindowLayout(673f, 841f),
        BoxloreWindowLayout(360f, 740f),
    )

    @After
    fun tearDown() = scope.cancel()

    private fun session() = CampaignPageSession(testCampaign(), pages, scope, events)

    private fun render(session: CampaignPageSession, online: Boolean = true) {
        compose.setContent {
            BoxLoreTheme(darkTheme = false, dynamicColor = false) {
                val layout = window.value
                CompositionLocalProvider(LocalBoxloreWindowLayout provides layout, LocalLifecycleOwner provides lifecycle) {
                    Box(Modifier.requiredSize(layout.widthDp.dp, layout.heightDp.dp)) {
                        CampaignPageHost(session, RecordingCampaignHost(), miniPlayerVisible = false, isOnline = { online }, onClose = { closes++ })
                    }
                }
            }
        }
    }

    private fun resume() = compose.runOnIdle { lifecycle.registry.currentState = Lifecycle.State.RESUMED }

    private fun environments(page: FakeCampaignPage) =
        page.sent.map { Json.parseToJsonElement(it).jsonObject }.filter { it["event"]?.jsonPrimitive?.content == "environment" }.map { it["data"]!!.jsonObject }

    @Test
    fun `no page before the entry is resumed, then one page kept through every window change both ways`() {
        val session = session()
        lifecycle.registry.currentState = Lifecycle.State.STARTED
        render(session)
        compose.onNodeWithTag(CAMPAIGN_PLACEHOLDER_TAG).assertExists()
        assertTrue(pages.created.isEmpty())

        resume()
        compose.waitForIdle()
        val page = pages.created.single()
        compose.runOnIdle { page.handshake() }
        compose.waitForIdle()
        compose.onNodeWithTag(CAMPAIGN_PLACEHOLDER_TAG).assertDoesNotExist()
        // A bridged page offers its own way out: the app adds no bar over it.
        compose.onNodeWithTag(CAMPAIGN_CLOSE_TAG).assertDoesNotExist()

        (transitions + transitions.reversed()).forEach { layout ->
            window.value = layout
            compose.waitForIdle()
            assertSame(page, pages.created.single())
            assertTrue(page.view.isAttachedToWindow)
        }
        assertEquals(1, page.loads.size)
        assertTrue(page.imagesAllowed)
        assertEquals(CampaignPageStatus.READY, session.state.value)
    }

    @Test
    fun `each window change pushes the page a new environment with its window, posture and fold`() {
        val session = session()
        resume()
        render(session)
        compose.waitForIdle()
        val page = pages.created.single()
        compose.runOnIdle { page.handshake() }
        compose.waitForIdle()
        val before = environments(page).size

        window.value = BoxloreWindowLayout(673f, 841f, listOf(fold))
        compose.waitForIdle()
        val tabletop = environments(page).last()
        assertEquals("tabletop", tabletop["posture"]?.jsonPrimitive?.content)
        assertNotEquals("null", tabletop["fold"].toString())

        window.value = BoxloreWindowLayout(1280f, 800f)
        compose.waitForIdle()
        val split = environments(page).last()["window"]!!.jsonObject
        assertEquals("true", split["split"]?.jsonPrimitive?.content)
        assertTrue(environments(page).size >= before + 2)
        assertEquals(1, page.loads.size)
    }

    @Test
    fun `a preloaded page attaches at once, with no second creation, and shows its images`() {
        val session = session()
        val context = ApplicationProvider.getApplicationContext<Application>()
        session.attach(context, visible = false)
        session.start(online = true)
        val page = pages.created.single()
        assertFalse(page.imagesAllowed)
        page.handshake()

        lifecycle.registry.currentState = Lifecycle.State.STARTED
        render(session)
        compose.waitForIdle()

        assertTrue(page.view.isAttachedToWindow)
        assertSame(page, pages.created.single())
        assertEquals(1, page.loads.size)
        assertTrue(page.imagesAllowed)
        assertSame(compose.activity, page.rebinds.last())
    }

    @Test
    fun `an offline open loads only the cache, a miss shows the offline state at once, and Try again loads once more`() {
        val session = session()
        resume()
        render(session, online = false)
        compose.waitForIdle()
        val page = pages.created.single()
        assertEquals(listOf(true), page.loads.map { it.second })

        compose.runOnIdle { page.listener.onMainFrameFailed(CampaignFailure.OFFLINE) }
        compose.onNodeWithText("You’re offline").assertExists()
        compose.onNodeWithText("Try again").performClick()
        compose.waitForIdle()

        assertEquals(2, page.loads.size)
        assertEquals(listOf(CampaignFailure.OFFLINE), events.failures)
        compose.onNodeWithTag(CAMPAIGN_PLACEHOLDER_TAG).assertExists()
    }

    @Test
    fun `after the renderer crashes, Try again attaches one new page, loaded once, kept through a resize`() {
        val session = session()
        resume()
        render(session)
        compose.waitForIdle()
        val crashed = pages.created.single()
        compose.runOnIdle { crashed.listener.onMainFrameFailed(CampaignFailure.RENDERER_GONE) }
        compose.onNodeWithText("Try again").performClick()
        compose.waitForIdle()

        val rebuilt = pages.created.last()
        assertEquals(2, pages.created.size)
        assertTrue(crashed.destroyed)
        assertFalse(crashed.view.isAttachedToWindow)
        assertTrue(rebuilt.view.isAttachedToWindow)
        compose.runOnIdle { rebuilt.handshake() }
        window.value = BoxloreWindowLayout(840f, 600f)
        compose.waitForIdle()

        assertSame(rebuilt, pages.created.last())
        assertEquals(2, pages.created.size)
        assertTrue(rebuilt.view.isAttachedToWindow)
        assertEquals(1, rebuilt.loads.size)
        assertEquals(CampaignPageStatus.READY, session.state.value)
    }

    @Test
    fun `the error state's Close closes once and keeps the page until the route goes`() {
        val session = session()
        resume()
        render(session)
        compose.waitForIdle()
        compose.runOnIdle { pages.created.single().listener.onMainFrameFailed(CampaignFailure.HTTP_ERROR) }
        compose.onNodeWithText("Couldn’t open this page").assertExists()

        compose.onNodeWithText("Close").performClick()
        compose.waitForIdle()

        assertEquals(1, closes)
        assertFalse(pages.created.single().destroyed)
    }

    @Test
    fun `a recreated Activity gets the same page, moved to the new Activity`() {
        val session = session()
        resume()
        render(session)
        compose.waitForIdle()
        val page = pages.created.single()
        compose.runOnIdle { page.handshake() }
        val first = compose.activity

        compose.activityRule.scenario.recreate()
        render(session)
        compose.waitForIdle()

        assertSame(page, pages.created.single())
        assertTrue(page.view.isAttachedToWindow)
        assertNotEquals(first, page.rebinds.last())
        assertEquals(1, page.loads.size)
        assertEquals(CampaignPageStatus.READY, session.state.value)
    }

    @Test
    fun `the loading page underneath gets no touches through the placeholder, whose Close still works`() {
        val session = session()
        resume()
        render(session)
        compose.waitForIdle()
        val page = pages.created.single()
        var touches = 0
        compose.runOnIdle {
            page.view.setOnTouchListener { _, _ ->
                touches++
                true
            }
        }

        compose.onNodeWithTag(CAMPAIGN_PLACEHOLDER_TAG).performTouchInput { click(center) }
        compose.onNodeWithTag(CAMPAIGN_CLOSE_TAG).performClick()
        compose.waitForIdle()

        assertEquals(0, touches)
        assertEquals(1, closes)
    }

    @Test
    fun `a plain page keeps the app's Close after it shows, through window changes`() {
        val plain = CampaignPageSession(testCampaign(pageUrl = PLAIN_PAGE), pages, scope, events)
        resume()
        render(plain)
        compose.waitForIdle()
        val page = pages.created.single()
        compose.runOnIdle {
            page.url = PLAIN_PAGE
            page.declaredUrl = PLAIN_PAGE
            page.listener.onMainFrameFinished()
        }
        compose.waitForIdle()
        assertEquals(CampaignPageStatus.READY, plain.state.value)
        compose.onNodeWithTag(CAMPAIGN_PLACEHOLDER_TAG).assertDoesNotExist()
        transitions.forEach { layout ->
            window.value = layout
            compose.waitForIdle()
            compose.onNodeWithTag(CAMPAIGN_CLOSE_TAG).assertExists()
        }
        compose.onNodeWithTag(CAMPAIGN_CLOSE_TAG).performClick()
        assertEquals(1, closes)
    }

    private companion object {
        const val PLAIN_PAGE = "https://boxlore.in/yearinreview/"
    }
}
