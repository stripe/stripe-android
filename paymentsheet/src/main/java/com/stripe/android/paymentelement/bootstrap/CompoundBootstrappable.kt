package com.stripe.android.paymentelement.bootstrap

import com.stripe.android.lpmfoundations.paymentmethod.PaymentMethodMetadata

internal class CompoundBootstrappable(
    private val bootstrappables: List<Bootstrappable>,
) : Bootstrappable {
    override fun bootstrap(paymentMethodMetadata: PaymentMethodMetadata) {
        for (bootstrappable in bootstrappables) {
            bootstrappable.bootstrap(paymentMethodMetadata)
        }
    }
}
