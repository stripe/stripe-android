package com.stripe.android.paymentsheet.example.playground.checkout.settings

import com.stripe.android.paymentsheet.example.playground.checkout.normalizedPlaygroundBaseUrl
import com.stripe.android.paymentsheet.example.playground.settings.Merchant
import com.stripe.android.paymentsheet.example.playground.settings.Currency as PlaygroundCurrency

internal object CheckoutSessionDefinitions {
    val backendUrl = optionalText(
        key = "session.backend_url",
        displayName = "Backend URL",
        validate = { value ->
            if (value.isBlank()) null else runCatching { normalizedPlaygroundBaseUrl(value) }.exceptionOrNull()?.message
        },
    )
    val customStripeApi = optionalText(
        key = "session.custom_stripe_api",
        displayName = "Custom Stripe API",
    )
    val customer: CheckoutPlaygroundSettingDefinition.Value<CheckoutCustomer> = choice(
        key = "session.customer",
        displayName = "Customer",
        options = CheckoutCustomer.entries.map { it.displayName to it },
        serialize = CheckoutCustomer::serializedValue,
    )
    val customerId = optionalText(
        key = "session.customer_id",
        displayName = "Customer ID",
        validate = { null },
        isApplicable = { settings -> settings[customer] == CheckoutCustomer.Returning },
    )
    val paymentMethodSave = boolean(
        key = "session.payment_method_save",
        displayName = "Save payment methods",
        defaultValue = true,
        isApplicable = { settings -> settings[customer] != CheckoutCustomer.Guest },
    )
    val paymentMethodRemove = boolean(
        key = "session.payment_method_remove",
        displayName = "Remove saved payment methods",
        defaultValue = true,
        isApplicable = { settings -> settings[customer] == CheckoutCustomer.Returning },
    )
    val customerEmail = text(
        key = "session.customer_email",
        displayName = "Customer email",
        defaultValue = "email@example.com",
        validate = optionalEmail,
    )
    val customerUpdate = CheckoutCustomerUpdateDefinitions()
    val currency = choice(
        key = "session.currency",
        displayName = "Currency",
        defaultValue = PlaygroundCurrency.USD,
        options = PlaygroundCurrency.entries.map {
            it.displayName to it
        },
        serialize = PlaygroundCurrency::value,
    )
    val merchant: CheckoutPlaygroundSettingDefinition.Value<Merchant> = choice(
        key = "session.merchant",
        displayName = "Merchant",
        options = Merchant.entries.map { it.name to it },
        serialize = Merchant::value,
        onValueChanged = { merchant ->
            if (merchant != Merchant.Custom) {
                update(customSecretKey, null)
                update(customPublishableKey, null)
            }
        },
    )
    val customSecretKey: CheckoutPlaygroundSettingDefinition.Value<String?> = optionalText(
        key = "session.custom_secret_key",
        displayName = "Custom Secret Key",
        isApplicable = { settings -> settings[merchant] == Merchant.Custom },
        onValueChanged = {
            if (this[customer] == CheckoutCustomer.Returning) {
                update(customer, CheckoutCustomer.New)
            }
        },
        validate = { value ->
            if (value.isNullOrBlank()) "Required for custom merchant" else null
        },
    )
    val customPublishableKey: CheckoutPlaygroundSettingDefinition.Value<String?> = optionalText(
        key = "session.custom_publishable_key",
        displayName = "Custom Publishable Key",
        isApplicable = { settings -> settings[merchant] == Merchant.Custom },
        onValueChanged = {
            if (this[customer] == CheckoutCustomer.Returning) {
                update(customer, CheckoutCustomer.New)
            }
        },
        validate = { value ->
            if (value.isNullOrBlank()) "Required for custom merchant" else null
        },
    )
    val automaticPaymentMethods = boolean(
        key = "session.automatic_payment_methods",
        displayName = "Automatic payment methods",
        defaultValue = true,
    )
    val allowedPaymentMethodTypes = value(
        key = "session.payment_method_types",
        displayName = "Allowed payment method types (comma separated)",
        defaultValue = listOf("card"),
        encode = { values -> values.joinToString(", ") },
        decode = { serialized ->
            Result.success(
                serialized.split(',')
                    .map(String::trim)
                    .filter(String::isNotEmpty)
                    .distinct()
            )
        },
        isApplicable = { settings -> !settings[automaticPaymentMethods] },
    )
    val automaticTax: CheckoutPlaygroundSettingDefinition.Value<Boolean> = boolean(
        key = "session.automatic_tax",
        displayName = "Automatic tax",
        onValueChanged = { enabled ->
            if (enabled) {
                update(merchant, Merchant.US_TAX)
            }
        },
    )
    val adaptivePricingCountry: CheckoutPlaygroundSettingDefinition.Value<AdaptivePricingCountry> = choice(
        key = "session.adaptive_pricing_country",
        displayName = "Adaptive pricing country",
        options = AdaptivePricingCountry.entries.map { it.displayName to it },
        serialize = AdaptivePricingCountry::serializedValue,
        onValueChanged = { country ->
            country.testEmail?.let { email ->
                update(customerEmail, email)
            }
        },
    )
    val shippingAddressCollection = boolean(
        key = "session.shipping_address_collection",
        displayName = "Collect shipping address",
    )
    val billingAddressCollection = boolean(
        key = "session.billing_address_collection",
        displayName = "Collect billing address",
    )
    val invoiceCreation = boolean(
        key = "session.invoice_creation",
        displayName = "Invoice creation",
        defaultValue = false,
    )
    val allowPromotionCodes = boolean(
        key = "session.allow_promotion_codes",
        displayName = "Allow promotion codes",
        defaultValue = false,
    )
    val configuration: CheckoutPlaygroundSettingDefinition.Configuration = configuration(
        key = "session",
        displayName = "Server side config",
        children = arrayOf(
            backendUrl,
            customStripeApi,
            customer,
            customerId,
            paymentMethodSave,
            paymentMethodRemove,
            customerEmail,
            customerUpdate.configuration,
            currency,
            merchant,
            customSecretKey,
            customPublishableKey,
            automaticPaymentMethods,
            allowedPaymentMethodTypes,
            automaticTax,
            adaptivePricingCountry,
            shippingAddressCollection,
            billingAddressCollection,
            invoiceCreation,
            allowPromotionCodes,
        ),
    )
}

internal enum class CheckoutCustomer(
    val displayName: String,
    val serializedValue: String,
) {
    Guest("Guest", "guest"),
    New("New", "new"),
    Returning("Returning", "returning"),
}

internal enum class AdaptivePricingCountry(
    val displayName: String,
    val serializedValue: String,
    val countryCode: String?,
) {
    None("Off", "", null),
    France("France", "FR", "FR"),
    Japan("Japan", "JP", "JP"),
    ;

    val testEmail: String?
        get() = countryCode?.let { "test+location_${it.uppercase()}@example.com" }
}

internal class CheckoutCustomerUpdateDefinitions {
    val address = field("address", "Address")
    val name = field("name", "Name")
    val shipping = field("shipping", "Shipping")
    val configuration = configuration(
        key = "session.customer_update",
        displayName = "Customer update",
        children = arrayOf(address, name, shipping),
    )

    private fun field(key: String, displayName: String) = choice(
        key = "session.customer_update.$key",
        displayName = displayName,
        options = CheckoutCustomerUpdate.entries.map { it.name to it },
        serialize = CheckoutCustomerUpdate::serializedValue,
    )
}

internal enum class CheckoutCustomerUpdate(val serializedValue: String) {
    Default(""),
    Auto("auto"),
    Never("never"),
}
