package com.stripe.android.lpmfoundations.paymentmethod

import android.os.Parcelable
import com.stripe.android.CardBrandFilter
import com.stripe.android.CardFundingFilter
import com.stripe.android.common.configuration.ConfigurationDefaults
import com.stripe.android.common.model.CommonConfiguration
import com.stripe.android.core.ApiConfiguration
import com.stripe.android.core.utils.FeatureFlags.disableNfcScanning
import com.stripe.android.core.version.StripeSdkVersion
import com.stripe.android.customersheet.CustomerSheet
import com.stripe.android.link.model.LinkAccount
import com.stripe.android.model.ClientAttributionMetadata
import com.stripe.android.model.ElementsSession
import com.stripe.android.model.ElementsSession.Flag.ELEMENTS_MOBILE_FORCE_SETUP_FUTURE_USE_BEHAVIOR_AND_NEW_MANDATE_TEXT
import com.stripe.android.model.LinkBrand
import com.stripe.android.model.LinkMode
import com.stripe.android.model.PassiveCaptchaParams
import com.stripe.android.model.PaymentIntent
import com.stripe.android.model.PaymentMethod
import com.stripe.android.model.PaymentMethodCode
import com.stripe.android.model.SetupIntent
import com.stripe.android.model.StripeIntent
import com.stripe.android.paymentelement.confirmation.utils.sellerBusinessName
import com.stripe.android.payments.financialconnections.FinancialConnectionsAvailability
import com.stripe.android.payments.financialconnections.GetFinancialConnectionsAvailability
import com.stripe.android.paymentsheet.PaymentSheet
import com.stripe.android.paymentsheet.addresselement.AddressDetails
import com.stripe.android.paymentsheet.model.MobileSession
import com.stripe.android.paymentsheet.model.PaymentMethodIncentive
import com.stripe.android.paymentsheet.model.PaymentSelection
import com.stripe.android.paymentsheet.model.toPaymentMethodIncentive
import com.stripe.android.paymentsheet.state.LinkDisabledState
import com.stripe.android.paymentsheet.state.LinkState
import com.stripe.android.paymentsheet.state.LinkStateResult
import com.stripe.android.paymentsheet.state.PaymentElementLoader
import com.stripe.android.paymentsheet.stripebalance.StripeBalanceFinancialAccounts
import com.stripe.android.ui.core.Amount
import com.stripe.android.ui.core.cbc.CardBrandChoiceEligibility
import com.stripe.android.ui.core.elements.ExternalPaymentMethodSpec
import kotlinx.parcelize.IgnoredOnParcel
import kotlinx.parcelize.Parcelize

internal const val IS_PAYMENT_METHOD_SET_AS_DEFAULT_ENABLED_DEFAULT_VALUE = false

/**
 * The metadata we need to determine what payment methods are supported, as well as being able to display them.
 * The purpose of this is to be able to easily plumb this information into the locations it’s needed.
 */
