package cx.aswin.boxlore.campaign

import android.content.Context
import android.graphics.Bitmap
import android.view.View
import cx.aswin.boxlore.core.catalog.campaign.ActiveCampaign
import cx.aswin.boxlore.core.catalog.campaign.CampaignOpensIn
import cx.aswin.boxlore.core.catalog.campaign.CampaignPageSignal
import cx.aswin.boxlore.core.catalog.campaign.CampaignPresentation
import cx.aswin.boxlore.core.catalog.campaign.CampaignSpecKey

/** A campaign as the core hands it to the route; [pageUrl] outside `/c/<id>/` makes a plain page. */
internal fun testCampaign(
    id: String = "ipl-2027",
    rev: Int = 1,
    pageUrl: String = "https://boxlore.in/c/$id/",
    opensIn: CampaignOpensIn = CampaignOpensIn.APP,
): ActiveCampaign =
    ActiveCampaign(
        key = CampaignSpecKey(id, rev, "d".repeat(64)),
        logo = null,
        hero = null,
        pageUrl = pageUrl,
        presentation = CampaignPresentation.FULLSCREEN,
        pageTitle = "Best podcasts for this IPL",
        opensIn = opensIn,
    )

/** Fake pages: a plain view each, with every load, rebind and destroy recorded. */
internal class FakeCampaignPages : CampaignPageFactory {
    val created = mutableListOf<FakeCampaignPage>()
    var failCreation = false

    override fun create(context: Context, listener: CampaignPageListener, bridged: Boolean): CampaignPage {
        check(!failCreation) { "no web view" }
        return FakeCampaignPage(View(context), listener, bridged).also { created += it }
    }
}

/** [bridged]: whether the page was built with the bridge and the shell. */
internal class FakeCampaignPage(override val view: View, val listener: CampaignPageListener, val bridged: Boolean) : CampaignPage {
    /** Each load as (environment JSON, cache only); a load registers the document-start shell again. */
    val loads = mutableListOf<Pair<String, Boolean>>()
    val rebinds = mutableListOf<Context>()
    val sent = mutableListOf<String>()
    var url: String? = null

    /** What the loaded document names as its own address (`og:url`); null when it names none. */
    var declaredUrl: String? = null
    var imagesAllowed = false

    /** The document's own colour (opaque ARGB), as the page reads it; null when it names none. */
    var pageColor: Int? = null

    /** Whether the document can still scroll up. */
    var scrollsUp = false
    var destroyed = false

    override fun load(url: String, environment: String, cacheOnly: Boolean) {
        this.url = url
        loads += environment to cacheOnly
    }

    override fun currentUrl(): String? = url

    override fun readDeclaredUrl(onResult: (String?) -> Unit) = onResult(declaredUrl)

    override fun readPageColor(onResult: (Int?) -> Unit) = onResult(pageColor)

    override fun canScrollUp(): Boolean = scrollsUp

    /** What [takePicture] answers. */
    var picture: Bitmap? = null
    private val waiting = mutableListOf<() -> Unit>()

    override fun takePicture(onResult: (Bitmap?) -> Unit) = onResult(picture)

    override fun whenReadyToDraw(onReady: () -> Unit) {
        waiting += onReady
    }

    /** The page is ready to draw itself again. */
    fun draws() = waiting.toList().also { waiting.clear() }.forEach { it() }

    override fun allowImages() {
        imagesAllowed = true
    }

    override fun rebind(context: Context) {
        rebinds += context
    }

    override fun destroy() {
        destroyed = true
    }

    /** The page posts [json] from the main frame of boxlore.in; replies and events land in [sent]. */
    fun post(json: String, origin: String = CampaignBridgeProtocol.ORIGIN, mainFrame: Boolean = true) =
        listener.onMessage(json, origin, mainFrame) { sent += it }

    fun hello(id: String = "ipl-2027", kind: String = "page") = post("""{"v":1,"id":"h1","type":"hello","args":{"kind":"$kind","campaignId":"$id"}}""")

    fun ready() = post("""{"v":1,"id":"r1","type":"ready"}""")

    /** Loads the page and completes the handshake, as a working campaign page does. */
    fun handshake() {
        listener.onMainFrameStarted()
        listener.onMainFrameFinished()
        hello()
        ready()
    }
}

/** Session events, recorded. */
internal class RecordingCampaignEvents : CampaignSessionEvents {
    val signals = mutableListOf<CampaignPageSignal>()
    val failures = mutableListOf<CampaignFailure>()

    override fun pageSignal(campaign: ActiveCampaign, signal: CampaignPageSignal) {
        signals += signal
    }

    override fun pageFailed(campaign: ActiveCampaign, failure: CampaignFailure) {
        failures += failure
    }
}

/** A host that records what the page asked for. */
internal class RecordingCampaignHost : CampaignHost {
    val effects = mutableListOf<CampaignEffect>()

    override fun perform(effect: CampaignEffect) {
        effects += effect
    }
}
