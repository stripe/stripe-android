package com.stripe.android.lpmfoundations.paymentmethod

import com.stripe.android.lpmfoundations.paymentmethod.definitions.LinkCardBrandDefinition
import com.stripe.android.model.PaymentMethod

internal class LocalPaymentMethodsResolver(
    private val metadata: PaymentMethodMetadata,
) : PaymentMethodsResolver {
    private val definitions: List<PaymentMethodDefinition> by lazy {
        val intent = metadata.stripeIntent
        val nativeDefinitions = intent.paymentMethodTypes.mapNotNull(PaymentMethodRegistry.definitionsByCode::get)
        (nativeDefinitions + LinkCardBrandDefinition).filter { definition ->
            (!intent.isLiveMode || definition.type.code !in intent.unactivatedPaymentMethods) &&
                definition.isSupported(metadata)
        }
    }

    override fun resolve(code: String): ResolvedPaymentMethod? =
        metadata.additionalPaymentMethodForCode(code)
            ?: definitions.firstOrNull { it.type.code == code }?.let(ResolvedPaymentMethod::Native)

    override val supportedTypes: List<String>
        get() {
            val additionalTypes = metadata.externalPaymentMethodSpecs.map { it.type } +
                metadata.displayableCustomPaymentMethods.map { it.id }
            val supported = definitions.map { it.type.code } + additionalTypes
            if (metadata.paymentMethodOrder.isEmpty()) return supported

            val remaining = (metadata.stripeIntent.paymentMethodTypes + additionalTypes).toMutableList()
            val ordered = metadata.paymentMethodOrder.filter { remaining.remove(it) } + remaining
            val orderByCode = ordered.mapIndexed { index, code -> code to index }.toMap()
            // Synthetic Link has no index when it is absent from the intent, so it sorts first.
            return supported.sortedBy { orderByCode[it] }
        }

    override val supportedSavedTypes: List<PaymentMethod.Type>
        get() = buildList {
            definitions.filter { it.supportedAsSavedPaymentMethod }.mapTo(this) { it.type }
            if (metadata.allowsLinkInSavedPaymentMethods) add(PaymentMethod.Type.Link)
        }
    override val unrenderableDescriptions: List<PaymentMethodsResolver.UnrenderableDescription>
        get() = emptyList()
}
