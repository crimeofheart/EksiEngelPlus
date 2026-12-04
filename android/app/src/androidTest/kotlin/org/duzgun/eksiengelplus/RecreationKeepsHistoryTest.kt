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
 * A recreation that cannot keep the WebView keeps its history.
 *
 * A theme switch or a process death recreates the activity, so the WebView and
 * its back stack are gone. Saving only the current address would leave the user
 * on the right page with nowhere to go back to: the title they came from is not
 * in the new WebView's history at all. `WebView.saveState`/`restoreState` is what
 * carries the list across.
 */
@RunWith(AndroidJUnit4::class)
class RecreationKeepsHistoryTest {

    private val instrumentation = InstrumentationRegistry.getInstrumentation()

    @Test
    fun aRecreationKeepsTheBackHistory() {
        // The permission dialog would sit over the recreated activity and keep it
        // from reaching RESUMED, which is what ActivityScenario.recreate waits for.
        shell("pm grant " + InstrumentationRegistry.getInstrumentation().targetContext.packageName + " android.permission.POST_NOTIFICATIONS")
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
                web!!.evaluateJavascript("history.pushState({}, '', '/bir-baslik--1?p=3')", null)
            }
            waitFor("the pushed address") {
                var pushed = false
                scenario.onActivity { pushed = web!!.url?.endsWith("?p=3") == true }
                pushed
            }

            var historyBefore = 0
            scenario.onActivity { historyBefore = web!!.copyBackForwardList().size }
            assertWithMessage("the fixture should have somewhere to go back to")
                .that(historyBefore).isAtLeast(2)

            scenario.recreate()
            waitFor("the history to come back", timeoutMs = 30_000) {
                var back = false
                scenario.onActivity { activity ->
                    // The recreation replaced the view; the old reference is dead.
                    web = activity.findViewById(R.id.web)
                    back = web?.canGoBack() == true
                }
                back
            }

            scenario.onActivity { activity ->
                web = activity.findViewById(R.id.web)
                assertWithMessage("the recreation lost the back history")
                    .that(web!!.copyBackForwardList().size)
                    .isAtLeast(historyBefore)
                assertThat(web!!.url).endsWith("?p=3")
            }
        }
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
