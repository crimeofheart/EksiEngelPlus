package org.duzgun.eksiengelplus

import android.content.res.Configuration
import android.os.SystemClock
import android.webkit.WebView
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import org.junit.After
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Rotating the browser keeps the page, the address and the reading place.
 *
 * A rotation used to recreate the activity, which destroyed its WebView; the new
 * activity then loaded the home page again. The owner sees "random entries" and
 * loses both the title they were reading and the back history.
 *
 * The fixture is served from a local HTTP server so the test can count requests:
 * after the rotation there must still be exactly one, which is what "no reload"
 * means. Its `history.pushState` mirrors what Ekşi does when the user pages
 * within a title -- the address changes without a document load.
 */
@RunWith(AndroidJUnit4::class)
class RotationKeepsPlaceTest {

    private val instrumentation = InstrumentationRegistry.getInstrumentation()

    /** The freeze is an instrumentation tool; release it so the device rotates normally. */
    @After
    fun unfreezeRotation() {
        instrumentation.uiAutomation.setRotation(android.app.UiAutomation.ROTATION_UNFREEZE)
    }

    @Test
    fun rotatingTheBrowserKeepsTheSamePageAndPlace() {
        shell("pm grant " + InstrumentationRegistry.getInstrumentation().targetContext.packageName + " android.permission.POST_NOTIFICATIONS")
        val requests = AtomicInteger()
        ActivityScenario.launch(BrowserActivity::class.java).use { scenario ->
            var web: WebView? = null
            scenario.onActivity { activity ->
                web = activity.findViewById(R.id.web)
            }

            // A fresh install opens the release-notes screen over the browser,
            // and it is then the top activity -- the one a rotation recreates.
            // Close it the way the user does, so the browser is what is on
            // screen. It is started asynchronously, so this waits for it.
            awaitBrowserOnTop()

            // The activity loads the live site first. Swap in the fixture only
            // after that load has finished, so the activity's own first load
            // cannot arrive later and replace what this test is looking at.
            waitFor("the activity's first load to finish", timeoutMs = 30_000) {
                var finished = false
                scenario.onActivity { finished = web?.url != null && web!!.progress == 100 }
                finished
            }

            scenario.onActivity {
                web!!.webViewClient = fixtureClient(requests)
                web!!.loadUrl(FIXTURE_URL)
            }
            waitFor("the fixture to render") {
                eval(scenario, web, "document.getElementById('e40') ? 'yes' : 'no'") == "yes"
            }

            scenario.onActivity {
                web!!.evaluateJavascript(
                    "history.pushState({}, '', '?p=3'); window.scrollTo(0, 1200);",
                    null,
                )
            }
            var state = ""
            waitFor("the fixture to be scrolled") {
                state = eval(scenario, web, "location.href + '|' + Math.round(window.scrollY)")
                state.endsWith("?p=3|1200")
            }
            assertWithMessage("fixture state: $state").that(state).endsWith("?p=3|1200")

            var activityBefore: BrowserActivity? = null
            var historyBefore = 0
            scenario.onActivity { activity ->
                activityBefore = activity
                historyBefore = web!!.copyBackForwardList().size
            }
            val scrollBefore = eval(scenario, web, "Math.round(window.scrollY)").toInt()
            assertWithMessage("the fixture should not have been refetched")
                .that(requests.get()).isEqualTo(1)

            rotateDevice(landscape = true)
            waitFor("landscape", timeoutMs = 20_000) {
                var landscape = false
                scenario.onActivity {
                    landscape = it.resources.configuration.orientation ==
                        Configuration.ORIENTATION_LANDSCAPE
                }
                landscape
            }

            var activityAfter: BrowserActivity? = null
            scenario.onActivity { activityAfter = it }
            assertWithMessage("rotation recreated the browser screen")
                .that(activityAfter).isSameInstanceAs(activityBefore)
            scenario.onActivity {
                assertWithMessage("rotation detached or replaced the WebView")
                    .that(web!!.parent != null).isTrue()
                assertThat(web!!.url).endsWith("?p=3")
                assertWithMessage("rotation lost the back history")
                    .that(web!!.canGoBack()).isTrue()
                assertThat(web!!.copyBackForwardList().size).isEqualTo(historyBefore)
            }
            val scrollAfter = eval(scenario, web, "Math.round(window.scrollY)").toInt()
            assertWithMessage("rotation moved the reading place")
                .that(scrollAfter).isWithin(8).of(scrollBefore)
            assertWithMessage("rotation reloaded the page")
                .that(requests.get()).isEqualTo(1)

            rotateDevice(landscape = false)
            waitFor("portrait", timeoutMs = 20_000) {
                var portrait = false
                scenario.onActivity {
                    portrait = it.resources.configuration.orientation ==
                        Configuration.ORIENTATION_PORTRAIT
                }
                portrait
            }
            assertWithMessage("rotating back reloaded the page")
                .that(requests.get()).isEqualTo(1)
        }
    }

