package cx.aswin.boxlore.navigation

import android.app.Application
import android.content.ComponentName
import android.content.Intent
import android.net.Uri
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.navigation.NavHostController
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import androidx.navigation.navDeepLink
import cx.aswin.boxlore.BuildConfig
import cx.aswin.boxlore.MainActivity
import cx.aswin.boxlore.feature.settings.feedback.FeedbackTopic
import cx.aswin.boxlore.navigation.pendingLinkWasWarm
import cx.aswin.boxlore.ui.announcement.feedbackRouteFromMessage
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class PushActionRouterTest {
    @get:Rule val composeRule = createComposeRule()
    private lateinit var navController: NavHostController
    private val external = mutableListOf<Uri>()
    private val updates = mutableListOf<Boolean>()
    private val deepLinkIntents = mutableListOf<Intent>()
    private var episodeLoaded = false
    private var playerShown = true
    private var playerOpens = 0
    private var onboardingCompleted = false
    private var echoStarts = 0

    @Test fun `website and GitHub actions open externally when the graph cannot handle them`() {
        render()
        val urls = listOf("https://example.org/news", "https://github.com/boxcreate/boxlore/releases/tag/v29")
        urls.forEach { assertTrue(dispatch(it)) }
        assertEquals(urls, external.map(Uri::toString))
        assertEquals("home", route())
    }

    @Test fun `podcast and episode links still open their in app destinations`() {
        render()
        assertTrue(dispatch("boxlore://podcast/123"))
        assertEquals("podcast/{id}", route())
        assertEquals("123", navController.currentBackStackEntry?.arguments?.getString("id"))
        assertTrue(dispatch("boxcast://episode/-42"))
        assertEquals("episode/{id}", route())
        assertEquals("-42", navController.currentBackStackEntry?.arguments?.getString("id"))
        assertTrue(external.isEmpty())
    }

    @Test fun `matched HTTPS share links stay inside boxlore`() {
        render()
        assertTrue(dispatch("https://aswin.cx/boxlore/share?type=podcast&id=123"))
        assertEquals("podcast/{id}", route())
        assertTrue(external.isEmpty())
    }

    @Test fun `known relative and app scheme utility destinations both navigate`() {
        render()
        assertTrue(dispatch("feedback"))
        assertEquals(FEEDBACK, route())
        assertTrue(dispatch("boxlore://settings?page=support"))
        assertEquals(SETTINGS, route())
        assertEquals("support", navController.currentBackStackEntry?.arguments?.getString("page"))
        assertTrue(dispatch("boxcast://library/downloads"))
        assertEquals("library/downloads", route())
        assertTrue(dispatch("briefing?region=us"))
        assertEquals(BRIEFING, route())
        assertTrue(external.isEmpty())
    }

    @Test fun `an announcement button opens plain routes and tells the card which buttons it can open`() {
        render()
        val targets = targets()
        // Plain routes on a card once did nothing and still cleared the card.
        assertTrue(openAppLink("feedback", LinkOrigin.Trusted, targets))
        assertEquals(FEEDBACK, route())
        assertTrue(openAppLink("podcast/123", LinkOrigin.Trusted, targets))
        assertEquals("podcast/{id}", route())
        assertEquals("123", navController.currentBackStackEntry?.arguments?.getString("id"))
        listOf("feedback", "podcast/123", "boxlore://podcast/1", "boxlore://settings?page=account", "https://example.org", "boxlore://updates").forEach {
            assertTrue(it, canOpenAppLink(it, LinkOrigin.Trusted, targets))
        }
        listOf("market://details?id=x", "unknown/path", "debug", "boxlore://debug", "library/nope", "boxlore://unknown/path").forEach {
            assertFalse(it, canOpenAppLink(it, LinkOrigin.Trusted, targets))
        }
        assertTrue(external.isEmpty())
    }

    @Test fun `player links open the player only with an episode loaded and a player on screen, from any origin`() {
        render()
        listOf("player", "player?panel=queue", "boxlore://player", "boxcast://player?panel=sleep").forEach { target ->
            LinkOrigin.entries.forEach { origin ->
                assertFalse("$target from $origin", canOpenAppLink(target, origin, targets()))
                assertFalse("$target from $origin", dispatch(target, origin))
            }
        }
        assertEquals(0, playerOpens)
        episodeLoaded = true
        // A page such as Account hides the player: the link opens nothing and leaves no request for later.
        playerShown = false
        assertFalse(canOpenAppLink("player", LinkOrigin.Trusted, targets()))
        assertFalse(dispatch("player"))
        assertFalse(dispatch("boxlore://player", LinkOrigin.External))
        assertEquals(0, playerOpens)
        playerShown = true
        listOf("player", "player?panel=queue", "boxlore://player", "boxcast://player?panel=sleep").forEach { target ->
            assertTrue(target, canOpenAppLink(target, LinkOrigin.Trusted, targets()))
            assertTrue(target, dispatch(target))
        }
        assertTrue(dispatch("boxlore://player", LinkOrigin.External))
        assertEquals("Each link opens the player once", 5, playerOpens)
        assertEquals("home", route())
        // The panel is kept for a later player sheet only when it names one.
        assertEquals(AppAction.OpenPlayer("queue"), parseAppAction("player?panel=queue", LinkOrigin.Trusted))
        assertEquals(AppAction.OpenPlayer(null), parseAppAction("player?panel=nope", LinkOrigin.Trusted))
        assertNull(parseAppAction("playerX", LinkOrigin.Trusted))
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    @Test
    fun `a cold start player link waits for the last session and never opens the player later`() {
        val scope = TestScope(StandardTestDispatcher())
        var loaded = false
        var shown = true
        var opens = 0
        val outcomes = mutableListOf<Boolean>()
        fun link(restored: CompletableDeferred<Unit>) = playerLinkTarget({ PlayerLinkState({ loaded }, { shown }, restored, { opens++ }) }, scope)

        // The tap comes before the last session is back; the episode returns within the wait.
        val restoring = CompletableDeferred<Unit>()
        assertTrue(link(restoring).openThen { outcomes += it })
        scope.advanceTimeBy(1_000)
        assertEquals(0, opens)
        assertTrue("Its outcome waits too", outcomes.isEmpty())
        loaded = true
        restoring.complete(Unit)
        scope.runCurrent()
        assertEquals("The player opens once the episode is back", 1, opens)
        scope.advanceTimeBy(10_000)
        assertEquals(1, opens)
        assertEquals(listOf(true), outcomes)

        // Nothing to bring back: no request is left for an episode played later.
        loaded = false
        opens = 0
        val nothing = CompletableDeferred<Unit>()
        assertTrue(link(nothing).open())
        nothing.complete(Unit)
        scope.runCurrent()
        loaded = true
        scope.advanceTimeBy(10_000)
        assertEquals(0, opens)
        loaded = false
        assertFalse("Once the session is settled, no episode means nothing to open", link(nothing).open())

        // The episode comes back while a page hides the player: no request waits for that page to close.
        shown = false
        val hidden = CompletableDeferred<Unit>()
        assertTrue(link(hidden).open())
        loaded = true
        hidden.complete(Unit)
        scope.runCurrent()
        shown = true
        scope.advanceTimeBy(10_000)
        assertEquals(0, opens)
        loaded = false

        // A restore slower than the wait: the link gives up, and the late episode doesn't open the player.
        val slow = CompletableDeferred<Unit>()
        assertTrue(link(slow).openThen { outcomes += it })
        scope.advanceTimeBy(PLAYER_LINK_RESTORE_WAIT_MILLIS + 1)
        assertEquals("A link that gives up opened nothing", listOf(true, false), outcomes)
        loaded = true
        slow.complete(Unit)
        scope.advanceTimeBy(10_000)
        assertEquals(0, opens)
    }

    @Test fun `Echo starts only from boxlore's own links, after onboarding, and never over a conversation`() {
        render()
        assertFalse("Onboarding is not done yet", dispatch("echo"))
        onboardingCompleted = true
        // A web page or another app can't start Echo.
        listOf("boxlore://echo", "boxcast://onboarding").forEach { target ->
            assertFalse(target, canOpenAppLink(target, LinkOrigin.External, targets()))
            assertFalse(target, dispatch(target, LinkOrigin.External))
        }
        assertEquals(0, echoStarts)
        assertTrue(canOpenAppLink("echo", LinkOrigin.Trusted, targets()))
        assertTrue(dispatch("echo"))
        assertEquals(ECHO_ROUTE, route())
        assertEquals(1, echoStarts)
        // While Echo is showing, a link would wipe the conversation in progress.
        listOf("echo", "onboarding", "boxlore://echo").forEach { target ->
            assertFalse(target, canOpenAppLink(target, LinkOrigin.Trusted, targets()))
            assertFalse(target, dispatch(target))
        }
        assertEquals(1, echoStarts)
        composeRule.runOnUiThread { navController.navigate("home") }
        composeRule.waitForIdle()
        // `onboarding` is Echo's older name.
        assertTrue(dispatch("boxlore://onboarding"))
        assertEquals(ECHO_ROUTE, route())
        assertEquals(2, echoStarts)
    }

    @Test fun `update actions bypass navigation and select explicit download versus check`() {
        render()
        assertTrue(dispatch("boxlore://updates/download"))
        assertTrue(dispatch("boxlore://updates"))
        assertTrue(dispatch("boxcast://updates/download"))
        assertEquals(listOf(true, false, true), updates)
        assertTrue(external.isEmpty())
        assertEquals("home", route())
    }

    @Test fun `an existing release notification APK target also downloads inside the app`() {
        render()
        assertTrue(dispatch("https://github.com/boxcreate/boxlore/releases/download/v29/app.apk?download=1"))
        assertEquals(listOf(true), updates)
        assertTrue(external.isEmpty())
        assertEquals("home", route())
    }

    @Test fun `unsupported, unknown and Debug targets never open and never throw`() {
        render()
        listOf(
            "boxlore://unknown/path", "javascript:alert(1)", "file:///tmp/app.apk", "https://", "unknown/path",
            "debug", "boxlore://debug", "boxcast://debug", "android-app://androidx.navigation/debug",
            "library/nope", "briefingX", "briefing/today",
        ).forEach { target ->
            LinkOrigin.entries.forEach { origin -> assertFalse("$target from $origin", dispatch(target, origin)) }
        }
        assertTrue(external.isEmpty())
        assertTrue(updates.isEmpty())
        assertEquals("home", route())
    }

    @Test fun `links never carry the onboarding and import flags into Settings`() {
        render()
        listOf(
            "settings?page=account&fromOnboarding=true",
            "boxlore://settings?page=account&fromOnboarding=true&fromImport=true",
        ).forEach { target ->
            LinkOrigin.entries.forEach { origin ->
                assertTrue(target, dispatch(target, origin))
                assertEquals(SETTINGS, route())
                val arguments = navController.currentBackStackEntry?.arguments
                assertEquals("account", arguments?.getString("page"))
                assertFalse(target, arguments?.getBoolean("fromOnboarding") ?: true)
                assertFalse(target, arguments?.getBoolean("fromImport") ?: true)
            }
        }
        assertEquals("settings", LinkOrigin.Trusted.normalizeRoute("settings?fromOnboarding=true"))
        assertEquals("settings?page=privacy", LinkOrigin.External.normalizeRoute("settings?fromImport=1&page=privacy"))
        assertEquals("feedback?thread=a", LinkOrigin.External.normalizeRoute("feedback?thread=a"))
    }

    @Test fun `a feedback link opens the form on its topic, with its words decoded`() {
        render()
        // Regression: the route once named only `thread`, so a link's topic never reached Feedback.
        listOf(
            "feedback?category=bug&prompt=What%20broke%3F&source=news.42",
            "boxlore://feedback?category=bug&prompt=What%20broke%3F&source=news.42",
        ).forEach { target ->
            assertTrue(target, dispatch(target))
            assertEquals(FEEDBACK, route())
            val arguments = navController.currentBackStackEntry?.arguments
            assertEquals("bug", arguments?.getString("category"))
            assertEquals("What broke?", arguments?.getString("prompt"))
            assertEquals("news.42", arguments?.getString("source"))
            assertNull(arguments?.getString("thread"))
            // What the app's Feedback destination makes of those arguments.
            assertEquals(FeedbackTopic("bug", "What broke?", "news.42"), feedbackTopicFrom(arguments))
        }
        assertTrue(dispatch("feedback?thread=0123456789abcdef01234567&category=bug"))
        assertEquals("0123456789abcdef01234567", navController.currentBackStackEntry?.arguments?.getString("thread"))
    }

    @Test fun `an outside feedback link picks the topic but never brings its own words or source`() {
        render()
        listOf(
            "boxlore://feedback?category=bug&prompt=x&source=y",
            "boxcast://feedback?prompt=x&category=bug&%73ource=y&prompt=z",
        ).forEach { target ->
            assertTrue(target, dispatch(target, LinkOrigin.External))
            assertEquals(FEEDBACK, route())
            val arguments = navController.currentBackStackEntry?.arguments
            assertEquals("bug", arguments?.getString("category"))
            assertNull(target, arguments?.getString("prompt"))
            assertNull(target, arguments?.getString("source"))
            assertEquals(target, FeedbackTopic("bug", null, null), feedbackTopicFrom(arguments))
        }
        assertEquals("feedback", LinkOrigin.External.normalizeRoute("feedback?prompt=x&source=y"))
        assertEquals("feedback?thread=a&category=bug", LinkOrigin.External.normalizeRoute("feedback?thread=a&prompt=x&category=bug"))
        assertEquals("feedback?category=bug&prompt=x", LinkOrigin.Trusted.normalizeRoute("feedback?category=bug&prompt=x"))
    }

    @Test fun `a message's Feedback button names the message as its source, never over one it names`() {
        render()
        // Each form the router opens as Feedback: plain, app-scheme, the older scheme, padded, and with a fragment.
        listOf(
            "feedback?category=bug",
            "boxlore://feedback?category=bug",
            " boxcast://feedback?category=bug ",
            "boxlore://feedback?category=bug#section",
        ).forEach { target ->
            assertTrue(target, dispatch(feedbackRouteFromMessage(target, "news.42")))
            assertEquals(target, FEEDBACK, route())
            assertEquals(target, FeedbackTopic("bug", null, "news.42"), feedbackTopicFrom(navController.currentBackStackEntry?.arguments))
        }
        assertEquals("the fragment stays", "section", Uri.parse(feedbackRouteFromMessage("boxlore://feedback#section", "news.42")).fragment)
        // A plain route's fragment is not its query: a `source=` there neither blocks the message's source nor counts as one.
        assertEquals("feedback?category=bug&source=news.42#section&source=other", feedbackRouteFromMessage(" feedback?category=bug#section&source=other ", "news.42"))
        listOf("feedback" to "news.42", "feedback?source=other" to "other").forEach { (target, source) ->
            assertTrue(target, dispatch(feedbackRouteFromMessage(target, "news.42")))
            assertEquals(target, source, navController.currentBackStackEntry?.arguments?.getString("source"))
        }
        // Another screen, no message, or an id the form wouldn't take: the route is left as it is.
        assertEquals("podcast/7", feedbackRouteFromMessage("podcast/7", "news.42"))
        assertEquals("feedback", feedbackRouteFromMessage("feedback", null))
        assertEquals("feedback", feedbackRouteFromMessage("feedback", "not allowed!"))
    }

    @Test fun `on Feedback's older route, a topic link still opens plain Feedback`() {
        // Builds from before topics name only `thread`: the same links must still open Feedback there.
        render(feedbackRoute = OLD_FEEDBACK)
        listOf("feedback?category=bug&prompt=What%20broke%3F&source=news.42", "boxlore://feedback?category=bug&prompt=Hi").forEach { target ->
            composeRule.runOnUiThread { navController.navigate("home") }
            composeRule.waitForIdle()
            assertTrue(target, dispatch(target))
            assertEquals(OLD_FEEDBACK, route())
        }
    }

    @Test fun `a notification's route and an outside link's data both open through the router`() {
        render()
        // The screen was created with a player link, on this install's first launch, before the last session is back.
        val restoring = CompletableDeferred<Unit>()
        val targets = targets(restoring)
        val events = mutableListOf<Pair<String, Map<String, Any>>>()
        val restore = cx.aswin.boxlore.core.analytics.AnalyticsHelper.installRecordingSink(events)
        fun links() = events.filter { it.first == "deep_link_opened" }.map { it.second }
        try {
            val launch = Intent(Intent.ACTION_VIEW, Uri.parse("boxlore://player?panel=queue"))
            val opener = IntentLinkOpener(launchLink = launch, launchFirstOpen = true)
            assertTrue("It waits for the last session", opener.open(launch, targets))
            assertTrue("Whether it opened isn't known yet", links().isEmpty())
            // No episode comes back, so the player link opened nothing, and says so.
            restoring.complete(Unit)
            assertEquals(0, playerOpens)

            assertTrue(opener.open(Intent().putExtra(TARGET_ROUTE_EXTRA, "settings?page=account&fromOnboarding=true"), targets))
            assertEquals(SETTINGS, route())
            assertFalse(navController.currentBackStackEntry?.arguments?.getBoolean("fromOnboarding") ?: true)
            assertTrue(opener.open(Intent(Intent.ACTION_VIEW, Uri.parse("boxlore://podcast/7")), targets))
            assertEquals("podcast/{id}", route())
            assertFalse(opener.open(Intent(), targets))
            assertFalse(opener.open(Intent(Intent.ACTION_VIEW, Uri.parse("boxlore://player")), targets))
            assertTrue(opener.open(Intent(Intent.ACTION_VIEW, Uri.parse("boxlore://updates")), targets))
            assertTrue(opener.open(Intent().putExtra(TARGET_ROUTE_EXTRA, "boxlore://podcast/8"), targets))
            // A notification's player or updater link counts as its tap.
            opener.open(Intent().putExtra(TARGET_ROUTE_EXTRA, "boxlore://updates"), targets)
            // An outside link boxlore won't open (Echo only starts from boxlore's own links) counts as not opened.
            assertFalse(opener.open(Intent(Intent.ACTION_VIEW, Uri.parse("boxlore://echo")), targets))

            // Every outside link counts, the screens it names included; a notification's plain route counts as its tap.
            val links = links()
            assertEquals(listOf("player", "podcast", "player", "updates", "podcast", "echo"), links.map { it["link_host"] })
            assertEquals(listOf(false, true, false, true, true, false), links.map { it["opened"] })
            assertEquals("Only the link the screen was created with is a cold start", listOf(true, false, false, false, false, false), links.map { it["cold_start"] })
            assertEquals("Later links in the first launch's process are not its first open", listOf(true, false, false, false, false, false), links.map { it["is_first_open"] })

            // A screen created without a link (from the launcher, or behind the tablet notice) treats its first link as warm.
            IntentLinkOpener(launchLink = null, launchFirstOpen = true).open(Intent(Intent.ACTION_VIEW, Uri.parse("boxlore://podcast/9")), targets)
            assertEquals(false, links().last()["cold_start"])
            assertEquals(false, links().last()["is_first_open"])
            assertTrue(links.all { it["link_scheme"] == "boxlore" })
            assertTrue("Never the path or query", links.none { link -> link.values.any { "7" in it.toString() || "queue" in it.toString() } })
        } finally {
            restore()
        }
    }

    @Test fun `an outside link's extras never reach Navigation, so they can't open Debug`() {
        render()
        // The caller's Intent asks Navigation for Debug by destination id while pointing at a show.
        val intent = Intent(Intent.ACTION_VIEW, Uri.parse("boxlore://podcast/7")).putExtra(NAV_IDS, debugIds())
        assertTrue(openIntentLink(intent, targets()))
        assertEquals("podcast/{id}", route())
        val opened = deepLinkIntents.single()
        assertEquals(Uri.parse("boxlore://podcast/7"), opened.data)
        assertNull(opened.extras)
    }

    @Test fun `a launch Intent can't open Debug by destination id or by its route link`() {
        render()
        // MainActivity's intake hands the player and sign-in an Intent Navigation's own link is gone from.
        val seen = mutableListOf<Intent>()
        assertNull(takeLaunchIntent(Intent(Intent.ACTION_VIEW, Uri.parse(DEBUG_LINK)), handle = seen::add))
        assertNull(seen.single().data)
        val byId = Intent().putExtra(NAV_IDS, debugIds()).putExtra(TARGET_ROUTE_EXTRA, "feedback")
        val byRoute = Intent(Intent.ACTION_VIEW, Uri.parse(DEBUG_LINK))
        // Unchanged, the id extra reaches Debug through the NavController's own launch handling.
        assertTrue(handle(Intent(byId)))
        assertEquals("debug", route())
        composeRule.runOnUiThread { navController.navigate("home") }
        composeRule.waitForIdle()
        listOf(byId, byRoute).forEach { raw ->
            val launch = Intent(raw)
            val link = takeLaunchIntent(launch) {}
            // A notification's route still reaches the router; Navigation's own link does not.
            assertEquals(raw === byId, link === launch)
            assertFalse(handle(launch))
            assertEquals("home", route())
        }
        sanitizeLaunchIntent(byId)
        assertEquals("feedback", byId.getStringExtra(TARGET_ROUTE_EXTRA))
        assertFalse(byId.hasExtra(NAV_IDS))
        sanitizeLaunchIntent(byRoute)
        assertNull(byRoute.data)
    }

    @Test fun `a launch Intent keeps boxlore's own links`() {
        listOf("boxlore://podcast/1", "boxcast://episode/2", "https://boxlore.in/share?type=podcast&id=1").forEach { link ->
            val intent = Intent(Intent.ACTION_VIEW, Uri.parse(link))
            sanitizeLaunchIntent(intent)
            assertEquals(link, intent.data.toString())
        }
        listOf("content://evil/podcast", "podcast/1", "intent://debug").forEach { link ->
            val intent = Intent(Intent.ACTION_VIEW, Uri.parse(link))
            sanitizeLaunchIntent(intent)
            assertNull(link, intent.data)
        }
    }

    @Test fun `an activity recreated after process death never opens its launch link again`() {
        // Android hands the recreated activity its original launch Intent, link and all.
        listOf(
            Intent().putExtra(TARGET_ROUTE_EXTRA, "player"),
            Intent().putExtra(TARGET_ROUTE_EXTRA, "settings?page=privacy"),
            Intent(Intent.ACTION_VIEW, Uri.parse("boxlore://podcast/7")),
        ).forEach { launch ->
            val seen = mutableListOf<Intent>()
            val fresh = Intent(launch)
            assertTrue(takeLaunchIntent(fresh, restored = false, handle = seen::add) === fresh)
            assertNull(takeLaunchIntent(Intent(launch), restored = true, handle = seen::add))
            // The player and sign-in still see both, and decide themselves what a restored launch repeats.
            assertEquals(2, seen.size)
        }
    }

    @Test fun `a link waiting for the router survives recreation, and an opened one never repeats`() {
        val link = Intent(Intent.ACTION_VIEW, Uri.parse("boxlore://podcast/1"))
        val fresh = Intent(link)
        assertTrue(launchLinkOnCreate(fresh, saved = null) {} === fresh)
        assertNull(launchLinkOnCreate(Intent(link), saved = android.os.Bundle()) {})
        val saved = android.os.Bundle().apply { putPendingLaunchLink(Intent().putExtra(TARGET_ROUTE_EXTRA, "settings?page=privacy")) }
        assertEquals("settings?page=privacy", launchLinkOnCreate(Intent(link), saved) {}?.getStringExtra(TARGET_ROUTE_EXTRA))
        assertFalse("a launch link kept for recreation stays the cold start's", saved.pendingLinkWasWarm())
        // A link that reached the screen later (behind the tablet notice, say) stays warm through a recreation.
        val warm = android.os.Bundle().apply { putPendingLaunchLink(Intent(link), warm = true) }
        assertTrue(warm.pendingLinkWasWarm())
        assertFalse((null as android.os.Bundle?).pendingLinkWasWarm())

        // A fresh install's cold link, recreated twice behind the tablet notice, stays its first open and is never claimed again.
        var claims = 0
        var firstOpen = launchFirstOpenOnCreate(saved = null) { claims++ == 0 }
        repeat(2) {
            firstOpen = launchFirstOpenOnCreate(android.os.Bundle().apply { putPendingLaunchLink(Intent(link), firstOpen = firstOpen) }) { claims++ == 0 }
            assertTrue(firstOpen)
        }
        assertEquals(1, claims)
        // A warm link in the slot, or none, is never the first open.
        assertFalse(launchFirstOpenOnCreate(android.os.Bundle().apply { putPendingLaunchLink(Intent(link), warm = true, firstOpen = true) }) { true })
        assertFalse(launchFirstOpenOnCreate(android.os.Bundle()) { true })
    }

    @Test fun `a notification button names only a screen boxlore has`() {
        val screens = listOf("boxlore://podcast/1", "episode/2", "boxlore://library/subscriptions?tab=1", "settings?page=privacy")
        (screens + listOf("https://example.org/news", "boxlore://updates")).forEach { assertTrue(it, isOpenableLink(it)) }
        listOf("boxlore://library/nope", "library/nope", "boxlore://podcast/", "feedbackx", null).forEach { assertFalse("$it", isOpenableLink(it)) }
    }

    @Test fun `unmatched verified App Links cannot reopen boxlore through the external fallback`() {
        render()
        val uri = Uri.parse("https://aswin.cx/boxlore/share?type=unknown")
        assertTrue(dispatch(uri.toString()))
        assertEquals(listOf(uri), external)
        val chooser = externalPushActionIntent(uri)
        assertEquals(Intent.ACTION_CHOOSER, chooser.action)
        assertEquals(uri, chooser.getParcelableExtra(Intent.EXTRA_INTENT, Intent::class.java)?.data)
        assertEquals(listOf(ComponentName(BuildConfig.APPLICATION_ID, MainActivity::class.java.name)), chooser.getParcelableArrayExtra(Intent.EXTRA_EXCLUDE_COMPONENTS, ComponentName::class.java)?.toList())
    }

    @Test fun `ordinary website actions use the preferred handler without an extra chooser`() {
        val uri = Uri.parse("https://example.org/news")
        val intent = externalPushActionIntent(uri)
        assertEquals(Intent.ACTION_VIEW, intent.action)
        assertEquals(uri, intent.data)
    }

    private fun render(feedbackRoute: String = FEEDBACK) {
        // The app's Feedback arguments, or only `thread` for the older route.
        val feedbackArguments = if (feedbackRoute == FEEDBACK) FEEDBACK_ROUTE_ARGUMENTS else listOf("thread")
        composeRule.setContent {
            navController = rememberNavController()
            NavHost(navController, startDestination = "home") {
                composable("home") {}
                composable("debug") {}
                composable(ECHO_ROUTE) {}
                composable(feedbackRoute, arguments = feedbackArguments.map(::optionalText)) {}
                composable(BRIEFING, arguments = listOf(optionalText("region"))) {}
                composable("library/downloads") {}
                composable(
                    SETTINGS,
                    arguments = listOf(
                        navArgument("page") { defaultValue = "hub" },
                        navArgument("fromOnboarding") { defaultValue = false },
                        navArgument("fromImport") { defaultValue = false },
                    ),
                ) {}
                composable(
                    "podcast/{id}",
                    deepLinks = listOf(
                        navDeepLink { uriPattern = "boxlore://podcast/{id}" },
                        navDeepLink { uriPattern = "https://aswin.cx/boxlore/share?type=podcast&id={id}" },
                    ),
                ) {}
                composable("episode/{id}", deepLinks = listOf(navDeepLink { uriPattern = "boxcast://episode/{id}" })) {}
            }
        }
        composeRule.waitForIdle()
    }

    private fun optionalText(name: String) = navArgument(name) {
        type = NavType.StringType
        nullable = true
    }

    private fun route() = navController.currentDestination?.route

    /** Link targets over the test graph; a player link waits for [restored], the last session coming back. */
    private fun targets(restored: Deferred<Unit> = CompletableDeferred(Unit)) = AppLinkTargets(
        handleDeepLink = { intent ->
            deepLinkIntents += intent
            navController.handleDeepLink(intent)
        },
        canOpenLink = navController::hasLink,
        canNavigate = navController::hasRoute,
        navigate = { navController.navigate(it) },
        openExternal = { external.add(it) },
        openUpdater = { updates += it },
        player = playerLinkTarget({ PlayerLinkState({ episodeLoaded }, { playerShown }, restored, { playerOpens++ }) }, CoroutineScope(Dispatchers.Unconfined)),
        echo = echoLinkTarget({ onboardingCompleted }, ::route, { echoStarts++ }, { navController.navigate(it) }),
    )

    /** The destination ids Navigation itself writes for a link to Debug. */
    private fun debugIds() = navController.graph.findNode("debug")!!.buildDeepLinkIds()

    private fun handle(intent: Intent): Boolean {
        var result = false
        composeRule.runOnUiThread { result = navController.handleDeepLink(intent) }
        composeRule.waitForIdle()
        return result
    }

    private fun dispatch(target: String, origin: LinkOrigin = LinkOrigin.Trusted): Boolean {
        var result = false
        composeRule.runOnUiThread { result = openAppLink(target, origin, targets()) }
        composeRule.waitForIdle()
        return result
    }

    private companion object {
        const val FEEDBACK = FEEDBACK_ROUTE
        const val OLD_FEEDBACK = "feedback?thread={thread}"
        const val BRIEFING = "briefing?region={region}"
        const val SETTINGS = "settings?page={page}&fromOnboarding={fromOnboarding}&fromImport={fromImport}"
        const val NAV_IDS = "android-support-nav:controller:deepLinkIds"
        const val DEBUG_LINK = "android-app://androidx.navigation/debug"
    }
}
