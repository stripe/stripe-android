package com.stripe.hcaptcha.webview

import android.content.Context
import android.os.Build
import androidx.fragment.app.FragmentActivity
import com.google.common.truth.Truth.assertThat
import com.stripe.hcaptcha.HCaptchaStateListener
import com.stripe.hcaptcha.config.HCaptchaConfig
import com.stripe.hcaptcha.config.HCaptchaInternalConfig
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [Build.VERSION_CODES.TIRAMISU])
class HCaptchaHeadlessWebViewTest {

    @Test
    fun `reset after load destroys webview and ignores subsequent calls`() {
        val activity = Robolectric.buildActivity(FragmentActivity::class.java).setup().get()
        val headlessWebView = createHeadlessWebView(activity)

        headlessWebView.onLoaded()
        headlessWebView.reset()

        assertThat(shadowOf(headlessWebView.webViewHelper.webView).wasDestroyCalled()).isTrue()

        headlessWebView.reset()
        headlessWebView.startVerification(activity)
    }

    @Test
    fun `reset before load destroys webview immediately`() {
        val activity = Robolectric.buildActivity(FragmentActivity::class.java).setup().get()
        val headlessWebView = createHeadlessWebView(activity)

        headlessWebView.reset()

        assertThat(shadowOf(headlessWebView.webViewHelper.webView).wasDestroyCalled()).isTrue()

        headlessWebView.onLoaded()
        headlessWebView.startVerification(activity)
    }

    @Test
    fun `headless WebView created from an application context loads and executes`() {
        val application = RuntimeEnvironment.getApplication()
        val headlessWebView = createHeadlessWebView(application)
        val webView = headlessWebView.webViewHelper.webView

        assertThat(webView.context).isNotSameInstanceAs(application)
        assertThat(webView.context.resources.configuration).isEqualTo(application.resources.configuration)
        assertThat(webView.context.packageName).isEqualTo(application.packageName)
        assertThat(shadowOf(webView).lastLoadDataWithBaseURL).isNotNull()

        headlessWebView.startVerification(application)
        assertThat(shadowOf(webView).lastLoadedUrl).isNull()

        headlessWebView.onLoaded()
        assertThat(shadowOf(webView).lastLoadedUrl).isEqualTo("javascript:resetAndExecute();")
    }

    private fun createHeadlessWebView(context: Context): HCaptchaHeadlessWebView {
        return HCaptchaHeadlessWebView(
            context = context,
            config = HCaptchaConfig(siteKey = "test_site_key"),
            internalConfig = HCaptchaInternalConfig(),
            listener = HCaptchaStateListener(
                onOpen = {},
                onSuccess = {},
                onFailure = {},
            ),
        )
    }
}
