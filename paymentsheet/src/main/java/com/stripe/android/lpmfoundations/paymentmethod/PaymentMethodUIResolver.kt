package com.stripe.android.lpmfoundations.paymentmethod

import com.stripe.android.lpmfoundations.FormHeaderInformation
import com.stripe.android.lpmfoundations.SupportedPaymentMethod
import com.stripe.android.lpmfoundations.paymentmethod.definitions.CustomPaymentMethodUiDefinitionFactory
import com.stripe.android.lpmfoundations.paymentmethod.definitions.ExternalPaymentMethodUiDefinitionFactory
import com.stripe.android.model.PaymentMethodCode
import com.stripe.android.paymentsheet.FormHelper
import com.stripe.android.uicore.elements.FormElement

internal class PaymentMethodUIResolver(
    private val metadata: PaymentMethodMetadata,
    private val resolver: PaymentMethodsResolver = PaymentMethodsResolver.create(metadata),
) {
    fun sortedSupportedPaymentMethods(): List<SupportedPaymentMethod> =
        resolver.supportedMethods.map { it.uiDefinitionFactory(metadata).createSupportedPaymentMethod(metadata) }

    fun supportedPaymentMethodForCode(code: String): SupportedPaymentMethod? =
        resolver.resolve(code)?.uiDefinitionFactory(metadata)?.createSupportedPaymentMethod(metadata)

    fun formHeaderInformationForCode(
        code: String,
        customerHasSavedPaymentMethods: Boolean,
    ): FormHeaderInformation? {
        val method = resolver.resolve(code) ?: return null
        return method.uiDefinitionFactory(metadata).createFormHeaderInformation(
            metadata = metadata,
            customerHasSavedPaymentMethods = customerHasSavedPaymentMethods,
            incentive = if (method is ResolvedPaymentMethod.Native) metadata.paymentMethodIncentive else null,
        )
    }

    fun formTypeForCode(
        code: PaymentMethodCode,
        formElementsProvider: () -> List<FormElement>,
    ): FormHelper.FormType {
        val method = resolver.resolve(code) ?: metadata.additionalPaymentMethodForCode(code)
        // A known native method can require interaction even when it is unavailable on this intent.
        val factory = method?.uiDefinitionFactory(metadata)
            ?: PaymentMethodRegistry.definitionsByCode[code]?.uiDefinitionFactory(metadata)
        return factory?.formType(formElementsProvider) ?: FormHelper.FormType.Empty
    }

    fun formElementsForCode(
        code: String,
        uiDefinitionFactoryArgumentsFactory: UiDefinitionFactory.Arguments.Factory,
    ): List<FormElement>? {
        val method = resolver.resolve(code) ?: return null
        return method.uiDefinitionFactory(metadata).createFormElements(
            metadata = metadata,
            arguments = uiDefinitionFactoryArgumentsFactory.create(
                metadata = metadata,
                requiresMandate = method is ResolvedPaymentMethod.Native && method.definition.requiresMandate(metadata),
            ),
        )
    }
}

private fun ResolvedPaymentMethod.uiDefinitionFactory(
    metadata: PaymentMethodMetadata,
): UiDefinitionFactory = when (this) {
    is ResolvedPaymentMethod.Native -> definition.uiDefinitionFactory(metadata)
    is ResolvedPaymentMethod.ServerDriven -> ServerUiDefinitionFactory(code, display)
    is ResolvedPaymentMethod.External -> ExternalPaymentMethodUiDefinitionFactory(spec)
    is ResolvedPaymentMethod.Custom -> CustomPaymentMethodUiDefinitionFactory(configuration)
}
