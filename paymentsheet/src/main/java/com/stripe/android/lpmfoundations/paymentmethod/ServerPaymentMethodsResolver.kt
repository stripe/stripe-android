package com.stripe.android.lpmfoundations.paymentmethod

import com.stripe.android.lpmfoundations.paymentmethod.PaymentMethodsResolver.UnrenderableDescription
import com.stripe.android.lpmfoundations.paymentmethod.ServerPaymentMethodSpecFactory.Result
import com.stripe.android.lpmfoundations.paymentmethod.definitions.InstantDebitsDefinition
import com.stripe.android.lpmfoundations.paymentmethod.definitions.LinkCardBrandDefinition
import com.stripe.android.model.PaymentMethod
import com.stripe.android.paymentsheet.model.MobileSession

internal class ServerPaymentMethodsResolver(
    private val metadata: PaymentMethodMetadata,
    availability: MobileSession.PaymentMethodAvailability,
) : PaymentMethodsResolver {

    private val paymentMethodSpecResults by lazy {
        val specFactory = ServerPaymentMethodSpecFactory()
        availability.paymentMethods.map { entry ->
            entry to specFactory.create(entry)
        }
    }

    override val supportedMethods: List<ResolvedPaymentMethod>
        get() = supportedMethodsHelper()

    override val unrenderableDescriptions: List<UnrenderableDescription>
        get() = unrenderableDescriptionsHelper()

    override val logMessages: List<String> = metadata.mobileSession?.logMessages.orEmpty()

    override val supportedTypes = supportedMethods.map { it.code }

    override val supportedSavedTypes = buildList {
        for (method in supportedMethods) {
            if (method is ResolvedPaymentMethod.Native && method.definition.supportedAsSavedPaymentMethod) {
                add(method.definition.type)
            }
        }
        if (metadata.allowsLinkInSavedPaymentMethods) add(PaymentMethod.Type.Link)
    }

    override fun resolve(code: String): ResolvedPaymentMethod? = supportedMethods.firstOrNull { it.code == code }

    private fun supportedMethodsHelper(): List<ResolvedPaymentMethod> {
        return paymentMethodSpecResults.mapNotNull { (entry, result) ->
            when (result) {
                is Result.Valid -> {
                    return@mapNotNull ResolvedPaymentMethod.ServerDriven(result.spec)
                }
                is Result.Invalid -> Unit
            }

            fallbackPaymentMethod(entry)
        }
    }

    private fun unrenderableDescriptionsHelper(): List<UnrenderableDescription> {
        return paymentMethodSpecResults.mapNotNull { (entry, result) ->
            when (result) {
                is Result.Valid -> null
                is Result.Invalid -> {
                    unrenderableDescription(entry, result.reason)
                }
            }
        }
    }

    private fun unrenderableDescription(
        entry: MobileSession.PaymentMethodEntry,
        reason: Result.Invalid.Reason
    ): UnrenderableDescription? {
        val usedFallback = fallbackPaymentMethod(entry) != null
        return when (reason) {
            Result.Invalid.Reason.NoLightIcon,
            Result.Invalid.Reason.NoDarkIcon,
            Result.Invalid.Reason.InvalidIconUrl,
            Result.Invalid.Reason.InvalidIconScale,
            Result.Invalid.Reason.UnparsableIconRendering,
            Result.Invalid.Reason.EmptyType -> {
                UnrenderableDescription(
                    code = entry.type,
                    reason = reason,
                    usedFallback = usedFallback,
                )
            }
            Result.Invalid.Reason.NoDisplayObject -> {
                if (usedFallback) {
                    null
                } else {
                    UnrenderableDescription(
                        code = entry.type,
                        reason = reason,
                        usedFallback = false,
                    )
                }
            }
        }
    }

    private fun fallbackPaymentMethod(entry: MobileSession.PaymentMethodEntry): ResolvedPaymentMethod? {
        return metadata.additionalPaymentMethodForCode(entry.type)
            ?: nativeDefinition(entry.type)?.let(ResolvedPaymentMethod::Native)
    }

    companion object {
        /** Returns the SDK's own payment method for a server `payment_method_availability` type, if it has one. */
        fun nativeDefinition(type: String): PaymentMethodDefinition? {
            return when (type) {
                "instant_debits" -> {
                    InstantDebitsDefinition
                }
                "link_card_brand" -> {
                    LinkCardBrandDefinition
                }
                else -> {
                    PaymentMethodRegistry.definitionsByCode[type]
                }
            }
        }
    }
}
