package com.stripe.android.paymentelement.embedded.sheet

import com.stripe.android.paymentelement.embedded.EmbeddedSelectionHolder
import com.stripe.android.paymentelement.embedded.SheetAction
import com.stripe.android.paymentelement.embedded.form.OnClickOverrideDelegate
import com.stripe.android.paymentsheet.analytics.EventReporter
import com.stripe.android.paymentsheet.model.PaymentSelection
import javax.inject.Inject

internal interface SheetSubmitter {
    fun submit(selection: PaymentSelection?)
    fun onPrimaryButtonClick()
}

internal class DefaultSheetSubmitter @Inject constructor(
    private val sheetAction: SheetAction,
    private val selectionHolder: EmbeddedSelectionHolder,
    private val continueCoordinator: SheetActivityContinueCoordinator,
    private val confirmationHelper: SheetActivityConfirmationHelper,
    private val onClickDelegate: OnClickOverrideDelegate,
    private val eventReporter: EventReporter,
) : SheetSubmitter {
    override fun submit(selection: PaymentSelection?) {
        when (sheetAction) {
            SheetAction.Continue -> {
                selectionHolder.setSelection(selection)
                continueCoordinator.onContinue()
            }
            SheetAction.Confirm -> {
                if (selection == null) return
                selectionHolder.setSelection(selection)
                confirmationHelper.confirm(selection)
            }
        }
    }

    override fun onPrimaryButtonClick() {
        val onClickOverride = onClickDelegate.onClickOverride
        if (onClickOverride != null) {
            onClickOverride()
            return
        }
        val selection = selectionHolder.selection.value
        selection?.let(eventReporter::onPressConfirmButton)
        submit(selection)
    }
}
