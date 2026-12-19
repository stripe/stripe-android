package com.stripe.android.paymentelement.embedded.sheet

import app.cash.turbine.Turbine
import com.stripe.android.paymentelement.embedded.SheetAttempt

internal class FakeSheetActivityConfirmationHelper : SheetActivityConfirmationHelper {
    val confirmCalls = Turbine<SheetAttempt>()

    override fun confirm(attempt: SheetAttempt) {
        confirmCalls.add(attempt)
    }

    fun validate() {
        confirmCalls.ensureAllEventsConsumed()
    }
}
