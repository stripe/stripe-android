package com.stripe.android.paymentsheet.state

import android.content.Context
import androidx.appcompat.app.AppCompatDelegate
import com.stripe.android.common.model.CommonConfiguration
import com.stripe.android.core.ApiConfiguration
import com.stripe.android.core.utils.FeatureFlags
import com.stripe.android.lpmfoundations.paymentmethod.IntegrationMetadata
import com.stripe.android.model.ElementsSession
import com.stripe.android.payments.financialconnections.DefaultIsFinancialConnectionsAvailable
import com.stripe.android.paymentsheet.model.SavedSelection
import com.stripe.android.paymentsheet.model.toMobileSessionConfig
import com.stripe.android.paymentsheet.repositories.ElementsSessionRepository
import javax.inject.Inject

/**
 * Extracts session data from the [CheckoutSessionResponse] already loaded during
 * [CheckoutElementsController.configure].
 *
 * The checkout session init response contains the elements session and customer data.
 */
internal class CheckoutSessionLoader @Inject constructor() {
    operator fun invoke(
        initializationMode: PaymentElementLoader.InitializationMode.CheckoutSession,
    ): ElementsSession {
        return initializationMode.checkoutSessionResponse.elementsSession
            ?: throw IllegalStateException("CheckoutSession init response missing elements_session")
    }
}

/**
 * Loads session data via [ElementsSessionRepository] for standard (non-checkout) flows.
 */
internal fun interface ElementsSessionLoader {
    suspend operator fun invoke(
        initializationMode: PaymentElementLoader.InitializationMode,
        integrationMetadata: IntegrationMetadata,
        configuration: CommonConfiguration,
        savedPaymentMethodSelection: SavedSelection.PaymentMethod?,
        apiConfiguration: ApiConfiguration.State,
    ): ElementsSession
}

internal class DefaultElementsSessionLoader @Inject constructor(
    private val elementsSessionRepository: ElementsSessionRepository,
    private val context: Context,
) : ElementsSessionLoader {
    override suspend fun invoke(
        initializationMode: PaymentElementLoader.InitializationMode,
        integrationMetadata: IntegrationMetadata,
        configuration: CommonConfiguration,
        savedPaymentMethodSelection: SavedSelection.PaymentMethod?,
        apiConfiguration: ApiConfiguration.State,
    ): ElementsSession {
        val mobileSessionConfig = if (configuration.useRemoteMobileSession) {
            val locale = AppCompatDelegate.getApplicationLocales()[0] ?: context.resources.configuration.locales[0]
            configuration.toMobileSessionConfig(
                hasFinancialConnectionsSdk = DefaultIsFinancialConnectionsAvailable() &&
                    !FeatureFlags.financialConnectionsFullSdkUnavailable.isEnabled,
                displayLanguage = locale.toLanguageTag()
            )
        } else {
            null
        }

        return elementsSessionRepository.get(
            initializationMode = initializationMode,
            customer = configuration.customer,
            externalPaymentMethods = configuration.externalPaymentMethods,
            customPaymentMethods = configuration.customPaymentMethods,
            savedPaymentMethodSelectionId = savedPaymentMethodSelection?.id,
            countryOverride = configuration.userOverrideCountry,
            apiConfiguration = apiConfiguration,
            mobileSessionConfig = mobileSessionConfig,
            linkDisallowedFundingSourceCreation = configuration.link.disallowFundingSourceCreation,
            integrationMetadata = integrationMetadata,
        ).getOrThrow()
    }
}
