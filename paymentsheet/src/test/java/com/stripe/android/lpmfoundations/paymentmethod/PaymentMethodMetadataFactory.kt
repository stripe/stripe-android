package com.stripe.android.lpmfoundations.paymentmethod

import com.stripe.android.CardBrandFilter
import com.stripe.android.CardFundingFilter
import com.stripe.android.DefaultCardBrandFilter
import com.stripe.android.DefaultCardFundingFilter
import com.stripe.android.common.model.PaymentMethodRemovePermission
import com.stripe.android.core.ApiConfiguration
import com.stripe.android.model.ClientAttributionMetadata
import com.stripe.android.model.ElementsSession
import com.stripe.android.model.LinkBrand
import com.stripe.android.model.LinkMode
import com.stripe.android.model.PassiveCaptchaParams
import com.stripe.android.model.PaymentIntent
import com.stripe.android.model.PaymentIntentFixtures
import com.stripe.android.model.PaymentMethod
import com.stripe.android.model.SetupIntent
import com.stripe.android.model.StripeIntent
import com.stripe.android.payments.financialconnections.FinancialConnectionsAvailability
import com.stripe.android.paymentsheet.PaymentSheet
import com.stripe.android.paymentsheet.PaymentSheetFixtures
import com.stripe.android.paymentsheet.addresselement.AddressDetails
import com.stripe.android.paymentsheet.model.MobileSession
import com.stripe.android.paymentsheet.model.PaymentMethodIncentive
import com.stripe.android.paymentsheet.state.LinkStateResult
import com.stripe.android.paymentsheet.stripebalance.StripeBalanceFinancialAccounts
import com.stripe.android.ui.core.cbc.CardBrandChoiceEligibility
import com.stripe.android.ui.core.elements.ExternalPaymentMethodSpec

