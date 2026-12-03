package com.stripe.android.checkout

import android.content.Context
import androidx.lifecycle.SavedStateHandle
import com.stripe.android.checkout.analytics.CheckoutAnalyticsEvent.InvocationSource
import com.stripe.android.common.exception.stripeErrorMessage
import com.stripe.android.googlepaylauncher.GooglePayPaymentDataError
import com.stripe.android.googlepaylauncher.GooglePayPaymentDataUpdate
import com.stripe.android.googlepaylauncher.GooglePayPaymentDataUpdateResponse
import com.stripe.android.model.ClientAttributionMetadata
import com.stripe.android.paymentelement.confirmation.gpay.GooglePayConfirmationCallback
import com.stripe.android.payments.core.analytics.ErrorReporter
import com.stripe.android.paymentsheet.R
import com.stripe.android.paymentsheet.repositories.CheckoutSessionResponse
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import javax.inject.Inject

@OptIn(CheckoutSessionPreview::class)
internal class CheckoutGooglePayPaymentDataUpdateCallback @Inject constructor(
    private val context: Context,
    private val taxRegionUpdater: CheckoutSessionTaxRegionUpdater,
    private val stateHolder: CheckoutElementsControllerStateHolder,
    private val addressBuilder: CheckoutGooglePayPaymentDataUpdateAddressBuilder,
    private val mapper: CheckoutGooglePayPaymentDataUpdateMapper,
    private val errorReporter: ErrorReporter,
    private val savedStateHandle: SavedStateHandle,
) : GooglePayConfirmationCallback {
    private val invocationSource = savedStateHandle.getMutableStateFlow(
        INVOCATION_SOURCE_KEY,
        InvocationSource.PaymentElement,
    )

    override fun onLaunch(clientAttributionMetadata: ClientAttributionMetadata) {
        invocationSource.value = if (
            clientAttributionMetadata is ClientAttributionMetadata.CheckoutSession &&
            clientAttributionMetadata.isExpressCheckoutElement
        ) {
            InvocationSource.ExpressCheckoutElement
        } else {
            InvocationSource.PaymentElement
        }
    }

    override fun onComplete(): Long? {
        return savedStateHandle[EXPECTED_AMOUNT]
    }

    override suspend fun onPaymentDataChanged(
        paymentDataUpdate: GooglePayPaymentDataUpdate,
    ): GooglePayPaymentDataUpdateResponse {
        if (paymentDataUpdate.callbackTrigger == GooglePayPaymentDataUpdate.CallbackTrigger.Initialize) {
            withContext(Dispatchers.Main.immediate) {
                savedStateHandle[EXPECTED_AMOUNT] = null
            }
        }

        val currentState = stateHolder.state ?: run {
            return notConfiguredResponse()
        }

        val countryCode = currentState.checkoutSessionResponse.merchantCountry

        return when (val trigger = paymentDataUpdate.callbackTrigger) {
            GooglePayPaymentDataUpdate.CallbackTrigger.Initialize -> {
                updateAddresses(
                    countryCode = countryCode,
                    currentState = currentState,
                    paymentDataUpdate = paymentDataUpdate,
                    addressSources = listOf(
                        CheckoutSessionResponse.TaxAddressSource.SHIPPING,
                        CheckoutSessionResponse.TaxAddressSource.BILLING,
                    ),
                )
            }
            GooglePayPaymentDataUpdate.CallbackTrigger.ShippingAddress -> {
                updateAddresses(
                    countryCode = countryCode,
                    currentState = currentState,
                    paymentDataUpdate = paymentDataUpdate,
                    addressSources = listOf(CheckoutSessionResponse.TaxAddressSource.SHIPPING),
                )
            }
            GooglePayPaymentDataUpdate.CallbackTrigger.PaymentMethod -> {
                updateAddresses(
                    countryCode = countryCode,
                    currentState = currentState,
                    paymentDataUpdate = paymentDataUpdate,
                    addressSources = listOf(CheckoutSessionResponse.TaxAddressSource.BILLING),
                )
            }
            GooglePayPaymentDataUpdate.CallbackTrigger.ShippingOption,
            GooglePayPaymentDataUpdate.CallbackTrigger.Offer,
            null -> {
                reportUnexpectedCallbackTrigger(
                    if (trigger == GooglePayPaymentDataUpdate.CallbackTrigger.ShippingOption) {
                        VALUE_SHIPPING_OPTION_TRIGGER
                    } else {
                        VALUE_OFFER_TRIGGER
                    }
                )

                mapToResponse(
                    countryCode = countryCode,
                    response = currentState.checkoutSessionResponse,
                    paymentDataUpdate = paymentDataUpdate,
                )
            }
        }
    }

    private suspend fun updateAddresses(
        countryCode: String?,
        currentState: CheckoutElementsControllerState,
        paymentDataUpdate: GooglePayPaymentDataUpdate,
        addressSources: List<CheckoutSessionResponse.TaxAddressSource>,
    ): GooglePayPaymentDataUpdateResponse {
        var response = currentState.checkoutSessionResponse

        for (addressSource in addressSources) {
            val address = when (val result = addressBuilder.build(paymentDataUpdate, addressSource)) {
                is CheckoutGooglePayPaymentDataUpdateAddressBuilder.Result.Unavailable -> continue
                is CheckoutGooglePayPaymentDataUpdateAddressBuilder.Result.Available -> result.address
            }

            response = taxRegionUpdater.updateServerStateIfNeeded(
                checkoutSessionResponse = response,
                addressSource = addressSource,
                invocationSource = invocationSource.value,
                address = address,
            ).getOrElse { error ->
                return addressUpdateErrorResponse(addressSource, error)
            }
        }

        return mapToResponse(
            countryCode = countryCode,
            response = response,
            paymentDataUpdate = paymentDataUpdate,
        )
    }

    private fun addressUpdateErrorResponse(
        addressSource: CheckoutSessionResponse.TaxAddressSource,
        error: Throwable,
    ): GooglePayPaymentDataUpdateResponse {
        return GooglePayPaymentDataUpdateResponse(
            newTransactionInfo = null,
            error = GooglePayPaymentDataError(
                reason = when (addressSource) {
                    CheckoutSessionResponse.TaxAddressSource.SHIPPING ->
                        GooglePayPaymentDataError.Reason.ShippingAddressInvalid
                    CheckoutSessionResponse.TaxAddressSource.BILLING ->
                        GooglePayPaymentDataError.Reason.OtherError
                },
                message = error.stripeErrorMessage(context),
                intent = when (addressSource) {
                    CheckoutSessionResponse.TaxAddressSource.SHIPPING ->
                        GooglePayPaymentDataError.Intent.ShippingAddress
                    CheckoutSessionResponse.TaxAddressSource.BILLING ->
                        GooglePayPaymentDataError.Intent.PaymentMethod
                },
            ),
        )
    }

    private suspend fun mapToResponse(
        countryCode: String?,
        response: CheckoutSessionResponse,
        paymentDataUpdate: GooglePayPaymentDataUpdate
    ): GooglePayPaymentDataUpdateResponse {
        return mapper.toResponse(countryCode, response, paymentDataUpdate).also { mapped ->
            val newTotalPrice = mapped.newTransactionInfo?.totalPrice
            if (mapped.error == null && newTotalPrice != null) {
                withContext(Dispatchers.Main.immediate) {
                    savedStateHandle[EXPECTED_AMOUNT] = newTotalPrice
                }
            }
        }
    }

    private fun reportUnexpectedCallbackTrigger(trigger: String) {
        errorReporter.report(
            errorEvent = ErrorReporter.UnexpectedErrorEvent.CHECKOUT_SESSION_GOOGLE_PAY_UNEXPECTED_CALLBACK_TRIGGER,
            additionalNonPiiParams = mapOf(
                FIELD_UNEXPECTED_TRIGGER_TYPE to trigger
            )
        )
    }

    private fun notConfiguredResponse(): GooglePayPaymentDataUpdateResponse {
        return GooglePayPaymentDataUpdateResponse(
            newTransactionInfo = null,
            error = GooglePayPaymentDataError(
                reason = GooglePayPaymentDataError.Reason.OtherError,
                message = context.getString(R.string.stripe_something_went_wrong),
                intent = GooglePayPaymentDataError.Intent.ShippingAddress,
            )
        )
    }

    private companion object {
        const val INVOCATION_SOURCE_KEY = "CheckoutGooglePayPaymentDataUpdateCallback_invocationSource"
        const val EXPECTED_AMOUNT = "CheckoutGooglePayPaymentDataUpdateCallback_expectedAmount"
        const val FIELD_UNEXPECTED_TRIGGER_TYPE = "unexpected_trigger_type"
        const val VALUE_SHIPPING_OPTION_TRIGGER = "shipping_option"
        const val VALUE_OFFER_TRIGGER = "offer"
    }
}
