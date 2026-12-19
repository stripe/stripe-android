package com.stripe.android.core.networking

import android.content.Context
import android.content.ContextWrapper
import android.content.pm.ApplicationInfo
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.os.Build
import android.provider.Settings
import androidx.test.core.app.ApplicationProvider
import com.google.common.truth.Truth.assertThat
import com.stripe.android.core.BuildConfig
import com.stripe.android.core.exception.APIException
import com.stripe.android.core.reactnative.ReactNativeAnalytics
import com.stripe.android.core.reactnative.ReactNativeSdkInternal
import com.stripe.android.core.version.StripeSdkVersion
import junit.framework.TestCase
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.kotlin.mock
import org.mockito.kotlin.whenever
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.util.Locale
import javax.inject.Provider

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [30])
class LegacyAnalyticsRequestFactoryTest : TestCase() {

    private val packageManager = mock<PackageManager>()
    private val packageName = "com.stripe.android.test"
    private val apiKey = "pk_abc123"

    private val mockEvent = object : AnalyticsEvent {
        override val eventName: String = "randomEvent"
    }

    @Test
    fun `when publishable key is unavailable, create params with undefined key`() {
        val exception = APIException(RuntimeException())
        val factory = LegacyAnalyticsRequestFactory(
            createContext(packageName),
            { throw exception },
            { "5G" },
        )

        val params = factory.createRequest(mockEvent, emptyMap()).params

        assertThat(params["publishable_key"])
            .isEqualTo(ApiRequest.Options.UNDEFINED_PUBLISHABLE_KEY)
    }

    @Test
    fun `when publishable key is a user key, it is redacted`() {
        val factory = LegacyAnalyticsRequestFactory(
            createContext(packageName),
            { "uk_123" },
            { "5G" },
        )

        val params = factory.createRequest(mockEvent, emptyMap()).params

        assertThat(params["publishable_key"])
            .isEqualTo("[REDACTED_LIVE_KEY]")
    }

    @Test
    fun `when publishable key override is a user key, it is redacted`() {
        val factory = LegacyAnalyticsRequestFactory(
            createContext(packageName),
            { "pk_123" },
            { "5G" },
        )

        val params = factory.createRequest(
            event = mockEvent,
            additionalParams = emptyMap(),
            publishableKeyOverride = "uk_12345"
        ).params

        assertThat(params["publishable_key"])
            .isEqualTo("[REDACTED_LIVE_KEY]")
    }

    @Test
    fun getEventLoggingParams_withProductUsage_createsAllFields() {
        val expectedUaName = LegacyAnalyticsRequestFactory.ANALYTICS_UA

        val versionCode = 20
        val packageName = BuildConfig.LIBRARY_PACKAGE_NAME
        val packageInfo = PackageInfo().also {
            it.versionCode = versionCode
            it.packageName = BuildConfig.LIBRARY_PACKAGE_NAME
            it.applicationInfo = ApplicationInfo().apply {
                minSdkVersion = 26
            }
        }

        whenever(packageManager.getPackageInfo(packageName, 0)).thenReturn(packageInfo)

        val factory = LegacyAnalyticsRequestFactory(
            createContext(packageName),
            { apiKey },
            { "5G" },
        )
        val params = factory.createRequest(mockEvent, emptyMap()).params

        assertThat(apiKey).isEqualTo(params[AnalyticsFields.PUBLISHABLE_KEY])
        assertThat(Build.VERSION.SDK_INT).isEqualTo(params[AnalyticsFields.OS_VERSION])
        assertThat(versionCode).isEqualTo(params[AnalyticsFields.APP_VERSION])
        assertThat(params[AnalyticsFields.APP_NAME]).isEqualTo(BuildConfig.LIBRARY_PACKAGE_NAME)
        assertThat(StripeSdkVersion.VERSION_NAME).isEqualTo(params[AnalyticsFields.BINDINGS_VERSION])
        assertThat(mockEvent.eventName).isEqualTo(params[AnalyticsFields.EVENT])
        assertThat(expectedUaName).isEqualTo(params[AnalyticsFields.ANALYTICS_UA])
        assertThat(params[AnalyticsFields.DEVICE_TYPE])
            .isEqualTo("${Build.MANUFACTURER}_${Build.BRAND}_${Build.MODEL}")
        assertThat(params[AnalyticsFields.APP_MIN_OS_VERSION]).isEqualTo(26)
        assertNotNull(params[AnalyticsFields.OS_RELEASE])
        assertNotNull(params[AnalyticsFields.OS_NAME])
        assertNotNull(params[AnalyticsFields.SESSION_ID])
        assertNotNull(params[AnalyticsFields.TIMESTAMP])
        // Verify timestamp is in seconds, not milliseconds: seconds are ~billions, millis are ~trillions
        assertThat(params[AnalyticsFields.TIMESTAMP] as? Double).isLessThan(10_000_000_000.0)
    }

