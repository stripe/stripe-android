package com.stripe.android.identity.networking.models

import com.google.common.truth.Truth.assertThat
import com.stripe.android.identity.json
import com.stripe.android.identity.networking.VERIFICATION_PAGE_REQUIRE_LIVE_CAPTURE_JSON_STRING
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonObject
import org.junit.Test

internal class VerificationPageStaticContentDocumentCapturePageTest {
    @Test
    fun `missing back autocapture timeout is optional for existing responses`() {
        assertThat(decodeDocumentCapturePage().autocaptureTimeoutBack).isNull()
    }

    @Test
    fun `back autocapture timeout decodes the server value`() {
        val page = decodeDocumentCapturePage(mapOf("autocapture_timeout_back" to JsonPrimitive(5000)))

        assertThat(page.autocaptureTimeoutBack).isEqualTo(5000)
    }

    private fun decodeDocumentCapturePage(
        fields: Map<String, JsonPrimitive> = emptyMap()
    ): VerificationPageStaticContentDocumentCapturePage {
        val page = json.parseToJsonElement(VERIFICATION_PAGE_REQUIRE_LIVE_CAPTURE_JSON_STRING).jsonObject
        val documentCapture = page.getValue("document_capture").jsonObject
        return json.decodeFromJsonElement(
            VerificationPageStaticContentDocumentCapturePage.serializer(),
            JsonObject(documentCapture + fields)
        )
    }
}
