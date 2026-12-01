package com.stripe.android.paymentelement.confirmation.gpay

import com.stripe.android.googlepaylauncher.GooglePayPaymentDataUpdateCallback

internal interface GooglePayConfirmationCallback : GooglePayPaymentDataUpdateCallback {
    fun onComplete(): Long?
}
