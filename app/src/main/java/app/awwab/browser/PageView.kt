package app.awwab.browser

import android.annotation.SuppressLint
import android.content.Context
import android.view.MotionEvent
import org.mozilla.geckoview.GeckoView
import org.mozilla.geckoview.PanZoomController
import org.mozilla.geckoview.PanZoomController.InputResultDetail

/**
 * GeckoView that remembers how the page handled the last touch, so pull-to-refresh starts only when
 * the page itself is at its top and wouldn't scroll (same rule as Firefox for Android).
 */
class PageView(context: Context) : GeckoView(context) {
    @Volatile private var detail: InputResultDetail? = null

    /** Called once per gesture when the finger starts panning (or a second finger lands for a pinch). */
    var onPanStart: (() -> Unit)? = null
    private val slop = android.view.ViewConfiguration.get(context).scaledTouchSlop
    private var downX = 0f
    private var downY = 0f
    private var panning = false

    val canPullToRefresh: Boolean
        get() {
            val d = detail ?: return false
            val byBrowser = d.handledResult() == PanZoomController.INPUT_RESULT_HANDLED ||
                d.handledResult() == PanZoomController.INPUT_RESULT_UNHANDLED
            val canScrollUp = d.scrollableDirections() and PanZoomController.SCROLLABLE_FLAG_TOP != 0
            val overscrollsVertically = d.overscrollDirections() and PanZoomController.OVERSCROLL_FLAG_VERTICAL != 0
            return byBrowser && !canScrollUp && overscrollsVertically
        }

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(event: MotionEvent): Boolean {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> { detail = null; downX = event.x; downY = event.y; panning = false }
            MotionEvent.ACTION_POINTER_DOWN -> if (!panning) { panning = true; onPanStart?.invoke() }
            MotionEvent.ACTION_MOVE -> if (!panning && Math.hypot((event.x - downX).toDouble(), (event.y - downY).toDouble()) > slop) {
                panning = true; onPanStart?.invoke()
            }
        }
        onTouchEventForDetailResult(event).accept({ d -> if (event.actionMasked == MotionEvent.ACTION_DOWN) detail = d }, { })
        return true
    }
}
