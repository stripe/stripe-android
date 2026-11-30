package com.stripe.android.paymentsheet.example.playground.settings

import com.stripe.android.core.ApiVersion
import com.stripe.android.paymentsheet.example.playground.model.CheckoutRequest
import kotlinx.serialization.builtins.SetSerializer
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.json.Json

internal object ApiBetasSettingsDefinition :
    PlaygroundSettingDefinition<Set<String>>,
    PlaygroundSettingDefinition.Saveable<Set<String>> {
    override val key: String = "apiBetas"
    override val defaultValue: Set<String> = emptySet()
    override val saveToSharedPreferences: Boolean = false

    override fun convertToString(value: Set<String>): String {
        return Json.encodeToString(SetSerializer(String.serializer()), value)
    }

    override fun convertToValue(value: String): Set<String> {
        return Json.decodeFromString(SetSerializer(String.serializer()), value)
    }

    override fun configure(value: Set<String>, checkoutRequestBuilder: CheckoutRequest.Builder) {
        if (value.isNotEmpty()) {
            checkoutRequestBuilder.stripeVersion(ApiVersion.withBetas(version = "2020-08-27", betas = value))
        }
    }
}
