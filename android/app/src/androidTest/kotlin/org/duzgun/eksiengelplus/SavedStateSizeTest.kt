package org.duzgun.eksiengelplus

import android.os.Bundle
import android.os.SystemClock
import android.webkit.WebView
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import java.util.concurrent.atomic.AtomicInteger
import org.junit.Test
import org.junit.runner.RunWith

/**
 * The browser's saved state stays under the Binder-sized ceiling.
 *
 * `onSaveInstanceState` runs on every trip to the background, not only on a
 * recreation, so a long reading session must not put an unbounded back/forward
 * list into that Bundle. This builds a history well past a real session's and
 * measures what would be written.
 */
@RunWith(AndroidJUnit4::class)
class SavedStateSizeTest {

    private val instrumentation = InstrumentationRegistry.getInstrumentation()

    @Test
    fun aLongHistoryIsCappedAndTheAddressSurvives() {
        val requests = AtomicInteger()
        shell("pm grant " + instrumentation.targetContext.packageName + " android.permission.POST_NOTIFICATIONS")
        ActivityScenario.launch(BrowserActivity::class.java).use { scenario ->
            var web: WebView? = null
            scenario.onActivity { web = it.findViewById(R.id.web) }
            awaitBrowserOnTop()
            waitFor("the activity's first load to finish", timeoutMs = 30_000) {
                var finished = false
                scenario.onActivity { finished = web?.url != null && web!!.progress == 100 }
                finished
            }

            scenario.onActivity {
                web!!.webViewClient = fixtureClient(requests)
                web!!.loadUrl("https://eksisozluk.com/start")
            }
            waitFor("the fixture") {
                var ok = false
                scenario.onActivity { ok = web!!.url?.endsWith("/start") == true && web!!.progress == 100 }
                ok
            }

            // 60 document loads plus 5 in-page entries: past the owner's worst
            // real session and enough for the list to dominate the Bundle.
            for (i in 1..60) {
                scenario.onActivity { web!!.loadUrl("https://eksisozluk.com/page/$i") }
                waitFor("page $i") {
                    var loaded = false
                    scenario.onActivity {
                        loaded = web!!.url?.endsWith("/page/$i") == true && web!!.progress == 100
                    }
                    loaded
                }
            }
            scenario.onActivity {
                web!!.evaluateJavascript(
                    (1..5).joinToString(";") {
                        "history.pushState({}, '', '/page/$it?p=2')"
                    },
                    null,
                )
            }
            waitFor("the pushed entries") {
                var pushed = false
                scenario.onActivity { pushed = web!!.url?.endsWith("/page/5?p=2") == true }
                pushed
            }

            var entries = 0
            var rawStateBytes = 0
            scenario.onActivity {
                entries = web!!.copyBackForwardList().size
                val raw = Bundle()
                web!!.saveState(raw)
                rawStateBytes = BrowserSavedState.parcelSize(raw)
            }
            android.util.Log.i(
                "SavedStateSizeTest",
                "entries=$entries rawWebStateBytes=$rawStateBytes cap=${BrowserSavedState.MAX_WEB_STATE_BYTES}",
            )
            // Chromium keeps at most 50 back/forward entries, so 60 loads reach
            // the WebView's own ceiling as well as this test's.
            assertWithMessage("the test did not build enough history").that(entries).isAtLeast(50)

            var contributionBytes = 0
            val saved = Bundle()
            scenario.onActivity {
                val webStateBytes = BrowserSavedState.write(web!!, saved, 500)
                contributionBytes = BrowserSavedState.parcelSize(saved)
                android.util.Log.i(
                    "SavedStateSizeTest",
                    "webStateBytes=$webStateBytes contributionBytes=$contributionBytes",
                )
            }

            assertWithMessage("the browser's saved state exceeded its budget")
                .that(contributionBytes).isAtMost(BrowserSavedState.MAX_CONTRIBUTION_BYTES)
            assertThat(saved.containsKey(BrowserSavedState.KEY_URL)).isTrue()
            assertThat(saved.containsKey(BrowserSavedState.KEY_SCROLL_Y)).isTrue()
            // Below the cap the history is carried; above it, only the above.
            assertThat(saved.containsKey(BrowserSavedState.KEY_WEB_STATE))
                .isEqualTo(rawStateBytes <= BrowserSavedState.MAX_WEB_STATE_BYTES)

            // A history whose addresses are long enough to cross the cap: the
            // WebView's 50-entry limit does not bound the bytes, only the count.
            scenario.onActivity {
                web!!.evaluateJavascript(
                    (1..40).joinToString(";") {
                        "history.pushState({}, '', '/long/$it?q=" + "x".repeat(4000) + "')"
                    },
                    null,
                )
            }
            waitFor("the long addresses") {
                var pushed = false
                scenario.onActivity { pushed = web!!.url?.contains("/long/40?q=") == true }
                pushed
            }
            var longRawBytes = 0
            var longContributionBytes = 0
            val longSaved = Bundle()
            scenario.onActivity {
                val raw = Bundle()
                web!!.saveState(raw)
                longRawBytes = BrowserSavedState.parcelSize(raw)
                BrowserSavedState.write(web!!, longSaved, 500)
                longContributionBytes = BrowserSavedState.parcelSize(longSaved)
                android.util.Log.i(
                    "SavedStateSizeTest",
                    "longRawWebStateBytes=$longRawBytes longContributionBytes=$longContributionBytes",
                )
            }
            assertWithMessage("the long history did not cross the cap")
                .that(longRawBytes).isGreaterThan(BrowserSavedState.MAX_WEB_STATE_BYTES)
            assertThat(longSaved.containsKey(BrowserSavedState.KEY_WEB_STATE)).isFalse()
            assertThat(longSaved.getString(BrowserSavedState.KEY_URL)).contains("/long/40?q=")
            assertThat(longSaved.getInt(BrowserSavedState.KEY_SCROLL_Y)).isEqualTo(500)
            assertThat(longContributionBytes)
                .isAtMost(BrowserSavedState.MAX_CONTRIBUTION_BYTES)

            // An address longer than the sane limit is not saved at all.
            scenario.onActivity {
                web!!.evaluateJavascript(
                    "history.pushState({}, '', '/toobig?q=" + "y".repeat(9000) + "')",
                    null,
                )
            }
            waitFor("the oversized address") {
                var pushed = false
                scenario.onActivity { pushed = (web!!.url?.length ?: 0) > BrowserSavedState.MAX_URL_CHARS }
                pushed
            }
            val urlCapped = Bundle()
            scenario.onActivity { BrowserSavedState.write(web!!, urlCapped, 500) }
            assertThat(urlCapped.containsKey(BrowserSavedState.KEY_URL)).isFalse()
            assertThat(urlCapped.getInt(BrowserSavedState.KEY_SCROLL_Y)).isEqualTo(500)
            assertThat(BrowserSavedState.parcelSize(urlCapped))
                .isAtMost(BrowserSavedState.MAX_CONTRIBUTION_BYTES)

            // The cost of the address plus history, not of the history alone:
            // forcing the total below the state's size drops the history.
            val totalCapped = Bundle()
            scenario.onActivity {
                BrowserSavedState.write(web!!, totalCapped, 500, maxContributionBytes = 1)
            }
            assertThat(totalCapped.containsKey(BrowserSavedState.KEY_WEB_STATE)).isFalse()
            assertThat(totalCapped.containsKey(BrowserSavedState.KEY_SCROLL_Y)).isTrue()

            // A state this WebView cannot read must fall back to the saved address
            // instead of leaving the screen blank.
            val garbage = Bundle().apply {
                putBoolean(BrowserSavedState.KEY_WEB_STATE, true)
                putString("not-a-webview-state", "x")
                putString(BrowserSavedState.KEY_URL, "https://eksisozluk.com/from-saved")
                putInt(BrowserSavedState.KEY_SCROLL_Y, 500)
            }
            var restoredFromState = true
            scenario.onActivity {
                restoredFromState = BrowserSavedState.restore(
                    web!!,
                    garbage,
                    null,
                    "https://eksisozluk.com/",
                )
            }
            assertThat(restoredFromState).isFalse()
            waitFor("the saved address after a bad WebView state") {
                var loaded = false
                scenario.onActivity { loaded = web!!.url?.contains("/from-saved") == true }
                loaded
            }

            // Only the saved page takes the reading offset.
            assertThat(
                BrowserSavedState.offsetApplies(
                    "https://eksisozluk.com/a--1?p=2",
                    "https://eksisozluk.com/a--1?p=2",
                ),
            ).isTrue()
            assertThat(
                BrowserSavedState.offsetApplies(
                    "https://eksisozluk.com/a--1?p=2#entry",
                    "https://eksisozluk.com/a--1?p=2",
                ),
            ).isTrue()
            assertThat(
                BrowserSavedState.offsetApplies(
                    "https://eksisozluk.com/a--1?p=2",
                    "https://eksisozluk.com/entry/42",
                ),
            ).isFalse()
            assertThat(BrowserSavedState.offsetApplies(null, "https://eksisozluk.com/")).isFalse()

            // Force the fallback: an oversized state must still leave address and
            // offset, and nothing else.
            val forced = Bundle()
            scenario.onActivity { BrowserSavedState.write(web!!, forced, 500, maxWebStateBytes = 1) }
            assertThat(forced.containsKey(BrowserSavedState.KEY_WEB_STATE)).isFalse()
            assertThat(forced.getString(BrowserSavedState.KEY_URL)).startsWith("https://eksisozluk.com/")
            assertThat(forced.getInt(BrowserSavedState.KEY_SCROLL_Y)).isEqualTo(500)
            assertThat(BrowserSavedState.parcelSize(forced)).isLessThan(16 * 1024)
        }
    }

