package com.stripe.android.paymentelement.embedded.content

import com.stripe.android.paymentelement.EmbeddedPaymentElement

internal object EmbeddedConfigurationFactory {
    fun create(
        merchantDisplayName: String = "Example, Inc.",
        formSheetAction: EmbeddedPaymentElement.FormSheetAction = EmbeddedPaymentElement.FormSheetAction.Confirm,
        primaryButtonLabel: String? = null,
    ): EmbeddedPaymentElement.Configuration = EmbeddedPaymentElement.Configuration.Builder(merchantDisplayName)
        .formSheetAction(formSheetAction)
        .apply { primaryButtonLabel?.let { primaryButtonLabel(it) } }
        .build()
}
