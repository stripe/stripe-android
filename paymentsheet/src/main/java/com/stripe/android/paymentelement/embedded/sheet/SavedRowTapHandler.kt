package com.stripe.android.paymentelement.embedded.sheet

import com.stripe.android.paymentelement.embedded.EmbeddedSelectionHolder
import com.stripe.android.paymentelement.embedded.SheetAction
import com.stripe.android.paymentelement.embedded.form.OnClickOverrideDelegate
import com.stripe.android.paymentsheet.model.PaymentSelection
import javax.inject.Inject

internal class SavedRowTapHandler @Inject constructor(
    private val sheetAction: SheetAction,
    private val selectionHolder: EmbeddedSelectionHolder,
    private val continueCoordinator: SheetActivityContinueCoordinator,
    private val onClickOverrideDelegate: OnClickOverrideDelegate,
) {
    fun select(selection: PaymentSelection?, isUserInput: Boolean) {
        selectionHolder.setSelection(selection)
        if (sheetAction == SheetAction.Continue && isUserInput && selection?.requiresConfirmation != true) {
            val onClickOverride = onClickOverrideDelegate.onClickOverride
            if (onClickOverride != null) {
                onClickOverride()
            } else {
                continueCoordinator.onContinue()
            }
        }
    }
}
