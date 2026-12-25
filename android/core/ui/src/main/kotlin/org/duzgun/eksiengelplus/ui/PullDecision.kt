package org.duzgun.eksiengelplus.ui

import kotlin.math.abs

/**
 * Per-touch state behind the browser's pull-to-refresh decision.
 *
 * Kept free of Android types so every rule can be tested on the JVM:
 *
 *  - a new touch starts fresh; nothing carries over from the previous gesture;
 *  - a horizontal drag or a second finger refuses refresh until the finger lifts;
 *  - while the page's answer is pending the drag is never claimed, so content
 *    that can still scroll up keeps the gesture;
 *  - if the page does not answer within the native deadline, [onTimeout] fails
 *    open to ALLOW for that touch, so pull-to-refresh is never left dead;
 *  - no answer (guard missing or page script did not run) fails open to ALLOW,
 *    so the gesture behaves as it did before this guard existed.
 */
class PullDecision {
    enum class State { ALLOW, BLOCK, PENDING }

    var state: State = State.ALLOW
        private set

    private var horizontal = false
    private var multiTouch = false

    fun onDown(initial: State) {
        state = initial
        horizontal = false
        multiTouch = false
    }

    fun onMove(dx: Float, dy: Float, touchSlop: Float) {
        // Strictly greater, so a perfectly diagonal drag goes to the refresh
        // rather than to the page: a tie is not evidence of sideways intent.
        if (abs(dx) > touchSlop && abs(dx) > abs(dy)) horizontal = true
    }

    fun onPointerDown() {
        multiTouch = true
    }

    /** Applies the page's answer only while this touch is still waiting for one. */
    fun onAnswer(canPull: Boolean?) {
        if (state != State.PENDING) return
        state = if (canPull == false) State.BLOCK else State.ALLOW
    }

    /**
     * The native side waited out its short deadline for this touch with no
     * answer (renderer stuck or page hung). Fail open to ALLOW for this touch;
     * a page answer arriving afterwards is stale and ignored by [onAnswer].
     */
    fun onTimeout() {
        if (state == State.PENDING) state = State.ALLOW
    }

    fun mayIntercept(): Boolean =
        state == State.ALLOW && !horizontal && !multiTouch

    fun onUp() {
        state = State.ALLOW
        horizontal = false
        multiTouch = false
    }
}
