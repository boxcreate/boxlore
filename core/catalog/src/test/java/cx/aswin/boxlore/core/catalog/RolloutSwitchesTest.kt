package cx.aswin.boxlore.core.catalog

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RolloutSwitchesTest {
    @Test
    fun withoutTheAppsWiringFeedFirstIsOffAndEveryJobRuns() {
        val switches = RolloutSwitches()

        assertFalse(switches.feedFirst())
        assertFalse(switches.homeServerRows())
        assertTrue(switches.upgradeRepair())
        assertTrue(switches.addressCheck())
    }

    @Test
    fun eachSwitchIsReadThroughItsOwnLambda() {
        var feedFirst = false
        val switches = RolloutSwitches(feedFirst = { feedFirst })

        feedFirst = true

        assertTrue(switches.feedFirst())
        assertTrue(switches.upgradeRepair())
        assertTrue(switches.addressCheck())
    }
}
