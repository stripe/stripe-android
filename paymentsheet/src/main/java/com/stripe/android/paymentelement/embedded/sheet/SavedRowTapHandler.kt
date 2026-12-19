package com.stripe.android.paymentelement.embedded.sheet

import com.stripe.android.paymentelement.embedded.EmbeddedSelectionHolder
import com.stripe.android.paymentelement.embedded.SheetAction
import com.stripe.android.paymentsheet.analytics.EventReporter
import com.stripe.android.paymentsheet.model.PaymentSelection
import javax.inject.Inject

internal class SavedRowTapHandler @Inject constructor(
    private val sheetAction: SheetAction,
    private val selectionHolder: EmbeddedSelectionHolder,
    private val continueCoordinator: SheetActivityContinueCoordinator,
    private val eventReporter: EventReporter,
) {
    fun select(selection: PaymentSelection?, isUserInput: Boolean) {
        updateSelection(selection, isUserInput)
        if (sheetAction == SheetAction.Continue && isUserInput && selection?.requiresConfirmation != true) {
            continueCoordinator.onContinue()
        }
    }

    fun updateSelection(selection: PaymentSelection?, isUserInput: Boolean) {
        val previous = selectionHolder.selection.value
        selectionHolder.setSelection(selection)
        if (sheetAction == SheetAction.Confirm && previous != selection && isUserInput && selection != null) {
            eventReporter.onSelectPaymentOption(selection)
        }
    }
}
