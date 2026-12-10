package com.stripe.android.lpmfoundations.paymentmethod

import com.stripe.android.lpmfoundations.FormHeaderInformation
import com.stripe.android.lpmfoundations.SupportedPaymentMethod
import com.stripe.android.paymentsheet.model.PaymentMethodIcons
import com.stripe.android.paymentsheet.model.PaymentMethodIncentive
import com.stripe.android.uicore.elements.FormElement

internal class ServerUiDefinitionFactory(
    private val spec: ServerPaymentMethodSpec,
) : UiDefinitionFactory {
    private val icons = PaymentMethodIcons(light = spec.lightImage, dark = spec.darkImage)

    override fun createSupportedPaymentMethod(metadata: PaymentMethodMetadata): SupportedPaymentMethod {
        return SupportedPaymentMethod(
            code = spec.code,
            displayName = spec.title,
            icons = icons,
            iconRequiresTinting = spec.iconRequiresTinting,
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
            icons = icons,
            iconRequiresTinting = spec.iconRequiresTinting,
            promoBadge = null,
            outlinedIcon = null,
        )
    }

    override fun createFormElements(
        metadata: PaymentMethodMetadata,
        arguments: UiDefinitionFactory.Arguments,
    ): List<FormElement> = emptyList()
}
