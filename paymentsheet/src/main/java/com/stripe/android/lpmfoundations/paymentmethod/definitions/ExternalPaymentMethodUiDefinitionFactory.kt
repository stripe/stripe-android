package com.stripe.android.lpmfoundations.paymentmethod.definitions

import com.stripe.android.core.strings.resolvableString
import com.stripe.android.lpmfoundations.SupportedPaymentMethod
import com.stripe.android.lpmfoundations.paymentmethod.PaymentMethodMetadata
import com.stripe.android.lpmfoundations.paymentmethod.UiDefinitionFactory
import com.stripe.android.paymentsheet.model.PaymentMethodIcons
import com.stripe.android.ui.core.elements.ExternalPaymentMethodSpec

internal class ExternalPaymentMethodUiDefinitionFactory(
    private val externalPaymentMethodSpec: ExternalPaymentMethodSpec
) : UiDefinitionFactory.Simple() {
    override val supportsAutomaticTaxBillingAddress: Boolean = false

    override fun createSupportedPaymentMethod(metadata: PaymentMethodMetadata): SupportedPaymentMethod {
        return SupportedPaymentMethod(
            code = externalPaymentMethodSpec.type,
            displayName = externalPaymentMethodSpec.label.resolvableString,
            icons = PaymentMethodIcons(
                light = externalPaymentMethodSpec.lightImageUrl,
                dark = externalPaymentMethodSpec.darkImageUrl,
            ),
            iconRequiresTinting = false,
        )
    }
}
