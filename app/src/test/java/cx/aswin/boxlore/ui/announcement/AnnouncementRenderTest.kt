package cx.aswin.boxlore.ui.announcement

import android.app.Application
import androidx.activity.ComponentActivity
import androidx.activity.ComponentDialog
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotDisplayed
import androidx.compose.ui.test.click
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.height
import androidx.compose.ui.unit.width
import cx.aswin.boxlore.core.analytics.AnalyticsHelper
import cx.aswin.boxlore.core.designsystem.echo.LocalEchoMotion
import cx.aswin.boxlore.core.designsystem.layout.LocalBoxloreWindowLayout
import cx.aswin.boxlore.core.designsystem.theme.BoxLoreTheme
import cx.aswin.boxlore.core.prefs.UserPreferencesRepository.Announcement
import cx.aswin.boxlore.core.testing.BoxloreTestWindows
import cx.aswin.boxlore.core.testing.walkWindows
import cx.aswin.boxlore.updates.releaseNotesBlocks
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

    private val shown = mutableStateOf<Announcement?>(null)
    private var composed = false

    /** Shows [announcement] the way the app root does: dismissing it takes it away. */
    private fun render(announcement: Announcement) {
        if (!composed) {
            composed = true
            compose.setContent {
                BoxLoreTheme(darkTheme = false, dynamicColor = false) {
                    CompositionLocalProvider(LocalBoxloreWindowLayout provides window.value, LocalEchoMotion provides false) {
                        shown.value?.let { value ->
                            InAppAnnouncementDialog(value, onDismiss = {
                                dismissed++
                                shown.value = null
                            }, onAction = { routes += it })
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

    private fun centred() = compose.onAllNodesWithTag("expanded_sheet_panel").fetchSemanticsNodes().isNotEmpty()

    @Test fun `on a tablet the sheet is one bounded centred panel, and an outside tap dismisses once`() {
        render(alert())
        val host = compose.onNodeWithTag("expanded_sheet_panel").getUnclippedBoundsInRoot()
        val card = compose.onNodeWithTag(ANNOUNCEMENT_PANEL_TAG).getUnclippedBoundsInRoot()
        assertTrue("Panel width ${host.width}", host.width <= ANNOUNCEMENT_SHEET_MAX_WIDTH)
        assertTrue("The content sits inside the panel", card.left >= host.left && card.right <= host.right && card.top >= host.top)

        compose.onNode(isDialog()).performTouchInput { click(Offset(16f, 16f)) }
        compose.waitForIdle()
        assertEquals(1, dismissed)
        assertEquals(1, dismissEvents())
        compose.onNodeWithTag(ANNOUNCEMENT_PANEL_TAG).assertDoesNotExist()
    }

    @Test fun `on a phone it is a bottom sheet with one way to close, its button or Back`() {
        window.value = BoxloreTestWindows.PHONE
        render(alert())
        assertFalse(centred())
        compose.onNodeWithTag(ANNOUNCEMENT_PANEL_TAG).assertExists()
        compose.onNodeWithTag(ANNOUNCEMENT_HEADER_TAG).assertExists()
        // The label shows the category as sent; no separate close icon.
        compose.onNodeWithText("ANNOUNCEMENT").assertIsDisplayed()
        assertTrue(compose.onAllNodesWithTag("announcement_close").fetchSemanticsNodes().isEmpty())
        compose.onNodeWithText("Got it").performClick()
        compose.waitForIdle()
        assertEquals(1, dismissed)
        assertEquals(1, dismissEvents())

        dismissed = 0
        events.clear()
        render(alert())
        compose.runOnUiThread { (ShadowDialog.getLatestDialog() as ComponentDialog).onBackPressedDispatcher.onBackPressed() }
        compose.waitForIdle()
        assertEquals(1, dismissed)
        assertEquals(1, dismissEvents())
    }

    @Test
    fun `crossing the tablet, 840dp and fold gates with the body scrolled keeps the scroll and the sheet open`() {
        window.value = BoxloreTestWindows.W599_H900
        render(longAlert())
        compose.onNodeWithText("Absatz 40:", substring = true).performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("Absatz 1:", substring = true).assertIsNotDisplayed()
        // The 600dp width gate both ways keeps the phone sheet; the 480dp height gate at an expanded
        // width, 840dp, a book fold and a tablet turning move it into the centred panel and back.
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
        compose.onNodeWithText("Not now").performClick()
        compose.waitForIdle()
        assertEquals(1, dismissed)
        compose.onNodeWithTag(ANNOUNCEMENT_PANEL_TAG).assertDoesNotExist()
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
        compose.onNodeWithText("Not now").performClick()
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
    }

    @Test fun `the label keeps the category as sent, with the known words in sentence case`() {
        assertEquals("What's new", announcementLabel("WHAT'S NEW"))
        assertEquals("What’s new", announcementLabel("WHAT’S NEW"))
        assertEquals("New feature", announcementLabel(" NEW FEATURE "))
        assertEquals("Important", announcementLabel("IMPORTANT"))
        assertEquals("Quick question about your Echo chat", announcementLabel("Quick question about your Echo chat"))
        assertEquals("ANNOUNCEMENT", announcementLabel("ANNOUNCEMENT"))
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

    @Test fun `the header shrinks on short windows and grows for Echo or a picture`() {
        val plain = alert()
        assertEquals(140.dp, announcementSheetHeader(AnnouncementKind.TIP, plain, 915f).height)
        assertEquals(196.dp, announcementSheetHeader(AnnouncementKind.QUESTION, plain, 915f).height)
        assertEquals(180.dp, announcementSheetHeader(AnnouncementKind.TIP, plain.copy(imageUrl = "https://example.org/a.png"), 915f).height)
        assertEquals(220.dp, announcementSheetHeader(AnnouncementKind.TIP, plain.copy(imageUrl = "https://example.org/a.png", imageStyle = "cover"), 915f).height)
        assertEquals("Only https pictures count", 140.dp, announcementSheetHeader(AnnouncementKind.TIP, plain.copy(imageUrl = "http://example.org/a.png"), 915f).height)
        // Either side of the 480dp height gate.
        assertEquals(1f, announcementSheetHeader(AnnouncementKind.QUESTION, plain, ANNOUNCEMENT_SHORT_WINDOW_DP).scale)
        assertEquals(0.8f, announcementSheetHeader(AnnouncementKind.QUESTION, plain, ANNOUNCEMENT_SHORT_WINDOW_DP - 1).scale)
        val full = announcementFullScreenHeader(AnnouncementKind.QUESTION, 915.dp, 24.dp)
        assertTrue(full.bottomCornersOnly)
        assertEquals(24.dp, full.topInset)
        assertTrue("Echo stays within a phone's width", 220 * full.scale <= 330f)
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
    }

    @Test fun `release download stays in app and GitHub action uses a validated page`() {
        val value = alert().copy(releaseAlert = true, route = "https://github.com/boxcreate/boxlore/releases/download/v29/app.apk", releaseUrl = "https://evil.example/update")
        val items = announcementActions(value)
        assertEquals(listOf(AnnouncementActionKind.UPDATE, AnnouncementActionKind.GITHUB), items.map { it.kind })
        assertEquals("boxlore://updates/download", items[0].route)
        assertEquals("https://github.com/boxcreate/boxlore/releases/tag/v29", items[1].route)
    }

    @Test fun `ordinary announcements honour optional action visibility and exact custom labels`() {
        val value = alert().copy(route = "https://example.org", actionLabel = "Read the story")
        assertTrue(announcementActions(value).isEmpty())
        val action = announcementActions(value.copy(showActionInApp = true)).single()
        assertEquals(AnnouncementActionKind.CUSTOM, action.kind)
        assertEquals(value.route, action.route)
        assertEquals(value.actionLabel, action.label)
        assertTrue(announcementActions(value.copy(showActionInApp = true, route = " ")).isEmpty())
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
