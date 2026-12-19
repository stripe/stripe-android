package com.stripe.android.financialconnections.example.simulation

import android.util.Log
import com.stripe.android.core.networking.ConnectionFactory
import com.stripe.android.core.networking.StripeRequest
import com.stripe.android.financialconnections.example.simulation.InstantMicrodepositsSimulatedContent.FailureType
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLDecoder
import javax.net.ssl.HttpsURLConnection

/**
 * Debug-only tool to manually test the instant (RTP) microdeposit verification flow without backend support.
 *
 * When enabled, it intercepts the Financial Connections SDK's requests to the Stripe API:
 * - `synchronize` reaches the real API; its manifest is kept to build the simulated responses.
 * - `attach_payment_account` reaches the real API, but its response is rewritten to route to the instant
 *   microdeposit panes, with their server-driven content.
 * - `microdeposit_status` and `verify_microdeposit` are answered locally.
 * - `detach_payment_account` reaches the real API (routing back to manual entry), falling back to a simulated
 *   response if it fails.
 *
 * Every other request reaches the real API untouched. This only exercises the client: the bank account isn't
 * verified on Stripe's side.
 *
 * Mirroring the backend's testmode values:
 * - Amounts 32 and 45 verify the account. Any other amounts are an incorrect attempt, and the third incorrect
 *   attempt exhausts the verification attempts.
 * - Account number 000888888881 (or the "Delivery fails" option) simulates a delivery failure, reported by the
 *   second status poll.
 */
internal object InstantMicrodepositsSimulator {

    private const val TAG = "InstantMDSimulator"

    private const val CORRECT_FIRST_AMOUNT = "32"
    private const val CORRECT_SECOND_AMOUNT = "45"
    private const val DELIVERY_FAILURE_ACCOUNT_NUMBER = "000888888881"
    private const val MAX_VERIFICATION_ATTEMPTS = 3
    private const val DELIVERY_FAILURE_POLL = 2
    private const val LAST4_LENGTH = 4

    private const val SENDING_MICRODEPOSIT_PANE = "manual_entry_sending_microdeposit_pane"
    private const val FAILED_PANE = "manual_entry_failed_pane"
    private const val SUCCESS_PANE = "manual_entry_success_pane"
    private const val MANUAL_ENTRY_PANE = "manual_entry"

    @Volatile
    private var latestManifest: JSONObject? = null

    @Volatile
    private var session = SimulatedSession()

    @Volatile
    private var forceDeliveryFailure: Boolean = false

    /**
     * @param forceDeliveryFailure whether the microdeposits can't be delivered, regardless of the account number.
     */
    fun configure(enabled: Boolean, forceDeliveryFailure: Boolean) {
        this.forceDeliveryFailure = forceDeliveryFailure
        ConnectionFactory.Default.connectionOpener = if (enabled) {
            Opener
        } else {
            ConnectionFactory.ConnectionOpener.Default
        }
    }

    private object Opener : ConnectionFactory.ConnectionOpener {
        override fun open(
            request: StripeRequest,
            callback: HttpURLConnection.(request: StripeRequest) -> Unit,
        ): HttpsURLConnection {
            val path = URL(request.url).path
            val connection: HttpsURLConnection = when {
                path.endsWith("/financial_connections/sessions/synchronize") -> passThrough(request, callback) {
                    it.also(::captureManifest)
                }
                path.endsWith("/link_account_sessions/attach_payment_account") -> {
                    val requestBody = request.bodyAsString()
                    passThrough(request, callback) { response -> onAttachPaymentAccount(requestBody, response) }
                }
                path.endsWith("/link_account_sessions/microdeposit_status") -> local(request, callback) {
                    onMicrodepositStatus()
                }
                path.endsWith("/link_account_sessions/verify_microdeposit") -> local(request, callback) { body ->
                    onVerifyMicrodeposit(body)
                }
                path.endsWith("/link_account_sessions/detach_payment_account") -> passThrough(request, callback) {
                    onDetachPaymentAccount(it)
                }
                else -> ConnectionFactory.ConnectionOpener.Default.open(request, callback)
            }
            return connection
        }
    }

    private fun passThrough(
        request: StripeRequest,
        callback: HttpURLConnection.(request: StripeRequest) -> Unit,
        transform: (SimulatedResponse) -> SimulatedResponse,
    ): HttpsURLConnection {
        val realConnection = ConnectionFactory.ConnectionOpener.Default.open(request, callback)
        return RewritingConnection(realConnection) { response ->
            runCatching { transform(response) }
                .onFailure { Log.e(TAG, "Failed to simulate response for ${request.url}", it) }
                .getOrDefault(response)
        }
    }

    private fun local(
        request: StripeRequest,
        callback: HttpURLConnection.(request: StripeRequest) -> Unit,
        respond: (requestBody: String) -> SimulatedResponse,
    ): HttpsURLConnection {
        return object : LocalResponseConnection(URL(request.url)) {
            override fun computeResponse(requestBody: String): SimulatedResponse = respond(requestBody)
        }.apply { callback(request) }
    }

