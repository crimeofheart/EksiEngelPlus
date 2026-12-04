package org.duzgun.eksiengelplus

import android.os.Bundle
import android.os.Parcel
import android.webkit.WebBackForwardList
import android.webkit.WebView

/**
 * Writes and restores the browser screen's instance state with a hard ceiling.
 *
 * `onSaveInstanceState` runs every time the app leaves the foreground, and its
 * Bundle crosses a Binder transaction with a ~1 MB limit shared by everything
 * the process saves. `WebView.saveState` writes the entire back/forward list, so
 * a long reading session in one title can grow that Bundle without bound and
 * turn a HOME press into a fatal `TransactionTooLargeException`.
 *
 * The address and reading offset are always written when the address is sane:
 * together they are a few hundred bytes and they are the fallback that survives
 * every decision below. The WebView state is measured before it is copied in and
 * dropped above [MAX_WEB_STATE_BYTES], or when the total would exceed
 * [MAX_CONTRIBUTION_BYTES]. The saved page then restarts the history at itself.
 * That is a real degradation (back no longer reaches the pages before it) but it
 * costs the user one back step instead of the whole app.
 */
internal object BrowserSavedState {

    /** The address the page had, including in-page `pushState` addresses. */
    const val KEY_URL = "org.duzgun.eksiengelplus.BrowserActivity.URL"

    /** The page's reported reading offset; a WebView's `View.getScrollY()` is 0. */
    const val KEY_SCROLL_Y = "org.duzgun.eksiengelplus.BrowserActivity.SCROLL_Y"

    /** Set next to a copied-in WebView state, so a restore never runs without one. */
    const val KEY_WEB_STATE = "org.duzgun.eksiengelplus.BrowserActivity.WEB_STATE"

    /**
     * Ceiling for the serialized history alone.
     *
     * Leaves room under the 100 KB target for the address, the offset and the
     * framework's own saved state. The owner's titles reach hundreds of pages, so
     * the cap is about keeping the Bundle flat, not about covering every history.
     */
    const val MAX_WEB_STATE_BYTES = 64 * 1024

    /** Everything this screen may add to the Activity's Bundle. */
    const val MAX_CONTRIBUTION_BYTES = 100 * 1024

    /**
     * Longest address worth saving.
     *
     * Ekşi addresses are short. A page whose URL is longer than this is carrying
     * something unusual (a tracking parameter storm, a data-shaped query), and
     * saving it costs the Bundle more than the page is worth; the fallback then
     * opens the base page instead.
     */
    const val MAX_URL_CHARS = 8 * 1024

    /**
     * Writes the state and returns the measured size of the WebView part, or 0
     * when there was none. [maxWebStateBytes] and [maxContributionBytes] are
     * explicit so a test can force a fallback without a history that large.
     */
    fun write(
        web: WebView,
        outState: Bundle,
        scrollY: Int,
        maxWebStateBytes: Int = MAX_WEB_STATE_BYTES,
        maxContributionBytes: Int = MAX_CONTRIBUTION_BYTES,
    ): Int {
        web.url?.takeIf { it.startsWith("http") && it.length <= MAX_URL_CHARS }
            ?.let { outState.putString(KEY_URL, it) }
        outState.putInt(KEY_SCROLL_Y, scrollY)

        val webState = Bundle()
        val list = web.saveState(webState) ?: return 0
        val size = parcelSize(webState)
        // One entry is the page itself; without the list there is nothing for
        // restoreState to give back and the URL fallback is enough.
        if (list.size <= 1 || size > maxWebStateBytes) return size

        // Measure everything this screen adds before copying the history in: the
        // per-state cap alone does not bound a short history plus a long address.
        val contribution = Bundle()
        outState.getString(KEY_URL)?.let { contribution.putString(KEY_URL, it) }
        contribution.putInt(KEY_SCROLL_Y, scrollY)
        contribution.putAll(webState)
        contribution.putBoolean(KEY_WEB_STATE, true)
        if (parcelSize(contribution) > maxContributionBytes) return size

        outState.putAll(webState)
        outState.putBoolean(KEY_WEB_STATE, true)
        return size
    }

    /**
     * Puts the page back: the saved WebView state when it is usable, otherwise
     * the saved address, the intent's address, and finally the home page.
     *
     * `restoreState` returns null for state written by a different WebView
     * version, or for state it cannot read. Without this fallback nothing loads
     * at all and the user gets a blank screen after an update.
     */
    fun restore(web: WebView, saved: Bundle?, requested: String?, base: String): Boolean {
        if (saved?.containsKey(KEY_WEB_STATE) == true) {
            val restored: WebBackForwardList? = runCatching { web.restoreState(saved) }.getOrNull()
            if (restored != null && restored.size > 1) return true
        }
        val url = saved?.getString(KEY_URL)?.takeIf { it.startsWith("http") } ?: requested ?: base
        web.loadUrl(url)
        return false
    }

    /**
     * Whether the saved reading offset belongs to the page that just finished.
     *
     * The first `onPageFinished` after a restore can be a redirect target or an
     * error page; applying the offset there and then opening the intended page at
     * the top is worse than not applying it. Fragments are ignored because a
     * `#entry` anchor is the site aiming at its own place.
     */
    fun offsetApplies(savedUrl: String?, finishedUrl: String?): Boolean =
        savedUrl != null && finishedUrl != null &&
            normalize(savedUrl) == normalize(finishedUrl)

    /** Fragments are the site's own anchors; a bare origin and its slash are one page. */
    private fun normalize(url: String): String = url.substringBefore('#').trimEnd('/')

    /** The serialized size of [bundle], without crossing any Binder boundary. */
    fun parcelSize(bundle: Bundle): Int {
        val parcel = Parcel.obtain()
        return try {
            parcel.writeBundle(bundle)
            parcel.dataSize()
        } finally {
            parcel.recycle()
        }
    }
}
