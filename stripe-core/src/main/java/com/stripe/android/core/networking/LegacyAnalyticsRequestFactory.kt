package com.stripe.android.core.networking

import android.content.Context
import android.os.Build
import androidx.annotation.RestrictTo
import com.stripe.android.core.BuildConfig
import com.stripe.android.core.utils.PluginDetector
import com.stripe.android.core.version.StripeSdkVersion
import java.util.Locale
import java.util.UUID
import javax.inject.Provider

@RestrictTo(RestrictTo.Scope.LIBRARY_GROUP)
open class LegacyAnalyticsRequestFactory(
    context: Context,
    private val publishableKeyProvider: Provider<String>,
    private val networkTypeProvider: Provider<String?>,
    pluginTypeProvider: Provider<String?> = PLUGIN_TYPE_PROVIDER,
) : AnalyticsRequest.Factory {
    private val standardSdkParamsFactory = StandardSdkAnalyticsParamsFactory(
        context = context,
        pluginTypeProvider = pluginTypeProvider,
    )

    /**
     * Builds an Analytics request for the given event name,
     * including common params + the [AnalyticsFields.EVENT] param.
     *
     * @param additionalParams any extra parameters that should be sent with this event.
     * Ensure this common parameters are not already included in [standardParams].
     *
     */
    override fun createRequest(
        eventName: String,
        additionalParams: Map<String, Any?>,
        publishableKeyOverride: String?,
    ): AnalyticsRequest {
        val params = createParams(eventName, publishableKeyOverride) + additionalParams

        return if (sendAnalyticsToRStripe) {
            AnalyticsRequestV2.create(
                eventName = eventName,
                clientId = R_STRIPE_CLIENT_ID,
                origin = R_STRIPE_ORIGIN,
                params = params,
                encoding = AnalyticsRequestV2.Encoding.Flattened,
            )
        } else {
            LegacyAnalyticsRequest(
                eventName = eventName,
                params = params,
                headers = RequestHeadersFactory.Analytics.create()
            )
        }
    }

    private fun createParams(
        eventName: String,
        publishableKeyOverride: String?
    ): Map<String, Any> {
        return standardParams(publishableKeyOverride) + mapOf(AnalyticsFields.EVENT to eventName)
    }

    private fun standardParams(publishableKeyOverride: String?): Map<String, Any> = mapOf(
        AnalyticsFields.ANALYTICS_UA to ANALYTICS_UA,
        AnalyticsFields.PUBLISHABLE_KEY to runCatching {
            val publishableKey = publishableKeyOverride ?: publishableKeyProvider.get()
            if (publishableKey.startsWith("uk_")) {
                "[REDACTED_LIVE_KEY]"
            } else {
                publishableKey
            }
        }.getOrDefault(ApiRequest.Options.UNDEFINED_PUBLISHABLE_KEY),
        AnalyticsFields.OS_NAME to Build.VERSION.CODENAME,
        AnalyticsFields.OS_RELEASE to Build.VERSION.RELEASE,
        AnalyticsFields.BINDINGS_VERSION to StripeSdkVersion.VERSION_NAME,
        AnalyticsFields.IS_DEVELOPMENT to BuildConfig.DEBUG,
        AnalyticsFields.SESSION_ID to sessionId,
        AnalyticsFields.TIMESTAMP to System.currentTimeMillis() / MILLIS_TO_SECONDS,
        AnalyticsFields.LOCALE to Locale.getDefault().toString(),
    ) + standardSdkParamsFactory.create() + networkType()

    private fun networkType(): Map<String, String> {
        val networkType = networkTypeProvider.get() ?: return emptyMap()
        return mapOf(AnalyticsFields.NETWORK_TYPE to networkType)
    }

    @RestrictTo(RestrictTo.Scope.LIBRARY_GROUP)
    companion object {
        @Volatile
        var sessionId: UUID = UUID.randomUUID()
            private set

        @Volatile
        var sendAnalyticsToRStripe: Boolean = false

        private const val R_STRIPE_CLIENT_ID = "stripe-mobile-payments-sdk"
        private const val R_STRIPE_ORIGIN = "stripe-mobile-payments-sdk-android"

        private const val ANALYTICS_PREFIX = "analytics"
        private const val ANALYTICS_NAME = "stripe_android"
        private const val ANALYTICS_VERSION = "1.0"
        private const val MILLIS_TO_SECONDS = 1000.0

        const val ANALYTICS_UA = "$ANALYTICS_PREFIX.$ANALYTICS_NAME-$ANALYTICS_VERSION"

        fun setSessionId(id: UUID) {
            sessionId = id
        }

        private val PLUGIN_TYPE_PROVIDER = Provider {
            PluginDetector.pluginType
        }
    }
}

@RestrictTo(RestrictTo.Scope.LIBRARY_GROUP)
interface AnalyticsEvent {
    /**
     * value that will be sent as [AnalyticsFields.EVENT] param.
     */
    val eventName: String
}
