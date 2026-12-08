package com.stripe.android.crypto.onramp.example.network

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * Public configuration for the selected backend mode.
 */
@Serializable
data class BackendConfigurationResponse(
    @SerialName("publishable_key")
    val publishableKey: String,
    @SerialName("supported_modes")
    val supportedModes: List<String>,
    val livemode: Boolean,
    @SerialName("link_sso_enabled")
    val linkSsoEnabled: Boolean,
)

@Serializable
data class CreateAuthIntentRequest(
    val email: String,
    val livemode: Boolean,
)

@Serializable
data class CreateAuthIntentResponse(
    /**
     * The Link auth intent ID passed to the Onramp SDK.
     */
    @SerialName("auth_intent_id")
    val authIntentId: String,
    /**
     * The 15-minute bearer token used to complete this intent with the backend.
     */
    @SerialName("flow_token")
    val flowToken: String,
)

@Serializable
data class CompleteAuthIntentRequest(
    @SerialName("crypto_customer_id")
    val cryptoCustomerId: String,
)

@Serializable
data class CompleteAuthIntentResponse(
    /**
     * The 24-hour bearer token for protected requests to the backend.
     */
    @SerialName("session_token")
    val sessionToken: String,
)
