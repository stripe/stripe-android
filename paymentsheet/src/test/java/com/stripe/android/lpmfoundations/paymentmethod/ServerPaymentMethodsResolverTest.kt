package com.stripe.android.lpmfoundations.paymentmethod

import com.google.common.truth.Truth.assertThat
import com.stripe.android.lpmfoundations.paymentmethod.definitions.InstantDebitsDefinition
import com.stripe.android.lpmfoundations.paymentmethod.definitions.LinkCardBrandDefinition
import com.stripe.android.model.PaymentIntentFixtures
import com.stripe.android.model.PaymentMethod
import com.stripe.android.model.PaymentMethodFixtures
import com.stripe.android.paymentsheet.model.MobileSession
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
internal class ServerPaymentMethodsResolverTest {
    @Test
    fun `server order includes only methods the SDK can display`() {
        val external = PaymentMethodFixtures.PAYPAL_EXTERNAL_PAYMENT_METHOD_SPEC
        val custom = PaymentMethodFixtures.PAYPAL_CUSTOM_PAYMENT_METHOD
        val resolver = resolverFor(custom.id, "unknown", "affirm", external.type, "external_missing")

        assertThat(resolver.supportedTypes).containsExactly(custom.id, "affirm", external.type).inOrder()
        assertThat(resolver.resolve(custom.id)).isEqualTo(ResolvedPaymentMethod.Custom(custom))
        assertThat(resolver.resolve(external.type)).isEqualTo(ResolvedPaymentMethod.External(external))
        assertThat(resolver.resolve("card")).isNull()
        assertThat(resolver.resolve("unknown")).isNull()
    }

    @Test
    fun `instant debits is selectable by the SDK Link code`() {
        val resolver = resolverFor("instant_debits", "card")

        assertThat(resolver.supportedTypes).containsExactly("link", "card").inOrder()
        assertThat(resolver.resolve("link")).isEqualTo(ResolvedPaymentMethod.Native(InstantDebitsDefinition))
    }

    @Test
    fun `Link card brand is selectable by the SDK Link code`() {
        val resolver = resolverFor("card", "link_card_brand")

        assertThat(resolver.supportedTypes).containsExactly("card", "link").inOrder()
        assertThat(resolver.resolve("link")).isEqualTo(ResolvedPaymentMethod.Native(LinkCardBrandDefinition))
    }

    @Test
    fun `both Link variants retain their display identity and server order`() {
        val resolver = resolverFor("instant_debits", "card", "link_card_brand")
        val uiResolver = PaymentMethodUIResolver(PaymentMethodMetadataFactory.create(), resolver)

        assertThat(resolver.supportedTypes).containsExactly("link", "card", "link").inOrder()
        assertThat(uiResolver.sortedSupportedPaymentMethods().map { it.syntheticCode })
            .containsExactly("link_instant_debits", "card", "link_card_brand").inOrder()
        assertThat(resolver.resolve("link")).isEqualTo(ResolvedPaymentMethod.Native(InstantDebitsDefinition))
    }

    @Test
    fun `saved methods use reusable server types and the saved Link setting`() {
        val resolver = resolverFor("sepa_debit", "cpmt_paypal", "affirm", "card", "external_paypal", savedLink = true)

        assertThat(resolver.supportedSavedTypes)
            .containsExactly(PaymentMethod.Type.SepaDebit, PaymentMethod.Type.Card, PaymentMethod.Type.Link).inOrder()
    }

    private fun resolverFor(vararg codes: String, savedLink: Boolean = false): ServerPaymentMethodsResolver {
        val external = PaymentMethodFixtures.PAYPAL_EXTERNAL_PAYMENT_METHOD_SPEC
        val metadata = PaymentMethodMetadataFactory.create(
            stripeIntent = PaymentIntentFixtures.PI_REQUIRES_PAYMENT_METHOD.copy(paymentMethodTypes = listOf("card")),
            paymentMethodOrder = listOf("card", external.type),
            externalPaymentMethodSpecs = listOf(external),
            displayableCustomPaymentMethods = listOf(PaymentMethodFixtures.PAYPAL_CUSTOM_PAYMENT_METHOD),
            allowsLinkInSavedPaymentMethods = savedLink,
        )
        return ServerPaymentMethodsResolver(
            metadata = metadata,
            availability = MobileSession.PaymentMethodAvailability(
                paymentMethods = codes.map { MobileSession.PaymentMethodEntry(type = it, display = null) },
                linkEnabled = true,
            ),
        )
    }
}
