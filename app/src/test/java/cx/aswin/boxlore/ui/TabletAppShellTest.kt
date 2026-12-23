package cx.aswin.boxlore.ui

import android.app.Application
import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Text
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import androidx.navigation.navDeepLink
import cx.aswin.boxlore.core.catalog.campaign.ActiveCampaign
import cx.aswin.boxlore.core.catalog.campaign.CampaignLogoTint
import cx.aswin.boxlore.core.catalog.campaign.CampaignPresentation
import cx.aswin.boxlore.core.catalog.campaign.CampaignSpecKey
import cx.aswin.boxlore.core.designsystem.layout.BoxloreLayoutBounds
import cx.aswin.boxlore.core.designsystem.layout.BoxloreWindowLayout
import cx.aswin.boxlore.core.designsystem.layout.LocalBoxloreBottomChromeReserved
import cx.aswin.boxlore.core.designsystem.layout.LocalBoxloreWindowLayout
import cx.aswin.boxlore.core.designsystem.theme.BoxLoreTheme
import cx.aswin.boxlore.core.prefs.UserPreferencesRepository.Announcement
import cx.aswin.boxlore.core.testing.BoxloreTestWindows
import cx.aswin.boxlore.core.testing.PhoneGoldenConfiguration
import cx.aswin.boxlore.core.testing.PhoneGoldenRule
import cx.aswin.boxlore.core.testing.SystemInsets
import cx.aswin.boxlore.core.testing.applyFakeSystemInsets
import cx.aswin.boxlore.core.testing.walkWindows
import cx.aswin.boxlore.feature.home.campaign.CampaignLogo
import cx.aswin.boxlore.feature.home.campaign.CampaignLogoArt
import cx.aswin.boxlore.feature.home.campaign.HomeCampaignCallbacks
import cx.aswin.boxlore.feature.home.campaign.HomeCampaignLogo
import cx.aswin.boxlore.feature.home.campaign.LocalHomeCovered
import cx.aswin.boxlore.feature.player.v2.RetainedPlayerPresentation
import cx.aswin.boxlore.navigation.LinkOrigin
import cx.aswin.boxlore.navigation.PageNavHost
import cx.aswin.boxlore.navigation.TabletContextRoot
import cx.aswin.boxlore.navigation.TabletDetailNavigation
import cx.aswin.boxlore.navigation.openAppLink
import cx.aswin.boxlore.navigation.page
import cx.aswin.boxlore.navigation.rememberTabletDetailNavigation
import cx.aswin.boxlore.navigation.tabletLinkTargets
import cx.aswin.boxlore.ui.announcement.InAppAnnouncementDialog
import cx.aswin.boxlore.ui.announcement.canOpenAnnouncementAction
import cx.aswin.boxlore.ui.announcement.openAnnouncementAction
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], application = Application::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Suppress("LargeClass") // One shell fixture walks every window change; splitting it would copy the fixture.
class TabletAppShellTest {
    @get:Rule val fixture = PhoneGoldenRule(PhoneGoldenConfiguration(1_600, 1_400, false))
    private val window = mutableStateOf(BoxloreWindowLayout(1_280f, 800f))
    private val playing = mutableStateOf(false)
    private val allowed = mutableStateOf(true)
    private val navigationVisible = mutableStateOf(true)
    private val overlayUp = mutableStateOf(false)
    private val railColors = mutableStateOf<(() -> androidx.compose.material3.ColorScheme)?>(null)
    private val campaignLogo = mutableStateOf<HomeCampaignLogo?>(null)
    private val logoEvents = mutableListOf<String>()
    private var homeCovered: Boolean? = null
    private var paneBounds: cx.aswin.boxlore.core.designsystem.layout.BoxloreLayoutBounds? = null
    private var homeEntry: androidx.navigation.NavBackStackEntry? = null
    private var primaryTopInset = -1f
    private var detailChromeReserved: Boolean? = null
    private var detailBottomPadding = -1f
    private lateinit var homeScroll: androidx.compose.foundation.ScrollState

    /** Each rail tap with what the shell reported: whether it only closed a detail covering the primary pane. */
    private val tabTaps = mutableListOf<Pair<String, Boolean>>()
    private lateinit var navigation: TabletDetailNavigation
    private lateinit var restoration: StateRestorationTester
    private var overlay: @Composable () -> Unit = {}

    /** Web links the shared router handed to the browser. */
    private val external = mutableListOf<Uri>()
    private val links by lazy { tabletLinkTargets({ navigation }, { external.add(it) }, {}) }

