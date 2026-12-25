package org.duzgun.eksiengelplus

import com.google.common.truth.Truth.assertThat
import java.io.File
import org.junit.Test

/** Wiring for android-pull-refresh-inner-scroll, read from the sources that assemble it. */
class PullRefreshWiringTest {

    private val activity =
        File("src/main/kotlin/org/duzgun/eksiengelplus/BrowserActivity.kt").readText()
    private val bridgeHost =
        File("../webview/src/main/kotlin/org/duzgun/eksiengelplus/webview/BridgeHost.kt").readText()
    private val guardScript = File("../webview/src/main/assets/pull_guard.js")
    private val swipeLayout =
        File("../core/ui/src/main/kotlin/org/duzgun/eksiengelplus/ui/VerticalSwipeRefreshLayout.kt")
            .readText()
    private val settingsStrings =
        File("../feature/settings/src/main/res/values/strings.xml").readText()

    @Test fun `the browser asks the page before claiming a downward drag`() {
        assertThat(activity).contains("webRefresh.pullGuard =")
        assertThat(activity).contains("__eksiEngelPullGuard")
        assertThat(activity).contains("web.evaluateJavascript(js)")
    }

    @Test fun `the guard script is injected with the existing bridge document-start script`() {
        assertThat(guardScript.exists()).isTrue()
        assertThat(bridgeHost).contains("pull_guard.js")
        assertThat(bridgeHost).contains("\"\\n\" + bridge")
    }

    @Test fun `an unanswered page releases the touch after a short native deadline`() {
        assertThat(swipeLayout).contains("ANSWER_TIMEOUT_MS = 500L")
        assertThat(swipeLayout).contains("postDelayed")
        assertThat(swipeLayout).contains("decision.onTimeout()")
    }

    @Test fun `the browsing help keeps the menu list and its note together`() {
        val note = "Ayarlarda <b>engellemek yerine sessize al</b> açıksa bu maddeler"
        val lastMenu = "• <b>Başlık menüsü</b>"
        val listEnd = settingsStrings.indexOf(lastMenu)
        val noteAt = settingsStrings.indexOf(note)
        assertThat(listEnd).isAtLeast(0)
        assertThat(noteAt).isGreaterThan(listEnd)
        assertThat(settingsStrings.substring(listEnd, noteAt)).contains("son 24 saat veya tümü")
        assertThat(settingsStrings.substring(listEnd, noteAt).contains("Uzun bir mesaj")).isFalse()
        assertThat(settingsStrings.substring(noteAt)).contains("Uzun bir mesaj")
    }
}
