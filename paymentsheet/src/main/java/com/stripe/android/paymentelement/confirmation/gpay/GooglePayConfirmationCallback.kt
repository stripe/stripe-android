package com.stripe.android.paymentelement.confirmation.gpay

import com.stripe.android.googlepaylauncher.GooglePayPaymentDataUpdateCallback
import com.stripe.android.model.ClientAttributionMetadata

internal interface GooglePayConfirmationCallback : GooglePayPaymentDataUpdateCallback {
    fun onLaunch(clientAttributionMetadata: ClientAttributionMetadata)
    fun onComplete(): Long?
}
