package com.stripe.hcaptcha.webview

import android.content.Context
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.view.View
import android.webkit.WebView
import androidx.annotation.RestrictTo
import com.stripe.hcaptcha.HCaptchaException
import com.stripe.hcaptcha.HCaptchaStateListener
import com.stripe.hcaptcha.IHCaptchaVerifier
import com.stripe.hcaptcha.config.HCaptchaConfig
import com.stripe.hcaptcha.config.HCaptchaInternalConfig

@RestrictTo(RestrictTo.Scope.LIBRARY_GROUP)
internal class HCaptchaHeadlessWebView(
    context: Context,
    config: HCaptchaConfig,
    internalConfig: HCaptchaInternalConfig,
    private val listener: HCaptchaStateListener
) : IHCaptchaVerifier {
    internal val webViewHelper: HCaptchaWebViewHelper
    private var webViewLoaded = false
    private var destroyed = false
    private var shouldExecuteOnLoad = false

    init {
        val webViewContext = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && !context.isUiContext) {
            // Configuration contexts are allowed for ViewConfiguration on API 31+.
            context.createConfigurationContext(context.resources.configuration)
        } else {
            context
        }
        val webView: WebView = HCaptchaWebView(webViewContext)
        webView.visibility = View.GONE

        webViewHelper = HCaptchaWebViewHelper(
            Handler(Looper.getMainLooper()),
            webViewContext,
            config,
            internalConfig,
            this,
            listener,
            webView
        )
    }

    override fun startVerification(context: Context) {
        if (destroyed) {
            return
        }
        if (webViewLoaded) {
            // Safe to execute
            webViewHelper.resetAndExecute()
        } else {
            shouldExecuteOnLoad = true
        }
    }

    override fun onFailure(exception: HCaptchaException) {
        if (destroyed) {
            return
        }
        val silentRetry = webViewHelper.shouldRetry(exception)
        if (silentRetry) {
            webViewHelper.resetAndExecute()
        } else {
            listener.onFailure(exception)
        }
    }

    override fun onSuccess(result: String) {
        if (destroyed) {
            return
        }
        listener.onSuccess(result)
    }

    override fun onLoaded() {
        if (destroyed) {
            return
        }
        webViewLoaded = true
        if (shouldExecuteOnLoad) {
            shouldExecuteOnLoad = false
            webViewHelper.resetAndExecute()
        }
    }

    override fun onOpen() {
        if (destroyed) {
            return
        }
        listener.onOpen()
    }

    override fun reset() {
        if (destroyed) {
            return
        }
        destroyWebView()
    }

    private fun destroyWebView() {
        destroyed = true
        webViewLoaded = false
        shouldExecuteOnLoad = false
        webViewHelper.destroy()
    }
}
