package com.stripe.android.lpmfoundations.paymentmethod

import com.stripe.android.core.images.Image
import com.stripe.android.core.strings.ResolvableString
import com.stripe.android.model.PaymentMethodCode

internal data class ServerPaymentMethodSpec(
    val code: PaymentMethodCode,
    val lightImage: Image,
    val darkImage: Image?,
    val title: ResolvableString,
    val subtitle: ResolvableString?,
    val iconRequiresTinting: Boolean,
)