internal object PaymentMethodMetadataFactory {
    @Suppress("LongMethod")
    fun create(
        stripeIntent: StripeIntent = PaymentIntentFixtures.PI_REQUIRES_PAYMENT_METHOD,
        billingDetailsCollectionConfiguration: PaymentSheet.BillingDetailsCollectionConfiguration =
            PaymentSheet.BillingDetailsCollectionConfiguration(),
        allowsDelayedPaymentMethods: Boolean = true,
        allowsLinkInSavedPaymentMethods: Boolean = false,
        availableWallets: List<WalletType> = listOf(WalletType.GooglePay),
        paymentMethodOrder: List<String> = emptyList(),
        shippingDetails: AddressDetails? = null,
        cbcEligibility: CardBrandChoiceEligibility = CardBrandChoiceEligibility.Ineligible,
        hasCustomerConfiguration: Boolean = false,
        externalPaymentMethodSpecs: List<ExternalPaymentMethodSpec> = emptyList(),
        displayableCustomPaymentMethods: List<DisplayableCustomPaymentMethod> = emptyList(),
        isGooglePayReady: Boolean = false,
        linkConfiguration: PaymentSheet.LinkConfiguration = PaymentSheet.LinkConfiguration(),
        linkMode: LinkMode? = LinkMode.LinkPaymentMethod,
        linkBrand: LinkBrand = LinkBrand.Link,
        linkState: LinkStateResult? = null,
        isInstantDebitsOnboardingEnabled: Boolean = false,
        cardBrandFilter: CardBrandFilter = DefaultCardBrandFilter,
        cardFundingFilter: CardFundingFilter = DefaultCardFundingFilter,
        defaultBillingDetails: PaymentSheet.BillingDetails = PaymentSheet.BillingDetails(),
        paymentMethodIncentive: PaymentMethodIncentive? = null,
        isPaymentMethodSetAsDefaultEnabled: Boolean = IS_PAYMENT_METHOD_SET_AS_DEFAULT_ENABLED_DEFAULT_VALUE,
        financialConnectionsAvailability: FinancialConnectionsAvailability? = FinancialConnectionsAvailability.Lite,
        removePaymentMethod: PaymentMethodRemovePermission =
            PaymentMethodRemovePermission.Full,
        saveConsent: PaymentMethodSaveConsentBehavior =
            PaymentMethodSaveConsentBehavior.Legacy,
        canRemoveLastPaymentMethod: Boolean = true,
        canUpdateCardExpiryAndBillingDetails: Boolean = false,
        customerEphemeralKeySecret: String = "ek_123",
        customerSessionClientSecret: String? = null,
        termsDisplay: Map<PaymentMethod.Type, PaymentSheet.TermsDisplay> = emptyMap(),
        forceSetupFutureUseBehaviorAndNewMandate: Boolean = false,
        passiveCaptchaParams: PassiveCaptchaParams? = null,
        openCardScanAutomatically: Boolean = false,
        clientAttributionMetadata: ClientAttributionMetadata? = null,
        attestOnIntentConfirmation: Boolean = false,
        appearance: PaymentSheet.Appearance = PaymentSheet.Appearance(),
        onBehalfOf: String? = null,
        integrationMetadata: IntegrationMetadata = stripeIntent.integrationMetadata(),
        sellerBusinessName: String? = null,
        analyticsMetadata: AnalyticsMetadata = AnalyticsMetadata(emptyMap()),
        isTapToAddSupported: Boolean = false,
        isNfcScanningEnabled: Boolean = false,
        preferNfcOverCameraScan: Boolean = false,
        experimentsData: ElementsSession.ExperimentsData? = null,
        isStripeCardScanAllowed: Boolean = false,
        enableMlKitCardScan: Boolean = false,
        elementsSessionId: String? = null,
        disableSsdOcrCardScan: Boolean = false,
        cardArts: List<PaymentMethod.Card.CardArt> = emptyList(),
        shouldUseAutocompleteProxyEndpoints: Boolean = false,
        paymentMethodLayout: PaymentSheet.PaymentMethodLayout = PaymentSheet.PaymentMethodLayout.Horizontal,
        apiConfiguration: ApiConfiguration.State = PaymentMethodMetadataFixtures.DEFAULT_API_CONFIG,
        stripeBalanceFinancialAccounts: StripeBalanceFinancialAccounts? = null,
        mobileSession: MobileSession.Session? = null,
    ): PaymentMethodMetadata {
        return PaymentMethodMetadata(
            stripeIntent = stripeIntent,
            billingDetailsCollectionConfiguration = billingDetailsCollectionConfiguration,
            allowsDelayedPaymentMethods = allowsDelayedPaymentMethods,
            allowsLinkInSavedPaymentMethods = allowsLinkInSavedPaymentMethods,
            availableWallets = availableWallets,
            paymentMethodOrder = paymentMethodOrder,
            cbcEligibility = cbcEligibility,
            merchantName = PaymentSheetFixtures.MERCHANT_DISPLAY_NAME,
            merchantCountry = null,
            sellerBusinessName = sellerBusinessName,
            defaultBillingDetails = defaultBillingDetails,
            shippingDetails = shippingDetails,
            customerMetadata = if (hasCustomerConfiguration) {
                if (customerSessionClientSecret != null) {
                    CustomerMetadata.CustomerSession(
                        id = "cus_123",
                        ephemeralKeySecret = customerEphemeralKeySecret,
                        customerSessionClientSecret = customerSessionClientSecret,
                        isPaymentMethodSetAsDefaultEnabled = isPaymentMethodSetAsDefaultEnabled,
                        removePaymentMethod = removePaymentMethod,
                        saveConsent = saveConsent,
                        canRemoveLastPaymentMethod = canRemoveLastPaymentMethod,
                        canUpdateCardExpiryAndBillingDetails = canUpdateCardExpiryAndBillingDetails,
                    )
                } else {
                    CustomerMetadata.LegacyEphemeralKey(
                        id = "cus_123",
                        ephemeralKeySecret = customerEphemeralKeySecret,
                        isPaymentMethodSetAsDefaultEnabled = isPaymentMethodSetAsDefaultEnabled,
                        removePaymentMethod = removePaymentMethod,
                        saveConsent = saveConsent,
                        canRemoveLastPaymentMethod = canRemoveLastPaymentMethod,
                        canUpdateCardExpiryAndBillingDetails = canUpdateCardExpiryAndBillingDetails,
                    )
                }
            } else {
                null
            },
            externalPaymentMethodSpecs = externalPaymentMethodSpecs,
            displayableCustomPaymentMethods = displayableCustomPaymentMethods,
            isGooglePayReady = isGooglePayReady,
            linkConfiguration = linkConfiguration,
            linkMode = linkMode,
            linkBrand = linkBrand,
            linkStateResult = linkState,
            isInstantDebitsOnboardingEnabled = isInstantDebitsOnboardingEnabled,
            cardBrandFilter = cardBrandFilter,
            cardFundingFilter = cardFundingFilter,
            paymentMethodIncentive = paymentMethodIncentive,
            financialConnectionsAvailability = financialConnectionsAvailability,
            termsDisplay = termsDisplay,
            forceSetupFutureUseBehaviorAndNewMandate = forceSetupFutureUseBehaviorAndNewMandate,
            passiveCaptchaParams = passiveCaptchaParams,
            openCardScanAutomatically = openCardScanAutomatically,
            clientAttributionMetadata =
            clientAttributionMetadata ?: PaymentMethodMetadataFixtures.CLIENT_ATTRIBUTION_METADATA,
            attestOnIntentConfirmation = attestOnIntentConfirmation,
            appearance = appearance,
            onBehalfOf = onBehalfOf,
            integrationMetadata = integrationMetadata,
            analyticsMetadata = analyticsMetadata,
            isTapToAddSupported = isTapToAddSupported,
            isNfcScanningEnabled = isNfcScanningEnabled,
            preferNfcOverCameraScan = preferNfcOverCameraScan,
            experimentsData = experimentsData,
            isStripeCardScanAllowed = isStripeCardScanAllowed,
            isGoogleCardScanAllowed = true,
            enableMlKitCardScan = enableMlKitCardScan,
            elementsSessionId = elementsSessionId,
            disableSsdOcrCardScan = disableSsdOcrCardScan,
            cardArts = cardArts,
            shouldUseAutocompleteProxyEndpoints = shouldUseAutocompleteProxyEndpoints,
            paymentMethodLayout = paymentMethodLayout,
            apiConfiguration = apiConfiguration,
            stripeBalanceFinancialAccounts = stripeBalanceFinancialAccounts,
            mobileSession = mobileSession,
        )
    }

    fun defaultIntegrationMetadata(stripeIntent: StripeIntent): IntegrationMetadata {
        return stripeIntent.integrationMetadata()
    }

    private fun StripeIntent.integrationMetadata(): IntegrationMetadata {
        clientSecret?.let { return IntegrationMetadata.IntentFirst(it) }
        return when (this) {
            is PaymentIntent -> {
                IntegrationMetadata.DeferredIntent.WithPaymentMethod(
                    intentConfiguration = PaymentSheet.IntentConfiguration(
                        mode = PaymentSheet.IntentConfiguration.Mode.Payment(
                            amount = amount ?: 5000,
                            currency = currency ?: "usd",
                            captureMethod = PaymentSheet.IntentConfiguration.CaptureMethod.Automatic,
                        )
                    ).build()
                )
            }
            is SetupIntent -> {
                IntegrationMetadata.DeferredIntent.WithPaymentMethod(
                    intentConfiguration = PaymentSheet.IntentConfiguration(
                        mode = PaymentSheet.IntentConfiguration.Mode.Setup()
                            .currency("usd")
                    ).build()
                )
            }
        }
    }
}
