package cx.aswin.boxlore.feature.onboarding

import cx.aswin.boxlore.core.designsystem.component.PageMove
import org.junit.Assert.assertEquals
import org.junit.Test

class OnboardingTrailTest {
    @Test
    fun `new steps come next and steps already seen are a way back`() {
        val trail = OnboardingTrail()
        fun go(step: OnboardingStep) = trail.moveTo(step)
        go(OnboardingStep.WELCOME)
        assertEquals(PageMove.NEXT, go(OnboardingStep.AI_ONBOARDING))
        // Search sits before the chat in the enum, but it opened from it.
        assertEquals(PageMove.NEXT, go(OnboardingStep.SEARCH))
        assertEquals(PageMove.PREVIOUS, go(OnboardingStep.AI_ONBOARDING))
        assertEquals("a step gone back from is new again", PageMove.NEXT, go(OnboardingStep.SEARCH))
        assertEquals("back can skip steps", PageMove.PREVIOUS, go(OnboardingStep.WELCOME))
    }
}
