package com.stripe.android.link.utils

import com.google.common.truth.Truth.assertThat
import com.stripe.android.core.model.CountryCode
import com.stripe.android.link.LinkConfiguration
import com.stripe.android.link.TestFactory
import com.stripe.android.model.ConsumerPaymentDetails
import com.stripe.android.paymentsheet.PaymentSheet
import com.stripe.android.paymentsheet.PaymentSheet.BillingDetailsCollectionConfiguration.AddressCollectionMode
import org.junit.Test

class LinkAttachedBillingDetailsTest {

    private val defaultAddress = PaymentSheet.Address(
        city = "South San Francisco",
        country = "US",
        line1 = "354 Oyster Point Blvd",
        postalCode = "94080",
        state = "CA",
    )

    @Test
    fun `create returns null when attaching defaults is disabled`() {
        val result = LinkAttachedBillingDetails.create(
            paymentDetails = paymentDetails(billingAddress = null),
            configuration = configuration(attachDefaults = false),
        )

        assertThat(result).isNull()
    }

    @Test
    fun `create returns null when there are no default billing details`() {
        val result = LinkAttachedBillingDetails.create(
            paymentDetails = paymentDetails(billingAddress = null),
            configuration = configuration().copy(defaultBillingDetails = null),
        )

        assertThat(result).isNull()
    }

    @Test
    fun `create uses every default when Link has no billing details`() {
        val result = LinkAttachedBillingDetails.create(
            paymentDetails = paymentDetails(billingAddress = null),
            configuration = configuration(),
        )

        assertThat(result).isEqualTo(
            LinkAttachedBillingDetails(
                name = "Jane Doe",
                phone = "+15555555555",
                address = defaultAddress,
            )
        )
    }

    @Test
    fun `create keeps Link name over default name`() {
        val result = LinkAttachedBillingDetails.create(
            paymentDetails = paymentDetails(billingAddress = linkAddress(name = "Link Name", countryCode = "US")),
            configuration = configuration(),
        )

        assertThat(result?.name).isNull()
        assertThat(result?.address).isEqualTo(defaultAddress)
    }

    @Test
    fun `create returns null when defaults add nothing`() {
        val result = LinkAttachedBillingDetails.create(
            paymentDetails = paymentDetails(
                billingAddress = linkAddress(name = "Link Name", postalCode = "10001", countryCode = "US"),
            ),
            configuration = configuration().copy(
                defaultBillingDetails = PaymentSheet.BillingDetails(address = defaultAddress, name = " "),
            ),
        )

        assertThat(result).isNull()
    }

    @Test
    fun `address fills ZIP when Link only has matching country`() {
        val result = LinkAttachedBillingDetails.address(
            filling = linkAddress(countryCode = "us"),
            with = defaultAddress,
        )

        assertThat(result).isEqualTo(defaultAddress)
    }

    @Test
    fun `address fills street when Link has matching country and ZIP`() {
        val result = LinkAttachedBillingDetails.address(
            filling = linkAddress(postalCode = " 94080 ", countryCode = "US"),
            with = defaultAddress,
        )

        assertThat(result).isEqualTo(defaultAddress)
    }

    @Test
    fun `address uses default when Link only has a different country`() {
        val result = LinkAttachedBillingDetails.address(
            filling = linkAddress(countryCode = "CA"),
            with = defaultAddress,
        )

        assertThat(result).isEqualTo(defaultAddress)
    }

    @Test
    fun `address keeps Link country when default has no country`() {
        val result = LinkAttachedBillingDetails.address(
            filling = linkAddress(countryCode = "CA"),
            with = PaymentSheet.Address(postalCode = "94080"),
        )

        assertThat(result).isNull()
    }

    @Test
    fun `address keeps Link address when country differs and Link has ZIP`() {
        val result = LinkAttachedBillingDetails.address(
            filling = linkAddress(postalCode = "M5V 2T6", countryCode = "CA"),
            with = defaultAddress,
        )

        assertThat(result).isNull()
    }

    @Test
    fun `address keeps Link address when ZIP differs`() {
        val result = LinkAttachedBillingDetails.address(
            filling = linkAddress(postalCode = "10001", countryCode = "US"),
            with = defaultAddress,
        )

        assertThat(result).isNull()
    }

    @Test
    fun `address keeps Link address when default would drop a field`() {
        val result = LinkAttachedBillingDetails.address(
            filling = linkAddress(line2 = "Unit 4", postalCode = "94080", countryCode = "US"),
            with = defaultAddress,
        )

        assertThat(result).isNull()
    }

    @Test
    fun `address keeps Link address when default adds nothing`() {
        val result = LinkAttachedBillingDetails.address(
            filling = linkAddress(
                line1 = "354 Oyster Point Blvd",
                locality = "South San Francisco",
                administrativeArea = "CA",
                postalCode = "94080",
                countryCode = "US",
            ),
            with = defaultAddress,
        )

        assertThat(result).isNull()
    }

    private fun configuration(attachDefaults: Boolean = true): LinkConfiguration {
        return TestFactory.LINK_CONFIGURATION.copy(
            billingDetailsCollectionConfiguration = PaymentSheet.BillingDetailsCollectionConfiguration(
                address = AddressCollectionMode.Never,
                attachDefaultsToPaymentMethod = attachDefaults,
            ),
            defaultBillingDetails = PaymentSheet.BillingDetails(
                address = defaultAddress,
                email = "default@example.com",
                name = "Jane Doe",
                phone = "+15555555555",
            ),
        )
    }

    private fun paymentDetails(
        billingAddress: ConsumerPaymentDetails.BillingAddress?,
    ): ConsumerPaymentDetails.PaymentDetails {
        return TestFactory.CONSUMER_PAYMENT_DETAILS_CARD.copy(billingAddress = billingAddress)
    }

    private fun linkAddress(
        name: String? = null,
        line1: String? = null,
        line2: String? = null,
        locality: String? = null,
        administrativeArea: String? = null,
        postalCode: String? = null,
        countryCode: String? = null,
    ): ConsumerPaymentDetails.BillingAddress {
        return ConsumerPaymentDetails.BillingAddress(
            name = name,
            line1 = line1,
            line2 = line2,
            locality = locality,
            administrativeArea = administrativeArea,
            postalCode = postalCode,
            countryCode = countryCode?.let { CountryCode(it) },
        )
    }
}
