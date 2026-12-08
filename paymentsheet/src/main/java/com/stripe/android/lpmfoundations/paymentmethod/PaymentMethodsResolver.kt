package com.stripe.android.lpmfoundations.paymentmethod

import com.stripe.android.core.utils.FeatureFlags
import com.stripe.android.model.PaymentMethod
import com.stripe.android.ui.core.elements.ExternalPaymentMethodSpec

/** Payment methods available for a particular PaymentSheet or CustomerSheet configuration. */
internal interface PaymentMethodsResolver {
    fun resolve(code: String): ResolvedPaymentMethod?

    /** Native, external, and custom payment method codes in display order. */
    val supportedTypes: List<String>

    /** Display entries retain their identity even when they share an SDK selection code. */
    val supportedMethods: List<ResolvedPaymentMethod>
        get() = supportedTypes.mapNotNull(::resolve)

    val supportedSavedTypes: List<PaymentMethod.Type>

    companion object {
        fun create(metadata: PaymentMethodMetadata): PaymentMethodsResolver {
            val availability = metadata.mobileSession?.paymentMethodAvailability
            return if (availability != null && FeatureFlags.serverPaymentMethodAvailabilityEnabled.isEnabled) {
                ServerPaymentMethodsResolver(metadata, availability)
            } else {
                LocalPaymentMethodsResolver(metadata)
            }
        }
    }
}

internal sealed interface ResolvedPaymentMethod {
    val code: String
        get() = when (this) {
            is Native -> definition.type.code
            is External -> spec.type
            is Custom -> configuration.id
        }

    data class Native(val definition: PaymentMethodDefinition) : ResolvedPaymentMethod
    data class External(val spec: ExternalPaymentMethodSpec) : ResolvedPaymentMethod
    data class Custom(val configuration: DisplayableCustomPaymentMethod) : ResolvedPaymentMethod
}
