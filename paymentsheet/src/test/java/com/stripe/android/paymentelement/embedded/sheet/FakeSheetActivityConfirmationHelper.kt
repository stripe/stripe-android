package com.stripe.android.paymentelement.embedded.sheet

import app.cash.turbine.Turbine
import com.stripe.android.paymentsheet.model.PaymentSelection

internal class FakeSheetActivityConfirmationHelper : SheetActivityConfirmationHelper {
    val confirmCalls = Turbine<PaymentSelection>()

    override fun confirm(selection: PaymentSelection) {
        confirmCalls.add(selection)
    }

    fun validate() {
        confirmCalls.ensureAllEventsConsumed()
    }
}
