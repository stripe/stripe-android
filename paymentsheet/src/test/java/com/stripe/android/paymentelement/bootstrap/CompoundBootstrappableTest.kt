package com.stripe.android.paymentelement.bootstrap

import app.cash.turbine.Turbine
import com.google.common.truth.Truth.assertThat
import com.stripe.android.lpmfoundations.paymentmethod.PaymentMethodMetadata
import com.stripe.android.lpmfoundations.paymentmethod.PaymentMethodMetadataFactory
import kotlinx.coroutines.test.runTest
import org.junit.Test

internal class CompoundBootstrappableTest {
    @Test
    fun `bootstraps everything it is given, in order, with the metadata`() = runTest {
        val order = Turbine<String>()
        val first = FakeBootstrappable(name = "first", order = order)
        val second = FakeBootstrappable(name = "second", order = order)
        val metadata = PaymentMethodMetadataFactory.create()

        CompoundBootstrappable(listOf(first, second)).bootstrap(metadata)

        assertThat(first.calls.awaitItem()).isEqualTo(metadata)
        assertThat(second.calls.awaitItem()).isEqualTo(metadata)
        assertThat(order.awaitItem()).isEqualTo("first")
        assertThat(order.awaitItem()).isEqualTo("second")
        first.calls.ensureAllEventsConsumed()
        second.calls.ensureAllEventsConsumed()
        order.ensureAllEventsConsumed()
    }

    private class FakeBootstrappable(
        private val name: String,
        private val order: Turbine<String>,
    ) : Bootstrappable {
        val calls = Turbine<PaymentMethodMetadata>()

        override fun bootstrap(paymentMethodMetadata: PaymentMethodMetadata) {
            order.add(name)
            calls.add(paymentMethodMetadata)
        }
    }
}
