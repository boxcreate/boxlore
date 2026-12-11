package cx.aswin.boxlore.campaign

import android.content.Intent
import androidx.core.net.toUri
import cx.aswin.boxlore.core.analytics.CampaignAnalyticsTracks
import cx.aswin.boxlore.core.catalog.campaign.ActiveCampaign
import cx.aswin.boxlore.core.model.ShareLinkBuilder
import cx.aswin.boxlore.navigation.externalPushActionIntent

/**
 * Carries out a campaign page's actions in its route, through the paths a tap in boxlore uses:
 * screens open on top of the page through the app's navigation (a show opens beside the page on a
 * split tablet), tabs close the page first, shares open the system chooser with a boxlore.in link
 * the app builds, and other links open outside boxlore.
 */
internal class CampaignRouteHost(
    private val campaign: ActiveCampaign,
    /** Opens an allowlisted route on top of the page. */
    private val navigate: (String) -> Unit,
    /** Pops the page's route, once. */
    private val close: () -> Unit,
    /** Closes the page and shows a bottom-bar tab. */
    private val switchTab: (String) -> Unit,
    private val startActivity: (Intent) -> Unit,
) : CampaignHost {
    override fun perform(effect: CampaignEffect) {
        when (effect) {
            CampaignEffect.Close -> close()
            is CampaignEffect.Navigate -> navigate(effect.route)
            is CampaignEffect.SwitchTab -> switchTab(effect.route)
            is CampaignEffect.Share -> share(effect.share)
            is CampaignEffect.OpenExternal -> runCatching { startActivity(externalPushActionIntent(effect.url.toUri())) }
            is CampaignEffect.Hello, CampaignEffect.Ready -> Unit
        }
    }

    private fun share(share: CampaignShare) {
        val (link, contentType, podcastId) =
            when (share) {
                CampaignShare.Page -> Triple(campaign.pageUrl, "page", null)
                is CampaignShare.Podcast -> Triple(ShareLinkBuilder.podcast(share.podcastId), "podcast", share.podcastId)
            }
        val title = campaign.pageTitle.takeIf { share == CampaignShare.Page }
        val send =
            Intent(Intent.ACTION_SEND).apply {
                type = "text/plain"
                putExtra(Intent.EXTRA_TEXT, link)
                title?.let { putExtra(Intent.EXTRA_TITLE, it) }
            }
        runCatching { startActivity(Intent.createChooser(send, title)) }.onSuccess {
            CampaignAnalyticsTracks.trackShared(campaign.key.id, contentType, podcastId)
        }
    }
}
