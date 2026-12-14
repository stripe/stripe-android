package com.stripe.android.paymentsheet.repositories

import android.app.Application
import com.stripe.android.DefaultFraudDetectionDataRepository
import com.stripe.android.SharedPaymentTokenSessionPreview
import com.stripe.android.Stripe
import com.stripe.android.core.ApiConfiguration
import com.stripe.android.core.exception.StripeException
import com.stripe.android.core.injection.IOContext
import com.stripe.android.core.model.parsers.StripeErrorJsonParser
import com.stripe.android.core.networking.ApiRequest
import com.stripe.android.core.networking.HTTP_INTERNAL_SERVER_ERROR
import com.stripe.android.core.networking.StripeNetworkClient
import com.stripe.android.core.networking.executeRequestWithResultParser
import com.stripe.android.core.networking.toRequestOptions
import com.stripe.android.core.version.StripeSdkVersion
import com.stripe.android.lpmfoundations.paymentmethod.IntegrationMetadata
import com.stripe.android.lpmfoundations.paymentmethod.WalletType
import com.stripe.android.model.DeferredIntentParams
import com.stripe.android.model.ElementsSession
import com.stripe.android.model.ElementsSessionParams
import com.stripe.android.model.PaymentIntent
import com.stripe.android.model.PaymentMethod
import com.stripe.android.model.SetupIntent
import com.stripe.android.model.StripeIntent
import com.stripe.android.model.parsers.ElementsSessionJsonParser
import com.stripe.android.networking.StripeRepository
import com.stripe.android.payments.core.analytics.ErrorReporter
import com.stripe.android.paymentsheet.PaymentSheet
import com.stripe.android.paymentsheet.model.MobileSession
import com.stripe.android.paymentsheet.state.PaymentElementLoader
import com.stripe.android.paymentsheet.toDeferredIntentParams
import kotlinx.coroutines.withContext
import java.util.Calendar
import javax.inject.Inject
import kotlin.coroutines.CoroutineContext

internal interface ElementsSessionRepository {
    suspend fun get(
        initializationMode: PaymentElementLoader.InitializationMode,
        customer: PaymentSheet.CustomerConfiguration?,
        customPaymentMethods: List<PaymentSheet.CustomPaymentMethod>,
        externalPaymentMethods: List<String>,
        savedPaymentMethodSelectionId: String?,
        countryOverride: String?,
        apiConfiguration: ApiConfiguration.State,
        mobileSessionConfig: MobileSession.Config?,
        linkDisallowedFundingSourceCreation: Set<String> = emptySet(),
        integrationMetadata: IntegrationMetadata?,
    ): Result<ElementsSession>
}

