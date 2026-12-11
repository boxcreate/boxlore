package cx.aswin.boxlore.session

import cx.aswin.boxlore.BuildConfig
import cx.aswin.boxlore.core.analytics.AnalyticsHelper
import cx.aswin.boxlore.core.network.ClientForm
import cx.aswin.boxlore.core.network.ClientIdentity
import cx.aswin.boxlore.core.network.session.ApiAttestation
import cx.aswin.boxlore.core.network.session.ApiSessionExchangeEvent
import cx.aswin.boxlore.core.network.session.ApiSessionRenewOutcome
import cx.aswin.boxlore.core.network.session.ApiSessionStepUpOutcome
import cx.aswin.boxlore.core.network.session.ApiSessionTrigger
import java.io.IOException
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test

/** App wiring for API sessions: install channel, client identity, App Check failure reasons and analytics. */
class ApiSessionAppTest {
    private val recorder = mutableListOf<Pair<String, Map<String, Any>>>()
    private lateinit var restore: () -> Unit

    @BeforeEach
    fun setUp() {
        restore = AnalyticsHelper.installRecordingSink(recorder)
    }

    @AfterEach
    fun tearDown() = restore()

    @Test
    fun `channel follows the update rule`() {
        var asked = 0
        assertEquals(
            "play",
            InstallChannel.of(directUpdates = false) {
                asked++
                false
            },
        )
        assertEquals(0, asked, "the Play build never asks the installer")
        assertEquals("play", InstallChannel.of(directUpdates = true) { true })
        assertEquals("github", InstallChannel.of(directUpdates = true) { false })
    }

    @Test
    fun `the display's short side picks phone or tablet at the tablet notice's 600dp`() {
        assertEquals(ClientForm.Phone, ClientFormFactor.formOf(599f))
        assertEquals(ClientForm.Phone, ClientFormFactor.formOf(599.9f))
        assertEquals(ClientForm.Tablet, ClientFormFactor.formOf(600f))
        assertEquals(ClientForm.Tablet, ClientFormFactor.formOf(800f))
        assertFalse(ClientFormFactor.isTabletDisplay(599f))
        assertTrue(ClientFormFactor.isTabletDisplay(600f))
    }

    @Test
    fun `the phone's identity starts from the saved form, then keeps the first form measured in the process`() {
        var saved: String? = "tablet"
        val published = mutableListOf<ClientIdentity>()
        val identity = PhoneClientIdentity(BuildConfig.VERSION_CODE, { saved }, { saved = it }) { published += it }

        identity.start()
        identity.onDisplayMeasured(412f)
        // Rotation, a resized window or an unfolded foldable recreate the screen: the form stays.
        identity.onDisplayMeasured(840f)
        identity.start()

        assertEquals(
            listOf(ClientIdentity(ClientForm.Tablet, BuildConfig.VERSION_CODE, 1), ClientIdentity(ClientForm.Phone, BuildConfig.VERSION_CODE, 1)),
            published,
        )
        assertEquals("phone", saved, "the measured form is kept for work that runs before the next screen opens")
        assertEquals(1, PHONE_CAPS)

        // The other way round: measured as a tablet first, it stays a tablet when the window shrinks.
        var savedTablet: String? = "phone"
        val tabletPublished = mutableListOf<ClientIdentity>()
        val tablet = PhoneClientIdentity(BuildConfig.VERSION_CODE, { savedTablet }, { savedTablet = it }) { tabletPublished += it }
        tablet.start()
        tablet.onDisplayMeasured(840f)
        tablet.onDisplayMeasured(412f)
        assertEquals(ClientIdentity(ClientForm.Tablet, BuildConfig.VERSION_CODE, 1), tabletPublished.last())
        assertEquals("tablet", savedTablet)
    }

    @Test
    fun `an install that never opened a screen sends no form, and a build without a version code sends nothing`() {
        val published = mutableListOf<ClientIdentity>()
        PhoneClientIdentity(35, { null }, {}) { published += it }.start()
        PhoneClientIdentity(35, { "tv" }, {}) { published += it }.start()
        assertEquals(listOf(ClientIdentity(null, 35, 1), ClientIdentity(null, 35, 1)), published)
        assertNull(published.first().form)

        published.clear()
        PhoneClientIdentity(0, { "phone" }, {}) { published += it }.apply {
            start()
            onDisplayMeasured(700f)
        }
        assertTrue(published.isEmpty())
    }

