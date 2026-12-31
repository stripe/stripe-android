package com.stripe.android.lpmfoundations.paymentmethod.definitions

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.google.common.truth.Truth.assertThat
import com.google.testing.junit.testparameterinjector.TestParameter
import com.stripe.android.lpmfoundations.paymentmethod.PaymentMethodMetadataFactory
import com.stripe.android.lpmfoundations.paymentmethod.formElements
import com.stripe.android.lpmfoundations.paymentmethod.isSupported
import com.stripe.android.model.PaymentMethod
import com.stripe.android.model.StripeIntent
import com.stripe.android.testing.PaymentIntentFactory
import com.stripe.android.testing.SetupIntentFactory
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestParameterInjector

@RunWith(RobolectricTestParameterInjector::class)
internal class PixDefinitionTest {
    @Test
    fun `supports payment setup future use and setup intents`(
        @TestParameter intentScenario: LpmBillingAddressTestConfiguration.IntentScenario,
    ) {
        val metadata = PaymentMethodMetadataFactory.create(
            stripeIntent = intentScenario.stripeIntent(PaymentMethod.Type.Pix),
        )

        assertThat(PixDefinition.isSupported(metadata)).isTrue()
        assertThat(PixDefinition.requiresMandate(metadata)).isEqualTo(
            intentScenario != LpmBillingAddressTestConfiguration.IntentScenario.PaymentIntent
        )
    }

    @Test
    fun `domestic form has no Pix specific fields`() {
        val metadata = pixMetadata(buyerCountry = "BR", merchantCountry = "BR")

        assertThat(PixDefinition.formElements(metadata)).isEmpty()
    }

    @Test
    fun `missing merchant country falls back to Brazilian buyer country`() {
        val metadata = pixMetadata(buyerCountry = "BR", merchantCountry = null)

        assertThat(PixDefinition.formElements(metadata)).isEmpty()
    }

    @Test
    fun `missing merchant country preserves international form for US buyer`() {
        val metadata = pixMetadata(buyerCountry = "US", merchantCountry = null)

        assertThat(PixDefinition.formElements(metadata).map { it.identifier.v1 })
            .contains("billing_details[tax_id]_section")
    }

    @Test
    fun `international form collects required details and shows linked disclosure`() {
        val metadata = pixMetadata(buyerCountry = "BR", merchantCountry = "US")

        val formElements = PixDefinition.formElements(metadata)

        assertThat(formElements.map { it.identifier.v1 }).containsExactly(
            "billing_details[name]_section",
            "billing_details[email]_section",
            "billing_details[tax_id]_section",
            "pix_international_disclosure",
        ).inOrder()
        val context = ApplicationProvider.getApplicationContext<Context>()
        assertThat(formElements.last().mandateText?.resolve(context)).isEqualTo(
            "This is an international purchase and excludes a 3.5% IOF fee. By proceeding, " +
                "you acknowledge and accept <a href=\"$EBANX_TERMS_URL\">Ebanx’s terms and conditions</a>."
        )
    }

    @Test
    fun `Brazilian merchant uses domestic form even when buyer is abroad`() {
        val metadata = pixMetadata(buyerCountry = "US", merchantCountry = "BR")

        assertThat(PixDefinition.formElements(metadata)).isEmpty()
    }

    @Test
    fun `Brazilian merchant saving Pix asks only buyers abroad for a tax ID`() {
        val pix = listOf("pix")
        val savingIntents = { buyerCountry: String ->
            listOf(
                PaymentIntentFactory.create(
                    paymentMethodTypes = pix,
                    setupFutureUsage = StripeIntent.Usage.OffSession,
                    countryCode = buyerCountry,
                    currency = "brl",
                ),
                SetupIntentFactory.create(paymentMethodTypes = pix, countryCode = buyerCountry),
            )
        }
        val formFields = { intent: StripeIntent ->
            val metadata = PaymentMethodMetadataFactory.create(stripeIntent = intent).copy(merchantCountry = "BR")
            PixDefinition.formElements(metadata).map { it.identifier.v1 }
        }

        savingIntents("US").forEach { intent ->
            assertThat(formFields(intent)).containsExactly(
                "billing_details[name]_section",
                "billing_details[email]_section",
                "billing_details[tax_id]_section",
            ).inOrder()
        }
        savingIntents("BR").forEach { intent ->
            assertThat(formFields(intent)).isEmpty()
        }
    }

    @Test
    fun `does not redisplay saved payment methods`() {
        assertThat(PixDefinition.supportedAsSavedPaymentMethod).isFalse()
    }

    private fun pixMetadata(buyerCountry: String, merchantCountry: String?) =
        PaymentMethodMetadataFactory.create(
            stripeIntent = PaymentIntentFactory.create(
                paymentMethodTypes = listOf("pix"),
                countryCode = buyerCountry,
                currency = "brl",
            ),
        ).copy(merchantCountry = merchantCountry)

    private companion object {
        const val EBANX_TERMS_URL =
            "https://www.ebanx.com/pt-br/legal/consumidores/brasil/termos-para-processar-pagamentos/"
    }
}
