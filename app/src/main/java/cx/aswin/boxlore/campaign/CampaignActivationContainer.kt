package cx.aswin.boxlore.campaign

import android.annotation.SuppressLint
import android.content.Context
import android.os.Bundle
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.ViewConfiguration
import android.view.accessibility.AccessibilityNodeInfo
import android.view.accessibility.AccessibilityNodeProvider
import android.webkit.WebView
import android.widget.FrameLayout

/**
 * Holds the campaign web view and reports the listener's own activations of it to [onActivation]:
 * a tap (lifted within the touch slop, before a long press) or a confirm key (Enter, the d-pad
 * centre, Space). Accessibility clicks are counted by [CampaignWebView], never from accessibility
 * events, which page script can cause. It only watches: every event still reaches the page.
 */
@SuppressLint("ViewConstructor") // Built in code only, never inflated.
internal class CampaignActivationContainer(context: Context, private val onActivation: () -> Unit) : FrameLayout(context) {
    private val touchSlop = context.let(ViewConfiguration::get).scaledTouchSlop
    private var down: MotionEvent? = null

    override fun dispatchTouchEvent(event: MotionEvent): Boolean {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                down?.recycle()
                down = MotionEvent.obtain(event)
            }
            // A finger that moved past the slop is a drag, even if it comes back before lifting.
            MotionEvent.ACTION_MOVE -> down?.let { start -> if (!isTap(start, event, touchSlop)) clearDown() }
            MotionEvent.ACTION_UP -> {
                val start = down
                if (start != null && isTap(start, event, touchSlop)) onActivation()
                clearDown()
            }
            MotionEvent.ACTION_CANCEL, MotionEvent.ACTION_POINTER_DOWN -> clearDown()
        }
        return super.dispatchTouchEvent(event)
    }

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        // On the press itself: the page acts on keydown, so the activation must be there before it.
        if (event.action == KeyEvent.ACTION_DOWN && event.repeatCount == 0 && event.keyCode in CONFIRM_KEYS) onActivation()
        return super.dispatchKeyEvent(event)
    }

    override fun onDetachedFromWindow() {
        clearDown()
        super.onDetachedFromWindow()
    }

    private fun clearDown() {
        down?.recycle()
        down = null
    }

    companion object {
        val CONFIRM_KEYS = setOf(KeyEvent.KEYCODE_ENTER, KeyEvent.KEYCODE_NUMPAD_ENTER, KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_SPACE)

        /** A tap: lifted within [slop] pixels of where it went down, before the long-press timeout. */
        fun isTap(down: MotionEvent, up: MotionEvent, slop: Int): Boolean {
            val dx = up.x - down.x
            val dy = up.y - down.y
            val held = up.eventTime - down.eventTime
            return dx * dx + dy * dy <= slop.toFloat() * slop && held < ViewConfiguration.getLongPressTimeout()
        }
    }
}

/**
 * The campaign web view. An accessibility click counts as an activation only when a service performs
 * it (TalkBack's double tap, Switch Access, Voice Access send no touches): the click action on the
 * page's node tree or on the view itself. Chromium also sends a click event after every script
 * `element.click()`, so events never count.
 */
@SuppressLint("ViewConstructor") // Built in code only, never inflated.
internal class CampaignWebView(context: Context, private val onActivation: () -> Unit) : WebView(context) {
    private var source: AccessibilityNodeProvider? = null
    private var wrapped: AccessibilityNodeProvider? = null

    override fun getAccessibilityNodeProvider(): AccessibilityNodeProvider? {
        val provider = super.getAccessibilityNodeProvider() ?: return null
        if (provider !== source) {
            source = provider
            wrapped = ActivatingNodeProvider(provider, onActivation)
        }
        return wrapped
    }

    override fun performAccessibilityAction(action: Int, arguments: Bundle?): Boolean {
        if (action == AccessibilityNodeInfo.ACTION_CLICK) onActivation()
        return super.performAccessibilityAction(action, arguments)
    }
}

/** [source], unchanged, except that a click a service performs on any of its nodes is reported first. */
internal class ActivatingNodeProvider(private val source: AccessibilityNodeProvider, private val onActivation: () -> Unit) : AccessibilityNodeProvider() {
    override fun createAccessibilityNodeInfo(virtualViewId: Int): AccessibilityNodeInfo? = source.createAccessibilityNodeInfo(virtualViewId)

    override fun addExtraDataToAccessibilityNodeInfo(virtualViewId: Int, info: AccessibilityNodeInfo, extraDataKey: String, arguments: Bundle?) =
        source.addExtraDataToAccessibilityNodeInfo(virtualViewId, info, extraDataKey, arguments)

    override fun findAccessibilityNodeInfosByText(text: String, virtualViewId: Int): MutableList<AccessibilityNodeInfo>? =
        source.findAccessibilityNodeInfosByText(text, virtualViewId)

    override fun findFocus(focus: Int): AccessibilityNodeInfo? = source.findFocus(focus)

    override fun performAction(virtualViewId: Int, action: Int, arguments: Bundle?): Boolean {
        if (action == AccessibilityNodeInfo.ACTION_CLICK) onActivation()
        return source.performAction(virtualViewId, action, arguments)
    }
}
