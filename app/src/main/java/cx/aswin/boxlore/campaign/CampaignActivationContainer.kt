package cx.aswin.boxlore.campaign

import android.annotation.SuppressLint
import android.content.Context
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.accessibility.AccessibilityEvent
import android.widget.FrameLayout

/**
 * Holds the campaign web view and reports the listener's own activations of it to [onActivation]:
 * a tap (lifted within the touch slop, before a long press), a confirm key (Enter, the d-pad centre,
 * Space), or an accessibility click (TalkBack, Switch Access and Voice Access send no touches).
 * It only watches: every event still reaches the page.
 */
@SuppressLint("ViewConstructor") // Built in code only, never inflated.
internal class CampaignActivationContainer(context: Context, private val onActivation: () -> Unit) : FrameLayout(context) {
    private val touchSlop = ViewConfiguration.get(context).scaledTouchSlop
    private var down: MotionEvent? = null

    override fun dispatchTouchEvent(event: MotionEvent): Boolean {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                down?.recycle()
                down = MotionEvent.obtain(event)
            }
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
        if (event.action == KeyEvent.ACTION_UP && event.keyCode in CONFIRM_KEYS) onActivation()
        return super.dispatchKeyEvent(event)
    }

    override fun onRequestSendAccessibilityEvent(child: View, event: AccessibilityEvent): Boolean {
        if (event.eventType == AccessibilityEvent.TYPE_VIEW_CLICKED) onActivation()
        return super.onRequestSendAccessibilityEvent(child, event)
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
