package com.stripe.android.checkout

import com.google.common.truth.Truth.assertThat
import com.stripe.android.elements.ExpressCheckoutElement.Configuration.GooglePayConfiguration
import com.stripe.android.paymentsheet.PaymentSheet
import org.junit.Test

@OptIn(CheckoutSessionPreview::class)
internal class GooglePayConfigurationMapperTest {

    @Test
    fun `default owned config maps to PaymentSheet defaults`() {
        val mapped = GooglePayConfiguration().build().asPaymentSheet(
            merchantCountry = "US",
            currencyCode = "usd",
            liveMode = false,
            isDebugBuild = false,
        )

        assertThat(mapped.environment).isEqualTo(PaymentSheet.GooglePayConfiguration.Environment.Test)
        assertThat(mapped.countryCode).isEqualTo("US")
        assertThat(mapped.buttonType).isEqualTo(PaymentSheet.GooglePayConfiguration.ButtonType.Pay)
    }

    @Test
    fun `all fields map 1 to 1`() {
        val mapped = GooglePayConfiguration()
            .label("Total")
            .buttonType(GooglePayConfiguration.ButtonType.Checkout)
            .additionalEnabledNetworks(listOf("INTERAC"))
            .build()
            .asPaymentSheet(
                merchantCountry = "CA",
                currencyCode = "cad",
                liveMode = true,
                isDebugBuild = false,
            )

        assertThat(mapped.environment)
            .isEqualTo(PaymentSheet.GooglePayConfiguration.Environment.Production)
        assertThat(mapped.countryCode).isEqualTo("CA")
        assertThat(mapped.label).isEqualTo("Total")
        assertThat(mapped.buttonType)
            .isEqualTo(PaymentSheet.GooglePayConfiguration.ButtonType.Checkout)
        assertThat(mapped.additionalEnabledNetworks).containsExactly("INTERAC")
    }

    @Test
    fun `live mode maps to test environment in debug builds`() {
        val mapped = GooglePayConfiguration().build().asPaymentSheet(
            merchantCountry = "US",
            currencyCode = "usd",
            liveMode = true,
            isDebugBuild = true,
        )

        assertThat(mapped.environment).isEqualTo(PaymentSheet.GooglePayConfiguration.Environment.Test)
    }

    @Test
    fun `every button type maps to the matching PaymentSheet value`() {
        GooglePayConfiguration.ButtonType.entries.forEach { buttonType ->
            val mapped = GooglePayConfiguration()
                .buttonType(buttonType)
                .build()
                .asPaymentSheet(
                    merchantCountry = "US",
                    currencyCode = "usd",
                    liveMode = false,
                    isDebugBuild = false,
                )

            assertThat(mapped.buttonType.name).isEqualTo(buttonType.name)
        }
    }
}
