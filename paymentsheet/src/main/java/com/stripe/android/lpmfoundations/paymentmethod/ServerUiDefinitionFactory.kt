package com.stripe.android.lpmfoundations.paymentmethod

import com.stripe.android.core.images.ScaledImage
import com.stripe.android.core.images.UrlImage
import com.stripe.android.core.strings.resolvableString
import com.stripe.android.lpmfoundations.FormHeaderInformation
import com.stripe.android.lpmfoundations.SupportedPaymentMethod
import com.stripe.android.model.PaymentMethodCode
import com.stripe.android.paymentsheet.model.MobileSession
import com.stripe.android.paymentsheet.model.PaymentMethodIcons
import com.stripe.android.paymentsheet.model.PaymentMethodIncentive
import com.stripe.android.uicore.elements.FormElement

internal class ServerUiDefinitionFactory(
    private val code: PaymentMethodCode,
    private val display: MobileSession.PaymentMethodDisplay
) : UiDefinitionFactory {
    private val iconRequiresTinting = when (display.icon.rendering) {
        MobileSession.IconRendering.TEMPLATE -> true
        MobileSession.IconRendering.ORIGINAL, MobileSession.IconRendering.UNPARSABLE -> false
    }

    override fun createSupportedPaymentMethod(metadata: PaymentMethodMetadata): SupportedPaymentMethod {
        return SupportedPaymentMethod(
            code = code,
            displayName = display.label.resolvableString,
            icons = icons(),
            iconRequiresTinting = iconRequiresTinting,
            subtitle = display.subtitle?.resolvableString
        )
    }

    override fun createFormHeaderInformation(
        metadata: PaymentMethodMetadata,
        customerHasSavedPaymentMethods: Boolean,
        incentive: PaymentMethodIncentive?
    ): FormHeaderInformation {
        return FormHeaderInformation(
            displayName = display.label.resolvableString,
            shouldShowIcon = true,
            icons = icons(),
            iconRequiresTinting = iconRequiresTinting,
            promoBadge = null,
            outlinedIcon = null
        )
    }

    override fun createFormElements(
        metadata: PaymentMethodMetadata,
        arguments: UiDefinitionFactory.Arguments
    ): List<FormElement> {
        return emptyList()
    }

    private fun icons(): PaymentMethodIcons {
        val lightIcons = display.icon.light.items()
        val light = ScaledImage(
            first = lightIcons.first(),
            additional = lightIcons.drop(1)
        )
        val dark = display.icon.dark?.items()?.let(ScaledImage::create)

        return PaymentMethodIcons(light, dark)
    }

    private fun List<MobileSession.IconFile>.items(): List<ScaledImage.Item> {
        return map {
            ScaledImage.Item(image = UrlImage(it.url), scale = it.scale)
        }
    }
}