internal class RealElementsSessionRepository @Inject constructor(
    private val application: Application,
    private val stripeNetworkClient: StripeNetworkClient,
    private val stripeRepository: StripeRepository,
    @IOContext private val workContext: CoroutineContext,
    private val clientParams: ElementsSessionClientParams,
    private val errorReporter: ErrorReporter,
) : ElementsSessionRepository {
    private val apiRequestFactory = ApiRequest.Factory(
        appInfo = Stripe.appInfo,
        apiVersion = Stripe.API_VERSION,
        sdkVersion = StripeSdkVersion.VERSION,
    )
    private val stripeErrorJsonParser = StripeErrorJsonParser()

    override suspend fun get(
        initializationMode: PaymentElementLoader.InitializationMode,
        customer: PaymentSheet.CustomerConfiguration?,
        customPaymentMethods: List<PaymentSheet.CustomPaymentMethod>,
        externalPaymentMethods: List<String>,
        savedPaymentMethodSelectionId: String?,
        countryOverride: String?,
        apiConfiguration: ApiConfiguration.State,
        mobileSessionConfig: MobileSession.Config?,
        linkDisallowedFundingSourceCreation: Set<String>,
        integrationMetadata: IntegrationMetadata?,
    ): Result<ElementsSession> {
        DefaultFraudDetectionDataRepository(
            context = application,
            apiConfigurationProvider = { apiConfiguration },
            workContext = workContext,
        ).refresh()

        val params = initializationMode.toElementsSessionParams(
            customer = customer,
            customPaymentMethods = customPaymentMethods,
            externalPaymentMethods = externalPaymentMethods,
            savedPaymentMethodSelectionId = savedPaymentMethodSelectionId,
            clientParams = clientParams,
            countryOverride = countryOverride,
            linkDisallowedFundingSourceCreation = linkDisallowedFundingSourceCreation,
            mobileSessionConfig = mobileSessionConfig,
            integrationMetadata = integrationMetadata,
        )

        val requestOptions = apiConfiguration.toRequestOptions(idempotencyKey = null)
        val elementsSession = retrieveElementsSession(params, requestOptions)

        return elementsSession.getResultOrElse { elementsSessionFailure ->
            if (shouldFallback(elementsSession)) {
                fallback(params, elementsSessionFailure, requestOptions)
            } else {
                elementsSession
            }
        }
    }

    private suspend fun retrieveElementsSession(
        params: ElementsSessionParams,
        options: ApiRequest.Options,
    ): Result<ElementsSession> {
        val requestParams = buildMap {
            this["type"] = params.type
            this["mobile_app_id"] = params.appId
            params.clientSecret?.let { this["client_secret"] = it }
            params.locale.let { this["locale"] = it }
            params.customerSessionClientSecret?.let { this["customer_session_client_secret"] = it }
            params.legacyCustomerEphemeralKey?.let { this["legacy_customer_ephemeral_key"] = it }
            params.externalPaymentMethods.takeIf { it.isNotEmpty() }?.let { this["external_payment_methods"] = it }
            params.customPaymentMethods.takeIf { it.isNotEmpty() }?.let { this["custom_payment_methods"] = it }
            params.mobileSessionId?.takeIf { it.isNotEmpty() }?.let { this["mobile_session_id"] = it }
            params.savedPaymentMethodSelectionId?.let { this["client_default_payment_method"] = it }
            params.sellerDetails?.let { this.putAll(it.toQueryParams()) }
            putAll(params.link.toQueryParams())
            params.countryOverride?.let { this["country_override"] = it }
            (params as? ElementsSessionParams.DeferredIntentType)?.let { type ->
                this.putAll(type.deferredIntentParams.toQueryParams())
            }
        }

        val expandParam = params.expandFields.takeIf { it.isNotEmpty() }?.let {
            mapOf("expand" to it)
        }.orEmpty()

        val mobileSessionConfig = params.mobileSessionConfig
        return executeRequestWithResultParser(
            stripeErrorJsonParser = stripeErrorJsonParser,
            stripeNetworkClient = stripeNetworkClient,
            request = apiRequestFactory.createGet(
                url = ELEMENTS_SESSIONS_URL,
                options = options,
                params = requestParams + expandParam,
                additionalHeaders = if (mobileSessionConfig != null) {
                    mapOf(MobileSession.CONFIG_HEADER_NAME to MobileSession.encode(mobileSessionConfig))
                } else {
                    emptyMap()
                },
            ),
            responseJsonParser = ElementsSessionJsonParser(
                params = params,
                isLiveMode = options.apiKeyIsLiveMode,
                errorReporter = errorReporter,
                useRemoteMobileSession = mobileSessionConfig != null,
            ),
        )
    }

    private suspend fun fallback(
        params: ElementsSessionParams,
        elementsSessionFailure: Throwable,
        requestOptions: ApiRequest.Options,
    ): Result<ElementsSession> = withContext(workContext) {
        val stripeIntent = when (params) {
            is ElementsSessionParams.PaymentIntentType -> {
                stripeRepository.retrievePaymentIntent(
                    clientSecret = params.clientSecret,
                    options = requestOptions,
                    expandFields = listOf("payment_method")
                )
            }
            is ElementsSessionParams.SetupIntentType -> {
                stripeRepository.retrieveSetupIntent(
                    clientSecret = params.clientSecret,
                    options = requestOptions,
                    expandFields = listOf("payment_method")
                )
            }
            is ElementsSessionParams.DeferredIntentType -> {
                Result.success(params.toStripeIntent(requestOptions))
            }
        }
        stripeIntent.map { intent ->
            val deferredParams = (params as? ElementsSessionParams.DeferredIntentType)?.deferredIntentParams
            val excludedTypes = deferredParams?.excludedPaymentMethodTypes.orEmpty()
            val session = ElementsSession.createFromFallback(
                stripeIntent = intent.filterFallbackPaymentMethods(
                    excludedPaymentMethodTypes = excludedTypes,
                    useCardFallback = deferredParams?.requestedPaymentMethodTypes.isNullOrEmpty(),
                ),
                sessionsError = elementsSessionFailure,
            )
            if (WalletType.GooglePay.code in excludedTypes) session.copy(isGooglePayEnabled = false) else session
        }
    }

    private fun shouldFallback(elementsSession: Result<ElementsSession>): Boolean {
        return (elementsSession.exceptionOrNull() as? StripeException)?.let {
            it.statusCode >= HTTP_INTERNAL_SERVER_ERROR
        } ?: false
    }

    private companion object {
        private val ELEMENTS_SESSIONS_URL: String
            get() = "${ApiRequest.API_HOST}/v1/elements/sessions"
    }
}

