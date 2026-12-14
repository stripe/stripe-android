package com.stripe.android.utils

import com.stripe.android.core.ApiConfiguration
import com.stripe.android.lpmfoundations.paymentmethod.IntegrationMetadata
import com.stripe.android.model.ElementsSession
import com.stripe.android.model.PassiveCaptchaParams
import com.stripe.android.model.StripeIntent
import com.stripe.android.paymentsheet.PaymentSheet
import com.stripe.android.paymentsheet.model.MobileSession
import com.stripe.android.paymentsheet.repositories.ElementsSessionRepository
import com.stripe.android.paymentsheet.state.PaymentElementLoader

internal class FakeElementsSessionRepository(
    private val stripeIntent: StripeIntent,
    private val error: Throwable?,
    private val sessionsError: Throwable? = null,
    private val linkSettings: ElementsSession.LinkSettings?,
    private val sessionsCustomer: ElementsSession.Customer? = null,
    private val isGooglePayEnabled: Boolean = true,
    private val customPaymentMethods: List<ElementsSession.CustomPaymentMethod> = emptyList(),
    private val cardBrandChoice: ElementsSession.CardBrandChoice? = null,
    private val externalPaymentMethodData: String? = null,
    private val passiveCaptchaParams: PassiveCaptchaParams? = null,
    private val flags: Map<ElementsSession.Flag, Boolean> = mapOf(
        ElementsSession.Flag.ELEMENTS_ENABLE_PASSIVE_CAPTCHA to true,
        ElementsSession.Flag.ELEMENTS_MOBILE_ANDROID_TAP_TO_ADD_ENABLED to true,
    ),
    private val experimentsData: ElementsSession.ExperimentsData? = null,
) : ElementsSessionRepository {
    data class Params(
        val initializationMode: PaymentElementLoader.InitializationMode,
        val customer: PaymentSheet.CustomerConfiguration?,
        val customPaymentMethods: List<PaymentSheet.CustomPaymentMethod>,
        val externalPaymentMethods: List<String>,
        val savedPaymentMethodSelectionId: String?,
        val userOverrideCountry: String?,
        val linkDisallowedFundingSourceCreation: Set<String>,
        val apiConfiguration: ApiConfiguration.State,
        val mobileSessionConfig: MobileSession.Config?,
        val integrationMetadata: IntegrationMetadata? = null,
    )

    var lastParams: Params? = null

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
        lastParams = Params(
            initializationMode = initializationMode,
            customer = customer,
            externalPaymentMethods = externalPaymentMethods,
            customPaymentMethods = customPaymentMethods,
            savedPaymentMethodSelectionId = savedPaymentMethodSelectionId,
            userOverrideCountry = countryOverride,
            linkDisallowedFundingSourceCreation = linkDisallowedFundingSourceCreation,
            apiConfiguration = apiConfiguration,
            mobileSessionConfig = mobileSessionConfig,
            integrationMetadata = integrationMetadata,
        )
        return if (error != null) {
            Result.failure(error)
        } else {
            Result.success(
                ElementsSession(
                    mobileSession = null,
                    linkSettings = linkSettings,
                    stripeIntent = stripeIntent,
                    merchantCountry = null,
                    isGooglePayEnabled = isGooglePayEnabled,
                    sessionsError = sessionsError,
                    externalPaymentMethodData = externalPaymentMethodData,
                    customer = sessionsCustomer,
                    cardBrandChoice = cardBrandChoice,
                    customPaymentMethods = this.customPaymentMethods,
                    elementsSessionId = DEFAULT_ELEMENTS_SESSION_ID,
                    flags = this.flags,
                    orderedPaymentMethodTypesAndWallets = stripeIntent.paymentMethodTypes,
                    experimentsData = experimentsData,
                    passiveCaptcha = passiveCaptchaParams,
                    merchantLogoUrl = null,
                    elementsSessionConfigId = DEFAULT_ELEMENTS_SESSION_CONFIG_ID,
                    accountId = "acct_1SGP1sPvdtoA7EjP",
                    merchantId = "acct_1SGP1sPvdtoA7EjP",
                )
            )
        }
    }

    companion object {
        const val DEFAULT_ELEMENTS_SESSION_ID = "session_1234"
        const val DEFAULT_ELEMENTS_SESSION_CONFIG_ID = "config_1234"
    }
}
