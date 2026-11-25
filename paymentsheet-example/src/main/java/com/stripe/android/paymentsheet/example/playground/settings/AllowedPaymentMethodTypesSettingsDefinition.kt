package com.stripe.android.paymentsheet.example.playground.settings

import com.stripe.android.paymentsheet.example.playground.model.CheckoutRequest

internal object AllowedPaymentMethodTypesSettingsDefinition : BooleanSettingsDefinition(
    key = "useAllowedPaymentMethodTypes",
    displayName = "Use Allowed Payment Method Types",
    defaultValue = false,
) {
    override fun applicable(
        configurationData: PlaygroundConfigurationData,
        settings: Map<PlaygroundSettingDefinition<*>, Any?>,
    ): Boolean {
        return configurationData.integrationType.isPaymentFlow() &&
            settings[InitializationTypeSettingsDefinition] != InitializationType.Normal &&
            settings[AutomaticPaymentMethodsSettingsDefinition] == false
    }

    override fun configure(value: Boolean, checkoutRequestBuilder: CheckoutRequest.Builder) {
        checkoutRequestBuilder.useAllowedPaymentMethodTypes(value)
    }
}
