package com.stripe.android.core.networking

import com.google.common.truth.Truth.assertThat
import com.stripe.android.core.version.StripeSdkVersion
import kotlinx.serialization.json.Json
import org.junit.Test
import java.net.URLDecoder

class AnalyticsRequestV2Test {
    @Test
    fun `user agent header matches the SDK user agent`() {
        val request = createRequest(emptyMap<String, Any>(), AnalyticsRequestV2.Encoding.Json)

        assertThat(request.headers[HEADER_USER_AGENT]).isEqualTo(RequestHeadersFactory.getUserAgent())
        assertThat(request.headers[HEADER_USER_AGENT])
            .isEqualTo("Stripe/v1 AndroidBindings/${StripeSdkVersion.VERSION_NAME}")
    }

    @Test
    fun `flattened encoding sorts maps and indexes every array`() {
        val request = createRequest(
            mapOf(
                "mpe_config" to mapOf(
                    "list" to listOf("p", "q"),
                    "flag" to true,
                    "a" to mapOf("b" to "x"),
                    "empty" to emptyList<String>(),
                    "null" to null,
                )
            ),
            AnalyticsRequestV2.Encoding.Flattened,
        )

        val configParameters = request.postParameters.split('&').filter { it.startsWith("mpe_config") }
        assertThat(configParameters.joinToString("&")).isEqualTo(
            "mpe_config%5Ba%5D%5Bb%5D=x&mpe_config%5Bflag%5D=true&" +
                "mpe_config%5Blist%5D%5B0%5D=p&mpe_config%5Blist%5D%5B1%5D=q"
        )
        val keys = request.decodedParameters().keys.toList()
        assertThat(keys).isInOrder()
    }

    @Test
    fun `flattened encoding survives adding params and storage`() {
        val request = createRequest(
            mapOf("config" to mapOf("flag" to true, "list" to listOf("p", "q"))),
            AnalyticsRequestV2.Encoding.Flattened,
        ).withAddedParams(mapOf("extra" to mapOf("value" to "x & y")))

        val restored = Json.decodeFromString<AnalyticsRequestV2>(Json.encodeToString(request))

        assertThat(restored.encoding).isEqualTo(AnalyticsRequestV2.Encoding.Flattened)
        assertThat(restored.decodedParameters()).containsAtLeast(
            "config[flag]", "true",
            "config[list][0]", "p",
            "config[list][1]", "q",
            "extra[value]", "x & y",
        )
    }

    @Test
    fun `old stored requests default to JSON and retain string primitives`() {
        val restored = Json.decodeFromString<AnalyticsRequestV2>(
            """{"eventName":"event","clientId":"client","origin":"origin","created":1.0,""" +
                """"params":{"config":{"number":"42","flag":"true","text":"\"quoted\""}}}"""
        )

        assertThat(restored.encoding).isEqualTo(AnalyticsRequestV2.Encoding.Json)
        assertThat(restored.decodedParameters()["config"])
            .isEqualTo(
                """
                {
                  "flag": "true",
                  "number": "42",
                  "text": "quoted"
                }
                """.trimIndent()
            )
    }

    private fun createRequest(
        params: Map<String, *>,
        encoding: AnalyticsRequestV2.Encoding,
    ) = AnalyticsRequestV2.create(
        eventName = "event",
        clientId = "client",
        origin = "origin",
        params = params,
        encoding = encoding,
    )

    private fun AnalyticsRequestV2.decodedParameters(): Map<String, String> =
        postParameters.split('&').associate {
            val (key, value) = it.split('=', limit = 2)
            URLDecoder.decode(key, Charsets.UTF_8.name()) to URLDecoder.decode(value, Charsets.UTF_8.name())
        }
}
