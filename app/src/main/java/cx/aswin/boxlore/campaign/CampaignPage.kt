package cx.aswin.boxlore.campaign

import android.content.Context
import android.graphics.Bitmap
import android.view.View

/** Why a campaign page couldn't show; [wire] is `campaign_action`'s `reason`. */
internal enum class CampaignFailure(val wire: String) {
    OFFLINE("offline"),
    HTTP_ERROR("http_error"),
    TIMEOUT("timeout"),
    RENDERER_GONE("renderer_gone"),
    NO_HANDSHAKE("no_handshake"),
    MISSING("missing"),
    ENDED("ended"),
    WEBVIEW_UNAVAILABLE("webview_unavailable"),
}

/** One campaign page view: the web view in its [CampaignActivationContainer], or a fake in tests. */
internal interface CampaignPage {
    /** What the host shows; the same view for the page's whole life. */
    val view: View

    /**
     * Loads [url]; a bridged page registers the bundled shell again for this load, carrying
     * [environment] (JSON). [cacheOnly] loads only what the web view cached (no network).
     */
    fun load(url: String, environment: String, cacheOnly: Boolean)

    /** The web view's current address. */
    fun currentUrl(): String?

    /** Answers with the address the loaded document names as its own (`og:url`, else its canonical link), or null. */
    fun readDeclaredUrl(onResult: (String?) -> Unit)

    /** Answers with the loaded document's own colour (body's background, else html's, else theme-color) as opaque ARGB, or null. */
    fun readPageColor(onResult: (Int?) -> Unit)

    /** Whether the document can still scroll up, so a downward drag is the page's own. */
    fun canScrollUp(): Boolean

    /** Answers with a picture of the page as it is on screen now, or null when there is none to take. */
    fun takePicture(onResult: (Bitmap?) -> Unit)

    /** Calls [onReady] once a page put back on screen has its content ready for its next frame. */
    fun whenReadyToDraw(onReady: () -> Unit)

    /** Lets publishers' images load; a preloaded page keeps them blocked until it is opened. */
    fun allowImages()

    /**
     * Moves the page to [context] (the current Activity, after a recreation or a preload) and
     * applies its text size; the page itself stays loaded.
     */
    fun rebind(context: Context)

    fun destroy()
}

/** What a page reports to its session, on the main thread. */
internal interface CampaignPageListener {
    /** A bridge message; [reply] answers on the frame that sent it. */
    fun onMessage(data: String?, sourceOrigin: String, isMainFrame: Boolean, reply: (String) -> Unit)

    /** Whether to cancel a navigation the page started (see [CampaignNavigationPolicy]). */
    fun shouldCancelNavigation(url: String, isMainFrame: Boolean): Boolean

    fun onMainFrameStarted()

    fun onMainFrameFinished()

    fun onMainFrameFailed(failure: CampaignFailure)

    /** The listener tapped, pressed a confirm key on, or accessibility-clicked the page. */
    fun onActivation()
}

/** Builds a page; the real one is [CampaignWebViewPage], tests use a plain view. */
internal fun interface CampaignPageFactory {
    /** Only a [bridged] page gets the bridge and the shell; any other boxlore.in page is a plain page. */
    fun create(context: Context, listener: CampaignPageListener, bridged: Boolean): CampaignPage
}
