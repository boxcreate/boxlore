package cx.aswin.boxlore.feature.history

import org.junit.Assert.assertEquals
import org.junit.Test

/** Each visit is counted once, with only what was done in it. */
class HistoryVisitTest {
    private var now = 10_000L
    private val sent = mutableListOf<Triple<Float, Int, Int>>()
    private val visit = HistoryVisit(now = { now }, send = { seconds, opened, deleted -> sent += Triple(seconds, opened, deleted) })

    @Test
    fun aVisitIsSentOnceHoweverOftenItStartsAndStops() {
        visit.trackExit()
        assertEquals("nothing to send before it starts", emptyList<Any>(), sent)

        visit.start()
        now += 2_000
        visit.start()
        visit.episodesOpened++
        visit.itemsDeleted += 2
        now += 500
        visit.trackExit()
        visit.trackExit()

        assertEquals(listOf(Triple(2.5f, 1, 2)), sent)
    }

    @Test
    fun comingBackIsAVisitOfItsOwn() {
        visit.start()
        visit.episodesOpened++
        now += 1_000
        visit.trackExit()
        now += 60_000
        visit.start()
        visit.itemsDeleted++
        now += 3_000
        visit.trackExit()

        assertEquals(listOf(Triple(1f, 1, 0), Triple(3f, 0, 1)), sent)
    }
}
