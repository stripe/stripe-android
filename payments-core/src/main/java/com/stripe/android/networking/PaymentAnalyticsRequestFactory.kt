package com.stripe.android.networking

import android.content.Context
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import androidx.annotation.Keep
import androidx.annotation.RestrictTo
import androidx.annotation.VisibleForTesting
import com.stripe.android.Stripe
import com.stripe.android.core.ApiConfiguration
import com.stripe.android.core.networking.AnalyticsEvent
import com.stripe.android.core.networking.AnalyticsFields
import com.stripe.android.core.networking.LegacyAnalyticsRequest
import com.stripe.android.core.networking.LegacyAnalyticsRequestFactory
import com.stripe.android.core.networking.NetworkTypeDetector
import com.stripe.android.core.utils.ContextUtils.packageInfo
import com.stripe.android.model.PaymentMethodCode
import com.stripe.android.model.Source
import com.stripe.android.model.Token
import com.stripe.android.payments.core.injection.PRODUCT_USAGE
import javax.inject.Inject
import javax.inject.Named
import javax.inject.Provider

/**
 * Factory for [LegacyAnalyticsRequest] objects.
 */
@RestrictTo(RestrictTo.Scope.LIBRARY_GROUP)
class PaymentAnalyticsRequestFactory @VisibleForTesting internal constructor(
    packageManager: PackageManager?,
    packageInfo: PackageInfo?,
    packageName: String,
    publishableKeyProvider: Provider<String>,
    networkTypeProvider: Provider<String?>,
    internal val defaultProductUsageTokens: Set<String> = emptySet(),
) : LegacyAnalyticsRequestFactory(
    packageManager,
    packageInfo,
    packageName,
    publishableKeyProvider,
    networkTypeProvider,
) {
    private val appInfo get() = Stripe.appInfo

    @RestrictTo(RestrictTo.Scope.LIBRARY_GROUP)
    constructor(
        context: Context,
        publishableKey: String,
        defaultProductUsageTokens: Set<String> = emptySet()
    ) : this(
        context,
        { publishableKey },
        defaultProductUsageTokens
    )

    internal constructor(
        context: Context,
        publishableKeyProvider: Provider<String>
    ) : this(
        packageManager = context.applicationContext.packageManager,
        packageInfo = context.applicationContext.packageInfo,
        packageName = context.applicationContext.packageName.orEmpty(),
        publishableKeyProvider = publishableKeyProvider,
        networkTypeProvider = NetworkTypeDetector(context)::invoke,
    )

    internal constructor(
        context: Context,
        publishableKeyProvider: () -> String,
        defaultProductUsageTokens: Set<String>
    ) : this(
        packageManager = context.applicationContext.packageManager,
        packageInfo = context.applicationContext.packageInfo,
        packageName = context.applicationContext.packageName.orEmpty(),
        publishableKeyProvider = publishableKeyProvider,
        networkTypeProvider = NetworkTypeDetector(context)::invoke,
        defaultProductUsageTokens = defaultProductUsageTokens,
    )

    @RestrictTo(RestrictTo.Scope.LIBRARY_GROUP)
    @Inject
    constructor(
        context: Context,
        @Named(PRODUCT_USAGE) defaultProductUsageTokens: Set<String>,
        apiConfigurationProvider: Provider<ApiConfiguration.State>,
    ) : this(
        context = context,
        publishableKeyProvider = { apiConfigurationProvider.get().publishableKey },
        defaultProductUsageTokens = defaultProductUsageTokens,
    )

    override fun createRequest(
        event: AnalyticsEvent,
        additionalParams: Map<String, Any?>,
        publishableKeyOverride: String?,
    ): LegacyAnalyticsRequest {
        return super.createRequest(
            event = event,
            additionalParams = defaultProductUsageTokens
                .takeUnless { it.isEmpty() }?.let { mapOf(FIELD_PRODUCT_USAGE to it.joinToString(",")) }
                .orEmpty()
                .plus(additionalParams)
                .plus(libraryParams()),
            publishableKeyOverride = publishableKeyOverride,
        )
    }

    private fun libraryParams(): Map<String, String> {
        val appInfo = appInfo ?: return emptyMap()

        return listOfNotNull(
            AnalyticsFields.LIBRARY_NAME to appInfo.appName,
            appInfo.appVersion?.let { AnalyticsFields.LIBRARY_VERSION to it },
        ).toMap()
    }

    @JvmSynthetic
    internal fun create3ds2Challenge(
        event: PaymentAnalyticsEvent,
        uiTypeCode: String?
    ): LegacyAnalyticsRequest {
        return createRequest(
            event,
            threeDS2UiType = ThreeDS2UiType.fromUiTypeCode(uiTypeCode)
        )
    }

    @JvmSynthetic
    internal fun createTokenCreation(
        productUsageTokens: Set<String>,
        tokenType: Token.Type
    ): LegacyAnalyticsRequest {
        return createRequest(
            PaymentAnalyticsEvent.TokenCreate,
            productUsageTokens = productUsageTokens,
            tokenType = tokenType
        )
    }

    @JvmSynthetic
    internal fun createPaymentMethodCreation(
        paymentMethodCode: PaymentMethodCode,
        productUsageTokens: Set<String>
    ): LegacyAnalyticsRequest {
        return createRequest(
            PaymentAnalyticsEvent.PaymentMethodCreate,
            sourceType = paymentMethodCode,
            productUsageTokens = productUsageTokens
        )
    }

    @JvmSynthetic
    internal fun createPaymentMethodUpdate(
        paymentMethodCode: PaymentMethodCode?,
        productUsageTokens: Set<String>,
    ): LegacyAnalyticsRequest {
        return createRequest(
            PaymentAnalyticsEvent.PaymentMethodUpdate,
            sourceType = paymentMethodCode,
            productUsageTokens = productUsageTokens,
        )
    }

    @JvmSynthetic
    internal fun createSourceCreation(
        @Source.SourceType sourceType: String,
        productUsageTokens: Set<String> = emptySet()
    ): LegacyAnalyticsRequest {
        return createRequest(
            PaymentAnalyticsEvent.SourceCreate,
            productUsageTokens = productUsageTokens,
            sourceType = sourceType
        )
    }

    @JvmSynthetic
    internal fun createAddSource(
        productUsageTokens: Set<String> = emptySet(),
        @Source.SourceType sourceType: String
    ): LegacyAnalyticsRequest {
        return createRequest(
            PaymentAnalyticsEvent.CustomerAddSource,
            productUsageTokens = productUsageTokens,
            sourceType = sourceType
        )
    }

    @JvmSynthetic
    internal fun createDeleteSource(
        productUsageTokens: Set<String>
    ): LegacyAnalyticsRequest {
        return createRequest(
            PaymentAnalyticsEvent.CustomerDeleteSource,
            productUsageTokens = productUsageTokens
        )
    }

    @JvmSynthetic
    internal fun createAttachPaymentMethod(
        productUsageTokens: Set<String>
    ): LegacyAnalyticsRequest {
        return createRequest(
            PaymentAnalyticsEvent.CustomerAttachPaymentMethod,
            productUsageTokens = productUsageTokens
        )
    }

    @JvmSynthetic
    internal fun createDetachPaymentMethod(
        productUsageTokens: Set<String>
    ): LegacyAnalyticsRequest {
        return createRequest(
            PaymentAnalyticsEvent.CustomerDetachPaymentMethod,
            productUsageTokens = productUsageTokens
        )
    }

    @JvmSynthetic
    internal fun createPaymentIntentConfirmation(
        paymentMethodType: String? = null,
        errorMessage: String?,
    ): LegacyAnalyticsRequest {
        return createRequest(
            PaymentAnalyticsEvent.PaymentIntentConfirm,
            sourceType = paymentMethodType,
            errorMessage = errorMessage,
        )
    }

    @JvmSynthetic
    internal fun createSetupIntentConfirmation(
        paymentMethodType: String?,
        errorMessage: String?,
    ): LegacyAnalyticsRequest {
        return createRequest(
            PaymentAnalyticsEvent.SetupIntentConfirm,
            sourceType = paymentMethodType,
            errorMessage = errorMessage,
        )
    }

    @JvmSynthetic
    internal fun createRequest(
        event: PaymentAnalyticsEvent,
        productUsageTokens: Set<String> = emptySet(),
        @Source.SourceType sourceType: String? = null,
        tokenType: Token.Type? = null,
        threeDS2UiType: ThreeDS2UiType? = null,
        errorMessage: String? = null,
        publishableKeyOverride: String? = null
    ): LegacyAnalyticsRequest {
        return createRequest(
            event,
            additionalParams(
                productUsageTokens = productUsageTokens,
                sourceType = sourceType,
                tokenType = tokenType,
                threeDS2UiType = threeDS2UiType,
                errorMessage = errorMessage,
            ),
            publishableKeyOverride
        )
    }

    private fun additionalParams(
        productUsageTokens: Set<String> = emptySet(),
        @Source.SourceType sourceType: String? = null,
        tokenType: Token.Type? = null,
        threeDS2UiType: ThreeDS2UiType? = null,
        errorMessage: String?,
    ): Map<String, Any> {
        return defaultProductUsageTokens
            .plus(productUsageTokens)
            .takeUnless { it.isEmpty() }?.let { mapOf(FIELD_PRODUCT_USAGE to it.joinToString(",")) }
            .orEmpty()
            .plus(sourceType?.let { mapOf(FIELD_SOURCE_TYPE to it) }.orEmpty())
            .plus(createTokenTypeParam(sourceType, tokenType))
            .plus(threeDS2UiType?.let { mapOf(FIELD_3DS2_UI_TYPE to it.toString()) }.orEmpty())
            .plus(errorMessage?.let { mapOf(FIELD_ERROR_MESSAGE to it) }.orEmpty())
    }

    private fun createTokenTypeParam(
        @Source.SourceType sourceType: String? = null,
        tokenType: Token.Type? = null
    ): Map<String, String> {
        val value = when {
            tokenType != null -> tokenType.code
            // This is not a source event, so to match iOS we log a token without type
            // as type "unknown"
            sourceType == null -> "unknown"
            else -> null
        }

        return value?.let {
            mapOf(FIELD_TOKEN_TYPE to it)
        }.orEmpty()
    }

    internal enum class ThreeDS2UiType(
        private val code: String?,
        private val typeName: String
    ) {
        None(null, "none"),
        Text("01", "text"),
        SingleSelect("02", "single_select"),
        MultiSelect("03", "multi_select"),
        Oob("04", "oob"),
        Html("05", "html");

        @Keep
        override fun toString(): String = typeName

        companion object {
            fun fromUiTypeCode(uiTypeCode: String?) = entries.firstOrNull {
                it.code == uiTypeCode
            } ?: None
        }
    }

    internal companion object {
        internal const val FIELD_TOKEN_TYPE = "token_type"
        internal const val FIELD_PRODUCT_USAGE = "product_usage"
        internal const val FIELD_SOURCE_TYPE = "source_type"
        internal const val FIELD_3DS2_UI_TYPE = "3ds2_ui_type"
        internal const val FIELD_ERROR_MESSAGE = "error_message"
    }
}
