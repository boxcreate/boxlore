package cx.aswin.boxlore.feature.home.components

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.BiasAlignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.compose.LocalLifecycleOwner
import cx.aswin.boxlore.core.catalog.campaign.CampaignHeroPart
import cx.aswin.boxlore.core.catalog.campaign.CampaignHeroPosition
import cx.aswin.boxlore.core.designsystem.layout.LocalBoxloreWindowLayout
import cx.aswin.boxlore.core.designsystem.theme.ArtworkPalette
import cx.aswin.boxlore.core.designsystem.theme.ArtworkShade
import cx.aswin.boxlore.core.designsystem.theme.BoxLoreTheme
import cx.aswin.boxlore.core.prefs.HeroCardStyle
import cx.aswin.boxlore.core.prefs.HeroCoverShade
import cx.aswin.boxlore.core.testing.BoxloreTestWindows
import cx.aswin.boxlore.feature.home.HeroPromo
import cx.aswin.boxlore.feature.home.HeroPromoArt
import cx.aswin.boxlore.feature.home.HeroPromoUi
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** The campaign slide in every hero style: the parts the payload shows, one action, the scrim and the art for each card shape. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "w1000dp-h1400dp-mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class PromoHeroCardsTest {
    @get:Rule val composeRule = createComposeRule()

    private val style = mutableStateOf(HeroCardStyle.BLOCK)
    private val window = mutableStateOf(BoxloreTestWindows.PHONE)
    private val height = mutableStateOf(416f)
    private val promo = mutableStateOf(PROMO)
    private var opened = 0

    @Test fun `every style shows the payload's words and opens the page once from the card and once from its action`() {
        render()
        for (entry in HeroCardStyle.entries) {
            style.value = entry
            opened = 0
            composeRule.waitForIdle()
            composeRule.onNodeWithTag(PromoTags.card(entry)).assertExists("$entry draws no slide of its own")
            listOf(PromoTags.LABEL, PromoTags.TITLE, PromoTags.BODY, PromoTags.CTA).forEach { tag ->
                composeRule.onNodeWithTag(tag, useUnmergedTree = true).assertExists("$entry: no $tag")
            }
            val card = composeRule.onNodeWithTag(PromoTags.card(entry)).fetchSemanticsNode()
            assertEquals("$entry: the card's action is the payload's call to action", PROMO.cta, card.config.getOrNull(SemanticsActions.OnClick)?.label)
            assertEquals("$entry is a button", Role.Button, card.config.getOrNull(SemanticsProperties.Role))
            val words = card.config.getOrNull(SemanticsProperties.Text).orEmpty().map { it.text }
            assertEquals("$entry reads label, title and body as one", listOf(PROMO.label, PROMO.title, PROMO.body), words)
            composeRule.onNodeWithTag(PromoTags.card(entry)).performClick()
            assertEquals("$entry: one tap on the card", 1, opened)
            composeRule.onNodeWithTag(PromoTags.CTA, useUnmergedTree = true).performClick()
            assertEquals("$entry: one tap on the call to action", 2, opened)
        }
    }

    @Test fun `every style but Marquee draws the same card, the art across it, at full and short heights`() {
        render()
        for (entry in HeroCardStyle.entries - HeroCardStyle.MARQUEE) {
            style.value = entry
            for (h in listOf(416f, 300f, 416f)) {
                height.value = h
                composeRule.waitForIdle()
                val label = "$entry at ${h}dp"
                val card = bounds(PromoTags.card(entry))
                val art = bounds(PromoTags.ARTWORK)
                assertEquals("$label: the art fills the card's width", card.width, art.width, 1f)
                assertEquals("$label: the art fills the card's height", card.height, art.height, 1f)
                assertEquals("$label: a short card drops the body", h >= ShortHeroHeight.value, exists(PromoTags.BODY))
            }
        }
    }

    @Test fun `a short card still reads the body it drops, from full height to short and back`() {
        render()
        for (entry in HeroCardStyle.entries - HeroCardStyle.MARQUEE) {
            style.value = entry
            for (h in listOf(416f, 300f, 416f)) {
                height.value = h
                composeRule.waitForIdle()
                val short = h < ShortHeroHeight.value
                val card = composeRule.onNodeWithTag(PromoTags.card(entry)).fetchSemanticsNode()
                assertEquals("$entry at ${h}dp: the body is drawn", !short, exists(PromoTags.BODY))
                val heard = card.config.getOrNull(SemanticsProperties.ContentDescription) ?: card.config.getOrNull(SemanticsProperties.Text).orEmpty().map { it.text }
                assertEquals("$entry at ${h}dp: screen readers hear every word", listOf(PROMO.label, PROMO.title, PROMO.body), heard)
            }
        }
    }

    @Test fun `the payload's parts decide what each style draws, and the card still names and opens them all`() {
        val looks = listOf(
            CampaignHeroPart.ALL,
            CampaignHeroPart.ALL - CampaignHeroPart.BUTTON,
            CampaignHeroPart.ALL - CampaignHeroPart.SCRIM,
            setOf(CampaignHeroPart.TITLE, CampaignHeroPart.BUTTON),
            setOf(CampaignHeroPart.BUTTON),
            setOf(CampaignHeroPart.SCRIM),
            emptySet(),
        )
        render()
        for (entry in HeroCardStyle.entries) {
            style.value = entry
            for (parts in looks) {
                promo.value = PROMO.copy(show = parts)
                opened = 0
                composeRule.waitForIdle()
                val label = "$entry with $parts"
                assertEquals("$label: label", CampaignHeroPart.LABEL in parts, exists(PromoTags.LABEL))
                assertEquals("$label: title", CampaignHeroPart.TITLE in parts, exists(PromoTags.TITLE))
                assertEquals("$label: body", CampaignHeroPart.BODY in parts, exists(PromoTags.BODY))
                assertEquals("$label: button", CampaignHeroPart.BUTTON in parts, exists(PromoTags.CTA))
                val card = composeRule.onNodeWithTag(PromoTags.card(entry)).fetchSemanticsNode()
                assertEquals("$label: the card's action is the payload's call to action", PROMO.cta, card.config.getOrNull(SemanticsActions.OnClick)?.label)
                val heard = card.config.getOrNull(SemanticsProperties.ContentDescription) ?: card.config.getOrNull(SemanticsProperties.Text).orEmpty().map { it.text }
                assertEquals("$label: screen readers hear every word", listOf(PROMO.label, PROMO.title, PROMO.body), heard)
                composeRule.onNodeWithTag(PromoTags.card(entry)).performClick()
                assertEquals("$label: one tap on the card", 1, opened)
            }
        }
    }

    @Test fun `the scrim darkens the card's foot only when the payload shows it`() {
        render()
        for (entry in listOf(HeroCardStyle.COVER, HeroCardStyle.MARQUEE)) {
            style.value = entry
            for (parts in listOf(setOf(CampaignHeroPart.TITLE, CampaignHeroPart.SCRIM), setOf(CampaignHeroPart.TITLE), setOf(CampaignHeroPart.SCRIM), emptySet())) {
                promo.value = PROMO.copy(show = parts)
                composeRule.waitForIdle()
                val image = composeRule.onNodeWithTag(PromoTags.card(entry)).captureToImage().toPixelMap()
                val foot = image[image.width / 2, image.height - 12]
                val red = foot.red > 0.8f && foot.green < 0.2f && foot.blue < 0.2f
                assertEquals("$entry with $parts: the art shows bare at the foot ($foot)", CampaignHeroPart.SCRIM !in parts, red)
            }
        }
    }

    @Test fun `the card draws the wide art while the window makes it wide, and the main art again after, keeping its parts`() {
        promo.value = PROMO.copy(art = HeroPromoArt(solidArt(Color.Red, 64, 80), palette = null, wide = solidArt(Color.Blue, 128, 64)))
        render(heroHeight = true)
        for (entry in listOf(HeroCardStyle.COVER, HeroCardStyle.HALO, HeroCardStyle.MARQUEE)) {
            style.value = entry
            // Both sides of the tablet gates (600dp wide, 480dp tall) and of the short-window height, each way.
            val windows = listOf(
                BoxloreTestWindows.PHONE,
                BoxloreTestWindows.PHONE_LAND,
                BoxloreTestWindows.PHONE,
                BoxloreTestWindows.SPLIT_HALF,
                BoxloreTestWindows.W599_H900,
                BoxloreTestWindows.W600_H900,
                BoxloreTestWindows.W599_H900,
                BoxloreTestWindows.GATE_599x479,
                BoxloreTestWindows.GATE_600x480,
                BoxloreTestWindows.GATE_599x479,
                BoxloreTestWindows.W900_H479,
                BoxloreTestWindows.W900_H480,
                BoxloreTestWindows.PHONE_LAND,
                BoxloreTestWindows.PHONE,
            )
            val drawn = mutableSetOf<Boolean>()
            for (layout in windows) {
                window.value = layout
                opened = 0
                composeRule.waitForIdle()
                val label = "$entry at ${layout.widthDp}x${layout.heightDp}"
                val card = bounds(PromoTags.card(entry))
                val wide = prefersWideArt(card.width, card.height, 64, 80, 128, 64)
                drawn += wide
                assertEquals("$label (${card.width}x${card.height}): the wide art", wide, exists(PromoTags.WIDE_ARTWORK))
                assertEquals("$label: the main art", !wide, exists(PromoTags.ARTWORK))
                assertTrue("$label: the title stays", exists(PromoTags.TITLE))
                assertTrue("$label: the call to action is 48dp or more", bounds(PromoTags.CTA).height >= 48f - 0.5f)
                composeRule.onNodeWithTag(PromoTags.card(entry)).performClick()
                assertEquals("$label: one tap opens the page once", 1, opened)
            }
            assertEquals("$entry: both arts were drawn along the way", setOf(true, false), drawn)
        }
    }

    @Test fun `the wide art draws only when its shape is nearer the card's`() {
        assertFalse("a portrait phone card keeps the main art", prefersWideArt(320f, 416f, 1080, 1350, 1600, 800))
        assertTrue("a short window's card takes the wide art", prefersWideArt(420f, 260f, 1080, 1350, 1600, 800))
        assertTrue("Marquee on a sideways phone takes the wide art", prefersWideArt(915f, 330f, 1080, 1350, 1600, 800))
        assertFalse("a tie keeps the main art", prefersWideArt(100f, 100f, 100, 200, 200, 100))
        assertFalse("an unmeasured card keeps the main art", prefersWideArt(0f, 416f, 1080, 1350, 1600, 800))
    }

    @Test fun `the focus point moves every crop`() {
        assertEquals(BiasAlignment(0f, 0f), promoAlignment(0.5f, 0.5f))
        assertEquals(BiasAlignment(-1f, 1f), promoAlignment(0f, 1f))
        assertEquals(BiasAlignment(0.5f, -0.5f), promoAlignment(0.75f, 0.25f))
        assertEquals("out-of-range focus stays inside the art", BiasAlignment(1f, -1f), promoAlignment(3f, -2f))
    }

    @Test fun `the slide's colours come from its seed, else its artwork in Artwork colours`() {
        val art = ArtworkPalette(seed = 0x112233, average = 0x445566)
        assertEquals(0xFF1E6B3A.toInt(), promoPalette(0x1E6B3A, art)?.seed)
        assertEquals(art, promoPalette(null, art))
        assertEquals(null, promoPalette(null, null))
        val unseeded = PROMO.copy(seed = null, art = HeroPromoArt(PROMO.art.image, art))
        assertEquals("Artwork colours read the art", art, promoPalette(unseeded, HeroCoverShade.ARTWORK))
        assertEquals("App theme colours ignore it", null, promoPalette(unseeded, HeroCoverShade.THEME))
        assertEquals("a seed counts in every choice", 0xFF1E6B3A.toInt(), promoPalette(PROMO, HeroCoverShade.DARK)?.seed)
        val seeded = ArtworkShade.fromColor(Color(0xFF1E6B3A))
        for (mode in listOf(HeroCoverShade.DARK, HeroCoverShade.THEME, HeroCoverShade.ARTWORK)) {
            assertEquals("$mode: the seed colours the scrim and button", seeded, promoShade(PROMO, mode, Color.Magenta))
        }
        assertEquals("without a seed, Dark stays neutral", ArtworkShade.Neutral, promoShade(unseeded, HeroCoverShade.DARK, Color.Magenta))
    }

    @Test fun `every style draws the slide's art on its first frame`() {
        composeRule.mainClock.autoAdvance = false
        render()
        for (entry in HeroCardStyle.entries) {
            style.value = entry
            composeRule.waitForIdle()
            val art = composeRule.onNodeWithTag(PromoTags.ARTWORK, useUnmergedTree = true).captureToImage().toPixelMap()
            val pixel = art[art.width / 2, art.height / 8]
            assertTrue("$entry: the art is drawn at once ($pixel)", pixel.red > 0.8f && pixel.green < 0.2f && pixel.blue < 0.2f)
        }
    }

    @Test fun `the slide reports shown once, and only while it is placed on screen with Home resumed`() {
        val owner = object : LifecycleOwner {
            val registry = LifecycleRegistry.createUnsafe(this).apply { currentState = Lifecycle.State.STARTED }
            override val lifecycle: Lifecycle get() = registry
        }
        val placed = mutableStateOf(false)
        val offset = mutableStateOf(400.dp)
        var shown = 0
        val promo = HeroPromo(PROMO, onOpen = {}, onShown = { shown++ })
        composeRule.setContent {
            CompositionLocalProvider(LocalLifecycleOwner provides owner) {
                var onScreen by remember { mutableStateOf(false) }
                ReportPromoShown(promo) { onScreen }
                // A hero that composes its card but may leave it unplaced, or place it outside its 320dp row.
                Layout(
                    content = { Box(Modifier.offset { IntOffset(offset.value.roundToPx(), 0) }.size(100.dp).onScreenChanged { onScreen = it }) },
                    modifier = Modifier.size(320.dp, 200.dp),
                ) { measurables, constraints ->
                    val card = measurables.single().measure(constraints)
                    layout(constraints.maxWidth, constraints.maxHeight) { if (placed.value) card.place(0, 0) }
                }
            }
        }
        composeRule.waitForIdle()
        owner.registry.currentState = Lifecycle.State.RESUMED
        composeRule.waitForIdle()
        assertEquals("composed but unplaced", 0, shown)
        placed.value = true
        composeRule.waitForIdle()
        assertEquals("placed outside the row", 0, shown)
        owner.registry.currentState = Lifecycle.State.STARTED
        offset.value = 0.dp
        composeRule.waitForIdle()
        assertEquals("on screen with Home only started", 0, shown)
        owner.registry.currentState = Lifecycle.State.RESUMED
        composeRule.waitForIdle()
        assertEquals("on screen with Home resumed", 1, shown)
        offset.value = 400.dp
        composeRule.waitForIdle()
        offset.value = 0.dp
        composeRule.waitForIdle()
        assertEquals("once per showing", 1, shown)
    }

    private fun bounds(tag: String) = composeRule.onNodeWithTag(tag, useUnmergedTree = true).fetchSemanticsNode().boundsInRoot

    private fun exists(tag: String) = composeRule.onAllNodesWithTag(tag, useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()

    private fun render(heroHeight: Boolean = false) {
        composeRule.setContent {
            CompositionLocalProvider(LocalBoxloreWindowLayout provides window.value) {
                BoxLoreTheme(dynamicColor = false) {
                    val h = if (heroHeight) homeHeroHeight() else height.value.dp
                    Box(Modifier.size(320.dp, h)) {
                        PromoHeroCard(style.value, promo.value, onOpen = { opened++ })
                    }
                }
            }
        }
        composeRule.waitForIdle()
    }

    private companion object {
        fun solidArt(color: Color, width: Int = 64, height: Int = 64): ImageBitmap = ImageBitmap(width, height).also { image ->
            Canvas(image).drawRect(0f, 0f, width.toFloat(), height.toFloat(), Paint().apply { this.color = color })
        }

        val PROMO = HeroPromoUi(
            key = "digest",
            art = HeroPromoArt(solidArt(Color.Red), palette = null),
            focusX = 0.5f,
            focusY = 0.45f,
            seed = 0x1E6B3A,
            label = "Cricket season",
            title = "Podcasts for cricket season",
            body = "Hear the shows fans love this season.",
            cta = "See the picks",
            position = CampaignHeroPosition.FIRST,
        )
    }
}
