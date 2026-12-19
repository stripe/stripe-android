package com.stripe.android.paymentelement.bootstrap

import app.cash.turbine.Turbine
import com.stripe.android.lpmfoundations.paymentmethod.PaymentMethodMetadata

internal class FakeBootstrappable : Bootstrappable {
    val bootstrapCalls = Turbine<PaymentMethodMetadata>()

    override fun bootstrap(paymentMethodMetadata: PaymentMethodMetadata) {
        bootstrapCalls.add(paymentMethodMetadata)
    }

    fun ensureAllEventsConsumed() {
        bootstrapCalls.ensureAllEventsConsumed()
    }
}