    @Test
    fun `empty context closes and show details open beside retained browsing state`() {
        render()
        val initial = fixture.compose.onNodeWithTag("primary_pane").fetchSemanticsNode().boundsInRoot
        assertEquals(1_200f, initial.width, 1f)
        fixture.compose.onNodeWithText("Count 0").performClick()
        fixture.compose.onNodeWithText("Open show").performClick()
        advance()
        assertEquals("home", navigation.primary.currentDestination?.route)
        fixture.compose.onNodeWithText("Show detail rss:show/test").assertExists()
        fixture.compose.onNodeWithText("Close details").assertDoesNotExist()
        val primary = fixture.compose.onNodeWithTag("primary_pane").fetchSemanticsNode().boundsInRoot
        val detail = fixture.compose.onNodeWithTag("detail_pane").fetchSemanticsNode().boundsInRoot
        assertTrue(detail.width in 360f..520f)
        assertTrue(primary.right + 15f <= detail.left)
        fixture.compose.onNodeWithText("Back").performClick()
        advance()
        fixture.compose.onNodeWithText("Count 1").assertExists()
        assertEquals(initial.width, fixture.compose.onNodeWithTag("primary_pane").fetchSemanticsNode().boundsInRoot.width, 1f)
    }

    @Test
    fun `details return to playback and native Back closes nested details first`() {
        playing.value = true
        render()
        fixture.compose.onNodeWithText("Pane playback").assertExists()
        fixture.compose.onNodeWithText("Open show").performClick()
        advance()
        fixture.compose.onNodeWithText("Docked playback").assertExists()
        fixture.compose.onNodeWithText("Open episode").performClick()
        advance()
        fixture.compose.onNodeWithText("Episode detail").assertExists()
        fixture.compose.runOnUiThread { fixture.compose.activity.onBackPressedDispatcher.onBackPressed() }
        advance()
        fixture.compose.onNodeWithText("Show detail rss:show/test").assertExists()
        fixture.compose.onNodeWithText("Back").performClick()
        advance()
        fixture.compose.onNodeWithText("Pane playback").assertExists()
        assertEquals("home", navigation.primary.currentDestination?.route)
    }

    @Test
    fun `detail and primary saved state survive portrait resize and restoration`() {
        playing.value = true
        render()
        fixture.compose.onNodeWithText("Count 0").performClick()
        fixture.compose.onNodeWithText("Open show").performClick()
        advance()
        fixture.compose.runOnIdle { window.value = BoxloreWindowLayout(840f, 1_280f) }
        advance()
        assertEquals(80f, fixture.compose.onNodeWithTag("detail_pane").fetchSemanticsNode().boundsInRoot.left, 1f)
        fixture.compose.onNodeWithText("Docked playback").assertExists()
        restoration.emulateSavedInstanceStateRestore()
        advance()
        fixture.compose.onNodeWithText("Show detail rss:show/test").assertExists()
        fixture.compose.onNodeWithText("Back").performClick()
        advance()
        fixture.compose.onNodeWithText("Count 1").assertExists()
    }

    @Test
    fun `hidden detail releases Back while retaining its own stack`() {
        render()
        fixture.compose.onNodeWithText("Open show").performClick()
        advance()
        fixture.compose.onNodeWithText("Show state 0").performClick()
        fixture.compose.runOnUiThread {
            navigation.primary.navigate("settings")
            allowed.value = false
        }
        advance()
        fixture.compose.onNodeWithText("Primary settings").assertExists()
        fixture.compose.runOnUiThread { fixture.compose.activity.onBackPressedDispatcher.onBackPressed() }
        advance()
        assertEquals("home", navigation.primary.currentDestination?.route)
        assertEquals("podcast/{id}", navigation.detail.currentDestination?.route)
        fixture.compose.runOnIdle { allowed.value = true }
        advance()
        fixture.compose.onNodeWithText("Show state 1").assertExists()
    }

