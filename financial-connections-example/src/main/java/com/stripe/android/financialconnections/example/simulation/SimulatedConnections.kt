package com.stripe.android.financialconnections.example.simulation

import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.io.OutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.security.cert.Certificate
import javax.net.ssl.HttpsURLConnection

/**
 * Base [HttpsURLConnection] serving a response computed locally, instead of reaching the network.
 */
// Implements the abstract members of HttpsURLConnection that the SDK relies on.
@Suppress("TooManyFunctions")
internal abstract class LocalResponseConnection(url: URL) : HttpsURLConnection(url) {

    private val requestBody = ByteArrayOutputStream()

    private val response: SimulatedResponse by lazy { computeResponse(requestBody.toString(Charsets.UTF_8.name())) }

    /**
     * Computes the response, given the request body (empty for GET requests).
     */
    abstract fun computeResponse(requestBody: String): SimulatedResponse

    override fun getOutputStream(): OutputStream = requestBody

    override fun getResponseCode(): Int = response.code

    override fun getInputStream(): InputStream = response.body.byteInputStream()

    override fun getErrorStream(): InputStream = response.body.byteInputStream()

    override fun getHeaderFields(): Map<String, List<String>> = mapOf(
        "Content-Type" to listOf("application/json"),
        "Request-Id" to listOf("req_simulated_instant_microdeposits"),
    )

    override fun connect() = Unit

    override fun disconnect() = Unit

    override fun usingProxy(): Boolean = false

    override fun getCipherSuite(): String = ""

    override fun getLocalCertificates(): Array<Certificate> = emptyArray()

    override fun getServerCertificates(): Array<Certificate> = emptyArray()
}

/**
 * Wraps a real connection, letting [transform] rewrite the response it received.
 */
internal class RewritingConnection(
    private val delegate: HttpsURLConnection,
    private val transform: (SimulatedResponse) -> SimulatedResponse,
) : LocalResponseConnection(delegate.url) {

    override fun computeResponse(requestBody: String): SimulatedResponse {
        val code = delegate.responseCode
        val stream = if (code in HttpURLConnection.HTTP_OK until HttpURLConnection.HTTP_MULT_CHOICE) {
            delegate.inputStream
        } else {
            delegate.errorStream
        }
        val body = stream?.use { it.readBytes().toString(Charsets.UTF_8) }.orEmpty()
        return transform(SimulatedResponse(code = code, body = body))
    }

    override fun getHeaderFields(): Map<String, List<String>> = delegate.headerFields.entries
        .mapNotNull { (key, value) -> key?.let { it to value } }
        .toMap()

    override fun disconnect() = delegate.disconnect()
}

internal data class SimulatedResponse(
    val code: Int,
    val body: String,
) {
    val isSuccessful: Boolean
        get() = code in HttpURLConnection.HTTP_OK until HttpURLConnection.HTTP_MULT_CHOICE
}
