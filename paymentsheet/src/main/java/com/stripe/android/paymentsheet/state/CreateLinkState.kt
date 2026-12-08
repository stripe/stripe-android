package com.stripe.android.paymentsheet.state

import android.os.Parcelable
import com.stripe.android.CardBrandFilter
import com.stripe.android.DefaultCardBrandFilter
import com.stripe.android.common.model.CommonConfiguration
import com.stripe.android.core.ApiConfiguration
import com.stripe.android.core.utils.FeatureFlags
import com.stripe.android.link.LinkConfiguration
import com.stripe.android.link.account.LinkStore
import com.stripe.android.link.gate.LinkGate
import com.stripe.android.link.model.AccountStatus
import com.stripe.android.link.model.toLoginState
import com.stripe.android.link.ui.inline.LinkSignupMode
import com.stripe.android.lpmfoundations.isSaveForFutureUseValueChangeable
import com.stripe.android.lpmfoundations.paymentmethod.CustomerMetadata
import com.stripe.android.lpmfoundations.paymentmethod.PaymentSheetCardBrandFilter
import com.stripe.android.lpmfoundations.paymentmethod.PaymentSheetCardFundingFilterFactory
import com.stripe.android.lpmfoundations.paymentmethod.saveConsent
import com.stripe.android.lpmfoundations.paymentmethod.toPaymentSheetSaveConsentBehavior
import com.stripe.android.model.ClientAttributionMetadata
import com.stripe.android.model.ElementsSession
import com.stripe.android.model.ElementsSession.Flag.ELEMENTS_MOBILE_FORCE_SETUP_FUTURE_USE_BEHAVIOR_AND_NEW_MANDATE_TEXT
import com.stripe.android.model.LinkDisabledReason
import com.stripe.android.model.LinkSignupDisabledReason
import com.stripe.android.model.PaymentMethod
import com.stripe.android.paymentelement.confirmation.utils.sellerBusinessName
import com.stripe.android.payments.financialconnections.GetFinancialConnectionsAvailability
import com.stripe.android.paymentsheet.PaymentSheet
import com.stripe.android.paymentsheet.addresselement.AddressDetails
import com.stripe.android.paymentsheet.state.PaymentElementLoader.InitializationMode.WalletsDisabledReason
import kotlinx.parcelize.Parcelize
import javax.inject.Inject

internal interface CreateLinkState {
    suspend operator fun invoke(
        elementsSession: ElementsSession,
        configuration: CommonConfiguration,
        initializationMode: PaymentElementLoader.InitializationMode,
        customerMetadata: CustomerMetadata?,
        clientAttributionMetadata: ClientAttributionMetadata,
        apiConfiguration: ApiConfiguration.State,
    ): LinkStateResult
}

internal sealed interface LinkSignupModeResult : Parcelable {
    val mode: LinkSignupMode?
    val availableForSavedPaymentMethods: Boolean
    val disabledReasons: List<LinkSignupDisabledReason>?

    @Parcelize
    data object AlreadyRegistered : LinkSignupModeResult {
        override val mode: LinkSignupMode? get() = null
        override val availableForSavedPaymentMethods: Boolean get() = false
        override val disabledReasons: List<LinkSignupDisabledReason>? get() = null
    }

    @Parcelize
    data class Enabled(
        override val mode: LinkSignupMode,
        override val availableForSavedPaymentMethods: Boolean,
    ) : LinkSignupModeResult {
        override val disabledReasons: List<LinkSignupDisabledReason>? get() = null
    }

    @Parcelize
    data class Disabled(override val disabledReasons: List<LinkSignupDisabledReason>) : LinkSignupModeResult {
        override val availableForSavedPaymentMethods: Boolean get() = false
        override val mode: LinkSignupMode? get() = null
    }
}

