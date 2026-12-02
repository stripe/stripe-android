package com.stripe.android.checkout

import com.stripe.android.elements.PaymentElement
import com.stripe.android.paymentsheet.BuildConfig
import com.stripe.android.paymentsheet.PaymentSheet
import com.stripe.android.paymentsheet.addresselement.AddressDetails
import com.stripe.android.paymentsheet.repositories.CheckoutSessionResponse
import com.stripe.android.elements.CheckoutGooglePayConfiguration.Display as GooglePayDisplay

@OptIn(CheckoutSessionPreview::class)
internal fun CheckoutSessionResponse.toBillingDetailsCollectionConfiguration():
    PaymentSheet.BillingDetailsCollectionConfiguration = PaymentSheet.BillingDetailsCollectionConfiguration(
    address = if (requiresBillingAddress) {
        PaymentSheet.BillingDetailsCollectionConfiguration.AddressCollectionMode.Full
    } else {
        PaymentSheet.BillingDetailsCollectionConfiguration.AddressCollectionMode.Automatic
    },
)

@OptIn(CheckoutSessionPreview::class)
internal fun CheckoutElementsController.Configuration.State.resolveMerchantDisplayName(
    checkoutSessionResponse: CheckoutSessionResponse,
    appName: String,
): String = merchantDisplayName ?: checkoutSessionResponse.businessName ?: appName

@OptIn(CheckoutSessionPreview::class)
internal fun CheckoutElementsController.Configuration.State.toExpressCheckoutElementGooglePayConfiguration(
    checkoutSessionResponse: CheckoutSessionResponse,
): PaymentSheet.GooglePayConfiguration? =
    expressCheckoutElementConfiguration?.let { configuration ->
        checkoutSessionResponse.merchantCountry?.let { merchantCountry ->
            configuration.googlePayConfiguration.asPaymentSheet(
                merchantCountry = merchantCountry,
                currencyCode = checkoutSessionResponse.currency,
                liveMode = checkoutSessionResponse.livemode,
                isDebugBuild = BuildConfig.DEBUG,
            )
        }
    }

@OptIn(CheckoutSessionPreview::class)
internal fun PaymentElement.Configuration.State.toGooglePayConfiguration(
    checkoutSessionResponse: CheckoutSessionResponse,
): PaymentSheet.GooglePayConfiguration? =
    googlePayConfiguration
        .takeIf { it.display == GooglePayDisplay.Automatic }
        ?.let { configuration ->
            checkoutSessionResponse.merchantCountry?.let { merchantCountry ->
                configuration.asPaymentSheet(
                    merchantCountry = merchantCountry,
                    currencyCode = checkoutSessionResponse.currency,
                    liveMode = checkoutSessionResponse.livemode,
                    isDebugBuild = BuildConfig.DEBUG,
                )
            }
        }

@OptIn(CheckoutSessionPreview::class)
internal fun CheckoutElementsController.Configuration.State.toBillingDetails(
    checkoutSessionResponse: CheckoutSessionResponse,
    collectedEmail: String?,
): PaymentSheet.BillingDetails = PaymentSheet.BillingDetails(
    address = defaults.billingDetails?.address?.asPaymentSheet(),
    email = checkoutSessionResponse.fixedEmail ?: collectedEmail,
    name = defaults.billingDetails?.name,
    phone = defaults.phone,
)

@OptIn(CheckoutSessionPreview::class)
internal fun CheckoutCollectedDetails.toShippingDetails(): AddressDetails = AddressDetails(
    name = shippingName,
    address = shippingAddress?.asPaymentSheet(),
)
