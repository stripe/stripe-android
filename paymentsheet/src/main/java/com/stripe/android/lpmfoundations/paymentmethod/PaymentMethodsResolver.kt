package com.stripe.android.lpmfoundations.paymentmethod

import com.stripe.android.model.PaymentMethod
import com.stripe.android.ui.core.elements.ExternalPaymentMethodSpec

/** Payment methods available for a particular PaymentSheet or CustomerSheet configuration. */
internal interface PaymentMethodsResolver {
    fun resolve(code: String): ResolvedPaymentMethod?

    /** Native, external, and custom payment method codes in display order. */
    val supportedTypes: List<String>

    val supportedSavedTypes: List<PaymentMethod.Type>

    companion object {
        fun create(metadata: PaymentMethodMetadata): PaymentMethodsResolver = LocalPaymentMethodsResolver(metadata)
    }
}

internal sealed interface ResolvedPaymentMethod {
    data class Native(val definition: PaymentMethodDefinition) : ResolvedPaymentMethod
    data class External(val spec: ExternalPaymentMethodSpec) : ResolvedPaymentMethod
    data class Custom(val configuration: DisplayableCustomPaymentMethod) : ResolvedPaymentMethod
}
