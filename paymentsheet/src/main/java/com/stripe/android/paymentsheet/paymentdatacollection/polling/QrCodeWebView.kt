package com.stripe.android.paymentsheet.paymentdatacollection.polling

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material.Icon
import androidx.compose.material.IconButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import com.stripe.android.BuildConfig
import com.stripe.android.core.Logger
import com.stripe.android.paymentsheet.R
import com.stripe.android.uicore.utils.collectAsState
import com.stripe.android.view.PaymentAuthWebView
import com.stripe.android.view.PaymentAuthWebViewClient
import com.stripe.android.view.PaymentAuthWebViewScreen
import kotlinx.coroutines.flow.MutableStateFlow

internal const val QR_CODE_WEB_VIEW_TEST_TAG = "qr_code_web_view"

private val PrimaryColorLight = Color(0xFF6200EE)
private val PrimaryColorDark = Color(0xFFBA86FC)

@Composable
internal fun QrCodeWebView(
    url: String,
    clientSecret: String,
    onClose: () -> Unit,
) {
    val isPageLoaded = remember { MutableStateFlow(false) }
    val isPageLoadedState by isPageLoaded.collectAsState()
    val primaryColor = if (isSystemInDarkTheme()) PrimaryColorDark else PrimaryColorLight

    PaymentAuthWebViewScreen(
        isPageLoaded = isPageLoadedState,
        webViewFactory = { context ->
            PaymentAuthWebView(context).also { webView ->
                webView.webViewClient = PaymentAuthWebViewClient(
                    logger = Logger.getInstance(BuildConfig.DEBUG),
                    isPageLoaded = isPageLoaded,
                    clientSecret = clientSecret,
                    returnUrl = null,
                    activityStarter = {},
                    activityFinisher = { _ -> onClose() }
                )
                webView.loadUrl(url)
            }
        },
        title = null,
        titleStyle = TextStyle.Default,
        toolbarBackgroundColor = primaryColor,
        progressIndicatorColor = primaryColor,
        navigationIcon = {
            IconButton(onClick = onClose) {
                Icon(
                    painter = painterResource(R.drawable.stripe_ic_paymentsheet_close),
                    contentDescription = stringResource(R.string.stripe_paymentsheet_close),
                )
            }
        },
        actions = {},
        modifier = Modifier.fillMaxSize().testTag(QR_CODE_WEB_VIEW_TEST_TAG),
    )
}
