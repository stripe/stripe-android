package com.stripe.android.common.ui

import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.windowInsetsBottomHeight
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.MaterialTheme
import androidx.compose.material.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import com.stripe.android.uicore.FormScrollProvider
import com.stripe.android.uicore.LocalFormScrollContext
import com.stripe.android.uicore.stripeFormInsets
import kotlinx.coroutines.flow.collectLatest

@Composable
internal fun BottomSheetScaffold(
    topBar: @Composable () -> Unit,
    content: @Composable () -> Unit,
    modifier: Modifier = Modifier,
    scrollState: ScrollState = rememberScrollState()
) {
    val targetElevation by remember {
        derivedStateOf {
            if (scrollState.value > 0) {
                8.dp
            } else {
                0.dp
            }
        }
    }

    val elevation by animateDpAsState(
        targetValue = targetElevation,
        label = "PaymentSheetTopBarElevation",
    )

    Column(modifier = modifier) {
        // We need to set a z-index to make sure that the Surface's elevation shadow is rendered
        // correctly above the screen content.
        Surface(elevation = elevation, modifier = Modifier.zIndex(1f)) {
            topBar()
        }

        // We provide the IME padding before the vertical scroll modifier to make sure that the
        // content moves up correctly if it's covered by the keyboard when it's being focused.
        FormScrollProvider(scrollState) { viewportModifier ->
            RevealContentBelowLastTextField()

            Column(
                modifier = Modifier
                    .imePadding()
                    .then(viewportModifier)
                    .verticalScroll(scrollState)
            ) {
                Spacer(Modifier.height(MaterialTheme.stripeFormInsets.top.dp))
                content()
                Spacer(modifier = Modifier.windowInsetsBottomHeight(WindowInsets.navigationBars))
            }
        }
    }
}

/**
 * When the last text field of the form is focused, there's nothing left to type, so we scroll the content below it
 * (most importantly the primary button) into view instead of leaving it hidden behind the keyboard.
 */
@Composable
private fun RevealContentBelowLastTextField() {
    val scrollContext = LocalFormScrollContext.current ?: return

    LaunchedEffect(scrollContext) {
        snapshotFlow { scrollContext.isLastTextFieldFocused }.collectLatest { isFocused ->
            if (isFocused) {
                // The scrollable range changes while the keyboard animates in and when the content changes size, so
                // we keep revealing for as long as the field is focused.
                snapshotFlow { scrollContext.scrollState.maxValue }.collectLatest {
                    scrollContext.revealContentBelowLastTextField()
                }
            }
        }
    }
}
