package com.stripe.android.lpmfoundations.paymentmethod

import com.google.common.truth.Truth.assertThat
import com.stripe.android.lpmfoundations.paymentmethod.definitions.LinkCardBrandDefinition
import com.stripe.android.model.LinkMode
import com.stripe.android.model.PaymentIntentFixtures
import com.stripe.android.model.PaymentMethod
import com.stripe.android.model.PaymentMethodFixtures
import com.stripe.android.model.SetupIntentFixtures
import com.stripe.android.model.StripeIntent
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
internal class LocalPaymentMethodsResolverTest {
    @Test
    fun `eligible native methods keep intent order and additional methods follow`() {
        val metadata = PaymentMethodMetadataFactory.create(
            stripeIntent = paymentIntent("klarna", "unknown", "google_pay", "card"),
            externalPaymentMethodSpecs = listOf(PaymentMethodFixtures.PAYPAL_EXTERNAL_PAYMENT_METHOD_SPEC),
            displayableCustomPaymentMethods = listOf(PaymentMethodFixtures.PAYPAL_CUSTOM_PAYMENT_METHOD),
        )

        assertThat(LocalPaymentMethodsResolver(metadata).supportedTypes)
            .containsExactly("klarna", "card", "external_paypal", "cpmt_paypal").inOrder()
    }

    @Test
    fun `merchant order can mix native external and custom methods and omit types`() {
        val metadata = PaymentMethodMetadataFactory.create(
            stripeIntent = paymentIntent("klarna", "card"),
            externalPaymentMethodSpecs = listOf(PaymentMethodFixtures.PAYPAL_EXTERNAL_PAYMENT_METHOD_SPEC),
            displayableCustomPaymentMethods = listOf(PaymentMethodFixtures.PAYPAL_CUSTOM_PAYMENT_METHOD),
            paymentMethodOrder = listOf("cpmt_paypal", "missing", "card", "external_paypal"),
        )

        assertThat(LocalPaymentMethodsResolver(metadata).supportedTypes)
            .containsExactly("cpmt_paypal", "card", "external_paypal", "klarna").inOrder()
    }

    @Test
    fun `live mode excludes unactivated methods`() {
        val metadata = PaymentMethodMetadataFactory.create(
            stripeIntent = paymentIntent("card", "klarna").copy(
                isLiveMode = true,
                unactivatedPaymentMethods = listOf("klarna"),
            ),
        )

        assertThat(LocalPaymentMethodsResolver(metadata).supportedTypes).containsExactly("card")
    }

    @Test
    fun `test mode keeps unactivated methods`() {
        val metadata = PaymentMethodMetadataFactory.create(
            stripeIntent = paymentIntent("card", "klarna").copy(
                isLiveMode = false,
                unactivatedPaymentMethods = listOf("klarna"),
            ),
        )

        assertThat(LocalPaymentMethodsResolver(metadata).supportedTypes).containsExactly("card", "klarna").inOrder()
    }

    @Test
    fun `payment-only methods use their own setup future usage override`() {
        val metadata = PaymentMethodMetadataFactory.create(
            stripeIntent = paymentIntent("affirm", "payco").copy(
                setupFutureUsage = StripeIntent.Usage.OffSession,
                paymentMethodOptionsJsonString = PaymentIntentFixtures.getPaymentMethodOptionsJsonString(
                    code = "affirm",
                    sfuValue = "none",
                ),
            ),
        )

        assertThat(LocalPaymentMethodsResolver(metadata).supportedTypes).containsExactly("affirm")
    }

    @Test
    fun `setup intents exclude payment-only methods`() {
        val metadata = PaymentMethodMetadataFactory.create(
            stripeIntent = SetupIntentFixtures.SI_REQUIRES_PAYMENT_METHOD.copy(
                paymentMethodTypes = listOf("card", "affirm"),
            ),
        )

        assertThat(LocalPaymentMethodsResolver(metadata).supportedTypes).containsExactly("card")
    }

    @Test
    fun `synthetic Link uses its card brand definition even when absent from the intent`() {
        val metadata = PaymentMethodMetadataFactory.create(
            stripeIntent = paymentIntent("card"),
            linkMode = LinkMode.LinkCardBrand,
            isInstantDebitsOnboardingEnabled = true,
            paymentMethodOrder = listOf("card"),
        )
        val resolver = LocalPaymentMethodsResolver(metadata)

        assertThat(resolver.resolve("link")).isEqualTo(ResolvedPaymentMethod.Native(LinkCardBrandDefinition))
        assertThat(resolver.supportedTypes).containsExactly("link", "card").inOrder()
    }

    @Test
    fun `Link card brand is unavailable without instant debits onboarding`() {
        val metadata = PaymentMethodMetadataFactory.create(
            stripeIntent = paymentIntent("card"),
            linkMode = LinkMode.LinkCardBrand,
            isInstantDebitsOnboardingEnabled = false,
        )

        assertThat(LocalPaymentMethodsResolver(metadata).supportedTypes).containsExactly("card")
    }

    @Test
    fun `saved methods include only eligible native types that support reuse`() {
        val metadata = PaymentMethodMetadataFactory.create(
            stripeIntent = paymentIntent("card", "affirm", "sepa_debit"),
            externalPaymentMethodSpecs = listOf(PaymentMethodFixtures.PAYPAL_EXTERNAL_PAYMENT_METHOD_SPEC),
            displayableCustomPaymentMethods = listOf(PaymentMethodFixtures.PAYPAL_CUSTOM_PAYMENT_METHOD),
            allowsLinkInSavedPaymentMethods = false,
        )

        assertThat(LocalPaymentMethodsResolver(metadata).supportedSavedTypes)
            .containsExactly(PaymentMethod.Type.Card, PaymentMethod.Type.SepaDebit).inOrder()
    }

    @Test
    fun `saved Link is appended when enabled`() {
        val metadata = PaymentMethodMetadataFactory.create(
            stripeIntent = paymentIntent("card"),
            allowsLinkInSavedPaymentMethods = true,
        )

        assertThat(LocalPaymentMethodsResolver(metadata).supportedSavedTypes)
            .containsExactly(PaymentMethod.Type.Card, PaymentMethod.Type.Link).inOrder()
    }

    private fun paymentIntent(vararg codes: String) =
        PaymentIntentFixtures.PI_REQUIRES_PAYMENT_METHOD.copy(paymentMethodTypes = codes.toList())
}
