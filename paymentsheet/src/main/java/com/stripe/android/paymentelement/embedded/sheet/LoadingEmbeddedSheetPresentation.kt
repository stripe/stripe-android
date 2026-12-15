package com.stripe.android.paymentelement.embedded.sheet

import androidx.activity.OnBackPressedCallback
import androidx.activity.addCallback
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import com.stripe.android.common.ui.BottomSheetLoadingIndicator
import com.stripe.android.paymentelement.embedded.EmbeddedActivityResult
import com.stripe.android.paymentelement.embedded.EmbeddedLaunchMode
import com.stripe.android.paymentelement.embedded.SheetInitialState
import com.stripe.android.paymentelement.embedded.SheetSyncedState
import com.stripe.android.paymentsheet.ui.SHEET_LOADING_TEST_TAG

internal class LoadingEmbeddedSheetPresentation(
    private val activity: EmbeddedSheetActivity,
    private val initialState: SheetInitialState,
) : EmbeddedSheetPresentation {
    private var backCallback: OnBackPressedCallback? = null

    override fun register() {
        backCallback = activity.onBackPressedDispatcher.addCallback {
            activity.finishWithResult(createCancellationResult())
        }
    }

    override fun canDismiss(): Boolean {
        return true
    }

    override fun onDismissed() {
        activity.finishWithResult(createCancellationResult())
    }

    @Composable
    override fun Content() {
        BottomSheetLoadingIndicator(
            modifier = Modifier.testTag(SHEET_LOADING_TEST_TAG),
        )
    }

    override fun onDestroy() {
        backCallback?.remove()
    }

    private fun createCancellationResult(): EmbeddedActivityResult {
        return EmbeddedActivityResult.Cancelled(
            synced = SheetSyncedState(
                customerState = initialState.customerState,
                linkAccountInfo = initialState.linkAccountInfo,
                previousNewSelections = initialState.previousNewSelections,
            ),
            launchMode = EmbeddedLaunchMode.PaymentOptions,
        )
    }
}
