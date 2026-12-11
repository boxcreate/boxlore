package cx.aswin.boxlore.navigation

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PushTargetRouteAllowlistTest {
    @Test
    fun allowsKnownExactAndPrefixRoutes() {
        assertTrue(PushTargetRouteAllowlist.isAllowed("home"))
        assertTrue(PushTargetRouteAllowlist.isAllowed("settings"))
        assertTrue(PushTargetRouteAllowlist.isAllowed("settings?page=account"))
        assertTrue(PushTargetRouteAllowlist.isAllowed("library/downloads"))
        assertTrue(PushTargetRouteAllowlist.isAllowed("podcast/123"))
        assertTrue(PushTargetRouteAllowlist.isAllowed("episode/abc?autoplay=true"))
        assertTrue(PushTargetRouteAllowlist.isAllowed("boxlore://episode/abc"))
        assertTrue(PushTargetRouteAllowlist.isAllowed("https://aswin.cx/boxlore/share?type=episode&id=1"))
        assertTrue(PushTargetRouteAllowlist.isAllowed("https://boxlore.in/share?type=episode&id=1"))
    }

    @Test
    fun aReplyNotificationOpensItsConversation() {
        assertTrue(PushTargetRouteAllowlist.isAllowed(cx.aswin.boxlore.fcm.SupportReplyNotifications.routeFor("0123456789abcdef01234567")))
        assertEquals("feedback?thread=0123456789abcdef01234567", cx.aswin.boxlore.fcm.SupportReplyNotifications.routeFor("0123456789abcdef01234567"))
        assertEquals("feedback", cx.aswin.boxlore.fcm.SupportReplyNotifications.routeFor("../../etc"))
        assertEquals("feedback", cx.aswin.boxlore.fcm.SupportReplyNotifications.routeFor(null))
    }

    @Test
    fun linkedScreensCloseATabletDetailOnlyWhenItWouldHideThem() {
        // Feedback always replaces the detail, split or not.
        listOf(false, true).forEach { covers ->
            assertTrue(routeClosesDetails("feedback?thread=0123456789abcdef01234567", covers))
            assertTrue(routeClosesDetails("feedback", covers))
        }
        // Other screens close a detail that covers the primary pane, and stay beside it in a split.
        listOf("settings?page=privacy", "library/downloads", "feedbackish").forEach { route ->
            assertTrue(route, routeClosesDetails(route, detailCoversPrimary = true))
            assertFalse(route, routeClosesDetails(route, detailCoversPrimary = false))
        }
        // Shows and episodes open as the detail themselves.
        listOf("podcast/123", "episode/abc").forEach { route ->
            assertFalse(route, routeClosesDetails(route, detailCoversPrimary = true))
            assertFalse(route, routeClosesDetails(route, detailCoversPrimary = false))
        }
    }

    @Test
    fun rejectsUnknownAndEmpty() {
        assertFalse(PushTargetRouteAllowlist.isAllowed(""))
        assertFalse(PushTargetRouteAllowlist.isAllowed("javascript:alert(1)"))
        assertFalse(PushTargetRouteAllowlist.isAllowed("file:///etc/passwd"))
        assertFalse(PushTargetRouteAllowlist.isAllowed("evil/path"))
        assertNull(PushTargetRouteAllowlist.sanitize(null))
        assertNull(PushTargetRouteAllowlist.sanitize("not-a-route"))
    }

    @Test
    fun sanitizeReturnsTrimmedAllowed() {
        assertEquals("home", PushTargetRouteAllowlist.sanitize("  home  "))
        assertEquals(
            "boxlore://podcast/99",
            PushTargetRouteAllowlist.sanitize("boxlore://podcast/99"),
        )
    }
}
