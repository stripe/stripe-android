package com.stripe.android.lpmfoundations.paymentmethod

import com.stripe.android.core.utils.FeatureFlags
import com.stripe.android.model.PaymentMethod
import com.stripe.android.model.PaymentMethodCode
import com.stripe.android.ui.core.elements.ExternalPaymentMethodSpec

/** Payment methods available for a particular PaymentSheet or CustomerSheet configuration. */
internal interface PaymentMethodsResolver {
    fun resolve(code: String): ResolvedPaymentMethod?

    /** Payment method codes in display order. */
    val supportedTypes: List<String>

    /** Display entries retain their identity even when they share an SDK selection code. */
    val supportedMethods: List<ResolvedPaymentMethod>
        get() = supportedTypes.mapNotNull(::resolve)

    val supportedSavedTypes: List<PaymentMethod.Type>

    val unrenderableDescriptions: List<UnrenderableDescription>

    /** Messages for the merchant's developer, such as why a payment method isn't offered. */
    val logMessages: List<String>

    data class UnrenderableDescription(
        val code: PaymentMethodCode,
        val reason: ServerPaymentMethodSpecFactory.Result.Invalid.Reason,
        val usedFallback: Boolean,
    )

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
    val code: PaymentMethodCode

    data class Native(val definition: PaymentMethodDefinition) : ResolvedPaymentMethod {
        override val code: PaymentMethodCode get() = definition.type.code
    }

    data class ServerDriven(val spec: ServerPaymentMethodSpec) : ResolvedPaymentMethod {
        override val code: PaymentMethodCode get() = spec.code
    }

    data class External(val spec: ExternalPaymentMethodSpec) : ResolvedPaymentMethod {
        override val code: PaymentMethodCode get() = spec.type
    }

    data class Custom(val configuration: DisplayableCustomPaymentMethod) : ResolvedPaymentMethod {
        override val code: PaymentMethodCode get() = configuration.id
    }
}
