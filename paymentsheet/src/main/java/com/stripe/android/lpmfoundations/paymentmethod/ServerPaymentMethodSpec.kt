package com.stripe.android.lpmfoundations.paymentmethod

import com.stripe.android.core.strings.ResolvableString
import com.stripe.android.model.PaymentMethodCode
import com.stripe.android.paymentsheet.model.PaymentMethodIcons

internal data class ServerPaymentMethodSpec(
    val code: PaymentMethodCode,
    val icons: PaymentMethodIcons,
    val title: ResolvableString,
    val subtitle: ResolvableString?,
)