    /**
     * Answers the fixture from memory under the real Ekşi origin.
     *
     * A local HTTP server is not usable here: the app targets the current SDK, so
     * cleartext is blocked and a self-signed HTTPS server would be rejected. The
     * interception also gives the request count that proves a rotation did not
     * reload the page.
     */
    private fun fixtureClient(requests: AtomicInteger) = object : android.webkit.WebViewClient() {
        override fun shouldInterceptRequest(
            view: WebView,
            request: android.webkit.WebResourceRequest,
        ): android.webkit.WebResourceResponse? {
            if (request.url.toString().startsWith(FIXTURE_URL)) {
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

    /** The evaluation is run on the UI thread and its JSON result decoded. */
    private fun eval(scenario: ActivityScenario<BrowserActivity>, web: WebView?, js: String): String {
        val done = CountDownLatch(1)
        var result = ""
        scenario.onActivity {
            web!!.evaluateJavascript(js) { value ->
                result = value
                done.countDown()
            }
        }
        check(done.await(20, TimeUnit.SECONDS)) { "script never returned" }
        return result.trim('"')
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

    private fun rotateDevice(landscape: Boolean) {
        instrumentation.uiAutomation.setRotation(
            if (landscape) android.app.UiAutomation.ROTATION_FREEZE_90
            else android.app.UiAutomation.ROTATION_FREEZE_0,
        )
    }

    /**
     * Closes the screen a fresh install puts on top of the browser.
     *
     * `connectedAndroidTest` uninstalls the app afterwards, so every run begins
     * with an empty data directory and the release-notes screen takes the top
     * spot. Back is a key event, so it goes to whichever screen is actually on
     * top, exactly as it would for the user.
     */
    private fun awaitBrowserOnTop() {
        val deadline = SystemClock.uptimeMillis() + 15_000
        var last = ""
        while (SystemClock.uptimeMillis() < deadline) {
            val dump = shell("dumpsys activity activities")
            val top = dump.lineSequence()
                .firstOrNull { it.contains("topResumedActivity") }
                .orEmpty()
            last = top.ifEmpty { dump.lineSequence().take(5).joinToString(" / ") }
            if (top.contains("BrowserActivity")) return
            if (top.contains("ReleaseNotesActivity") || top.contains("GrantPermissionsActivity")) {
                instrumentation.sendKeyDownUpSync(android.view.KeyEvent.KEYCODE_BACK)
            }
            Thread.sleep(300)
        }
        throw AssertionError("the browser never reached the top of the task; top was [$last]")
    }

    private fun shell(command: String): String =
        instrumentation.uiAutomation.executeShellCommand(command).use {
            android.os.ParcelFileDescriptor.AutoCloseInputStream(it).readBytes().decodeToString()
        }

    private fun tallPage(): String = buildString {
        append("<!doctype html><html><head><meta name=\"viewport\" content=\"width=device-width\">")
        append("<style>body{margin:0}section{height:300px;border-bottom:1px solid #ccc}</style>")
        append("</head><body>")
        for (i in 1..40) append("<section id=\"e$i\">entry $i</section>")
        append("</body></html>")
    }

    private companion object {
        const val FIXTURE_URL = "https://eksisozluk.com/fixture"
    }
}
