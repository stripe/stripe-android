package com.stripe.android.paymentelement.embedded.sheet

import app.cash.turbine.Turbine
import com.stripe.android.paymentsheet.model.PaymentSelection

internal class FakeSheetSubmitter : SheetSubmitter {
    val submitCalls = Turbine<SubmitCall>()
    val primaryButtonClickCalls = Turbine<Unit>()

    override fun submit(selection: PaymentSelection?) {
        submitCalls.add(SubmitCall(selection))
    }

    override fun onPrimaryButtonClick() {
        primaryButtonClickCalls.add(Unit)
    }

    fun validate() {
        submitCalls.ensureAllEventsConsumed()
        primaryButtonClickCalls.ensureAllEventsConsumed()
    }

    data class SubmitCall(val selection: PaymentSelection?)
}