private fun StripeIntent.filterFallbackPaymentMethods(
    excludedPaymentMethodTypes: List<String>,
    useCardFallback: Boolean,
): StripeIntent {
    // We don't know if the merchant is eligible for H5 payments, so we filter out WeChat Pay.
    val fallbackTypes = paymentMethodTypes
        .filterNot { it == PaymentMethod.Type.WeChatPay.code }
        .ifEmpty { if (useCardFallback) listOf(PaymentMethod.Type.Card.code) else emptyList() }
    val filteredPaymentMethodTypes = if (excludedPaymentMethodTypes.isEmpty()) {
        fallbackTypes
    } else {
        fallbackTypes.filterNot { it in excludedPaymentMethodTypes }
    }
    return when (this) {
        is PaymentIntent -> copy(paymentMethodTypes = filteredPaymentMethodTypes)
        is SetupIntent -> copy(paymentMethodTypes = filteredPaymentMethodTypes)
    }
}

internal fun PaymentElementLoader.InitializationMode.toElementsSessionParams(
    customer: PaymentSheet.CustomerConfiguration?,
    customPaymentMethods: List<PaymentSheet.CustomPaymentMethod>,
    externalPaymentMethods: List<String>,
    savedPaymentMethodSelectionId: String?,
    clientParams: ElementsSessionClientParams,
    countryOverride: String?,
    linkDisallowedFundingSourceCreation: Set<String>,
    mobileSessionConfig: MobileSession.Config?,
    integrationMetadata: IntegrationMetadata?,
): ElementsSessionParams {
    val customerSessionClientSecret = customer?.customerSessionClientSecret
    val legacyCustomerEphemeralKey = customer?.legacyCustomerEphemeralKey
    val customPaymentMethodIds = customPaymentMethods.toElementSessionParam()

    val linkParams = ElementsSessionParams.Link(
        disallowFundingSourceCreation = linkDisallowedFundingSourceCreation
    )

    return when (this) {
        is PaymentElementLoader.InitializationMode.PaymentIntent -> {
            ElementsSessionParams.PaymentIntentType(
                clientSecret = clientSecret,
                locale = clientParams.locale,
                customerSessionClientSecret = customerSessionClientSecret,
                legacyCustomerEphemeralKey = legacyCustomerEphemeralKey,
                customPaymentMethods = customPaymentMethodIds,
                externalPaymentMethods = externalPaymentMethods,
                savedPaymentMethodSelectionId = savedPaymentMethodSelectionId,
                mobileSessionId = clientParams.mobileSessionId,
                appId = clientParams.mobileAppId,
                countryOverride = countryOverride,
                link = linkParams,
                mobileSessionConfig = mobileSessionConfig,
            )
        }

        is PaymentElementLoader.InitializationMode.SetupIntent -> {
            ElementsSessionParams.SetupIntentType(
                clientSecret = clientSecret,
                locale = clientParams.locale,
                customerSessionClientSecret = customerSessionClientSecret,
                legacyCustomerEphemeralKey = legacyCustomerEphemeralKey,
                externalPaymentMethods = externalPaymentMethods,
                customPaymentMethods = customPaymentMethodIds,
                savedPaymentMethodSelectionId = savedPaymentMethodSelectionId,
                mobileSessionId = clientParams.mobileSessionId,
                appId = clientParams.mobileAppId,
                countryOverride = countryOverride,
                link = linkParams,
                mobileSessionConfig = mobileSessionConfig,
            )
        }

        is PaymentElementLoader.InitializationMode.DeferredIntent -> {
            ElementsSessionParams.DeferredIntentType(
                locale = clientParams.locale,
                deferredIntentParams = intentConfiguration.toDeferredIntentParams(
                    paymentMethodCreationManual = integrationMetadata.paymentMethodCreationManual(),
                ),
                customPaymentMethods = customPaymentMethodIds,
                externalPaymentMethods = externalPaymentMethods,
                customerSessionClientSecret = customerSessionClientSecret,
                legacyCustomerEphemeralKey = legacyCustomerEphemeralKey,
                savedPaymentMethodSelectionId = savedPaymentMethodSelectionId,
                mobileSessionId = clientParams.mobileSessionId,
                sellerDetails = intentConfiguration.toSellerDetails(),
                appId = clientParams.mobileAppId,
                countryOverride = countryOverride,
                link = linkParams,
                mobileSessionConfig = mobileSessionConfig,
            )
        }

        is PaymentElementLoader.InitializationMode.CryptoOnramp -> {
            val intentConfiguration = PaymentSheet.IntentConfiguration(
                mode = PaymentSheet.IntentConfiguration.Mode.Setup(),
            )
                .paymentMethodTypes(paymentMethodTypes.orEmpty())
                .build()
            ElementsSessionParams.DeferredIntentType(
                locale = clientParams.locale,
                deferredIntentParams = intentConfiguration.toDeferredIntentParams(paymentMethodCreationManual = null),
                customPaymentMethods = customPaymentMethodIds,
                externalPaymentMethods = externalPaymentMethods,
                customerSessionClientSecret = customerSessionClientSecret,
                legacyCustomerEphemeralKey = legacyCustomerEphemeralKey,
                savedPaymentMethodSelectionId = savedPaymentMethodSelectionId,
                mobileSessionId = clientParams.mobileSessionId,
                sellerDetails = intentConfiguration.toSellerDetails(),
                appId = clientParams.mobileAppId,
                countryOverride = countryOverride,
                link = linkParams,
                mobileSessionConfig = mobileSessionConfig,
            )
        }

        is PaymentElementLoader.InitializationMode.StandaloneLink -> {
            val intentConfiguration = PaymentSheet.IntentConfiguration(
                mode = PaymentSheet.IntentConfiguration.Mode.Setup(),
            )
                .paymentMethodTypes(paymentMethodTypes.orEmpty())
                .build()
            ElementsSessionParams.DeferredIntentType(
                locale = clientParams.locale,
                deferredIntentParams = intentConfiguration.toDeferredIntentParams(paymentMethodCreationManual = null),
                customPaymentMethods = customPaymentMethodIds,
                externalPaymentMethods = externalPaymentMethods,
                customerSessionClientSecret = customerSessionClientSecret,
                legacyCustomerEphemeralKey = legacyCustomerEphemeralKey,
                savedPaymentMethodSelectionId = savedPaymentMethodSelectionId,
                mobileSessionId = clientParams.mobileSessionId,
                sellerDetails = intentConfiguration.toSellerDetails(),
                appId = clientParams.mobileAppId,
                countryOverride = countryOverride,
                link = linkParams,
                mobileSessionConfig = mobileSessionConfig,
            )
        }

        is PaymentElementLoader.InitializationMode.CheckoutSession -> {
            throw IllegalStateException("ElementsSessionParams is from server when using CheckoutSession")
        }
    }
}