    private fun fixtureClient(requests: AtomicInteger) = object : android.webkit.WebViewClient() {
        override fun shouldInterceptRequest(
            view: WebView,
            request: android.webkit.WebResourceRequest,
        ): android.webkit.WebResourceResponse? {
            if (request.url.host == "eksisozluk.com") {
                requests.incrementAndGet()
                return android.webkit.WebResourceResponse(
                    "text/html",
                    "utf-8",
                    tallPage().byteInputStream(),
                )
            }
            return null
        }
    }

    private fun tallPage(): String = buildString {
        append("<!doctype html><html><head><meta name=\"viewport\" content=\"width=device-width\">")
        append("<style>body{margin:0}section{height:300px}</style></head><body>")
        for (i in 1..40) append("<section id=\"e$i\">entry $i</section>")
        append("</body></html>")
    }

    private fun awaitBrowserOnTop() {
        val deadline = SystemClock.uptimeMillis() + 15_000
        while (SystemClock.uptimeMillis() < deadline) {
            val top = shell("dumpsys activity activities")
                .lineSequence()
                .firstOrNull { it.contains("topResumedActivity") }
                .orEmpty()
            if (top.contains("BrowserActivity")) return
            if (top.contains("ReleaseNotesActivity") || top.contains("GrantPermissionsActivity")) {
                instrumentation.sendKeyDownUpSync(android.view.KeyEvent.KEYCODE_BACK)
            }
            Thread.sleep(300)
        }
        throw AssertionError("the browser never reached the top of the task")
    }

    private fun waitFor(what: String, timeoutMs: Long = 15_000, condition: () -> Boolean) {
        val deadline = SystemClock.uptimeMillis() + timeoutMs
        while (SystemClock.uptimeMillis() < deadline) {
            if (condition()) return
            instrumentation.waitForIdleSync()
            Thread.sleep(100)
        }
        throw AssertionError("timed out waiting for $what")
    }

    private fun shell(command: String): String =
        instrumentation.uiAutomation.executeShellCommand(command).use {
            android.os.ParcelFileDescriptor.AutoCloseInputStream(it).readBytes().decodeToString()
        }
}
