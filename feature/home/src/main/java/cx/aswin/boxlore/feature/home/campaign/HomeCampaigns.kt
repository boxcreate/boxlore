package cx.aswin.boxlore.feature.home.campaign

import androidx.compose.runtime.Stable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import cx.aswin.boxlore.core.catalog.campaign.ActiveCampaign
import cx.aswin.boxlore.core.catalog.campaign.CampaignBoundary
import cx.aswin.boxlore.core.catalog.campaign.CampaignEntry
import cx.aswin.boxlore.core.catalog.campaign.CampaignHeroOutcome
import cx.aswin.boxlore.core.catalog.campaign.CampaignHint
import cx.aswin.boxlore.core.catalog.campaign.CampaignPresence
import cx.aswin.boxlore.core.catalog.campaign.CampaignSurface
import kotlinx.coroutines.flow.StateFlow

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

    /** The hero was the main card on screen with Home resumed; counts this session toward its cap once. */
    suspend fun noteHeroSeen()

    /** [surface]'s ×, applied at once; where it went, or null when nothing changed. */
    suspend fun close(surface: CampaignSurface): CampaignHeroOutcome?

    /** Reverses the last ×; false when there is none to reverse. */
    suspend fun undoClose(): Boolean
}

/**
 * True while something in the window covers Home: a detail page over its pane, the player filling the
 * window, or a feature announcement. The app shell provides it; the campaign logo neither counts as
 * shown, plays nor opens its hint while covered.
 */
val LocalHomeCovered = compositionLocalOf { false }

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