private fun List<PaymentSheet.CustomPaymentMethod>.toElementSessionParam(): List<String> {
    return map { customPaymentMethod ->
        customPaymentMethod.id
    }
}

@OptIn(SharedPaymentTokenSessionPreview::class)
private fun PaymentSheet.IntentConfiguration.State.toSellerDetails(): ElementsSessionParams.SellerDetails? {
    return when (intentBehavior) {
        is PaymentSheet.IntentConfiguration.IntentBehavior.SharedPaymentToken -> intentBehavior.sellerDetails?.run {
            ElementsSessionParams.SellerDetails(
                externalId = externalId,
                networkId = networkId,
            )
        }
        is PaymentSheet.IntentConfiguration.IntentBehavior.Default -> null
    }
}

private val PaymentSheet.CustomerConfiguration.customerSessionClientSecret: String?
    get() = when (accessType) {
        is PaymentSheet.CustomerAccessType.CustomerSession -> accessType.customerSessionClientSecret
        is PaymentSheet.CustomerAccessType.LegacyCustomerEphemeralKey -> null
    }

private val PaymentSheet.CustomerConfiguration.legacyCustomerEphemeralKey: String?
    get() = when (accessType) {
        is PaymentSheet.CustomerAccessType.CustomerSession -> null
        is PaymentSheet.CustomerAccessType.LegacyCustomerEphemeralKey -> accessType.ephemeralKeySecret
    }