    @Test
    fun createRequest_whenPackageInfoNotFound_onlyIncludesAppName() {
        val packageName = "fake_package"
        val factory = LegacyAnalyticsRequestFactory(
            createContext(packageName),
            { apiKey },
            { "5G" },
        )
        val params = factory.createRequest(mockEvent, emptyMap()).params

        assertThat(params[AnalyticsFields.APP_NAME]).isEqualTo(packageName)
        assertThat(params).doesNotContainKey(AnalyticsFields.APP_VERSION)
        assertThat(params).doesNotContainKey(AnalyticsFields.APP_MIN_OS_VERSION)
    }

    @Test
    fun createRequest_whenPackageNameIsEmpty_includesEmptyAppName() {
        val factory = LegacyAnalyticsRequestFactory(
            createContext(""),
            { apiKey },
            { "5G" },
        )
        val params = factory.createRequest(mockEvent, emptyMap()).params

        assertThat(params[AnalyticsFields.APP_NAME]).isEqualTo("")
        assertThat(params).doesNotContainKey(AnalyticsFields.APP_VERSION)
        assertThat(params).doesNotContainKey(AnalyticsFields.APP_MIN_OS_VERSION)
    }

    @Test
    fun `android id is not included in params or request url`() {
        val context = createContext(packageName)
        Settings.Secure.putString(context.contentResolver, Settings.Secure.ANDROID_ID, ANDROID_ID)

        val factory = LegacyAnalyticsRequestFactory(
            context,
            { apiKey },
            { "5G" },
        )

        val request = factory.createRequest(mockEvent, emptyMap())

        assertThat(request.params).doesNotContainKey(AnalyticsFields.DEVICE_ID)
        assertThat(request.url).doesNotContain(AnalyticsFields.DEVICE_ID)
        assertThat(request.url).doesNotContain(ANDROID_ID)
    }

    @Test
    fun getPluginType_returnsExpectedValue() {
        val factory = createFakeAnalyticsRequestFactory(
            pluginTypeProvider = { "react-native" }
        )

        val request = factory.createRequest(
            mockEvent,
            mapOf()
        )

        assertThat(request.params[AnalyticsFields.PLUGIN_TYPE])
            .isEqualTo("react-native")
    }

    @Test
    fun `Adds correct locale to request`() {
        val locales = listOf(Locale.US, Locale.CANADA, Locale.GERMANY)

        val factory = LegacyAnalyticsRequestFactory(
            context = createContext(packageName),
            publishableKeyProvider = { apiKey },
            networkTypeProvider = { "5G" },
        )

        val event = object : AnalyticsEvent {
            override val eventName: String = "test_event"
        }

        for (locale in locales) {
            withLocale(locale) {
                val request = factory.createRequest(
                    event = event,
                    additionalParams = emptyMap(),
                )
                assertThat(request.params).containsEntry("locale", locale.toString())
            }
        }
    }

    @Test
    fun `react native fields are absent by default`() {
        val factory = createFakeAnalyticsRequestFactory()
        val params = factory.createRequest(mockEvent, emptyMap()).params

        assertThat(params).doesNotContainKey(AnalyticsFields.REACT_NATIVE_IS_NEW_ARCHITECTURE)
        assertThat(params).doesNotContainKey(AnalyticsFields.REACT_NATIVE_VERSION)
    }

    @OptIn(ReactNativeSdkInternal::class)
    @Test
    fun `react native fields are included when set`() {
        ReactNativeAnalytics.isNewArchitecture = false
        ReactNativeAnalytics.reactNativeVersion = "0.75.3"

        try {
            val factory = createFakeAnalyticsRequestFactory()
            val params = factory.createRequest(mockEvent, emptyMap()).params

            assertThat(params[AnalyticsFields.REACT_NATIVE_IS_NEW_ARCHITECTURE]).isEqualTo(false)
            assertThat(params[AnalyticsFields.REACT_NATIVE_VERSION]).isEqualTo("0.75.3")
        } finally {
            ReactNativeAnalytics.isNewArchitecture = null
            ReactNativeAnalytics.reactNativeVersion = null
        }
    }

