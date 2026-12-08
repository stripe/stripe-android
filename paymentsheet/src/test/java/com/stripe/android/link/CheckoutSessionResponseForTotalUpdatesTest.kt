@file:OptIn(com.stripe.android.checkout.CheckoutSessionPreview::class)

package com.stripe.android.link

import com.google.common.truth.Truth.assertThat
import com.stripe.android.lpmfoundations.paymentmethod.IntegrationMetadata
import com.stripe.android.lpmfoundations.paymentmethod.PaymentMethodMetadataFactory
import com.stripe.android.paymentsheet.repositories.CheckoutSessionResponse
import com.stripe.android.paymentsheet.repositories.CheckoutSessionResponseFactory
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
internal class CheckoutSessionResponseForTotalUpdatesTest {
    @Test
    fun `updates the total when the customer picks payment details in Link`() {
        val response = checkoutSessionResponseForTotalUpdates(
            paymentMethodMetadata = metadata(BILLING_TAX_RESPONSE),
            linkLaunchMode = LinkLaunchMode.Full(showSecondaryButton = true),
        )

        assertThat(response).isEqualTo(BILLING_TAX_RESPONSE)
    }

    @Test
    fun `doesn't update the total when Link confirms payment details picked earlier`() {
        val response = checkoutSessionResponseForTotalUpdates(
            paymentMethodMetadata = metadata(BILLING_TAX_RESPONSE),
            linkLaunchMode = LinkLaunchMode.Confirmation(
                selectedPayment = LinkPaymentMethod.ConsumerPaymentDetails(
                    details = TestFactory.CONSUMER_PAYMENT_DETAILS_CARD,
                    collectedCvc = null,
                    billingPhone = null,
                ),
            ),
        )

        assertThat(response).isNull()
    }

    @Test
    fun `doesn't update the total when the customer only selects payment details in Link`() {
        val response = checkoutSessionResponseForTotalUpdates(
            paymentMethodMetadata = metadata(BILLING_TAX_RESPONSE),
            linkLaunchMode = LinkLaunchMode.PaymentMethodSelection(selectedPayment = null),
        )

        assertThat(response).isNull()
    }

    @Test
    fun `doesn't update the total when tax isn't calculated from the billing address`() {
        val response = checkoutSessionResponseForTotalUpdates(
            paymentMethodMetadata = metadata(
                CheckoutSessionResponseFactory.create(
                    automaticTaxEnabled = true,
                    taxAddressSource = CheckoutSessionResponse.TaxAddressSource.SHIPPING,
                )
            ),
            linkLaunchMode = LinkLaunchMode.Full(showSecondaryButton = true),
        )

        assertThat(response).isNull()
    }

    private fun metadata(checkoutSessionResponse: CheckoutSessionResponse) = PaymentMethodMetadataFactory.create(
        integrationMetadata = IntegrationMetadata.CheckoutSession(
            instancesKey = "test_instances_key",
            checkoutSessionResponse = checkoutSessionResponse,
            collectedEmail = null,
        ),
    )

    private companion object {
        val BILLING_TAX_RESPONSE = CheckoutSessionResponseFactory.create(
            automaticTaxEnabled = true,
            taxAddressSource = CheckoutSessionResponse.TaxAddressSource.BILLING,
        )
    }
}
