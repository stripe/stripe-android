package com.stripe.android.core.networking

import android.content.Context
import android.provider.Settings
import androidx.test.core.app.ApplicationProvider
import com.google.common.truth.Truth.assertThat
import com.stripe.android.core.networking.AnalyticsRequestV2.Companion.PARAM_CLIENT_ID
import com.stripe.android.core.networking.AnalyticsRequestV2Factory.Companion.PARAM_PLATFORM_INFO
import com.stripe.android.core.networking.AnalyticsRequestV2Factory.Companion.PARAM_SDK_PLATFORM
import com.stripe.android.core.networking.AnalyticsRequestV2Factory.Companion.PARAM_SDK_VERSION
import com.stripe.android.core.reactnative.ReactNativeAnalytics
import com.stripe.android.core.reactnative.ReactNativeSdkInternal
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.net.URLEncoder

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [30])
class AnalyticsRequestV2FactoryTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()

    private val factory = AnalyticsRequestV2Factory(
        context,
        CLIENT_ID,
        ORIGIN
    )

    private val sdkParamKeys = setOf(
        AnalyticsFields.OS_VERSION,
        PARAM_SDK_PLATFORM,
        PARAM_SDK_VERSION,
        AnalyticsFields.DEVICE_TYPE,
        AnalyticsFields.APP_NAME,
        AnalyticsFields.APP_VERSION,
        AnalyticsFields.APP_MIN_OS_VERSION,
        AnalyticsFields.DEVICE_ID,
        AnalyticsFields.PLUGIN_TYPE,
        PARAM_PLATFORM_INFO
    )

    @Before
    fun setup() {
        // set the android_id to a known value for testing
        Settings.Secure.putString(context.contentResolver, Settings.Secure.ANDROID_ID, ANDROID_ID)
    }

    @Test
    fun `verify clientId and origin`() {
        val request = factory.createRequest(
            "EVENT_NAME",
            emptyMap()
        )

        assertThat(request.postParameters.toMap()[PARAM_CLIENT_ID]).isEqualTo(CLIENT_ID)
        assertThat(request.headers[AnalyticsRequestV2.HEADER_ORIGIN]).isEqualTo(ORIGIN)
    }

    @Test
    fun `verify SDKParams are included`() {
        val request = factory.createRequest(
            "EVENT_NAME",
            emptyMap()
        )

        request.postParameters.toMap().let { paramsMap ->
            sdkParamKeys.forEach {
                assertThat(paramsMap).containsKey(it)
            }
        }
    }

    @Test
    fun `android id is included as device id`() {
        val request = factory.createRequest(
            "EVENT_NAME",
            emptyMap()
        )

        assertThat(request.params[AnalyticsFields.DEVICE_ID]).isEqualTo(ANDROID_ID)
        assertThat(request.postParameters.toMap()[AnalyticsFields.DEVICE_ID]).isEqualTo(ANDROID_ID)
    }

    @Test
    fun `verify additionalParams`() {
        val request = factory.createRequest(
            "EVENT_NAME",
            additionalParams = mapOf(
                "param1" to "value1",
                "param2" to "value2",
                "param3" to mapOf(
                    "nestedParam1" to "nestedValue1",
                    "nestedParam3" to "nestedValue3",
                    "nestedParam2" to "nestedValue2",
                    "nestedParam4" to mapOf(
                        "nestedLv2Param1" to "nestedLv2Value1",
                        "nestedLv2Param3" to "nestedLv2Value3",
                        "nestedLv2Param2" to "nestedLv2Value2",
                        "nestedLv2Param4" to null,
                        "nestedLv2Param5" to ""
                    ),
                    "nestedParam5" to mapOf(
                        "nestedLv2Param6" to mapOf(
                            "nestedLvl3Param1" to "nestedLvl3Param2"
                        )
                    )
                ),
                "param4" to null,
                "param5" to ""
            )
        )

        request.postParameters.toMap().let { paramsMap ->
            assertThat(paramsMap["param1"]).isEqualTo("value1")
            assertThat(paramsMap["param2"]).isEqualTo("value2")
            assertThat(paramsMap["param3"]).isEqualTo(
                URLEncoder.encode(
                    """
                    {
                      "nestedParam1": "nestedValue1",
                      "nestedParam2": "nestedValue2",
                      "nestedParam3": "nestedValue3",
                      "nestedParam4": {
                        "nestedLv2Param1": "nestedLv2Value1",
                        "nestedLv2Param2": "nestedLv2Value2",
                        "nestedLv2Param3": "nestedLv2Value3",
                        "nestedLv2Param5": ""
                      },
                      "nestedParam5": {
                        "nestedLv2Param6": {
                          "nestedLvl3Param1": "nestedLvl3Param2"
                        }
                      }
                    }
                    """.trimIndent(),
                    Charsets.UTF_8.name()
                )
            )
            assertThat(paramsMap.containsKey("param4")).isFalse()
            assertThat(paramsMap["param5"]).isEqualTo("")
        }
    }

    @Test
    fun `factory can opt in to flattened encoding`() {
        val request = AnalyticsRequestV2Factory(
            context,
            CLIENT_ID,
            ORIGIN,
            encoding = AnalyticsRequestV2.Encoding.Flattened,
        ).createRequest("EVENT_NAME", mapOf("config" to mapOf("flag" to true)))

        assertThat(request.postParameters.toMap()["config%5Bflag%5D"]).isEqualTo("true")
        assertThat(request.postParameters.toMap()).doesNotContainKey("config")
    }

    @Test
    fun `react native fields are absent by default`() {
        val request = factory.createRequest(
            "EVENT_NAME",
            emptyMap()
        )

        request.postParameters.toMap().let { paramsMap ->
            assertThat(paramsMap).doesNotContainKey(AnalyticsFields.REACT_NATIVE_IS_NEW_ARCHITECTURE)
            assertThat(paramsMap).doesNotContainKey(AnalyticsFields.REACT_NATIVE_VERSION)
        }
    }

    @OptIn(ReactNativeSdkInternal::class)
    @Test
    fun `react native fields are included when set`() {
        ReactNativeAnalytics.isNewArchitecture = true
        ReactNativeAnalytics.reactNativeVersion = "0.76.0"

        try {
            val request = factory.createRequest(
                "EVENT_NAME",
                emptyMap()
            )

            request.postParameters.toMap().let { paramsMap ->
                assertThat(paramsMap[AnalyticsFields.REACT_NATIVE_IS_NEW_ARCHITECTURE]).isEqualTo("true")
                assertThat(paramsMap[AnalyticsFields.REACT_NATIVE_VERSION]).isEqualTo("0.76.0")
            }
        } finally {
            ReactNativeAnalytics.isNewArchitecture = null
            ReactNativeAnalytics.reactNativeVersion = null
        }
    }

    private fun String.toMap(): Map<String, String> {
        val ret = mutableMapOf<String, String>()
        split('&').forEach {
            it.split('=').let { keyValue ->
                ret[keyValue[0]] = keyValue[1]
            }
        }
        return ret
    }

    private companion object {
        const val CLIENT_ID = "test-client-id"
        const val ORIGIN = "test-origin"
        const val ANDROID_ID = "test_android_id"
    }
}
