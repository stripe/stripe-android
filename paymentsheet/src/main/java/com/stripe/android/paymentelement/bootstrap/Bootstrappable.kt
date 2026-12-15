package com.stripe.android.paymentelement.bootstrap

import com.stripe.android.lpmfoundations.paymentmethod.PaymentMethodMetadata

/** Work that starts as soon as the loaded [PaymentMethodMetadata] is known, ahead of when its result is needed. */
internal fun interface Bootstrappable {
    fun bootstrap(paymentMethodMetadata: PaymentMethodMetadata)
}
