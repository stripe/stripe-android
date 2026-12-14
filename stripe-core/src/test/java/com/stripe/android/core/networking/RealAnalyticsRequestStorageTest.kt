package com.stripe.android.core.networking

import android.app.Application
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.test.runTest
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
internal class RealAnalyticsRequestStorageTest {

    private val application = ApplicationProvider.getApplicationContext<Application>()
    private val storage = RealAnalyticsRequestStorage(application)

    @Test
    fun `v2 request round trips`() = runTest {
        val request = AnalyticsRequestV2.create(
            eventName = "test.event",
            clientId = "client_id",
            origin = "origin",
            params = mapOf("key" to "value", "nested" to mapOf("inner" to "value")),
        )

        val id = storage.store(request)
        val retrieved = storage.retrieve(id)

        assertThat(retrieved).isInstanceOf(AnalyticsRequestV2::class.java)
        assertThat(retrieved?.eventName).isEqualTo("test.event")
        assertThat(retrieved?.params?.get("key")).isEqualTo("value")
        assertThat(retrieved?.params?.get("nested")).isEqualTo(mapOf("inner" to "value"))
        assertThat(retrieved?.url).isEqualTo(request.url)
    }

    @Test
    fun `legacy request round trips`() = runTest {
        val request = LegacyAnalyticsRequest(
            eventName = "test.event",
            params = mapOf("key" to "value"),
            headers = mapOf("header" to "header_value"),
        )

        val id = storage.store(request)
        val retrieved = storage.retrieve(id)

        assertThat(retrieved).isEqualTo(request)
        assertThat(retrieved?.url).isEqualTo(request.url)
    }

    @Test
    fun `retrieve does not remove the stored request`() = runTest {
        val id = storage.store(
            LegacyAnalyticsRequest(eventName = "test.event", params = emptyMap<String, String>(), headers = emptyMap())
        )

        assertThat(storage.retrieve(id)).isNotNull()
        assertThat(storage.retrieve(id)).isNotNull()
    }

    @Test
    fun `delete removes the stored request`() = runTest {
        val id = storage.store(
            LegacyAnalyticsRequest(eventName = "test.event", params = emptyMap<String, String>(), headers = emptyMap())
        )

        storage.delete(id)

        assertThat(storage.retrieve(id)).isNull()
    }

    @Test
    fun `retrieve returns null for unknown id`() = runTest {
        assertThat(storage.retrieve("unknown")).isNull()
    }

    @Test
    fun `retrieve returns null for malformed data`() = runTest {
        writeRaw(id = "malformed", value = "not json")

        assertThat(storage.retrieve("malformed")).isNull()
    }

    @Test
    fun `retrieve falls back to v2 request persisted by the previous sdk`() = runTest {
        // JSON as written by the previous SDK: no type discriminator, and the timestamp is "created".
        writeRaw(
            id = "old",
            value = """
                {
                    "eventName": "test.event",
                    "clientId": "client_id",
                    "origin": "origin",
                    "created": 1234.5,
                    "params": {"key": "value", "uses_work_manager": "false"}
                }
            """.trimIndent(),
        )

        val retrieved = storage.retrieve("old")

        assertThat(retrieved).isInstanceOf(AnalyticsRequestV2::class.java)
        assertThat(retrieved?.eventName).isEqualTo("test.event")
        assertThat(retrieved?.params?.get("key")).isEqualTo("value")
        assertThat(retrieved?.createdAt).isEqualTo(1234.5)
    }

    @Test
    fun `stored requests persist the timestamp as created`() = runTest {
        val id = storage.store(
            LegacyAnalyticsRequest(eventName = "test.event", params = emptyMap<String, String>(), headers = emptyMap())
        )

        val stored = application
            .getSharedPreferences("StripeAnalyticsRequestV2Storage", Context.MODE_PRIVATE)
            .getString(id, null)

        assertThat(stored).contains("\"created\"")
        assertThat(stored).doesNotContain("createdAt")
    }

    private fun writeRaw(id: String, value: String) {
        application
            .getSharedPreferences("StripeAnalyticsRequestV2Storage", Context.MODE_PRIVATE)
            .edit()
            .putString(id, value)
            .commit()
    }
}
