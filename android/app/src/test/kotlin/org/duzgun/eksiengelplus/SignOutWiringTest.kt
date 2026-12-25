package org.duzgun.eksiengelplus

import com.google.common.truth.Truth.assertThat
import java.io.File
import org.junit.Test

/** openspec change android-tap-to-logout: the sign-out link is only ever behind the question. */
class SignOutWiringTest {

    private val activity =
        File("src/main/kotlin/org/duzgun/eksiengelplus/BrowserActivity.kt").readText()

    private val load = "web.loadUrl(\"\$base/terk\")"

    @Test fun `tapping the session bar signs in or asks to sign out`() {
        assertThat(activity).contains("sessionBar.setOnClickListener { onSessionBarTapped() }")
        assertThat(activity).contains("is SessionState.LoggedIn -> confirmSignOut(state.nick)")
        assertThat(activity).contains("SessionState.LoggedOut -> openSignIn()")
    }

    @Test fun `signing in goes through the site's own link`() {
        // script.js identifies the signed-out page by the same id.
        val script = File("../../frontend/app/assets/js/script.js").readText()
        assertThat(script).contains("#top-login-link")
        assertThat(activity).contains("getElementById('top-login-link')")
    }

    @Test fun `the sign-out link is loaded only by the confirming button`() {
        assertThat(activity.split(load)).hasSize(2)
        val confirm = activity.substringAfter(".setPositiveButton(R.string.sign_out_confirm)")
            .substringBefore(".setNegativeButton(R.string.sign_out_cancel, null)")
        assertThat(confirm).contains(load)
    }
}