    private fun captureManifest(response: SimulatedResponse) {
        if (response.isSuccessful) {
            JSONObject(response.body).optJSONObject("manifest")?.let { latestManifest = it }
        }
    }

    private fun onAttachPaymentAccount(requestBody: String, response: SimulatedResponse): SimulatedResponse {
        if (!response.isSuccessful) return response
        val params = requestBody.formParams()
        // Only bank accounts entered manually use microdeposits.
        val accountNumber = params["bank_account[account_number]"] ?: return response
        session = SimulatedSession(
            deliveryFails = forceDeliveryFailure || accountNumber == DELIVERY_FAILURE_ACCOUNT_NUMBER,
        )
        Log.d(TAG, "Simulating instant microdeposits (delivery fails: ${session.deliveryFails})")
        val body = JSONObject(response.body)
            .put("next_pane", SENDING_MICRODEPOSIT_PANE)
            .put("microdeposit_verification_method", "amounts")
            .put(
                "display",
                InstantMicrodepositsSimulatedContent.attachDisplay(last4 = accountNumber.takeLast(LAST4_LENGTH)),
            )
        return response.copy(body = body.toString())
    }

    private fun onMicrodepositStatus(): SimulatedResponse {
        val polls = ++session.statusPolls
        return if (session.deliveryFails && polls >= DELIVERY_FAILURE_POLL) {
            clientUpdate(
                nextPane = FAILED_PANE,
                text = InstantMicrodepositsSimulatedContent.failedPaneText(FailureType.SendingFailure),
            )
        } else {
            clientUpdate(nextPane = SENDING_MICRODEPOSIT_PANE, text = JSONObject())
        }
    }

    private fun onVerifyMicrodeposit(requestBody: String): SimulatedResponse {
        val params = requestBody.formParams()
        val amounts = listOf(params["amounts[amounts][0]"], params["amounts[amounts][1]"])
        if (session.attempts >= MAX_VERIFICATION_ATTEMPTS) {
            return exhaustedAttempts()
        }
        session.attempts++
        return when {
            amounts == listOf(CORRECT_FIRST_AMOUNT, CORRECT_SECOND_AMOUNT) -> clientUpdate(
                nextPane = SUCCESS_PANE,
                text = InstantMicrodepositsSimulatedContent.successText(),
            )
            session.attempts >= MAX_VERIFICATION_ATTEMPTS -> exhaustedAttempts()
            else -> clientUpdate(
                // Like the backend, the next pane isn't updated after an incorrect attempt.
                nextPane = SENDING_MICRODEPOSIT_PANE,
                text = InstantMicrodepositsSimulatedContent.failedVerificationAttemptText(
                    attemptsRemaining = MAX_VERIFICATION_ATTEMPTS - session.attempts,
                ),
            )
        }
    }

    private fun exhaustedAttempts() = clientUpdate(
        nextPane = FAILED_PANE,
        text = InstantMicrodepositsSimulatedContent.failedPaneText(FailureType.VerificationFailure),
    )

    private fun onDetachPaymentAccount(response: SimulatedResponse): SimulatedResponse {
        session = SimulatedSession()
        return if (response.isSuccessful) {
            // Like the backend in this flow, send the user back to manual entry to connect another account.
            val body = JSONObject(response.body)
            body.optJSONObject("manifest")?.put("next_pane", MANUAL_ENTRY_PANE)
            response.copy(body = body.toString())
        } else {
            Log.w(TAG, "Detaching the payment account failed (${response.code}), simulating a success")
            clientUpdate(nextPane = MANUAL_ENTRY_PANE, text = JSONObject())
        }
    }

    private fun clientUpdate(nextPane: String, text: JSONObject): SimulatedResponse {
        val manifest = latestManifest
            ?: return SimulatedResponse(
                code = HttpURLConnection.HTTP_INTERNAL_ERROR,
                body = JSONObject().put(
                    "error",
                    JSONObject().put("message", "Instant microdeposits simulator: no session manifest available")
                ).toString(),
            )
        val body = JSONObject()
            .put("manifest", JSONObject(manifest.toString()).put("next_pane", nextPane))
            .put("text", text)
            .put("visual", JSONObject())
        return SimulatedResponse(code = HttpURLConnection.HTTP_OK, body = body.toString())
    }

    private fun StripeRequest.bodyAsString(): String {
        if (method != StripeRequest.Method.POST) return ""
        return ByteArrayOutputStream().also { writePostBody(it) }.toString(Charsets.UTF_8.name())
    }

    private fun String.formParams(): Map<String, String> = split("&")
        .filter { it.isNotEmpty() }
        .associate { param ->
            val key = param.substringBefore("=")
            val value = param.substringAfter("=", missingDelimiterValue = "")
            URLDecoder.decode(key, Charsets.UTF_8.name()) to URLDecoder.decode(value, Charsets.UTF_8.name())
        }

    private class SimulatedSession(
        val deliveryFails: Boolean = false,
    ) {
        var statusPolls: Int = 0
        var attempts: Int = 0
    }
}
