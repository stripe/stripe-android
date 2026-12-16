package com.stripe.android.view

import android.app.Activity
import android.content.Intent
import android.graphics.Typeface
import android.os.Bundle
import androidx.activity.addCallback
import androidx.activity.compose.setContent
import androidx.activity.viewModels
import androidx.annotation.VisibleForTesting
import androidx.appcompat.app.AppCompatActivity
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.sp
import androidx.core.graphics.toColorInt
import androidx.core.view.WindowCompat
import com.stripe.android.StripeIntentResult
import com.stripe.android.auth.PaymentBrowserAuthContract
import com.stripe.android.core.Logger
import com.stripe.android.core.exception.StripeException
import com.stripe.android.payments.PaymentFlowResult
import com.stripe.android.payments.core.analytics.ErrorReporter
import com.stripe.android.stripe3ds2.init.ui.StripeToolbarCustomization
import com.stripe.android.stripe3ds2.utils.CustomizeUtils
import com.stripe.android.uicore.utils.collectAsState
import kotlinx.coroutines.flow.MutableStateFlow

class PaymentAuthWebViewActivity : AppCompatActivity() {

    private var webView: PaymentAuthWebView? = null

    private val _args: PaymentBrowserAuthContract.Args? by lazy {
        PaymentBrowserAuthContract.parseArgs(intent)
    }

    private val logger: Logger by lazy {
        Logger.getInstance(_args?.enableLogging == true)
    }
    private val viewModel: PaymentAuthWebViewActivityViewModel by viewModels {
        PaymentAuthWebViewActivityViewModel.Factory(
            application,
            logger,
            requireNotNull(_args)
        )
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        WindowCompat.setDecorFitsSystemWindows(window, false)

        val args = _args
        if (args == null) {
            setResult(Activity.RESULT_CANCELED)
            finish()
            ErrorReporter.createFallbackInstance(
                context = applicationContext,
                apiConfigurationProvider = { error("PaymentAuthWebViewActivity was started without arguments.") },
            )
                .report(
                    errorEvent = ErrorReporter.ExpectedErrorEvent.AUTH_WEB_VIEW_NULL_ARGS,
                )
            return
        }

        logger.debug("PaymentAuthWebViewActivity#onCreate()")

        customizeStatusBar()

        onBackPressedDispatcher.addCallback {
            val webView = webView
            if (webView != null && webView.canGoBack()) {
                webView.goBack()
            } else {
                cancelIntentSource()
            }
        }

        val clientSecret = args.clientSecret
        setResult(Activity.RESULT_OK, createResultIntent(viewModel.paymentResult))

        if (clientSecret.isBlank()) {
            logger.debug("PaymentAuthWebViewActivity#onCreate() - clientSecret is blank")
            finish()
            ErrorReporter.createFallbackInstance(
                applicationContext,
                apiConfigurationProvider = { args.apiConfiguration },
            )
                .report(
                    errorEvent = ErrorReporter.UnexpectedErrorEvent.AUTH_WEB_VIEW_BLANK_CLIENT_SECRET,
                )
            return
        }

        logger.debug("PaymentAuthWebViewActivity#onCreate() - PaymentAuthWebView init and loadUrl")

        val isPageLoaded = MutableStateFlow(false)
        val webViewClient = PaymentAuthWebViewClient(
            logger,
            isPageLoaded,
            clientSecret,
            args.returnUrl,
            ::startActivity,
            ::onAuthComplete
        )

        viewModel.logStart()

        setContent {
            val isLoaded by isPageLoaded.collectAsState()

            PaymentAuthWebViewScreen(
                isPageLoaded = isLoaded,
                webViewFactory = { context ->
                    PaymentAuthWebView(context).also { webView ->
                        webView.onLoadBlank = {
                            webViewClient.hasLoadedBlank = true
                        }
                        webView.webViewClient = webViewClient
                        webView.webChromeClient = PaymentAuthWebChromeClient(this, logger)
                        webView.loadUrl(args.url, viewModel.extraHeaders)
                        this.webView = webView
                    }
                },
                title = viewModel.toolbarTitle?.text,
                titleStyle = viewModel.toolbarTitle?.toolbarCustomization?.titleStyle() ?: TextStyle.Default,
                toolbarBackgroundColor = viewModel.toolbarBackgroundColor?.let { Color(it.toColorInt()) },
                progressIndicatorColor = null,
                navigationIcon = null,
                actions = {
                    PaymentAuthWebViewCloseButton(
                        text = viewModel.buttonText,
                        onClick = ::cancelIntentSource,
                    )
                },
                modifier = Modifier.fillMaxSize(),
            )
        }
    }

    @VisibleForTesting
    internal fun onAuthComplete(
        error: Throwable?
    ) {
        if (error != null) {
            ErrorReporter.createFallbackInstance(
                applicationContext,
                apiConfigurationProvider = { requireNotNull(_args).apiConfiguration },
            )
                .report(
                    errorEvent = ErrorReporter.ExpectedErrorEvent.AUTH_WEB_VIEW_FAILURE,
                    stripeException = StripeException.create(error),
                )
            viewModel.logError()
            setResult(
                Activity.RESULT_OK,
                createResultIntent(
                    PaymentFlowResult.Unvalidated(
                        clientSecret = viewModel.paymentResult.clientSecret,
                        flowOutcome = StripeIntentResult.Outcome.FAILED,
                        exception = StripeException.create(error),
                        canCancelSource = true,
                        sourceId = viewModel.paymentResult.sourceId,
                        source = viewModel.paymentResult.source,
                        stripeAccountId = viewModel.paymentResult.stripeAccountId
                    )
                )
            )
        } else {
            viewModel.logComplete()
        }
        finish()
    }

    override fun onDestroy() {
        // The web view is destroyed when the content leaves the composition.
        webView = null
        super.onDestroy()
    }

    private fun cancelIntentSource() {
        setResult(Activity.RESULT_OK, viewModel.cancellationResult)
        finish()
    }

    private fun customizeStatusBar() {
        viewModel.toolbarBackgroundColor?.let { backgroundColor ->
            logger.debug("PaymentAuthWebViewActivity#customizeStatusBar() - updating status bar color")
            CustomizeUtils.setStatusBarColor(this, backgroundColor.toColorInt())
        }
    }

    private fun StripeToolbarCustomization.titleStyle(): TextStyle {
        return TextStyle(
            color = textColor?.let { Color(it.toColorInt()) } ?: Color.Unspecified,
            fontSize = textFontSize.takeIf { it > 0 }?.sp ?: TextUnit.Unspecified,
            fontFamily = textFontName?.let { FontFamily(Typeface.create(it, Typeface.NORMAL)) },
        )
    }

    private fun createResultIntent(
        paymentFlowResult: PaymentFlowResult.Unvalidated
    ) = Intent().putExtras(paymentFlowResult.toBundle())
}
