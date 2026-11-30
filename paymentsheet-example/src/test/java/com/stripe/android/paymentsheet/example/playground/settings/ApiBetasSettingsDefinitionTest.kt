package com.stripe.android.paymentsheet.example.playground.settings

import com.google.common.truth.Truth.assertThat
import com.stripe.android.paymentsheet.example.playground.model.CheckoutRequest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Test

internal class ApiBetasSettingsDefinitionTest {
    @Test
    fun `configured betas reach the serialized backend request`() {
        val settings = PlaygroundSettings.createFromDefaults()
        settings[ApiBetasSettingsDefinition] = setOf("vipps_preview=v1")

        val request = settings.snapshot().checkoutRequest()
        val json = Json.encodeToJsonElement(CheckoutRequest.serializer(), request).jsonObject

        assertThat(json.getValue("stripe_version").jsonPrimitive.content)
            .isEqualTo("2020-08-27;vipps_preview=v1")
    }

    @Test
    fun `default requests preserve the backend API version`() {
        val request = PlaygroundSettings.createFromDefaults().snapshot().checkoutRequest()
        val json = Json.encodeToJsonElement(CheckoutRequest.serializer(), request).jsonObject

        assertThat(json["stripe_version"]).isEqualTo(JsonNull)
    }
}