@Parcelize
internal data class PaymentMethodMetadata(
    val stripeIntent: StripeIntent,
    val billingDetailsCollectionConfiguration: PaymentSheet.BillingDetailsCollectionConfiguration,
    val allowsDelayedPaymentMethods: Boolean,
    val allowsLinkInSavedPaymentMethods: Boolean,
    val availableWallets: List<WalletType>,
    val paymentMethodOrder: List<String>,
    val cbcEligibility: CardBrandChoiceEligibility,
    val merchantName: String,
    val merchantCountry: String?,
    val sellerBusinessName: String?,
    val defaultBillingDetails: PaymentSheet.BillingDetails?,
    val shippingDetails: AddressDetails?,
    val displayableCustomPaymentMethods: List<DisplayableCustomPaymentMethod>,
    val externalPaymentMethodSpecs: List<ExternalPaymentMethodSpec>,
    val customerMetadata: CustomerMetadata?,
    val isGooglePayReady: Boolean,
    val linkConfiguration: PaymentSheet.LinkConfiguration,
    val linkMode: LinkMode?,
    private val linkBrand: LinkBrand,
    val linkStateResult: LinkStateResult?,
    val isInstantDebitsOnboardingEnabled: Boolean,
    val paymentMethodIncentive: PaymentMethodIncentive?,
    val financialConnectionsAvailability: FinancialConnectionsAvailability?,
    val cardBrandFilter: CardBrandFilter,
    val cardFundingFilter: CardFundingFilter,
    val termsDisplay: Map<PaymentMethod.Type, PaymentSheet.TermsDisplay>,
    val forceSetupFutureUseBehaviorAndNewMandate: Boolean,
    val passiveCaptchaParams: PassiveCaptchaParams?,
    val openCardScanAutomatically: Boolean,
    val clientAttributionMetadata: ClientAttributionMetadata,
    val attestOnIntentConfirmation: Boolean,
    val appearance: PaymentSheet.Appearance,
    val onBehalfOf: String?,
    val integrationMetadata: IntegrationMetadata,
    val analyticsMetadata: AnalyticsMetadata,
    val experimentsData: ElementsSession.ExperimentsData?,
    val isTapToAddSupported: Boolean,
    val isStripeCardScanAllowed: Boolean,
    val isGoogleCardScanAllowed: Boolean,
    val enableMlKitCardScan: Boolean,
    val isNfcScanningEnabled: Boolean,
    val preferNfcOverCameraScan: Boolean,
    val elementsSessionId: String? = null,
    val disableSsdOcrCardScan: Boolean,
    val cardArts: List<PaymentMethod.Card.CardArt>,
    val shouldUseAutocompleteProxyEndpoints: Boolean,
    val paymentMethodLayout: PaymentSheet.PaymentMethodLayout,
    val apiConfiguration: ApiConfiguration.State,
    /** The buyer's financial accounts, or `null` if Stripe balance isn't offered. */
    val stripeBalanceFinancialAccounts: StripeBalanceFinancialAccounts?,
    val mobileSession: MobileSession.Session?,
) : Parcelable {

    val saveConsent: PaymentMethodSaveConsentBehavior?
        get() = checkoutSessionResponse?.saveConsent ?: customerMetadata?.saveConsent

    val requiresBillingAddressForAutomaticTax: Boolean
        get() = checkoutSessionResponse?.collectsTaxFromBillingAddress == true

    @IgnoredOnParcel
    val linkState: LinkState? =
        when (val result = linkStateResult) {
            is LinkState -> result
            is LinkDisabledState, null -> null
        }

    /**
     * Canonical source of truth for whether the Link button/row should be rendered in the
     * payment element UI. Link may remain functionally enabled ([linkState] non-null) even when
     * [PaymentSheet.LinkConfiguration.Display.WalletButtonHidden] is configured. In that case,
     * the button is still shown if the load-time lookup found an existing Link user.
     */
    val shouldShowLinkButton: Boolean
        get() = linkButtonAvailability(requiresShippingAddress = false) is LinkButtonAvailability.Available

    /**
     * Returns the consumer's LinkBrand if logged in, otherwise falls back to the metadata's brand.
     */
    internal fun effectiveLinkBrand(account: LinkAccount?): LinkBrand {
        return account?.linkBrand ?: linkBrand
    }

    fun hasIntentToSetup(code: PaymentMethodCode): Boolean {
        return when (stripeIntent) {
            is PaymentIntent -> stripeIntent.isSetupFutureUsageSet(code)
            is SetupIntent -> true
        }
    }

    fun mandateAllowed(paymentMethodType: PaymentMethod.Type?): Boolean {
        return termsDisplay[paymentMethodType] != PaymentSheet.TermsDisplay.NEVER
    }

    fun termsDisplayForCode(paymentMethodCode: String): PaymentSheet.TermsDisplay {
        val paymentMethodDefinition = PaymentMethodRegistry.definitionsByCode[paymentMethodCode]
        return termsDisplayForType(paymentMethodDefinition?.type)
    }

    fun termsDisplayForType(paymentMethodType: PaymentMethod.Type?): PaymentSheet.TermsDisplay {
        return termsDisplay[paymentMethodType] ?: PaymentSheet.TermsDisplay.AUTOMATIC
    }

    /**
     * Whether confirming [paymentMethodCode] sends mandate data. A server-driven method never does, even when its
     * type has a native definition that would, because its form doesn't show the mandate.
     */
    fun requiresMandate(paymentMethodCode: String): Boolean {
        val resolver = PaymentMethodsResolver.create(this)
        return when (val method = resolver.resolve(paymentMethodCode)) {
            is ResolvedPaymentMethod.Native -> method.definition.requiresMandate(this)
            is ResolvedPaymentMethod.ServerDriven,
            is ResolvedPaymentMethod.External,
            is ResolvedPaymentMethod.Custom -> false
            null -> {
                PaymentMethodRegistry.definitionsByCode[paymentMethodCode]?.requiresMandate(this) ?: false
            }
        }
    }

    fun amount(): Amount? {
        if (stripeIntent is PaymentIntent) {
            return Amount(
                requireNotNull(stripeIntent.amount),
                requireNotNull(stripeIntent.currency)
            )
        }
        return null
    }

    fun isExternalPaymentMethod(code: String): Boolean = externalPaymentMethodSpecs.any { it.type == code }

    fun isCustomPaymentMethod(code: String): Boolean = displayableCustomPaymentMethods.any { it.id == code }

    internal fun additionalPaymentMethodForCode(code: String): ResolvedPaymentMethod? =
        externalPaymentMethodSpecs.firstOrNull { it.type == code }?.let(ResolvedPaymentMethod::External)
            ?: displayableCustomPaymentMethods.firstOrNull { it.id == code }
                ?.let(ResolvedPaymentMethod::Custom)

    fun allowRedisplay(
        customerRequestedSave: PaymentSelection.CustomerRequestedSave,
        code: PaymentMethodCode
    ): PaymentMethod.AllowRedisplay {
        val isSettingUp = hasIntentToSetup(code) || forceSetupFutureUseBehaviorAndNewMandate
        return saveConsent?.allowRedisplay(
            isSetupIntent = isSettingUp,
            customerRequestedSave = customerRequestedSave,
        ) ?: PaymentMethod.AllowRedisplay.UNSPECIFIED
    }

    internal companion object {
        @Suppress("LongMethod")
        internal fun createForPaymentElement(
            elementsSession: ElementsSession,
            configuration: CommonConfiguration,
            externalPaymentMethodSpecs: List<ExternalPaymentMethodSpec>,
            isGooglePayReady: Boolean,
            linkStateResult: LinkStateResult?,
            customerMetadata: CustomerMetadata?,
            initializationMode: PaymentElementLoader.InitializationMode,
            clientAttributionMetadata: ClientAttributionMetadata,
            integrationMetadata: IntegrationMetadata,
            analyticsMetadata: AnalyticsMetadata,
            isTapToAddAvailable: Boolean,
            paymentMethodLayout: PaymentSheet.PaymentMethodLayout,
            apiConfiguration: ApiConfiguration.State,
            stripeBalanceFinancialAccounts: StripeBalanceFinancialAccounts?,
        ): PaymentMethodMetadata {
            val linkSettings = elementsSession.linkSettings
            val cardArts = elementsSession.customer?.paymentMethods?.mapNotNull { it.card?.cardArt }.orEmpty()
            return PaymentMethodMetadata(
                stripeIntent = elementsSession.stripeIntent,
                billingDetailsCollectionConfiguration = configuration.billingDetailsCollectionConfiguration,
                allowsDelayedPaymentMethods = configuration.allowsDelayedPaymentMethods,
                allowsLinkInSavedPaymentMethods = elementsSession.enableLinkInSpm,
                availableWallets = WalletType.listFrom(
                    elementsSession = elementsSession,
                    isGooglePayReady = isGooglePayReady,
                    linkState = linkStateResult as? LinkState,
                ),
                paymentMethodOrder = configuration.paymentMethodOrder,
                cbcEligibility = CardBrandChoiceEligibility.create(
                    isEligible = elementsSession.cardBrandChoice?.eligible ?: false,
                    preferredNetworks = configuration.preferredNetworks,
                ),
                merchantName = configuration.merchantDisplayName,
                merchantCountry = elementsSession.merchantCountry,
                sellerBusinessName = initializationMode.sellerBusinessName,
                defaultBillingDetails = configuration.defaultBillingDetails,
                shippingDetails = configuration.shippingDetails,
                customerMetadata = customerMetadata,
                externalPaymentMethodSpecs = externalPaymentMethodSpecs,
                linkConfiguration = configuration.link,
                linkMode = linkSettings?.linkMode,
                linkBrand = elementsSession.linkBrand,
                linkStateResult = linkStateResult,
                isInstantDebitsOnboardingEnabled = linkSettings
                    ?.linkSupportedPaymentMethodsOnboardingEnabled
                    ?.contains("INSTANT_DEBITS") == true,
                paymentMethodIncentive = linkSettings?.linkConsumerIncentive?.toPaymentMethodIncentive(),
                isGooglePayReady = isGooglePayReady,
                displayableCustomPaymentMethods = elementsSession.toDisplayableCustomPaymentMethods(configuration),
                cardBrandFilter = PaymentSheetCardBrandFilter(configuration.cardBrandAcceptance),
                cardFundingFilter = PaymentSheetCardFundingFilter(
                    allowedCardFundingTypes = configuration.allowedCardFundingTypes(
                        enabled = elementsSession.enableCardFundFiltering
                    )
                ),
                financialConnectionsAvailability = GetFinancialConnectionsAvailability(elementsSession),
                termsDisplay = configuration.termsDisplay,
                forceSetupFutureUseBehaviorAndNewMandate = elementsSession
                    .flags[ELEMENTS_MOBILE_FORCE_SETUP_FUTURE_USE_BEHAVIOR_AND_NEW_MANDATE_TEXT] == true,
                passiveCaptchaParams = elementsSession.passiveCaptchaParams,
                openCardScanAutomatically = configuration.opensCardScannerAutomatically,
                clientAttributionMetadata = clientAttributionMetadata,
                attestOnIntentConfirmation = elementsSession.enableAttestationOnIntentConfirmation,
                appearance = configuration.appearance,
                onBehalfOf = elementsSession.onBehalfOf,
                integrationMetadata = integrationMetadata,
                analyticsMetadata = analyticsMetadata,
                experimentsData = elementsSession.experimentsData,
                isTapToAddSupported = isTapToAddAvailable,
                isNfcScanningEnabled = elementsSession.isNfcScanningEnabled && !disableNfcScanning.isEnabled,
                preferNfcOverCameraScan = elementsSession.preferNfcOverCameraScan,
                isStripeCardScanAllowed = elementsSession.isStripeCardScanAllowed,
                isGoogleCardScanAllowed = elementsSession.isGoogleCardScanAllowed,
                enableMlKitCardScan = elementsSession.enableMlKitCardScan,
                elementsSessionId = elementsSession.elementsSessionId,
                disableSsdOcrCardScan = elementsSession.disableSsdOcrCardScan,
                cardArts = cardArts,
                shouldUseAutocompleteProxyEndpoints = elementsSession.shouldUseAutocompleteProxyEndpoints,
                paymentMethodLayout = paymentMethodLayout,
                apiConfiguration = apiConfiguration,
                stripeBalanceFinancialAccounts = stripeBalanceFinancialAccounts,
                mobileSession = elementsSession.mobileSession,
            )
        }

        @Suppress("LongMethod")
        internal fun createForCustomerSheet(
            elementsSession: ElementsSession,
            configuration: CustomerSheet.Configuration,
            isGooglePayReady: Boolean,
            customerMetadata: CustomerMetadata,
            integrationMetadata: IntegrationMetadata.CustomerSheet,
            apiConfiguration: ApiConfiguration.State,
        ): PaymentMethodMetadata {
            return PaymentMethodMetadata(
                stripeIntent = elementsSession.stripeIntent,
                billingDetailsCollectionConfiguration = configuration.billingDetailsCollectionConfiguration,
                allowsDelayedPaymentMethods = true,
                allowsLinkInSavedPaymentMethods = false,
                availableWallets = WalletType.listFrom(
                    elementsSession = elementsSession,
                    isGooglePayReady = isGooglePayReady,
                    linkState = null,
                ),
                paymentMethodOrder = configuration.paymentMethodOrder,
                cbcEligibility = CardBrandChoiceEligibility.create(
                    isEligible = elementsSession.cardBrandChoice?.eligible ?: false,
                    preferredNetworks = configuration.preferredNetworks,
                ),
                merchantName = configuration.merchantDisplayName,
                merchantCountry = elementsSession.merchantCountry,
                sellerBusinessName = null,
                defaultBillingDetails = configuration.defaultBillingDetails,
                shippingDetails = null,
                customerMetadata = customerMetadata,
                isGooglePayReady = isGooglePayReady,
                linkConfiguration = PaymentSheet.LinkConfiguration(),
                linkMode = elementsSession.linkSettings?.linkMode,
                linkBrand = elementsSession.linkBrand,
                linkStateResult = null,
                isInstantDebitsOnboardingEnabled = false,
                paymentMethodIncentive = null,
                externalPaymentMethodSpecs = emptyList(),
                displayableCustomPaymentMethods = emptyList(),
                cardBrandFilter = PaymentSheetCardBrandFilter(configuration.cardBrandAcceptance),
                cardFundingFilter = PaymentSheetCardFundingFilter(ConfigurationDefaults.allowedCardFundingTypes),
                financialConnectionsAvailability = GetFinancialConnectionsAvailability(elementsSession),
                termsDisplay = emptyMap(),
                forceSetupFutureUseBehaviorAndNewMandate = elementsSession
                    .flags[ELEMENTS_MOBILE_FORCE_SETUP_FUTURE_USE_BEHAVIOR_AND_NEW_MANDATE_TEXT] == true,
                passiveCaptchaParams = elementsSession.passiveCaptchaParams,
                openCardScanAutomatically = configuration.opensCardScannerAutomatically,
                clientAttributionMetadata = ClientAttributionMetadata.Elements(
                    elementsSessionConfigId = elementsSession.elementsSessionConfigId,
                    paymentMethodSelectionFlow = null,
                    paymentIntentCreationFlow = null,
                    stripeSdkVersion = StripeSdkVersion.VERSION_NAME,
                ),
                attestOnIntentConfirmation = elementsSession.enableAttestationOnIntentConfirmation,
                appearance = configuration.appearance,
                onBehalfOf = elementsSession.onBehalfOf,
                integrationMetadata = integrationMetadata,
                analyticsMetadata = AnalyticsMetadata(emptyMap()), // This is unused in customer sheet.
                isTapToAddSupported = false, // This is unused in customer sheet.
                experimentsData = elementsSession.experimentsData,
                isStripeCardScanAllowed = elementsSession.isStripeCardScanAllowed,
                isGoogleCardScanAllowed = elementsSession.isGoogleCardScanAllowed,
                isNfcScanningEnabled = false,
                preferNfcOverCameraScan = false,
                enableMlKitCardScan = elementsSession.enableMlKitCardScan,
                elementsSessionId = elementsSession.elementsSessionId,
                disableSsdOcrCardScan = elementsSession.disableSsdOcrCardScan,
                cardArts = elementsSession.customer?.paymentMethods?.mapNotNull { it.card?.cardArt }.orEmpty(),
                shouldUseAutocompleteProxyEndpoints = elementsSession.shouldUseAutocompleteProxyEndpoints,
                paymentMethodLayout = PaymentSheet.PaymentMethodLayout.Horizontal,
                apiConfiguration = apiConfiguration,
                // CustomerSheet doesn't offer Stripe balance
                stripeBalanceFinancialAccounts = null,
                mobileSession = elementsSession.mobileSession,
            )
        }
    }
}

internal fun PaymentMethodMetadata?.defaultAnalyticsParams(): Map<String, Any> {
    return if (this != null) {
        analyticsMetadata.paramsMap +
            ("payment_method_orientation" to paymentMethodOrientation().name.lowercase())
    } else {
        emptyMap()
    }
}
