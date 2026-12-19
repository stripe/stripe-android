package com.stripe.android.core.networking

import android.annotation.SuppressLint
import android.content.Context
import android.provider.Settings
import androidx.annotation.RestrictTo
import com.stripe.android.core.utils.PluginDetector
import com.stripe.android.core.version.StripeSdkVersion

/**
 * Factory to generate [AnalyticsRequestV2] with the following standard SDK specific parameters.
 *   sdk_platform - always "android"
 *   sdk_version - current SDK version
 *   device_id - the Android ID of the device
 *   platform_info - information about current platform
 *   the shared parameters built by [StandardSdkAnalyticsParamsFactory]
 */
@RestrictTo(RestrictTo.Scope.LIBRARY_GROUP)
class AnalyticsRequestV2Factory(
    context: Context,
    private val clientId: String,
    private val origin: String,
    pluginType: String = PluginDetector.pluginType ?: PLUGIN_NATIVE,
    private val encoding: AnalyticsRequestV2.Encoding = AnalyticsRequestV2.Encoding.Json,
) : AnalyticsRequest.Factory {
    private val appContext = context.applicationContext
    private val standardSdkParamsFactory = StandardSdkAnalyticsParamsFactory(
        context = context,
        pluginTypeProvider = { pluginType },
    )

    /**
     * Creates an [AnalyticsRequestV2] with the default SDK params included.
     *
     * @param publishableKeyOverride unused, [AnalyticsRequestV2] does not report a publishable key.
     */
    override fun createRequest(
        eventName: String,
        additionalParams: Map<String, Any?>,
        publishableKeyOverride: String?,
    ): AnalyticsRequestV2 = AnalyticsRequestV2.create(
        eventName = eventName,
        clientId = clientId,
        origin = origin,
        params = additionalParams + sdkParams(),
        encoding = encoding,
    )

    // Common SDK related parameters, need dedicated ingestion logic on server side.
    @SuppressLint("HardwareIds")
    private fun sdkParams(): Map<String, Any?> = standardSdkParamsFactory.create() + mapOf(
        PARAM_SDK_PLATFORM to "android",
        PARAM_SDK_VERSION to StripeSdkVersion.VERSION_NAME,
        AnalyticsFields.DEVICE_ID to Settings.Secure.getString(appContext.contentResolver, Settings.Secure.ANDROID_ID),
        PARAM_PLATFORM_INFO to mapOf(
            PARAM_PACKAGE_NAME to appContext.packageName
        )
    )

    @RestrictTo(RestrictTo.Scope.LIBRARY_GROUP)
    companion object {
        const val PLUGIN_NATIVE = "native"

        internal const val PARAM_SDK_PLATFORM = "sdk_platform"
        internal const val PARAM_SDK_VERSION = "sdk_version"
        internal const val PARAM_PLATFORM_INFO = "platform_info"
        internal const val PARAM_PACKAGE_NAME = "package_name"
    }
}
