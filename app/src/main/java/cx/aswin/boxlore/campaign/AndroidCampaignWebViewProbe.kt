package cx.aswin.boxlore.campaign

import android.content.Context
import androidx.webkit.WebViewCompat
import androidx.webkit.WebViewFeature
import cx.aswin.boxlore.core.catalog.campaign.CampaignProbe
import cx.aswin.boxlore.core.catalog.campaign.CampaignWebViewProbe

/**
 * Whether this phone's web view can host a campaign page: it needs web message listeners and
 * document-start scripts. Probed once when a spec arms (after startup, off the main thread) and
 * stored with the web view package's version, which is read without loading the web view.
 */
internal class AndroidCampaignWebViewProbe(private val context: Context) : CampaignWebViewProbe {
    override fun currentVersion(): Long? = runCatching { WebViewCompat.getCurrentWebViewPackage(context)?.longVersionCode }.getOrNull()

    override fun probe(): CampaignProbe {
        val passed =
            runCatching {
                WebViewFeature.isFeatureSupported(WebViewFeature.WEB_MESSAGE_LISTENER) &&
                    WebViewFeature.isFeatureSupported(WebViewFeature.DOCUMENT_START_SCRIPT)
            }.getOrDefault(false)
        return CampaignProbe(passed, currentVersion())
    }
}
