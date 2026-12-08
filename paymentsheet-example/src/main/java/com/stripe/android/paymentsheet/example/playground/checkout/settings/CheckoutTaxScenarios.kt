@file:OptIn(com.stripe.android.checkout.CheckoutSessionPreview::class)

package com.stripe.android.paymentsheet.example.playground.checkout.settings

import com.stripe.android.paymentsheet.example.playground.settings.Merchant

internal object CheckoutTaxScenarios {
    private val session = CheckoutPlaygroundDefinitions.session
    private val controller = CheckoutPlaygroundDefinitions.Controller

    val group = group(
        "tax",
        "Tax",
        leaf("no_tax", "No tax") {
            set(session.automaticTax, false)
        },
        leaf("automatic_tax_automatic_billing", "Automatic tax — automatic billing") {
            enableAutomaticTax()
            set(session.billingAddressCollection, false)
        },
        leaf("automatic_tax_required_billing", "Automatic tax — required billing") {
            enableAutomaticTax()
            set(session.billingAddressCollection, true)
            set(session.customerUpdate.address, CheckoutCustomerUpdate.Auto)
        },
        leaf("automatic_tax_shipping", "Automatic tax — shipping") {
            enableAutomaticTax()
            set(controller.shippingAddress.shouldSetConfiguration, true)
            set(session.shippingAddressCollection, true)
            set(session.customerUpdate.shipping, CheckoutCustomerUpdate.Auto)
        },
    )

    private fun CheckoutPlaygroundPresetBuilder.enableAutomaticTax() {
        set(session.merchant, Merchant.US_TAX)
        set(session.automaticTax, true)
        set(session.invoiceCreation, true)
    }
}
