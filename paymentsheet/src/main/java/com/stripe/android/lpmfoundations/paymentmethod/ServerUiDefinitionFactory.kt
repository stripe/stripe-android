package com.stripe.android.lpmfoundations.paymentmethod

import com.stripe.android.lpmfoundations.FormHeaderInformation
import com.stripe.android.lpmfoundations.SupportedPaymentMethod
import com.stripe.android.paymentsheet.model.PaymentMethodIcons
import com.stripe.android.paymentsheet.model.PaymentMethodIncentive
import com.stripe.android.uicore.elements.FormElement

internal class ServerUiDefinitionFactory(
    private val spec: ServerPaymentMethodSpec,
) : UiDefinitionFactory {
    override fun createSupportedPaymentMethod(metadata: PaymentMethodMetadata): SupportedPaymentMethod {
        return SupportedPaymentMethod(
            code = spec.code,
            displayName = spec.title,
            icons = icons(metadata),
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
            icons = icons(metadata),
            promoBadge = null,
            outlinedIcon = null,
        )
    }

    override fun createFormElements(
        metadata: PaymentMethodMetadata,
        arguments: UiDefinitionFactory.Arguments,
    ): List<FormElement> = emptyList()

    /**
     * Returns the spec's icons with a placeholder from the SDK's own payment method of the same type, if it has one,
     * shown while the server's icon loads or if it fails to.
     */
    private fun icons(metadata: PaymentMethodMetadata): PaymentMethodIcons {
        val nativeIcons = ServerPaymentMethodsResolver.nativeDefinition(spec.code)
            ?.uiDefinitionFactory(metadata)
            ?.createSupportedPaymentMethod(metadata)
            ?.icons
            ?: return spec.icons
        return spec.icons.withPlaceholderFrom(nativeIcons)
    }
}

/** Returns these icons with [other]'s placeholder if it has one, else with [other]'s icon as the placeholder. */
internal fun PaymentMethodIcons.withPlaceholderFrom(other: PaymentMethodIcons): PaymentMethodIcons {
    return if (other.placeholder != null) {
        copy(
            placeholder = other.placeholder,
            placeholderNight = other.placeholderNight,
            placeholderRequiresTinting = other.placeholderRequiresTinting,
        )
    } else {
        copy(
            placeholder = other.light,
            placeholderNight = other.dark,
            placeholderRequiresTinting = other.requiresTinting,
        )
    }
}
