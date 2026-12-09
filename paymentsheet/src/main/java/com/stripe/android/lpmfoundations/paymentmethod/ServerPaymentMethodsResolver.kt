package com.stripe.android.lpmfoundations.paymentmethod

import com.stripe.android.lpmfoundations.paymentmethod.definitions.InstantDebitsDefinition
import com.stripe.android.lpmfoundations.paymentmethod.definitions.LinkCardBrandDefinition
import com.stripe.android.model.PaymentMethod
import com.stripe.android.paymentsheet.model.MobileSession

internal class ServerPaymentMethodsResolver(
    metadata: PaymentMethodMetadata,
    availability: MobileSession.PaymentMethodAvailability,
) : PaymentMethodsResolver {
    override val supportedMethods = availability.paymentMethods.mapNotNull { entry ->
        val identifier = entry.type
        if (entry.display != null) {
            return@mapNotNull ResolvedPaymentMethod.ServerDriven(identifier, entry.display)
        }
        val resolvedPaymentMethod = metadata.additionalPaymentMethodForCode(identifier)
        if (resolvedPaymentMethod != null) return@mapNotNull resolvedPaymentMethod

        when (identifier) {
            "instant_debits" -> InstantDebitsDefinition
            "link_card_brand" -> LinkCardBrandDefinition
            else -> PaymentMethodRegistry.definitionsByCode[identifier]
        }?.let(ResolvedPaymentMethod::Native)
    }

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
}
