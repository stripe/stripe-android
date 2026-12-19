package com.stripe.android.paymentsheet.repositories

import com.stripe.android.checkouttesting.DEFAULT_CHECKOUT_SESSION_ID
import com.stripe.android.model.ElementsSession
import com.stripe.android.model.PaymentIntent
import com.stripe.android.model.SetupIntent
import com.stripe.android.paymentsheet.model.CheckoutSessionClientSecret

internal object CheckoutSessionResponseFactory {
    fun create(
        id: String = DEFAULT_CHECKOUT_SESSION_ID,
        clientSecret: String = "${id}_secret_test",
        amount: Long = 1000L,
        currency: String = "usd",
        integrationCurrency: String = currency,
        paymentStatus: CheckoutSessionResponse.PaymentStatus = CheckoutSessionResponse.PaymentStatus.UNPAID,
        status: CheckoutSessionResponse.Status = CheckoutSessionResponse.Status.OPEN,
        liveMode: Boolean = false,
        customerEmail: String? = null,
        elementsSession: ElementsSession? = null,
        paymentIntent: PaymentIntent? = null,
        setupIntent: SetupIntent? = null,
        customer: CheckoutSessionResponse.Customer? = null,
        savedPaymentMethodsOfferSave: CheckoutSessionResponse.SavedPaymentMethodsOfferSave? = null,
        checkoutItems: List<CheckoutSessionResponse.CheckoutItem> = listOf(checkoutItem(amount, currency)),
        totalSummary: CheckoutSessionResponse.TotalSummary = createTotalSummary(checkoutItems),
        adaptivePricingInfo: CheckoutSessionResponse.AdaptivePricingInfo? = null,
        taxMeta: CheckoutSessionResponse.TaxMeta? = CheckoutSessionResponse.TaxMeta(
            CheckoutSessionResponse.TaxComputationType.OFF,
            null,
        ),
        automaticTaxEnabled: Boolean = false,
        taxAddressSource: CheckoutSessionResponse.TaxAddressSource? = null,
        allowedShippingCountries: List<String>? = null,
        requiresShippingAddress: Boolean = false,
        requiresBillingAddress: Boolean = false,
        merchantCountry: String? = "US",
        businessName: String? = "Example, Inc.",
        configId: String? = null,
        automaticPaymentMethodTypes: Boolean? = null,
    ) = CheckoutSessionResponse(
        clientSecret = CheckoutSessionClientSecret(clientSecret),
        paymentResponse = null,
        configId = configId,
        automaticPaymentMethodTypes = automaticPaymentMethodTypes,
        currency = currency,
        integrationCurrency = integrationCurrency,
        paymentStatus = paymentStatus,
        status = status,
        livemode = liveMode,
        customerEmail = customerEmail,
        elementsSession = elementsSession,
        paymentIntent = paymentIntent,
        setupIntent = setupIntent,
        customer = customer,
        savedPaymentMethodsOfferSave = savedPaymentMethodsOfferSave,
        checkoutItems = checkoutItems,
        totalSummary = totalSummary,
        adaptivePricingInfo = adaptivePricingInfo,
        taxMeta = taxMeta,
        automaticTaxEnabled = automaticTaxEnabled,
        taxAddressSource = taxAddressSource,
        allowedShippingCountries = allowedShippingCountries,
        requiresShippingAddress = requiresShippingAddress,
        requiresBillingAddress = requiresBillingAddress,
        merchantCountry = merchantCountry,
        businessName = businessName,
    )

    private fun createTotalSummary(
        checkoutItems: List<CheckoutSessionResponse.CheckoutItem>,
    ): CheckoutSessionResponse.TotalSummary {
        val items = checkoutItems.flatMap { it.oneTimePrice.items }
        return CheckoutSessionResponse.TotalSummary(
            subtotal = items.sumOf { it.subtotal },
            total = items.sumOf { it.total },
            taxExclusive = items.sumOf { it.taxExclusive },
            taxInclusive = items.sumOf { it.taxInclusive },
            totalTaxAmounts = items.flatMap { it.taxAmounts },
            totalDiscountAmounts = emptyList(),
        )
    }

    fun checkoutItem(
        total: Long = 1000L,
        currency: String = "usd",
        name: String = "Widget",
        quantity: Int = 1,
        subtotal: Long = total,
        unitAmount: Long = total,
        key: String = "group_1",
        innerItemKey: String = "item_1",
        discount: Long = 0,
    ) = CheckoutSessionResponse.CheckoutItem(
        key = key,
        oneTimePrice = CheckoutSessionResponse.OneTimePrice(
            items = listOf(
                CheckoutSessionResponse.OneTimePriceItem(
                    innerItemKey = innerItemKey,
                    price = CheckoutSessionResponse.Price(
                        id = "price_1",
                        currency = currency,
                        unitAmount = unitAmount,
                        product = CheckoutSessionResponse.Product(name, emptyList()),
                    ),
                    quantity = quantity,
                    subtotal = subtotal,
                    total = total,
                    discount = discount,
                    unitAmount = unitAmount,
                    unitAmountDecimal = null,
                    unitLabel = null,
                    taxAmounts = emptyList(),
                    taxInclusive = 0,
                    taxExclusive = 0,
                    adjustableQuantity = null,
                )
            )
        )
    )
}
