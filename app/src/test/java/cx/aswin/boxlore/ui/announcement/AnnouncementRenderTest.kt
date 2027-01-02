package cx.aswin.boxlore.ui.announcement

import android.app.Application
import android.graphics.drawable.ColorDrawable
import androidx.activity.ComponentActivity
import androidx.activity.ComponentDialog
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.SemanticsNodeInteractionsProvider
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotDisplayed
import androidx.compose.ui.test.click
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.height
import androidx.compose.ui.unit.width
import coil.Coil
import coil.ImageLoader
import coil.decode.DataSource
import coil.intercept.Interceptor
import coil.request.ErrorResult
import coil.request.ImageResult
import coil.request.SuccessResult
import cx.aswin.boxlore.core.analytics.AnalyticsHelper
import cx.aswin.boxlore.core.designsystem.echo.LocalEchoMotion
import cx.aswin.boxlore.core.designsystem.layout.LocalBoxloreWindowLayout
import cx.aswin.boxlore.core.designsystem.theme.BoxLoreTheme
import cx.aswin.boxlore.core.prefs.AnnouncementPoll
import cx.aswin.boxlore.core.prefs.UserPreferencesRepository.Announcement
import cx.aswin.boxlore.core.testing.BoxloreTestWindows
import cx.aswin.boxlore.core.testing.walkWindows
import cx.aswin.boxlore.navigation.AppLinkTargets
import cx.aswin.boxlore.navigation.LinkOrigin
import cx.aswin.boxlore.navigation.LinkedScreen
import cx.aswin.boxlore.navigation.canOpenAppLink
import cx.aswin.boxlore.updates.releaseNotesBlocks
import java.io.IOException
import kotlinx.coroutines.Dispatchers
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowDialog

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "w1300dp-h1300dp-mdpi", application = Application::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class AnnouncementRenderTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()
    private val window = mutableStateOf(BoxloreTestWindows.TABLET)
    private val events = mutableListOf<Pair<String, Map<String, Any>>>()
    private var dismissed = 0
    private val routes = mutableListOf<String>()
    private val linksReady = mutableStateOf(true)

    /** The links [render]'s router opens once [linksReady]: Feedback and the tip's guide. */
    private val openableRoutes = setOf("feedback", "https://example.org/guide")

    private fun alert() = Announcement("News", "Exact **copy**", null, null, null, false, 1, "ANNOUNCEMENT")

    private fun longAlert() = alert().copy(
        title = "Neu in boxlore: Wiedergabelisten, Schlaf-Timer und eine überarbeitete Bibliothek",
        body = (1..60).joinToString("\n\n") { "Absatz $it: Die Bibliothek merkt sich jetzt deinen Platz auf jedem Gerät." },
    )

    private fun tip() = alert().copy(
        title = "Use boxlore in your car",
        body = "Android Auto hides apps installed from GitHub until you allow them.\n- Open Android Auto in Settings\n- Tap **Version** 10 times",
        category = "TIP",
        route = "https://example.org/guide",
        actionLabel = "Open the full guide",
        showActionInApp = true,
    )

    private var restoreAnalytics: () -> Unit = {}

    @Before fun recordAnalytics() {
        restoreAnalytics = AnalyticsHelper.installRecordingSink(events)
    }

    @After fun restoreAnalytics() = restoreAnalytics.invoke()

    private var originalImageLoader: ImageLoader? = null

    @After fun restoreImageLoader() {
        originalImageLoader?.let(Coil::setImageLoader)
    }

    /** Answers every picture at once, without the network: a solid colour, or a load error. */
    private fun installImageLoader(fail: Boolean) {
        val context = RuntimeEnvironment.getApplication()
        if (originalImageLoader == null) originalImageLoader = Coil.imageLoader(context)
        val loader = ImageLoader.Builder(context).interceptorDispatcher(Dispatchers.Unconfined).components {
            add(
                object : Interceptor {
                    override suspend fun intercept(chain: Interceptor.Chain): ImageResult = if (fail.also { imageRequests++ }) {
                        ErrorResult(null, chain.request, IOException("offline"))
                    } else {
                        SuccessResult(ColorDrawable(android.graphics.Color.RED), chain.request, DataSource.MEMORY)
                    }
                },
            )
        }.build()
        Coil.setImageLoader(loader)
    }

    private var imageRequests = 0
    private val shown = mutableStateOf<Announcement?>(null)
    private var composed = false

    /** True for a caller that takes a moment to take a closed message away, as the stored queue does. */
    private var callerKeeps = false

    /** Shows [announcement] the way the app root does: dismissing it takes it away. */
    private fun render(announcement: Announcement) {
        if (!composed) {
            composed = true
            compose.setContent {
                BoxLoreTheme(darkTheme = false, dynamicColor = false) {
                    CompositionLocalProvider(LocalBoxloreWindowLayout provides window.value, LocalEchoMotion provides false) {
                        shown.value?.let { value ->
                            InAppAnnouncementDialog(
                                value,
                                onDismiss = {
                                    dismissed++
                                    if (!callerKeeps) shown.value = null
                                },
                                onAction = { routes += it },
                                canOpen = { linksReady.value && it in openableRoutes },
                                linksReady = linksReady.value,
                            )
                        }
                    }
                }
            }
        }
        compose.runOnIdle { shown.value = null }
        compose.waitForIdle()
        compose.runOnIdle { shown.value = announcement }
        compose.waitForIdle()
    }

    private fun dismissEvents() = events.count { (name, props) -> name == "feature_announcement_action" && "dismissed" in props.values }

    /** Each dismissal's `closed_by`, in order: whether the listener ended the message or put it aside. */
    private fun closedBy() = events.filter { (name, props) -> name == "feature_announcement_action" && props["action"] == "dismissed" }.map { it.second["closed_by"] }

    private fun centred() = compose.onAllNodesWithTag("expanded_sheet_panel").fetchSemanticsNodes().isNotEmpty()

    /** A tap on the dimmed window outside the message, which never closes it. */
    private fun tapOutside() {
        compose.onNode(isDialog()).performTouchInput { click(Offset(16f, 16f)) }
        compose.waitForIdle()
    }

    /**
     * The close icon shows whatever the scroll, on the header's top end corner while the header is
     * in view ([scrolled] false), and closes the message once.
     */
    private fun closeWithIcon(scrolled: Boolean = false) {
        val close = compose.onNodeWithTag(ANNOUNCEMENT_CLOSE_TAG).assertIsDisplayed().getUnclippedBoundsInRoot()
        if (!scrolled) {
            val header = compose.onNodeWithTag(ANNOUNCEMENT_HEADER_TAG).getUnclippedBoundsInRoot()
            assertTrue("Close icon on the header's top end", close.left > (header.left + header.right) / 2 && close.top >= header.top && close.bottom <= header.bottom)
        }
        val before = dismissed
        val eventsBefore = dismissEvents()
        compose.onNodeWithTag(ANNOUNCEMENT_CLOSE_TAG).performClick()
        compose.waitForIdle()
        assertEquals(before + 1, dismissed)
        assertEquals(eventsBefore + 1, dismissEvents())
        compose.onNodeWithTag(ANNOUNCEMENT_PANEL_TAG).assertDoesNotExist()
    }

    @Test fun `on a tablet the sheet is one bounded centred panel that a tap outside leaves open, and its close icon closes once`() {
        render(alert())
        val host = compose.onNodeWithTag("expanded_sheet_panel").getUnclippedBoundsInRoot()
        val card = compose.onNodeWithTag(ANNOUNCEMENT_PANEL_TAG).getUnclippedBoundsInRoot()
        assertTrue("Panel width ${host.width}", host.width <= ANNOUNCEMENT_SHEET_MAX_WIDTH)
        assertTrue("The content sits inside the panel", card.left >= host.left && card.right <= host.right && card.top >= host.top)

        tapOutside()
        assertEquals(0, dismissed)
        assertEquals(0, dismissEvents())
        compose.onNodeWithTag(ANNOUNCEMENT_PANEL_TAG).assertExists()
        closeWithIcon()
    }

    @Test fun `on a phone it is a bottom sheet that closes with its button, its close icon or Back, never a tap outside`() {
        window.value = BoxloreTestWindows.PHONE
        render(alert())
        assertFalse(centred())
        compose.onNodeWithTag(ANNOUNCEMENT_PANEL_TAG).assertExists()
        compose.onNodeWithTag(ANNOUNCEMENT_HEADER_TAG).assertExists()
        // The default category reads in sentence case.
        compose.onNodeWithText("Announcement").assertIsDisplayed()
        tapOutside()
        assertEquals(0, dismissed)
        compose.onNodeWithTag(ANNOUNCEMENT_PANEL_TAG).assertExists()
        compose.onNodeWithText("Got it").performClick()
        compose.waitForIdle()
        assertEquals(1, dismissed)
        assertEquals(1, dismissEvents())

        // The close icon hides it at once and counts once, even before the caller takes it away.
        callerKeeps = true
        render(alert())
        closeWithIcon()
        callerKeeps = false
        assertEquals("Got it and the close icon end it", listOf(CLOSED_BY_ENDED, CLOSED_BY_ENDED), closedBy())

        dismissed = 0
        events.clear()
        render(alert())
        compose.runOnUiThread { (ShadowDialog.getLatestDialog() as ComponentDialog).onBackPressedDispatcher.onBackPressed() }
        compose.waitForIdle()
        assertEquals(1, dismissed)
        assertEquals(1, dismissEvents())
        assertEquals("Back puts it aside", listOf(CLOSED_BY_SET_ASIDE), closedBy())
    }

    @Test
    fun `crossing the tablet, 840dp and fold gates with the body scrolled keeps the scroll and the sheet open`() {
        window.value = BoxloreTestWindows.W599_H900
        render(longAlert())
        compose.onNodeWithText("Absatz 40:", substring = true).performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("Absatz 1:", substring = true).assertIsNotDisplayed()
        // The 600dp width gate both ways keeps the phone sheet; the 480dp height gate at an expanded
        // width, 840dp, a book fold, a tabletop fold and a tablet turning move it into the centred panel and back.
        val steps = listOf(
            BoxloreTestWindows.W600_H900 to false,
            BoxloreTestWindows.W599_H900 to false,
            BoxloreTestWindows.W900_H480 to true,
            BoxloreTestWindows.W900_H479 to false,
            BoxloreTestWindows.W900_H480 to true,
            BoxloreTestWindows.W839 to false,
            BoxloreTestWindows.W841 to true,
            BoxloreTestWindows.W839 to false,
            BoxloreTestWindows.FOLD_BOOK to true,
            BoxloreTestWindows.FOLD_TABLETOP to true,
            BoxloreTestWindows.W839 to false,
            BoxloreTestWindows.TABLET_PORTRAIT to false,
            BoxloreTestWindows.TABLET to true,
            BoxloreTestWindows.PHONE to false,
        )
        steps.forEach { (next, expectCentred) ->
            compose.walkWindows(window, next) {
                compose.mainClock.advanceTimeBy(1_500)
                compose.waitForIdle()
                assertEquals("Centred at ${next.widthDp}x${next.heightDp}", expectCentred, centred())
                compose.onNodeWithTag(ANNOUNCEMENT_PANEL_TAG).assertExists()
                compose.onNodeWithText("Absatz 1:", substring = true).assertIsNotDisplayed()
            }
        }
        assertEquals(0, dismissed)
        assertEquals(0, dismissEvents())
        // After every handoff, the sheet on screen still ignores a tap outside and closes once through its close icon.
        tapOutside()
        assertEquals(0, dismissed)
        compose.onNodeWithText("Absatz 1:", substring = true).assertIsNotDisplayed()
        closeWithIcon(scrolled = true)
    }

    /** A short message with a button, like the cards that showed only their art and buttons in short panels. */
    private fun shortCard() = alert().copy(
        title = "Choose what boxlore keeps",
        body = "You can change what boxlore remembers.",
        route = "feedback",
        actionLabel = "Open Feedback",
        showActionInApp = true,
    )

    /** A release card with notes far longer than any short panel. */
    private fun releaseCard() = alert().copy(
        title = "boxlore 0.0.36 is here",
        body = (1..30).joinToString("\n\n") { "Absatz $it: Die Bibliothek merkt sich jetzt deinen Platz auf jedem Gerät." },
        releaseAlert = true,
        route = "https://github.com/boxcreate/boxlore/releases/download/v36/app.apk",
        timestamp = 3,
    )

    /** The update button's label, which depends on where the app was installed from. */
    private fun updateLabel(): String = listOf(cx.aswin.boxlore.R.string.announcement_play, cx.aswin.boxlore.R.string.announcement_download)
        .map { RuntimeEnvironment.getApplication().getString(it) }
        .single { compose.onAllNodesWithText(it).fetchSemanticsNodes().isNotEmpty() }

    /** [text] shows whole without scrolling: none of it is cut off. */
    private fun assertShownWhole(text: String) {
        val node = compose.onNodeWithText(text).fetchSemanticsNode()
        assertEquals("$text shown whole", node.size.height.toFloat(), node.boundsInRoot.height, 1f)
    }

    /** At least the first line of [text] shows without scrolling. */
    private fun assertStartShown(text: String) {
        val node = compose.onDrawnText(text).fetchSemanticsNode()
        val results = mutableListOf<TextLayoutResult>()
        node.config[SemanticsActions.GetTextLayoutResult].action?.invoke(results)
        val firstLine = results.single().getLineBottom(0)
        assertTrue("$text: ${node.boundsInRoot.height}px of its ${firstLine}px first line shown", node.boundsInRoot.height >= firstLine - 1f)
    }

    /** The title shows whole, the words start below it, and every button shows whole: none is a scroll away. */
    private fun assertWordsAndButtonsShown(card: Announcement, buttons: List<String>) {
        assertShownWhole(card.title)
        assertStartShown(card.body.substringBefore("\n\n"))
        buttons.forEach(::assertShownWhole)
    }

    @Test
    fun `in a half-open fold's short panel the title, the words' start and the buttons show, through posture and host changes`() {
        val sheet = shortCard()
        val fullScreen = shortCard().copy(timestamp = 2, presentation = "fullscreen")
        listOf(sheet, fullScreen, releaseCard()).forEach { card ->
            window.value = BoxloreTestWindows.FOLD_TABLETOP
            render(card)
            val buttons = if (card.releaseAlert == true) listOf(updateLabel(), "View on GitHub", "Not now") else listOf("Open Feedback", "Not now")
            // Half open, the panel has only the lower half: the header art gives way, the label sits in the
            // row with the close icon, and the buttons share one row. Flat, or on a phone, the art comes back.
            compose.walkWindows(
                window,
                BoxloreTestWindows.FOLD_TABLETOP,
                BoxloreTestWindows.FOLD_FLAT,
                BoxloreTestWindows.FOLD_TABLETOP,
                BoxloreTestWindows.PHONE,
                BoxloreTestWindows.FOLD_TABLETOP,
            ) { next ->
                compose.mainClock.advanceTimeBy(1_500)
                compose.waitForIdle()
                assertWordsAndButtonsShown(card, buttons)
                compose.onNodeWithTag(ANNOUNCEMENT_LABEL_TAG).assertIsDisplayed()
                compose.onNodeWithTag(ANNOUNCEMENT_CLOSE_TAG).assertIsDisplayed()
                val art = compose.onAllNodesWithTag(ANNOUNCEMENT_HEADER_TAG).fetchSemanticsNodes().isNotEmpty()
                assertEquals("Header art for ${card.presentation} at ${next.widthDp}x${next.heightDp}", next.tabletopFold == null, art)
            }
            // The panel it ended in still opens the main button's link without a scroll, and closes once.
            compose.onNodeWithText(buttons.first()).performClick()
            compose.waitForIdle()
            val before = dismissed
            if (card == fullScreen) compose.onNodeWithTag(ANNOUNCEMENT_CLOSE_TAG).performClick() else compose.onNodeWithText("Not now").performClick()
            compose.waitForIdle()
            assertEquals(before + 1, dismissed)
        }
        assertEquals(listOf("feedback", "feedback", "boxlore://updates/download"), routes)
        assertEquals(3, dismissEvents())
    }

    @Test
    @Config(qualifiers = "w915dp-h360dp-mdpi")
    fun `on a landscape phone the title and words show above buttons that stay in reach, full screen and with a picture too`() {
        // The status and navigation bars leave the sheet about 360dp of the phone's 412dp.
        window.value = BoxloreTestWindows.PHONE_LAND
        installImageLoader(fail = false)
        val card = shortCard()
        listOf(card, card.copy(timestamp = 2, presentation = "fullscreen"), card.copy(timestamp = 4, imageUrl = "https://example.org/a.png")).forEach { shown ->
            render(shown)
            assertWordsAndButtonsShown(shown, listOf("Open Feedback", "Not now"))
            if (shown.imageUrl != null) assertPictureWholeAndClear()
            val before = dismissed
            compose.onNodeWithText("Not now").performClick()
            compose.waitForIdle()
            assertEquals(before + 1, dismissed)
        }
        // A release card's notes scroll below its title while Update, GitHub and Not now stay in reach.
        render(releaseCard())
        assertWordsAndButtonsShown(releaseCard(), listOf(updateLabel(), "View on GitHub", "Not now"))
        compose.onNodeWithText(updateLabel()).performClick()
        compose.waitForIdle()
        assertEquals(listOf("boxlore://updates/download"), routes)
        compose.onNodeWithText("Not now").performClick()
        compose.waitForIdle()
        assertEquals(4, dismissed)
        assertEquals(4, dismissEvents())
        assertEquals("Not now puts it aside", List(4) { CLOSED_BY_SET_ASIDE }, closedBy())
    }

    @Test
    @Config(qualifiers = "w412dp-h426dp-mdpi")
    fun `in a phone's split-screen half a title that wraps shows whole with the start of the words below it`() {
        window.value = BoxloreTestWindows.SPLIT_HALF
        val card = shortCard().copy(title = "Choose what boxlore keeps for you")
        render(card)
        assertWordsAndButtonsShown(card, listOf("Open Feedback", "Not now"))
        compose.onNodeWithText("Open Feedback").performClick()
        compose.waitForIdle()
        assertEquals(listOf("feedback"), routes)
        closeWithIcon(scrolled = compose.onAllNodesWithTag(ANNOUNCEMENT_HEADER_TAG).fetchSemanticsNodes().isEmpty())
    }

    @Test fun `a long button label wraps onto centred lines`() {
        window.value = BoxloreTestWindows.PHONE
        val label = "Open your whole Library with every show, every episode and every playlist you saved on any of your devices"
        render(tip().copy(actionLabel = label))
        val results = mutableListOf<TextLayoutResult>()
        compose.onDrawnText(label).fetchSemanticsNode().config[SemanticsActions.GetTextLayoutResult].action?.invoke(results)
        val layout = results.single()
        assertTrue("Wraps onto ${layout.lineCount} lines", layout.lineCount > 1)
        (0 until layout.lineCount).forEach { line ->
            assertEquals("Line $line centred", layout.getLineLeft(line), layout.size.width - layout.getLineRight(line), 6f)
        }
    }

    @Test fun `a question has Echo in its header and its label, and a tip draws its list as steps`() {
        window.value = BoxloreTestWindows.PHONE
        render(alert().copy(category = "Quick question", style = "question", body = "Tell us what worked."))
        compose.onNodeWithTag(ANNOUNCEMENT_ECHO_TAG).assertExists()
        compose.onNodeWithText("Quick question").assertIsDisplayed()
        assertTrue(compose.onAllNodesWithTag(ANNOUNCEMENT_STEPS_TAG).fetchSemanticsNodes().isEmpty())

        render(tip())
        assertTrue(compose.onAllNodesWithTag(ANNOUNCEMENT_ECHO_TAG).fetchSemanticsNodes().isEmpty())
        compose.onNodeWithText("Tip").assertIsDisplayed()
        compose.onNodeWithTag(ANNOUNCEMENT_STEPS_TAG).assertExists()
        compose.onNodeWithText("2").assertExists()
        compose.onNodeWithText("Open the full guide").performClick()
        compose.waitForIdle()
        assertEquals(listOf("https://example.org/guide"), routes)
        // A tip closes with "Got it" beside its action, as the question closes with "Not now".
        compose.onNodeWithText("Not now").assertDoesNotExist()
        compose.onNodeWithText("Got it").performClick()
        compose.waitForIdle()
        assertEquals(1, dismissed)
        compose.onNodeWithTag(ANNOUNCEMENT_PANEL_TAG).assertDoesNotExist()

        render(alert().copy(title = "Sync is paused", category = "IMPORTANT", body = "Sign in again to keep your library in step."))
        compose.onNodeWithText("Important").assertIsDisplayed()
        assertTrue(compose.onAllNodesWithTag(ANNOUNCEMENT_ECHO_TAG).fetchSemanticsNodes().isEmpty())
        compose.onNodeWithText("Got it").performClick()
        compose.waitForIdle()
        assertEquals(2, dismissed)
    }

    @Test fun `a release card keeps its update and GitHub buttons above Not now`() {
        window.value = BoxloreTestWindows.PHONE
        render(alert().copy(releaseAlert = true, route = "https://github.com/boxcreate/boxlore/releases/download/v29/app.apk"))
        val github = compose.onNodeWithText("View on GitHub").getUnclippedBoundsInRoot()
        val notNow = compose.onNodeWithText("Not now").getUnclippedBoundsInRoot()
        assertTrue(github.top < notNow.top)
        compose.onNodeWithText("View on GitHub").performClick()
        compose.waitForIdle()
        assertEquals(listOf("https://github.com/boxcreate/boxlore/releases/tag/v29"), routes)
        assertEquals(0, dismissed)
    }

    @Test fun `a full-screen message has the same header, label, words and buttons at full height`() {
        window.value = BoxloreTestWindows.PHONE
        render(tip().copy(presentation = "fullscreen"))
        val panel = compose.onNodeWithTag(ANNOUNCEMENT_PANEL_TAG).getUnclippedBoundsInRoot()
        assertTrue("Full height ${panel.height}", panel.height >= 900.dp)
        compose.onNodeWithTag(ANNOUNCEMENT_HEADER_TAG).assertExists()
        compose.onNodeWithTag(ANNOUNCEMENT_LABEL_TAG).assertExists()
        compose.onNodeWithTag(ANNOUNCEMENT_STEPS_TAG).assertExists()
        compose.onNodeWithText("Got it").performClick()
        compose.waitForIdle()
        assertEquals(1, dismissed)
        assertEquals(1, dismissEvents())

        render(tip().copy(presentation = "fullscreen"))
        closeWithIcon()
    }

    @Test
    @Config(qualifiers = "w900dp-h900dp-mdpi")
    fun `a full-screen message crossing the tablet gates with the body scrolled keeps the scroll and stays open`() {
        window.value = BoxloreTestWindows.W599_H900
        render(longAlert().copy(presentation = "fullscreen"))
        compose.onNodeWithText("Absatz 40:", substring = true).performScrollTo().assertIsDisplayed()
        // The 600dp width gate both ways moves it into the tablet panel and back, then the 480dp height gate.
        compose.walkWindows(
            window,
            BoxloreTestWindows.W600_H900,
            BoxloreTestWindows.W599_H900,
            BoxloreTestWindows.W900_H480,
            BoxloreTestWindows.W900_H479,
            BoxloreTestWindows.W600_H900,
        ) { next ->
            compose.waitForIdle()
            val inPanel = compose.onAllNodesWithTag("boxlore_dialog_panel").fetchSemanticsNodes().isNotEmpty()
            assertEquals("Tablet panel at ${next.widthDp}x${next.heightDp}", next.usesTabletLayout, inPanel)
            compose.onNodeWithTag(ANNOUNCEMENT_HEADER_TAG).assertExists()
            compose.onNodeWithText("Absatz 1:", substring = true).assertIsNotDisplayed()
        }
        assertEquals(0, dismissed)
        assertEquals(0, dismissEvents())
        // The tablet panel it ended in ignores a tap outside, and Back still closes it once
        // (the sheet walk above ends with the close icon instead).
        tapOutside()
        assertEquals(0, dismissed)
        compose.runOnUiThread { (ShadowDialog.getLatestDialog() as ComponentDialog).onBackPressedDispatcher.onBackPressed() }
        compose.waitForIdle()
        assertEquals(1, dismissed)
        assertEquals(1, dismissEvents())
    }

    /**
     * The picture is drawn whole at 16:9, within [ANNOUNCEMENT_PICTURE_MAX_WINDOW_SHARE] of [windowHeight]
     * when given, and the label and close icon sit clear of it.
     */
    private fun assertPictureWholeAndClear(windowHeight: Dp? = null) {
        val picture = compose.onNodeWithTag(ANNOUNCEMENT_IMAGE_TAG, useUnmergedTree = true).getUnclippedBoundsInRoot()
        assertEquals("16:9 at ${picture.width} by ${picture.height}", 16f / 9f, picture.width.value / picture.height.value, 0.02f)
        listOf(ANNOUNCEMENT_LABEL_TAG, ANNOUNCEMENT_CLOSE_TAG).forEach { tag ->
            val other = compose.onNodeWithTag(tag, useUnmergedTree = true).getUnclippedBoundsInRoot()
            val clear = other.bottom <= picture.top || other.top >= picture.bottom || other.right <= picture.left || other.left >= picture.right
            assertTrue("$tag clear of the picture", clear)
        }
        windowHeight?.let { assertTrue("Picture ${picture.height} tall in a $it window", picture.height <= it * ANNOUNCEMENT_PICTURE_MAX_WINDOW_SHARE + 1.dp) }
    }

    @Test fun `a picture shows whole at 16 by 9 with its label and close icon clear of it, and one that fails to load gives way to the type's shapes`() {
        window.value = BoxloreTestWindows.PHONE
        val picture = alert().copy(category = "TIP", imageUrl = "https://example.org/a.png")
        installImageLoader(fail = false)
        render(picture)
        assertPictureWholeAndClear(915.dp)
        compose.onNodeWithTag(ANNOUNCEMENT_CLOSE_TAG).performClick()
        compose.waitForIdle()
        assertEquals(1, dismissed)

        render(picture.copy(timestamp = 3, presentation = "fullscreen"))
        assertPictureWholeAndClear()
        compose.onNodeWithTag(ANNOUNCEMENT_CLOSE_TAG).performClick()
        compose.waitForIdle()
        assertEquals(2, dismissed)
        dismissed = 0

        installImageLoader(fail = true)
        render(picture.copy(timestamp = 2))
        compose.onNodeWithTag(ANNOUNCEMENT_IMAGE_TAG, useUnmergedTree = true).assertDoesNotExist()
        assertEquals("The header drops to the shapes' height", 140.dp, compose.onNodeWithTag(ANNOUNCEMENT_HEADER_TAG).getUnclippedBoundsInRoot().height)
        // The failed picture stays gone through sheet, panel and fold changes, even once pictures load again.
        installImageLoader(fail = false)
        val requests = imageRequests
        compose.walkWindows(window, BoxloreTestWindows.TABLET, BoxloreTestWindows.FOLD_TABLETOP, BoxloreTestWindows.PHONE_LAND, BoxloreTestWindows.PHONE) { _ ->
            compose.waitForIdle()
            compose.onNodeWithTag(ANNOUNCEMENT_PANEL_TAG).assertExists()
            compose.onNodeWithTag(ANNOUNCEMENT_IMAGE_TAG, useUnmergedTree = true).assertDoesNotExist()
        }
        assertEquals("No new picture request", requests, imageRequests)
        assertEquals(0, dismissed)
    }

    @Test
    fun `a picture stays whole and clear of its label and close icon, and the title in view, while the window crosses every gate both ways`() {
        installImageLoader(fail = false)
        window.value = BoxloreTestWindows.PHONE
        val card = alert().copy(category = "TIP", imageUrl = "https://example.org/a.png")
        render(card)
        compose.walkWindows(
            window,
            BoxloreTestWindows.W600_H900,
            BoxloreTestWindows.W599_H900,
            BoxloreTestWindows.W900_H480,
            BoxloreTestWindows.W900_H479,
            BoxloreTestWindows.W900_H480,
            BoxloreTestWindows.W841,
            BoxloreTestWindows.W839,
            BoxloreTestWindows.FOLD_BOOK,
            BoxloreTestWindows.FOLD_TABLETOP,
            BoxloreTestWindows.PHONE_LAND,
            BoxloreTestWindows.FOLD_TABLETOP,
            BoxloreTestWindows.TABLET,
            BoxloreTestWindows.PHONE,
        ) { next ->
            compose.mainClock.advanceTimeBy(1_500)
            compose.waitForIdle()
            compose.onNodeWithTag(ANNOUNCEMENT_PANEL_TAG).assertExists()
            assertPictureWholeAndClear(next.heightDp.dp)
            // A half-open fold's short panel puts the picture after the words, so the title still shows first.
            assertShownWhole(card.title)
        }
        assertEquals(0, dismissed)
        // The sheet it ended in still closes once through its close icon.
        compose.onNodeWithTag(ANNOUNCEMENT_CLOSE_TAG).performClick()
        compose.waitForIdle()
        assertEquals(1, dismissed)
        assertEquals(1, dismissEvents())
    }

    @Test fun `the sender's style picks the type, else the category words do, and unknown styles are ignored`() {
        assertEquals(AnnouncementKind.QUESTION, announcementKind("question", "WHAT'S NEW"))
        assertEquals(AnnouncementKind.TIP, announcementKind(" TIP ", "News"))
        assertEquals(AnnouncementKind.UPDATE, announcementKind("poll", "What’s new"))
        assertEquals(AnnouncementKind.UPDATE, announcementKind(null, "NEW RELEASE"))
        assertEquals(AnnouncementKind.NEW, announcementKind(null, "NEW FEATURE"))
        assertEquals(AnnouncementKind.TIP, announcementKind(null, "tip"))
        assertEquals(AnnouncementKind.IMPORTANT, announcementKind(null, "ALERT"))
        assertEquals(AnnouncementKind.GENERAL, announcementKind(null, "Quick question"))
        assertEquals(AnnouncementRole.TERTIARY, AnnouncementKind.TIP.role)
        assertEquals(AnnouncementRole.ERROR, AnnouncementKind.IMPORTANT.role)
        assertEquals(listOf("question", "tip", "important", "update", "general"), AnnouncementKind.entries.mapNotNull { it.styleKey })
        assertNull(announcementStyleKey("new"))
        // A poll always draws the poll type and label, whatever style or category it carries.
        val poll = AnnouncementParts.of(alert().copy(style = "tip", poll = AnnouncementPoll("s", "q", listOf("A", "B"))), pollLabel = "Quick poll")
        assertEquals(AnnouncementKind.POLL to "Quick poll", poll.kind to poll.label)
    }

    @Test fun `the label reads in sentence case when sent in capitals, and exactly as sent otherwise`() {
        assertEquals("What's new", announcementLabel("WHAT'S NEW"))
        assertEquals("What’s new", announcementLabel("WHAT’S NEW"))
        assertEquals("New feature", announcementLabel(" NEW FEATURE "))
        assertEquals("Important", announcementLabel("IMPORTANT"))
        assertEquals("Quick question about your Echo chat", announcementLabel("Quick question about your Echo chat"))
        assertEquals("Announcement", announcementLabel("ANNOUNCEMENT"))
        assertEquals("Poll", announcementLabel("POLL"))
        assertEquals("boxlore news", announcementLabel("BOXLORE NEWS"))
        assertEquals("v0.0.36", announcementLabel("v0.0.36"))
        assertNull(announcementLabel("  "))
    }

    @Test fun `bodies turn start-aligned past about three lines, and list lines become numbered steps`() {
        assertFalse(announcementBodyIsLong("You set up boxlore with Echo. Tell us what worked and what felt off."))
        assertFalse("Steps never count", announcementBodyIsLong("Short intro.\n- " + "A long step. ".repeat(30)))
        assertFalse("Markdown markers don't count", announcementBodyIsLong("**" + "a".repeat(ANNOUNCEMENT_CENTRED_BODY_CHARS) + "**"))
        assertTrue(announcementBodyIsLong("a".repeat(ANNOUNCEMENT_CENTRED_BODY_CHARS + 1)))
        assertTrue("Two paragraphs", announcementBodyIsLong("One.\n\nTwo."))

        val sections = announcementBodySections("Before.\n- First\n* Second\n\nBetween.\n3. Third\n4) Fourth")
        assertEquals(4, sections.size)
        assertEquals("Before.", (sections[0] as AnnouncementBodySection.Text).blocks.single().text)
        assertEquals(listOf("1" to "First", "2" to "Second"), (sections[1] as AnnouncementBodySection.Steps).steps.map { it.number to it.text })
        assertEquals(listOf("3" to "Third", "4" to "Fourth"), (sections[3] as AnnouncementBodySection.Steps).steps.map { it.number to it.text })
    }

    @Test fun `tips and important notes close with Got it, the rest with Not now, and a message with no action with Got it`() {
        val gotIt = cx.aswin.boxlore.R.string.announcement_got_it
        val notNow = cx.aswin.boxlore.R.string.announcement_dismiss
        assertEquals(
            listOf(notNow, gotIt, gotIt, notNow, notNow, notNow, notNow),
            AnnouncementKind.entries.map { announcementDismissLabel(it, hasActions = true) },
        )
        assertEquals(List(AnnouncementKind.entries.size) { gotIt }, AnnouncementKind.entries.map { announcementDismissLabel(it, hasActions = false) })
    }

    @Test fun `tone recolours the primary roles, and each type reads its own role`() {
        val base = lightColorScheme(secondary = Color.Blue, secondaryContainer = Color.Cyan, tertiaryContainer = Color.Green, errorContainer = Color.Red)
        val toned = announcementColors(base, "secondary")
        assertEquals(base.secondary, toned.primary)
        assertEquals(base.secondaryContainer, toned.primaryContainer)
        assertEquals(base.surfaceContainer, toned.surfaceContainer)
        assertEquals(base.onSurface, toned.onSurface)
        assertEquals(base, announcementColors(base, "unknown"))
        assertEquals(Color.Cyan, announcementRoleColors(toned, AnnouncementKind.QUESTION.role).container)
        assertEquals(Color.Green, announcementRoleColors(toned, AnnouncementKind.TIP.role).container)
        assertEquals(Color.Red, announcementRoleColors(toned, AnnouncementKind.IMPORTANT.role).container)
        assertEquals("A poll draws in the secondary colours whatever the tone", Color.Cyan, announcementRoleColors(base, AnnouncementKind.POLL.role).container)
    }

    @Test fun `release download stays in app and GitHub action uses a validated page`() {
        val value = alert().copy(releaseAlert = true, route = "https://github.com/boxcreate/boxlore/releases/download/v29/app.apk", releaseUrl = "https://evil.example/update")
        // Release buttons never depend on what the router can open.
        val items = announcementActions(value) { false }
        assertEquals(listOf(AnnouncementActionKind.UPDATE, AnnouncementActionKind.GITHUB), items.map { it.kind })
        assertEquals("boxlore://updates/download", items[0].route)
        assertEquals("https://github.com/boxcreate/boxlore/releases/tag/v29", items[1].route)
    }

    @Test fun `ordinary announcements honour optional action visibility and exact custom labels`() {
        val value = alert().copy(route = "https://example.org", actionLabel = "Read the story")
        assertTrue(announcementActions(value) { true }.isEmpty())
        val action = announcementActions(value.copy(showActionInApp = true)) { true }.single()
        assertEquals(AnnouncementActionKind.CUSTOM, action.kind)
        assertEquals(value.route, action.route)
        assertEquals(value.actionLabel, action.label)
        assertTrue(announcementActions(value.copy(showActionInApp = true, route = " ")) { true }.isEmpty())
    }

    @Test fun `a custom button shows only when boxlore can open its link`() {
        val targets = AppLinkTargets(
            handleDeepLink = { false },
            canOpenLink = { false },
            canNavigate = { it == "feedback" },
            navigate = {},
            openExternal = { true },
            openUpdater = {},
        )
        val canOpen = { route: String -> canOpenAppLink(route, LinkOrigin.Trusted, targets) }
        val card = alert().copy(showActionInApp = true)
        listOf("market://details?id=x", "unknown/path", "debug").forEach { route ->
            assertTrue(route, announcementActions(card.copy(route = route), canOpen).isEmpty())
        }
        assertEquals(listOf("feedback"), announcementActions(card.copy(route = "feedback"), canOpen).map { it.route })
        val release = card.copy(releaseAlert = true, route = "market://details?id=x")
        assertEquals(listOf(AnnouncementActionKind.UPDATE, AnnouncementActionKind.GITHUB), announcementActions(release, canOpen).map { it.kind })
    }

    @Test fun `a player button shows once an episode loads while the card is up, on a phone and a tablet`() {
        val episodeLoaded = mutableStateOf(false)
        val targets = AppLinkTargets(
            handleDeepLink = { false },
            canOpenLink = { false },
            canNavigate = { false },
            navigate = {},
            openExternal = { true },
            openUpdater = {},
            player = LinkedScreen(canOpen = { episodeLoaded.value }, open = { episodeLoaded.value }),
        )
        window.value = BoxloreTestWindows.PHONE
        compose.setContent {
            BoxLoreTheme(darkTheme = false, dynamicColor = false) {
                CompositionLocalProvider(LocalBoxloreWindowLayout provides window.value) {
                    InAppAnnouncementDialog(
                        alert().copy(route = "player", showActionInApp = true, actionLabel = "Open the player"),
                        onDismiss = { dismissed++ },
                        onAction = {},
                        canOpen = { canOpenAnnouncementAction(it, targets) },
                        canOpenKey = episodeLoaded.value,
                    )
                }
            }
        }
        compose.onNodeWithText("Open the player").assertDoesNotExist()
        compose.runOnIdle { episodeLoaded.value = true }
        compose.onNodeWithText("Open the player").assertIsDisplayed()
        // The card moves into the tablet panel and back with its button.
        listOf(BoxloreTestWindows.TABLET, BoxloreTestWindows.PHONE).forEach { next ->
            compose.runOnIdle { window.value = next }
            compose.onNodeWithText("Open the player").assertIsDisplayed()
        }
        compose.runOnIdle { episodeLoaded.value = false }
        compose.onNodeWithText("Open the player").assertDoesNotExist()
        assertEquals(0, dismissed)
    }

    @Test fun `a card waits until links resolve, then counts one view with the button it shows`() {
        linksReady.value = false
        render(alert().copy(route = "feedback", showActionInApp = true, actionLabel = "Open Feedback"))
        compose.onNodeWithTag(ANNOUNCEMENT_PANEL_TAG).assertDoesNotExist()
        compose.runOnIdle { linksReady.value = true }
        compose.onNodeWithText("Open Feedback").assertIsDisplayed()
        val views = events.filter { (name, props) -> name == "feature_announcement_action" && "viewed" in props.values }
        assertEquals(listOf(true), views.map { it.second["has_action"] })
    }

    @Test fun `announcement images retain the HTTPS only policy`() {
        assertEquals("https://example.org/cover.png", announcementImageUrl("https://example.org/cover.png"))
        listOf(null, "file:///storage/cover.png", "content://cover", "http://example.org/cover.png", "https://user:password@example.org/cover.png", "not a url").forEach { assertNull(announcementImageUrl(it)) }
    }

    @Test fun `native announcement Markdown preserves its links and styled callouts`() {
        val blocks = releaseNotesBlocks("## News\n\n> Important **information**\n\n[Discussion](https://github.com/boxcreate/boxlore/pull/1)", stripPrLinks = false)
        assertEquals(2, blocks[0].heading)
        assertTrue(blocks[1].callout)
        assertEquals("Important **information**", blocks[1].text)
        assertTrue(blocks.last().text.contains("/pull/1"))
    }
}

/** [text] as drawn. A message's panel also measures copies of its words and buttons, which are never on screen. */
internal fun SemanticsNodeInteractionsProvider.onDrawnText(text: String) =
    onNode(hasText(text) and SemanticsMatcher("is drawn") { it.layoutInfo.isPlaced }, useUnmergedTree = true)
