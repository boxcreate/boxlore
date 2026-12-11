package cx.aswin.boxlore.feature.home.campaign

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import cx.aswin.boxlore.core.catalog.campaign.ActiveCampaign
import cx.aswin.boxlore.core.catalog.campaign.CampaignBoundary
import cx.aswin.boxlore.core.catalog.campaign.CampaignEntry
import cx.aswin.boxlore.core.catalog.campaign.CampaignHeroOutcome
import cx.aswin.boxlore.core.catalog.campaign.CampaignHint
import cx.aswin.boxlore.core.catalog.campaign.CampaignPresence
import cx.aswin.boxlore.core.catalog.campaign.CampaignSpecKey
import cx.aswin.boxlore.core.catalog.campaign.CampaignSurface
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine

/** What Home needs from the app's campaign repository; `:app` implements it. */
interface HomeCampaigns {
    /** The latest presentation boundary and the campaign it shows; a new value at every boundary. */
    val boundaries: StateFlow<CampaignBoundary>

    /** Where the active campaign's hero is and whether its pill shows; changes at boundaries and at once after a ×. */
    val presence: StateFlow<CampaignPresence?>

    /** True the first time [entry] of the active campaign is shown at this id and rev. */
    suspend fun markShown(entry: CampaignEntry): Boolean

    /** Counts a tap hint or a tap; true when the hint may show ([CampaignHint.SHOWING] within the limit). */
    suspend fun noteHint(event: CampaignHint): Boolean

    /**
     * The hero of [key], shown at boundary number [boundary], was the main card on screen with Home
     * resumed; counts this session toward its cap once, and nothing once a boundary came since.
     */
    suspend fun noteHeroSeen(key: CampaignSpecKey, boundary: Int)

    /**
     * [surface]'s × on [key], shown at boundary number [boundary], applied at once; where it went, or
     * null when nothing changed (a boundary came since the tap included).
     */
    suspend fun close(surface: CampaignSurface, key: CampaignSpecKey, boundary: Int): CampaignHeroOutcome?

    /** Reverses [surface]'s last ×, leaving the other element's; false when there is none to reverse. */
    suspend fun undoClose(surface: CampaignSurface): Boolean
}

/**
 * True while something in the window covers Home: a detail page over its pane, the player filling the
 * window, or a feature announcement. The app shell provides it; while covered, the campaign logo,
 * hero slide and pill neither count as shown nor play, the slide counts no session, and the logo
 * opens no hint.
 */
val LocalHomeCovered = compositionLocalOf { false }

/**
 * Whether a campaign element is in front of the listener: [visible] (read from snapshot state) with
 * Home resumed and nothing covering it ([LocalHomeCovered]: the expanded player, a detail pane, a
 * feature announcement).
 */
@Composable
internal fun rememberHomeShowing(visible: () -> Boolean): Flow<Boolean> {
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val covered by rememberUpdatedState(LocalHomeCovered.current)
    val current by rememberUpdatedState(visible)
    return remember(lifecycle) {
        combine(lifecycle.currentStateFlow, snapshotFlow { current() && !covered }) { state, shown -> shown && state.isAtLeast(Lifecycle.State.RESUMED) }
    }
}

/** Where the logo's one-time tap hint is. */
enum class CampaignHintStep {
    /** Not asked yet at this boundary. */
    UNASKED,

    /** Waiting to hear whether this digest still has a showing left. */
    ASKING,

    /** Allowed: the tooltip opens once. */
    SHOW,

    /** Shown, used up, or the logo was tapped. */
    DONE,
}

/**
 * The campaign logo Home shows from one presentation boundary to the next: the campaign, its decoded
 * art, and what already happened to it. Held by the Home ViewModel, so a window change, a fold or an
 * Activity recreation never replays the animation or shows the hint again.
 */
@Stable
class HomeCampaignLogo(
    val campaign: ActiveCampaign,
    val logo: ActiveCampaign.Logo,
    val art: CampaignLogoArt,
) {
    /** The animation finished, or started and left the screen; the still is drawn from now on. */
    var played: Boolean by mutableStateOf(false)

    var hint: CampaignHintStep by mutableStateOf(CampaignHintStep.UNASKED)

    /** `shown` was reported for this boundary. */
    internal var shownReported: Boolean = false

    /** Whether the animation plays at this boundary: decided when the logo is first drawn, false once the still is. */
    private var plays: Boolean? = null

    /**
     * True while the logo draws its animation, false for its still. [animates] says whether it can
     * now: animation art for the theme, and motion allowed. It plays only if it could from the logo's
     * first frame, and never once the still has been drawn, so the lit still is never followed by
     * the animation's first frame.
     */
    internal fun drawsAnimation(animates: Boolean): Boolean {
        if (plays == null) plays = animates
        if (!animates || played) plays = false
        return plays == true
    }
}

/** Home's campaign logo actions; HomeRoute connects them to the ViewModel and the page. */
data class HomeCampaignCallbacks(
    /** The logo was on screen: Home resumed and nothing covering it. */
    val onLogoShown: (HomeCampaignLogo) -> Unit = {},
    /** The logo is on screen with nothing over Home; asks whether the hint may show. */
    val onHintReady: (HomeCampaignLogo) -> Unit = {},
    /** The listener tapped the logo. */
    val onLogoClick: (HomeCampaignLogo) -> Unit = {},
)
