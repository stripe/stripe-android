package com.stripe.android.lpmfoundations.paymentmethod

import com.stripe.android.core.images.ScaledImage
import com.stripe.android.core.images.UrlImage
import com.stripe.android.core.strings.resolvableString
import com.stripe.android.lpmfoundations.paymentmethod.ServerPaymentMethodSpecFactory.Result.Invalid.Reason
import com.stripe.android.paymentsheet.model.MobileSession
import com.stripe.android.paymentsheet.model.PaymentMethodIcons
import java.net.URI

internal class ServerPaymentMethodSpecFactory {

    fun create(entry: MobileSession.PaymentMethodEntry): Result {
        val display = entry.display ?: return Result.Invalid(Reason.NoDisplayObject)
        val invalidReason = invalidReason(entry.type, display.icon)
        val lightImage = display.icon.light.toImage()
        if (invalidReason != null || lightImage == null) {
            return Result.Invalid(invalidReason ?: Reason.NoLightIcon)
        }
        val requiresTinting = when (display.icon.rendering) {
            MobileSession.IconRendering.TEMPLATE -> {
                true
            }
            MobileSession.IconRendering.ORIGINAL,
            MobileSession.IconRendering.UNPARSABLE -> {
                false
            }
        }
        return Result.Valid(
            ServerPaymentMethodSpec(
                code = entry.type,
                icons = PaymentMethodIcons(
                    light = lightImage,
                    dark = display.icon.dark?.toImage(),
                    requiresTinting = requiresTinting,
                ),
                title = display.label.resolvableString,
                subtitle = display.subtitle?.resolvableString,
            )
        )
    }

    /** Returns the first part of the description this SDK can't render, or null if it can render all of it. */
    private fun invalidReason(type: String, icon: MobileSession.PaymentMethodIcon): Reason? {
        return when (icon.rendering) {
            MobileSession.IconRendering.UNPARSABLE -> {
                Reason.UnparsableIconRendering
            }
            MobileSession.IconRendering.ORIGINAL,
            MobileSession.IconRendering.TEMPLATE -> {
                if (type.isEmpty()) {
                    Reason.EmptyType
                } else {
                    icon.light.invalidReason(Reason.NoLightIcon) ?: icon.dark?.invalidReason(Reason.NoDarkIcon)
                }
            }
        }
    }

    private fun List<MobileSession.IconFile>.invalidReason(emptyReason: Reason): Reason? {
        if (isEmpty()) return emptyReason
        return firstNotNullOfOrNull { file ->
            when {
                !file.url.isHttpsUrl() -> {
                    Reason.InvalidIconUrl
                }
                file.scale <= 0 -> {
                    Reason.InvalidIconScale
                }
                else -> {
                    null
                }
            }
        }
    }

    private fun String.isHttpsUrl(): Boolean {
        val uri = runCatching { URI(this) }.getOrNull() ?: return false
        return uri.scheme.equals("https", ignoreCase = true) && !uri.host.isNullOrEmpty()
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
            /** [unsupportedValue] is the value reported for a description this SDK can't render. */
            enum class Reason(val unsupportedValue: String?) {
                NoLightIcon("icon:no_files"),
                NoDarkIcon("icon:no_files"),
                InvalidIconUrl("icon:invalid_url"),
                InvalidIconScale("icon:invalid_scale"),
                UnparsableIconRendering("icon_rendering:unparsable"),
                EmptyType("type:empty"),

                /** The entry isn't described, so it's rendered natively. */
                NoDisplayObject(null),
            }
        }
    }
}
