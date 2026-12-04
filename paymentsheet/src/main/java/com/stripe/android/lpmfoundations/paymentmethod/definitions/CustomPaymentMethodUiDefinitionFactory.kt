package com.stripe.android.lpmfoundations.paymentmethod.definitions

import com.stripe.android.core.strings.resolvableString
import com.stripe.android.lpmfoundations.FormElementsBuilder
import com.stripe.android.lpmfoundations.SupportedPaymentMethod
import com.stripe.android.lpmfoundations.paymentmethod.DisplayableCustomPaymentMethod
import com.stripe.android.lpmfoundations.paymentmethod.PaymentMethodMetadata
import com.stripe.android.lpmfoundations.paymentmethod.UiDefinitionFactory
import com.stripe.android.paymentsheet.model.PaymentMethodIcons
import com.stripe.android.ui.core.elements.StaticTextElement
import com.stripe.android.uicore.elements.FormFieldId

internal class CustomPaymentMethodUiDefinitionFactory(
    private val displayableCustomPaymentMethod: DisplayableCustomPaymentMethod
) : UiDefinitionFactory.Simple() {
    override val supportsAutomaticTaxBillingAddress: Boolean = false

    override fun createSupportedPaymentMethod(metadata: PaymentMethodMetadata): SupportedPaymentMethod {
        return SupportedPaymentMethod(
            code = displayableCustomPaymentMethod.id,
            displayName = displayableCustomPaymentMethod.displayName.resolvableString,
            subtitle = displayableCustomPaymentMethod.subtitle,
            icons = PaymentMethodIcons(
                light = displayableCustomPaymentMethod.logoUrl,
                dark = displayableCustomPaymentMethod.logoUrl,
            ),
            iconRequiresTinting = false,
        )
    }

    override fun buildFormElements(
        metadata: PaymentMethodMetadata,
        arguments: UiDefinitionFactory.Arguments,
        builder: FormElementsBuilder,
    ) {
        displayableCustomPaymentMethod.subtitle?.let { subtitle ->
            builder.header(
                StaticTextElement(
                    identifier = FormFieldId.Generic("CustomPaymentMethodHeader"),
                    text = subtitle,
                )
            )
        }

        if (displayableCustomPaymentMethod.doesNotCollectBillingDetails) {
            builder.ignoreContactInformationRequirements()
            builder.ignoreBillingAddressRequirements()
        }
    }
}
