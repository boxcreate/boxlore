package cx.aswin.boxlore.feature.home.components

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** When the campaign slide's animation plays, when the still shows instead, and that it plays once. */
class PromoHeroMotionTest {
    @Test fun `it plays only on screen, settled and with Home resumed`() {
        assertTrue(PromoMotionRules.plays(onScreen = true, settled = true, resumed = true))
        assertFalse("off screen", PromoMotionRules.plays(onScreen = false, settled = true, resumed = true))
        assertFalse("mid-swipe", PromoMotionRules.plays(onScreen = true, settled = false, resumed = true))
        assertFalse("in the background or under another screen", PromoMotionRules.plays(onScreen = true, settled = true, resumed = false))
    }

    @Test fun `the animation draws from its first play to its end, never with motion off or once played`() {
        assertFalse("waiting: the still", PromoMotionRules.drawsAnimation(hasAnimation = true, motionAllowed = true, played = false, started = false, playing = false))
        assertTrue("playing", PromoMotionRules.drawsAnimation(hasAnimation = true, motionAllowed = true, played = false, started = false, playing = true))
        assertTrue("paused mid-swipe after starting", PromoMotionRules.drawsAnimation(hasAnimation = true, motionAllowed = true, played = false, started = true, playing = false))
        assertFalse("played: the still", PromoMotionRules.drawsAnimation(hasAnimation = true, motionAllowed = true, played = true, started = true, playing = true))
        assertFalse("animations off", PromoMotionRules.drawsAnimation(hasAnimation = true, motionAllowed = false, played = false, started = false, playing = true))
        assertFalse("no animation", PromoMotionRules.drawsAnimation(hasAnimation = false, motionAllowed = true, played = false, started = false, playing = true))
    }

    @Test fun `a started play that leaves the screen is over, a settled peek has left and a swiped card has not`() {
        assertTrue(PromoMotionRules.ends(started = true, onScreen = false))
        assertFalse("pausing in place", PromoMotionRules.ends(started = true, onScreen = true))
        assertFalse("never started", PromoMotionRules.ends(started = false, onScreen = false))
        assertTrue(PromoMotionRules.isMainCard(size = 300f, maxSize = 300f))
        assertFalse("peeking", PromoMotionRules.isMainCard(size = 60f, maxSize = 300f))
        assertFalse("not laid out", PromoMotionRules.isMainCard(size = 0f, maxSize = 0f))
        assertTrue("shrunk mid-swipe: still on screen", PromoMotionRules.onScreenInCarousel(size = 200f, maxSize = 300f, rowMoving = true))
        assertFalse("settled as a peek: left", PromoMotionRules.onScreenInCarousel(size = 60f, maxSize = 300f, rowMoving = false))
        assertFalse("slid out of the row", PromoMotionRules.onScreenInCarousel(size = 0f, maxSize = 300f, rowMoving = true))
    }

    @Test fun `a finished play stays finished`() {
        val plays = HeroPromoPlays()
        assertFalse(plays.played)
        plays.finish()
        plays.finish()
        assertTrue(plays.played)
    }
}