    @Test
    fun `creates LegacyAnalyticsRequest for q when sendAnalyticsToRStripe is disabled`() {
        val request = createFakeAnalyticsRequestFactory().createRequest(mockEvent, emptyMap())

        assertThat(request).isInstanceOf(LegacyAnalyticsRequest::class.java)
        assertThat(request.url).startsWith(LegacyAnalyticsRequest.HOST)
    }

    @Test
    fun `creates AnalyticsRequestV2 for r when sendAnalyticsToRStripe is enabled`() = withSendAnalyticsToRStripe {
        val request = createFakeAnalyticsRequestFactory().createRequest(
            mockEvent,
            mapOf(
                "mpe_config" to mapOf("appearance" to mapOf("theme" to "dark")),
                "product_usage" to listOf("PaymentSheet", "autopm"),
            ),
        )

        assertThat(request).isInstanceOf(AnalyticsRequestV2::class.java)
        assertThat(request.url).isEqualTo(AnalyticsRequestV2.ANALYTICS_HOST)
        assertThat(request.eventName).isEqualTo(mockEvent.eventName)
        assertThat(request.headers[AnalyticsRequestV2.HEADER_ORIGIN]).isEqualTo("stripe-mobile-payments-sdk-android")

        val postParameters = (request as AnalyticsRequestV2).postParameters
        assertThat(postParameters).contains("client_id=stripe-mobile-payments-sdk&")
        assertThat(postParameters).contains("event_name=${mockEvent.eventName}&")
        assertThat(postParameters).contains("mpe_config%5Bappearance%5D%5Btheme%5D=dark&")
        assertThat(postParameters).contains("product_usage%5B0%5D=PaymentSheet&product_usage%5B1%5D=autopm&")
    }

    @Test
    fun `keeps legacy params when sendAnalyticsToRStripe is enabled`() = withSendAnalyticsToRStripe {
        val params = createFakeAnalyticsRequestFactory().createRequest(
            event = mockEvent,
            additionalParams = mapOf("extra" to "value"),
            publishableKeyOverride = "pk_override",
        ).params

        assertThat(params[AnalyticsFields.EVENT]).isEqualTo(mockEvent.eventName)
        assertThat(params[AnalyticsFields.PUBLISHABLE_KEY]).isEqualTo("pk_override")
        assertThat(params[AnalyticsFields.ANALYTICS_UA]).isEqualTo(LegacyAnalyticsRequestFactory.ANALYTICS_UA)
        assertThat(params[AnalyticsFields.BINDINGS_VERSION]).isEqualTo(StripeSdkVersion.VERSION_NAME)
        assertThat(params[AnalyticsFields.SESSION_ID]).isEqualTo(LegacyAnalyticsRequestFactory.sessionId)
        assertThat(params[AnalyticsFields.NETWORK_TYPE]).isEqualTo("5G")
        assertThat(params["extra"]).isEqualTo("value")
        assertThat(params).doesNotContainKey(AnalyticsRequestV2Factory.PARAM_SDK_PLATFORM)
    }

    private companion object {
        const val ANDROID_ID = "test_android_id"
    }

    private fun createContext(packageName: String): Context {
        return FakePackageContext(ApplicationProvider.getApplicationContext(), packageManager, packageName)
    }

    private class FakePackageContext(
        base: Context,
        private val packageManager: PackageManager,
        private val packageName: String,
    ) : ContextWrapper(base) {
        override fun getApplicationContext(): Context = this
        override fun getPackageManager(): PackageManager = packageManager
        override fun getPackageName(): String = packageName
    }

    private fun withSendAnalyticsToRStripe(block: () -> Unit) {
        LegacyAnalyticsRequestFactory.sendAnalyticsToRStripe = true
        try {
            block()
        } finally {
            LegacyAnalyticsRequestFactory.sendAnalyticsToRStripe = false
        }
    }

    private fun createFakeAnalyticsRequestFactory(
        pluginTypeProvider: Provider<String?> = Provider { null }
    ): LegacyAnalyticsRequestFactory {
        return LegacyAnalyticsRequestFactory(
            createContext("fake_package"),
            { apiKey },
            { "5G" },
            pluginTypeProvider,
        )
    }
}

private fun withLocale(locale: Locale, block: () -> Unit) {
    val original = Locale.getDefault()
    Locale.setDefault(locale)
    block()
    Locale.setDefault(original)
}
