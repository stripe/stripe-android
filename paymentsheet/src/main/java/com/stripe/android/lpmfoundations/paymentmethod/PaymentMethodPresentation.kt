package com.stripe.android.lpmfoundations.paymentmethod

import com.stripe.android.core.strings.ResolvableString
import com.stripe.android.core.strings.orEmpty
import com.stripe.android.paymentsheet.PaymentSheet

internal fun PaymentMethodMetadata.paymentMethodOrientation(): PaymentMethodOrientation = when (paymentMethodLayout) {
    PaymentSheet.PaymentMethodLayout.Horizontal -> PaymentMethodOrientation.Horizontal
    PaymentSheet.PaymentMethodLayout.Vertical -> PaymentMethodOrientation.Vertical
    PaymentSheet.PaymentMethodLayout.Automatic -> if (PaymentMethodsResolver.create(this).supportedTypes.size > 2) {
        PaymentMethodOrientation.Vertical
    } else {
        PaymentMethodOrientation.Horizontal
    }
}

internal fun PaymentMethodMetadata.displayNameForCode(code: String?): ResolvableString =
    code?.let { PaymentMethodUIResolver(this).supportedPaymentMethodForCode(it) }?.displayName.orEmpty()
