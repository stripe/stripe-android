package com.stripe.android.paymentelement.embedded.sheet

import app.cash.turbine.Turbine
import com.stripe.android.paymentelement.embedded.SheetAttempt
import com.stripe.android.paymentsheet.model.PaymentSelection

internal class FakeSheetSubmitter : SheetSubmitter {
    val submitCalls = Turbine<SubmitCall>()
    val primaryButtonClickCalls = Turbine<Unit>()

    override fun submit(selection: PaymentSelection?, origin: SheetAttempt.Origin) {
        submitCalls.add(SubmitCall(selection, origin))
    }

    override fun onPrimaryButtonClick() {
        primaryButtonClickCalls.add(Unit)
    }

    fun validate() {
        submitCalls.ensureAllEventsConsumed()
        primaryButtonClickCalls.ensureAllEventsConsumed()
    }

    data class SubmitCall(val selection: PaymentSelection?, val origin: SheetAttempt.Origin)
}
