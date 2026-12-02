package com.stripe.android.checkout

import android.graphics.Bitmap
import android.os.Bundle
import android.os.Parcelable
import com.stripe.android.checkout.CheckoutElementsController.Session
import com.stripe.android.elements.ece.AvailableExpressButtonTypesFactory
import com.stripe.android.lpmfoundations.paymentmethod.PaymentMethodMetadata
import com.stripe.android.paymentelement.EmbeddedPaymentElement
import com.stripe.android.paymentelement.embedded.stashNewSelection
import com.stripe.android.paymentsheet.model.PaymentSelection
import com.stripe.android.paymentsheet.model.billingDetails
import com.stripe.android.paymentsheet.repositories.CheckoutSessionResponse
import com.stripe.android.paymentsheet.state.SavedPaymentMethodSelectionState
import kotlinx.parcelize.Parcelize

@OptIn(CheckoutSessionPreview::class)
@Parcelize
internal data class CheckoutElementsControllerState(
    val configuration: CheckoutElementsController.Configuration.State,
    val checkoutSessionResponse: CheckoutSessionResponse,
    val flagImages: Map<String, Bitmap>?,
    val collectedDetails: CheckoutCollectedDetails,
    val paymentMethodMetadata: PaymentMethodMetadata?,
    val expressCheckoutElementPaymentMethodMetadata: PaymentMethodMetadata?,
    val embeddedConfiguration: EmbeddedPaymentElement.Configuration?,
    val paymentSelection: PaymentSelection?,
    val savedPaymentMethodSelectionState: SavedPaymentMethodSelectionState,
    val temporarySelection: String?,
    val previousNewSelections: Bundle,
    val linkEagerPresentationSuppressed: Boolean,
    val mandateState: CheckoutMandateState,
) : Parcelable {
    fun taxRegionAddress(): CheckoutElementsController.Address.State? {
        return when (checkoutSessionResponse.taxAddressSource) {
            CheckoutSessionResponse.TaxAddressSource.SHIPPING -> collectedDetails.shippingAddress
            CheckoutSessionResponse.TaxAddressSource.BILLING ->
                paymentSelection?.billingDetails?.address?.toCheckoutAddress()
                    ?: configuration.defaults.billingDetails?.address
            null -> null
        }
    }

    fun asCheckoutSession(
        paymentOptionFactory: CheckoutPaymentOptionDisplayDataFactory,
        availableExpressButtonTypesFactory: AvailableExpressButtonTypesFactory,
    ): Session {
        return checkoutSessionResponse.asCheckoutSession(
            collectedEmail = collectedDetails.email,
            collectedShippingName = collectedDetails.shippingName,
            collectedShippingAddress = collectedDetails.shippingAddress,
            flagImages = flagImages,
            paymentOption = paymentOptionFactory.create(
                selection = paymentSelection,
                paymentMethodMetadata = paymentMethodMetadata,
                mandateState = mandateState,
            ),
            availableExpressButtonTypes = availableExpressButtonTypesFactory.create(
                paymentMethodMetadata = expressCheckoutElementPaymentMethodMetadata,
                expressCheckoutElementConfiguration = configuration.expressCheckoutElementConfiguration,
                requiresShippingAddress = checkoutSessionResponse.requiresShippingAddress,
            )
        )
    }
}

/**
 * Stashes new selections and returns the saved payment method selection state to
 * [SavedPaymentMethodSelectionState.Idle] when the selection changes.
 */
@OptIn(CheckoutSessionPreview::class)
internal fun CheckoutElementsControllerState.commitSelection(
    selection: PaymentSelection?,
): CheckoutElementsControllerState {
    val updatedPreviousNewSelections = Bundle(previousNewSelections).apply {
        stashNewSelection(selection)
    }
    return copy(
        paymentSelection = selection,
        // Re-applying the current selection (e.g. rebuilt embedded content) keeps a failure.
        savedPaymentMethodSelectionState = if (selection == paymentSelection) {
            savedPaymentMethodSelectionState
        } else {
            SavedPaymentMethodSelectionState.Idle
        },
        previousNewSelections = updatedPreviousNewSelections,
    )
}
