package com.stripe.android.core.networking

import android.content.Context
import android.os.Build
import com.stripe.android.core.reactnative.ReactNativeAnalytics
import com.stripe.android.core.utils.ContextUtils.packageInfo
import javax.inject.Provider

/**
 * Builds the standard SDK parameters shared by [LegacyAnalyticsRequestFactory] and [AnalyticsRequestV2Factory].
 *   os_version - Android version
 *   device_type - manufacturer, brand and model
 *   app_name - the host application name
 *   app_version - the host app version
 *   app_min_os_version - the minimum Android version supported by the host app
 *   plugin_type - whether SDK is integrated natively or through other wrappers (e.g. react native)
 *   react_native_is_new_architecture, react_native_version - only when integrated through react native
 *
 * Parameters without a value are omitted.
 */
internal class StandardSdkAnalyticsParamsFactory(
    context: Context,
    private val pluginTypeProvider: Provider<String?>,
) {
    private val appContext = context.applicationContext
    private val packageInfo by lazy { appContext.packageInfo }

    fun create(): Map<String, Any> {
        return mapOf(
            AnalyticsFields.OS_VERSION to Build.VERSION.SDK_INT,
            AnalyticsFields.DEVICE_TYPE to DEVICE_TYPE,
        ) + appDataParams() + pluginType() + reactNativeParams()
    }

    private fun appDataParams(): Map<String, Any> {
        val appName = packageInfo?.applicationInfo?.loadLabel(appContext.packageManager).takeUnless {
            it.isNullOrBlank()
        } ?: appContext.packageName.orEmpty()

        return buildMap {
            put(AnalyticsFields.APP_NAME, appName)

            packageInfo?.run {
                put(AnalyticsFields.APP_VERSION, versionCode)

                applicationInfo?.run {
                    put(AnalyticsFields.APP_MIN_OS_VERSION, minSdkVersion)
                }
            }
        }
    }

    private fun pluginType(): Map<String, String> {
        val pluginType = pluginTypeProvider.get() ?: return emptyMap()
        return mapOf(AnalyticsFields.PLUGIN_TYPE to pluginType)
    }

    private fun reactNativeParams(): Map<String, Any> {
        return buildMap {
            ReactNativeAnalytics.isNewArchitecture?.let {
                put(AnalyticsFields.REACT_NATIVE_IS_NEW_ARCHITECTURE, it)
            }
            ReactNativeAnalytics.reactNativeVersion?.let {
                put(AnalyticsFields.REACT_NATIVE_VERSION, it)
            }
        }
    }

    private companion object {
        val DEVICE_TYPE: String = "${Build.MANUFACTURER}_${Build.BRAND}_${Build.MODEL}"
    }
}
