package com.stripe.android.paymentsheet.example.playground.settings

import com.stripe.android.paymentsheet.example.playground.model.CheckoutRequest

internal object ExcludedPaymentMethodTypesSettingsDefinition :
    PlaygroundSettingDefinition<String>,
    PlaygroundSettingDefinition.Saveable<String>,
    PlaygroundSettingDefinition.Displayable<String> {
    override val key: String = "excludedPaymentMethodTypes"
    override val displayName: String = "Excluded Payment Method Types (comma separated)"
    override val defaultValue: String = ""

    override fun convertToString(value: String): String = value
    override fun convertToValue(value: String): String = value

    override fun configure(value: String, checkoutRequestBuilder: CheckoutRequest.Builder) {
        val excludedPaymentMethodTypes = value.split(",").map { it.trim() }.filter { it.isNotEmpty() }
        if (excludedPaymentMethodTypes.isNotEmpty()) {
            checkoutRequestBuilder.excludedPaymentMethodTypes(excludedPaymentMethodTypes)
        }
    }

    override fun createOptions(
        configurationData: PlaygroundConfigurationData
    ) = emptyList<PlaygroundSettingDefinition.Displayable.Option<String>>()

    override fun applicable(
        configurationData: PlaygroundConfigurationData,
        settings: Map<PlaygroundSettingDefinition<*>, Any?>,
    ): Boolean {
        return configurationData.integrationType.isPaymentFlow() &&
            settings[InitializationTypeSettingsDefinition] != InitializationType.Normal &&
            settings[AutomaticPaymentMethodsSettingsDefinition] == true
    }
}
