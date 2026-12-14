package com.stripe.android.crypto.onramp.example.network

import com.github.kittinunf.fuel.core.FuelError
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/**
 * An error in the backend's `{"error": {"code", "message"}}` envelope.
 */
@Serializable
data class BackendError(
    val code: String,
    val message: String,
) {
    /**
     * Whether the backend session can no longer be used, so the user needs to authorize with Link again.
     */
    val requiresLinkAuthorization: Boolean
        get() = code in LINK_AUTHORIZATION_ERROR_CODES
}

@Serializable
private data class BackendErrorResponse(
    val error: BackendError,
)

/**
 * The backend error in this failure's response body, if it has one.
 */
val FuelError.backendError: BackendError?
    get() = runCatching {
        errorJson.decodeFromString(BackendErrorResponse.serializer(), response.data.decodeToString()).error
    }.getOrNull()

/**
 * The backend's error message if it sent one, otherwise the request failure's message.
 */
val FuelError.displayMessage: String
    get() = backendError?.message ?: message ?: "Unknown error"

private val errorJson = Json { ignoreUnknownKeys = true }

private val LINK_AUTHORIZATION_ERROR_CODES = setOf(
    "invalid_session_token",
    "link_authorization_required",
    "link_reauthorization_required",
    "link_sso_unavailable",
)
