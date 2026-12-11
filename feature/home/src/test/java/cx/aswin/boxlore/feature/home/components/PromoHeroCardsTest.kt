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
import cx.aswin.boxlore.core.catalog.campaign.CampaignHeroPosition
import cx.aswin.boxlore.core.designsystem.layout.LocalBoxloreWindowLayout
import cx.aswin.boxlore.core.designsystem.theme.ArtworkPalette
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

/** The campaign slide in every hero style: the payload's words, one action, and the styles' own layout swaps. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "w1000dp-h1400dp-mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class PromoHeroCardsTest {
    @get:Rule val composeRule = createComposeRule()

    private val style = mutableStateOf(HeroCardStyle.BLOCK)
    private val window = mutableStateOf(BoxloreTestWindows.PHONE)
    private val height = mutableStateOf(416f)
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

    @Test fun `Halo shows the Cover slide below the short hero height and its own above, in both directions`() {
        style.value = HeroCardStyle.HALO
        render()
        for (h in listOf(416f, 300f, 416f, 300f)) {
            height.value = h
            composeRule.waitForIdle()
            val short = h < ShortHeroHeight.value
            assertEquals("$h: Halo's ring", !short, exists(PromoTags.card(HeroCardStyle.HALO)))
            assertEquals("$h: the Cover slide", short, exists(PromoTags.card(HeroCardStyle.COVER)))
            assertFalse("$h: a short card drops the body", short && exists(PromoTags.BODY))
        }
    }

    @Test fun `Block switches to its short body in short windows and back, as its podcast card does`() {
        style.value = HeroCardStyle.BLOCK
        render(heroHeight = true)
        for (layout in listOf(BoxloreTestWindows.PHONE, BoxloreTestWindows.PHONE_LAND, BoxloreTestWindows.SPLIT_HALF, BoxloreTestWindows.PHONE)) {
            window.value = layout
            composeRule.waitForIdle()
            val label = "${layout.widthDp}x${layout.heightDp}"
            val short = layout.heightDp < 480f
            // The short body keeps the label and title beside the artwork and drops the body.
            assertEquals("$label: the short body", short, !exists(PromoTags.BODY))
            assertTrue("$label: the artwork shows", exists(PromoTags.ARTWORK))
            val cta = composeRule.onNodeWithTag(PromoTags.CTA, useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
            assertTrue("$label: the call to action is ${cta.height}dp tall", cta.height >= 48f - 0.5f)
        }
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

    private fun exists(tag: String) = composeRule.onAllNodesWithTag(tag, useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()

    private fun render(heroHeight: Boolean = false) {
        composeRule.setContent {
            CompositionLocalProvider(LocalBoxloreWindowLayout provides window.value) {
                BoxLoreTheme(dynamicColor = false) {
                    val h = if (heroHeight) homeHeroHeight() else height.value.dp
                    Box(Modifier.size(320.dp, h)) {
                        PromoHeroCard(style.value, PROMO, onOpen = { opened++ })
                    }
                }
            }
        }
        composeRule.waitForIdle()
    }

    private companion object {
        fun solidArt(color: Color): ImageBitmap = ImageBitmap(64, 64).also { image ->
            Canvas(image).drawRect(0f, 0f, 64f, 64f, Paint().apply { this.color = color })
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
