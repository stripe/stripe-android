package com.stripe.android.paymentsheet

import com.stripe.android.lpmfoundations.paymentmethod.PaymentMethodOrientation
import com.stripe.android.lpmfoundations.paymentmethod.paymentMethodOrientation
import com.stripe.android.paymentsheet.model.PaymentSelection
import com.stripe.android.paymentsheet.navigation.PaymentSheetScreen

internal fun PaymentSheetViewModel.shouldLaunchCvcRecollectionScreen(selection: PaymentSelection.Saved): Boolean {
    return requiresCvcRecollection(selection) {
        paymentMethodMetadata.value?.paymentMethodOrientation() == PaymentMethodOrientation.Vertical &&
            navigationHandler.currentScreen.value !is PaymentSheetScreen.CvcRecollection
    }
}

internal fun PaymentSheetViewModel.shouldAttachCvc(selection: PaymentSelection.Saved): Boolean {
    return requiresCvcRecollection(selection) {
        paymentMethodMetadata.value?.paymentMethodOrientation() == PaymentMethodOrientation.Horizontal
    }
}

internal fun PaymentSheetViewModel.isCvcRecollectionEnabled(): Boolean {
    return paymentMethodMetadata.value?.run {
        cvcRecollectionHandler.cvcRecollectionEnabled(
            stripeIntent = stripeIntent,
        )
    } ?: false
}

private fun PaymentSheetViewModel.requiresCvcRecollection(
    selection: PaymentSelection.Saved,
    extraRequirements: () -> Boolean
): Boolean {
    return paymentMethodMetadata.value?.run {
        val requiresCvcRecollection = cvcRecollectionHandler.requiresCVCRecollection(
            stripeIntent = stripeIntent,
            paymentMethod = selection.paymentMethod,
            optionsParams = selection.paymentMethodOptionsParams,
        )

        requiresCvcRecollection && extraRequirements()
    } ?: false
}
