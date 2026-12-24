package cx.aswin.boxlore.feature.settings.pages

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.material3.Button
import androidx.compose.material3.Text
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.click
import androidx.compose.ui.test.isToggleable
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import cx.aswin.boxlore.core.designsystem.layout.LocalBoxloreWindowLayout
import cx.aswin.boxlore.core.designsystem.theme.BoxLoreTheme
import cx.aswin.boxlore.core.prefs.DiscoverySection
import cx.aswin.boxlore.core.prefs.DiscoverySections
import cx.aswin.boxlore.core.prefs.FullPlayerStyle
import cx.aswin.boxlore.core.prefs.HeroCardStyle
import cx.aswin.boxlore.core.prefs.HeroCoverShade
import cx.aswin.boxlore.core.prefs.HeroTideProgress
import cx.aswin.boxlore.core.prefs.OpenAppTo
import cx.aswin.boxlore.core.prefs.WidgetAppearance
import cx.aswin.boxlore.core.prefs.WidgetShowsArtwork
import cx.aswin.boxlore.core.testing.BoxloreTestWindows
import cx.aswin.boxlore.feature.settings.R
import cx.aswin.boxlore.feature.settings.text
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "w400dp-h1600dp-mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class AppearancePagesTest {
    @get:Rule val compose = createComposeRule()

    private val baseState = AppearanceUiState(currentThemeConfig = "system", isDynamicColorEnabled = false, currentThemeBrand = "violet", currentSurfaceStyle = "classic_dynamic", heroCardStyle = HeroCardStyle.BLOCK)
    private val state = mutableStateOf(baseState)
    private val styles = mutableListOf<String>()
    private val shades = mutableListOf<String>()
    private var previewButtonClicks = 0

    private val actions = AppearanceActions(
        {},
        {},
        {},
        {},
        onSetHeroCardStyle = { style ->
            styles += style
            state.value = state.value.copy(heroCardStyle = style)
        },
        onSetHeroCoverShade = { shades += it },
        onSetHeroTideProgress = { rings += it },
    )
    private val rings = mutableListOf<String>()

    /** A stand-in for Home's cards, with a button that must never receive a preview's taps. */
    private val fakePreview: AppearanceHeroPreview = { style, _, collection, modifier ->
        Box(modifier) {
            Button(onClick = { previewButtonClicks++ }) { Text(if (collection) "$style collection" else style) }
        }
    }

    @Test
    fun `on tablets the Navigation page says when bar style and blur apply, and the picked style stays`() {
        val window = mutableStateOf(BoxloreTestWindows.PHONE)
        val navActions = actions.copy(onSetNavigationStyle = { state.value = state.value.copy(currentNavigationStyle = it) })
        compose.setContent {
            CompositionLocalProvider(LocalBoxloreWindowLayout provides window.value) {
                BoxLoreTheme(dynamicColor = false) { AppearanceNavigationPage(state.value, navActions, onBack = {}) }
            }
        }
        val note = text(R.string.settings_navigation_tablet_note)
        compose.onNodeWithText(note).assertDoesNotExist()
        compose.onNodeWithText("Classic").performClick()
        val picked = state.value.currentNavigationStyle
        for ((size, tablet) in listOf(BoxloreTestWindows.TABLET to true, BoxloreTestWindows.PHONE to false, BoxloreTestWindows.TABLET to true)) {
            compose.runOnIdle { window.value = size }
            compose.waitForIdle()
            compose.onNodeWithText(note).apply { if (tablet) assertExists() else assertDoesNotExist() }
            assertEquals(picked, state.value.currentNavigationStyle)
            compose.onNodeWithText("Classic").assertIsSelected()
        }
    }

    @Test
    fun `overview rows summarise each page and open it`() {
        val opened = mutableListOf<AppearanceSection>()
        state.value = baseState.copy(heroCardStyle = HeroCardStyle.COVER, heroCoverShade = HeroCoverShade.THEME, currentOpenAppTo = OpenAppTo.DOWNLOADS)
        compose.setContent {
            BoxLoreTheme(dynamicColor = false) {
                AppearanceSettingsPage(state.value, actions, onBack = {}, onOpenSection = { opened += it })
            }
        }
        compose.onNodeWithText("Display mode").assertExists()
        verifyRows(opened)
    }

    @Test
    fun `Show pages row names the episode list choice and opens its page`() {
        val opened = mutableListOf<AppearanceSection>()
        compose.setContent {
            BoxLoreTheme(dynamicColor = false) {
                AppearanceSettingsPage(state.value, actions, onBack = {}, onOpenSection = { opened += it })
            }
        }
        compose.onNodeWithText("Full episode rows").assertExists()
        compose.onNodeWithText("Show pages").performScrollTo().performClick()
        assertEquals(listOf(AppearanceSection.ShowPages), opened)
        compose.runOnIdle { state.value = state.value.copy(episodeTitlesOnly = true) }
        compose.onNodeWithText("Episode titles only").assertExists()
        compose.onNodeWithText("Full episode rows").assertDoesNotExist()
    }

    @Test
    fun `Show pages switch turns episode titles only on and off`() {
        val set = mutableListOf<Boolean>()
        val pageActions = actions.copy(onSetEpisodeTitlesOnly = {
            set += it
            state.value = state.value.copy(episodeTitlesOnly = it)
        })
        compose.setContent {
            BoxLoreTheme(dynamicColor = false) { AppearanceShowPagesPage(state.value, pageActions, onBack = {}) }
        }
        compose.onNodeWithText("Episode lists").assertExists()
        compose.onNodeWithText("Short rows with each episode’s title, date, length and play button").assertExists()
        compose.onNode(isToggleable()).assertIsOff()
        compose.onNodeWithText("Episode titles only").performClick()
        compose.onNode(isToggleable()).assertIsOn()
        compose.onNodeWithText("Episode titles only").performClick()
        compose.onNode(isToggleable()).assertIsOff()
        assertEquals(listOf(true, false), set)
        assertEquals("Full episode rows", showPagesSummary(state.value).text())
    }

    @Test
    fun `theme and colors also offers display mode above the looks`() {
        compose.setContent {
            BoxLoreTheme(dynamicColor = false) {
                AppearanceThemePage(state.value, actions, onBack = {}, onEditCustomTheme = {})
            }
        }
        compose.onNodeWithText("Display mode").assertExists()
        compose.onNodeWithText("boxlore classic").assertIsSelected()
    }

    private fun verifyRows(opened: MutableList<AppearanceSection>) {
        compose.onNodeWithContentDescription("Preview of Cover hero cards").assertDoesNotExist()
        compose.onNodeWithText("Cover hero cards, app theme shade").assertExists()
        compose.onNodeWithText("Floating bar · starts on Downloads").assertExists()
        compose.onNodeWithText("Home").performClick()
        compose.onNodeWithText("Text").performScrollTo().performClick()
        assertEquals(listOf(AppearanceSection.Home, AppearanceSection.Text), opened)
    }

    @Test
    fun `hero style tiles select a style, cover adds its shade, and previews take no taps`() {
        compose.setContent {
            BoxLoreTheme(dynamicColor = false) {
                AppearanceHomePage(state.value, actions, heroPreview = fakePreview, onBack = {})
            }
        }
        compose.onNodeWithText("Block look").assertExists()
        compose.onNodeWithText("Block").assertIsSelected()
        compose.onNodeWithText("Shade behind text").assertDoesNotExist()
        // Block takes the colour choice too, as its card color; never picked, it keeps the app theme.
        compose.onNodeWithText("Card color").assertExists()
        compose.onNodeWithContentDescription("Preview of Block hero cards").performTouchInput { click(center) }
        assertEquals(0, previewButtonClicks)

        compose.onNodeWithText("Cover").assertIsNotSelected().performClick()
        assertEquals(listOf(HeroCardStyle.COVER), styles)
        compose.onNodeWithText("Cover").assertIsSelected()
        compose.onNodeWithText("Dark").performScrollTo().performClick()
        assertEquals(listOf(HeroCoverShade.DARK), shades)

        // Duotone takes the same colours under its own name.
        compose.onNodeWithText("Duotone").performScrollTo().performClick()
        assertEquals(listOf(HeroCardStyle.COVER, HeroCardStyle.DUOTONE), styles)
        compose.onNodeWithText("Shade behind text").assertDoesNotExist()
        compose.onNodeWithText("Duotone colors").assertExists()

        // Halo calls the same choice its card color.
        compose.onNodeWithText("Halo").performScrollTo().performClick()
        assertEquals(listOf(HeroCardStyle.COVER, HeroCardStyle.DUOTONE, HeroCardStyle.HALO), styles)
        compose.onNodeWithText("Duotone colors").assertDoesNotExist()
        compose.onNodeWithText("Card color").assertExists()

        compose.onNodeWithText("Progress line").assertDoesNotExist()

        // Tide takes the same card color, plus its line's shape.
        compose.onNodeWithText("Tide").performScrollTo().performClick()
        assertEquals(listOf(HeroCardStyle.COVER, HeroCardStyle.DUOTONE, HeroCardStyle.HALO, HeroCardStyle.TIDE), styles)
        compose.onNodeWithText("Card color").assertExists()
        compose.onNodeWithText("Progress line").assertExists()
        compose.onNodeWithText("Smooth").performScrollTo().performClick()
        assertEquals(listOf(HeroTideProgress.CIRCLE), rings)

        // Marquee shades its cover like Cover does.
        compose.onNodeWithText("Marquee").performScrollTo().performClick()
        assertEquals(HeroCardStyle.MARQUEE, styles.last())
        compose.onNodeWithText("Shade behind text").assertExists()

        for ((name, style) in listOf("Headline" to HeroCardStyle.HEADLINE, "Big Play" to HeroCardStyle.BIG_PLAY, "Shapes" to HeroCardStyle.SHAPES)) {
            compose.onNodeWithText(name).performScrollTo().performClick()
            assertEquals(style, styles.last())
            compose.onNodeWithText("Card color").assertExists()
        }
        assertEquals("Buttons drawn inside previews never react", 0, previewButtonClicks)
    }

    @Test
    fun `the style page keeps its pick and place while its grid changes columns, and Marquee stays saved on tablets`() {
        val phone = BoxloreTestWindows.PHONE to 1f
        val window = mutableStateOf(phone)
        compose.setContent {
            val (layout, fontScale) = window.value
            CompositionLocalProvider(LocalBoxloreWindowLayout provides layout, LocalDensity provides Density(1f, fontScale)) {
                BoxLoreTheme(dynamicColor = false) {
                    Box(Modifier.requiredSize(layout.widthDp.dp, 600.dp)) { AppearanceHomePage(state.value, actions, heroPreview = fakePreview, onBack = {}) }
                }
            }
        }
        val scrolled = { compose.onNode(SemanticsMatcher.keyIsDefined(SemanticsProperties.VerticalScrollAxisRange)).fetchSemanticsNode().config[SemanticsProperties.VerticalScrollAxisRange].value() }
        compose.onNodeWithText("Marquee").performScrollTo().performClick()
        compose.onNodeWithText("Shapes").performScrollTo()
        assertTrue("the page scrolls", scrolled() > 0f)
        for ((layout, fontScale) in listOf(BoxloreTestWindows.PHONE to 2f, phone, BoxloreTestWindows.TABLET to 1f, phone)) {
            compose.runOnIdle { window.value = layout to fontScale }
            compose.waitForIdle()
            val label = "${layout.widthDp}dp at ${fontScale}x"
            assertTrue("$label: the page jumped to its top", scrolled() > 0f)
            compose.onNodeWithText("Marquee").assertIsSelected()
            // Tablets show Cover cards for Marquee, without changing what is saved.
            compose.onNodeWithContentDescription("Preview of ${if (layout.usesTabletLayout) "Cover" else "Marquee"} hero cards").assertExists()
            assertEquals(label, HeroCardStyle.MARQUEE, state.value.heroCardStyle)
        }
        assertEquals("only the tap picked a style", listOf(HeroCardStyle.MARQUEE), styles)
        compose.onNodeWithText("Shapes").performScrollTo().performClick()
        assertEquals(HeroCardStyle.SHAPES, state.value.heroCardStyle)
    }

    @Test
    fun `summary names the duotone, halo and tide colours`() {
        assertEquals("Duotone hero cards, black and white", appearanceSummary(baseState.copy(heroCardStyle = HeroCardStyle.DUOTONE, heroCoverShade = HeroCoverShade.DARK)).home.text())
        assertEquals("Duotone hero cards, artwork tones", appearanceSummary(baseState.copy(heroCardStyle = HeroCardStyle.DUOTONE)).home.text())
        assertEquals("Halo hero cards, artwork color", appearanceSummary(baseState.copy(heroCardStyle = HeroCardStyle.HALO)).home.text())
        assertEquals("Halo hero cards, dark cards", appearanceSummary(baseState.copy(heroCardStyle = HeroCardStyle.HALO, heroCoverShade = HeroCoverShade.DARK)).home.text())
        assertEquals("Tide hero cards, app theme color", appearanceSummary(baseState.copy(heroCardStyle = HeroCardStyle.TIDE, heroCoverShade = HeroCoverShade.THEME)).home.text())
        assertEquals("Marquee hero cards, dark shade", appearanceSummary(baseState.copy(heroCardStyle = HeroCardStyle.MARQUEE, heroCoverShade = HeroCoverShade.DARK)).home.text())
    }

    @Test
    fun `summary names the look, letters and player choices`() {
        val summary = appearanceSummary(baseState.copy(artworkColorsEnabled = false, fullPlayerStyle = FullPlayerStyle.BUNPOD, miniPlayerSeekButtonsEnabled = true, currentFontRoundness = "crisp"))
        assertEquals("boxlore classic", summary.theme.text())
        assertEquals("Block hero cards, app theme color", summary.home.text())
        assertEquals("Block hero cards, dark cards", appearanceSummary(baseState.copy(heroCoverShade = HeroCoverShade.DARK)).home.text())
        assertEquals("Block hero cards, artwork color", appearanceSummary(baseState.copy(heroCoverShade = HeroCoverShade.ARTWORK)).home.text())
        assertEquals("bunpod · seek buttons on", summary.player.text())
        assertEquals("Crisp letters", summary.text.text())
        assertEquals("App theme colors · whole covers", summary.widgets.text())
        assertEquals(
            "System colors · shapes",
            appearanceSummary(baseState.copy(currentWidgetAppearance = WidgetAppearance.SYSTEM, currentWidgetShowsArtwork = WidgetShowsArtwork.SHAPES)).widgets.text(),
        )
        assertEquals("boxlore classic · artwork colors on", appearanceSummary(baseState).theme.text())
        // Listeners who never picked see Cover on the Artwork shade.
        val unpicked = AppearanceUiState(currentThemeConfig = "system", isDynamicColorEnabled = false, currentThemeBrand = "violet", currentSurfaceStyle = "classic_dynamic")
        assertEquals("Cover hero cards, artwork shade", appearanceSummary(unpicked).home.text())
    }

    @Test
    fun `Home page links to LeaveMeAlone instead of holding the switches`() {
        var opened = 0
        compose.setContent {
            BoxLoreTheme(dynamicColor = false) { AppearanceHomePage(state.value, actions, heroPreview = null, onBack = {}, onOpenRecommendations = { opened++ }) }
        }
        compose.onNodeWithText("Picked for you").assertDoesNotExist()
        compose.onNodeWithText("Turn off recommendations across the app", substring = true).assertExists()
        compose.onNodeWithText("LeaveMeAlone").performScrollTo().performClick()
        assertEquals(1, opened)
    }

    @Test
    fun `LeaveMeAlone lists every section and each switch sets only its own`() {
        val set = mutableListOf<Pair<DiscoverySection, Boolean>>()
        val sections = mutableStateOf(DiscoverySections(becauseYouLike = false))
        compose.setContent {
            BoxLoreTheme(dynamicColor = false) {
                RecommendationsSettingsPage(sections.value, onSet = { section, on ->
                    set += section to on
                    sections.value = sections.value.with(section, on)
                }, onBack = {})
            }
        }
        compose.onNodeWithText("On Home").assertExists()
        compose.onNodeWithText("On episode pages").performScrollTo()
        listOf("The Brief", "Picked for you", "Because you like", "Time-of-day picks", "Try these episodes").forEach { title ->
            compose.onNodeWithText(title).performScrollTo().performClick()
        }
        assertEquals(
            listOf(
                DiscoverySection.DAILY_BRIEF to false,
                DiscoverySection.PICKED_FOR_YOU to false,
                DiscoverySection.BECAUSE_YOU_LIKE to true,
                DiscoverySection.CURATED_ROWS to false,
                DiscoverySection.MORE_LIKE_THIS to false,
            ),
            set,
        )
        assertEquals(DiscoverySections(dailyBrief = false, pickedForYou = false, curatedRows = false, moreLikeThis = false), sections.value)
    }

    @Test
    fun `Explore's opening tab choice shows only while Explore has For you`() {
        state.value = baseState
        compose.setContent {
            BoxLoreTheme(dynamicColor = false) { AppearanceNavigationPage(state.value, actions, onBack = {}) }
        }
        compose.onNodeWithText("Explore opens to").assertExists()
        compose.runOnIdle { state.value = baseState.copy(discoverySections = DiscoverySections(pickedForYou = false)) }
        compose.onNodeWithText("Explore opens to").assertDoesNotExist()
        compose.onNodeWithText("Subscriptions opens to").assertExists()
    }

    @Test
    fun `Library opens LeaveMeAlone`() {
        var opened = 0
        compose.setContent {
            BoxLoreTheme(dynamicColor = false) {
                LibrarySettingsPage(
                    discoveryPreferences = LibraryDiscoveryPreferences("us", listOf("en"), {}, {}),
                    onAddRssClick = {},
                    onBack = {},
                    onOpenRecommendations = { opened++ },
                )
            }
        }
        compose.onNodeWithText("LeaveMeAlone").performScrollTo().performClick()
        assertEquals(1, opened)
    }
}
