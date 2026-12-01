package com.stripe.android.paymentelement.confirmation.gpay

import app.cash.turbine.Turbine
import com.stripe.android.googlepaylauncher.GooglePayPaymentDataUpdate
import com.stripe.android.googlepaylauncher.GooglePayPaymentDataUpdateResponse

internal class FakeGooglePayConfirmationCallback(
    private val expectedAmount: Long? = null,
) : GooglePayConfirmationCallback {
    val onCompleteCalls = Turbine<Unit>()
    val onPaymentDataChangedCalls = Turbine<GooglePayPaymentDataUpdate>()

    override fun onComplete(): Long? {
        onCompleteCalls.add(Unit)
        return expectedAmount
    }

    override suspend fun onPaymentDataChanged(
        paymentDataUpdate: GooglePayPaymentDataUpdate,
    ): GooglePayPaymentDataUpdateResponse {
        onPaymentDataChangedCalls.add(paymentDataUpdate)
        return GooglePayPaymentDataUpdateResponse(newTransactionInfo = null, error = null)
    }

    fun ensureAllEventsConsumed() {
        onCompleteCalls.ensureAllEventsConsumed()
        onPaymentDataChangedCalls.ensureAllEventsConsumed()
    }
}
