package cx.aswin.boxlore.feature.library

import android.app.Application
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.click
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.percentOffset
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeDown
import androidx.compose.ui.test.swipeUp
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import cx.aswin.boxlore.core.designsystem.layout.LocalBoxloreWindowLayout
import cx.aswin.boxlore.core.designsystem.theme.BoxLoreTheme
import cx.aswin.boxlore.core.designsystem.theme.SurfaceStyles
import cx.aswin.boxlore.core.designsystem.theme.resolveFixedThemeColorScheme
import cx.aswin.boxlore.core.testing.BoxloreTestWindows
import cx.aswin.boxlore.feature.library.logic.LibraryHubOrder
import cx.aswin.boxlore.feature.library.logic.LibraryHubShowsLogic
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** The hub's layers mark empty sections, open with one tap and fit their text at every size. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "w1000dp-h1000dp-mdpi", application = Application::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class LibraryLayersTest {
    @get:Rule val compose = createComposeRule()

    private val fixtures = LibraryCaptureFixtures
    private val window = mutableStateOf(BoxloreTestWindows.PHONE)

    /** Which destinations the hub's cards opened, in order. */
    private val opened = mutableListOf<String>()

    private fun showHub(
        state: LibraryUiState.Success,
        playlists: LibraryPlaylistsCard? = LibraryPlaylistsCard(onClick = { opened += "playlists" }),
        fontScale: Float = 1f,
    ) = compose.setContent {
        val density = LocalDensity.current
        CompositionLocalProvider(LocalBoxloreWindowLayout provides window.value, LocalDensity provides Density(density.density, fontScale)) {
            BoxLoreTheme(dynamicColor = false) {
                Box(Modifier.size(window.value.widthDp.dp, window.value.heightDp.dp)) {
                    LibraryContent(state, { opened += "liked" }, { opened += "subscriptions" }, { opened += "downloads" }, { opened += "history" }, playlists = playlists, onPodcastClick = { opened += it }, onFindPodcasts = { opened += "explore" })
                }
            }
        }
    }

    private val withArtwork = LibraryPlaylistsCard(coverUrls = List(3) { "${LibraryCaptureFixtures.ART}?playlist=$it" }, onClick = {})

    private fun textLayout(node: SemanticsNode): TextLayoutResult {
        val results = mutableListOf<TextLayoutResult>()
        node.config[SemanticsActions.GetTextLayoutResult].action?.invoke(results)
        return results.single()
    }

    /** The same Library with a different cover on every episode, so each layer stacks three. */
    private fun withCovers() = fixtures.loaded().let { state ->
        state.copy(
            subscribedPodcasts = state.subscribedPodcasts.mapIndexed { index, show -> show.copy(imageUrl = "${LibraryCaptureFixtures.ART}?show=$index") },
            likedEpisodes = state.likedEpisodes.mapIndexed { index, episode -> episode.copy(episodeImageUrl = "${LibraryCaptureFixtures.ART}?liked=$index") },
            downloadedEpisodes = state.downloadedEpisodes.mapIndexed { index, episode -> episode.copy(episodeImageUrl = "${LibraryCaptureFixtures.ART}?download=$index") },
            recentHistory = state.recentHistory.mapIndexed { index, episode -> episode.copy(episodeImageUrl = "${LibraryCaptureFixtures.ART}?history=$index") },
        )
    }

    private fun nodes(tag: String) = compose.onAllNodesWithTag(tag, useUnmergedTree = true).fetchSemanticsNodes()

    private fun layer(key: String) = nodes(LIBRARY_LAYER_TAG + key).single()

    /** Every name fits whole and ends before its covers; every name and status stays inside its layer. */
    private fun assertTextFits(label: String) {
        val names = nodes(LIBRARY_LAYER_TITLE_TAG)
        assertEquals(label, 5, names.size)
        for (name in names) {
            val text = textLayout(name)
            assertTrue("$label: ${name.config[SemanticsProperties.Text]} is cut", !text.isLineEllipsized(text.lineCount - 1) && !text.didOverflowHeight)
        }
        // Subscriptions keeps its covers above its name; the others have theirs at the end.
        for ((name, stack) in names.drop(1).zip(nodes(LIBRARY_LAYER_STACK_TAG))) {
            val nameEnd = name.positionInRoot.x + name.size.width
            assertTrue("$label: a name ends at $nameEnd, its covers start at ${stack.positionInRoot.x}", nameEnd <= stack.positionInRoot.x + 0.5f)
        }
        for (text in names) {
            val layer = generateSequence(text.parent) { it.parent }.first { SemanticsActions.OnClick in it.config }
            val top = layer.positionInRoot.y
            assertTrue("$label: text leaves its layer", text.positionInRoot.y >= top - 0.5f && text.positionInRoot.y + text.size.height <= top + layer.size.height + 0.5f)
        }
    }

    @Test
    fun `empty sections show their mark`() {
        showHub(LibraryUiState.Success(subscribedPodcasts = fixtures.podcasts.take(3)))
        // Liked, Downloads, History and Playlists are empty: four marks.
        assertEquals(4, nodes(LIBRARY_LAYER_MARK_TAG).size)
    }

    @Test
    fun `a cover opens its own show, and the room around it Subscriptions`() {
        val state = withCovers()
        showHub(state)
        val shows = LibraryHubShowsLogic.pick(state.subscribedPodcasts, state.smartOrderIds, state.hubOrder, LIBRARY_LAYER_COVERS)
        // The front cover hides the inner half of those behind it, so tap where each one shows: first, end, start.
        listOf(0.5f, 0.8f, 0.2f).zip(shows).forEach { (across, show) ->
            compose.onNodeWithContentDescription(show.title).performTouchInput { click(percentOffset(across, 0.5f)) }
        }
        assertEquals(shows.take(3).map { it.id }, opened)
        opened.clear()
        compose.onNodeWithText("Subscriptions", useUnmergedTree = true).performTouchInput { click() }
        assertEquals(listOf("subscriptions"), opened)
    }

    @Test
    fun `scrolling shrinks Subscriptions and closes the layers over each other, with every name in view`() {
        showHub(withCovers(), withArtwork)
        val keys = listOf("subscriptions", "liked", "downloads", "history", "playlists")
        for (step in with(BoxloreTestWindows) { listOf(PHONE, PHONE_SMALL) }) {
            compose.runOnIdle { window.value = step }
            compose.onNode(hasScrollAction()).performTouchInput { repeat(3) { swipeDown() } }
            compose.waitForIdle()
            val covers = nodes(LIBRARY_HERO_COVERS_TAG).single().boundsInRoot
            val tops = keys.map { layer(it).boundsInRoot.top }
            compose.onNode(hasScrollAction()).performTouchInput { repeat(3) { swipeUp() } }
            compose.waitForIdle()
            val shrunk = nodes(LIBRARY_HERO_COVERS_TAG).single().boundsInRoot
            val label = "${step.widthDp}x${step.heightDp}"
            assertTrue("$label: $covers to $shrunk", shrunk.height < covers.height * 0.9f && shrunk.height > covers.height * 0.6f)
            assertEquals(label, covers.top, shrunk.top, 1f)
            val after = keys.map { layer(it).positionInRoot.y }
            assertEquals(label, tops.first(), after.first(), 0.5f)
            tops.zipWithNext { a, b -> b - a }.zip(after.zipWithNext { a, b -> b - a }).forEach { (before, now) -> assertTrue("$label: $before to $now", now < before) }
            // Each name, and Subscriptions' button, still shows whole above the layer that slid over it.
            val names = nodes(LIBRARY_LAYER_TITLE_TAG)
            names.dropLast(1).forEachIndexed { index, name -> assertTrue("$label: name $index", name.boundsInRoot.bottom <= after[index + 1] && name.boundsInRoot.height >= name.size.height - 1) }
            assertTrue(label, nodes(LIBRARY_HERO_BUTTON_TAG).single().boundsInRoot.bottom <= after[1])
        }
    }

    @Test
    fun `each layer opens its own page and nothing else`() {
        showHub(fixtures.loaded())
        for (key in listOf("subscriptions", "liked", "downloads", "history", "playlists")) {
            opened.clear()
            // The middle of Subscriptions is a show's cover, so tap its name there.
            val target = if (key == "subscriptions") compose.onNodeWithText("Subscriptions", useUnmergedTree = true) else compose.onNodeWithTag(LIBRARY_LAYER_TAG + key)
            target.performScrollTo().performTouchInput { click() }
            assertEquals(listOf(key), opened)
        }
    }

    @Test
    fun `Subscriptions' button opens the list, and finds podcasts while there are none`() {
        val state = mutableStateOf(fixtures.loaded())
        compose.setContent {
            CompositionLocalProvider(LocalBoxloreWindowLayout provides window.value) {
                BoxLoreTheme(dynamicColor = false) {
                    Box(Modifier.size(window.value.widthDp.dp, window.value.heightDp.dp)) {
                        LibraryContent(state.value, {}, { opened += "subscriptions" }, {}, {}, onFindPodcasts = { opened += "explore" })
                    }
                }
            }
        }
        compose.onNodeWithTag(LIBRARY_HERO_BUTTON_TAG, useUnmergedTree = true).performTouchInput { click() }
        compose.waitForIdle()
        assertEquals(listOf("subscriptions"), opened)
        compose.runOnIdle { state.value = LibraryUiState.Success() }
        compose.onNodeWithText("Find podcasts").performClick()
        assertEquals(listOf("subscriptions", "explore"), opened)
        // Shows without artwork are still shows.
        compose.runOnIdle { state.value = fixtures.loaded().let { it.copy(subscribedPodcasts = it.subscribedPodcasts.map { show -> show.copy(imageUrl = "") }) } }
        compose.onNodeWithText("Find podcasts").assertDoesNotExist()
    }

    @Test
    fun `the settings shortcuts stay clear of Subscriptions' covers and name`() {
        window.value = BoxloreTestWindows.PHONE_SMALL
        compose.setContent {
            CompositionLocalProvider(LocalBoxloreWindowLayout provides window.value) {
                BoxLoreTheme(dynamicColor = false) {
                    Box(Modifier.size(window.value.widthDp.dp, window.value.heightDp.dp)) { LibraryContent(withCovers(), {}, {}, {}, {}, showHomeShortcuts = true) }
                }
            }
        }
        for (step in with(BoxloreTestWindows) { listOf(PHONE_SMALL, PHONE, SPLIT_HALF, PHONE_LAND, FOLD_FLAT, TABLET_PORTRAIT, TABLET) }) {
            compose.runOnIdle { window.value = step }
            compose.waitForIdle()
            val button = nodes("library_settings_button").single().boundsInRoot
            for (node in nodes(LIBRARY_HERO_COVERS_TAG) + nodes(LIBRARY_LAYER_TITLE_TAG).first() + nodes(LIBRARY_HERO_BUTTON_TAG)) {
                assertTrue("${step.widthDp}x${step.heightDp}: $button over ${node.boundsInRoot}", !button.overlaps(node.boundsInRoot))
            }
        }
    }

    @Test
    fun `Subscriptions' three covers sit in its middle, above its name, with a pin on the pinned ones`() {
        val state = withCovers().let { it.copy(hubOrder = LibraryHubOrder(pinnedIds = listOf(it.subscribedPodcasts[2].id))) }
        showHub(state, withArtwork)
        for (step in with(BoxloreTestWindows) { listOf(PHONE, PHONE_SMALL, PHONE_LAND, FOLD_FLAT, UPRIGHT_BOOK, TABLET_PORTRAIT, TABLET, PHONE) }) {
            compose.runOnIdle { window.value = step }
            compose.waitForIdle()
            val covers = nodes(LIBRARY_HERO_COVER_TAG).map { it.boundsInRoot }
            val hero = layer("subscriptions").boundsInRoot
            assertEquals("${step.widthDp}x${step.heightDp}", 3, covers.size)
            assertEquals("${step.widthDp}x${step.heightDp}", hero.center.x, (covers.minOf { it.left } + covers.maxOf { it.right }) / 2, 1f)
            assertTrue("${step.widthDp}: $covers in $hero", covers.all { it.left >= hero.left && it.right <= hero.right })
            assertTrue(covers.maxOf { it.bottom } <= nodes(LIBRARY_LAYER_TITLE_TAG).first().boundsInRoot.top + 0.5f)
            assertEquals(1, nodes(LIBRARY_HERO_PIN_TAG).size)
            // The pinned show leads, on the largest cover.
            val pin = nodes(LIBRARY_HERO_PIN_TAG).single().boundsInRoot
            assertTrue(covers.maxBy { it.width }.contains(pin.center))
        }
    }

    @Test
    fun `with one or two shows empty shapes fill the stack, which stays in the middle`() {
        val all = withCovers()
        val state = mutableStateOf(LibraryUiState.Success())
        compose.setContent {
            CompositionLocalProvider(LocalBoxloreWindowLayout provides window.value) {
                BoxLoreTheme(dynamicColor = false) {
                    Box(Modifier.size(window.value.widthDp.dp, window.value.heightDp.dp)) { LibraryContent(state.value, {}, {}, {}, {}) }
                }
            }
        }
        assertEquals(0, nodes(LIBRARY_BLANK_TAG).size)
        for (shows in 1..3) {
            compose.runOnIdle { state.value = LibraryUiState.Success(subscribedPodcasts = all.subscribedPodcasts.take(shows)) }
            compose.waitForIdle()
            val covers = nodes(LIBRARY_HERO_COVER_TAG)
            val blanks = nodes(LIBRARY_BLANK_TAG)
            assertEquals(listOf(shows, 3 - shows), listOf(covers.size, blanks.size))
            val stack = (covers + blanks).map { it.boundsInRoot }
            assertEquals("$shows shows", layer("subscriptions").boundsInRoot.center.x, (stack.minOf { it.left } + stack.maxOf { it.right }) / 2, 1f)
        }
        // A section with one cover fills its stack too.
        compose.runOnIdle { state.value = LibraryUiState.Success(likedEpisodes = all.likedEpisodes.take(1)) }
        compose.waitForIdle()
        assertEquals(2, nodes(LIBRARY_BLANK_TAG).size)
    }

    @Test
    fun `a layer stacks up to three different covers`() {
        assertEquals(listOf("a", "b", "c"), libraryCovers(sequenceOf("a", "a", null, "", "b", "a", "c", "d")))
        assertEquals(listOf("a"), libraryCovers(sequenceOf("a", "a")))
        assertEquals(emptyList<String>(), libraryCovers(sequenceOf(null, " ")))
    }

    @Test
    fun `names fit beside their covers on phones, folds and tablets, on one line on regular phones`() {
        showHub(withCovers(), withArtwork)
        for (step in with(BoxloreTestWindows) { listOf(PHONE_SMALL, PHONE, PHONE_LAND, COVER_475, UPRIGHT_BOOK, FOLD_FLAT, TABLET_PORTRAIT, TABLET, PHONE_SMALL) }) {
            compose.runOnIdle { window.value = step }
            compose.waitForIdle()
            assertTextFits("${step.widthDp}x${step.heightDp}")
            if (step == BoxloreTestWindows.PHONE) nodes(LIBRARY_LAYER_TITLE_TAG).forEach { assertEquals(1, textLayout(it).lineCount) }
        }
    }

    @Test
    fun `at the largest text names and statuses stay inside their layers`() {
        window.value = BoxloreTestWindows.PHONE_SMALL
        showHub(withCovers(), withArtwork, fontScale = 2f)
        assertTextFits("fs2")
    }

    @Test
    @Config(qualifiers = "es-w1000dp-h1000dp-mdpi")
    fun `long Spanish names at large text fit on a small phone`() {
        window.value = BoxloreTestWindows.PHONE_SMALL
        showHub(withCovers(), withArtwork, fontScale = 1.3f)
        assertTextFits("es fs1.3")
    }

    @Test
    fun `each layer stands apart from the one before it in every theme, with readable text`() {
        val schemes = listOf("violet", "emerald", "sakura", "midnight").flatMap { brand ->
            listOf(
                resolveFixedThemeColorScheme(brand, darkTheme = false, surfaceStyle = SurfaceStyles.CLASSIC_DYNAMIC),
                resolveFixedThemeColorScheme(brand, darkTheme = false, surfaceStyle = SurfaceStyles.STANDARD),
                resolveFixedThemeColorScheme(brand, darkTheme = true, surfaceStyle = SurfaceStyles.STANDARD),
                resolveFixedThemeColorScheme(brand, darkTheme = true, surfaceStyle = SurfaceStyles.AMOLED),
            )
        }
        for (scheme in schemes) {
            val hero = libraryHeroColor(scheme.primary, scheme.onPrimary)
            val layers = listOf(
                hero to scheme.onPrimary,
                scheme.tertiaryContainer to scheme.onTertiaryContainer,
                scheme.primaryContainer to scheme.onPrimaryContainer,
                scheme.surfaceContainerHigh to scheme.onSurface,
                scheme.secondaryContainer to scheme.onSecondaryContainer,
            )
            layers.zipWithNext { (above, _), (below, _) -> assertTrue("$above vs $below", above != below) }
            for ((color, text) in layers) assertTrue("contrast on $color", contrast(color, text) >= 4.5f)
            // Playlists' own pages keep their colour, with readable text.
            assertTrue(contrast(scheme.playlistsCardContainer(), scheme.onPrimaryContainer) >= 4.5f)
        }
    }

    private fun contrast(a: Color, b: Color): Float {
        val (light, dark) = listOf(a.luminance(), b.luminance()).sortedDescending()
        return (light + 0.05f) / (dark + 0.05f)
    }
}
