package com.stripe.android.paymentelement.embedded.sheet

import com.stripe.android.link.account.LinkAccountHolder
import com.stripe.android.paymentelement.embedded.EmbeddedActivityResult
import com.stripe.android.paymentelement.embedded.EmbeddedLaunchMode
import com.stripe.android.paymentelement.embedded.EmbeddedSelectionHolder
import com.stripe.android.paymentelement.embedded.SheetSyncedState
import com.stripe.android.paymentelement.embedded.manage.ManageScreenSavedPaymentMethodSelector
import com.stripe.android.paymentsheet.CustomerStateHolder
import javax.inject.Inject

internal class SheetDismissalHandler @Inject constructor(
    private val launchMode: EmbeddedLaunchMode,
    private val customerStateHolder: CustomerStateHolder,
    private val linkAccountHolder: LinkAccountHolder,
    private val selectionHolder: EmbeddedSelectionHolder,
    private val savedPaymentMethodSelector: ManageScreenSavedPaymentMethodSelector,
) {
    fun createDismissalResult(): EmbeddedActivityResult {
        return when (val launchMode = launchMode) {
            is EmbeddedLaunchMode.Form -> EmbeddedActivityResult.Cancelled(
                synced = SheetSyncedState(
                    customerState = customerStateHolder.customer.value,
                    linkAccountInfo = linkAccountHolder.linkAccountInfo.value,
                    previousNewSelections = selectionHolder.previousNewSelections,
                ),
                launchMode = launchMode,
            )
            is EmbeddedLaunchMode.Manage -> createManageResult(
                shouldInvokeSelectionCallback = false,
                launchMode = launchMode,
            )
            is EmbeddedLaunchMode.PaymentOptions -> createPaymentOptionsCancellationResult()
        }
    }

    fun createNavigatorResult(result: Boolean?): EmbeddedActivityResult {
        return when (val launchMode = launchMode) {
            is EmbeddedLaunchMode.Form -> createDismissalResult()
            is EmbeddedLaunchMode.Manage -> createManageResult(
                shouldInvokeSelectionCallback = result == true,
                launchMode = launchMode,
            )
            is EmbeddedLaunchMode.PaymentOptions -> createPaymentOptionsCancellationResult()
        }
    }

    private fun createManageResult(
        shouldInvokeSelectionCallback: Boolean,
        launchMode: EmbeddedLaunchMode.Manage,
    ): EmbeddedActivityResult {
        return EmbeddedActivityResult.ManageClosed(
            selection = selectionHolder.selection.value,
            synced = SheetSyncedState(
                customerState = customerStateHolder.customer.value,
                linkAccountInfo = linkAccountHolder.linkAccountInfo.value,
                previousNewSelections = selectionHolder.previousNewSelections,
            ),
            checkoutSessionResponse = savedPaymentMethodSelector.checkoutSessionResponse,
            shouldInvokeSelectionCallback = shouldInvokeSelectionCallback,
            launchMode = launchMode,
        )
    }

    private fun createPaymentOptionsCancellationResult(): EmbeddedActivityResult {
        return EmbeddedActivityResult.Cancelled(
            synced = SheetSyncedState(
                customerState = customerStateHolder.customer.value,
                linkAccountInfo = linkAccountHolder.linkAccountInfo.value,
                previousNewSelections = selectionHolder.previousNewSelections,
            ),
            launchMode = EmbeddedLaunchMode.PaymentOptions,
        )
    }
}