    @Test
    fun `App Check failures become short categories`() {
        val integrity = RuntimeException("-9: Integrity API error (-9): Binding to the service in the Play Store has failed.")
        assertEquals("play_integrity_-9", AppCheckFailureReason.of(RuntimeException("App Check failed", integrity)))
        assertEquals("play_integrity_-1", AppCheckFailureReason.of(IllegalStateException("-1: API not available")))
        assertEquals("http_403", AppCheckFailureReason.of(RuntimeException("Error returned from API. code: 403 body: App attestation failed.")))
        assertEquals("too_many_attempts", AppCheckFailureReason.of(RuntimeException("Too many attempts.")))
        assertEquals("network", AppCheckFailureReason.of(RuntimeException("wrapped", IOException("reset"))))
        assertEquals("other", AppCheckFailureReason.of(RuntimeException("something else")))
        assertEquals("other", AppCheckFailureReason.of(null))
    }

    @Test
    fun `an App Check attempt and an exchange report their own events`() {
        val listener = ApiSessionAnalyticsListener(appCheckProvider = "play_integrity")

        listener.onAppCheck(obtained = false, failure = "play_integrity_-9")
        listener.onExchange(
            ApiSessionExchangeEvent(
                trigger = ApiSessionTrigger.Launch,
                success = true,
                durationMs = 840,
                attestation = ApiAttestation.None,
                limited = true,
                appCheckAttempted = true,
                appCheckObtained = false,
                appCheckFailure = "play_integrity_-9",
                failureReason = null,
                serverReason = "appcheck:missing",
                turnstile = "no_host",
            ),
        )

        assertEquals(
            "app_check_status" to mapOf("token_obtained" to false, "provider" to "play_integrity", "reason" to "play_integrity_-9"),
            recorder[0],
        )
        assertEquals(
            "api_session_status" to mapOf(
                "kind" to "exchange",
                "success" to true,
                "trigger" to "launch",
                "attestation" to "none",
                "limited" to true,
                "duration_ms" to 840L,
                "app_check_attempted" to true,
                "server_reason" to "appcheck:missing",
                "turnstile" to "no_host",
            ),
            recorder[1],
        )
    }

    @Test
    fun `an exchange without App Check sends only the session status`() {
        ApiSessionAnalyticsListener("debug").onExchange(
            ApiSessionExchangeEvent(ApiSessionTrigger.Expired, false, 12, null, null, false, false, null, "network", null),
        )

        assertEquals(listOf("api_session_status"), recorder.map { it.first })
        assertEquals("network", recorder.single().second["failure_reason"])
        assertFalse("attestation" in recorder.single().second)
    }

    @Test
    fun `route step-ups stay on until PostHog's flag says off`() {
        assertTrue(ApiSessionSetup.stepUpSwitchOn(flagsReady = false) { false }, "flags not loaded yet")
        assertFalse(ApiSessionSetup.stepUpSwitchOn(flagsReady = true) { false })
        assertTrue(ApiSessionSetup.stepUpSwitchOn(flagsReady = true) { true })
        assertTrue(ApiSessionSetup.stepUpSwitchOn(flagsReady = true) { error("flags unreadable") })
    }

    @Test
    fun `renewals and step-ups report their outcome`() {
        val listener = ApiSessionAnalyticsListener("play_integrity")

        listener.onRenewal(ApiSessionRenewOutcome.Renewed, ApiAttestation.AppCheck)
        listener.onStepUp(ApiSessionStepUpOutcome.ChallengeFailed, "cancelled", 4_200)

        assertEquals(
            mapOf("kind" to "renew", "success" to true, "attestation" to "appcheck", "renew_outcome" to "renewed"),
            recorder[0].second,
        )
        assertEquals(
            mapOf("kind" to "step_up", "success" to false, "duration_ms" to 4_200L, "step_up_outcome" to "challenge_failed", "failure_reason" to "cancelled"),
            recorder[1].second,
        )
    }
}
