package org.duzgun.eksiengelplus.webview

import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.webkit.WebViewFeature
import com.google.common.truth.Truth.assertThat
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Ekşi's "use our app" interstitial puts `overflow-y: hidden` on <html> through
 * the `.scroll-lock` class. Hiding the interstitial without releasing that class
 * leaves a page that looks normal, cannot be scrolled at all on touch, and makes
 * a downward drag raise the pull-to-refresh spinner halfway down the page -- the
 * "main screen is frozen" report.
 *
 * Releasing it is only safe for a lock the app caused: the site may raise a lock
 * of its own before the element it belongs to is visible, and stripping that
 * would let the page scroll behind an open dialog. So the bridge dismisses the
 * interstitial, waits a beat, and releases only then -- and never because of a
 * class change it did not cause.
 */
@RunWith(AndroidJUnit4::class)
class BridgeScrollLockTest {

    private val origin = "https://eksisozluk.com"

    @Before
    fun requireFeatures() {
        assumeTrue(WebViewFeature.isFeatureSupported(WebViewFeature.WEB_MESSAGE_LISTENER))
        assumeTrue(WebViewFeature.isFeatureSupported(WebViewFeature.DOCUMENT_START_SCRIPT))
    }

    @Test
    fun theInterstitialScrollLockIsReleasedWhenTheInterstitialIsHidden() {
        withBridge { scenario ->
            scenario.loadHtml(origin, INSTALL_FIXTURE)
            settle()
            settle()
            settle()

            assertThat(scenario.eval("document.getElementById('app-suggestion-container').style.display"))
                .isEqualTo("none")
            assertThat(scenario.eval("document.documentElement.className")).isEqualTo("")
        }
    }

    /** An earlier pass hid the container; the lock it left is still the app's. */
    @Test
    fun aScrollLockLeftBehindByTheInterstitialTheAppHidIsReleased() {
        withBridge { scenario ->
            scenario.loadHtml(origin, ORPHANED_LOCK_FIXTURE)
            settle()
            settle()
            settle()

            assertThat(scenario.eval("document.documentElement.className")).isEqualTo("")
        }
    }

    /**
     * The site locks first and shows the element a beat later. This is the case
     * the release must not touch: on the old code the class observer stripped the
     * lock before the overlay existed, and the page scrolled behind the menu.
     */
    @Test
    fun aScrollLockWhoseOverlayAppearsAStepLateIsKept() {
        withBridge { scenario ->
            scenario.loadHtml(origin, LATE_OVERLAY_FIXTURE)
            settle()
            settle()
            settle()

            assertThat(scenario.eval("document.documentElement.className")).contains("scroll-lock")
            assertThat(scenario.eval("getComputedStyle(document.documentElement).overflowY")).isEqualTo("hidden")
        }
    }

    /** A lock belonging to a menu that is open right now is the site's, not the app's. */
    @Test
    fun aScrollLockUnderAnOpenSiteMenuIsKept() {
        withBridge { scenario ->
            scenario.loadHtml(origin, OPEN_MENU_FIXTURE)
            settle()
            settle()

            assertThat(scenario.eval("document.documentElement.className")).contains("scroll-lock")
            assertThat(scenario.eval("getComputedStyle(document.documentElement).overflowY")).isEqualTo("hidden")
        }
    }

    /** A lock under something genuinely covering the page is not ours to remove. */
    @Test
    fun aScrollLockUnderAVisibleDialogIsKept() {
        withBridge { scenario ->
            scenario.loadHtml(origin, DIALOG_LOCK_FIXTURE)
            settle()
            settle()

            assertThat(scenario.eval("document.documentElement.className")).contains("scroll-lock")
        }
    }

    /**
     * The one dismissal is spent, not re-armed by every later scan.
     *
     * The selector pass leaves the hidden container's inline `display: none`
     * behind, so the "already hidden" branch used to fire on every scan and hand
     * the app a fresh dismissal. A lock the site then raised for its own panel --
     * before that panel was laid out -- was released on the strength of an
     * interstitial that had been dealt with long before.
     */
    @Test
    fun aLaterSiteLockIsNotReleasedByTheSpentDismissal() {
        withBridge { scenario ->
            scenario.loadHtml(origin, ORPHANED_LOCK_FIXTURE)
            settle()
            settle()
            settle()

            // The app's dismissal did its one release.
            assertThat(scenario.eval("document.documentElement.className")).isEqualTo("")

            // The site locks for a panel the app did not hide and has not built yet.
            scenario.eval("document.documentElement.classList.add('scroll-lock')")
            settle()
            settle()
            settle()

            assertThat(scenario.eval("document.documentElement.className")).contains("scroll-lock")
        }
    }

    private fun withBridge(block: (ActivityScenario<BridgeTestActivity>) -> Unit) {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val bridge = BridgeHost(
            context = context,
            allowedOrigins = setOf(origin),
            onEnqueue = {},
        )
        ActivityScenario.launch(BridgeTestActivity::class.java).use { scenario ->
            scenario.onActivity { activity ->
                bridge.install(activity.web, configJson = "{}", iconDataUri = "")
            }
            block(scenario)
        }
    }

    private companion object {
        /** The interstitial as the site ships it: covering, and holding the lock. */
        val INSTALL_FIXTURE = """
        <html class="scroll-lock"><body>
          <div id="content">bir başlık</div>
          <div id="app-suggestion-container" style="display:block;position:fixed;z-index:10001">
            <div id="app-suggestion-choices">
              ekşi sözlük'e devam et
              ekşi sözlük uygulaması
              tarayıcı
              <button id="close-app-suggestion">x</button>
            </div>
          </div>
        </body></html>
        """.trimIndent()

        /** The container is already hidden by the app's selector pass; the class is not. */
        val ORPHANED_LOCK_FIXTURE = """
        <html class="scroll-lock"><body>
          <div id="content">bir başlık</div>
          <div id="app-suggestion-container" style="display:none"></div>
        </body></html>
        """.trimIndent()

        /** The site locks, then builds the element it locked for 300 ms later. */
        val LATE_OVERLAY_FIXTURE = """
        <html class="scroll-lock"><head><style>.scroll-lock{overflow-y:hidden}</style>
        </head><body>
          <div id="content">bir başlık</div>
          <script>
            setTimeout(function () {
              var menu = document.createElement("div");
              menu.id = "mobile-menu";
              menu.style.cssText = "position:fixed;inset:0;z-index:500;height:100vh";
              menu.textContent = "gündem debe takip";
              document.body.appendChild(menu);
            }, 300);
          </script>
        </body></html>
        """.trimIndent()

        /** A site menu already open, locking the page behind it. */
        val OPEN_MENU_FIXTURE = """
        <html class="scroll-lock"><head><style>.scroll-lock{overflow-y:hidden}</style>
        </head><body>
          <div id="content">bir başlık</div>
          <div id="mobile-menu" style="display:block;position:fixed;inset:0;z-index:500;height:100vh">
            gündem debe takip
          </div>
        </body></html>
        """.trimIndent()

        /** A real dialog over a locked page: the lock must survive. */
        val DIALOG_LOCK_FIXTURE = """
        <html class="scroll-lock"><head><style>.scroll-lock{overflow-y:hidden}</style>
        </head><body>
          <div id="content">bir başlık</div>
          <div id="lightboxOverlay" style="display:block;position:fixed;z-index:1000;height:100vh">resim</div>
        </body></html>
        """.trimIndent()
    }
}
