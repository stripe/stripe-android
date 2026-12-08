package com.stripe.android.paymentelement.confirmation.gpay

import app.cash.turbine.Turbine
import com.stripe.android.googlepaylauncher.GooglePayPaymentDataUpdate
import com.stripe.android.googlepaylauncher.GooglePayPaymentDataUpdateResponse
import com.stripe.android.model.ClientAttributionMetadata

internal class FakeGooglePayConfirmationCallback(
    private val expectedAmount: Long? = null,
) : GooglePayConfirmationCallback {
    val onLaunchCalls = Turbine<ClientAttributionMetadata>()
    val onCompleteCalls = Turbine<Unit>()
    val onPaymentDataChangedCalls = Turbine<GooglePayPaymentDataUpdate>()

    override fun onLaunch(clientAttributionMetadata: ClientAttributionMetadata) {
        onLaunchCalls.add(clientAttributionMetadata)
    }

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
        onLaunchCalls.ensureAllEventsConsumed()
        onCompleteCalls.ensureAllEventsConsumed()
        onPaymentDataChangedCalls.ensureAllEventsConsumed()
    }
}
