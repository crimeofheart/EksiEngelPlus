package org.duzgun.eksiengelplus.webview

import com.google.common.truth.Truth.assertThat
import java.io.File
import org.junit.Test

/**
 * Runs the page-side scroll detection against a fake DOM under Node.
 *
 * The detection itself lives in an asset, so the fake-DOM harness is the only
 * way to pin nested scrollers, hidden-overflow script scrolling, iframes and
 * the page scroller without a device.
 */
class PullGuardScriptTest {

    @Test fun `page-side detection covers every edge case`() {
        val script = File("src/test/js/pull_guard_test.mjs")
        assertThat(script.exists()).isTrue()
        val process = ProcessBuilder("node", script.path)
            .directory(File(".").absoluteFile)
            .redirectErrorStream(true)
            .start()
        val output = process.inputStream.bufferedReader().readText()
        val code = process.waitFor()
        assertThat(output).contains("all pull guard checks passed")
        assertThat(code).isEqualTo(0)
    }
}
