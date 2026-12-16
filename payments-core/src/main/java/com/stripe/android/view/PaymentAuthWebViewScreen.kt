package com.stripe.android.view

import android.content.Context
import android.util.TypedValue
import android.view.ContextThemeWrapper
import android.widget.FrameLayout
import androidx.annotation.AttrRes
import androidx.annotation.ColorInt
import androidx.annotation.RestrictTo
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material.ButtonDefaults
import androidx.compose.material.CircularProgressIndicator
import androidx.compose.material.LocalContentColor
import androidx.compose.material.MaterialTheme
import androidx.compose.material.Text
import androidx.compose.material.TextButton
import androidx.compose.material.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.takeOrElse
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.intl.Locale
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.toUpperCase
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import com.stripe.android.R

internal const val PAYMENT_AUTH_WEB_VIEW_PROGRESS_TEST_TAG = "payment_auth_web_view_progress"

internal const val PAYMENT_AUTH_WEB_VIEW_CLOSE_BUTTON_TEST_TAG = "payment_auth_web_view_close_button"

@RestrictTo(RestrictTo.Scope.LIBRARY_GROUP)
@Composable
fun PaymentAuthWebViewScreen(
    isPageLoaded: Boolean,
    webViewFactory: (Context) -> PaymentAuthWebView,
    title: String?,
    titleStyle: TextStyle,
    toolbarBackgroundColor: Color?,
    progressIndicatorColor: Color?,
    navigationIcon: @Composable (() -> Unit)?,
    actions: @Composable RowScope.() -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val toolbarContext = remember(context) { ContextThemeWrapper(context, R.style.StripeToolBarStyle) }
    val titleColor = toolbarContext.themeColor(androidx.appcompat.R.attr.titleTextColor)
        ?: toolbarContext.themeColor(android.R.attr.textColorPrimary)
        ?: LocalContentColor.current
    val contentColor = toolbarContext.themeColor(androidx.appcompat.R.attr.actionMenuTextColor) ?: titleColor
    val primaryColor = context.themeColor(androidx.appcompat.R.attr.colorPrimary) ?: MaterialTheme.colors.primary

    Column(
        modifier = modifier.windowInsetsPadding(
            WindowInsets.systemBars.union(WindowInsets.ime).only(WindowInsetsSides.Bottom)
        ),
    ) {
        TopAppBar(
            title = {
                Text(
                    text = title ?: stringResource(R.string.stripe_secure_checkout),
                    color = titleStyle.color.takeOrElse { titleColor },
                    style = ToolbarTitleStyle.merge(titleStyle),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            },
            windowInsets = WindowInsets.systemBars.only(WindowInsetsSides.Top),
            navigationIcon = navigationIcon,
            actions = actions,
            backgroundColor = toolbarBackgroundColor ?: primaryColor,
            contentColor = contentColor,
        )

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f),
        ) {
            AndroidView(
                factory = { context ->
                    val webView = webViewFactory(context).apply {
                        isFocusable = true
                        isFocusableInTouchMode = true
                    }
                    WebViewContainer(context, webView)
                },
                modifier = Modifier.fillMaxSize(),
                onRelease = { container ->
                    container.removeAllViews()
                    container.webView.destroy()
                },
            )

            if (!isPageLoaded) {
                CircularProgressIndicator(
                    color = progressIndicatorColor ?: primaryColor,
                    modifier = Modifier
                        .align(Alignment.Center)
                        .testTag(PAYMENT_AUTH_WEB_VIEW_PROGRESS_TEST_TAG),
                )
            }
        }
    }
}

@Composable
internal fun PaymentAuthWebViewCloseButton(
    text: String?,
    onClick: () -> Unit,
) {
    TextButton(
        onClick = onClick,
        colors = ButtonDefaults.textButtonColors(contentColor = LocalContentColor.current),
        contentPadding = PaddingValues(horizontal = 12.dp),
        modifier = Modifier.testTag(PAYMENT_AUTH_WEB_VIEW_CLOSE_BUTTON_TEST_TAG),
    ) {
        // Toolbar actions have always been shown in all caps here.
        Text(
            text = (text ?: stringResource(R.string.stripe_close)).toUpperCase(Locale.current),
            style = ToolbarActionStyle,
        )
    }
}

private val ToolbarTitleStyle = TextStyle(
    fontSize = 20.sp,
    fontWeight = FontWeight.Medium,
    letterSpacing = 0.sp,
)

private val ToolbarActionStyle = TextStyle(
    fontSize = 14.sp,
    fontWeight = FontWeight.Medium,
    letterSpacing = 0.sp,
)

private class WebViewContainer(
    context: Context,
    val webView: PaymentAuthWebView,
) : FrameLayout(context) {
    init {
        addView(webView, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
    }
}

@ColorInt
private fun Context.resolveThemeColor(@AttrRes attr: Int): Int? {
    val typedValue = TypedValue()
    if (!theme.resolveAttribute(attr, typedValue, true)) {
        return null
    }

    val isColor = typedValue.type in TypedValue.TYPE_FIRST_COLOR_INT..TypedValue.TYPE_LAST_COLOR_INT
    return when {
        isColor -> typedValue.data
        typedValue.resourceId != 0 -> getColor(typedValue.resourceId)
        else -> null
    }
}

@Composable
private fun Context.themeColor(@AttrRes attr: Int): Color? {
    return remember(this, attr) { resolveThemeColor(attr)?.let(::Color) }
}
