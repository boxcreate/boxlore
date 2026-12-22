package cx.aswin.boxlore.feature.home.components

import android.content.Context
import android.graphics.Bitmap
import android.provider.Settings
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.State
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.test.core.app.ApplicationProvider
import cx.aswin.boxlore.core.catalog.campaign.CampaignHeroPosition
import cx.aswin.boxlore.core.catalog.campaign.CampaignLoops
import cx.aswin.boxlore.feature.home.HeroPromo
import cx.aswin.boxlore.feature.home.HeroPromoArt
import cx.aswin.boxlore.feature.home.HeroPromoUi
import cx.aswin.boxlore.feature.home.campaign.CampaignWebpMotion
import cx.aswin.boxlore.feature.home.campaign.FakeAnimatedDrawable
import cx.aswin.boxlore.feature.home.campaign.LocalHomeCovered
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * The campaign slide's animated WebP on the cues the Lottie plays on ([PromoMotionRules]): it waits on
 * its first frame, plays settled on screen with Home resumed, and rests on its still with its frames let
 * go. It can't resume mid-loop, so a pause stops it on its frame and it plays again from its start.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class PromoWebpPlaybackTest {
    @get:Rule val composeRule = createComposeRule()

    private val onScreen = mutableStateOf(true)
    private val settled = mutableStateOf(false)
    private val covered = mutableStateOf(false)
    private val composed = mutableStateOf(true)
    private val lifecycleOwner = object : LifecycleOwner {
        val registry = LifecycleRegistry.createUnsafe(this).apply { currentState = Lifecycle.State.RESUMED }
        override val lifecycle: Lifecycle get() = registry
    }

    @Test fun `it waits on its first frame, plays on the slide's cues, plays again from its start after a pause and rests on its still`() {
        val drawable = FakeAnimatedDrawable()
        val promo = promo(drawable)
        render(mutableStateOf(promo))
        assertTrue("mid-swipe: it waits on its first frame", exists(PromoTags.ANIMATION))
        assertEquals(0, drawable.starts)

        change { settled.value = true }
        assertTrue("settled on screen with Home resumed: it plays", drawable.isRunning)
        assertEquals("its loops run as long as Marquee waits", 2_000L, promoPlayMillis(promo))
        change { covered.value = true }
        assertFalse("under the expanded player it stops on its frame", drawable.isRunning)
        assertFalse("which is not the end of its play", promo.plays.played)
        assertTrue(exists(PromoTags.ANIMATION))
        change { covered.value = false }
        assertTrue(drawable.isRunning)
        assertEquals("uncovered, it plays from its start", 2, drawable.starts)

        drawable.finish()
        change {}
        assertTrue("its loops are over", promo.plays.played)
        assertFalse("it rests on the still", exists(PromoTags.ANIMATION))
        assertTrue(exists(PromoTags.ARTWORK))
        assertFalse("its frames are let go", promo.ui.art.motion!!.available)
        assertEquals("nothing is left to wait for", 0L, promoPlayMillis(promo))
    }

    @Test fun `a play that leaves the screen or the composition ends on its still`() {
        settled.value = true
        val shown = mutableStateOf(promo(FakeAnimatedDrawable()))
        render(shown)
        for ((label, leave) in listOf<Pair<String, () -> Unit>>("off screen" to { onScreen.value = false }, "out of composition" to { composed.value = false })) {
            val drawable = FakeAnimatedDrawable()
            val promo = promo(drawable)
            change {
                onScreen.value = true
                composed.value = true
                shown.value = promo
            }
            assertTrue("$label: it plays", drawable.isRunning)
            change(leave)
            assertTrue("$label: its play is over", promo.plays.played)
            assertFalse("$label: stopped", drawable.isRunning)
            assertFalse("$label: its frames are let go", promo.ui.art.motion!!.available)
        }
    }

    @Test fun `an endless slide plays again whenever it is back, and Marquee waits one loop for it`() {
        settled.value = true
        val drawable = FakeAnimatedDrawable()
        val promo = promo(drawable, endless = true)
        render(mutableStateOf(promo))
        change {}
        assertEquals("one loop, not forever", 1_000L, promoPlayMillis(promo))
        for (away in listOf(onScreen, composed)) {
            assertTrue(drawable.isRunning)
            change { away.value = false }
            assertFalse("away: stopped", drawable.isRunning)
            assertFalse("which is not its end", promo.plays.played)
            change { away.value = true }
            assertTrue("back: it plays", drawable.isRunning && exists(PromoTags.ANIMATION))
        }
    }

    @Test fun `with animations off it never starts and the still is drawn`() {
        val resolver = ApplicationProvider.getApplicationContext<Context>().contentResolver
        Settings.Global.putFloat(resolver, Settings.Global.ANIMATOR_DURATION_SCALE, 0f)
        try {
            val drawable = FakeAnimatedDrawable()
            settled.value = true
            render(mutableStateOf(promo(drawable)))
            assertTrue(exists(PromoTags.ARTWORK))
            assertFalse(exists(PromoTags.ANIMATION))
            assertEquals(0, drawable.starts)
        } finally {
            Settings.Global.putFloat(resolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f)
        }
    }

    /** Makes [change], then lets the slide draw a few frames and its drawable's posted ends run. */
    private fun change(change: () -> Unit) {
        change()
        repeat(2) {
            Snapshot.sendApplyNotifications()
            repeat(3) { composeRule.mainClock.advanceTimeByFrame() }
            composeRule.waitForIdle()
        }
    }

    private fun render(promo: State<HeroPromo>) {
        composeRule.mainClock.autoAdvance = false
        composeRule.setContent {
            val shown = promo.value
            val cue = remember(shown) { PromoMotionCue(shown.plays, onScreen = { onScreen.value }, settled = { settled.value }) }
            CompositionLocalProvider(LocalLifecycleOwner provides lifecycleOwner, LocalHomeCovered provides covered.value, LocalPromoMotionCue provides cue) {
                if (composed.value) PromoArtwork(shown.ui, Modifier.size(160.dp, 90.dp))
            }
        }
        change {}
    }

    private fun exists(tag: String) = composeRule.onAllNodesWithTag(tag, useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()

    /** A slide whose art plays [drawable] as a one-second animated WebP, twice or [endless]ly. */
    private fun promo(drawable: FakeAnimatedDrawable, endless: Boolean = false) = HeroPromo(
        HeroPromoUi(
            "webp", HeroPromoArt(Bitmap.createBitmap(16, 9, Bitmap.Config.ARGB_8888).asImageBitmap(), null, webp = CampaignWebpMotion(drawable, loopMs = 1_000, endless = endless)),
            0.5f, 0.5f, null, "Year one", "boxlore's year one", null, "Watch", CampaignHeroPosition.FIRST, loops = if (endless) CampaignLoops.FOREVER else 2,
        ),
        onOpen = {},
        plays = HeroPromoPlays(endless),
    )
}