internal class DefaultCreateLinkState @Inject constructor(
    private val accountStatusProvider: LinkAccountStatusProvider,
    private val retrieveCustomerEmail: RetrieveCustomerEmail,
    private val linkStore: LinkStore,
    private val linkGateFactory: LinkGate.Factory,
    private val cardFundingFilterFactory: PaymentSheetCardFundingFilterFactory
) : CreateLinkState {

    override suspend fun invoke(
        elementsSession: ElementsSession,
        configuration: CommonConfiguration,
        initializationMode: PaymentElementLoader.InitializationMode,
        customerMetadata: CustomerMetadata?,
        clientAttributionMetadata: ClientAttributionMetadata,
        apiConfiguration: ApiConfiguration.State,
    ): LinkStateResult {
        val linkDisabledReasons = getLinkDisabledReasons(
            elementsSession = elementsSession,
            configuration = configuration,
            initializationMode = initializationMode,
        )

        val isLinkDisabled = linkDisabledReasons.isNotEmpty()
        if (isLinkDisabled) {
            return LinkDisabledState(linkDisabledReasons)
        }

        val linkConfiguration = createLinkConfigurationWithoutValidation(
            configuration = configuration,
            elementsSession = elementsSession,
            initializationMode = initializationMode,
            customerMetadata = customerMetadata,
            clientAttributionMetadata = clientAttributionMetadata,
            apiConfiguration = apiConfiguration,
        )
        val accountStatus = accountStatusProvider(linkConfiguration)
        val loginState = accountStatus.toLoginState()
        return LinkState(
            configuration = linkConfiguration,
            loginState = loginState,
            signupModeResult = getLinkSignupMode(
                accountStatus = accountStatus,
                elementsSession = elementsSession,
                linkConfiguration = linkConfiguration,
                customerMetadata = customerMetadata,
                initializationMode = initializationMode,
            )
        )
    }

    private fun getLinkDisabledReasons(
        elementsSession: ElementsSession,
        configuration: CommonConfiguration,
        initializationMode: PaymentElementLoader.InitializationMode,
    ): List<LinkDisabledReason> = buildList {
        if (!elementsSession.isLinkEnabled) {
            add(LinkDisabledReason.NotSupportedInElementsSession)
        }

        if (!configuration.link.shouldDisplay) {
            add(LinkDisabledReason.LinkConfiguration)
        }

        if (!linkGateFactory.create(elementsSession).useNativeLink) {
            addAll(
                getWebLinkDisabledReasons(
                    elementsSession = elementsSession,
                    configuration = configuration,
                    initializationMode = initializationMode,
                )
            )
        }
    }

    /**
     * Reasons that only disable web Link, because native Link supports these features.
     */
    private fun getWebLinkDisabledReasons(
        elementsSession: ElementsSession,
        configuration: CommonConfiguration,
        initializationMode: PaymentElementLoader.InitializationMode,
    ): List<LinkDisabledReason> = buildList {
        val isCardBrandFilteringRequired =
            elementsSession.linkPassthroughModeEnabled &&
                configuration.cardBrandAcceptance != PaymentSheet.CardBrandAcceptance.All
        if (isCardBrandFilteringRequired) {
            // CBF isn't currently supported in the web flow.
            add(LinkDisabledReason.CardBrandFiltering)
        }

        val collectsExtraBillingDetails = configuration.billingDetailsCollectionConfiguration.collectsAnything
        if (collectsExtraBillingDetails) {
            // Extra billing details collection isn't currently supported in the web flow.
            add(LinkDisabledReason.BillingDetailsCollection)
        }

        val requiresCheckoutSessionEmail =
            initializationMode is PaymentElementLoader.InitializationMode.CheckoutSession &&
                initializationMode.checkoutSessionResponse.customerEmail == null &&
                configuration.defaultBillingDetails?.email == null
        if (requiresCheckoutSessionEmail && elementsSession.linkPassthroughModeEnabled) {
            add(LinkDisabledReason.CheckoutSessionsRequiresEmail)
        }

        when (initializationMode.walletsDisabledReason()) {
            // Native Link can update its total when the billing address changes, but web Link can't.
            WalletsDisabledReason.AutomaticTaxBillingAddress -> add(LinkDisabledReason.AutomaticTaxBillingAddress)
            null -> Unit
        }
    }

    private fun getLinkSignupDisabledReasons(
        elementsSession: ElementsSession,
        linkConfiguration: LinkConfiguration,
    ): List<LinkSignupDisabledReason> = buildList {
        val validFundingSource = elementsSession.stripeIntent.linkFundingSources.contains(PaymentMethod.Type.Card.code)
        if (!validFundingSource) {
            add(LinkSignupDisabledReason.LinkCardNotSupported)
        }

        val availability = elementsSession.mobileSession?.paymentMethodAvailability
        val disableSignup = if (availability != null && FeatureFlags.serverPaymentMethodAvailabilityEnabled.isEnabled) {
            !availability.linkEnabled
        } else {
            elementsSession.disableLinkSignup && !elementsSession.linkSignUpOptInFeatureEnabled
        }
        if (disableSignup) {
            add(LinkSignupDisabledReason.DisabledInElementsSession)
        }

        if (elementsSession.linkSignUpOptInFeatureEnabled && linkConfiguration.customerInfo.email.isNullOrBlank()) {
            add(LinkSignupDisabledReason.SignupOptInFeatureNoEmailProvided)
        }

        if (linkStore.hasUsedLink() && elementsSession.stripeIntent.isLiveMode) {
            // In live mode, we only show the signup if the customer hasn't used Link in the merchant app before.
            // In test mode, we continue to show it to make testing easier.
            add(LinkSignupDisabledReason.LinkUsedBefore)
        }
    }

    private fun getLinkSignupMode(
        accountStatus: AccountStatus,
        elementsSession: ElementsSession,
        linkConfiguration: LinkConfiguration,
        customerMetadata: CustomerMetadata?,
        initializationMode: PaymentElementLoader.InitializationMode,
    ): LinkSignupModeResult {
        if (accountStatus != AccountStatus.SignedOut) {
            return LinkSignupModeResult.AlreadyRegistered
        }

        val disabledReasons = getLinkSignupDisabledReasons(
            elementsSession = elementsSession,
            linkConfiguration = linkConfiguration,
        )

        if (disabledReasons.isNotEmpty()) {
            return LinkSignupModeResult.Disabled(disabledReasons)
        }

        val checkoutSession = initializationMode as? PaymentElementLoader.InitializationMode.CheckoutSession
        val isSaveForFutureUseValueChangeable = isSaveForFutureUseValueChangeable(
            code = PaymentMethod.Type.Card.code,
            intent = elementsSession.stripeIntent,
            paymentMethodSaveConsentBehavior = checkoutSession?.checkoutSessionResponse?.saveConsent
                ?: customerMetadata?.saveConsent,
            hasCustomerConfiguration = customerMetadata != null || checkoutSession != null,
        )
        val signupMode = when {
            // If signup toggle enabled, we show a future usage + link combined toggle
            elementsSession.linkSignUpOptInFeatureEnabled && !linkConfiguration.customerInfo.email.isNullOrBlank() -> {
                LinkSignupMode.InsteadOfSaveForFutureUse
            }
            // If inline signup and save for future use, we show it alongside save for future use
            isSaveForFutureUseValueChangeable ->
                LinkSignupMode.AlongsideSaveForFutureUse
            // If inline signup and save for future usage is not displayed, only show link signup
            else ->
                LinkSignupMode.InsteadOfSaveForFutureUse
        }
        return LinkSignupModeResult.Enabled(
            mode = signupMode,
            availableForSavedPaymentMethods = elementsSession.isLinkInlineSignupWithSavedPaymentMethodsEnabled
        )
    }

    // Create LinkConfiguration without validating whether Link should be enabled at all.
    // Validation is done in getLinkDisabledReasons.
    private suspend fun createLinkConfigurationWithoutValidation(
        configuration: CommonConfiguration,
        elementsSession: ElementsSession,
        initializationMode: PaymentElementLoader.InitializationMode,
        customerMetadata: CustomerMetadata?,
        clientAttributionMetadata: ClientAttributionMetadata,
        apiConfiguration: ApiConfiguration.State,
    ): LinkConfiguration {
        val cardBrandFilter = getCardBrandFilter(
            elementsSession = elementsSession,
            configuration = configuration,
        )
        val shippingDetails = configuration.shippingDetails
        val customerPhone = getCustomerPhone(shippingDetails, configuration)

        val resolvedEmail = retrieveCustomerEmail(
            configuration,
            customerMetadata,
            customerEmail = elementsSession.customer?.email,
            apiConfiguration = apiConfiguration,
        )
        val customerInfo = LinkConfiguration.CustomerInfo(
            name = configuration.defaultBillingDetails?.name,
            email = resolvedEmail,
            phone = customerPhone,
            billingCountryCode = configuration.defaultBillingDetails?.address?.country,
        )
        val cardBrandChoice = getCardBrandChoice(elementsSession)

        return buildLinkConfiguration(
            configuration = configuration,
            elementsSession = elementsSession,
            initializationMode = initializationMode,
            customerInfo = customerInfo,
            cardBrandFilter = cardBrandFilter,
            cardBrandChoice = cardBrandChoice,
            shippingDetails = shippingDetails,
            clientAttributionMetadata = clientAttributionMetadata,
            apiConfiguration = apiConfiguration,
        )
    }

    private fun buildLinkConfiguration(
        configuration: CommonConfiguration,
        elementsSession: ElementsSession,
        initializationMode: PaymentElementLoader.InitializationMode,
        customerInfo: LinkConfiguration.CustomerInfo,
        cardBrandFilter: CardBrandFilter,
        cardBrandChoice: LinkConfiguration.CardBrandChoice?,
        shippingDetails: AddressDetails?,
        clientAttributionMetadata: ClientAttributionMetadata,
        apiConfiguration: ApiConfiguration.State,
    ) = LinkConfiguration(
        stripeIntent = elementsSession.stripeIntent,
        merchantName = configuration.merchantDisplayName,
        sellerBusinessName = initializationMode.sellerBusinessName,
        merchantCountryCode = elementsSession.merchantCountry,
        merchantLogoUrl = elementsSession.merchantLogoUrl,
        customerInfo = customerInfo,
        shippingDetails = shippingDetails?.takeIf { it.isCheckboxSelected == true },
        passthroughModeEnabled = elementsSession.linkPassthroughModeEnabled,
        cardBrandChoice = cardBrandChoice,
        cardBrandFilter = cardBrandFilter,
        cardFundingFilter = cardFundingFilterFactory.invoke(
            params = configuration.allowedCardFundingTypes(
                enabled = elementsSession.enableCardFundFiltering
            )
        ),
        financialConnectionsAvailability = GetFinancialConnectionsAvailability(elementsSession = elementsSession),
        flags = elementsSession.linkFlags,
        useAttestationEndpointsForLink = elementsSession.useAttestationEndpointsForLink,
        suppress2faModal = elementsSession.suppressLink2faModal,
        disableRuxInFlowController = elementsSession.disableRuxInFlowController,
        enableDisplayableDefaultValuesInEce = elementsSession.linkEnableDisplayableDefaultValuesInEce,
        linkSignUpOptInFeatureEnabled = elementsSession.linkSignUpOptInFeatureEnabled,
        linkSignUpOptInInitialValue = elementsSession.linkSignUpOptInInitialValue,
        elementsSessionId = elementsSession.elementsSessionId,
        linkMode = elementsSession.linkSettings?.linkMode,
        billingDetailsCollectionConfiguration = configuration.billingDetailsCollectionConfiguration,
        defaultBillingDetails = configuration.defaultBillingDetails,
        allowDefaultOptIn = elementsSession.allowLinkDefaultOptIn,
        collectMissingBillingDetailsForExistingPaymentMethods =
            configuration.link.collectMissingBillingDetailsForExistingPaymentMethods,
        allowUserEmailEdits = configuration.link.allowUserEmailEdits,
        allowLogOut = configuration.link.allowLogOut,
        customerId = elementsSession.customer?.session?.customerId,
        linkAppearance = configuration.linkAppearance,
        saveConsentBehavior = elementsSession.toPaymentSheetSaveConsentBehavior(),
        forceSetupFutureUseBehaviorAndNewMandate = elementsSession
            .flags[ELEMENTS_MOBILE_FORCE_SETUP_FUTURE_USE_BEHAVIOR_AND_NEW_MANDATE_TEXT] == true,
        linkSupportedPaymentMethodsOnboardingEnabled =
            elementsSession.linkSettings?.linkSupportedPaymentMethodsOnboardingEnabled.orEmpty(),
        clientAttributionMetadata = clientAttributionMetadata,
        linkBrand = elementsSession.linkBrand,
        apiConfiguration = apiConfiguration,
        shouldDisplay = configuration.link.shouldDisplay,
    )

    private fun getCardBrandChoice(elementsSession: ElementsSession): LinkConfiguration.CardBrandChoice? {
        return elementsSession.cardBrandChoice?.let { cardBrandChoice ->
            LinkConfiguration.CardBrandChoice(
                eligible = cardBrandChoice.eligible,
                preferredNetworks = cardBrandChoice.preferredNetworks,
            )
        }
    }

    private fun getCustomerPhone(
        shippingDetails: AddressDetails?,
        configuration: CommonConfiguration
    ) = if (shippingDetails?.isCheckboxSelected == true) {
        shippingDetails.phoneNumber
    } else {
        configuration.defaultBillingDetails?.phone
    }

    private fun getCardBrandFilter(
        elementsSession: ElementsSession,
        configuration: CommonConfiguration,
    ): CardBrandFilter {
        val isCardBrandFilteringRequired =
            elementsSession.linkPassthroughModeEnabled &&
                configuration.cardBrandAcceptance != PaymentSheet.CardBrandAcceptance.All

        return if (isCardBrandFilteringRequired) {
            PaymentSheetCardBrandFilter(configuration.cardBrandAcceptance)
        } else {
            DefaultCardBrandFilter
        }
    }
}
