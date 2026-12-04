package org.duzgun.eksiengelplus

import android.os.SystemClock
import android.webkit.WebView
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import org.junit.Test
import org.junit.runner.RunWith

/**
 * A recreation puts the page back at the reading offset it had.
 *
 * A theme switch, a font-size change and process death recreate the activity and
 * therefore the WebView; restoring the address alone would open the right page at
 * the top. The offset is reported by the page (a WebView's View.getScrollY() is
 * always 0) and applied when the saved page finishes loading.
 */
@RunWith(AndroidJUnit4::class)
class RecreationKeepsScrollTest {

    private val instrumentation = InstrumentationRegistry.getInstrumentation()

    @Test
    fun aRecreationKeepsTheReadingOffset() {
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

            // The live home page is the page under test: its address is a real
            // https URL (a loadDataWithBaseURL document reports about:blank,
            // which the app deliberately does not save).
            waitFor("a page long enough to scroll") {
                val height = eval(
                    scenario,
                    web,
                    "Math.max(document.body.scrollHeight, document.documentElement.scrollHeight)",
                ).toIntOrNull() ?: 0
                height > 2400
            }
            scenario.onActivity {
                web!!.evaluateJavascript("window.scrollTo(0, 1200)", null)
            }
            waitFor("the page to be scrolled") {
                eval(scenario, web, "Math.round(window.scrollY)").toIntOrNull() == 1200
            }
            // The page reports its offset on a 250 ms debounce.
            Thread.sleep(800)
            val before = eval(scenario, web, "Math.round(window.scrollY)").toInt()
            assertThat(before).isAtLeast(1200)

            scenario.recreate()

            waitFor("the recreated page", timeoutMs = 30_000) {
                var finished = false
                scenario.onActivity { activity ->
                    web = activity.findViewById(R.id.web)
                    finished = web?.url != null && web!!.progress == 100
                }
                finished
            }
            waitFor("the reading offset to come back", timeoutMs = 15_000) {
                val y = runCatching {
                    eval(scenario, web, "Math.round(window.scrollY)").toIntOrNull() ?: 0
                }.getOrDefault(0)
                y >= before - 100
            }
            val after = eval(scenario, web, "Math.round(window.scrollY)").toInt()
            assertWithMessage("the recreation moved the reading place")
                .that(after).isWithin(100).of(before)
        }
    }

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
