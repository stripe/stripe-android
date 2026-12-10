package com.stripe.android.lpmfoundations.paymentmethod

import com.stripe.android.core.images.ScaledImage
import com.stripe.android.core.images.UrlImage
import com.stripe.android.core.strings.resolvableString
import com.stripe.android.paymentsheet.model.MobileSession

internal class ServerPaymentMethodSpecFactory {

    fun create(entry: MobileSession.PaymentMethodEntry): Result {
        val display = entry.display ?: return Result.Invalid(Result.Invalid.Reason.NoDisplayObject)
        val lightImage = display.icon.light.toImage()
            ?: return Result.Invalid(Result.Invalid.Reason.NoLightIcon)
        return Result.Valid(
            ServerPaymentMethodSpec(
                code = entry.type,
                lightImage = lightImage,
                darkImage = display.icon.dark?.toImage(),
                title = display.label.resolvableString,
                subtitle = display.subtitle?.resolvableString,
                iconRequiresTinting = when (display.icon.rendering) {
                    MobileSession.IconRendering.TEMPLATE -> true
                    MobileSession.IconRendering.ORIGINAL, MobileSession.IconRendering.UNPARSABLE -> false
                },
            )
        )
    }

    private fun List<MobileSession.IconFile>.toImage(): ScaledImage? {
        return ScaledImage.create(
            images = map {
                ScaledImage.Item(
                    image = UrlImage(it.url),
                    scale = it.scale
                )
            }
        )
    }

    sealed interface Result {
        data class Valid(val spec: ServerPaymentMethodSpec) : Result
        data class Invalid(val reason: Reason) : Result {
            enum class Reason {
                NoLightIcon,
                NoDisplayObject,
            }
        }
    }
}
