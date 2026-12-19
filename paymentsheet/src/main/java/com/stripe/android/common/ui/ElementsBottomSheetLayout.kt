package com.stripe.android.common.ui

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.os.Build
import android.view.View
import android.view.Window
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.material.MaterialTheme
import androidx.compose.material.ModalBottomSheetValue.Expanded
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogWindowProvider
import androidx.core.view.WindowCompat
import com.stripe.android.paymentsheet.BuildConfig
import com.stripe.android.uicore.elements.bottomsheet.StripeBottomSheetLayout
import com.stripe.android.uicore.elements.bottomsheet.StripeBottomSheetState
import com.stripe.android.uicore.elements.bottomsheet.rememberStripeBottomSheetLayoutInfo
import com.stripe.android.uicore.stripeShapes

@Composable
internal fun ElementsBottomSheetLayout(
    state: StripeBottomSheetState,
    modifier: Modifier = Modifier,
    cornerRadius: Dp = MaterialTheme.stripeShapes.bottomSheetCornerRadius.dp,
    onDismissed: () -> Unit,
    content: @Composable () -> Unit,
) {
    val view = LocalView.current
    val window = remember(view) { view.findWindow() }
    val insetsController = remember(view, window) {
        window?.let { WindowCompat.getInsetsController(it, view) }
    }
    val layoutInfo = rememberStripeBottomSheetLayoutInfo(
        cornerRadius = cornerRadius,
        scrimColor = Color.Black.copy(alpha = 0.32f),
    )

    LaunchedEffect(Unit) {
        state.skipHideAnimation = skipHideAnimation
    }

    val isExpanded = state.modalBottomSheetState.targetValue == Expanded

    val statusBarColorAlpha by animateFloatAsState(
        targetValue = if (isExpanded) layoutInfo.scrimColor.alpha else 0f,
        animationSpec = tween(),
        label = "StatusBarColorAlpha",
    )

    LaunchedEffect(window, insetsController, statusBarColorAlpha) {
        // The scrim is dark, so keep the status bar icons light.
        insetsController?.isAppearanceLightStatusBars = false
        window?.setStatusBarColor(layoutInfo.scrimColor.copy(statusBarColorAlpha))
    }

    LaunchedEffect(window, insetsController) {
        insetsController?.isAppearanceLightNavigationBars = false
        window?.setTransparentNavigationBar()
    }

    StripeBottomSheetLayout(
        state = state,
        layoutInfo = layoutInfo,
        modifier = modifier,
        onDismissed = onDismissed,
        sheetContent = content,
    )
}

/**
 * Finds the window hosting this view: the dialog's window when the composition is inside a
 * dialog, otherwise the window of the enclosing activity.
 */
private fun View.findWindow(): Window? {
    return (parent as? DialogWindowProvider)?.window ?: context.findWindow()
}

private tailrec fun Context.findWindow(): Window? {
    return when (this) {
        is Activity -> window
        is ContextWrapper -> baseContext.findWindow()
        else -> null
    }
}

@Suppress("DEPRECATION")
private fun Window.setStatusBarColor(color: Color) {
    statusBarColor = color.toArgb()
}

@Suppress("DEPRECATION")
private fun Window.setTransparentNavigationBar() {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
        isNavigationBarContrastEnforced = true
    }
    navigationBarColor = Color.Transparent.toArgb()
}

private val skipHideAnimation: Boolean
    get() = BuildConfig.DEBUG && (isRunningUnitTest || isRunningUiTest)

private val isRunningUnitTest: Boolean
    get() {
        return runCatching {
            Build.FINGERPRINT.lowercase() == "robolectric"
        }.getOrDefault(false)
    }

private val isRunningUiTest: Boolean
    get() {
        return runCatching {
            Class.forName("androidx.test.InstrumentationRegistry")
        }.isSuccess
    }