private fun ElementsSessionParams.DeferredIntentType.toStripeIntent(options: ApiRequest.Options): StripeIntent {
    val deferredIntentParams = this.deferredIntentParams
    val now = Calendar.getInstance().timeInMillis
    val requestedPaymentMethodTypes = deferredIntentParams.requestedPaymentMethodTypes
    return when (val deferredIntentMode = deferredIntentParams.mode) {
        is DeferredIntentParams.Mode.Payment -> PaymentIntent(
            id = deferredIntentParams.paymentMethodConfigurationId,
            paymentMethodTypes = requestedPaymentMethodTypes,
            amount = deferredIntentMode.amount,
            clientSecret = this.clientSecret,
            countryCode = null,
            created = now,
            currency = deferredIntentParams.mode.currency,
            isLiveMode = options.apiKeyIsLiveMode,
            unactivatedPaymentMethods = emptyList(),
            paymentMethodOptionsJsonString = deferredIntentMode.paymentMethodOptionsJsonString,
            automaticPaymentMethodsEnabled = requestedPaymentMethodTypes.isEmpty(),
        )
        is DeferredIntentParams.Mode.Setup -> SetupIntent(
            id = deferredIntentParams.paymentMethodConfigurationId,
            cancellationReason = null,
            countryCode = null,
            clientSecret = this.clientSecret,
            description = null,
            created = now,
            isLiveMode = options.apiKeyIsLiveMode,
            linkFundingSources = emptyList(),
            nextActionData = null,
            paymentMethodId = null,
            paymentMethodTypes = requestedPaymentMethodTypes,
            status = null,
            unactivatedPaymentMethods = emptyList(),
            usage = null,
            automaticPaymentMethodsEnabled = requestedPaymentMethodTypes.isEmpty(),
        )
    }
}

private inline fun <T> Result<T>.getResultOrElse(
    transform: (Throwable) -> Result<T>,
): Result<T> {
    return exceptionOrNull()?.let(transform) ?: this
}

private val DeferredIntentParams.requestedPaymentMethodTypes: List<String>
    get() = paymentMethodTypes.ifEmpty { allowedPaymentMethodTypes }

/**
 * Tells the backend whether the merchant creates payment methods manually, matching Stripe.js. Only
 * ConfirmationToken integrations are known not to (the token carries options such as the BLIK code
 * through to confirmation). Everything else is left unknown so the backend keeps its existing behavior.
 */
private fun IntegrationMetadata?.paymentMethodCreationManual(): Boolean? {
    return when (this) {
        is IntegrationMetadata.DeferredIntent.WithConfirmationToken -> false
        else -> null
    }
}
