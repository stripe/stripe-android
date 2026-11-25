package com.stripe.android.paymentsheet.ui

import com.stripe.android.core.strings.ResolvableString
import com.stripe.android.lpmfoundations.FormHeaderInformation

internal sealed interface SheetTitle {
    data class Text(val text: ResolvableString) : SheetTitle

    data class PaymentMethod(val headerInformation: FormHeaderInformation) : SheetTitle
}
