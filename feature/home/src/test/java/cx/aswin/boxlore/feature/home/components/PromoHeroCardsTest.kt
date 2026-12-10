package cx.aswin.boxlore.feature.home.components

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.BiasAlignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import cx.aswin.boxlore.core.catalog.campaign.CampaignHeroPosition
import cx.aswin.boxlore.core.designsystem.layout.LocalBoxloreWindowLayout
import cx.aswin.boxlore.core.designsystem.theme.BoxLoreTheme
import cx.aswin.boxlore.core.prefs.HeroCardStyle
import cx.aswin.boxlore.core.testing.BoxloreTestWindows
import cx.aswin.boxlore.feature.home.HeroPromoUi
import java.io.File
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
            val artwork = composeRule.onNodeWithTag(PromoTags.ARTWORK, useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
            val short = layout.heightDp < 480f
            assertEquals("$label: the short body's 80dp artwork", short, kotlin.math.abs(artwork.width - 80f) < 1f)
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

    @Test fun `the slide's colours come from its seed, else its artwork`() {
        val art = cx.aswin.boxlore.core.designsystem.theme.ArtworkPalette(seed = 0x112233, average = 0x445566)
        assertEquals(0xFF1E6B3A.toInt(), promoPalette(0x1E6B3A, art)?.seed)
        assertEquals(art, promoPalette(null, art))
        assertEquals(null, promoPalette(null, null))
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
        val PROMO = HeroPromoUi(
            key = "digest",
            artwork = File("hero.webp"),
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
