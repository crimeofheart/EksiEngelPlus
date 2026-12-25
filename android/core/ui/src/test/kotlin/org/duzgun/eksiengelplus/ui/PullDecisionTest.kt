package org.duzgun.eksiengelplus.ui

import com.google.common.truth.Truth.assertWithMessage
import org.junit.Test

/**
 * The decision behind pull-to-refresh on the browser.
 *
 * A downward drag must belong to whatever is under the finger if anything
 * there can still scroll up (a long message body, a popup, a reply box). The
 * page answers asynchronously, so the native side waits rather than guessing.
 */
class PullDecisionTest {

    private fun down(initial: PullDecision.State) =
        PullDecision().apply { onDown(initial) }

    @Test fun `page at top with nothing scrollable allows the pull`() {
        val d = down(PullDecision.State.ALLOW)
        assertWithMessage("expected a refreshable touch to be claimable")
            .that(d.mayIntercept()).isTrue()
    }

    @Test fun `inner content that can scroll up keeps the drag`() {
        val d = down(PullDecision.State.BLOCK)
        d.onMove(0f, 40f, 8f)
        assertWithMessage("drag on scrollable inner content must not be claimed for refresh")
            .that(d.mayIntercept()).isFalse()
    }

    @Test fun `a pending page answer is never guessed while waiting`() {
        val d = down(PullDecision.State.PENDING)
        d.onMove(0f, 40f, 8f)
        assertWithMessage("pending answer must defer to the page instead of claiming the drag")
            .that(d.mayIntercept()).isFalse()
    }

    @Test fun `the page answer resolves a pending touch`() {
        val allow = down(PullDecision.State.PENDING)
        allow.onAnswer(true)
        assertWithMessage("canPull=true must allow refresh")
            .that(allow.mayIntercept()).isTrue()

        val block = down(PullDecision.State.PENDING)
        block.onAnswer(false)
        assertWithMessage("canPull=false must keep the drag off refresh")
            .that(block.mayIntercept()).isFalse()
    }

    @Test fun `unknown answer fails open so pull-to-refresh is never left off`() {
        val d = down(PullDecision.State.PENDING)
        d.onAnswer(null)
        assertWithMessage("no page guard (page script did not run) must behave like before")
            .that(d.mayIntercept()).isTrue()
    }

    @Test fun `horizontal drag stays refused for the rest of the gesture`() {
        val d = down(PullDecision.State.ALLOW)
        d.onMove(30f, 20f, 8f)
        d.onMove(0f, 100f, 8f)
        assertWithMessage("a horizontal gesture must never flip to refresh")
            .that(d.mayIntercept()).isFalse()
    }

    @Test fun `a diagonal tie goes to refresh`() {
        val d = down(PullDecision.State.ALLOW)
        d.onMove(30f, 30f, 8f)
        assertWithMessage("an even diagonal is not evidence of sideways intent")
            .that(d.mayIntercept()).isTrue()
    }

    @Test fun `pinch gesture is never claimed`() {
        val d = down(PullDecision.State.ALLOW)
        d.onPointerDown()
        d.onMove(0f, 40f, 8f)
        assertWithMessage("multi-touch pinch must not trigger refresh")
            .that(d.mayIntercept()).isFalse()
    }

    @Test fun `reaching the top mid-drag stays blocked until the next touch`() {
        val d = down(PullDecision.State.BLOCK)
        d.onMove(0f, 40f, 8f)
        assertWithMessage("the same finger reaching the top must not flip to refresh")
            .that(d.mayIntercept()).isFalse()
        d.onUp()
        d.onDown(PullDecision.State.ALLOW)
        assertWithMessage("a fresh touch at the top may refresh")
            .that(d.mayIntercept()).isTrue()
    }

    @Test fun `a new touch resets blocked, horizontal and multi-touch state`() {
        val d = PullDecision()
        d.onDown(PullDecision.State.BLOCK)
        d.onMove(40f, 10f, 8f)
        d.onPointerDown()
        d.onUp()

        d.onDown(PullDecision.State.ALLOW)
        assertWithMessage("a fresh touch at the top must be able to refresh")
            .that(d.mayIntercept()).isTrue()
    }

    @Test fun `a late answer from an earlier touch is ignored`() {
        val d = PullDecision()
        d.onDown(PullDecision.State.ALLOW)
        d.onAnswer(false)
        assertWithMessage("an answer arriving after resolution must not disable the current touch")
            .that(d.mayIntercept()).isTrue()
    }

    @Test fun `an unanswered page times out to allow the current touch`() {
        val d = down(PullDecision.State.PENDING)
        d.onTimeout()
        assertWithMessage("after the native deadline no answer must count as allow, not dead refresh")
            .that(d.mayIntercept()).isTrue()
    }

    @Test fun `a late page answer after the timeout is ignored`() {
        val d = down(PullDecision.State.PENDING)
        d.onTimeout()
        d.onAnswer(false)
        assertWithMessage("a page answer arriving after the timeout must not revoke the allowed touch")
            .that(d.mayIntercept()).isTrue()
    }

    @Test fun `timeout does not change an already resolved blocked touch`() {
        val d = down(PullDecision.State.PENDING)
        d.onAnswer(false)
        d.onTimeout()
        assertWithMessage("timeout only resolves a pending decision, never an answered block")
            .that(d.mayIntercept()).isFalse()
    }
}