    @Test
    fun `compact resize keeps playback above details and external links replace the visible target`() {
        playing.value = true
        render()
        fixture.compose.onNodeWithText("Open show").performClick()
        advance()
        fixture.compose.runOnIdle { window.value = BoxloreWindowLayout(480f, 960f) }
        advance()
        fixture.compose.onNodeWithText("Docked playback").assertExists()
        val details = fixture.compose.onNodeWithTag("detail_pane").fetchSemanticsNode().boundsInRoot
        assertTrue(details.bottom < 960f)
        val link = Uri.parse("boxlore://episode/notification")
        fixture.compose.runOnUiThread { navigation.handleDeepLink(Intent(Intent.ACTION_VIEW, link)) }
        advance()
        assertEquals(TabletContextRoot, navigation.detail.currentDestination?.route)
        assertEquals("notification", navigation.primary.currentBackStackEntry?.arguments?.getString("id"))
        // The linked screen opens over Home, and Back returns there after a resize across the tablet gates.
        assertEquals(listOf("home", "episode/{id}"), primaryRoutes())
        listOf(BoxloreWindowLayout(1_280f, 800f), BoxloreWindowLayout(480f, 960f)).forEach { size ->
            fixture.compose.runOnIdle { window.value = size }
            advance()
        }
        fixture.compose.runOnUiThread { fixture.compose.activity.onBackPressedDispatcher.onBackPressed() }
        advance()
        assertEquals(listOf("home"), primaryRoutes())
        // A cold start's launch Intent is opened by Navigation itself first; the router stacks no second copy.
        fixture.compose.runOnUiThread {
            navigation.primary.handleDeepLink(Intent(Intent.ACTION_VIEW, link).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK))
        }
        advance()
        fixture.compose.runOnUiThread { assertTrue(navigation.handleDeepLink(Intent(Intent.ACTION_VIEW, link))) }
        advance()
        assertEquals(listOf("home", "episode/{id}"), primaryRoutes())
        // Back to Home, which Navigation also gave the launch Intent, the same link opens its screen again.
        fixture.compose.runOnUiThread { fixture.compose.activity.onBackPressedDispatcher.onBackPressed() }
        advance()
        assertEquals(listOf("home"), primaryRoutes())
        fixture.compose.runOnUiThread { assertTrue(navigation.handleDeepLink(Intent(Intent.ACTION_VIEW, link))) }
        advance()
        assertEquals(listOf("home", "episode/{id}"), primaryRoutes())
        // A page inside Library opens on the Library tab on a split tablet too, and Back walks that tab
        // after a resize across the tablet gates.
        fixture.compose.runOnUiThread { fixture.compose.activity.onBackPressedDispatcher.onBackPressed() }
        fixture.compose.runOnIdle { window.value = BoxloreWindowLayout(1_280f, 800f) }
        advance()
        fixture.compose.runOnUiThread {
            assertTrue(navigation.handleDeepLink(Intent(Intent.ACTION_VIEW, Uri.parse("boxlore://library/subscriptions?tab=1"))))
        }
        advance()
        assertEquals(listOf("home", "library", "library/subscriptions?tab={tab}"), primaryRoutes())
        listOf(BoxloreWindowLayout(480f, 960f), BoxloreWindowLayout(1_280f, 800f)).forEach { size ->
            fixture.compose.runOnIdle { window.value = size }
            advance()
        }
        listOf(listOf("home", "library"), listOf("home")).forEach { expected ->
            fixture.compose.runOnUiThread { fixture.compose.activity.onBackPressedDispatcher.onBackPressed() }
            advance()
            assertEquals(expected, primaryRoutes())
        }
    }

    @Test
    fun `wide external links target context instead of the retained primary route`() {
        render()
        fixture.compose.onNodeWithText("Open show").performClick()
        advance()
        fixture.compose.runOnUiThread {
            navigation.immersive = true
            navigation.handleDeepLink(Intent(Intent.ACTION_VIEW, Uri.parse("boxlore://episode/notification")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        }
        advance()
        assertEquals("home", navigation.primary.currentDestination?.route)
        assertEquals("notification", navigation.detail.currentBackStackEntry?.arguments?.getString("id"))
        assertTrue(!navigation.immersive)
    }

    @Test
    fun `primary tabs reveal their pane when a retained detail covers it after resizing`() {
        render()
        fixture.compose.onNodeWithText("Open show").performClick()
        advance()
        fixture.compose.onNodeWithText("Explore").performClick()
        advance()
        assertEquals("explore", navigation.primary.currentDestination?.route)
        fixture.compose.onNodeWithText("Show detail rss:show/test").assertExists()
        // Beside browsing, the detail covers nothing: the rail reports no reveal.
        assertEquals(listOf("explore" to false), tabTaps)

        fixture.compose.runOnIdle { window.value = BoxloreWindowLayout(840f, 1_280f) }
        advance()
        val primary = fixture.compose.onNodeWithTag("primary_pane").fetchSemanticsNode().boundsInRoot
        assertEquals(primary, fixture.compose.onNodeWithTag("detail_pane").fetchSemanticsNode().boundsInRoot)
        fixture.compose.onNodeWithText("Library").performClick()
        advance()
        assertEquals("library", navigation.primary.currentDestination?.route)
        assertEquals(TabletContextRoot, navigation.detail.currentDestination?.route)
        fixture.compose.onNodeWithText("Show detail rss:show/test").assertDoesNotExist()
        fixture.compose.onNodeWithText("Primary library").assertIsDisplayed()
        // The covering detail closed, so that tap only revealed the pane; the next tap is a plain one.
        fixture.compose.onNodeWithText("Explore").performClick()
        advance()
        assertEquals(listOf("explore" to false, "library" to true, "explore" to false), tabTaps)

        // Compact windows use the app's bottom bar, which calls the same reveal before navigating.
        fixture.compose.runOnIdle { window.value = BoxloreWindowLayout(1_280f, 800f) }
        advance()
        fixture.compose.runOnUiThread { navigation.navigate(navigation.primary, "podcast/rss%3Ashow%2Ftest") }
        advance()
        fixture.compose.runOnIdle { window.value = BoxloreWindowLayout(480f, 960f) }
        advance()
        fixture.compose.onNodeWithText("Show detail rss:show/test").assertExists()
        fixture.compose.runOnUiThread {
            navigation.revealPrimary()
            navigation.primary.navigate("home")
        }
        advance()
        assertTrue(!navigation.hasDetail)
        fixture.compose.runOnIdle { window.value = BoxloreWindowLayout(1_280f, 800f) }
        advance()
        fixture.compose.onNodeWithText("Show detail rss:show/test").assertDoesNotExist()
        assertEquals(1_200f, fixture.compose.onNodeWithTag("primary_pane").fetchSemanticsNode().boundsInRoot.width, 1f)
    }

    @Test
    fun `warm detail links keep the context root so Back and close details clear the pane`() {
        render()
        val browsingWidth = fixture.compose.onNodeWithTag("primary_pane").fetchSemanticsNode().boundsInRoot.width
        val closers = listOf<() -> Unit>(
            { fixture.compose.activity.onBackPressedDispatcher.onBackPressed() },
            { navigation.closeDetails() },
        )
        closers.forEach { close ->
            fixture.compose.onNodeWithText("Open show").performClick()
            advance()
            fixture.compose.runOnUiThread { navigation.handleDeepLink(Intent(Intent.ACTION_VIEW, Uri.parse("boxlore://episode/notification"))) }
            advance()
            fixture.compose.onNodeWithText("Episode detail").assertExists()
            assertEquals(
                listOf(TabletContextRoot, "episode/{id}"),
                navigation.detail.currentBackStack.value.mapNotNull { it.destination.route },
            )
            fixture.compose.runOnUiThread { close() }
            advance()
            assertEquals(TabletContextRoot, navigation.detail.currentDestination?.route)
            assertTrue(!navigation.hasDetail)
            fixture.compose.onNodeWithText("Episode detail").assertDoesNotExist()
            assertEquals(browsingWidth, fixture.compose.onNodeWithTag("primary_pane").fetchSemanticsNode().boundsInRoot.width, 1f)
            assertEquals("home", navigation.primary.currentDestination?.route)
        }
    }

    @Test
    fun `onboarding without navigation occupies the lower tabletop region without a rail gutter`() {
        val fold = cx.aswin.boxlore.core.designsystem.layout.BoxloreFold(
            cx.aswin.boxlore.core.designsystem.layout.BoxloreFoldState.HalfOpened,
            cx.aswin.boxlore.core.designsystem.layout.BoxloreFoldOrientation.Horizontal,
            cx.aswin.boxlore.core.designsystem.layout.BoxloreLayoutBounds(0f, 410f, 673f, 431f),
            true,
            true,
        )
        window.value = BoxloreWindowLayout(673f, 841f, listOf(fold))
        navigationVisible.value = false
        allowed.value = false
        render()
        val bounds = fixture.compose.onNodeWithTag("primary_pane").fetchSemanticsNode().boundsInRoot
        assertEquals(431f, bounds.top, 1f)
        assertEquals(0f, bounds.left, 1f)
        assertEquals(673f, bounds.width, 1f)
        assertEquals(cx.aswin.boxlore.core.designsystem.layout.BoxloreLayoutBounds(0f, 431f, 673f, 841f), paneBounds)
        fixture.compose.onNodeWithText("Count 0").assertExists()
    }

    @Test
    fun `folding half open and back keeps browsing, its scroll and the player`() {
        playing.value = true
        window.value = BoxloreTestWindows.FOLD_FLAT
        render()
        fixture.compose.onNodeWithText("Count 0").performClick()
        fixture.compose.runOnIdle { kotlinx.coroutines.runBlocking { homeScroll.scrollTo(400) } }
        advance()
        val owner = requireNotNull(homeEntry)
        val expected = mapOf(
            BoxloreTestWindows.FOLD_BOOK to BoxloreLayoutBounds(477f, 0f, 932f, 650f),
            BoxloreTestWindows.FOLD_TABLETOP to BoxloreLayoutBounds(0f, 0f, 932f, 315f),
        )
        fixture.compose.walkWindows(
            window,
            BoxloreTestWindows.FOLD_BOOK,
            BoxloreTestWindows.FOLD_TABLETOP,
            BoxloreTestWindows.FOLD_FLAT,
            BoxloreTestWindows.FOLD_TABLETOP,
            BoxloreTestWindows.FOLD_BOOK,
            BoxloreTestWindows.FOLD_FLAT,
        ) { step ->
            advance()
            fixture.compose.onNodeWithText("Count 1").assertExists()
            assertEquals(400, homeScroll.value)
            assertTrue(owner === homeEntry)
            fixture.compose.onNodeWithText("Pane playback").assertExists()
            assertTrue(!navigation.playerDocked)
            expected[step]?.let { pane ->
                val player = fixture.compose.onNodeWithTag("tablet_player_pane").fetchSemanticsNode().boundsInRoot
                assertEquals(pane.left, player.left, 1f)
                assertEquals(pane.top, player.top, 1f)
                assertEquals(pane.right, player.right, 1f)
                assertEquals(pane.bottom, player.bottom, 1f)
            }
        }
        // Back still closes a detail opened on the fold.
        fixture.compose.runOnIdle { window.value = BoxloreTestWindows.FOLD_BOOK }
        advance()
        fixture.compose.onNodeWithText("Open show").performClick()
        advance()
        fixture.compose.onNodeWithText("Show detail rss:show/test").assertExists()
        fixture.compose.runOnUiThread { fixture.compose.activity.onBackPressedDispatcher.onBackPressed() }
        advance()
        assertTrue(!navigation.hasDetail)
        fixture.compose.onNodeWithText("Pane playback").assertExists()
    }

    @Test
    fun `tabletop panes pad from their own top edge, not the window's`() {
        playing.value = true
        window.value = BoxloreTestWindows.FOLD_FLAT
        render()
        fixture.compose.runOnUiThread { applyFakeSystemInsets(fixture.compose.activity, SystemInsets.TABLETOP_STATUS) }
        advance()
        fixture.compose.runOnIdle { kotlinx.coroutines.runBlocking { homeScroll.scrollTo(300) } }
        advance()
        val owner = requireNotNull(homeEntry)
        fixture.compose.walkWindows(window, BoxloreTestWindows.FOLD_FLAT, BoxloreTestWindows.FOLD_TABLETOP, BoxloreTestWindows.FOLD_FLAT) { step ->
            advance()
            val paneTop = if (step.tabletopFold != null) 336f else 0f
            val statusInset = if (step.tabletopFold != null) 0f else 24f
            val railItem = fixture.compose.onNodeWithText("Home").fetchSemanticsNode().boundsInRoot
            // The rail's own 4dp and 8dp paddings sit below the pane top and the inset.
            assertEquals(paneTop + statusInset + 12f, railItem.top, 1f)
            assertEquals(statusInset, primaryTopInset, 0.5f)
            assertEquals(paneTop + statusInset, fixture.compose.onNodeWithText("Status probe").fetchSemanticsNode().boundsInRoot.top, 1f)
            assertEquals(300, homeScroll.value)
            assertTrue(owner === homeEntry)
        }
    }

    @Test
    fun `a show open when folding to the cover reserves the bottom bar once`() {
        window.value = BoxloreTestWindows.FOLD_FLAT
        render()
        fixture.compose.onNodeWithText("Open show").performClick()
        advance()
        assertEquals(false, detailChromeReserved)
        fixture.compose.walkWindows(window, BoxloreTestWindows.COVER_475, BoxloreTestWindows.FOLD_FLAT, BoxloreTestWindows.COVER_475) { step ->
            advance()
            fixture.compose.onNodeWithText("Show detail rss:show/test").assertExists()
            val compact = !step.usesTabletLayout
            assertEquals(compact, detailChromeReserved)
            // On the cover the shell's footer already holds the bar and system navigation.
            if (compact) assertEquals(0f, detailBottomPadding, 0.5f)
        }
    }

    @Test
    fun `a show open on the cover keeps the keyboard space the bottom bar does not cover`() {
        window.value = BoxloreTestWindows.FOLD_FLAT
        render()
        fixture.compose.onNodeWithText("Open show").performClick()
        fixture.compose.runOnUiThread { applyFakeSystemInsets(fixture.compose.activity, SystemInsets(imeBottom = 300)) }
        advance()
        fixture.compose.walkWindows(window, BoxloreTestWindows.COVER_475, BoxloreTestWindows.FOLD_FLAT, BoxloreTestWindows.COVER_475) { step ->
            advance()
            val pane = fixture.compose.onNodeWithTag("detail_pane").fetchSemanticsNode().boundsInRoot
            val probe = fixture.compose.onNodeWithTag("ime_probe").fetchSemanticsNode().boundsInRoot
            val footer = step.heightDp - pane.bottom
            if (!step.usesTabletLayout) assertTrue("$step $pane", footer > 0f)
            // The pane only clears the part of the keyboard that reaches above the shell's footer.
            assertEquals("$step", (300f - footer).coerceAtLeast(0f), pane.bottom - probe.bottom, 1f)
        }
    }

    @Test
    fun `starting and stopping playback on a Pixel Fold keeps Home and shows the mini player`() {
        window.value = BoxloreTestWindows.PIXEL_FOLD
        render()
        fixture.compose.runOnIdle { kotlinx.coroutines.runBlocking { homeScroll.scrollTo(200) } }
        advance()
        val owner = requireNotNull(homeEntry)
        val browsing = fixture.compose.onNodeWithTag("primary_pane").fetchSemanticsNode().boundsInRoot
        listOf(true, false, true).forEach { episode ->
            fixture.compose.runOnIdle { playing.value = episode }
            advance()
            assertEquals(200, homeScroll.value)
            assertTrue(owner === homeEntry)
            assertEquals(browsing, fixture.compose.onNodeWithTag("primary_pane").fetchSemanticsNode().boundsInRoot)
            if (episode) fixture.compose.onNodeWithText("Docked playback").assertExists()
            fixture.compose.onNodeWithText("Pane playback").assertDoesNotExist()
        }
    }

    /**
     * Home is covered while a detail takes its pane (no context pane beside it) or an in-window
     * overlay is up, so a campaign logo arriving then is neither counted as shown nor hinted until
     * Home is uncovered again, across the live resize between split and covering layouts.
     */
    @Test
    fun `a detail covering Home or an overlay holds back the campaign logo until Home is uncovered`() {
        render()
        fixture.compose.onNodeWithText("Open show").performClick()
        advance()
        assertEquals("a detail beside Home covers nothing", false, homeCovered)

        fixture.compose.runOnIdle { window.value = BoxloreWindowLayout(840f, 1_280f) }
        advance()
        assertEquals("the detail takes Home's pane", true, homeCovered)
        fixture.compose.runOnIdle { campaignLogo.value = shellCampaignLogo() }
        advance()
        advance()
        assertEquals(emptyList<String>(), logoEvents)
        fixture.compose.onNodeWithText(SHELL_TAP_HINT).assertDoesNotExist()

        fixture.compose.runOnIdle { window.value = BoxloreWindowLayout(1_280f, 800f) }
        advance()
        assertEquals(false, homeCovered)
        assertEquals(listOf("shown", "hint"), logoEvents)

        fixture.compose.runOnIdle { overlayUp.value = true }
        advance()
        assertEquals("a feature announcement covers Home", true, homeCovered)
    }

    private fun shellCampaignLogo(): HomeCampaignLogo {
        val logo = ActiveCampaign.Logo(
            still = java.io.File("still.webp"),
            lottie = null,
            darkStill = null,
            darkLottie = null,
            tint = CampaignLogoTint.THEME,
            aspectRatio = 7.58,
            loops = 1,
            label = "boxlore, cricket season",
            tapHint = SHELL_TAP_HINT,
        )
        val campaign = ActiveCampaign(
            key = CampaignSpecKey("ipl-2027", 1, "1".repeat(64)),
            logo = logo,
            hero = null,
            pageUrl = "https://boxlore.in/c/ipl-2027/",
            presentation = CampaignPresentation.FULLSCREEN,
            pageTitle = "Cricket picks",
        )
        return HomeCampaignLogo(campaign, logo, CampaignLogoArt(ImageBitmap(160, 20), null, null, null))
    }

    @Test
    fun `message links close a show only where it would hide the linked screen`() {
        render()
        // Each window, and whether a show stays beside a linked Settings page there.
        val windows = listOf(
            BoxloreWindowLayout(840f, 700f) to true,
            BoxloreWindowLayout(839f, 700f) to false,
            BoxloreWindowLayout(840f, 700f) to true,
            BoxloreTestWindows.W600_H900 to false,
            BoxloreTestWindows.W599_H900 to false,
            BoxloreTestWindows.TABLET to true,
        )
        windows.forEach { (size, split) ->
            listOf("settings?page=privacy", "boxlore://settings?page=privacy", "https://example.org/news").forEach { link ->
                openShowAt(size)
                var opened = false
                fixture.compose.runOnUiThread {
                    // The full player is open, full screen on a tablet or as the phone's sheet.
                    navigation.immersive = !link.startsWith("https")
                    requireNotNull(navigation.playerPresentation).expanded = !link.startsWith("https")
                    opened = openAppLink(link, LinkOrigin.Trusted, links)
                }
                advance()
                assertTrue("$link at $size", opened)
                if (link.startsWith("https")) {
                    // The browser opens the page; neither pane changes.
                    assertTrue("$link at $size", navigation.hasDetail)
                    assertEquals(Uri.parse(link), external.last())
                } else {
                    assertEquals("$link at $size", split, navigation.hasDetail)
                    assertEquals("privacy", navigation.primary.currentBackStackEntry?.arguments?.getString("page"))
                    // The linked page opens in front of the full player, which a narrower window docks closed.
                    assertTrue(!navigation.immersive && navigation.playerPresentation?.expanded == false)
                }
            }
        }
        assertEquals(windows.size, external.size)
        // A show hidden for now (a page without the player is up) closes where it would cover the
        // linked screen once it shows again, and stays where it would come back beside it.
        listOf(BoxloreTestWindows.W600_H900 to false, BoxloreTestWindows.TABLET to true).forEach { (size, split) ->
            openShowAt(size)
            fixture.compose.runOnIdle { allowed.value = false }
            advance()
            assertTrue("hidden at $size", navigation.hasDetail && !navigation.detailCoversPrimary)
            fixture.compose.runOnUiThread { assertTrue(openAppLink("settings?page=privacy", LinkOrigin.Trusted, links)) }
            advance()
            fixture.compose.runOnIdle { allowed.value = true }
            advance()
            assertEquals("shown again at $size", split, navigation.hasDetail)
            assertEquals("privacy", navigation.primary.currentBackStackEntry?.arguments?.getString("page"))
        }
        // A reply notification's Feedback replaces the show even beside it.
        listOf("feedback", "boxlore://feedback").forEach { link ->
            openShowAt(BoxloreTestWindows.TABLET)
            fixture.compose.runOnUiThread { assertTrue(openAppLink(link, LinkOrigin.Trusted, links)) }
            advance()
            assertEquals("feedback", navigation.primary.currentDestination?.route)
            assertTrue(link, !navigation.hasDetail)
        }
    }

    @Test
    fun `a card's button opens through the shared router once per tap across window changes`() {
        val events = mutableListOf<Pair<String, Map<String, Any>>>()
        val restoreAnalytics = cx.aswin.boxlore.core.analytics.AnalyticsHelper.installRecordingSink(events)
        val news = Announcement("News", "Body", null, null, null, false, 1, "ANNOUNCEMENT")
        val card = mutableStateOf<Announcement?>(news.copy(releaseAlert = true))
        overlay = {
            card.value?.let { value ->
                InAppAnnouncementDialog(
                    value,
                    onDismiss = { card.value = null },
                    onAction = { route -> if (openAnnouncementAction(value, route, links)) card.value = null },
                    canOpen = { canOpenAnnouncementAction(it, links) },
                )
            }
        }
        try {
            render()
            openShowAt(BoxloreTestWindows.TABLET)
            val github = fixture.compose.activity.getString(cx.aswin.boxlore.R.string.announcement_github)
            // Compact to tablet and back across the 600dp width, 480dp height and 840dp split gates.
            val windows = listOf(
                BoxloreTestWindows.W599_H900,
                BoxloreTestWindows.W600_H900,
                BoxloreTestWindows.W599_H900,
                BoxloreTestWindows.W900_H479,
                BoxloreTestWindows.W900_H480,
                BoxloreTestWindows.W900_H479,
                BoxloreWindowLayout(839f, 600f),
                BoxloreWindowLayout(840f, 600f),
                BoxloreWindowLayout(839f, 600f),
                BoxloreTestWindows.TABLET,
                // A foldable flat, then half open as a book and as a tabletop, and flat again.
                BoxloreTestWindows.FOLD_FLAT,
                BoxloreTestWindows.FOLD_BOOK,
                BoxloreTestWindows.FOLD_TABLETOP,
                BoxloreTestWindows.FOLD_FLAT,
            )
            windows.forEachIndexed { index, size ->
                fixture.compose.runOnIdle { window.value = size }
                advance()
                fixture.compose.onNodeWithText(github).performClick()
                advance()
                // A release card stays up after its GitHub page opens, and the show stays open.
                assertEquals("after $size", index + 1, external.size)
                assertTrue("after $size", card.value != null && navigation.hasDetail)
            }
            // Half open as a book, a Settings button opens its page and the card goes; the show stays
            // only where it sits beside the page.
            fixture.compose.runOnIdle { window.value = BoxloreTestWindows.FOLD_BOOK }
            advance()
            val beside = !navigation.detailCoversPrimaryWhenShown
            showCard(card, news.copy(route = "settings?page=privacy", showActionInApp = true, actionLabel = "Open Settings", timestamp = 3))
            fixture.compose.onNodeWithText("Open Settings").performClick()
            advance()
            assertEquals("privacy", navigation.primary.currentBackStackEntry?.arguments?.getString("page"))
            assertTrue(card.value == null)
            assertEquals(beside, navigation.hasDetail)
            // Half open as a tabletop with a show open, Feedback replaces the show.
            openShowAt(BoxloreTestWindows.FOLD_TABLETOP)
            showCard(card, news.copy(route = "feedback", showActionInApp = true, actionLabel = "Open Feedback", timestamp = 2))
            fixture.compose.onNodeWithText("Open Feedback").performClick()
            advance()
            assertEquals("feedback", navigation.primary.currentDestination?.route)
            assertTrue(card.value == null && !navigation.hasDetail)
        } finally {
            restoreAnalytics()
        }
    }

    @Test
    fun `the rail wears the page's own colours and gives them back`() {
        render()
        fun rail() = fixture.compose.onRoot().captureToImage().toPixelMap()[2, 400]
        val app = rail()
        val lore = Color(0xFFAFC6FF)
        fixture.compose.runOnIdle { railColors.value = { lightColorScheme(surface = lore) } }
        advance()
        assertEquals(lore, rail())
        // A show over the page covers the colours the rail matches, too.
        openShowAt(BoxloreWindowLayout(700f, 800f))
        assertTrue(navigation.detailCoversPrimary)
        assertEquals(app, rail())
        fixture.compose.runOnIdle { window.value = BoxloreWindowLayout(1_280f, 800f) }
        advance()
        assertEquals(lore, rail())
        fixture.compose.runOnIdle { railColors.value = null }
        advance()
        assertEquals(app, rail())
    }

    /** Leaves the test show open in [size], opening it beside browsing first when it is closed. */
    private fun openShowAt(size: BoxloreWindowLayout) {
        if (!navigation.hasDetail) {
            fixture.compose.runOnIdle { window.value = BoxloreTestWindows.TABLET }
            advance()
            fixture.compose.runOnUiThread { navigation.navigate(navigation.primary, "podcast/rss%3Ashow%2Ftest") }
            advance()
        }
        fixture.compose.runOnIdle { window.value = size }
        advance()
        assertTrue("$size", navigation.hasDetail)
    }

    private fun render() {
        fixture.prepare()
        restoration = StateRestorationTester(fixture.compose)
        restoration.setContent {
            val primary = rememberNavController()
            navigation = rememberTabletDetailNavigation(primary)
            CompositionLocalProvider(LocalBoxloreWindowLayout provides window.value) {
                BoxLoreTheme(dynamicColor = false) {
                    Box(Modifier.width(window.value.widthDp.dp).height(window.value.heightDp.dp)) {
                        RetainedPlayerPresentation(window.value.usesTabletLayout) {
                        TabletAppShell(
                            navigation,
                            navigationVisible.value,
                            allowed.value,
                            playing.value,
                            "home",
                            { tab, revealedPrimary ->
                                tabTaps += tab to revealedPrimary
                                navigation.primary.navigate(tab)
                            },
                            TabletShellContent(
                            primary = {
                                paneBounds = cx.aswin.boxlore.core.designsystem.layout.LocalBoxlorePaneBounds.current
                                primaryTopInset = cx.aswin.boxlore.core.designsystem.layout.boxlorePaneTopInset().value
                                Box(Modifier.windowInsetsPadding(WindowInsets.statusBars)) { Text("Status probe") }
                                PageNavHost(primary, "home") {
                                    page("home") { entry ->
                                        var count by rememberSaveable { mutableIntStateOf(0) }
                                        homeEntry = entry
                                        homeCovered = LocalHomeCovered.current
                                        val scroll = androidx.compose.foundation.rememberScrollState()
                                        homeScroll = scroll
                                        androidx.compose.foundation.layout.Column {
                                            Button(onClick = { count++ }) { Text("Count $count") }
                                            Button(onClick = { navigation.navigate(primary, "podcast/rss%3Ashow%2Ftest") }) { Text("Open show") }
                                            campaignLogo.value?.let { logo ->
                                                CampaignLogo(
                                                    logo,
                                                    androidx.compose.ui.graphics.Color.Black,
                                                    overArtwork = false,
                                                    HomeCampaignCallbacks(onLogoShown = { logoEvents += "shown" }, onHintReady = { logoEvents += "hint" }),
                                                )
                                            }
                                            androidx.compose.foundation.layout.Column(Modifier.height(120.dp).verticalScroll(scroll)) {
                                                repeat(30) { Text("Row $it", Modifier.height(40.dp)) }
                                            }
                                        }
                                    }
                                    page("settings?page={page}", arguments = listOf(navArgument("page") { defaultValue = "hub" })) { Text("Primary settings") }
                                    page("feedback") { Text("Primary feedback") }
                                    page("explore") { Text("Primary explore") }
                                    page("library") { Text("Primary library") }
                                    page(
                                        "library/subscriptions?tab={tab}",
                                        deepLinks = listOf(navDeepLink { uriPattern = "boxlore://library/subscriptions?tab={tab}" }),
                                    ) { Text("Primary subscriptions") }
                                    page("episode/{id}", deepLinks = listOf(navDeepLink { uriPattern = "boxlore://episode/{id}" })) { Text("Primary episode") }
                                }
                            },
                            details = {
                                PageNavHost(navigation.detail, TabletContextRoot) {
                                    page(TabletContextRoot) {}
                                    page("podcast/{id}") { entry ->
                                        var count by rememberSaveable { mutableIntStateOf(0) }
                                        detailChromeReserved = LocalBoxloreBottomChromeReserved.current
                                        detailBottomPadding = cx.aswin.boxlore.core.designsystem.component.appBottomChromeContentPadding(false, 48.dp).value
                                        Box(Modifier.fillMaxSize()) {
                                            androidx.compose.foundation.layout.Column {
                                                Button(onClick = { navigation.detail.popBackStack() }) { Text("Back") }
                                                Text("Show detail ${entry.arguments?.getString("id")}")
                                                Button(onClick = { count++ }) { Text("Show state $count") }
                                                Button(onClick = { navigation.navigate(navigation.detail, "episode/one") }) { Text("Open episode") }
                                            }
                                            // What a search field's keyboard clearance pads by in this pane.
                                            Box(Modifier.fillMaxSize().imePadding().testTag("ime_probe"))
                                        }
                                    }
                                    page("episode/{id}", deepLinks = listOf(navDeepLink { uriPattern = "boxlore://episode/{id}" })) { Text("Episode detail") }
                                }
                            },
                            player = { context -> Text(if (context) "Pane playback" else "Docked playback") },
                            ),
                            overlayOverPrimary = overlayUp.value,
                            railColors = railColors.value,
                        )
                        }
                        overlay()
                    }
                }
            }
        }
        advance()
    }

    /**
     * Shows [message] as the [card]. Its window composes while the looper idles, after the frames that
     * showed it, and fits its buttons to its panel on the frames after that, so it settles before a tap.
     */
    private fun showCard(card: MutableState<Announcement?>, message: Announcement) {
        fixture.compose.runOnIdle { card.value = message }
        advance()
        advance()
    }

    private fun primaryRoutes() = navigation.primary.currentBackStack.value.mapNotNull { it.destination.route }

    private fun advance() {
        Snapshot.sendApplyNotifications()
        fixture.compose.mainClock.advanceTimeByFrame()
        fixture.compose.mainClock.advanceTimeBy(1_600)
        fixture.compose.waitForIdle()
    }
}

private const val SHELL_TAP_HINT = "See cricket picks"
