package com.stripe.android.crypto.onramp.example.network

import com.github.kittinunf.fuel.core.Deserializable
import com.github.kittinunf.fuel.core.FuelError
import com.github.kittinunf.fuel.core.FuelManager
import com.github.kittinunf.fuel.core.Request
import com.github.kittinunf.fuel.core.Response
import com.github.kittinunf.fuel.core.awaitResult
import com.github.kittinunf.fuel.core.extensions.jsonBody
import com.github.kittinunf.fuel.core.interceptors.LogRequestAsCurlInterceptor
import com.github.kittinunf.fuel.core.interceptors.LogRequestInterceptor
import com.github.kittinunf.fuel.core.interceptors.LogResponseInterceptor
import com.github.kittinunf.fuel.core.requests.suspendable
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.DeserializationStrategy
import kotlinx.serialization.json.Json
import com.github.kittinunf.result.Result as ApiResult

/**
 * Client for the Crypto Onramp example backend:
 * https://github.com/stripe-samples/crypto-embedded-components-onramp/tree/main/crypto-onramp/backend
 */
class TestBackendRepository {

    private val baseUrl = "https://crypto-onramp-backend.vercelapp.stripe.dev"

    private val manager = FuelManager()
        .addRequestInterceptor(LogRequestInterceptor)
        .addResponseInterceptor(LogResponseInterceptor)
        .addRequestInterceptor(LogRequestAsCurlInterceptor)

    private val json = Json {
        ignoreUnknownKeys = true
    }

    suspend fun fetchConfiguration(): ApiResult<BackendConfigurationResponse, FuelError> {
        return withContext(Dispatchers.IO) {
            manager.get("$baseUrl/config?livemode=$LIVEMODE")
                .timeout(SESSION_CREATION_TIMEOUT)
                .timeoutRead(SESSION_CREATION_TIMEOUT)
                .suspendable()
                .awaitModel(BackendConfigurationResponse.serializer(), json)
        }
    }

    suspend fun createAuthIntent(
        email: String
    ): ApiResult<CreateAuthIntentResponse, FuelError> {
        return withContext(Dispatchers.IO) {
            val request = CreateAuthIntentRequest(email = email, livemode = LIVEMODE)
            val requestBody = json.encodeToString(CreateAuthIntentRequest.serializer(), request)

            manager.post("$baseUrl/link/auth_intent")
                .timeout(SESSION_CREATION_TIMEOUT)
                .timeoutRead(SESSION_CREATION_TIMEOUT)
                .jsonBody(requestBody)
                .suspendable()
                .awaitModel(CreateAuthIntentResponse.serializer(), json)
        }
    }

    suspend fun completeAuthIntent(
        flowToken: String,
        cryptoCustomerId: String
    ): ApiResult<CompleteAuthIntentResponse, FuelError> {
        return withContext(Dispatchers.IO) {
            val request = CompleteAuthIntentRequest(cryptoCustomerId = cryptoCustomerId)
            val requestBody = json.encodeToString(CompleteAuthIntentRequest.serializer(), request)

            manager.post("$baseUrl/link/auth_intent/complete")
                .timeout(SESSION_CREATION_TIMEOUT)
                .timeoutRead(SESSION_CREATION_TIMEOUT)
                .header("Authorization", "Bearer $flowToken")
                .jsonBody(requestBody)
                .suspendable()
                .awaitModel(CompleteAuthIntentResponse.serializer(), json)
        }
    }

    suspend fun createLinkAuthToken(
        sessionToken: String
    ): ApiResult<CreateLinkAuthTokenResponse, FuelError> {
        return withContext(Dispatchers.IO) {
            manager.post("$baseUrl/link/auth_token")
                .timeout(SESSION_CREATION_TIMEOUT)
                .timeoutRead(SESSION_CREATION_TIMEOUT)
                .header("Authorization", "Bearer $sessionToken")
                .jsonBody("{}")
                .suspendable()
                .awaitModel(CreateLinkAuthTokenResponse.serializer(), json)
        }
    }

    suspend fun fetchCustomerWallets(
        cryptoCustomerId: String,
        sessionToken: String
    ): ApiResult<CustomerWalletsResponse, FuelError> {
        return withContext(Dispatchers.IO) {
            manager.get("$baseUrl/customers/$cryptoCustomerId/wallets?limit=$CUSTOMER_WALLETS_LIMIT")
                .timeout(SESSION_CREATION_TIMEOUT)
                .timeoutRead(SESSION_CREATION_TIMEOUT)
                .header("Authorization", "Bearer $sessionToken")
                .suspendable()
                .awaitModel(CustomerWalletsResponse.serializer(), json)
        }
    }

    suspend fun createOnrampSession(
        cryptoCustomerId: String,
        paymentToken: String,
        walletAddress: String,
        sessionToken: String,
        destinationNetwork: String = "ethereum",
        sourceAmount: Double = 10.0,
        sourceCurrency: String = "usd",
        destinationCurrency: String = "eth",
        settlementSpeed: SettlementSpeed,
    ): ApiResult<OnrampSessionResponse, FuelError> {
        return withContext(Dispatchers.IO) {
            val request = CreateOnrampSessionRequest(
                cryptoCustomerId = cryptoCustomerId,
                paymentToken = paymentToken,
                sourceAmount = sourceAmount,
                sourceCurrency = sourceCurrency,
                destinationCurrency = destinationCurrency,
                destinationNetwork = destinationNetwork,
                walletAddress = walletAddress,
                settlementSpeed = settlementSpeed
            )

            val requestBody = json.encodeToString(CreateOnrampSessionRequest.serializer(), request)

            manager.post("$baseUrl/onramp/sessions")
                .timeout(SESSION_CREATION_TIMEOUT)
                .timeoutRead(SESSION_CREATION_TIMEOUT)
                .header("Authorization", "Bearer $sessionToken")
                .jsonBody(requestBody)
                .suspendable()
                .awaitModel(OnrampSessionResponse.serializer(), json)
        }
    }

    suspend fun checkout(
        onrampSessionId: String,
        sessionToken: String
    ): ApiResult<OnrampSessionResponse, FuelError> {
        return withContext(Dispatchers.IO) {
            manager.post("$baseUrl/onramp/sessions/$onrampSessionId/checkout")
                .timeout(SESSION_CREATION_TIMEOUT)
                .timeoutRead(SESSION_CREATION_TIMEOUT)
                .header("Authorization", "Bearer $sessionToken")
                .jsonBody("{}")
                .suspendable()
                .awaitModel(OnrampSessionResponse.serializer(), json)
        }
    }
}

/**
 * Awaits the [ApiResult] and deserializes it into the desired type [T].
 */
suspend fun <T : Any> Request.awaitModel(
    serializer: DeserializationStrategy<T>,
    json: Json = Json,
): ApiResult<T, FuelError> {
    val deserializer = object : Deserializable<T> {
        override fun deserialize(response: Response): T {
            val body = response.body().asString("application/json")
            return json.decodeFromString(serializer, body)
        }
    }
    return awaitResult(deserializer)
}

private const val SESSION_CREATION_TIMEOUT = 60000 // 60 seconds
private const val CUSTOMER_WALLETS_LIMIT = 50

// This example app only uses test mode.
private const val LIVEMODE = false
