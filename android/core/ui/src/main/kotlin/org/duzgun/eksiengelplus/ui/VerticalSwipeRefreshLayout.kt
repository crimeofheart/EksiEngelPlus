package org.duzgun.eksiengelplus.ui

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.util.AttributeSet
import android.util.Log
import android.view.MotionEvent
import android.view.ViewConfiguration
import androidx.swiperefreshlayout.widget.SwipeRefreshLayout
import kotlin.math.abs

/**
 * A SwipeRefreshLayout that only claims a drag which is actually vertical.
 *
 * The stock one decides on Y movement alone: it never compares the drag against
 * how far it has travelled sideways, so a horizontal swipe with any downward
 * drift is taken as a pull-to-refresh the moment the Y delta clears touch slop.
 * On the browser that is the tab swipe, and losing it mid-gesture is worse than
 * merely not working -- interception delivers ACTION_CANCEL to the child, the
 * page's own handler is left holding a half-finished drag, and the surface stays
 * translated wherever the finger happened to be.
 *
 * `requestDisallowInterceptTouchEvent` is not the fix, though the WebView does
 * call it when a page's touch handler consumes the gesture: SwipeRefreshLayout
 * deliberately ignores that request for any child with nested scrolling
 * disabled, which a plain WebView is. The child cannot defend itself here, so
 * the decision has to be made on this side.
 *
 * Once a gesture is judged horizontal it stays that way until the finger lifts.
 * Re-deciding per event would hand the drag over halfway through, which is the
 * behaviour this exists to prevent.
 */
fun interface PullGuard {
    /**
     * Asks the page whether a downward drag starting at the normalised point
     * may become a refresh. Must call [complete] once, with null when the page
     * cannot answer.
     */
    fun query(xFraction: Float, yFraction: Float, complete: (Boolean?) -> Unit)
}

class VerticalSwipeRefreshLayout @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
) : SwipeRefreshLayout(context, attrs) {

    companion object {
        /**
         * How long one touch may wait for the page's answer before the drag is
         * allowed to refresh. A hung renderer must never leave refresh dead.
         */
        const val ANSWER_TIMEOUT_MS = 500L

        /**
         * Debug-only tracing of the interception decision, for measuring a page
         * that has stopped answering swipes. Off unless a screen turns it on.
         */
        @Volatile
        var debugLogging = false
    }

    private val touchSlop = ViewConfiguration.get(context).scaledTouchSlop
    private val handler = Handler(Looper.getMainLooper())

    private var downX = 0f
    private var downY = 0f
    private val decision = PullDecision()
    private var pullRequest = 0
    private var answerTimeout: Runnable? = null

    private fun cancelAnswerTimeout() {
        answerTimeout?.let { handler.removeCallbacks(it) }
        answerTimeout = null
    }

    /**
     * Optional page probe, set by the browser. Null (Listeler, İşlem durumu)
     * keeps the old behaviour: a vertical drag at the top refreshes.
     */
    var pullGuard: PullGuard? = null

    override fun onInterceptTouchEvent(ev: MotionEvent): Boolean {
        val action = ev.actionMasked
        val intercepted = when (action) {
            MotionEvent.ACTION_DOWN -> {
                downX = ev.x
                downY = ev.y
                cancelAnswerTimeout()
                val guard = pullGuard
                val request = ++pullRequest
                decision.onDown(
                    if (guard == null) PullDecision.State.ALLOW else PullDecision.State.PENDING,
                )
                if (guard != null) {
                    val width = width.coerceAtLeast(1).toFloat()
                    val height = height.coerceAtLeast(1).toFloat()
                    val timeout = Runnable {
                        if (request == pullRequest) decision.onTimeout()
                    }
                    answerTimeout = timeout
                    handler.postDelayed(timeout, ANSWER_TIMEOUT_MS)
                    guard.query(ev.x / width, ev.y / height) { canPull ->
                        if (request == pullRequest) {
                            cancelAnswerTimeout()
                            decision.onAnswer(canPull)
                        }
                    }
                }
                // Always seen, so super's own drag state starts from this touch.
                super.onInterceptTouchEvent(ev)
                false
            }

            MotionEvent.ACTION_POINTER_DOWN -> {
                decision.onPointerDown()
                false
            }

            MotionEvent.ACTION_MOVE -> {
                decision.onMove(ev.x - downX, ev.y - downY, touchSlop.toFloat())
                // While the page's answer is pending, or when it said the drag
                // belongs to inner content, super never sees the move -- so it
                // cannot start a refresh and cancel the page's own scroll.
                if (decision.mayIntercept()) super.onInterceptTouchEvent(ev) else false
            }

            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                // Invalidate any in-flight page answer for this touch.
                pullRequest++
                cancelAnswerTimeout()
                val result = if (decision.mayIntercept()) super.onInterceptTouchEvent(ev) else false
                decision.onUp()
                result
            }

            else -> if (decision.mayIntercept()) super.onInterceptTouchEvent(ev) else false
        }
        if (debugLogging) {
            Log.d(
                "SwipeRefreshGate",
                "intercept a=$action y=${ev.y.toInt()} state=${decision.state} " +
                    "mayIntercept=${decision.mayIntercept()} " +
                    "childCanScrollUp=${canChildScrollUp()} intercepted=$intercepted " +
                    "isRefreshing=$isRefreshing",
            )
        }
        return intercepted
    }
}
