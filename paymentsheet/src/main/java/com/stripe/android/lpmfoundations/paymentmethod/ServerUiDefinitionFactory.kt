package com.stripe.android.lpmfoundations.paymentmethod

import com.stripe.android.lpmfoundations.FormHeaderInformation
import com.stripe.android.lpmfoundations.SupportedPaymentMethod
import com.stripe.android.paymentsheet.model.PaymentMethodIncentive
import com.stripe.android.uicore.elements.FormElement

internal class ServerUiDefinitionFactory(
    private val spec: ServerPaymentMethodSpec,
) : UiDefinitionFactory {
    override fun createSupportedPaymentMethod(metadata: PaymentMethodMetadata): SupportedPaymentMethod {
        return SupportedPaymentMethod(
            code = spec.code,
            displayName = spec.title,
            icons = spec.icons,
            subtitle = spec.subtitle,
        )
    }

    override fun createFormHeaderInformation(
        metadata: PaymentMethodMetadata,
        customerHasSavedPaymentMethods: Boolean,
        incentive: PaymentMethodIncentive?,
    ): FormHeaderInformation {
        return FormHeaderInformation(
            displayName = spec.title,
            shouldShowIcon = true,
            icons = spec.icons,
            promoBadge = null,
            outlinedIcon = null,
        )
    }

    override fun createFormElements(
        metadata: PaymentMethodMetadata,
        arguments: UiDefinitionFactory.Arguments,
    ): List<FormElement> = emptyList()
}
