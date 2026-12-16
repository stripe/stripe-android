package com.stripe.android.paymentsheet.state

import com.google.common.truth.Truth.assertThat
import com.stripe.android.ApiKeyFixtures
import com.stripe.android.CardBrandFilter
import com.stripe.android.CardFundingFilter
import com.stripe.android.GooglePayConfig
import com.stripe.android.LinkDisallowFundingSourceCreationPreview
import com.stripe.android.SharedPaymentTokenSessionPreview
import com.stripe.android.checkouttesting.DEFAULT_CHECKOUT_SESSION_ID
import com.stripe.android.common.analytics.experiment.DefaultPaymentMethodMessagePromotionsExperimentHandler
import com.stripe.android.common.analytics.experiment.FakePreselectLinkExperiment
import com.stripe.android.common.analytics.experiment.LogFcLiteExperiment
import com.stripe.android.common.analytics.experiment.LogLinkHoldbackExperiment
import com.stripe.android.common.analytics.experiment.PaymentMethodMessagePromotionsExperimentHandler
import com.stripe.android.common.analytics.experiment.PreselectLinkExperiment
import com.stripe.android.common.configuration.ConfigurationDefaults
import com.stripe.android.common.model.PaymentMethodRemovePermission
import com.stripe.android.common.model.asCommonConfiguration
import com.stripe.android.core.ApiConfiguration
import com.stripe.android.core.Logger
import com.stripe.android.core.exception.APIConnectionException
import com.stripe.android.core.model.CountryCode
import com.stripe.android.core.networking.LegacyAnalyticsRequestFactory
import com.stripe.android.core.strings.resolvableString
import com.stripe.android.core.utils.DurationProvider
import com.stripe.android.core.utils.FeatureFlags
import com.stripe.android.core.utils.FeatureFlags.serverPaymentMethodAvailabilityEnabled
import com.stripe.android.core.utils.UserFacingLogger
import com.stripe.android.core.version.StripeSdkVersion
import com.stripe.android.googlepaylauncher.GooglePayEnvironment
import com.stripe.android.googlepaylauncher.GooglePayRepository
import com.stripe.android.googlepaylauncher.injection.GooglePayRepositoryFactory
import com.stripe.android.isInstanceOf
import com.stripe.android.link.FakeIntegrityRequestManager
import com.stripe.android.link.LinkConfiguration
import com.stripe.android.link.account.LinkStore
import com.stripe.android.link.gate.FakeLinkGate
import com.stripe.android.link.gate.LinkGate
import com.stripe.android.link.model.AccountStatus
import com.stripe.android.link.ui.inline.LinkSignupMode.AlongsideSaveForFutureUse
import com.stripe.android.link.ui.inline.LinkSignupMode.InsteadOfSaveForFutureUse
import com.stripe.android.lpmfoundations.paymentmethod.AnalyticsMetadata
import com.stripe.android.lpmfoundations.paymentmethod.CustomerMetadata
import com.stripe.android.lpmfoundations.paymentmethod.DisplayableCustomPaymentMethod
import com.stripe.android.lpmfoundations.paymentmethod.FakePaymentMethodAvailabilityLogger
import com.stripe.android.lpmfoundations.paymentmethod.IntegrationMetadata
import com.stripe.android.lpmfoundations.paymentmethod.PaymentMethodMetadataFactory
import com.stripe.android.lpmfoundations.paymentmethod.PaymentMethodMetadataFixtures.DEFAULT_API_CONFIG
import com.stripe.android.lpmfoundations.paymentmethod.PaymentMethodOrientation
import com.stripe.android.lpmfoundations.paymentmethod.PaymentMethodSaveConsentBehavior
import com.stripe.android.lpmfoundations.paymentmethod.PaymentMethodUIResolver
import com.stripe.android.lpmfoundations.paymentmethod.PaymentMethodsResolver
import com.stripe.android.lpmfoundations.paymentmethod.PaymentSheetCardBrandFilter
import com.stripe.android.lpmfoundations.paymentmethod.PaymentSheetCardFundingFilter
import com.stripe.android.lpmfoundations.paymentmethod.paymentMethodOrientation
import com.stripe.android.model.Address
import com.stripe.android.model.ClientAttributionMetadata
import com.stripe.android.model.ElementsSession
import com.stripe.android.model.ElementsSession.ExperimentAssignment
import com.stripe.android.model.LinkBrand
import com.stripe.android.model.LinkDisabledReason
import com.stripe.android.model.LinkMode
import com.stripe.android.model.PaymentIntent.ConfirmationMethod.Manual
import com.stripe.android.model.PaymentIntentCreationFlow
import com.stripe.android.model.PaymentIntentFixtures
import com.stripe.android.model.PaymentMethod
import com.stripe.android.model.PaymentMethodFixtures
import com.stripe.android.model.PaymentMethodSelectionFlow
import com.stripe.android.model.StripeIntent
import com.stripe.android.model.StripeIntent.Status.Canceled
import com.stripe.android.model.StripeIntent.Status.Succeeded
import com.stripe.android.model.wallets.Wallet
import com.stripe.android.paymentelement.EmbeddedPaymentElement
import com.stripe.android.paymentelement.WalletButtonsPreview
import com.stripe.android.paymentelement.callbacks.PaymentElementCallbackReferences
import com.stripe.android.paymentelement.callbacks.PaymentElementCallbacks
import com.stripe.android.payments.core.analytics.ErrorReporter
import com.stripe.android.payments.financialconnections.FinancialConnectionsAvailability
import com.stripe.android.paymentsheet.CardFundingFilteringPrivatePreview
import com.stripe.android.paymentsheet.ConfigFixtures
import com.stripe.android.paymentsheet.FakePrefsRepository
import com.stripe.android.paymentsheet.PaymentSheet
import com.stripe.android.paymentsheet.PaymentSheetFixtures
import com.stripe.android.paymentsheet.PaymentSheetFixtures.MERCHANT_DISPLAY_NAME
import com.stripe.android.paymentsheet.addresselement.AddressDetails
import com.stripe.android.paymentsheet.analytics.EventReporter
import com.stripe.android.paymentsheet.analytics.FakeEventReporter
import com.stripe.android.paymentsheet.analytics.FakeLoadingEventReporter
import com.stripe.android.paymentsheet.analytics.FakeLogFcLiteExperiment
import com.stripe.android.paymentsheet.analytics.FakeLogLinkHoldbackExperiment
import com.stripe.android.paymentsheet.analytics.FakePaymentMethodMessagePromotionsExperimentHandler
import com.stripe.android.paymentsheet.featuredinstitutions.FakeFeaturedInstitutionsHelper
import com.stripe.android.paymentsheet.featuredinstitutions.FeaturedInstitutionsHelper
import com.stripe.android.paymentsheet.featuredinstitutions.NoOpFeaturedInstitutionsHelper
import com.stripe.android.paymentsheet.injection.FakeApiConfigurationResolver
import com.stripe.android.paymentsheet.model.CheckoutSessionClientSecret
import com.stripe.android.paymentsheet.model.MobileSession
import com.stripe.android.paymentsheet.model.PaymentSelection
import com.stripe.android.paymentsheet.model.SavedSelection
import com.stripe.android.paymentsheet.model.toSavedSelection
import com.stripe.android.paymentsheet.repositories.CheckoutSessionResponse
import com.stripe.android.paymentsheet.repositories.CheckoutSessionResponseFactory
import com.stripe.android.paymentsheet.repositories.CheckoutSessionResponseJsonParser
import com.stripe.android.paymentsheet.repositories.CustomerRepository
import com.stripe.android.paymentsheet.repositories.ElementsSessionRepository
import com.stripe.android.paymentsheet.repositories.PaymentMethodMessagePromotionsHelper
import com.stripe.android.paymentsheet.state.PaymentSheetLoadingException.PaymentIntentInTerminalState
import com.stripe.android.paymentsheet.stripebalance.FakeLoadStripeBalanceFinancialAccounts
import com.stripe.android.paymentsheet.stripebalance.LoadStripeBalanceFinancialAccounts
import com.stripe.android.paymentsheet.stripebalance.StripeBalanceFinancialAccount
import com.stripe.android.paymentsheet.stripebalance.StripeBalanceFinancialAccounts
import com.stripe.android.paymentsheet.utils.FakeUserFacingLogger
import com.stripe.android.testing.CustomerFactory
import com.stripe.android.testing.FakeErrorReporter
import com.stripe.android.testing.FeatureFlagTestRule
import com.stripe.android.testing.PaymentIntentFactory
import com.stripe.android.testing.PaymentMethodFactory
import com.stripe.android.ui.core.cbc.CardBrandChoiceEligibility
import com.stripe.android.ui.core.elements.ExternalPaymentMethodsRepository
import com.stripe.android.utils.FakeCustomerRepository
import com.stripe.android.utils.FakeDurationProvider
import com.stripe.android.utils.FakeElementsSessionRepository
import com.stripe.android.utils.FakeElementsSessionRepository.Companion.DEFAULT_ELEMENTS_SESSION_CONFIG_ID
import com.stripe.android.utils.FakeLinkStore
import com.stripe.android.utils.FakePaymentMethodFilter
import com.stripe.android.utils.FakePaymentMethodMessagePromotionsHelper
import com.stripe.attestation.IntegrityRequestManager
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.TestDispatcher
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Rule
import org.mockito.kotlin.mock
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertFailsWith

internal class DefaultPaymentElementLoaderTest {

    @get:Rule
    val sendAnalyticsToRFeatureFlagRule = FeatureFlagTestRule(
        featureFlag = FeatureFlags.sendAnalyticsToR,
        isEnabled = true,
    )

    @AfterTest
    fun tearDown() {
        PaymentElementCallbackReferences.clear()
        LegacyAnalyticsRequestFactory.sendAnalyticsToRStripe = false
    }

    @Test
    fun `load sends legacy analytics to r when flag is enabled`() = runScenario(expectSuccessfulLoad = true) {
        loadWithAnalyticsToRFlag(flagValue = true)

        assertThat(LegacyAnalyticsRequestFactory.sendAnalyticsToRStripe).isTrue()
    }

    @Test
    fun `load sends legacy analytics to q when flag is disabled`() = runScenario(expectSuccessfulLoad = true) {
        LegacyAnalyticsRequestFactory.sendAnalyticsToRStripe = true

        loadWithAnalyticsToRFlag(flagValue = false)

        assertThat(LegacyAnalyticsRequestFactory.sendAnalyticsToRStripe).isFalse()
    }

    private suspend fun Scenario.loadWithAnalyticsToRFlag(flagValue: Boolean) {
        val stripeIntent = PaymentIntentFixtures.PI_REQUIRES_PAYMENT_METHOD
        val loader = createPaymentElementLoader(
            stripeIntent = stripeIntent,
            elementsSessionRepository = FakeElementsSessionRepository(
                stripeIntent = stripeIntent,
                error = null,
                linkSettings = null,
                flags = mapOf(ElementsSession.Flag.OCS_MOBILE_ENABLE_ANALYTICS_TO_R to flagValue),
            ),
        )

        loader.load(
            initializationMode = PaymentElementLoader.InitializationMode.PaymentIntent(
                clientSecret = PaymentSheetFixtures.PAYMENT_INTENT_CLIENT_SECRET.value,
            ),
            paymentSheetConfiguration = PaymentSheetFixtures.CONFIG_MINIMUM,
            metadata = PaymentElementLoader.Metadata(initializedViaCompose = false),
        ).getOrThrow()
    }

    @Test
    @Suppress("LongMethod")
    fun `load with configuration should return expected result`() = runScenario {
        prefsRepository.setSavedSelection(
            SavedSelection.PaymentMethod(PaymentMethodFixtures.CARD_PAYMENT_METHOD.id)
        )

        val loader = createPaymentElementLoader(
            stripeIntent = PaymentIntentFixtures.PI_REQUIRES_PAYMENT_METHOD_WITHOUT_LINK,
        )

        val config = PaymentSheetFixtures.CONFIG_CUSTOMER_WITH_GOOGLEPAY

        assertThat(
            loader.load(
                initializationMode = PaymentElementLoader.InitializationMode.PaymentIntent(
                    clientSecret = PaymentSheetFixtures.PAYMENT_INTENT_CLIENT_SECRET.value,
                ),
                config,
                metadata = PaymentElementLoader.Metadata(
                    initializedViaCompose = false,
                ),
            ).getOrThrow()
        ).isEqualTo(
            PaymentElementLoader.State(
                config = config.asCommonConfiguration(),
                customer = CustomerState(
                    paymentMethods = PAYMENT_METHODS,
                    defaultPaymentMethodId = null,
                ),
                paymentSelection = PaymentSelection.Saved(
                    paymentMethod = PaymentMethodFixtures.CARD_PAYMENT_METHOD,
                ),
                validationError = null,
                paymentMethodMetadata = PaymentMethodMetadataFactory.create(
                    stripeIntent = PaymentIntentFixtures.PI_REQUIRES_PAYMENT_METHOD_WITHOUT_LINK,
                    allowsDelayedPaymentMethods = false,
                    isGooglePayReady = true,
                    linkMode = null,
                    linkState = LinkDisabledState(listOf(LinkDisabledReason.NotSupportedInElementsSession)),
                    availableWallets = emptyList(),
                    cardBrandFilter = PaymentSheetCardBrandFilter(PaymentSheet.CardBrandAcceptance.all()),
                    cardFundingFilter = PaymentSheetCardFundingFilter(ConfigurationDefaults.allowedCardFundingTypes),
                    hasCustomerConfiguration = true,
                    financialConnectionsAvailability = FinancialConnectionsAvailability.Full,
                    removePaymentMethod = PaymentMethodRemovePermission.Full,
                    saveConsent = PaymentMethodSaveConsentBehavior.Legacy,
                    canRemoveLastPaymentMethod = true,
                    canUpdateCardExpiryAndBillingDetails = false,
                    clientAttributionMetadata = ClientAttributionMetadata.Elements(
                        elementsSessionConfigId = DEFAULT_ELEMENTS_SESSION_CONFIG_ID,
                        paymentIntentCreationFlow = PaymentIntentCreationFlow.Standard,
                        paymentMethodSelectionFlow = PaymentMethodSelectionFlow.MerchantSpecified,
                        stripeSdkVersion = StripeSdkVersion.VERSION_NAME,
                    ),
                    integrationMetadata = IntegrationMetadata.IntentFirst("pi_1234_secret_1234"),
                    elementsSessionId = "session_1234",
                    apiConfiguration = DEFAULT_API_CONFIG,
                ),
            )
        )

        consumeLoadingEvents()

        assertThat(eventReporter.loadStartedTurbine.awaitItem()).isNotNull()
        assertThat(eventReporter.loadSucceededTurbine.awaitItem()).isNotNull()
    }

    @Test
    fun `load passes the buyer's Stripe balance financial accounts to the payment method metadata`() = runScenario {
        val financialAccounts = StripeBalanceFinancialAccounts(
            accounts = listOf(
                StripeBalanceFinancialAccount(
                    id = "fa_123",
                    displayName = "Operating account",
                    availableBalances = mapOf("usd" to 10_000L),
                    eligible = true,
                    ineligibleReason = null,
                )
            ),
            currency = "usd",
        )
        val loadStripeBalanceFinancialAccounts = FakeLoadStripeBalanceFinancialAccounts(result = financialAccounts)
        val loader = createPaymentElementLoader(loadStripeBalanceFinancialAccounts = loadStripeBalanceFinancialAccounts)
        val initializationMode = PaymentElementLoader.InitializationMode.PaymentIntent(
            clientSecret = PaymentSheetFixtures.PAYMENT_INTENT_CLIENT_SECRET.value,
        )

        val state = loader.load(
            initializationMode = initializationMode,
            paymentSheetConfiguration = PaymentSheet.Configuration("Some name"),
            metadata = PaymentElementLoader.Metadata(initializedViaCompose = false),
        ).getOrThrow()

        assertThat(loadStripeBalanceFinancialAccounts.calls.awaitItem().initializationMode)
            .isEqualTo(initializationMode)
        assertThat(state.paymentMethodMetadata.stripeBalanceFinancialAccounts).isEqualTo(financialAccounts)
        loadStripeBalanceFinancialAccounts.ensureAllEventsConsumed()
        consumeLoadingEvents()
        assertThat(eventReporter.loadStartedTurbine.awaitItem()).isNotNull()
        assertThat(eventReporter.loadSucceededTurbine.awaitItem()).isNotNull()
    }

    @Test
    fun `load succeeds without Stripe balance financial accounts when they fail to load`() = runScenario {
        val loadStripeBalanceFinancialAccounts = FakeLoadStripeBalanceFinancialAccounts(result = null)
        val loader = createPaymentElementLoader(loadStripeBalanceFinancialAccounts = loadStripeBalanceFinancialAccounts)

        val state = loader.load(
            initializationMode = PaymentElementLoader.InitializationMode.PaymentIntent(
                clientSecret = PaymentSheetFixtures.PAYMENT_INTENT_CLIENT_SECRET.value,
            ),
            paymentSheetConfiguration = PaymentSheet.Configuration("Some name"),
            metadata = PaymentElementLoader.Metadata(initializedViaCompose = false),
        ).getOrThrow()

        assertThat(loadStripeBalanceFinancialAccounts.calls.awaitItem()).isNotNull()
        assertThat(state.paymentMethodMetadata.stripeBalanceFinancialAccounts).isNull()
        loadStripeBalanceFinancialAccounts.ensureAllEventsConsumed()
        consumeLoadingEvents()
        assertThat(eventReporter.loadStartedTurbine.awaitItem()).isNotNull()
        assertThat(eventReporter.loadSucceededTurbine.awaitItem()).isNotNull()
    }

    @Test
    fun `load with empty merchantDisplayName returns failure`() = runScenario {
        val result = createPaymentElementLoader().load(
            initializationMode = PaymentElementLoader.InitializationMode.PaymentIntent(
                clientSecret = PaymentSheetFixtures.PAYMENT_INTENT_CLIENT_SECRET.value,
            ),
            paymentSheetConfiguration = PaymentSheet.Configuration(merchantDisplayName = ""),
            metadata = PaymentElementLoader.Metadata(
                initializedViaCompose = false,
            ),
        )

        assertThat(result.isFailure).isTrue()
        assertThat(result.exceptionOrNull()?.message).isEqualTo(
            "When a Configuration is passed to PaymentSheet, the Merchant display name cannot be an empty string."
        )

        assertThat(eventReporter.loadFailedTurbine.awaitItem()).isNotNull()
    }

    @Test
    fun `load with empty client secret returns failure`() = runScenario {
        val result = createPaymentElementLoader().load(
            initializationMode = PaymentElementLoader.InitializationMode.PaymentIntent(
                clientSecret = " ",
            ),
            paymentSheetConfiguration = PaymentSheet.Configuration("Some name"),
            metadata = PaymentElementLoader.Metadata(
                initializedViaCompose = false,
            ),
        )

        assertThat(result.isFailure).isTrue()
        assertThat(result.exceptionOrNull()?.message).isEqualTo(
            "The PaymentIntent client_secret cannot be an empty string."
        )

        assertThat(eventReporter.loadFailedTurbine.awaitItem()).isNotNull()
    }

    @Test
    fun `load with empty customer id returns failure`() = runScenario {
        val result = createPaymentElementLoader().load(
            initializationMode = PaymentElementLoader.InitializationMode.PaymentIntent(
                clientSecret = PaymentSheetFixtures.PAYMENT_INTENT_CLIENT_SECRET.value,
            ),
            paymentSheetConfiguration = PaymentSheet.Configuration(
                merchantDisplayName = "Some name",
                customer = PaymentSheet.CustomerConfiguration(
                    id = " ",
                    ephemeralKeySecret = "ek_123",
                ),
            ),
            metadata = PaymentElementLoader.Metadata(
                initializedViaCompose = false,
            ),
        )

        assertThat(result.isFailure).isTrue()
        assertThat(result.exceptionOrNull()?.message).isEqualTo(
            "When a CustomerConfiguration is passed to PaymentSheet, the Customer ID cannot be an empty string."
        )

        assertThat(eventReporter.loadFailedTurbine.awaitItem()).isNotNull()
    }

    @Test
    fun `load with conflicting ephemeral key returns failure`() = runScenario {
        val result = createPaymentElementLoader().load(
            initializationMode = PaymentElementLoader.InitializationMode.PaymentIntent(
                clientSecret = PaymentSheetFixtures.PAYMENT_INTENT_CLIENT_SECRET.value,
            ),
            paymentSheetConfiguration = PaymentSheet.Configuration(
                merchantDisplayName = "Some name",
                customer = PaymentSheet.CustomerConfiguration(
                    id = "customer_id",
                    ephemeralKeySecret = " ",
                    accessType = PaymentSheet.CustomerAccessType.LegacyCustomerEphemeralKey("ek_different"),
                ),
            ),
            metadata = PaymentElementLoader.Metadata(
                initializedViaCompose = false,
            ),
        )

        assertThat(result.isFailure).isTrue()
        assertThat(result.exceptionOrNull()?.message).isEqualTo(
            "Conflicting ephemeralKeySecrets between CustomerConfiguration and CustomerConfiguration.customerAccessType"
        )

        assertThat(eventReporter.loadFailedTurbine.awaitItem()).isNotNull()
    }

    @Test
    fun `load with CheckoutSession mode and non-null customer returns failure`() = runScenario {
        val result = createPaymentElementLoader().load(
            initializationMode = PaymentElementLoader.InitializationMode.CheckoutSession(
                collectedEmail = null,
                instancesKey = "DefaultPaymentElementLoaderTest",
                checkoutSessionResponse = createCheckoutSessionResponse(canDetachPaymentMethod = true),
                configuredElements = emptyList(),
            ),
            paymentSheetConfiguration = PaymentSheet.Configuration(
                merchantDisplayName = "Some name",
                customer = PaymentSheet.CustomerConfiguration(
                    id = "cus_123",
                    ephemeralKeySecret = "ek_123",
                ),
            ),
            metadata = PaymentElementLoader.Metadata(
                initializedViaCompose = false,
            ),
        )

        assertThat(result.isFailure).isTrue()
        assertThat(result.exceptionOrNull()?.message).isEqualTo(
            "configuration.customer must not be set when using CheckoutSession initialization mode. " +
                "Customer information is provided by the checkout session."
        )

        assertThat(eventReporter.loadFailedTurbine.awaitItem()).isNotNull()
    }

    @Test
    fun `load without customer should return expected result`() = runScenario {
        val loader = createPaymentElementLoader(
            stripeIntent = PaymentIntentFixtures.PI_REQUIRES_PAYMENT_METHOD_WITHOUT_LINK,
        )

        val result = loader.load(
            initializationMode = PaymentElementLoader.InitializationMode.PaymentIntent(
                clientSecret = PaymentSheetFixtures.PAYMENT_INTENT_CLIENT_SECRET.value,
            ),
            PaymentSheetFixtures.CONFIG_MINIMUM,
            metadata = PaymentElementLoader.Metadata(
                initializedViaCompose = false,
            ),
        ).getOrThrow()
        assertThat(result.paymentMethodMetadata.customerMetadata).isNull()

        assertThat(eventReporter.loadStartedTurbine.awaitItem()).isNotNull()
        assertThat(eventReporter.loadSucceededTurbine.awaitItem()).isNotNull()
    }

    @Test
    fun `load with google pay kill switch enabled should return expected result`() = runScenario {
        prefsRepository.setSavedSelection(
            SavedSelection.PaymentMethod(PaymentMethodFixtures.CARD_PAYMENT_METHOD.id)
        )

        val loader = createPaymentElementLoader(
            stripeIntent = PaymentIntentFixtures.PI_REQUIRES_PAYMENT_METHOD_WITHOUT_LINK,
            isGooglePayReady = true,
            isGooglePayEnabledFromBackend = false,
        )

        assertThat(
            loader.load(
                initializationMode = PaymentElementLoader.InitializationMode.PaymentIntent(
                    clientSecret = PaymentSheetFixtures.PAYMENT_INTENT_CLIENT_SECRET.value,
                ),
                PaymentSheetFixtures.CONFIG_CUSTOMER_WITH_GOOGLEPAY,
                metadata = PaymentElementLoader.Metadata(
                    initializedViaCompose = false,
                ),
            ).getOrThrow().paymentMethodMetadata.isGooglePayReady
        ).isFalse()

        consumeLoadingEvents()

        assertThat(eventReporter.loadStartedTurbine.awaitItem()).isNotNull()
        assertThat(eventReporter.loadSucceededTurbine.awaitItem()).isNotNull()
    }

    @Test
    fun `load with checkout session automatic tax billing and default billing details keeps google pay`() = runScenario {
        val userFacingLogger = FakeUserFacingLogger()
        val loader = createPaymentElementLoader(
            stripeIntent = PaymentIntentFixtures.PI_REQUIRES_PAYMENT_METHOD_WITHOUT_LINK,
            isGooglePayReady = true,
            userFacingLogger = userFacingLogger,
        )
        val checkoutSessionResponse = createCheckoutSessionResponse(
            canDetachPaymentMethod = true,
            stripeIntent = PaymentIntentFixtures.PI_REQUIRES_PAYMENT_METHOD_WITHOUT_LINK,
            automaticTaxEnabled = true,
            taxAddressSource = CheckoutSessionResponse.TaxAddressSource.BILLING,
        )

        assertThat(
            loader.load(
                initializationMode = PaymentElementLoader.InitializationMode.CheckoutSession(
                    collectedEmail = null,
                    instancesKey = "DefaultPaymentElementLoaderTest",
                    checkoutSessionResponse = checkoutSessionResponse,
                    configuredElements = emptyList(),
                ),
                PaymentSheetFixtures.CONFIG_GOOGLEPAY.newBuilder()
                    .defaultBillingDetails(PaymentSheet.BillingDetails(email = "customer@email.com"))
                    .build(),
                metadata = PaymentElementLoader.Metadata(
                    initializedViaCompose = false,
                ),
            ).getOrThrow().paymentMethodMetadata.isGooglePayReady
        ).isTrue()

        assertThat(userFacingLogger.getLoggedMessages())
            .doesNotContain(
                "Google Pay is disabled because automatic tax is configured to use the billing address and" +
                    " no default billing address was provided."
            )

        consumeLoadingEvents()

        assertThat(eventReporter.loadStartedTurbine.awaitItem()).isNotNull()
        assertThat(eventReporter.loadSucceededTurbine.awaitItem()).isNotNull()
    }

    @Test
    fun `load keeps google pay for automatic tax billing without default billing details`() = runScenario(
        expectSuccessfulLoad = true,
    ) {
        val loader = createPaymentElementLoader(
            stripeIntent = PaymentIntentFixtures.PI_REQUIRES_PAYMENT_METHOD_WITHOUT_LINK,
            isGooglePayReady = true,
        )
        val checkoutSessionResponse = createCheckoutSessionResponse(
            canDetachPaymentMethod = true,
            stripeIntent = PaymentIntentFixtures.PI_REQUIRES_PAYMENT_METHOD_WITHOUT_LINK,
            automaticTaxEnabled = true,
            taxAddressSource = CheckoutSessionResponse.TaxAddressSource.BILLING,
        )

        val state = loader.load(
            initializationMode = PaymentElementLoader.InitializationMode.CheckoutSession(
                collectedEmail = null,
                instancesKey = "DefaultPaymentElementLoaderTest",
                checkoutSessionResponse = checkoutSessionResponse,
                configuredElements = emptyList(),
            ),
            PaymentSheetFixtures.CONFIG_GOOGLEPAY.newBuilder()
                .defaultBillingDetails(null)
                .build(),
            metadata = PaymentElementLoader.Metadata(initializedViaCompose = false),
        ).getOrThrow()

        assertThat(state.paymentMethodMetadata.isGooglePayReady).isTrue()
    }

    @Test
    fun `load with checkout session automatic tax billing and no google pay config logs missing config`() = runScenario {
        val userFacingLogger = FakeUserFacingLogger()
        val loader = createPaymentElementLoader(
            stripeIntent = PaymentIntentFixtures.PI_REQUIRES_PAYMENT_METHOD_WITHOUT_LINK,
            isGooglePayReady = true,
            userFacingLogger = userFacingLogger,
        )
        val checkoutSessionResponse = createCheckoutSessionResponse(
            canDetachPaymentMethod = true,
            stripeIntent = PaymentIntentFixtures.PI_REQUIRES_PAYMENT_METHOD_WITHOUT_LINK,
            automaticTaxEnabled = true,
            taxAddressSource = CheckoutSessionResponse.TaxAddressSource.BILLING,
        )

        assertThat(
            loader.load(
                initializationMode = PaymentElementLoader.InitializationMode.CheckoutSession(
                    collectedEmail = null,
                    instancesKey = "DefaultPaymentElementLoaderTest",
                    checkoutSessionResponse = checkoutSessionResponse,
                    configuredElements = emptyList(),
                ),
                PaymentSheetFixtures.CONFIG_MINIMUM.newBuilder()
                    .defaultBillingDetails(PaymentSheet.BillingDetails(email = "customer@email.com"))
                    .build(),
                metadata = PaymentElementLoader.Metadata(
                    initializedViaCompose = false,
                ),
            ).getOrThrow().paymentMethodMetadata.isGooglePayReady
        ).isFalse()

        assertThat(userFacingLogger.getLoggedMessages())
            .contains("GooglePayConfiguration is not set.")
        assertThat(userFacingLogger.getLoggedMessages())
            .doesNotContain(
                "Google Pay is disabled because automatic tax is configured to use the billing address and " +
                    "no default billing address was provided."
            )

        consumeLoadingEvents()

        assertThat(eventReporter.loadStartedTurbine.awaitItem()).isNotNull()
        assertThat(eventReporter.loadSucceededTurbine.awaitItem()).isNotNull()
    }

    @Test
    fun `Should default to first payment method if customer has payment methods`() = runScenario {
        prefsRepository.setSavedSelection(null)

        val loader = createPaymentElementLoader(
            stripeIntent = PaymentIntentFixtures.PI_REQUIRES_PAYMENT_METHOD_WITHOUT_LINK,
            isGooglePayReady = true,
        )

        val state = loader.load(
            initializationMode = PaymentElementLoader.InitializationMode.PaymentIntent(
                clientSecret = PaymentSheetFixtures.PAYMENT_INTENT_CLIENT_SECRET.value,
            ),
            paymentSheetConfiguration = PaymentSheetFixtures.CONFIG_CUSTOMER_WITH_GOOGLEPAY,
            metadata = PaymentElementLoader.Metadata(
                initializedViaCompose = false,
            ),
        ).getOrThrow()

        assertThat(state.paymentSelection).isEqualTo(
            PaymentSelection.Saved(paymentMethod = PAYMENT_METHODS.first())
        )

        consumeLoadingEvents()

        assertThat(eventReporter.loadStartedTurbine.awaitItem()).isNotNull()
        assertThat(eventReporter.loadSucceededTurbine.awaitItem()).isNotNull()
    }

    @Test
    fun `Should default to last used payment method if available even if customer has payment methods`() = runScenario {
        prefsRepository.setSavedSelection(SavedSelection.GooglePay)

        val loader = createPaymentElementLoader(
            stripeIntent = PaymentIntentFixtures.PI_REQUIRES_PAYMENT_METHOD_WITHOUT_LINK,
            isGooglePayReady = true,
        )

        val result = loader.load(
            initializationMode = PaymentElementLoader.InitializationMode.PaymentIntent(
                clientSecret = PaymentSheetFixtures.PAYMENT_INTENT_CLIENT_SECRET.value,
            ),
            paymentSheetConfiguration = PaymentSheetFixtures.CONFIG_CUSTOMER_WITH_GOOGLEPAY,
            metadata = PaymentElementLoader.Metadata(
                initializedViaCompose = false,
            ),
        ).getOrThrow()

        assertThat(result.paymentSelection).isEqualTo(PaymentSelection.GooglePay)

        consumeLoadingEvents()

        assertThat(eventReporter.loadStartedTurbine.awaitItem()).isNotNull()
        assertThat(eventReporter.loadSucceededTurbine.awaitItem()).isNotNull()
    }

    @Test
    fun `Should default to google if customer has no payment methods and no last used payment method`() =
        runScenario {
            prefsRepository.setSavedSelection(null)

            val loader = createPaymentElementLoader(
                stripeIntent = PaymentIntentFixtures.PI_REQUIRES_PAYMENT_METHOD,
                isGooglePayReady = true,
                customerRepo = FakeCustomerRepository(paymentMethods = emptyList()),
            )

            val result = loader.load(
                initializationMode = PaymentElementLoader.InitializationMode.PaymentIntent(
                    clientSecret = PaymentSheetFixtures.PAYMENT_INTENT_CLIENT_SECRET.value,
                ),
                paymentSheetConfiguration = PaymentSheetFixtures.CONFIG_CUSTOMER_WITH_GOOGLEPAY,
                metadata = PaymentElementLoader.Metadata(
                    initializedViaCompose = false,
                ),
            ).getOrThrow()

            assertThat(result.paymentSelection).isEqualTo(PaymentSelection.GooglePay)

            assertThat(eventReporter.loadStartedTurbine.awaitItem()).isNotNull()
            assertThat(eventReporter.loadSucceededTurbine.awaitItem()).isNotNull()
        }

    @Test
    fun `Should default to no payment method when google pay is not ready`() =
        runScenario {
            prefsRepository.setSavedSelection(null)

            val loader = createPaymentElementLoader(
                stripeIntent = PaymentIntentFixtures.PI_REQUIRES_PAYMENT_METHOD,
                isGooglePayReady = false,
                customerRepo = FakeCustomerRepository(paymentMethods = emptyList()),
            )

            val result = loader.load(
                initializationMode = PaymentElementLoader.InitializationMode.PaymentIntent(
                    clientSecret = PaymentSheetFixtures.PAYMENT_INTENT_CLIENT_SECRET.value,
                ),
                paymentSheetConfiguration = PaymentSheetFixtures.CONFIG_CUSTOMER_WITH_GOOGLEPAY,
                metadata = PaymentElementLoader.Metadata(
                    initializedViaCompose = false,
                ),
            ).getOrThrow()

            assertThat(result.paymentSelection).isNull()

            assertThat(eventReporter.loadStartedTurbine.awaitItem()).isNotNull()
            assertThat(eventReporter.loadSucceededTurbine.awaitItem()).isNotNull()
        }

    @Test
    fun `Should default to no payment method when saved selection is Google Pay & its not ready`() =
        runScenario {
            prefsRepository.setSavedSelection(SavedSelection.GooglePay)

            val loader = createPaymentElementLoader(
                stripeIntent = PaymentIntentFixtures.PI_REQUIRES_PAYMENT_METHOD,
                isGooglePayReady = false,
                customerRepo = FakeCustomerRepository(paymentMethods = emptyList()),
            )

            val result = loader.load(
                initializationMode = PaymentElementLoader.InitializationMode.PaymentIntent(
                    clientSecret = PaymentSheetFixtures.PAYMENT_INTENT_CLIENT_SECRET.value,
                ),
                paymentSheetConfiguration = PaymentSheetFixtures.CONFIG_CUSTOMER_WITH_GOOGLEPAY,
                metadata = PaymentElementLoader.Metadata(
                    initializedViaCompose = false,
                ),
            ).getOrThrow()

            assertThat(result.paymentSelection).isNull()

            assertThat(eventReporter.loadStartedTurbine.awaitItem()).isNotNull()
            assertThat(eventReporter.loadSucceededTurbine.awaitItem()).isNotNull()
        }

    @OptIn(WalletButtonsPreview::class)
    @Test
    fun `Should default to no payment method when using wallet buttons`() =
        runScenario {
            prefsRepository.setSavedSelection(null)

            val loader = createPaymentElementLoader(
                stripeIntent = PaymentIntentFixtures.PI_REQUIRES_PAYMENT_METHOD,
                isGooglePayReady = true,
                customerRepo = FakeCustomerRepository(paymentMethods = emptyList()),
            )

            val result = loader.load(
                initializationMode = PaymentElementLoader.InitializationMode.PaymentIntent(
                    clientSecret = PaymentSheetFixtures.PAYMENT_INTENT_CLIENT_SECRET.value,
                ),
                paymentSheetConfiguration = PaymentSheetFixtures.CONFIG_CUSTOMER_WITH_GOOGLEPAY.newBuilder()
                    .walletButtons(
                        PaymentSheet.WalletButtonsConfiguration(
                            willDisplayExternally = true,
                        )
                    )
                    .build(),
                metadata = PaymentElementLoader.Metadata(
                    initializedViaCompose = false,
                ),
            ).getOrThrow()

            assertThat(result.paymentSelection).isNull()

            assertThat(eventReporter.loadStartedTurbine.awaitItem()).isNotNull()
            assertThat(eventReporter.loadSucceededTurbine.awaitItem()).isNotNull()
        }

    @Test
    fun `final fallback uses the selection returned by the Link experiment`() = testPreselectLinkFallback(
        selectionFromExperiment = PaymentSelection.Link(brand = LinkBrand.Onelink),
        expectedSelection = PaymentSelection.Link(brand = LinkBrand.Onelink),
    )

    @Test
    fun `final fallback remains empty when the Link experiment returns no selection`() = testPreselectLinkFallback(
        selectionFromExperiment = null,
        expectedSelection = null,
    )

    @Test
    fun `unavailable last used payment method reaches the Link experiment`() = testPreselectLinkFallback(
        savedSelection = SavedSelection.PaymentMethod("pm_no_longer_available"),
        expectedSelection = PaymentSelection.Link(brand = LinkBrand.Link),
    )

    @Test
    fun `last used customer payment method skips the Link experiment`() = testPreselectLinkFallback(
        savedSelection = SavedSelection.PaymentMethod(PAYMENT_METHODS.last().id),
        paymentMethods = PAYMENT_METHODS,
        expectedSelection = PaymentSelection.Saved(PAYMENT_METHODS.last()),
        expectsExperimentCall = false,
    )

    @Test
    fun `customer payment method fallback skips the Link experiment`() = testPreselectLinkFallback(
        paymentMethods = PAYMENT_METHODS,
        expectedSelection = PaymentSelection.Saved(PAYMENT_METHODS.first()),
        expectsExperimentCall = false,
    )

    @Test
    fun `Google Pay fallback skips the Link experiment`() = testPreselectLinkFallback(
        isGooglePayReady = true,
        expectedSelection = PaymentSelection.GooglePay,
        expectsExperimentCall = false,
    )

    @Test
    fun `last used Link skips the Link experiment`() = testPreselectLinkFallback(
        savedSelection = SavedSelection.Link,
        expectedSelection = PaymentSelection.Link(brand = LinkBrand.Link),
        expectsExperimentCall = false,
    )

    private fun testPreselectLinkFallback(
        expectedSelection: PaymentSelection?,
        selectionFromExperiment: PaymentSelection.Link? = PaymentSelection.Link(brand = LinkBrand.Link),
        paymentMethods: List<PaymentMethod> = emptyList(),
        savedSelection: SavedSelection? = null,
        isGooglePayReady: Boolean = false,
        expectsExperimentCall: Boolean = true,
    ) = runScenario(customerRepo = FakeCustomerRepository(paymentMethods = paymentMethods)) {
        prefsRepository.setSavedSelection(savedSelection)
        val experiment = FakePreselectLinkExperiment(selection = selectionFromExperiment)
        val loader = createPaymentElementLoader(
            isGooglePayReady = isGooglePayReady,
            linkSettings = createLinkSettings(passthroughModeEnabled = false),
            preselectLinkExperiment = experiment,
        )
        val config = PaymentElementLoader.Configuration.PaymentSheet(
            PaymentSheetFixtures.CONFIG_CUSTOMER_WITH_GOOGLEPAY,
        )
        val state = loader.load(
            initializationMode = DEFAULT_INITIALIZATION_MODE,
            integrationConfiguration = config,
            metadata = PaymentElementLoader.Metadata(initializedViaCompose = false),
        ).getOrThrow()

        assertThat(state.paymentSelection).isEqualTo(expectedSelection)
        if (expectsExperimentCall) {
            val call = experiment.getSelectionCalls.awaitItem()
            assertThat(call.metadata).isSameInstanceAs(state.paymentMethodMetadata)
            assertThat(call.customer).isEqualTo(state.customer)
            assertThat(call.integrationConfiguration).isEqualTo(config)
        } else {
            experiment.getSelectionCalls.expectNoEvents()
        }
        experiment.validate()
        assertThat(eventReporter.loadStartedTurbine.awaitItem()).isNotNull()
        assertThat(eventReporter.loadSucceededTurbine.awaitItem().paymentSelection).isEqualTo(expectedSelection)
        consumeLoadingEvents()
    }

    @Test
    fun `isTapToAddSupported should be false when tap to add is not supported`() =
        runScenario {
            FakeTapToAddConnectionStarter.test(
                isSupported = false,
            ) {
                val loader = createPaymentElementLoader(
                    stripeIntent = PaymentIntentFixtures.PI_REQUIRES_PAYMENT_METHOD,
                    isGooglePayReady = true,
                    customerRepo = FakeCustomerRepository(paymentMethods = emptyList()),
                    tapToAddConnectionStarter = connectionStarter,
                )

                val result = loader.load(
                    initializationMode = PaymentElementLoader.InitializationMode.PaymentIntent(
                        clientSecret = PaymentSheetFixtures.PAYMENT_INTENT_CLIENT_SECRET.value,
                    ),
                    paymentSheetConfiguration = PaymentSheetFixtures.CONFIG_CUSTOMER_WITH_GOOGLEPAY,
                    metadata = PaymentElementLoader.Metadata(
                        initializedViaCompose = false,
                    ),
                ).getOrThrow()

                assertThat(startCalls.awaitItem()).isNotNull()

                assertThat(result.paymentMethodMetadata.isTapToAddSupported).isFalse()

                assertThat(eventReporter.loadStartedTurbine.awaitItem()).isNotNull()
                assertThat(eventReporter.loadSucceededTurbine.awaitItem()).isNotNull()
            }
        }

    @Test
    fun `isTapToAddSupported should be true when tap to add is supported`() =
        runScenario {
            FakeTapToAddConnectionStarter.test(
                isSupported = true,
            ) {
                val loader = createPaymentElementLoader(
                    stripeIntent = PaymentIntentFactory.create(),
                    isGooglePayReady = true,
                    customerRepo = FakeCustomerRepository(paymentMethods = emptyList()),
                    tapToAddConnectionStarter = connectionStarter,
                    tapToAddAvailabilityFactory = FakeTapToAddAvailabilityFactory(isAvailableResult = true),
                )

                val config = PaymentSheetFixtures.CONFIG_CUSTOMER_WITH_GOOGLEPAY

                val result = loader.load(
                    initializationMode = PaymentElementLoader.InitializationMode.SetupIntent(
                        clientSecret = PaymentSheetFixtures.PAYMENT_INTENT_CLIENT_SECRET.value
                    ),
                    paymentSheetConfiguration = config,
                    metadata = PaymentElementLoader.Metadata(
                        initializedViaCompose = false,
                    ),
                ).getOrThrow()

                assertThat(startCalls.awaitItem()).isEqualTo(
                    FakeTapToAddConnectionStarter.StartCall(
                        config = config.asCommonConfiguration(),
                        apiConfiguration = DEFAULT_API_CONFIG,
                    )
                )

                assertThat(result.paymentMethodMetadata.isTapToAddSupported).isTrue()

                assertThat(eventReporter.loadStartedTurbine.awaitItem()).isNotNull()
                assertThat(eventReporter.loadSucceededTurbine.awaitItem()).isNotNull()
            }
        }

    @Test
    fun `isTapToAddSupported should be false when elements session has tap to add flag disabled`() =
        runScenario {
            FakeTapToAddConnectionStarter.test(
                isSupported = true,
            ) {
                val elementsSessionRepository = FakeElementsSessionRepository(
                    stripeIntent = PaymentIntentFactory.create(),
                    error = null,
                    linkSettings = null,
                    flags = mapOf(
                        ElementsSession.Flag.ELEMENTS_ENABLE_PASSIVE_CAPTCHA to true,
                        ElementsSession.Flag.ELEMENTS_MOBILE_ANDROID_TAP_TO_ADD_ENABLED to false,
                    ),
                )
                val loader = createPaymentElementLoader(
                    stripeIntent = PaymentIntentFactory.create(),
                    isGooglePayReady = true,
                    customerRepo = FakeCustomerRepository(paymentMethods = emptyList()),
                    tapToAddConnectionStarter = connectionStarter,
                    tapToAddAvailabilityFactory = FakeTapToAddAvailabilityFactory(isAvailableResult = false),
                    elementsSessionRepository = elementsSessionRepository,
                )

                val config = PaymentSheetFixtures.CONFIG_CUSTOMER_WITH_GOOGLEPAY

                val result = loader.load(
                    initializationMode = PaymentElementLoader.InitializationMode.SetupIntent(
                        clientSecret = PaymentSheetFixtures.PAYMENT_INTENT_CLIENT_SECRET.value
                    ),
                    paymentSheetConfiguration = config,
                    metadata = PaymentElementLoader.Metadata(
                        initializedViaCompose = false,
                    ),
                ).getOrThrow()

                assertThat(startCalls.awaitItem()).isEqualTo(
                    FakeTapToAddConnectionStarter.StartCall(
                        config = config.asCommonConfiguration(),
                        apiConfiguration = DEFAULT_API_CONFIG,
                    )
                )

                assertThat(result.paymentMethodMetadata.isTapToAddSupported).isFalse()

                assertThat(eventReporter.loadStartedTurbine.awaitItem()).isNotNull()
                assertThat(eventReporter.loadSucceededTurbine.awaitItem()).isNotNull()
            }
        }

    @OptIn(WalletButtonsPreview::class)
    @Test
    fun `Should default to no payment method when using wallet buttons & google is saved selection`() =
        runScenario {
            prefsRepository.setSavedSelection(SavedSelection.GooglePay)

            val loader = createPaymentElementLoader(
                stripeIntent = PaymentIntentFixtures.PI_REQUIRES_PAYMENT_METHOD,
                isGooglePayReady = true,
                customerRepo = FakeCustomerRepository(paymentMethods = emptyList()),
            )

            val result = loader.load(
                initializationMode = PaymentElementLoader.InitializationMode.PaymentIntent(
                    clientSecret = PaymentSheetFixtures.PAYMENT_INTENT_CLIENT_SECRET.value,
                ),
                paymentSheetConfiguration = PaymentSheetFixtures.CONFIG_CUSTOMER_WITH_GOOGLEPAY.newBuilder()
                    .walletButtons(
                        PaymentSheet.WalletButtonsConfiguration(
                            willDisplayExternally = true,
                        )
                    )
                    .build(),
                metadata = PaymentElementLoader.Metadata(
                    initializedViaCompose = false,
                ),
            ).getOrThrow()

            assertThat(result.paymentSelection).isNull()

            assertThat(eventReporter.loadStartedTurbine.awaitItem()).isNotNull()
            assertThat(eventReporter.loadSucceededTurbine.awaitItem()).isNotNull()
        }

    @OptIn(WalletButtonsPreview::class)
    @Test
    fun `Should default to no payment method when using wallet buttons & link is saved selection`() =
        runScenario {
            prefsRepository.setSavedSelection(SavedSelection.Link)

            val loader = createPaymentElementLoader(
                stripeIntent = PaymentIntentFixtures.PI_REQUIRES_PAYMENT_METHOD,
                isGooglePayReady = true,
                customerRepo = FakeCustomerRepository(paymentMethods = emptyList()),
            )

            val result = loader.load(
                initializationMode = PaymentElementLoader.InitializationMode.PaymentIntent(
                    clientSecret = PaymentSheetFixtures.PAYMENT_INTENT_CLIENT_SECRET.value,
                ),
                paymentSheetConfiguration = PaymentSheetFixtures.CONFIG_CUSTOMER_WITH_GOOGLEPAY.newBuilder()
                    .walletButtons(
                        PaymentSheet.WalletButtonsConfiguration(
                            willDisplayExternally = true,
                        )
                    )
                    .build(),
                metadata = PaymentElementLoader.Metadata(
                    initializedViaCompose = false,
                ),
            ).getOrThrow()

            assertThat(result.paymentSelection).isNull()

            assertThat(eventReporter.loadStartedTurbine.awaitItem()).isNotNull()
            assertThat(eventReporter.loadSucceededTurbine.awaitItem()).isNotNull()
        }

    @Test
    fun `Should default to no payment method when google pay is not configured`() =
        runScenario {
            prefsRepository.setSavedSelection(null)

            val userFacingLogger = FakeUserFacingLogger()
            val loader = createPaymentElementLoader(
                userFacingLogger = userFacingLogger,
                stripeIntent = PaymentIntentFixtures.PI_REQUIRES_PAYMENT_METHOD,
                isGooglePayReady = true,
                customerRepo = FakeCustomerRepository(paymentMethods = emptyList()),
            )

            val result = loader.load(
                initializationMode = PaymentElementLoader.InitializationMode.PaymentIntent(
                    clientSecret = PaymentSheetFixtures.PAYMENT_INTENT_CLIENT_SECRET.value,
                ),
                paymentSheetConfiguration = PaymentSheetFixtures.CONFIG_CUSTOMER,
                metadata = PaymentElementLoader.Metadata(
                    initializedViaCompose = false,
                ),
            ).getOrThrow()

            assertThat(result.paymentSelection).isNull()
            assertThat(userFacingLogger.getLoggedMessages())
                .containsExactlyElementsIn(listOf("GooglePayConfiguration is not set."))

            assertThat(eventReporter.loadStartedTurbine.awaitItem()).isNotNull()
            assertThat(eventReporter.loadSucceededTurbine.awaitItem()).isNotNull()
        }

    @Test
    fun `Should default to no payment method if customer has no payment methods and no last used payment method`() =
        runScenario {
            prefsRepository.setSavedSelection(null)

            val loader = createPaymentElementLoader(
                stripeIntent = PaymentIntentFixtures.PI_REQUIRES_PAYMENT_METHOD_WITHOUT_LINK,
                isGooglePayReady = true,
                customerRepo = FakeCustomerRepository(paymentMethods = emptyList()),
                isGooglePayEnabledFromBackend = false,
            )

            val result = loader.load(
                initializationMode = PaymentElementLoader.InitializationMode.PaymentIntent(
                    clientSecret = PaymentSheetFixtures.PAYMENT_INTENT_CLIENT_SECRET.value,
                ),
                paymentSheetConfiguration = PaymentSheetFixtures.CONFIG_CUSTOMER_WITH_GOOGLEPAY,
                metadata = PaymentElementLoader.Metadata(
                    initializedViaCompose = false,
                ),
            ).getOrThrow()

            assertThat(result.paymentSelection).isNull()

            assertThat(eventReporter.loadStartedTurbine.awaitItem()).isNotNull()
            assertThat(eventReporter.loadSucceededTurbine.awaitItem()).isNotNull()
        }

    @Test
    fun `load() with customer should fetch only supported payment method types`() =
        runScenario {
            val paymentMethodTypes = listOf(
                "card", // valid and supported
                "fpx", // valid but not supported
                "invalid_type" // unknown type
            )

            val loader = createPaymentElementLoader(
                stripeIntent = PaymentIntentFixtures.PI_REQUIRES_PAYMENT_METHOD.copy(
                    paymentMethodTypes = paymentMethodTypes
                ),
            )

            loader.load(
                initializationMode = PaymentElementLoader.InitializationMode.PaymentIntent(
                    clientSecret = PaymentSheetFixtures.PAYMENT_INTENT_CLIENT_SECRET.value,
                ),
                PaymentSheetFixtures.CONFIG_CUSTOMER_WITH_GOOGLEPAY,
                metadata = PaymentElementLoader.Metadata(
                    initializedViaCompose = false,
                ),
            )

            val request = customerRepository.getPaymentMethodsRequests.awaitItem()
            assertThat(request.types).containsExactly(
                PaymentMethod.Type.Card,
                PaymentMethod.Type.SepaDebit,
                PaymentMethod.Type.USBankAccount
            )

            assertThat(eventReporter.loadStartedTurbine.awaitItem()).isNotNull()
            assertThat(eventReporter.loadSucceededTurbine.awaitItem()).isNotNull()
        }

    @Test
    fun `when allowsDelayedPaymentMethods is false then delayed payment methods are filtered out`() =
        runScenario {
            val loader = createPaymentElementLoader(
                stripeIntent = PaymentIntentFixtures.PI_REQUIRES_PAYMENT_METHOD.copy(
                    paymentMethodTypes = listOf(
                        PaymentMethod.Type.Card.code,
                        PaymentMethod.Type.SepaDebit.code,
                        PaymentMethod.Type.AuBecsDebit.code
                    )
                ),
            )

            loader.load(
                initializationMode = PaymentElementLoader.InitializationMode.PaymentIntent(
                    clientSecret = PaymentSheetFixtures.PAYMENT_INTENT_CLIENT_SECRET.value,
                ),
                PaymentSheetFixtures.CONFIG_CUSTOMER_WITH_GOOGLEPAY,
                metadata = PaymentElementLoader.Metadata(
                    initializedViaCompose = false,
                ),
            )

            val request = customerRepository.getPaymentMethodsRequests.awaitItem()
            assertThat(request.types).doesNotContain(PaymentMethod.Type.AuBecsDebit)

            assertThat(eventReporter.loadStartedTurbine.awaitItem()).isNotNull()
            assertThat(eventReporter.loadSucceededTurbine.awaitItem()).isNotNull()
        }

    @Test
    fun `when getPaymentMethods fails in test mode, load() fails`() =
        runScenario {
            val expectedException = IllegalArgumentException("invalid API key provided")
            val customerRepository =
                FakeCustomerRepository(PAYMENT_METHODS, onGetPaymentMethods = { Result.failure(expectedException) })
            val loader = createPaymentElementLoader(
                stripeIntent = PaymentIntentFixtures.PI_REQUIRES_PAYMENT_METHOD.copy(
                    isLiveMode = false,
                ),
                customerRepo = customerRepository
            )

            val loadResult = loader.load(
                initializationMode = PaymentElementLoader.InitializationMode.PaymentIntent(
                    clientSecret = PaymentSheetFixtures.PAYMENT_INTENT_CLIENT_SECRET.value,
                ),
                PaymentSheetFixtures.CONFIG_CUSTOMER_WITH_GOOGLEPAY,
                metadata = PaymentElementLoader.Metadata(
                    initializedViaCompose = false,
                ),
            )

            val actualException = loadResult.exceptionOrNull()
            assertThat(actualException?.cause).isEqualTo(expectedException)

            assertThat(eventReporter.loadStartedTurbine.awaitItem()).isNotNull()
            assertThat(eventReporter.loadFailedTurbine.awaitItem()).isNotNull()
        }

    @Test
    fun `load() with customer should filter out invalid payment method types`() =
        runScenario {
            val result = createPaymentElementLoader(
                customerRepo = FakeCustomerRepository(
                    listOf(
                        PaymentMethodFixtures.CARD_PAYMENT_METHOD.copy(card = null), // invalid
                        PaymentMethodFixtures.CARD_PAYMENT_METHOD
                    )
                )
            ).load(
                initializationMode = PaymentElementLoader.InitializationMode.PaymentIntent(
                    clientSecret = PaymentSheetFixtures.PAYMENT_INTENT_CLIENT_SECRET.value,
                ),
                PaymentSheetFixtures.CONFIG_CUSTOMER_WITH_GOOGLEPAY,
                metadata = PaymentElementLoader.Metadata(
                    initializedViaCompose = false,
                ),
            ).getOrThrow()

            assertThat(result.customer?.paymentMethods)
                .containsExactly(PaymentMethodFixtures.CARD_PAYMENT_METHOD)

            assertThat(eventReporter.loadStartedTurbine.awaitItem()).isNotNull()
            assertThat(eventReporter.loadSucceededTurbine.awaitItem()).isNotNull()
        }

    @Test
    fun `load() with customer should not filter out cards attached to a wallet`() =
        runScenario {
            val cardWithAmexWallet = PaymentMethodFixtures.CARD_PAYMENT_METHOD.copy(
                card = PaymentMethodFixtures.CARD_PAYMENT_METHOD.card?.copy(
                    wallet = Wallet.AmexExpressCheckoutWallet("3000")
                )
            )
            val result = createPaymentElementLoader(
                customerRepo = FakeCustomerRepository(
                    listOf(
                        PaymentMethodFixtures.CARD_PAYMENT_METHOD,
                        cardWithAmexWallet
                    )
                )
            ).load(
                initializationMode = PaymentElementLoader.InitializationMode.PaymentIntent(
                    clientSecret = PaymentSheetFixtures.PAYMENT_INTENT_CLIENT_SECRET.value,
                ),
                PaymentSheetFixtures.CONFIG_CUSTOMER_WITH_GOOGLEPAY,
                metadata = PaymentElementLoader.Metadata(
                    initializedViaCompose = false,
                ),
            ).getOrThrow()

            assertThat(result.customer?.paymentMethods)
                .containsExactly(PaymentMethodFixtures.CARD_PAYMENT_METHOD, cardWithAmexWallet)

            assertThat(eventReporter.loadStartedTurbine.awaitItem()).isNotNull()
            assertThat(eventReporter.loadSucceededTurbine.awaitItem()).isNotNull()
        }

    @Test
    fun `load() with customer should allow sepa`() = runScenario {
        var requestPaymentMethodTypes: List<PaymentMethod.Type>? = null
        var requestApiConfiguration: ApiConfiguration.State? = null
        val result = createPaymentElementLoader(
            customerRepo = object : FakeCustomerRepository() {
                override suspend fun getPaymentMethods(
                    customerId: String,
                    ephemeralKeySecret: String,
                    types: List<PaymentMethod.Type>,
                    silentlyFail: Boolean,
                    apiConfiguration: ApiConfiguration.State,
                ): Result<List<PaymentMethod>> {
                    requestPaymentMethodTypes = types
                    requestApiConfiguration = apiConfiguration
                    return Result.success(
                        listOf(
                            PaymentMethodFixtures.CARD_PAYMENT_METHOD,
                            PaymentMethodFixtures.SEPA_DEBIT_PAYMENT_METHOD,
                        )
                    )
                }
            },
            stripeIntent = PaymentIntentFixtures.PI_REQUIRES_PAYMENT_METHOD.copy(
                paymentMethodTypes = listOf("card", "sepa_debit")
            )
        ).load(
            initializationMode = PaymentElementLoader.InitializationMode.PaymentIntent(
                clientSecret = PaymentSheetFixtures.CLIENT_SECRET,
            ),
            paymentSheetConfiguration = PaymentSheetFixtures.CONFIG_CUSTOMER.newBuilder()
                .allowsDelayedPaymentMethods(true)
                .build(),
            metadata = PaymentElementLoader.Metadata(
                initializedViaCompose = false,
            ),
        ).getOrThrow()

        assertThat(result.customer?.paymentMethods)
            .containsExactly(
                PaymentMethodFixtures.CARD_PAYMENT_METHOD,
                PaymentMethodFixtures.SEPA_DEBIT_PAYMENT_METHOD,
            )
        assertThat(requestPaymentMethodTypes)
            .containsExactly(
                PaymentMethod.Type.Card,
                PaymentMethod.Type.SepaDebit,
                PaymentMethod.Type.USBankAccount,
            )
        assertThat(requestApiConfiguration).isEqualTo(DEFAULT_API_CONFIG)

        assertThat(eventReporter.loadStartedTurbine.awaitItem()).isNotNull()
        assertThat(eventReporter.loadSucceededTurbine.awaitItem()).isNotNull()
    }

    @Test
    fun `load() when PaymentIntent has invalid status should return null`() = runScenario {
        val paymentIntent = PaymentIntentFixtures.PI_SUCCEEDED.copy(
            paymentMethod = PaymentMethodFactory.card(),
        )

        val result = createPaymentElementLoader(
            stripeIntent = paymentIntent,
        ).load(
            initializationMode = PaymentElementLoader.InitializationMode.PaymentIntent(
                clientSecret = PaymentSheetFixtures.PAYMENT_INTENT_CLIENT_SECRET.value,
            ),
            PaymentSheetFixtures.CONFIG_CUSTOMER_WITH_GOOGLEPAY,
            metadata = PaymentElementLoader.Metadata(
                initializedViaCompose = false,
            ),
        ).getOrThrow()

        assertThat(result.validationError).isEqualTo(PaymentIntentInTerminalState(Succeeded))

        consumeLoadingEvents()

        assertThat(eventReporter.loadStartedTurbine.awaitItem()).isNotNull()
        assertThat(eventReporter.loadSucceededTurbine.awaitItem()).isNotNull()
    }

    @Test
    fun `load() when PaymentIntent has invalid confirmationMethod should return null`() = runScenario {
        val result = createPaymentElementLoader(
            stripeIntent = PaymentIntentFixtures.PI_REQUIRES_PAYMENT_METHOD.copy(
                confirmationMethod = Manual,
            ),
        ).load(
            initializationMode = PaymentElementLoader.InitializationMode.PaymentIntent(
                clientSecret = PaymentSheetFixtures.PAYMENT_INTENT_CLIENT_SECRET.value,
            ),
            paymentSheetConfiguration = PaymentSheet.Configuration("Some Name"),
            metadata = PaymentElementLoader.Metadata(
                initializedViaCompose = false,
            ),
        ).getOrThrow()

        assertThat(result.validationError).isEqualTo(PaymentSheetLoadingException.InvalidConfirmationMethod(Manual))

        assertThat(eventReporter.loadStartedTurbine.awaitItem()).isNotNull()
        assertThat(eventReporter.loadFailedTurbine.awaitItem()).isNotNull()
    }

    @Test
    fun `Defaults to first existing payment method for known customer`() = runScenario {
        val result = createPaymentElementLoader(
            customerRepo = FakeCustomerRepository(paymentMethods = PAYMENT_METHODS)
        ).load(
            initializationMode = PaymentElementLoader.InitializationMode.PaymentIntent(
                clientSecret = PaymentSheetFixtures.PAYMENT_INTENT_CLIENT_SECRET.value,
            ),
            paymentSheetConfiguration = mockConfiguration(
                customer = PaymentSheet.CustomerConfiguration(
                    id = "some_id",
                    ephemeralKeySecret = "ek_123",
                )
            ),
            metadata = PaymentElementLoader.Metadata(
                initializedViaCompose = false,
            ),
        ).getOrThrow()

        val expectedPaymentMethod = requireNotNull(PAYMENT_METHODS.first())
        assertThat(result.paymentSelection).isEqualTo(PaymentSelection.Saved(expectedPaymentMethod))

        assertThat(eventReporter.loadStartedTurbine.awaitItem()).isNotNull()
        assertThat(eventReporter.loadSucceededTurbine.awaitItem()).isNotNull()
    }

    @Test
    fun `Considers Link logged in if the account is verified`() = runScenario {
        val loader = createPaymentElementLoader(linkAccountState = AccountStatus.Verified(consentPresentation = null))

        val result = loader.load(
            initializationMode = PaymentElementLoader.InitializationMode.PaymentIntent("secret"),
            paymentSheetConfiguration = mockConfiguration(),
            metadata = PaymentElementLoader.Metadata(
                initializedViaCompose = false,
            ),
        ).getOrThrow()

        assertThat(result.paymentMethodMetadata.linkState?.loginState).isEqualTo(LinkState.LoginState.LoggedIn)

        assertThat(eventReporter.loadStartedTurbine.awaitItem()).isNotNull()
        assertThat(eventReporter.loadSucceededTurbine.awaitItem()).isNotNull()
    }

    @Test
    fun `Considers Link as needing verification if the account needs verification`() = runScenario {
        val loader = createPaymentElementLoader(linkAccountState = AccountStatus.NeedsVerification())

        val result = loader.load(
            initializationMode = PaymentElementLoader.InitializationMode.PaymentIntent("secret"),
            paymentSheetConfiguration = mockConfiguration(),
            metadata = PaymentElementLoader.Metadata(
                initializedViaCompose = false,
            ),
        ).getOrThrow()

        assertThat(result.paymentMethodMetadata.linkState?.loginState).isEqualTo(LinkState.LoginState.NeedsVerification)

        assertThat(eventReporter.loadStartedTurbine.awaitItem()).isNotNull()
        assertThat(eventReporter.loadSucceededTurbine.awaitItem()).isNotNull()
    }

    @Test
    fun `Considers Link as needing verification if the account is being verified`() = runScenario {
        val loader = createPaymentElementLoader(linkAccountState = AccountStatus.VerificationStarted)

        val result = loader.load(
            initializationMode = PaymentElementLoader.InitializationMode.PaymentIntent("secret"),
            paymentSheetConfiguration = mockConfiguration(),
            metadata = PaymentElementLoader.Metadata(
                initializedViaCompose = false,
            ),
        ).getOrThrow()

        assertThat(result.paymentMethodMetadata.linkState?.loginState).isEqualTo(LinkState.LoginState.NeedsVerification)

        assertThat(eventReporter.loadStartedTurbine.awaitItem()).isNotNull()
        assertThat(eventReporter.loadSucceededTurbine.awaitItem()).isNotNull()
    }

    @Test
    fun `Considers Link as logged out correctly`() = runScenario {
        val loader = createPaymentElementLoader(linkAccountState = AccountStatus.SignedOut)

        val result = loader.load(
            initializationMode = PaymentElementLoader.InitializationMode.PaymentIntent("secret"),
            paymentSheetConfiguration = mockConfiguration(),
            metadata = PaymentElementLoader.Metadata(
                initializedViaCompose = false,
            ),
        ).getOrThrow()

        assertThat(result.paymentMethodMetadata.linkState?.loginState).isEqualTo(LinkState.LoginState.LoggedOut)

        assertThat(eventReporter.loadStartedTurbine.awaitItem()).isNotNull()
        assertThat(eventReporter.loadSucceededTurbine.awaitItem()).isNotNull()
    }

    @Test
    fun `Populates Link configuration correctly from billing details`() = runScenario {
        val billingDetails = PaymentSheet.BillingDetails(
            address = PaymentSheet.Address(country = "CA"),
            name = "Till",
        )

        val initializationMode = PaymentElementLoader.InitializationMode.PaymentIntent("secret")
        val result = createPaymentElementLoader().load(
            initializationMode = initializationMode,
            paymentSheetConfiguration = mockConfiguration(
                defaultBillingDetails = billingDetails,
            ),
            metadata = PaymentElementLoader.Metadata(
                initializedViaCompose = false,
            ),
        ).getOrThrow()

        val configuration = result.paymentMethodMetadata.linkState?.configuration
        assertThat(configuration?.customerInfo).isEqualTo(
            LinkConfiguration.CustomerInfo(
                name = "Till",
                email = null,
                phone = null,
                billingCountryCode = "CA",
            )
        )

        assertThat(eventReporter.loadStartedTurbine.awaitItem()).isNotNull()
        assertThat(eventReporter.loadSucceededTurbine.awaitItem()).isNotNull()
    }

    @Test
    fun `Populates Link configuration with shipping details if checkbox is selected`() = runScenario {
        val shippingDetails = AddressDetails(
            name = "Not Till",
            address = PaymentSheet.Address(country = "US"),
            isCheckboxSelected = true,
        )

        val result = createPaymentElementLoader().load(
            initializationMode = PaymentElementLoader.InitializationMode.PaymentIntent("secret"),
            paymentSheetConfiguration = mockConfiguration(
                shippingDetails = shippingDetails,
            ),
            metadata = PaymentElementLoader.Metadata(
                initializedViaCompose = false,
            ),
        ).getOrThrow()

        assertThat(result.paymentMethodMetadata.linkState?.configuration?.shippingDetails).isNotNull()

        assertThat(eventReporter.loadStartedTurbine.awaitItem()).isNotNull()
        assertThat(eventReporter.loadSucceededTurbine.awaitItem()).isNotNull()
    }

    @Test
    fun `checkout card brand Link loads passthrough configuration without Link payment method`() = runScenario {
        val json = JSONObject(
            requireNotNull(javaClass.classLoader?.getResource("checkout-session-init.json")).readText()
        ).put("ordered_payment_method_types_and_wallets", JSONArray(listOf("card")))
        json.getJSONObject("link_settings").put("link_mode", "LINK_CARD_BRAND")
            .remove("link_passthrough_mode_enabled")
        val response = requireNotNull(
            CheckoutSessionResponseJsonParser(CheckoutSessionClientSecret("cs_test_abc123_secret_test")).parse(json)
        )
        assertThat(response.elementsSession?.stripeIntent?.paymentMethodTypes).doesNotContain("link")

        val result = createPaymentElementLoader().load(
            initializationMode = PaymentElementLoader.InitializationMode.CheckoutSession(
                collectedEmail = null,
                instancesKey = "DefaultPaymentElementLoaderTest",
                checkoutSessionResponse = response,
                configuredElements = emptyList(),
            ),
            paymentSheetConfiguration = mockConfiguration(),
            metadata = PaymentElementLoader.Metadata(initializedViaCompose = false),
        ).getOrThrow()

        assertThat(result.paymentMethodMetadata.linkState?.configuration?.passthroughModeEnabled).isTrue()
        assertThat(result.paymentMethodMetadata.linkState?.configuration?.linkMode).isEqualTo(LinkMode.LinkCardBrand)
        assertThat(eventReporter.loadStartedTurbine.awaitItem()).isNotNull()
        assertThat(eventReporter.loadSucceededTurbine.awaitItem()).isNotNull()
    }

    @Test
    fun `Populates Link configuration with passthrough mode`() = runScenario {
        val loader = createPaymentElementLoader(
            stripeIntent = PaymentIntentFixtures.PI_REQUIRES_PAYMENT_METHOD_WITHOUT_LINK,
            linkSettings = ElementsSession.LinkSettings(
                linkFundingSources = emptyList(),
                linkPassthroughModeEnabled = true,
                linkMode = LinkMode.Passthrough,
                linkFlags = emptyMap(),
                disableLinkSignup = false,
                linkConsumerIncentive = null,
                useAttestationEndpoints = false,
                suppress2faModal = false,
                disableLinkRuxInFlowController = false,
                linkEnableDisplayableDefaultValuesInEce = false,
                linkSignUpOptInFeatureEnabled = false,
                linkSignUpOptInInitialValue = false,
                linkSupportedPaymentMethodsOnboardingEnabled = listOf("CARD"),
                linkBrand = LinkBrand.Link,
            )
        )

        val result = loader.load(
            initializationMode = PaymentElementLoader.InitializationMode.PaymentIntent("secret"),
            paymentSheetConfiguration = mockConfiguration(),
            metadata = PaymentElementLoader.Metadata(
                initializedViaCompose = false,
            ),
        ).getOrThrow()

        assertThat(result.paymentMethodMetadata.linkState?.configuration?.passthroughModeEnabled).isTrue()

        assertThat(eventReporter.loadStartedTurbine.awaitItem()).isNotNull()
        assertThat(eventReporter.loadSucceededTurbine.awaitItem()).isNotNull()
    }

    @Test
    fun `Populates Link configuration with link flags`() = runScenario {
        val loader = createPaymentElementLoader(
            stripeIntent = PaymentIntentFixtures.PI_REQUIRES_PAYMENT_METHOD,
            linkSettings = ElementsSession.LinkSettings(
                linkFundingSources = emptyList(),
                linkPassthroughModeEnabled = false,
                linkMode = LinkMode.LinkPaymentMethod,
                linkFlags = mapOf(
                    "link_authenticated_change_event_enabled" to false,
                    "link_bank_incentives_enabled" to false,
                    "link_bank_onboarding_enabled" to false,
                    "link_email_verification_login_enabled" to false,
                    "link_financial_incentives_experiment_enabled" to false,
                    "link_local_storage_login_enabled" to true,
                    "link_only_for_payment_method_types_enabled" to false,
                    "link_passthrough_mode_enabled" to true,
                ),
                disableLinkSignup = false,
                linkConsumerIncentive = null,
                useAttestationEndpoints = false,
                suppress2faModal = false,
                disableLinkRuxInFlowController = false,
                linkEnableDisplayableDefaultValuesInEce = false,
                linkSignUpOptInFeatureEnabled = false,
                linkSignUpOptInInitialValue = false,
                linkSupportedPaymentMethodsOnboardingEnabled = listOf("CARD"),
                linkBrand = LinkBrand.Link,
            )
        )

        val result = loader.load(
            initializationMode = PaymentElementLoader.InitializationMode.PaymentIntent("secret"),
            paymentSheetConfiguration = mockConfiguration(),
            metadata = PaymentElementLoader.Metadata(
                initializedViaCompose = false,
            ),
        ).getOrThrow()

        val expectedFlags = mapOf(
            "link_authenticated_change_event_enabled" to false,
            "link_bank_incentives_enabled" to false,
            "link_bank_onboarding_enabled" to false,
            "link_email_verification_login_enabled" to false,
            "link_financial_incentives_experiment_enabled" to false,
            "link_local_storage_login_enabled" to true,
            "link_only_for_payment_method_types_enabled" to false,
            "link_passthrough_mode_enabled" to true,
        )

        assertThat(result.paymentMethodMetadata.linkState?.configuration?.flags).containsExactlyEntriesIn(expectedFlags)

        assertThat(eventReporter.loadStartedTurbine.awaitItem()).isNotNull()
        assertThat(eventReporter.loadSucceededTurbine.awaitItem()).isNotNull()
    }

    @Test
    fun `Populates Link configuration correctly with eligible card brand choice information`() = runScenario {
        val loader = createPaymentElementLoader(
            cardBrandChoice = ElementsSession.CardBrandChoice(
                eligible = true,
                preferredNetworks = listOf("cartes_bancaires"),
            ),
        )

        val result = loader.load(
            initializationMode = PaymentElementLoader.InitializationMode.PaymentIntent("secret"),
            paymentSheetConfiguration = mockConfiguration(),
            metadata = PaymentElementLoader.Metadata(
                initializedViaCompose = false,
            ),
        ).getOrThrow()

        val cardBrandChoice = result.paymentMethodMetadata.linkState?.configuration?.cardBrandChoice

        assertThat(cardBrandChoice?.eligible).isTrue()
        assertThat(cardBrandChoice?.preferredNetworks).isEqualTo(listOf("cartes_bancaires"))

        assertThat(eventReporter.loadStartedTurbine.awaitItem()).isNotNull()
        assertThat(eventReporter.loadSucceededTurbine.awaitItem()).isNotNull()
    }

    @Test
    fun `Populates Link configuration correctly with ineligible card brand choice information`() = runScenario {
        val loader = createPaymentElementLoader(
            cardBrandChoice = ElementsSession.CardBrandChoice(
                eligible = false,
                preferredNetworks = listOf("cartes_bancaires"),
            ),
        )

        val result = loader.load(
            initializationMode = PaymentElementLoader.InitializationMode.PaymentIntent("secret"),
            paymentSheetConfiguration = mockConfiguration(),
            metadata = PaymentElementLoader.Metadata(
                initializedViaCompose = false,
            ),
        ).getOrThrow()

        val cardBrandChoice = result.paymentMethodMetadata.linkState?.configuration?.cardBrandChoice

        assertThat(cardBrandChoice?.eligible).isFalse()
        assertThat(cardBrandChoice?.preferredNetworks).isEqualTo(listOf("cartes_bancaires"))

        assertThat(eventReporter.loadStartedTurbine.awaitItem()).isNotNull()
        assertThat(eventReporter.loadSucceededTurbine.awaitItem()).isNotNull()
    }

    @Test
    fun `Disables link sign up if used before`() = runScenario {
        val loader = createPaymentElementLoader(
            stripeIntent = PaymentIntentFixtures.PI_REQUIRES_PAYMENT_METHOD,
            linkSettings = ElementsSession.LinkSettings(
                linkFundingSources = emptyList(),
                linkPassthroughModeEnabled = false,
                linkMode = LinkMode.LinkPaymentMethod,
                linkFlags = mapOf(),
                disableLinkSignup = false,
                linkConsumerIncentive = null,
                useAttestationEndpoints = false,
                suppress2faModal = false,
                disableLinkRuxInFlowController = false,
                linkEnableDisplayableDefaultValuesInEce = false,
                linkSignUpOptInFeatureEnabled = false,
                linkSignUpOptInInitialValue = false,
                linkSupportedPaymentMethodsOnboardingEnabled = listOf("CARD"),
                linkBrand = LinkBrand.Link,
            ),
            linkStore = FakeLinkStore(hasUsedLink = true),
        )

        val result = loader.load(
            initializationMode = PaymentElementLoader.InitializationMode.PaymentIntent("secret"),
            paymentSheetConfiguration = mockConfiguration(),
            metadata = PaymentElementLoader.Metadata(
                initializedViaCompose = false,
            ),
        ).getOrThrow()

        assertThat(result.paymentMethodMetadata.linkState?.signupMode).isNull()

        assertThat(eventReporter.loadStartedTurbine.awaitItem()).isNotNull()
        assertThat(eventReporter.loadSucceededTurbine.awaitItem()).isNotNull()
    }

    @Test
    fun `Disables link sign up when settings have it disabled`() = runScenario {
        val loader = createPaymentElementLoader(
            stripeIntent = PaymentIntentFixtures.PI_REQUIRES_PAYMENT_METHOD,
            linkSettings = ElementsSession.LinkSettings(
                linkFundingSources = emptyList(),
                linkPassthroughModeEnabled = false,
                linkMode = LinkMode.LinkPaymentMethod,
                linkFlags = mapOf(),
                disableLinkSignup = true,
                linkConsumerIncentive = null,
                useAttestationEndpoints = false,
                suppress2faModal = false,
                disableLinkRuxInFlowController = false,
                linkEnableDisplayableDefaultValuesInEce = false,
                linkSignUpOptInFeatureEnabled = false,
                linkSignUpOptInInitialValue = false,
                linkSupportedPaymentMethodsOnboardingEnabled = listOf("CARD"),
                linkBrand = LinkBrand.Link,
            )
        )

        val result = loader.load(
            initializationMode = PaymentElementLoader.InitializationMode.PaymentIntent("secret"),
            paymentSheetConfiguration = mockConfiguration(),
            metadata = PaymentElementLoader.Metadata(
                initializedViaCompose = false,
            ),
        ).getOrThrow()

        assertThat(result.paymentMethodMetadata.linkState?.signupMode).isNull()

        assertThat(eventReporter.loadStartedTurbine.awaitItem()).isNotNull()
        assertThat(eventReporter.loadSucceededTurbine.awaitItem()).isNotNull()
    }

    @Test
    fun `Disables Link inline signup if no valid funding source`() = runScenario {
        val loader = createPaymentElementLoader(
            stripeIntent = PaymentIntentFixtures.PI_REQUIRES_PAYMENT_METHOD.copy(
                linkFundingSources = listOf("us_bank_account")
            ),
            linkAccountState = AccountStatus.SignedOut,
        )

        val result = loader.load(
            initializationMode = PaymentElementLoader.InitializationMode.PaymentIntent("secret"),
            paymentSheetConfiguration = mockConfiguration(),
            metadata = PaymentElementLoader.Metadata(
                initializedViaCompose = false,
            ),
        ).getOrThrow()

        assertThat(result.paymentMethodMetadata.linkState?.signupMode).isNull()

        assertThat(eventReporter.loadStartedTurbine.awaitItem()).isNotNull()
        assertThat(eventReporter.loadSucceededTurbine.awaitItem()).isNotNull()
    }

    @Test
    fun `Disables Link inline signup if user already has an unverified account`() = runScenario {
        val loader = createPaymentElementLoader(
            linkAccountState = AccountStatus.NeedsVerification(),
        )

        val result = loader.load(
            initializationMode = PaymentElementLoader.InitializationMode.PaymentIntent("secret"),
            paymentSheetConfiguration = mockConfiguration(),
            metadata = PaymentElementLoader.Metadata(
                initializedViaCompose = false,
            ),
        ).getOrThrow()

        assertThat(result.paymentMethodMetadata.linkState?.signupMode).isNull()

        assertThat(eventReporter.loadStartedTurbine.awaitItem()).isNotNull()
        assertThat(eventReporter.loadSucceededTurbine.awaitItem()).isNotNull()
    }

    @Test
    fun `Disables Link inline signup if user already has an verified account`() = runScenario {
        val loader = createPaymentElementLoader(
            linkAccountState = AccountStatus.Verified(consentPresentation = null),
        )

        val result = loader.load(
            initializationMode = PaymentElementLoader.InitializationMode.PaymentIntent("secret"),
            paymentSheetConfiguration = mockConfiguration(),
            metadata = PaymentElementLoader.Metadata(
                initializedViaCompose = false,
            ),
        ).getOrThrow()

        assertThat(result.paymentMethodMetadata.linkState?.signupMode).isNull()

        assertThat(eventReporter.loadStartedTurbine.awaitItem()).isNotNull()
        assertThat(eventReporter.loadSucceededTurbine.awaitItem()).isNotNull()
    }

    @Test
    fun `Disables Link inline signup if there is an account error`() = runScenario {
        val loader = createPaymentElementLoader(
            linkAccountState = AccountStatus.Error(Exception()),
        )

        val result = loader.load(
            initializationMode = PaymentElementLoader.InitializationMode.PaymentIntent("secret"),
            paymentSheetConfiguration = mockConfiguration(),
            metadata = PaymentElementLoader.Metadata(
                initializedViaCompose = false,
            ),
        ).getOrThrow()

        assertThat(result.paymentMethodMetadata.linkState?.signupMode).isNull()

        assertThat(eventReporter.loadStartedTurbine.awaitItem()).isNotNull()
        assertThat(eventReporter.loadSucceededTurbine.awaitItem()).isNotNull()
    }

    @Test
    fun `Enables Link inline signup if valid card funding source`() = runScenario {
        val loader = createPaymentElementLoader(
            stripeIntent = PaymentIntentFixtures.PI_REQUIRES_PAYMENT_METHOD.copy(
                linkFundingSources = listOf("card"),
            ),
            linkAccountState = AccountStatus.SignedOut,
        )

        val result = loader.load(
            initializationMode = PaymentElementLoader.InitializationMode.PaymentIntent("secret"),
            paymentSheetConfiguration = mockConfiguration(),
            metadata = PaymentElementLoader.Metadata(
                initializedViaCompose = false,
            ),
        ).getOrThrow()

        assertThat(result.paymentMethodMetadata.linkState?.signupMode).isEqualTo(InsteadOfSaveForFutureUse)

        assertThat(eventReporter.loadStartedTurbine.awaitItem()).isNotNull()
        assertThat(eventReporter.loadSucceededTurbine.awaitItem()).isNotNull()
    }

    @Test
    fun `Enables Link inline signup if user has no account`() = runScenario {
        val loader = createPaymentElementLoader(
            linkAccountState = AccountStatus.SignedOut,
        )

        val result = loader.load(
            initializationMode = PaymentElementLoader.InitializationMode.PaymentIntent("secret"),
            paymentSheetConfiguration = mockConfiguration(),
            metadata = PaymentElementLoader.Metadata(
                initializedViaCompose = false,
            ),
        ).getOrThrow()

        assertThat(result.paymentMethodMetadata.linkState?.signupMode).isEqualTo(InsteadOfSaveForFutureUse)

        assertThat(eventReporter.loadStartedTurbine.awaitItem()).isNotNull()
        assertThat(eventReporter.loadSucceededTurbine.awaitItem()).isNotNull()
    }

    @Test
    fun `Uses shipping address phone number if checkbox is selected`() = runScenario {
        val billingDetails = PaymentSheet.BillingDetails(phone = "123-456-7890")

        val shippingDetails = AddressDetails(
            address = PaymentSheet.Address(country = "US"),
            phoneNumber = "098-765-4321",
            isCheckboxSelected = true,
        )

        val result = createPaymentElementLoader().load(
            initializationMode = PaymentElementLoader.InitializationMode.PaymentIntent("secret"),
            paymentSheetConfiguration = mockConfiguration(
                shippingDetails = shippingDetails,
                defaultBillingDetails = billingDetails,
            ),
            metadata = PaymentElementLoader.Metadata(
                initializedViaCompose = false,
            ),
        ).getOrThrow()

        assertThat(result.paymentMethodMetadata.linkState?.configuration?.customerInfo?.phone)
            .isEqualTo(shippingDetails.phoneNumber)

        assertThat(eventReporter.loadStartedTurbine.awaitItem()).isNotNull()
        assertThat(eventReporter.loadSucceededTurbine.awaitItem()).isNotNull()
    }

    @Test
    fun `Falls back to customer email if billing address email not provided`() = runScenario(
        customerRepo = FakeCustomerRepository(
            customer = CustomerFactory.create(email = "email@stripe.com"),
        ),
    ) {
        val loader = createPaymentElementLoader(
            stripeIntent = PaymentIntentFixtures.PI_REQUIRES_PAYMENT_METHOD.copy(
                setupFutureUsage = StripeIntent.Usage.OffSession,
            )
        )

        val result = loader.load(
            initializationMode = PaymentElementLoader.InitializationMode.PaymentIntent("secret"),
            paymentSheetConfiguration = mockConfiguration(
                customer = PaymentSheet.CustomerConfiguration(
                    id = "id",
                    ephemeralKeySecret = "ek_123",
                ),
            ),
            metadata = PaymentElementLoader.Metadata(
                initializedViaCompose = false,
            ),
        ).getOrThrow()

        customerRepository.getPaymentMethodsRequests.awaitItem()

        val request = customerRepository.retrieveCustomerRequests.awaitItem()
        assertThat(request.customerId).isEqualTo("id")
        assertThat(request.ephemeralKeySecret).isEqualTo("ek_123")

        assertThat(result.paymentMethodMetadata.linkState?.configuration?.customerInfo?.email)
            .isEqualTo("email@stripe.com")

        assertThat(eventReporter.loadStartedTurbine.awaitItem()).isNotNull()
        assertThat(eventReporter.loadSucceededTurbine.awaitItem()).isNotNull()
    }

    @Test
    fun `Should use filtered payment methods in loaded state`() {
        val unfilteredPaymentMethods = PaymentMethodFixtures.createCards(10)
        val filteredPaymentMethods = unfilteredPaymentMethods.takeLast(5)

        runFilterScenario(
            filteredPaymentMethods = filteredPaymentMethods,
        ) {
            val lastUsed = unfilteredPaymentMethods[6]
            loaderScenario.prefsRepository.setSavedSelection(SavedSelection.PaymentMethod(lastUsed.id))

            val loader = loaderScenario.createPaymentElementLoader(
                customerRepo = FakeCustomerRepository(paymentMethods = unfilteredPaymentMethods),
                paymentMethodFilter = paymentMethodFilterScenario.paymentMethodFilter,
            )

            val result = loader.load(
                initializationMode = PaymentElementLoader.InitializationMode.PaymentIntent("secret"),
                paymentSheetConfiguration = mockConfiguration(
                    customer = PaymentSheet.CustomerConfiguration(
                        id = "id",
                        ephemeralKeySecret = "ek_123",
                    ),
                ),
                metadata = PaymentElementLoader.Metadata(
                    initializedViaCompose = false,
                ),
            ).getOrThrow()

            val filterCall = paymentMethodFilterScenario.filterCalls.awaitItem()

            assertThat(filterCall.paymentMethods).isEqualTo(unfilteredPaymentMethods)
            assertThat(filterCall.params.billingDetailsCollectionConfiguration)
                .isEqualTo(PaymentSheet.BillingDetailsCollectionConfiguration())
            assertThat(filterCall.params.localSavedSelection.await())
                .isEqualTo(SavedSelection.PaymentMethod(lastUsed.id))
            assertThat(filterCall.params.remoteDefaultPaymentMethodId).isNull()
            assertThat(filterCall.params.cardBrandFilter).isEqualTo(
                PaymentSheetCardBrandFilter(PaymentSheet.CardBrandAcceptance.all())
            )
            assertThat(filterCall.params.cardFundingFilter).isEqualTo(
                PaymentSheetCardFundingFilter(PaymentSheet.CardFundingType.entries)
            )

            assertThat(result.customer?.paymentMethods).isEqualTo(filteredPaymentMethods)
        }
    }

    @Test
    fun `Pass last-used customer payment method to payment method filter`() = runFilterScenario {
        val paymentMethods = PaymentMethodFixtures.createCards(10)
        val lastUsed = paymentMethods[6]
        loaderScenario.prefsRepository.setSavedSelection(SavedSelection.PaymentMethod(lastUsed.id))

        val loader = loaderScenario.createPaymentElementLoader(
            customerRepo = FakeCustomerRepository(paymentMethods = paymentMethods),
            paymentMethodFilter = paymentMethodFilterScenario.paymentMethodFilter,
        )

        loader.load(
            initializationMode = PaymentElementLoader.InitializationMode.PaymentIntent("secret"),
            paymentSheetConfiguration = mockConfiguration(
                customer = PaymentSheet.CustomerConfiguration(
                    id = "id",
                    ephemeralKeySecret = "ek_123",
                ),
            ),
            metadata = PaymentElementLoader.Metadata(
                initializedViaCompose = false,
            ),
        )

        val filterCall = paymentMethodFilterScenario.filterCalls.awaitItem()

        assertThat(filterCall.params.localSavedSelection.await())
            .isEqualTo(SavedSelection.PaymentMethod(lastUsed.id))
    }

    @Test
    fun `Returns failure if StripeIntent does not contain any supported payment method type`() = runScenario {
        val loader = createPaymentElementLoader(
            stripeIntent = PaymentIntentFixtures.PI_REQUIRES_PAYMENT_METHOD.copy(
                paymentMethodTypes = listOf("gold", "silver", "bronze"),
            ),
        )

        val result = loader.load(
            initializationMode = PaymentElementLoader.InitializationMode.PaymentIntent("secret"),
            paymentSheetConfiguration = PaymentSheet.Configuration("Some Name"),
            metadata = PaymentElementLoader.Metadata(
                initializedViaCompose = false,
            ),
        ).exceptionOrNull()

        assertThat(result).isEqualTo(
            PaymentSheetLoadingException.NoPaymentMethodTypesAvailable(
                requested = "gold, silver, bronze",
            )
        )

        assertThat(eventReporter.loadStartedTurbine.awaitItem()).isNotNull()
        assertThat(eventReporter.loadFailedTurbine.awaitItem()).isNotNull()
    }

    @Test
    fun `load logs the server's log messages in order`() = runScenario(expectSuccessfulLoad = true) {
        loadWithServerLogMessages(listOf("First message", "Second message")).getOrThrow()

        assertThat(userFacingLogger.getLoggedMessages())
            .containsAtLeast("First message", "Second message")
            .inOrder()
    }

    @Test
    fun `load warns about unactivated payment method types when the SDK decides what to offer`() =
        runScenario(expectSuccessfulLoad = true) {
            createPaymentElementLoader(
                stripeIntent = PaymentIntentFixtures.PI_REQUIRES_PAYMENT_METHOD_WITHOUT_LINK.copy(
                    unactivatedPaymentMethods = listOf("klarna"),
                ),
            ).load(
                initializationMode = DEFAULT_INITIALIZATION_MODE,
                paymentSheetConfiguration = PaymentSheet.Configuration("Merchant"),
                metadata = PaymentElementLoader.Metadata(initializedViaCompose = false),
            ).getOrThrow()

            val warnings = userFacingLogger.getLoggedMessages()
                .filter { it.contains("not activated for live mode: [klarna]") }
            assertThat(warnings).hasSize(1)
        }

    @Test
    fun `load logs no server messages when the server sends none`() = runScenario(expectSuccessfulLoad = true) {
        loadWithServerLogMessages(logMessages = null).getOrThrow()

        assertThat(userFacingLogger.getLoggedMessages()).containsExactly(
            "GooglePayConfiguration is not set.",
            "Payment Element could not offer Link:\n  * Link is not supported by this Elements Session.",
        )
    }

    private suspend fun Scenario.loadWithServerLogMessages(
        logMessages: List<String>?,
    ): Result<PaymentElementLoader.State> {
        val session = MobileSession.Session(
            paymentMethodAvailability = MobileSession.PaymentMethodAvailability(
                paymentMethods = listOf(MobileSession.PaymentMethodEntry("card", display = null)),
                linkEnabled = false,
            ),
            logMessages = logMessages,
        )
        val elementsSession = ElementsSession.createFromFallback(
            stripeIntent = PaymentIntentFixtures.PI_REQUIRES_PAYMENT_METHOD_WITHOUT_LINK,
            sessionsError = null,
        ).copy(mobileSession = session)
        serverPaymentMethodAvailabilityEnabled.setEnabled(true)
        return try {
            createPaymentElementLoader(
                elementsSessionLoader = FakeElementsSessionLoader(elementsSession),
            ).load(
                initializationMode = DEFAULT_INITIALIZATION_MODE,
                paymentSheetConfiguration = PaymentSheet.Configuration("Merchant"),
                metadata = PaymentElementLoader.Metadata(initializedViaCompose = false),
            )
        } finally {
            serverPaymentMethodAvailabilityEnabled.reset()
        }
    }

    @Test
    fun `load reports an unusable PayPal server description`() =
        runScenario(expectSuccessfulLoad = true) {
            val errorReporter = FakeErrorReporter()
            loadWithEmptyLightIcons("paypal", errorReporter).getOrThrow()

            errorReporter.assertDroppedDescription("paypal", unsupportedValue = "icon:no_files", usedFallback = true)
        }

    @Test
    fun `load reports the dropped description even when no methods remain`() = runScenario {
        val errorReporter = FakeErrorReporter()
        val result = loadWithEmptyLightIcons("demo_pay", errorReporter)

        assertThat(result.exceptionOrNull())
            .isInstanceOf(PaymentSheetLoadingException.NoPaymentMethodTypesAvailable::class.java)
        errorReporter.assertDroppedDescription("demo_pay", unsupportedValue = "icon:no_files", usedFallback = false)
        eventReporter.loadStartedTurbine.awaitItem()
        eventReporter.loadFailedTurbine.awaitItem()
    }

    @Test
    fun `load reports an undescribed method the SDK can't show`() = runScenario {
        val errorReporter = FakeErrorReporter()
        val entry = MobileSession.PaymentMethodEntry("demo_pay", display = null)
        val result = loadWithMobileSessionEntry(entry, errorReporter)

        assertThat(result.exceptionOrNull())
            .isInstanceOf(PaymentSheetLoadingException.NoPaymentMethodTypesAvailable::class.java)
        errorReporter.assertDroppedDescription("demo_pay", unsupportedValue = null, usedFallback = false)
        eventReporter.loadStartedTurbine.awaitItem()
        eventReporter.loadFailedTurbine.awaitItem()
    }

    @Test
    fun `load doesn't report an undescribed method the SDK shows itself`() =
        runScenario(expectSuccessfulLoad = true) {
            val errorReporter = FakeErrorReporter()
            val entry = MobileSession.PaymentMethodEntry("card", display = null)
            loadWithMobileSessionEntry(entry, errorReporter).getOrThrow()

            errorReporter.ensureAllEventsConsumed()
        }

    private suspend fun Scenario.loadWithEmptyLightIcons(
        code: String,
        errorReporter: FakeErrorReporter,
    ): Result<PaymentElementLoader.State> {
        val display = MobileSession.PaymentMethodDisplay(
            label = "Server label",
            subtitle = null,
            icon = MobileSession.PaymentMethodIcon(emptyList(), null, MobileSession.IconRendering.ORIGINAL),
        )
        return loadWithMobileSessionEntry(MobileSession.PaymentMethodEntry(code, display), errorReporter)
    }

    private suspend fun Scenario.loadWithMobileSessionEntry(
        entry: MobileSession.PaymentMethodEntry,
        errorReporter: FakeErrorReporter,
    ): Result<PaymentElementLoader.State> {
        val session = MobileSession.Session(
            paymentMethodAvailability = MobileSession.PaymentMethodAvailability(
                paymentMethods = listOf(entry),
                linkEnabled = false,
            ),
            logMessages = null,
        )
        val elementsSession = ElementsSession.createFromFallback(
            stripeIntent = PaymentIntentFixtures.PI_REQUIRES_PAYMENT_METHOD_WITHOUT_LINK,
            sessionsError = null,
        ).copy(mobileSession = session)
        serverPaymentMethodAvailabilityEnabled.setEnabled(true)
        return try {
            createPaymentElementLoader(
                elementsSessionLoader = FakeElementsSessionLoader(elementsSession),
                errorReporter = errorReporter,
            ).load(
                initializationMode = DEFAULT_INITIALIZATION_MODE,
                paymentSheetConfiguration = PaymentSheet.Configuration("Merchant"),
                metadata = PaymentElementLoader.Metadata(initializedViaCompose = false),
            )
        } finally {
            serverPaymentMethodAvailabilityEnabled.reset()
        }
    }

    private suspend fun FakeErrorReporter.assertDroppedDescription(
        code: String,
        unsupportedValue: String?,
        usedFallback: Boolean,
    ) {
        val event = awaitCall()
        val expectedParams = buildMap {
            put("payment_method_type", code)
            if (unsupportedValue != null) {
                put("unsupported_value", unsupportedValue)
            }
            put("fell_back_to_native", usedFallback.toString())
        }
        assertThat(event.errorEvent.eventName).isEqualTo("mc_mobile_session_payment_method_dropped")
        assertThat(event.additionalNonPiiParams).isEqualTo(expectedParams)
        ensureAllEventsConsumed()
    }

    @Test
    fun `Returns failure if configuring deferred intent with negative amounts`() = runScenario {
        assertFailsWith<IllegalArgumentException>("Payment IntentConfiguration requires a positive amount.") {
            PaymentElementLoader.InitializationMode.DeferredIntent(
                intentConfiguration = PaymentSheet.IntentConfiguration(
                    mode = PaymentSheet.IntentConfiguration.Mode.Payment(
                        amount = -1099,
                        currency = "USD",
                        captureMethod = PaymentSheet.IntentConfiguration.CaptureMethod.Automatic,
                    ),
                ).build(),
            ).validate()
        }
    }

    @Test
    fun `Returns failure if configuring deferred intent with zero amounts`() = runScenario {
        assertFailsWith<IllegalArgumentException>("Payment IntentConfiguration requires a positive amount.") {
            PaymentElementLoader.InitializationMode.DeferredIntent(
                intentConfiguration = PaymentSheet.IntentConfiguration(
                    mode = PaymentSheet.IntentConfiguration.Mode.Payment(
                        amount = 0,
                        currency = "USD",
                        captureMethod = PaymentSheet.IntentConfiguration.CaptureMethod.Automatic,
                    ),
                ).build(),
            ).validate()
        }
    }

    @Test
    fun `CheckoutSession validate is a no-op`() = runScenario {
        PaymentElementLoader.InitializationMode.CheckoutSession(
            collectedEmail = null,
            instancesKey = "DefaultPaymentElementLoaderTest",
            checkoutSessionResponse = createCheckoutSessionResponse(canDetachPaymentMethod = true),
            configuredElements = emptyList(),
        ).validate()
    }

    @Test
    fun `CheckoutSession id property returns id from response`() = runScenario {
        val checkoutSession = PaymentElementLoader.InitializationMode.CheckoutSession(
            collectedEmail = null,
            instancesKey = "DefaultPaymentElementLoaderTest",
            checkoutSessionResponse = createCheckoutSessionResponse(canDetachPaymentMethod = true),
            configuredElements = emptyList(),
        )
        assertThat(checkoutSession.checkoutSessionResponse.id).isEqualTo(DEFAULT_CHECKOUT_SESSION_ID)
    }

    @Test
    fun `integrationMetadata returns checkout session with id from response`() = runScenario {
        val checkoutSession = PaymentElementLoader.InitializationMode.CheckoutSession(
            collectedEmail = null,
            instancesKey = "DefaultPaymentElementLoaderTest",
            checkoutSessionResponse = createCheckoutSessionResponse(canDetachPaymentMethod = true),
            configuredElements = emptyList(),
        )
        assertThat(checkoutSession.integrationMetadata(null))
            .isEqualTo(
                IntegrationMetadata.CheckoutSession(
                    collectedEmail = null,
                    instancesKey = "DefaultPaymentElementLoaderTest",
                    checkoutSessionResponse = checkoutSession.checkoutSessionResponse,
                )
            )
    }

    @Test
    fun `integrationMetadata returns intent first for payment intent`() = runScenario {
        val paymentIntent = PaymentElementLoader.InitializationMode.PaymentIntent("secret")
        assertThat(paymentIntent.integrationMetadata(null))
            .isEqualTo(IntegrationMetadata.IntentFirst("secret"))
        assertThat(paymentIntent.integrationMetadata(PaymentElementCallbacks.Builder().build()))
            .isEqualTo(IntegrationMetadata.IntentFirst("secret"))
    }

    @Test
    fun `integrationMetadata returns intent first for setup intent`() = runScenario {
        val setupIntent = PaymentElementLoader.InitializationMode.SetupIntent("secret")
        assertThat(setupIntent.integrationMetadata(null))
            .isEqualTo(IntegrationMetadata.IntentFirst("secret"))
        assertThat(setupIntent.integrationMetadata(PaymentElementCallbacks.Builder().build()))
            .isEqualTo(IntegrationMetadata.IntentFirst("secret"))
    }

    @Test
    @OptIn(SharedPaymentTokenSessionPreview::class)
    fun `integrationMetadata returns spt`() = runScenario {
        val intentConfiguration = PaymentSheet.IntentConfiguration(
            mode = PaymentSheet.IntentConfiguration.Mode.Payment(
                amount = 1234,
                currency = "cad",
                captureMethod = PaymentSheet.IntentConfiguration.CaptureMethod.Automatic,
            ),
        ).build()
        val initializationMode = PaymentElementLoader.InitializationMode.DeferredIntent(
            intentConfiguration = intentConfiguration
        )
        assertThat(
            initializationMode.integrationMetadata(
                PaymentElementCallbacks.Builder()
                    .preparePaymentMethodHandler { _, _ ->
                        error("Should not be called.")
                    }.build()
            )
        ).isEqualTo(IntegrationMetadata.DeferredIntent.WithSharedPaymentToken(intentConfiguration))
    }

    @Test
    fun `integrationMetadata returns confirmation token`() = runScenario {
        val intentConfiguration = PaymentSheet.IntentConfiguration(
            mode = PaymentSheet.IntentConfiguration.Mode.Payment(
                amount = 1234,
                currency = "cad",
                captureMethod = PaymentSheet.IntentConfiguration.CaptureMethod.Automatic,
            ),
        ).build()
        val initializationMode = PaymentElementLoader.InitializationMode.DeferredIntent(
            intentConfiguration = intentConfiguration
        )
        assertThat(
            initializationMode.integrationMetadata(
                PaymentElementCallbacks.Builder()
                    .createIntentCallback { _ ->
                        error("Should not be called.")
                    }.build()
            )
        ).isEqualTo(IntegrationMetadata.DeferredIntent.WithConfirmationToken(intentConfiguration))
    }

    @Test
    fun `integrationMetadata returns payment method`() = runScenario {
        val intentConfiguration = PaymentSheet.IntentConfiguration(
            mode = PaymentSheet.IntentConfiguration.Mode.Payment(
                amount = 1234,
                currency = "cad",
                captureMethod = PaymentSheet.IntentConfiguration.CaptureMethod.Automatic,
            ),
        ).build()
        val initializationMode = PaymentElementLoader.InitializationMode.DeferredIntent(
            intentConfiguration = intentConfiguration
        )
        assertThat(
            initializationMode.integrationMetadata(
                PaymentElementCallbacks.Builder()
                    .createIntentCallback { _, _ ->
                        error("Should not be called.")
                    }.build()
            )
        ).isEqualTo(IntegrationMetadata.DeferredIntent.WithPaymentMethod(intentConfiguration))
    }

    @Test
    fun `integrationMetadata throws when no callbacks set`() = runScenario {
        val initializationMode = PaymentElementLoader.InitializationMode.DeferredIntent(
            intentConfiguration = PaymentSheet.IntentConfiguration(
                mode = PaymentSheet.IntentConfiguration.Mode.Payment(
                    amount = 1234,
                    currency = "cad",
                    captureMethod = PaymentSheet.IntentConfiguration.CaptureMethod.Automatic,
                ),
            ).build(),
        )

        assertFailsWith<IllegalStateException>("No callback for deferred intent.") {
            initializationMode.integrationMetadata(null)
        }
        assertFailsWith<IllegalStateException>("No callback for deferred intent.") {
            initializationMode.integrationMetadata(PaymentElementCallbacks.Builder().build())
        }
    }

    @Test
    fun `integrationMetadata returns cryptoOnramp`() = runScenario {
        val initializationMode = PaymentElementLoader.InitializationMode.CryptoOnramp()
        assertThat(initializationMode.integrationMetadata(null))
            .isEqualTo(IntegrationMetadata.CryptoOnramp)
        assertThat(initializationMode.integrationMetadata(PaymentElementCallbacks.Builder().build()))
            .isEqualTo(IntegrationMetadata.CryptoOnramp)
    }

    @Test
    fun `Emits correct events when loading succeeds for non-deferred intent`() = runScenario {
        val loader = createPaymentElementLoader(
            linkSettings = createLinkSettings(passthroughModeEnabled = false),
        )
        val initializationMode = PaymentElementLoader.InitializationMode.PaymentIntent("secret")

        loader.load(
            initializationMode = initializationMode,
            paymentSheetConfiguration = PaymentSheet.Configuration(
                merchantDisplayName = "Some Name",
                customer = PaymentSheet.CustomerConfiguration(
                    id = "cus_123",
                    ephemeralKeySecret = "ek_123",
                ),
            ),
            metadata = PaymentElementLoader.Metadata(
                initializedViaCompose = false,
            ),
        )

        consumeLoadingEvents()

        assertThat(eventReporter.loadStartedTurbine.awaitItem().initializedViaCompose).isFalse()
        val loadSucceededCall = eventReporter.loadSucceededTurbine.awaitItem()
        assertThat(loadSucceededCall.paymentSelection)
            .isEqualTo(PaymentSelection.Saved(paymentMethod = PAYMENT_METHODS.first()))
    }

    @Test
    fun `Emits correct events when loading succeeds with saved LPM selection`() = runScenario {
        testSuccessfulLoadSendsEventsCorrectly(
            paymentSelection = PaymentSelection.Saved(
                paymentMethod = PAYMENT_METHODS.last()
            )
        )
    }

    @Test
    fun `Emits correct events when loading succeeds with saved Google Pay selection`() = runScenario {
        testSuccessfulLoadSendsEventsCorrectly(
            paymentSelection = PaymentSelection.GooglePay
        )
    }

    @Test
    fun `Emits correct events when loading succeeds with saved Link selection`() = runScenario {
        testSuccessfulLoadSendsEventsCorrectly(
            paymentSelection = PaymentSelection.Link(brand = LinkBrand.Link)
        )
    }

    @Test
    fun `Emits correct events when loading succeeds for deferred intent`() = runScenario {
        PaymentElementCallbackReferences[PAYMENT_ELEMENT_CALLBACKS_IDENTIFIER] = PaymentElementCallbacks.Builder()
            .createIntentCallback { _ ->
                error("Should not be called.")
            }
            .build()
        val loader = createPaymentElementLoader(
            linkSettings = createLinkSettings(passthroughModeEnabled = false),
        )
        val initializationMode = PaymentElementLoader.InitializationMode.DeferredIntent(
            intentConfiguration = PaymentSheet.IntentConfiguration(
                mode = PaymentSheet.IntentConfiguration.Mode.Payment(
                    amount = 1234,
                    currency = "cad",
                    captureMethod = PaymentSheet.IntentConfiguration.CaptureMethod.Automatic,
                ),
            ).build(),
        )

        loader.load(
            initializationMode = initializationMode,
            paymentSheetConfiguration = PaymentSheet.Configuration("Some Name"),
            metadata = PaymentElementLoader.Metadata(
                initializedViaCompose = true,
            ),
        )

        assertThat(eventReporter.loadStartedTurbine.awaitItem().initializedViaCompose).isTrue()
        val loadSucceededCall = eventReporter.loadSucceededTurbine.awaitItem()
        assertThat(loadSucceededCall.paymentSelection).isNull()
    }

    @Test
    fun `Fails to load when missing deferred intent callback`() = runScenario {
        val loader = createPaymentElementLoader(
            linkSettings = createLinkSettings(passthroughModeEnabled = false),
        )
        val initializationMode = PaymentElementLoader.InitializationMode.DeferredIntent(
            intentConfiguration = PaymentSheet.IntentConfiguration(
                mode = PaymentSheet.IntentConfiguration.Mode.Payment(
                    amount = 1234,
                    currency = "cad",
                    captureMethod = PaymentSheet.IntentConfiguration.CaptureMethod.Automatic,
                ),
            ).build(),
        )

        val result = loader.load(
            initializationMode = initializationMode,
            paymentSheetConfiguration = PaymentSheet.Configuration("Some Name"),
            metadata = PaymentElementLoader.Metadata(
                initializedViaCompose = true,
            ),
        ).exceptionOrNull()

        assertThat(result).isInstanceOf<IllegalStateException>()
        assertThat(result?.message).isEqualTo("No callback for deferred intent.")

        assertThat(eventReporter.loadStartedTurbine.awaitItem().initializedViaCompose).isTrue()
        val loadFailedCall = eventReporter.loadFailedTurbine.awaitItem()
        assertThat(loadFailedCall.error.message).isEqualTo("No callback for deferred intent.")
    }

    @Test
    fun `Emits correct events when loading fails for non-deferred intent`() = runScenario {
        val error = PaymentSheetLoadingException.MissingAmountOrCurrency
        val loader = createPaymentElementLoader(error = error)

        loader.load(
            initializationMode = PaymentElementLoader.InitializationMode.PaymentIntent("secret"),
            paymentSheetConfiguration = PaymentSheet.Configuration("Some Name"),
            metadata = PaymentElementLoader.Metadata(
                initializedViaCompose = false,
            ),
        )

        assertThat(eventReporter.loadStartedTurbine.awaitItem().initializedViaCompose).isFalse()
        assertThat(eventReporter.loadFailedTurbine.awaitItem().error).isEqualTo(error)
    }

    @Test
    fun `Emits correct events when loading fails for deferred intent`() = runScenario {
        PaymentElementCallbackReferences[PAYMENT_ELEMENT_CALLBACKS_IDENTIFIER] = PaymentElementCallbacks.Builder()
            .createIntentCallback { _ ->
                error("Should not be called.")
            }
            .build()
        val error = PaymentIntentInTerminalState(Canceled)
        val loader = createPaymentElementLoader(error = error)

        loader.load(
            initializationMode = PaymentElementLoader.InitializationMode.DeferredIntent(
                intentConfiguration = PaymentSheet.IntentConfiguration(
                    mode = PaymentSheet.IntentConfiguration.Mode.Payment(
                        amount = 1234,
                        currency = "cad",
                        captureMethod = PaymentSheet.IntentConfiguration.CaptureMethod.Automatic,
                    ),
                ).build(),
            ),
            paymentSheetConfiguration = PaymentSheet.Configuration("Some Name"),
            metadata = PaymentElementLoader.Metadata(
                initializedViaCompose = false,
            ),
        )

        assertThat(eventReporter.loadStartedTurbine.awaitItem().initializedViaCompose).isFalse()
        assertThat(eventReporter.loadFailedTurbine.awaitItem().error).isEqualTo(error)
    }

    @Test
    fun `Emits correct events when loading fails with invalid confirmation method`() = runScenario {
        PaymentElementCallbackReferences[PAYMENT_ELEMENT_CALLBACKS_IDENTIFIER] = PaymentElementCallbacks.Builder()
            .createIntentCallback { _ ->
                error("Should not be called.")
            }
            .build()
        val loader = createPaymentElementLoader(
            stripeIntent = PaymentIntentFixtures.PI_REQUIRES_PAYMENT_METHOD.copy(
                confirmationMethod = Manual,
            )
        )

        loader.load(
            initializationMode = PaymentElementLoader.InitializationMode.DeferredIntent(
                intentConfiguration = PaymentSheet.IntentConfiguration(
                    mode = PaymentSheet.IntentConfiguration.Mode.Payment(
                        amount = 1234,
                        currency = "cad",
                        captureMethod = PaymentSheet.IntentConfiguration.CaptureMethod.Automatic,
                    ),
                ).build(),
            ),
            paymentSheetConfiguration = PaymentSheet.Configuration("Some Name"),
            metadata = PaymentElementLoader.Metadata(
                initializedViaCompose = false,
            ),
        )

        assertThat(eventReporter.loadStartedTurbine.awaitItem().initializedViaCompose).isFalse()
        assertThat(eventReporter.loadFailedTurbine.awaitItem().error)
            .isEqualTo(PaymentSheetLoadingException.InvalidConfirmationMethod(Manual))
    }

    @Test
    fun `Emits correct events when we fallback to the core Stripe API`() = runScenario {
        val intent = PaymentIntentFixtures.PI_REQUIRES_PAYMENT_METHOD
        val error = APIConnectionException()

        val loader = createPaymentElementLoader(fallbackError = error)

        loader.load(
            initializationMode = PaymentElementLoader.InitializationMode.PaymentIntent(
                clientSecret = intent.clientSecret!!,
            ),
            paymentSheetConfiguration = PaymentSheet.Configuration("Some Name"),
            metadata = PaymentElementLoader.Metadata(
                initializedViaCompose = false,
            ),
        )

        assertThat(eventReporter.loadStartedTurbine.awaitItem().initializedViaCompose).isFalse()
        assertThat(eventReporter.elementsSessionLoadFailedTurbine.awaitItem().error).isEqualTo(error)
        assertThat(eventReporter.loadSucceededTurbine.awaitItem()).isNotNull()
    }

    @Test
    fun `Includes card brand choice state if feature is enabled`() = runScenario {
        val loader = createPaymentElementLoader(
            cardBrandChoice = ElementsSession.CardBrandChoice(
                eligible = true,
                preferredNetworks = listOf("cartes_bancaires"),
            ),
        )

        val result = loader.load(
            initializationMode = PaymentElementLoader.InitializationMode.PaymentIntent(
                clientSecret = PaymentSheetFixtures.PAYMENT_INTENT_CLIENT_SECRET.value,
            ),
            paymentSheetConfiguration = PaymentSheet.Configuration("Some Name"),
            metadata = PaymentElementLoader.Metadata(
                initializedViaCompose = false,
            ),
        ).getOrThrow()

        assertThat(result.paymentMethodMetadata.cbcEligibility)
            .isEqualTo(CardBrandChoiceEligibility.Eligible(listOf()))

        assertThat(eventReporter.loadStartedTurbine.awaitItem()).isNotNull()
        assertThat(eventReporter.loadSucceededTurbine.awaitItem()).isNotNull()
    }

    @Test
    fun `Returns correct Link signup mode if has used Link before`() = runScenario {
        val loader = createPaymentElementLoader(
            linkAccountState = AccountStatus.SignedOut,
            linkStore = FakeLinkStore(hasUsedLink = true),
            stripeIntent = PaymentIntentFixtures.PI_REQUIRES_PAYMENT_METHOD.copy(
                isLiveMode = true,
            ),
        )

        val result = loader.load(
            initializationMode = PaymentElementLoader.InitializationMode.PaymentIntent(
                clientSecret = PaymentSheetFixtures.PAYMENT_INTENT_CLIENT_SECRET.value,
            ),
            paymentSheetConfiguration = PaymentSheet.Configuration("Some Name"),
            metadata = PaymentElementLoader.Metadata(
                initializedViaCompose = false,
            ),
        ).getOrThrow()

        assertThat(result.paymentMethodMetadata.linkState?.signupMode).isNull()

        assertThat(eventReporter.loadStartedTurbine.awaitItem()).isNotNull()
        assertThat(eventReporter.loadSucceededTurbine.awaitItem()).isNotNull()
    }

    @Test
    fun `Returns correct Link signup mode if signup is disabled`() = runScenario {
        val loader = createPaymentElementLoader(
            linkAccountState = AccountStatus.SignedOut,
            linkSettings = ElementsSession.LinkSettings(
                linkFundingSources = listOf("CARD"),
                linkPassthroughModeEnabled = true,
                linkFlags = emptyMap(),
                linkMode = LinkMode.Passthrough,
                disableLinkSignup = true,
                linkConsumerIncentive = null,
                useAttestationEndpoints = false,
                suppress2faModal = false,
                disableLinkRuxInFlowController = false,
                linkEnableDisplayableDefaultValuesInEce = false,
                linkSignUpOptInFeatureEnabled = false,
                linkSignUpOptInInitialValue = false,
                linkSupportedPaymentMethodsOnboardingEnabled = listOf("CARD"),
                linkBrand = LinkBrand.Link,
            ),
            linkStore = FakeLinkStore(hasUsedLink = false),
        )

        val result = loader.load(
            initializationMode = PaymentElementLoader.InitializationMode.PaymentIntent(
                clientSecret = PaymentSheetFixtures.PAYMENT_INTENT_CLIENT_SECRET.value,
            ),
            paymentSheetConfiguration = PaymentSheet.Configuration("Some Name"),
            metadata = PaymentElementLoader.Metadata(
                initializedViaCompose = false,
            ),
        ).getOrThrow()

        assertThat(result.paymentMethodMetadata.linkState?.signupMode).isNull()

        assertThat(eventReporter.loadStartedTurbine.awaitItem()).isNotNull()
        assertThat(eventReporter.loadSucceededTurbine.awaitItem()).isNotNull()
    }

    @Test
    fun `Returns correct Link signup mode if not saving for future use`() = runScenario {
        val loader = createPaymentElementLoader(
            linkAccountState = AccountStatus.SignedOut,
        )

        val result = loader.load(
            initializationMode = PaymentElementLoader.InitializationMode.PaymentIntent(
                clientSecret = PaymentSheetFixtures.PAYMENT_INTENT_CLIENT_SECRET.value,
            ),
            paymentSheetConfiguration = PaymentSheet.Configuration("Some Name"),
            metadata = PaymentElementLoader.Metadata(
                initializedViaCompose = false,
            ),
        ).getOrThrow()

        assertThat(result.paymentMethodMetadata.linkState?.signupMode).isEqualTo(InsteadOfSaveForFutureUse)

        assertThat(eventReporter.loadStartedTurbine.awaitItem()).isNotNull()
        assertThat(eventReporter.loadSucceededTurbine.awaitItem()).isNotNull()
    }

    @Test
    fun `Returns correct Link signup mode if saving for future use`() = runScenario {
        val loader = createPaymentElementLoader(
            linkAccountState = AccountStatus.SignedOut,
        )

        val result = loader.load(
            initializationMode = PaymentElementLoader.InitializationMode.PaymentIntent(
                clientSecret = PaymentSheetFixtures.PAYMENT_INTENT_CLIENT_SECRET.value,
            ),
            paymentSheetConfiguration = PaymentSheet.Configuration(
                merchantDisplayName = "Some Name",
                customer = PaymentSheet.CustomerConfiguration(
                    id = "cus_123",
                    ephemeralKeySecret = "ek_123",
                ),
            ),
            metadata = PaymentElementLoader.Metadata(
                initializedViaCompose = false,
            ),
        ).getOrThrow()

        assertThat(result.paymentMethodMetadata.linkState?.signupMode).isEqualTo(AlongsideSaveForFutureUse)

        consumeLoadingEvents()

        assertThat(eventReporter.loadStartedTurbine.awaitItem()).isNotNull()
        assertThat(eventReporter.loadSucceededTurbine.awaitItem()).isNotNull()
    }

    @Test
    fun `Returns correct Link signup mode when payment sheet save is disabled`() = runScenario {
        val loader = createPaymentElementLoader(
            linkAccountState = AccountStatus.SignedOut,
            customer = createElementsSessionCustomer(
                isPaymentMethodSaveEnabled = false,
            )
        )

        val result = loader.load(
            initializationMode = DEFAULT_INITIALIZATION_MODE,
            paymentSheetConfiguration = CUSTOMER_SESSION_PAYMENT_SHEET_CONFIG,
            metadata = PaymentElementLoader.Metadata(
                initializedViaCompose = false,
            ),
        ).getOrThrow()

        assertThat(result.paymentMethodMetadata.linkState?.signupMode).isEqualTo(InsteadOfSaveForFutureUse)

        consumeLoadingEvents()

        assertThat(eventReporter.loadStartedTurbine.awaitItem()).isNotNull()
        assertThat(eventReporter.loadSucceededTurbine.awaitItem()).isNotNull()
    }

    @Test
    fun `Returns correct Link signup mode when payment sheet save is enabled`() = runScenario {
        val loader = createPaymentElementLoader(
            linkAccountState = AccountStatus.SignedOut,
            customer = createElementsSessionCustomer(
                isPaymentMethodSaveEnabled = true,
            )
        )

        val result = loader.load(
            initializationMode = DEFAULT_INITIALIZATION_MODE,
            paymentSheetConfiguration = CUSTOMER_SESSION_PAYMENT_SHEET_CONFIG,
            metadata = PaymentElementLoader.Metadata(
                initializedViaCompose = false,
            ),
        ).getOrThrow()

        assertThat(result.paymentMethodMetadata.linkState?.signupMode).isEqualTo(AlongsideSaveForFutureUse)

        consumeLoadingEvents()

        assertThat(eventReporter.loadStartedTurbine.awaitItem()).isNotNull()
        assertThat(eventReporter.loadSucceededTurbine.awaitItem()).isNotNull()
    }

    @Test
    fun `Returns InsteadOfSaveForFutureUse signup mode when linkSignUpOptInFeatureEnabled is true`() = runScenario {
        val loader = createPaymentElementLoader(
            linkAccountState = AccountStatus.SignedOut,
            linkSettings = createLinkSettings(
                passthroughModeEnabled = false,
                linkSignUpOptInFeatureEnabled = true
            )
        )

        val result = loader.load(
            initializationMode = DEFAULT_INITIALIZATION_MODE,
            paymentSheetConfiguration = DEFAULT_PAYMENT_SHEET_CONFIG.newBuilder()
                .defaultBillingDetails(
                    defaultBillingDetails = PaymentSheet.BillingDetails(
                        email = "john@doe.com",
                    )
                ).build(),
            metadata = PaymentElementLoader.Metadata(
                initializedViaCompose = false,
            ),
        ).getOrThrow()

        assertThat(result.paymentMethodMetadata.linkState?.signupMode).isEqualTo(InsteadOfSaveForFutureUse)

        consumeLoadingEvents()

        assertThat(eventReporter.loadStartedTurbine.awaitItem()).isNotNull()
        assertThat(eventReporter.loadSucceededTurbine.awaitItem()).isNotNull()
    }

    @Test
    fun `Returns InsteadOfSaveForFutureUse signup mode when linkSignUpOptInFeatureEnabled is true even with customer config`() =
        runScenario {
            val loader = createPaymentElementLoader(
                linkAccountState = AccountStatus.SignedOut,
                linkSettings = createLinkSettings(
                    passthroughModeEnabled = false,
                    linkSignUpOptInFeatureEnabled = true
                )
            )

            val result = loader.load(
                initializationMode = DEFAULT_INITIALIZATION_MODE,
                paymentSheetConfiguration = PaymentSheet.Configuration(
                    merchantDisplayName = "Some Name",
                    customer = PaymentSheet.CustomerConfiguration(
                        id = "cus_123",
                        ephemeralKeySecret = "ek_123",
                    ),
                    defaultBillingDetails = PaymentSheet.BillingDetails(
                        email = "john@doe.com",
                    ),
                ),
                metadata = PaymentElementLoader.Metadata(
                    initializedViaCompose = false,
                ),
            ).getOrThrow()

            // Even with customer config that would normally trigger AlongsideSaveForFutureUse,
            // the feature flag should override it to InsteadOfSaveForFutureUse
            assertThat(result.paymentMethodMetadata.linkState?.signupMode).isEqualTo(InsteadOfSaveForFutureUse)

            consumeLoadingEvents()

            assertThat(eventReporter.loadStartedTurbine.awaitItem()).isNotNull()
            assertThat(eventReporter.loadSucceededTurbine.awaitItem()).isNotNull()
        }

    @Test
    fun `Returns null signup mode when linkSignUpOptInFeatureEnabled is true but user has used Link`() = runScenario {
        val loader = createPaymentElementLoader(
            linkAccountState = AccountStatus.SignedOut,
            linkStore = FakeLinkStore(hasUsedLink = true),
            stripeIntent = PaymentIntentFixtures.PI_REQUIRES_PAYMENT_METHOD.copy(
                isLiveMode = true,
            ),
            linkSettings = createLinkSettings(
                passthroughModeEnabled = false,
                linkSignUpOptInFeatureEnabled = true
            )
        )

        val result = loader.load(
            initializationMode = DEFAULT_INITIALIZATION_MODE,
            paymentSheetConfiguration = DEFAULT_PAYMENT_SHEET_CONFIG,
            metadata = PaymentElementLoader.Metadata(
                initializedViaCompose = false,
            ),
        ).getOrThrow()

        // Feature flag should override the hasUsedLink check
        assertThat(result.paymentMethodMetadata.linkState?.signupMode).isEqualTo(null)

        consumeLoadingEvents()

        assertThat(eventReporter.loadStartedTurbine.awaitItem()).isNotNull()
        assertThat(eventReporter.loadSucceededTurbine.awaitItem()).isNotNull()
    }

    @Test
    fun `Returns null signup mode when linkSignUpOptInFeatureEnabled is true but signup is disabled`() = runScenario {
        val loader = createPaymentElementLoader(
            linkAccountState = AccountStatus.SignedOut,
            linkSettings = createLinkSettings(
                passthroughModeEnabled = false,
                linkSignUpOptInFeatureEnabled = true
            ).copy(disableLinkSignup = true)
        )

        val result = loader.load(
            initializationMode = DEFAULT_INITIALIZATION_MODE,
            paymentSheetConfiguration = DEFAULT_PAYMENT_SHEET_CONFIG,
            metadata = PaymentElementLoader.Metadata(
                initializedViaCompose = false,
            ),
        ).getOrThrow()

        // Feature flag should override the disableLinkSignup check
        assertThat(result.paymentMethodMetadata.linkState?.signupMode).isEqualTo(null)

        consumeLoadingEvents()

        assertThat(eventReporter.loadStartedTurbine.awaitItem()).isNotNull()
        assertThat(eventReporter.loadSucceededTurbine.awaitItem()).isNotNull()
    }

    @Test
    fun `Returns correct Link enablement based on card brand filtering`() = runScenario {
        testLinkEnablementWithCardBrandFiltering(
            passthroughModeEnabled = false,
            useNativeLink = true,
            expectedEnabled = true
        )
        testLinkEnablementWithCardBrandFiltering(
            passthroughModeEnabled = true,
            useNativeLink = true,
            expectedEnabled = true
        )
        testLinkEnablementWithCardBrandFiltering(
            passthroughModeEnabled = false,
            useNativeLink = false,
            expectedEnabled = true
        )
        testLinkEnablementWithCardBrandFiltering(
            passthroughModeEnabled = true,
            useNativeLink = false,
            expectedEnabled = false
        )
    }

    @Test
    fun `Retains all payment method when 'allowedCountries' is empty`() = runScenario {
        val paymentMethods = createCardsWithDifferentBillingDetails()

        val loader = createPaymentElementLoader(
            customer = createElementsSessionCustomer(
                paymentMethods = paymentMethods,
            ),
        )

        val result = loader.load(
            initializationMode = PaymentElementLoader.InitializationMode.PaymentIntent(
                clientSecret = "pi_123_secret_123"
            ),
            integrationConfiguration = PaymentElementLoader.Configuration.PaymentSheet(
                PaymentSheet.Configuration.Builder("Example, Inc.")
                    .billingDetailsCollectionConfiguration(
                        PaymentSheet.BillingDetailsCollectionConfiguration(
                            allowedCountries = emptySet(),
                        )
                    )
                    .customer(
                        PaymentSheet.CustomerConfiguration.createWithCustomerSession(
                            id = "cus_1",
                            clientSecret = "cuss_123",
                        )
                    )
                    .build()
            ),
            metadata = PaymentElementLoader.Metadata(
                initializedViaCompose = false,
            ),
        )

        val customerPaymentMethods = result.getOrNull()?.customer?.paymentMethods

        assertThat(customerPaymentMethods).isNotNull()
        assertThat(customerPaymentMethods).containsExactlyElementsIn(paymentMethods)

        consumeLoadingEvents()

        assertThat(eventReporter.loadStartedTurbine.awaitItem()).isNotNull()
        assertThat(eventReporter.loadSucceededTurbine.awaitItem()).isNotNull()
    }

    @Test
    fun `Passes merchant configured billing details configuration to filter`() = runFilterScenario {
        val paymentMethods = createCardsWithDifferentBillingDetails()

        val loader = loaderScenario.createPaymentElementLoader(
            customer = createElementsSessionCustomer(
                paymentMethods = paymentMethods,
            ),
            paymentMethodFilter = paymentMethodFilterScenario.paymentMethodFilter,
        )

        val billingDetailsCollectionConfiguration = PaymentSheet.BillingDetailsCollectionConfiguration(
            allowedCountries = setOf("CA", "mx"),
        )

        loader.load(
            initializationMode = PaymentElementLoader.InitializationMode.PaymentIntent(
                clientSecret = "pi_123_secret_123"
            ),
            integrationConfiguration = PaymentElementLoader.Configuration.PaymentSheet(
                PaymentSheet.Configuration.Builder("Example, Inc.")
                    .billingDetailsCollectionConfiguration(billingDetailsCollectionConfiguration)
                    .customer(
                        PaymentSheet.CustomerConfiguration.createWithCustomerSession(
                            id = "cus_1",
                            clientSecret = "cuss_123",
                        )
                    )
                    .build()
            ),
            metadata = PaymentElementLoader.Metadata(
                initializedViaCompose = false,
            ),
        )

        val filterCall = paymentMethodFilterScenario.filterCalls.awaitItem()

        assertThat(filterCall.params.billingDetailsCollectionConfiguration)
            .isEqualTo(billingDetailsCollectionConfiguration)
    }

    private suspend fun Scenario.testLinkEnablementWithCardBrandFiltering(
        passthroughModeEnabled: Boolean,
        useNativeLink: Boolean,
        expectedEnabled: Boolean,
    ) {
        val loader = createPaymentElementLoader(
            linkSettings = createLinkSettings(passthroughModeEnabled = passthroughModeEnabled),
            linkGate = FakeLinkGate().apply { setUseNativeLink(useNativeLink) }
        )

        val result = loader.load(
            initializationMode = PaymentElementLoader.InitializationMode.PaymentIntent(
                clientSecret = PaymentSheetFixtures.PAYMENT_INTENT_CLIENT_SECRET.value,
            ),
            paymentSheetConfiguration = PaymentSheet.Configuration(
                merchantDisplayName = "Some Name",
                cardBrandAcceptance = PaymentSheet.CardBrandAcceptance.disallowed(
                    listOf(
                        PaymentSheet.CardBrandAcceptance.BrandCategory.Amex
                    )
                )
            ),
            metadata = PaymentElementLoader.Metadata(
                initializedViaCompose = false,
            ),
        ).getOrThrow()

        if (expectedEnabled) {
            assertThat(result.paymentMethodMetadata.linkState).isNotNull()
        } else {
            assertThat(result.paymentMethodMetadata.linkState).isNull()
        }

        assertThat(eventReporter.loadStartedTurbine.awaitItem()).isNotNull()
        assertThat(eventReporter.loadSucceededTurbine.awaitItem()).isNotNull()
    }

    @Test
    fun `When EPMs are requested but not returned by elements session, no EPMs are used`() = runScenario {
        testExternalPaymentMethods(
            requestedExternalPaymentMethods = listOf("external_paypal"),
            externalPaymentMethodData = null,
            expectedExternalPaymentMethods = emptyList(),
            expectedLogMessages = listOf(
                "Requested external payment method external_paypal is not supported. View all available external " +
                    "payment methods here: https://docs.stripe.com/payments/external-payment-methods?" +
                    "platform=android#available-external-payment-methods"
            ),
        )
    }

    @Test
    fun `When EPMs are requested and returned by elements session, EPMs are used`() = runScenario {
        val requestedExternalPaymentMethods = listOf("external_venmo", "external_paypal")

        testExternalPaymentMethods(
            requestedExternalPaymentMethods,
            externalPaymentMethodData = PaymentSheetFixtures.PAYPAL_AND_VENMO_EXTERNAL_PAYMENT_METHOD_DATA,
            expectedExternalPaymentMethods = requestedExternalPaymentMethods,
            expectedLogMessages = emptyList(),
        )
    }

    @Test
    fun `When CPMs are requested and returned by elements session, CPMs are available`() = testCustomPaymentMethods(
        requestedCustomPaymentMethods = listOf(
            PaymentSheet.CustomPaymentMethod(
                id = "cpmt_123",
                subtitle = "Pay now".resolvableString,
                disableBillingDetailCollection = false,
            ),
            PaymentSheet.CustomPaymentMethod(
                id = "cpmt_456",
                subtitle = "Pay later".resolvableString,
                disableBillingDetailCollection = true,
            ),
            PaymentSheet.CustomPaymentMethod(
                id = "cpmt_789",
                subtitle = "Pay later".resolvableString,
                disableBillingDetailCollection = true,
            )
        ),
        returnedCustomPaymentMethods = listOf(
            ElementsSession.CustomPaymentMethod.Available(
                type = "cpmt_123",
                displayName = "CPM #1",
                logoUrl = "https://image1",
            ),
            ElementsSession.CustomPaymentMethod.Available(
                type = "cpmt_456",
                displayName = "CPM #2",
                logoUrl = "https://image2",
            ),
            ElementsSession.CustomPaymentMethod.Unavailable(
                type = "cpmt_789",
                error = "not_found",
            ),
        ),
        expectedCustomPaymentMethods = listOf(
            DisplayableCustomPaymentMethod(
                id = "cpmt_123",
                displayName = "CPM #1",
                subtitle = "Pay now".resolvableString,
                logoUrl = "https://image1",
                doesNotCollectBillingDetails = false,
            ),
            DisplayableCustomPaymentMethod(
                id = "cpmt_456",
                displayName = "CPM #2",
                subtitle = "Pay later".resolvableString,
                logoUrl = "https://image2",
                doesNotCollectBillingDetails = true,
            )
        ),
        expectedLogMessages = listOf(
            "Requested custom payment method cpmt_789 contained an " +
                "error \"not_found\"!"
        ),
    )

    @Test
    fun `When customer session configuration is provided, should pass it to 'ElementsSessionRepository'`() = runScenario {
        val repository = FakeElementsSessionRepository(
            stripeIntent = PaymentIntentFixtures.PI_REQUIRES_PAYMENT_METHOD,
            error = null,
            linkSettings = null,
        )

        val loader = createPaymentElementLoader(
            elementsSessionRepository = repository
        )

        loader.load(
            initializationMode = PaymentElementLoader.InitializationMode.PaymentIntent(
                clientSecret = "client_secret"
            ),
            paymentSheetConfiguration = PaymentSheet.Configuration(
                merchantDisplayName = "Merchant, Inc.",
                customer = PaymentSheet.CustomerConfiguration.createWithCustomerSession(
                    id = "cus_1",
                    clientSecret = "cuss_123",
                ),
            ),
            metadata = PaymentElementLoader.Metadata(
                initializedViaCompose = false,
            ),
        )

        assertThat(repository.lastParams?.customer).isEqualTo(
            PaymentSheet.CustomerConfiguration.createWithCustomerSession(
                id = "cus_1",
                clientSecret = "cuss_123",
            )
        )

        assertThat(eventReporter.loadStartedTurbine.awaitItem()).isNotNull()
        assertThat(eventReporter.loadFailedTurbine.awaitItem()).isNotNull()
    }

    @Test
    fun `When 'CustomerSession' config is provided, should use payment methods from elements_session and not fetch`() =
        runScenario {
            var attemptedToRetrievePaymentMethods = false

            val repository = FakeCustomerRepository(
                onGetPaymentMethods = {
                    attemptedToRetrievePaymentMethods = true
                    Result.success(listOf())
                }
            )

            val cards = PaymentMethodFactory.cards(4)
            val loader = createPaymentElementLoader(
                customerRepo = repository,
                customer = createElementsSessionCustomer(
                    paymentMethods = cards,
                    session = ElementsSession.Customer.Session(
                        id = "cuss_1",
                        customerId = "cus_1",
                        liveMode = false,
                        apiKey = "ek_123",
                        apiKeyExpiry = 555555555,
                        components = ElementsSession.Customer.Components(
                            mobilePaymentElement = ElementsSession.Customer.Components.MobilePaymentElement.Disabled,
                            customerSheet = ElementsSession.Customer.Components.CustomerSheet.Disabled,
                        ),
                    ),
                    defaultPaymentMethod = null,
                )
            )

            val state = loader.load(
                initializationMode = PaymentElementLoader.InitializationMode.PaymentIntent(
                    clientSecret = "client_secret"
                ),
                paymentSheetConfiguration = PaymentSheet.Configuration(
                    merchantDisplayName = "Merchant, Inc.",
                    customer = PaymentSheet.CustomerConfiguration.createWithCustomerSession(
                        id = "cus_1",
                        clientSecret = "cuss_123",
                    ),
                ),
                metadata = PaymentElementLoader.Metadata(
                    initializedViaCompose = false,
                ),
            ).getOrThrow()

            assertThat(attemptedToRetrievePaymentMethods).isFalse()

            assertThat(state.customer?.paymentMethods).isEqualTo(cards)

            assertThat(eventReporter.loadStartedTurbine.awaitItem()).isNotNull()
            assertThat(eventReporter.loadSucceededTurbine.awaitItem()).isNotNull()
        }

    @Test
    fun `When 'elements_session' has remove permissions enabled, should enable remove permissions in customerMetadata`() =
        runScenario {
            val loader = createPaymentElementLoader(
                customer = createElementsSessionCustomer(
                    paymentMethods = PaymentMethodFactory.cards(4),
                    session = createElementsSessionCustomerSession(
                        createEnabledMobilePaymentElement(
                            paymentMethodRemove =
                            ElementsSession.Customer.Components.PaymentMethodRemoveFeature.Enabled,
                            paymentMethodRemoveLast =
                            ElementsSession.Customer.Components.PaymentMethodRemoveLastFeature.Enabled,
                            isPaymentMethodSaveEnabled = false,
                            allowRedisplayOverride = null,
                        )
                    ),
                    defaultPaymentMethod = null,
                )
            )

            val state = loader.load(
                initializationMode = PaymentElementLoader.InitializationMode.PaymentIntent(
                    clientSecret = "client_secret"
                ),
                paymentSheetConfiguration = PaymentSheet.Configuration(
                    merchantDisplayName = "Merchant, Inc.",
                    customer = PaymentSheet.CustomerConfiguration.createWithCustomerSession(
                        id = "cus_1",
                        clientSecret = "cuss_123",
                    ),
                ),
                metadata = PaymentElementLoader.Metadata(
                    initializedViaCompose = false,
                ),
            ).getOrThrow()

            assertThat(state.paymentMethodMetadata.customerMetadata?.removePaymentMethod)
                .isEqualTo(PaymentMethodRemovePermission.Full)
            assertThat(state.paymentMethodMetadata.customerMetadata?.saveConsent)
                .isEqualTo(PaymentMethodSaveConsentBehavior.Disabled(overrideAllowRedisplay = null))
            assertThat(state.paymentMethodMetadata.customerMetadata?.canRemoveLastPaymentMethod)
                .isEqualTo(true)
            assertThat(state.paymentMethodMetadata.customerMetadata?.canUpdateCardExpiryAndBillingDetails)
                .isEqualTo(true)

            consumeLoadingEvents()

            assertThat(eventReporter.loadStartedTurbine.awaitItem()).isNotNull()
            assertThat(eventReporter.loadSucceededTurbine.awaitItem()).isNotNull()
        }

    @Test
    fun `When 'elements_session' has remove permissions disabled, should disable remove permissions in customerMetadata`() =
        runScenario {
            val loader = createPaymentElementLoader(
                customer = createElementsSessionCustomer(
                    paymentMethods = PaymentMethodFactory.cards(4),
                    session = createElementsSessionCustomerSession(
                        createEnabledMobilePaymentElement(
                            paymentMethodRemove =
                            ElementsSession.Customer.Components.PaymentMethodRemoveFeature.Disabled,
                            isPaymentMethodSaveEnabled = false,
                            paymentMethodRemoveLast =
                            ElementsSession.Customer.Components.PaymentMethodRemoveLastFeature.Enabled,
                            allowRedisplayOverride = null,
                        )
                    ),
                    defaultPaymentMethod = null,
                )
            )

            val state = loader.load(
                initializationMode = PaymentElementLoader.InitializationMode.PaymentIntent(
                    clientSecret = "client_secret"
                ),
                paymentSheetConfiguration = PaymentSheet.Configuration(
                    merchantDisplayName = "Merchant, Inc.",
                    customer = PaymentSheet.CustomerConfiguration.createWithCustomerSession(
                        id = "cus_1",
                        clientSecret = "cuss_123",
                    ),
                ),
                metadata = PaymentElementLoader.Metadata(
                    initializedViaCompose = false,
                ),
            ).getOrThrow()

            assertThat(state.paymentMethodMetadata.customerMetadata?.removePaymentMethod)
                .isEqualTo(PaymentMethodRemovePermission.None)
            assertThat(state.paymentMethodMetadata.customerMetadata?.saveConsent)
                .isEqualTo(PaymentMethodSaveConsentBehavior.Disabled(overrideAllowRedisplay = null))
            assertThat(state.paymentMethodMetadata.customerMetadata?.canRemoveLastPaymentMethod)
                .isEqualTo(true)
            assertThat(state.paymentMethodMetadata.customerMetadata?.canUpdateCardExpiryAndBillingDetails)
                .isEqualTo(true)

            consumeLoadingEvents()

            assertThat(eventReporter.loadStartedTurbine.awaitItem()).isNotNull()
            assertThat(eventReporter.loadSucceededTurbine.awaitItem()).isNotNull()
        }

    @Test
    fun `When 'elements_session' has Payment Sheet component disabled, should disable permissions in customerMetadata`() =
        runScenario {
            val loader = createPaymentElementLoader(
                customer = createElementsSessionCustomer(
                    paymentMethods = PaymentMethodFactory.cards(4),
                    session = createElementsSessionCustomerSession(
                        createEnabledMobilePaymentElement(
                            paymentMethodRemove =
                            ElementsSession.Customer.Components.PaymentMethodRemoveFeature.Disabled,
                            isPaymentMethodSaveEnabled = false,
                            paymentMethodRemoveLast =
                            ElementsSession.Customer.Components.PaymentMethodRemoveLastFeature.Enabled,
                            allowRedisplayOverride = null,
                        )
                    ),
                    defaultPaymentMethod = null,
                )
            )

            val state = loader.load(
                initializationMode = PaymentElementLoader.InitializationMode.PaymentIntent(
                    clientSecret = "client_secret"
                ),
                paymentSheetConfiguration = PaymentSheet.Configuration(
                    merchantDisplayName = "Merchant, Inc.",
                    customer = PaymentSheet.CustomerConfiguration.createWithCustomerSession(
                        id = "cus_1",
                        clientSecret = "cuss_123",
                    ),
                ),
                metadata = PaymentElementLoader.Metadata(
                    initializedViaCompose = false,
                ),
            ).getOrThrow()

            assertThat(state.paymentMethodMetadata.customerMetadata?.removePaymentMethod)
                .isEqualTo(PaymentMethodRemovePermission.None)
            assertThat(state.paymentMethodMetadata.customerMetadata?.saveConsent)
                .isEqualTo(PaymentMethodSaveConsentBehavior.Disabled(overrideAllowRedisplay = null))
            assertThat(state.paymentMethodMetadata.customerMetadata?.canRemoveLastPaymentMethod)
                .isEqualTo(true)
            assertThat(state.paymentMethodMetadata.customerMetadata?.canUpdateCardExpiryAndBillingDetails)
                .isEqualTo(true)

            consumeLoadingEvents()

            assertThat(eventReporter.loadStartedTurbine.awaitItem()).isNotNull()
            assertThat(eventReporter.loadSucceededTurbine.awaitItem()).isNotNull()
        }

    @Test
    fun `When 'elements_session' has partial remove permissions, should enable partial remove permissions in customerMetadata`() =
        runScenario {
            val loader = createPaymentElementLoader(
                customer = createElementsSessionCustomer(
                    paymentMethods = PaymentMethodFactory.cards(4),
                    session = createElementsSessionCustomerSession(
                        createEnabledMobilePaymentElement(
                            paymentMethodRemove =
                            ElementsSession.Customer.Components.PaymentMethodRemoveFeature.Partial,
                            isPaymentMethodSaveEnabled = false,
                            paymentMethodRemoveLast =
                            ElementsSession.Customer.Components.PaymentMethodRemoveLastFeature.Enabled,
                            allowRedisplayOverride = null,
                        )
                    ),
                    defaultPaymentMethod = null,
                )
            )

            val state = loader.load(
                initializationMode = PaymentElementLoader.InitializationMode.PaymentIntent(
                    clientSecret = "client_secret"
                ),
                paymentSheetConfiguration = PaymentSheet.Configuration(
                    merchantDisplayName = "Merchant, Inc.",
                    customer = PaymentSheet.CustomerConfiguration.createWithCustomerSession(
                        id = "cus_1",
                        clientSecret = "cuss_123",
                    ),
                ),
                metadata = PaymentElementLoader.Metadata(
                    initializedViaCompose = false,
                ),
            ).getOrThrow()

            assertThat(state.paymentMethodMetadata.customerMetadata?.removePaymentMethod)
                .isEqualTo(PaymentMethodRemovePermission.Partial)
            assertThat(state.paymentMethodMetadata.customerMetadata?.saveConsent)
                .isEqualTo(PaymentMethodSaveConsentBehavior.Disabled(overrideAllowRedisplay = null))
            assertThat(state.paymentMethodMetadata.customerMetadata?.canRemoveLastPaymentMethod)
                .isEqualTo(true)
            assertThat(state.paymentMethodMetadata.customerMetadata?.canUpdateCardExpiryAndBillingDetails)
                .isEqualTo(true)

            consumeLoadingEvents()

            assertThat(eventReporter.loadStartedTurbine.awaitItem()).isNotNull()
            assertThat(eventReporter.loadSucceededTurbine.awaitItem()).isNotNull()
        }

    @Test
    fun `customer session should have canUpdateCardExpiryAndBillingDetails permission enabled`() =
        runScenario {
            val loader = createPaymentElementLoader(
                customer = createElementsSessionCustomer(
                    paymentMethods = PaymentMethodFactory.cards(4),
                    session = createElementsSessionCustomerSession(
                        createEnabledMobilePaymentElement(
                            paymentMethodRemove =
                            ElementsSession.Customer.Components.PaymentMethodRemoveFeature.Disabled,
                            isPaymentMethodSaveEnabled = false,
                            paymentMethodRemoveLast =
                            ElementsSession.Customer.Components.PaymentMethodRemoveLastFeature.Enabled,
                            allowRedisplayOverride = null,
                        )
                    ),
                    defaultPaymentMethod = null,
                )
            )

            val state = loader.load(
                initializationMode = PaymentElementLoader.InitializationMode.PaymentIntent(
                    clientSecret = "client_secret"
                ),
                paymentSheetConfiguration = PaymentSheet.Configuration(
                    merchantDisplayName = "Merchant, Inc.",
                    customer = PaymentSheet.CustomerConfiguration.createWithCustomerSession(
                        id = "cus_1",
                        clientSecret = "cuss_123",
                    ),
                ),
                metadata = PaymentElementLoader.Metadata(
                    initializedViaCompose = false,
                ),
            ).getOrThrow()

            assertThat(state.paymentMethodMetadata.customerMetadata?.removePaymentMethod)
                .isEqualTo(PaymentMethodRemovePermission.None)
            assertThat(state.paymentMethodMetadata.customerMetadata?.saveConsent)
                .isEqualTo(PaymentMethodSaveConsentBehavior.Disabled(overrideAllowRedisplay = null))
            assertThat(state.paymentMethodMetadata.customerMetadata?.canRemoveLastPaymentMethod)
                .isEqualTo(true)
            assertThat(state.paymentMethodMetadata.customerMetadata?.canUpdateCardExpiryAndBillingDetails)
                .isEqualTo(true)

            consumeLoadingEvents()

            assertThat(eventReporter.loadStartedTurbine.awaitItem()).isNotNull()
            assertThat(eventReporter.loadSucceededTurbine.awaitItem()).isNotNull()
        }

    @Test
    fun `When 'LegacyEphemeralKey' config is provided, permissions should always be enabled and remove duplicates, payment method update should be disabled`() =
        runScenario {
            val state = createPaymentElementLoader().load(
                initializationMode = PaymentElementLoader.InitializationMode.PaymentIntent(
                    clientSecret = "client_secret"
                ),
                paymentSheetConfiguration = PaymentSheet.Configuration(
                    merchantDisplayName = "Merchant, Inc.",
                    customer = PaymentSheet.CustomerConfiguration(
                        id = "cus_1",
                        ephemeralKeySecret = "ek_123",
                    ),
                ),
                metadata = PaymentElementLoader.Metadata(
                    initializedViaCompose = false,
                ),
            ).getOrThrow()

            assertThat(state.paymentMethodMetadata.customerMetadata?.removePaymentMethod)
                .isEqualTo(PaymentMethodRemovePermission.Full)
            assertThat(state.paymentMethodMetadata.customerMetadata?.saveConsent)
                .isEqualTo(PaymentMethodSaveConsentBehavior.Legacy)
            assertThat(state.paymentMethodMetadata.customerMetadata?.canRemoveLastPaymentMethod)
                .isEqualTo(true)
            assertThat(state.paymentMethodMetadata.customerMetadata?.canUpdateCardExpiryAndBillingDetails)
                .isEqualTo(false)

            consumeLoadingEvents()

            assertThat(eventReporter.loadStartedTurbine.awaitItem()).isNotNull()
            assertThat(eventReporter.loadSucceededTurbine.awaitItem()).isNotNull()
        }

    @Test
    fun `When checkout session has canDetachPaymentMethod true, should enable remove permissions`() =
        testCheckoutSessionRemovePermission(
            canDetachPaymentMethod = true,
            expectedPermission = PaymentMethodRemovePermission.Full,
        )

    @Test
    fun `When checkout session has canDetachPaymentMethod false, should disable remove permissions`() =
        testCheckoutSessionRemovePermission(
            canDetachPaymentMethod = false,
            expectedPermission = PaymentMethodRemovePermission.None,
        )

    private fun testCheckoutSessionRemovePermission(
        canDetachPaymentMethod: Boolean,
        expectedPermission: PaymentMethodRemovePermission,
    ) {
        val checkoutSessionResponse = createCheckoutSessionResponse(
            canDetachPaymentMethod = canDetachPaymentMethod,
        )

        runScenario {
            val loader = createPaymentElementLoader()

            val state = loader.load(
                initializationMode = PaymentElementLoader.InitializationMode.CheckoutSession(
                    collectedEmail = null,
                    instancesKey = "DefaultPaymentElementLoaderTest",
                    checkoutSessionResponse = checkoutSessionResponse,
                    configuredElements = emptyList(),
                ),
                paymentSheetConfiguration = PaymentSheet.Configuration.Builder(
                    merchantDisplayName = "Merchant, Inc.",
                ).defaultBillingDetails(PaymentSheet.BillingDetails(email = "email@email.com"))
                    .build(),
                metadata = PaymentElementLoader.Metadata(
                    initializedViaCompose = false,
                ),
            ).getOrThrow()

            assertThat(state.paymentMethodMetadata.customerMetadata?.removePaymentMethod)
                .isEqualTo(expectedPermission)

            // When removal is permitted, CheckoutSession doesn't restrict removing the last one.
            assertThat(state.paymentMethodMetadata.customerMetadata?.canRemoveLastPaymentMethod)
                .isEqualTo(true)

            assertThat(eventReporter.loadStartedTurbine.awaitItem()).isNotNull()
            assertThat(eventReporter.loadSucceededTurbine.awaitItem()).isNotNull()
        }
    }

    @Test
    fun `When 'CustomerSession' config is provided but no customer object was returned in test mode, should report error and return error`() =
        runScenario {
            val errorReporter = FakeErrorReporter()

            val loader = createPaymentElementLoader(
                errorReporter = errorReporter,
                stripeIntent = PaymentIntentFixtures.PI_REQUIRES_PAYMENT_METHOD.copy(
                    isLiveMode = false
                )
            )

            val exception = loader.load(
                initializationMode = PaymentElementLoader.InitializationMode.PaymentIntent(
                    clientSecret = "client_secret"
                ),
                paymentSheetConfiguration = PaymentSheet.Configuration(
                    merchantDisplayName = "Merchant, Inc.",
                    customer = PaymentSheet.CustomerConfiguration.createWithCustomerSession(
                        id = "cus_1",
                        clientSecret = "cuss_123",
                    ),
                ),
                metadata = PaymentElementLoader.Metadata(
                    initializedViaCompose = false,
                ),
            ).exceptionOrNull()

            assertThat(exception).isInstanceOf<IllegalStateException>()

            assertThat(errorReporter.getLoggedErrors())
                .contains(
                    ErrorReporter
                        .UnexpectedErrorEvent
                        .PAYMENT_SHEET_LOADER_ELEMENTS_SESSION_CUSTOMER_NOT_FOUND
                        .eventName
                )

            assertThat(eventReporter.loadStartedTurbine.awaitItem()).isNotNull()
            assertThat(eventReporter.loadFailedTurbine.awaitItem()).isNotNull()
        }

    @Test
    fun `When 'CustomerSession' config is provided but no customer object was returned in live mode, should report error and continue with loading without customer`() =
        runScenario {
            val errorReporter = FakeErrorReporter()

            val loader = createPaymentElementLoader(
                errorReporter = errorReporter,
                stripeIntent = PaymentIntentFixtures.PI_REQUIRES_PAYMENT_METHOD.copy(
                    isLiveMode = true
                ),
                isLiveMode = true,
            )

            val state = loader.load(
                initializationMode = PaymentElementLoader.InitializationMode.PaymentIntent(
                    clientSecret = "client_secret"
                ),
                paymentSheetConfiguration = PaymentSheet.Configuration(
                    merchantDisplayName = "Merchant, Inc.",
                    customer = PaymentSheet.CustomerConfiguration.createWithCustomerSession(
                        id = "cus_1",
                        clientSecret = "cuss_123",
                    ),
                ),
                metadata = PaymentElementLoader.Metadata(
                    initializedViaCompose = false,
                ),
            ).getOrNull()

            assertThat(state).isNotNull()
            assertThat(state?.customer).isNull()

            assertThat(errorReporter.getLoggedErrors())
                .contains(
                    ErrorReporter
                        .UnexpectedErrorEvent
                        .PAYMENT_SHEET_LOADER_ELEMENTS_SESSION_CUSTOMER_NOT_FOUND
                        .eventName
                )

            assertThat(eventReporter.loadStartedTurbine.awaitItem()).isNotNull()
            assertThat(eventReporter.loadSucceededTurbine.awaitItem()).isNotNull()
        }

    @Test
    fun `When 'LegacyEphemeralKey' is provided, should fetch and use payment methods from 'CustomerRepository'`() =
        runScenario {
            var attemptedToRetrievePaymentMethods = false

            val cards = PaymentMethodFactory.cards(2)
            val repository = FakeCustomerRepository(
                onGetPaymentMethods = {
                    attemptedToRetrievePaymentMethods = true
                    Result.success(cards)
                }
            )

            val loader = createPaymentElementLoader(
                customerRepo = repository,
                customer = null
            )

            val state = loader.load(
                initializationMode = PaymentElementLoader.InitializationMode.PaymentIntent(
                    clientSecret = "client_secret"
                ),
                paymentSheetConfiguration = PaymentSheet.Configuration(
                    merchantDisplayName = "Merchant, Inc.",
                    customer = PaymentSheet.CustomerConfiguration(
                        id = "cus_1",
                        ephemeralKeySecret = "ek_123",
                    ),
                ),
                metadata = PaymentElementLoader.Metadata(
                    initializedViaCompose = false,
                ),
            ).getOrThrow()

            assertThat(attemptedToRetrievePaymentMethods).isTrue()

            assertThat(state.customer?.paymentMethods).isEqualTo(cards)

            assertThat(eventReporter.loadStartedTurbine.awaitItem()).isNotNull()
            assertThat(eventReporter.loadSucceededTurbine.awaitItem()).isNotNull()
        }

    @Test
    fun `When using 'LegacyEphemeralKey', payment methods should be filtered by supported saved payment methods`() =
        runScenario {
            val paymentMethods = PaymentMethodFixtures.createCards(2) +
                listOf(
                    PaymentMethodFixtures.SEPA_DEBIT_PAYMENT_METHOD,
                    PaymentMethodFixtures.AU_BECS_DEBIT,
                )

            val loader = createPaymentElementLoader(
                stripeIntent = PaymentIntentFixtures.PI_REQUIRES_PAYMENT_METHOD.copy(
                    paymentMethodTypes = listOf("card")
                ),
                customerRepo = FakeCustomerRepository(paymentMethods = paymentMethods),
            )

            val result = loader.load(
                initializationMode = PaymentElementLoader.InitializationMode.PaymentIntent("secret"),
                paymentSheetConfiguration = mockConfiguration(
                    customer = PaymentSheet.CustomerConfiguration(
                        id = "id",
                        ephemeralKeySecret = "ek_123",
                    ),
                    allowsDelayedPaymentMethods = true,
                ),
                metadata = PaymentElementLoader.Metadata(
                    initializedViaCompose = false,
                ),
            ).getOrThrow()

            val expectedPaymentMethods = paymentMethods.filter { paymentMethod ->
                paymentMethod.type?.code == PaymentMethod.Type.Card.code
            }

            assertThat(result.customer?.paymentMethods)
                .containsExactlyElementsIn(expectedPaymentMethods)

            consumeLoadingEvents()

            assertThat(eventReporter.loadStartedTurbine.awaitItem()).isNotNull()
            assertThat(eventReporter.loadSucceededTurbine.awaitItem()).isNotNull()
        }

    @Test
    fun `When using 'CustomerSession', pass last-used customer payment method to filter`() = runFilterScenario {
        val paymentMethods = PaymentMethodFixtures.createCards(10)
        val lastUsed = paymentMethods[6]

        loaderScenario.prefsRepository.setSavedSelection(SavedSelection.PaymentMethod(lastUsed.id))

        val loader = loaderScenario.createPaymentElementLoader(
            customer = createElementsSessionCustomer(
                paymentMethods = paymentMethods,
                session = ElementsSession.Customer.Session(
                    id = "cuss_1",
                    customerId = "cus_1",
                    liveMode = false,
                    apiKey = "ek_123",
                    apiKeyExpiry = 555555555,
                    components = ElementsSession.Customer.Components(
                        mobilePaymentElement = ElementsSession.Customer.Components.MobilePaymentElement.Disabled,
                        customerSheet = ElementsSession.Customer.Components.CustomerSheet.Disabled,
                    ),
                ),
                defaultPaymentMethod = null,
            ),
            paymentMethodFilter = paymentMethodFilterScenario.paymentMethodFilter,
        )

        loader.load(
            initializationMode = PaymentElementLoader.InitializationMode.PaymentIntent("secret"),
            paymentSheetConfiguration = mockConfiguration(
                customer = PaymentSheet.CustomerConfiguration.createWithCustomerSession(
                    id = "id",
                    clientSecret = "cuss_1",
                ),
            ),
            metadata = PaymentElementLoader.Metadata(
                initializedViaCompose = false,
            ),
        )

        val filterCall = paymentMethodFilterScenario.filterCalls.awaitItem()

        assertThat(filterCall.params.localSavedSelection.await())
            .isEqualTo(SavedSelection.PaymentMethod(lastUsed.id))
    }

    @Test
    fun `When using 'CustomerSession', payment methods should be filtered by supported saved payment methods`() =
        runScenario {
            val paymentMethods = PaymentMethodFixtures.createCards(2) +
                listOf(
                    PaymentMethodFixtures.SEPA_DEBIT_PAYMENT_METHOD,
                    PaymentMethodFixtures.LINK_PAYMENT_METHOD,
                    PaymentMethodFixtures.AU_BECS_DEBIT,
                )

            val loader = createPaymentElementLoader(
                stripeIntent = PaymentIntentFixtures.PI_REQUIRES_PAYMENT_METHOD.copy(
                    paymentMethodTypes = listOf("card", "link", "au_becs_debit", "sepa_debit")
                ),
                customer = createElementsSessionCustomer(
                    paymentMethods = paymentMethods,
                ),
            )

            val result = loader.load(
                initializationMode = PaymentElementLoader.InitializationMode.PaymentIntent("secret"),
                paymentSheetConfiguration = mockConfiguration(
                    customer = PaymentSheet.CustomerConfiguration.createWithCustomerSession(
                        id = "id",
                        clientSecret = "cuss_1",
                    ),
                    allowsDelayedPaymentMethods = true,
                ),
                metadata = PaymentElementLoader.Metadata(
                    initializedViaCompose = false,
                ),
            ).getOrThrow()

            val expectedPaymentMethods = paymentMethods.filter { paymentMethod ->
                paymentMethod != PaymentMethodFixtures.LINK_PAYMENT_METHOD &&
                    paymentMethod != PaymentMethodFixtures.AU_BECS_DEBIT
            }

            assertThat(result.customer?.paymentMethods)
                .containsExactlyElementsIn(expectedPaymentMethods)

            consumeLoadingEvents()

            assertThat(eventReporter.loadStartedTurbine.awaitItem()).isNotNull()
            assertThat(eventReporter.loadSucceededTurbine.awaitItem()).isNotNull()
        }

    @Test
    fun `When using 'CustomerSession' & no default billing details, elements session customer email is used for link state`() =
        runScenario {
            val customerEmail = "example@stripe.com"
            val loader = createPaymentElementLoader(
                customer = createElementsSessionCustomer(
                    paymentMethods = PaymentMethodFactory.cards(1),
                    email = customerEmail,
                    session = ElementsSession.Customer.Session(
                        id = "cuss_1",
                        customerId = "cus_1",
                        liveMode = false,
                        apiKey = "ek_123",
                        apiKeyExpiry = 555555555,
                        components = ElementsSession.Customer.Components(
                            mobilePaymentElement = ElementsSession.Customer.Components.MobilePaymentElement.Disabled,
                            customerSheet = ElementsSession.Customer.Components.CustomerSheet.Disabled,
                        ),
                    ),
                    defaultPaymentMethod = null,
                )
            )

            val result = loader.load(
                initializationMode = PaymentElementLoader.InitializationMode.PaymentIntent("secret"),
                paymentSheetConfiguration = mockConfiguration(
                    customer = PaymentSheet.CustomerConfiguration.createWithCustomerSession(
                        id = "id",
                        clientSecret = "cuss_1",
                    ),
                    defaultBillingDetails = null
                ),
                metadata = PaymentElementLoader.Metadata(
                    initializedViaCompose = false,
                ),
            )

            val linkState = result.getOrThrow().paymentMethodMetadata.linkState
            assertThat(linkState?.configuration?.customerInfo?.email).isEqualTo(customerEmail)

            assertThat(eventReporter.loadStartedTurbine.awaitItem()).isNotNull()
            assertThat(eventReporter.loadSucceededTurbine.awaitItem()).isNotNull()
        }

    @Test
    fun `When using 'CustomerSession' & has a default saved Stripe payment method, should call 'ElementsSessionRepository' with default id`() =
        runScenario {
            prefsRepository.setSavedSelection(SavedSelection.PaymentMethod("pm_1234321"))

            val repository = FakeElementsSessionRepository(
                stripeIntent = PaymentIntentFixtures.PI_REQUIRES_PAYMENT_METHOD,
                linkSettings = null,
                error = null,
            )

            val loader = createPaymentElementLoader(
                elementsSessionRepository = repository,
            )

            loader.load(
                initializationMode = PaymentElementLoader.InitializationMode.PaymentIntent("secret"),
                paymentSheetConfiguration = mockConfiguration(
                    customer = PaymentSheet.CustomerConfiguration.createWithCustomerSession(
                        id = "id",
                        clientSecret = "cuss_1",
                    ),
                ),
                metadata = PaymentElementLoader.Metadata(
                    initializedViaCompose = false,
                ),
            )

            assertThat(repository.lastParams?.savedPaymentMethodSelectionId)
                .isEqualTo("pm_1234321")

            assertThat(eventReporter.loadStartedTurbine.awaitItem()).isNotNull()
            assertThat(eventReporter.loadFailedTurbine.awaitItem()).isNotNull()
        }

    @OptIn(LinkDisallowFundingSourceCreationPreview::class)
    @Test
    fun `Passes Link disallowed funding source creation along to ElementsSessionRepository`() = runScenario {
        val repository = FakeElementsSessionRepository(
            stripeIntent = PaymentIntentFixtures.PI_REQUIRES_PAYMENT_METHOD,
            linkSettings = null,
            error = null,
        )

        val loader = createPaymentElementLoader(
            linkSettings = createLinkSettings(passthroughModeEnabled = false),
            elementsSessionRepository = repository,
        )

        val config = PaymentSheet.Configuration(
            merchantDisplayName = MERCHANT_DISPLAY_NAME,
            link = PaymentSheet.LinkConfiguration.Builder()
                .display(PaymentSheet.LinkConfiguration.Display.Automatic)
                .disallowFundingSourceCreation(setOf("somethingThatsNotAllowed"))
                .build(),
        )

        loader.load(
            initializationMode = PaymentElementLoader.InitializationMode.PaymentIntent(
                clientSecret = PaymentSheetFixtures.PAYMENT_INTENT_CLIENT_SECRET.value,
            ),
            paymentSheetConfiguration = config,
            metadata = PaymentElementLoader.Metadata(
                initializedViaCompose = false,
            ),
        ).getOrThrow()

        assertThat(repository.lastParams?.linkDisallowedFundingSourceCreation)
            .containsExactly("somethingThatsNotAllowed")

        assertThat(eventReporter.loadStartedTurbine.awaitItem()).isNotNull()
        assertThat(eventReporter.loadSucceededTurbine.awaitItem()).isNotNull()
    }

    @Test
    fun `When using 'CustomerSession' & has a default Google Pay payment method, should not call 'ElementsSessionRepository' with default id`() =
        runScenario {
            prefsRepository.setSavedSelection(SavedSelection.GooglePay)

            val repository = FakeElementsSessionRepository(
                stripeIntent = PaymentIntentFixtures.PI_REQUIRES_PAYMENT_METHOD,
                linkSettings = null,
                error = null,
            )

            val loader = createPaymentElementLoader(
                elementsSessionRepository = repository,
            )

            loader.load(
                initializationMode = PaymentElementLoader.InitializationMode.PaymentIntent("secret"),
                paymentSheetConfiguration = mockConfiguration(
                    customer = PaymentSheet.CustomerConfiguration.createWithCustomerSession(
                        id = "id",
                        clientSecret = "cuss_1",
                    ),
                ),
                metadata = PaymentElementLoader.Metadata(
                    initializedViaCompose = false,
                ),
            )

            assertThat(repository.lastParams?.savedPaymentMethodSelectionId).isNull()

            assertThat(eventReporter.loadStartedTurbine.awaitItem()).isNotNull()
            assertThat(eventReporter.loadFailedTurbine.awaitItem()).isNotNull()
        }

    @Test
    fun `When DefaultPaymentMethod is provided, should pass to payment method filter`() {
        val paymentMethods = PaymentMethodFixtures.createCards(10)
        val defaultPaymentMethod = paymentMethods[4].id

        runFilterScenario {
            val loader = loaderScenario.createPaymentElementLoader(
                customer = createElementsSessionCustomer(
                    paymentMethods = paymentMethodsForTestingOrdering,
                    session = createElementsSessionCustomerSession(
                        mobilePaymentElementComponent =
                        ElementsSession.Customer.Components.MobilePaymentElement.Enabled(
                            isPaymentMethodSetAsDefaultEnabled = true,
                            isPaymentMethodSaveEnabled = true,
                            paymentMethodRemove =
                            ElementsSession.Customer.Components.PaymentMethodRemoveFeature.Enabled,
                            paymentMethodRemoveLast =
                            ElementsSession.Customer.Components.PaymentMethodRemoveLastFeature.NotProvided,
                            allowRedisplayOverride = null,
                        ),
                    ),
                    defaultPaymentMethod = defaultPaymentMethod,
                ),
                paymentMethodFilter = paymentMethodFilterScenario.paymentMethodFilter,
            )

            loader.load(
                initializationMode = PaymentElementLoader.InitializationMode.PaymentIntent(
                    clientSecret = PaymentSheetFixtures.PAYMENT_INTENT_CLIENT_SECRET.value,
                ),
                paymentSheetConfiguration = PaymentSheet.Configuration.Builder(
                    merchantDisplayName = "Merchant, Inc."
                )
                    .customer(
                        customer = PaymentSheet.CustomerConfiguration.createWithCustomerSession(
                            id = "cus_1",
                            clientSecret = "cuss_123_secret_123"
                        )
                    )
                    .build(),
                metadata = PaymentElementLoader.Metadata(initializedViaCompose = false),
            )

            val filterCall = paymentMethodFilterScenario.filterCalls.awaitItem()

            assertThat(filterCall.params.remoteDefaultPaymentMethodId).isEqualTo(defaultPaymentMethod)
        }
    }

    @Test
    fun `When DefaultPaymentMethod not null, no saved selection, defaultPaymentMethod selected`() = runScenario {
        val defaultPaymentMethod = paymentMethodsForTestingOrdering[2]

        val result = getPaymentElementLoaderStateForTestingOfPaymentMethodsWithDefaultPaymentMethodId(
            lastUsedPaymentMethod = null,
            defaultPaymentMethod = defaultPaymentMethod,
        )

        assertThat((result.paymentSelection as? PaymentSelection.Saved)?.paymentMethod).isEqualTo(
            defaultPaymentMethod
        )
        preselectLinkExperiment.getSelectionCalls.expectNoEvents()
    }

    @Test
    fun `When DefaultPaymentMethod not null, saved selection, defaultPaymentMethod selected`() = runScenario {
        val defaultPaymentMethod = paymentMethodsForTestingOrdering[2]

        val result = getPaymentElementLoaderStateForTestingOfPaymentMethodsWithDefaultPaymentMethodId(
            lastUsedPaymentMethod = paymentMethodsForTestingOrdering[1],
            defaultPaymentMethod = defaultPaymentMethod,
        )

        assertThat((result.paymentSelection as? PaymentSelection.Saved)?.paymentMethod).isEqualTo(
            defaultPaymentMethod
        )
    }

    @Test
    fun `When DefaultPaymentMethod not null, saved selection is same as defaultPaymentMethod, defaultPaymentMethod selected`() =
        runScenario {
            val defaultPaymentMethod = paymentMethodsForTestingOrdering[2]

            val result = getPaymentElementLoaderStateForTestingOfPaymentMethodsWithDefaultPaymentMethodId(
                lastUsedPaymentMethod = paymentMethodsForTestingOrdering[2],
                defaultPaymentMethod = defaultPaymentMethod,
            )

            assertThat((result.paymentSelection as? PaymentSelection.Saved)?.paymentMethod).isEqualTo(
                defaultPaymentMethod
            )
        }

    @Test
    fun `When DefaultPaymentMethod null, no saved selection, order unchanged`() = runScenario {
        val result = getPaymentElementLoaderStateForTestingOfPaymentMethodsWithDefaultPaymentMethodId(
            lastUsedPaymentMethod = null,
            defaultPaymentMethod = null,
        )

        val observedElements = result.customer?.paymentMethods
        val expectedElements = paymentMethodsForTestingOrdering
        assertThat(observedElements).containsExactlyElementsIn(expectedElements).inOrder()
    }

    @Test
    fun `When DefaultPaymentMethod null, no saved selection, first payment method selected`() = runScenario {
        val firstPaymentMethod = paymentMethodsForTestingOrdering[0]

        val result = getPaymentElementLoaderStateForTestingOfPaymentMethodsWithDefaultPaymentMethodId(
            lastUsedPaymentMethod = null,
            defaultPaymentMethod = null,
        )

        assertThat((result.paymentSelection as? PaymentSelection.Saved)?.paymentMethod).isEqualTo(
            firstPaymentMethod
        )
    }

    @Test
    fun `When DefaultPaymentMethod null, saved selection first, order unchanged`() = runScenario {
        val result = getPaymentElementLoaderStateForTestingOfPaymentMethodsWithDefaultPaymentMethodId(
            lastUsedPaymentMethod = paymentMethodsForTestingOrdering[0],
            defaultPaymentMethod = null,
        )

        val observedElements = result.customer?.paymentMethods
        val expectedElements = paymentMethodsForTestingOrdering
        assertThat(observedElements).containsExactlyElementsIn(expectedElements).inOrder()
    }

    @Test
    fun `When DefaultPaymentMethod null, saved selection first, first payment method selected`() = runScenario {
        val firstPaymentMethod = paymentMethodsForTestingOrdering[0]

        val result = getPaymentElementLoaderStateForTestingOfPaymentMethodsWithDefaultPaymentMethodId(
            lastUsedPaymentMethod = paymentMethodsForTestingOrdering[0],
            defaultPaymentMethod = null,
        )

        assertThat((result.paymentSelection as? PaymentSelection.Saved)?.paymentMethod).isEqualTo(
            firstPaymentMethod
        )
    }

    @Test
    fun `When DefaultPaymentMethod null, saved selection not first, order unchanged`() = runScenario {
        val result = getPaymentElementLoaderStateForTestingOfPaymentMethodsWithDefaultPaymentMethodId(
            lastUsedPaymentMethod = paymentMethodsForTestingOrdering[1],
            defaultPaymentMethod = null,
        )

        val observedElements = result.customer?.paymentMethods
        val expectedElements = paymentMethodsForTestingOrdering
        assertThat(observedElements).containsExactlyElementsIn(expectedElements).inOrder()
    }

    @Test
    fun `When DefaultPaymentMethod null, saved selection not first, first payment method selected`() = runScenario {
        val firstPaymentMethod = paymentMethodsForTestingOrdering[0]

        val result = getPaymentElementLoaderStateForTestingOfPaymentMethodsWithDefaultPaymentMethodId(
            lastUsedPaymentMethod = paymentMethodsForTestingOrdering[1],
            defaultPaymentMethod = null,
        )

        assertThat((result.paymentSelection as? PaymentSelection.Saved)?.paymentMethod).isEqualTo(
            firstPaymentMethod
        )
    }

    @Test
    fun `When using 'LegacyEphemeralKey' & has a default saved Stripe payment method, should not call 'ElementsSessionRepository' with default id`() =
        runScenario {
            prefsRepository.setSavedSelection(SavedSelection.PaymentMethod("pm_1234321"))

            val repository = FakeElementsSessionRepository(
                stripeIntent = PaymentIntentFixtures.PI_REQUIRES_PAYMENT_METHOD,
                linkSettings = null,
                error = null,
            )

            val loader = createPaymentElementLoader(
                elementsSessionRepository = repository,
            )

            loader.load(
                initializationMode = PaymentElementLoader.InitializationMode.PaymentIntent("secret"),
                paymentSheetConfiguration = mockConfiguration(
                    customer = PaymentSheet.CustomerConfiguration(
                        id = "id",
                        ephemeralKeySecret = "ek_123",
                    ),
                ),
                metadata = PaymentElementLoader.Metadata(
                    initializedViaCompose = false,
                ),
            )

            assertThat(repository.lastParams?.savedPaymentMethodSelectionId).isNull()

            consumeLoadingEvents()

            assertThat(eventReporter.loadStartedTurbine.awaitItem()).isNotNull()
            assertThat(eventReporter.loadSucceededTurbine.awaitItem()).isNotNull()
        }

    @Test
    fun `Should pass merchant configured card brand filter settings to payment method filter`() = runFilterScenario {
        val loader = loaderScenario.createPaymentElementLoader(
            stripeIntent = PaymentIntentFixtures.PI_REQUIRES_PAYMENT_METHOD_WITHOUT_LINK,
            isGooglePayReady = true,
            paymentMethodFilter = paymentMethodFilterScenario.paymentMethodFilter,
        )

        val cardBrandAcceptance = PaymentSheet.CardBrandAcceptance.disallowed(
            listOf(PaymentSheet.CardBrandAcceptance.BrandCategory.Visa)
        )

        val config = PaymentSheetFixtures.CONFIG_CUSTOMER_WITH_GOOGLEPAY.newBuilder()
            .cardBrandAcceptance(cardBrandAcceptance)
            .build()

        loader.load(
            initializationMode = PaymentElementLoader.InitializationMode.PaymentIntent(
                clientSecret = PaymentSheetFixtures.PAYMENT_INTENT_CLIENT_SECRET.value,
            ),
            paymentSheetConfiguration = config,
            metadata = PaymentElementLoader.Metadata(
                initializedViaCompose = false,
            ),
        )

        val filterCall = paymentMethodFilterScenario.filterCalls.awaitItem()

        assertThat(filterCall.params.cardBrandFilter).isEqualTo(
            PaymentSheetCardBrandFilter(cardBrandAcceptance)
        )
    }

    @OptIn(CardFundingFilteringPrivatePreview::class)
    @Test
    fun `Should filter saved cards by allowed funding types when flag is enabled`() = testCardFundingFiltering(
        cardFundFilteringFlagEnabled = true,
    ) {
        val filterCall = filterCalls.awaitItem()

        assertThat(filterCall.params.cardFundingFilter).isEqualTo(
            PaymentSheetCardFundingFilter(
                allowedCardFundingTypes = listOf(PaymentSheet.CardFundingType.Credit)
            )
        )
    }

    @OptIn(CardFundingFilteringPrivatePreview::class)
    @Test
    fun `Should not filter saved cards when flag is disabled`() = testCardFundingFiltering(
        cardFundFilteringFlagEnabled = false,
    ) {
        val filterCall = filterCalls.awaitItem()

        assertThat(filterCall.params.cardFundingFilter).isEqualTo(
            PaymentSheetCardFundingFilter(
                allowedCardFundingTypes = PaymentSheet.CardFundingType.entries
            )
        )
    }

    @Test
    fun `Uses vertical payment method orientation when forced by elements session flag and layout is automatic`() =
        runScenario {
            val stripeIntent = PaymentIntentFixtures.PI_REQUIRES_PAYMENT_METHOD.copy(
                paymentMethodTypes = listOf("card", "klarna"),
            )
            val loader = createPaymentElementLoader(
                stripeIntent = stripeIntent,
                elementsSessionRepository = FakeElementsSessionRepository(
                    stripeIntent = stripeIntent,
                    error = null,
                    linkSettings = null,
                    flags = mapOf(
                        ElementsSession.Flag.ELEMENTS_MOBILE_FORCE_VERTICAL_PAYMENT_METHOD_LAYOUT to true,
                    ),
                ),
            )

            val config = PaymentSheetFixtures.CONFIG_MINIMUM.newBuilder()
                .paymentMethodLayout(PaymentSheet.PaymentMethodLayout.Automatic)
                .build()

            val result = loader.load(
                initializationMode = PaymentElementLoader.InitializationMode.PaymentIntent(
                    clientSecret = PaymentSheetFixtures.PAYMENT_INTENT_CLIENT_SECRET.value,
                ),
                paymentSheetConfiguration = config,
                metadata = PaymentElementLoader.Metadata(initializedViaCompose = false),
            ).getOrThrow()

            assertThat(result.paymentMethodMetadata.paymentMethodOrientation())
                .isEqualTo(PaymentMethodOrientation.Vertical)
            assertThat(eventReporter.loadStartedTurbine.awaitItem()).isNotNull()
            assertThat(eventReporter.loadSucceededTurbine.awaitItem()).isNotNull()
        }

    @Test
    fun `Uses horizontal payment method orientation for embedded when layout is horizontal`() = runScenario {
        val result = createPaymentElementLoader().loadEmbedded(PaymentSheet.PaymentMethodLayout.Horizontal)

        assertThat(result.paymentMethodMetadata.paymentMethodOrientation())
            .isEqualTo(PaymentMethodOrientation.Horizontal)
        assertThat(eventReporter.loadStartedTurbine.awaitItem()).isNotNull()
        assertThat(eventReporter.loadSucceededTurbine.awaitItem()).isNotNull()
    }

    @Test
    fun `Uses horizontal payment method orientation for embedded automatic layout with two payment methods`() =
        runScenario {
            val stripeIntent = PaymentIntentFixtures.PI_REQUIRES_PAYMENT_METHOD.copy(
                paymentMethodTypes = listOf("card", "cashapp"),
            )

            val result = createPaymentElementLoader(stripeIntent = stripeIntent)
                .loadEmbedded(PaymentSheet.PaymentMethodLayout.Automatic)

            assertThat(result.paymentMethodMetadata.paymentMethodOrientation())
                .isEqualTo(PaymentMethodOrientation.Horizontal)
            assertThat(eventReporter.loadStartedTurbine.awaitItem()).isNotNull()
            assertThat(eventReporter.loadSucceededTurbine.awaitItem()).isNotNull()
        }

    @Test
    fun `Uses vertical payment method orientation for embedded automatic layout with three payment methods`() =
        runScenario {
            val stripeIntent = PaymentIntentFixtures.PI_REQUIRES_PAYMENT_METHOD.copy(
                paymentMethodTypes = listOf("card", "cashapp", "klarna"),
            )

            val result = createPaymentElementLoader(stripeIntent = stripeIntent)
                .loadEmbedded(PaymentSheet.PaymentMethodLayout.Automatic)

            assertThat(result.paymentMethodMetadata.paymentMethodOrientation())
                .isEqualTo(PaymentMethodOrientation.Vertical)
            assertThat(eventReporter.loadStartedTurbine.awaitItem()).isNotNull()
            assertThat(eventReporter.loadSucceededTurbine.awaitItem()).isNotNull()
        }

    @Test
    fun `Forces vertical payment method orientation for embedded automatic layout when session flag is set`() =
        runScenario {
            val stripeIntent = PaymentIntentFixtures.PI_REQUIRES_PAYMENT_METHOD.copy(
                paymentMethodTypes = listOf("card", "cashapp"),
            )
            val loader = createPaymentElementLoader(
                stripeIntent = stripeIntent,
                elementsSessionRepository = FakeElementsSessionRepository(
                    stripeIntent = stripeIntent,
                    error = null,
                    linkSettings = null,
                    flags = mapOf(
                        ElementsSession.Flag.ELEMENTS_MOBILE_FORCE_VERTICAL_PAYMENT_METHOD_LAYOUT to true,
                    ),
                ),
            )

            val result = loader.loadEmbedded(PaymentSheet.PaymentMethodLayout.Automatic)

            assertThat(result.paymentMethodMetadata.paymentMethodOrientation())
                .isEqualTo(PaymentMethodOrientation.Vertical)
            assertThat(eventReporter.loadStartedTurbine.awaitItem()).isNotNull()
            assertThat(eventReporter.loadSucceededTurbine.awaitItem()).isNotNull()
        }

    private suspend fun PaymentElementLoader.loadEmbedded(
        paymentMethodLayout: PaymentSheet.PaymentMethodLayout,
    ): PaymentElementLoader.State {
        return load(
            initializationMode = PaymentElementLoader.InitializationMode.PaymentIntent(
                clientSecret = PaymentSheetFixtures.PAYMENT_INTENT_CLIENT_SECRET.value,
            ),
            integrationConfiguration = PaymentElementLoader.Configuration.Embedded(
                isRowSelectionImmediateAction = false,
                configuration = EmbeddedPaymentElement.Configuration.Builder(
                    merchantDisplayName = "Merchant, Inc.",
                ).build(),
                paymentMethodLayout = paymentMethodLayout,
            ),
            metadata = PaymentElementLoader.Metadata(initializedViaCompose = false),
        ).getOrThrow()
    }

    @OptIn(CardFundingFilteringPrivatePreview::class)
    private fun testCardFundingFiltering(
        cardFundFilteringFlagEnabled: Boolean?,
        block: suspend FakePaymentMethodFilter.Scenario.() -> Unit
    ) = runFilterScenario {
        val loader = loaderScenario.createPaymentElementLoader(
            stripeIntent = PaymentIntentFixtures.PI_REQUIRES_PAYMENT_METHOD_WITHOUT_LINK,
            isGooglePayReady = true,
            elementsSessionRepository = FakeElementsSessionRepository(
                stripeIntent = PaymentIntentFixtures.PI_REQUIRES_PAYMENT_METHOD_WITHOUT_LINK,
                error = null,
                linkSettings = null,
                flags = if (cardFundFilteringFlagEnabled != null) {
                    mapOf(
                        ElementsSession.Flag.ELEMENTS_MOBILE_CARD_FUND_FILTERING to cardFundFilteringFlagEnabled
                    )
                } else {
                    emptyMap()
                }
            ),
            paymentMethodFilter = paymentMethodFilterScenario.paymentMethodFilter,
        )

        val creditOnlyConfig = PaymentSheetFixtures.CONFIG_CUSTOMER_WITH_GOOGLEPAY.newBuilder()
            .allowedCardFundingTypes(listOf(PaymentSheet.CardFundingType.Credit))
            .build()

        loader.load(
            initializationMode = PaymentElementLoader.InitializationMode.PaymentIntent(
                clientSecret = PaymentSheetFixtures.PAYMENT_INTENT_CLIENT_SECRET.value,
            ),
            paymentSheetConfiguration = creditOnlyConfig,
            metadata = PaymentElementLoader.Metadata(initializedViaCompose = false),
        )

        block(paymentMethodFilterScenario)
    }

    @Test
    fun `When using 'LegacyEphemeralKey',last PM permission should be true if config value is true`() =
        removeLastPaymentMethodTest(
            customer = PaymentSheet.CustomerConfiguration(
                id = "cus_1",
                ephemeralKeySecret = "ek_123",
            ),
            canRemoveLastPaymentMethodFromConfig = true,
        ) { permissions ->
            assertThat(permissions.canRemoveLastPaymentMethod).isTrue()
        }

    @Test
    fun `When using 'CustomerSession', last PM permission should be true if server & config value is true`() =
        removeLastPaymentMethodTest(
            customer = PaymentSheet.CustomerConfiguration.createWithCustomerSession(
                id = "cus_1",
                clientSecret = "cuss_123",
            ),
            paymentMethodRemoveLastFeature =
            ElementsSession.Customer.Components.PaymentMethodRemoveLastFeature.Enabled,
            canRemoveLastPaymentMethodFromConfig = true,
        ) { permissions ->
            assertThat(permissions.canRemoveLastPaymentMethod).isTrue()
        }

    @Test
    fun `When using 'CustomerSession', last PM permission should be true if config value is true & no server value`() =
        removeLastPaymentMethodTest(
            customer = PaymentSheet.CustomerConfiguration.createWithCustomerSession(
                id = "cus_1",
                clientSecret = "cuss_123",
            ),
            paymentMethodRemoveLastFeature =
            ElementsSession.Customer.Components.PaymentMethodRemoveLastFeature.NotProvided,
            canRemoveLastPaymentMethodFromConfig = true,
        ) { permissions ->
            assertThat(permissions.canRemoveLastPaymentMethod).isTrue()
        }

    @Test
    fun `Sets client attribution metadata correctly in LinkState`() = runScenario {
        val loader = createPaymentElementLoader(
            stripeIntent = PaymentIntentFixtures.PI_REQUIRES_PAYMENT_METHOD,
            linkSettings = createLinkSettings(passthroughModeEnabled = false),
        )

        val config = PaymentSheet.Configuration(
            merchantDisplayName = MERCHANT_DISPLAY_NAME,
            link = PaymentSheet.LinkConfiguration(
                display = PaymentSheet.LinkConfiguration.Display.Automatic,
            ),
        )

        val result = loader.load(
            initializationMode = PaymentElementLoader.InitializationMode.PaymentIntent(
                clientSecret = PaymentSheetFixtures.PAYMENT_INTENT_CLIENT_SECRET.value,
            ),
            paymentSheetConfiguration = config,
            metadata = PaymentElementLoader.Metadata(
                initializedViaCompose = false,
            ),
        ).getOrThrow()

        assertThat(result.paymentMethodMetadata.linkState).isNotNull()
        assertThat(result.paymentMethodMetadata.linkState?.configuration?.clientAttributionMetadata).isNotNull()
        assertThat(result.paymentMethodMetadata.linkState?.configuration?.clientAttributionMetadata).isEqualTo(
            result.paymentMethodMetadata.clientAttributionMetadata
        )

        assertThat(eventReporter.loadStartedTurbine.awaitItem()).isNotNull()
        assertThat(eventReporter.loadSucceededTurbine.awaitItem()).isNotNull()
    }

    @Test
    fun `Allows Link if Link display is set to 'automatic'`() = runScenario {
        val loader = createPaymentElementLoader(
            stripeIntent = PaymentIntentFixtures.PI_REQUIRES_PAYMENT_METHOD,
            linkSettings = createLinkSettings(passthroughModeEnabled = false),
        )

        val config = PaymentSheet.Configuration(
            merchantDisplayName = MERCHANT_DISPLAY_NAME,
            link = PaymentSheet.LinkConfiguration(
                display = PaymentSheet.LinkConfiguration.Display.Automatic,
            ),
        )

        val result = loader.load(
            initializationMode = PaymentElementLoader.InitializationMode.PaymentIntent(
                clientSecret = PaymentSheetFixtures.PAYMENT_INTENT_CLIENT_SECRET.value,
            ),
            paymentSheetConfiguration = config,
            metadata = PaymentElementLoader.Metadata(
                initializedViaCompose = false,
            ),
        ).getOrThrow()

        assertThat(result.paymentMethodMetadata.linkState).isNotNull()
        assertThat(PaymentMethodsResolver.create(result.paymentMethodMetadata).supportedTypes).contains("link")

        assertThat(eventReporter.loadStartedTurbine.awaitItem()).isNotNull()
        assertThat(eventReporter.loadSucceededTurbine.awaitItem()).isNotNull()
    }

    @Test
    fun `Hides Link if Link display is set to 'never'`() = runScenario {
        val loader = createPaymentElementLoader(
            stripeIntent = PaymentIntentFixtures.PI_REQUIRES_PAYMENT_METHOD,
        )

        val config = PaymentSheet.Configuration(
            merchantDisplayName = MERCHANT_DISPLAY_NAME,
            link = PaymentSheet.LinkConfiguration(
                display = PaymentSheet.LinkConfiguration.Display.Never,
            ),
        )

        val result = loader.load(
            initializationMode = PaymentElementLoader.InitializationMode.PaymentIntent(
                clientSecret = PaymentSheetFixtures.PAYMENT_INTENT_CLIENT_SECRET.value,
            ),
            paymentSheetConfiguration = config,
            metadata = PaymentElementLoader.Metadata(
                initializedViaCompose = false,
            ),
        ).getOrThrow()

        assertThat(result.paymentMethodMetadata.linkState).isNull()
        assertThat(PaymentMethodsResolver.create(result.paymentMethodMetadata).supportedTypes).doesNotContain("link")

        assertThat(eventReporter.loadStartedTurbine.awaitItem()).isNotNull()
        assertThat(eventReporter.loadSucceededTurbine.awaitItem()).isNotNull()
    }

    @Test
    fun `Hides Link if using web flow and collecting extra billing details`() = runScenario {
        val linkGate = FakeLinkGate()
        linkGate.setUseNativeLink(false)

        val loader = createPaymentElementLoader(
            stripeIntent = PaymentIntentFixtures.PI_REQUIRES_PAYMENT_METHOD,
            linkSettings = createLinkSettings(
                passthroughModeEnabled = false,
                useAttestationEndpoints = false,
            ),
            linkGate = linkGate,
        )

        val config = PaymentSheet.Configuration(
            merchantDisplayName = MERCHANT_DISPLAY_NAME,
            billingDetailsCollectionConfiguration = PaymentSheet.BillingDetailsCollectionConfiguration(
                name = PaymentSheet.BillingDetailsCollectionConfiguration.CollectionMode.Always,
            ),
        )

        val result = loader.load(
            initializationMode = PaymentElementLoader.InitializationMode.PaymentIntent(
                clientSecret = PaymentSheetFixtures.PAYMENT_INTENT_CLIENT_SECRET.value,
            ),
            paymentSheetConfiguration = config,
            metadata = PaymentElementLoader.Metadata(
                initializedViaCompose = false,
            ),
        ).getOrThrow()

        assertThat(result.paymentMethodMetadata.linkState).isNull()

        assertThat(eventReporter.loadStartedTurbine.awaitItem()).isNotNull()
        assertThat(eventReporter.loadSucceededTurbine.awaitItem()).isNotNull()
    }

    @Test
    fun `Should call prepare on integrity manager when attestation endpoints are enabled`() = runScenario {
        val integrityRequestManager = FakeIntegrityRequestManager()

        val loader = createPaymentElementLoader(
            stripeIntent = PaymentIntentFixtures.PI_REQUIRES_PAYMENT_METHOD.copy(
                isLiveMode = true // In live mode, shouldWarmUpIntegrity depends on useAttestationEndpointsForLink
            ),
            linkSettings = createLinkSettings(
                passthroughModeEnabled = false
            ).copy(useAttestationEndpoints = true),
            integrityRequestManager = integrityRequestManager,
        )

        loader.load(
            initializationMode = PaymentElementLoader.InitializationMode.PaymentIntent(
                clientSecret = PaymentSheetFixtures.PAYMENT_INTENT_CLIENT_SECRET.value,
            ),
            paymentSheetConfiguration = PaymentSheet.Configuration("Some Name"),
            metadata = PaymentElementLoader.Metadata(
                initializedViaCompose = false,
            ),
        )

        // Verify prepare was called
        integrityRequestManager.awaitPrepareCall()
        integrityRequestManager.ensureAllEventsConsumed()

        assertThat(eventReporter.loadStartedTurbine.awaitItem()).isNotNull()
        assertThat(eventReporter.loadSucceededTurbine.awaitItem()).isNotNull()
    }

    @Test
    fun `Should not call prepare on integrity manager when attestation endpoints are disabled`() = runScenario {
        val integrityRequestManager = FakeIntegrityRequestManager()

        val loader = createPaymentElementLoader(
            stripeIntent = PaymentIntentFixtures.PI_REQUIRES_PAYMENT_METHOD.copy(
                isLiveMode = true // In live mode, shouldWarmUpIntegrity depends on useAttestationEndpointsForLink
            ),
            linkSettings = createLinkSettings(
                passthroughModeEnabled = false
            ).copy(useAttestationEndpoints = false),
            integrityRequestManager = integrityRequestManager,
        )

        loader.load(
            initializationMode = PaymentElementLoader.InitializationMode.PaymentIntent(
                clientSecret = PaymentSheetFixtures.PAYMENT_INTENT_CLIENT_SECRET.value,
            ),
            paymentSheetConfiguration = PaymentSheet.Configuration("Some Name"),
            metadata = PaymentElementLoader.Metadata(
                initializedViaCompose = false,
            ),
        )

        // Verify prepare was not called by ensuring all events are consumed (no calls made)
        integrityRequestManager.ensureAllEventsConsumed()

        assertThat(eventReporter.loadStartedTurbine.awaitItem()).isNotNull()
        assertThat(eventReporter.loadSucceededTurbine.awaitItem()).isNotNull()
    }

    @Test
    fun `Should call prepare on integrity manager in test mode when attestation endpoints are enabled`() = runScenario {
        val integrityRequestManager = FakeIntegrityRequestManager()

        val loader = createPaymentElementLoader(
            stripeIntent = PaymentIntentFixtures.PI_REQUIRES_PAYMENT_METHOD.copy(
                isLiveMode = false // In test mode, behavior depends on feature flag + useAttestationEndpointsForLink
            ),
            linkSettings = createLinkSettings(
                passthroughModeEnabled = false
            ).copy(useAttestationEndpoints = true),
            integrityRequestManager = integrityRequestManager,
        )

        loader.load(
            initializationMode = PaymentElementLoader.InitializationMode.PaymentIntent(
                clientSecret = PaymentSheetFixtures.PAYMENT_INTENT_CLIENT_SECRET.value,
            ),
            paymentSheetConfiguration = PaymentSheet.Configuration("Some Name"),
            metadata = PaymentElementLoader.Metadata(
                initializedViaCompose = false,
            ),
        )

        // In test mode with attestation endpoints enabled, prepare should still be called
        // (the exact behavior depends on the feature flag, but this tests the useAttestationEndpoints path)
        integrityRequestManager.awaitPrepareCall()
        integrityRequestManager.ensureAllEventsConsumed()

        assertThat(eventReporter.loadStartedTurbine.awaitItem()).isNotNull()
        assertThat(eventReporter.loadSucceededTurbine.awaitItem()).isNotNull()
    }

    @Test
    fun `checkout payment element does not log pmm exposure or fetch messaging`() = runScenario {
        assertCheckoutDoesNotLoadPaymentMethodMessaging(
            integrationConfiguration = PaymentElementLoader.Configuration.Embedded(
                isRowSelectionImmediateAction = false,
                configuration = EmbeddedPaymentElement.Configuration.Builder("Merchant").build(),
                paymentMethodLayout = PaymentSheet.PaymentMethodLayout.Horizontal,
            ),
        )
    }

    @Test
    fun `express checkout element does not log pmm exposure or fetch messaging`() = runScenario {
        assertCheckoutDoesNotLoadPaymentMethodMessaging(
            integrationConfiguration = PaymentElementLoader.Configuration.ExpressCheckoutElement(
                commonConfiguration = PaymentSheet.Configuration("Merchant").asCommonConfiguration(),
            ),
        )
    }

    @Test
    fun `checkout Payment Element metadata uses the Payment Element subtype`() = runScenario {
        val clientAttributionMetadata = loadCheckoutSessionClientAttributionMetadata(
            integrationConfiguration = PaymentElementLoader.Configuration.Embedded(
                isRowSelectionImmediateAction = false,
                configuration = EmbeddedPaymentElement.Configuration.Builder("Merchant").build(),
                paymentMethodLayout = PaymentSheet.PaymentMethodLayout.Horizontal,
            ),
        )

        assertThat(clientAttributionMetadata.toParamMap()["merchant_integration_subtype"])
            .isEqualTo("mobile-payment-element")
    }

    @Test
    fun `Express Checkout Element metadata uses the Express Checkout subtype`() = runScenario {
        val clientAttributionMetadata = loadCheckoutSessionClientAttributionMetadata(
            integrationConfiguration = PaymentElementLoader.Configuration.ExpressCheckoutElement(
                commonConfiguration = PaymentSheet.Configuration("Merchant").asCommonConfiguration(),
            ),
        )

        assertThat(clientAttributionMetadata.toParamMap()["merchant_integration_subtype"])
            .isEqualTo("mobile-express-checkout-element")
    }

    private suspend fun Scenario.loadCheckoutSessionClientAttributionMetadata(
        integrationConfiguration: PaymentElementLoader.Configuration,
    ): ClientAttributionMetadata {
        val configuredElements = listOf(
            "mobile-payment-element",
            "mobile-express-checkout-element",
        )
        val checkoutSessionResponse = createCheckoutSessionResponse(canDetachPaymentMethod = true).copy(
            configId = "cfg_checkout_123",
            automaticPaymentMethodTypes = true,
        )

        val result = createPaymentElementLoader().load(
            initializationMode = PaymentElementLoader.InitializationMode.CheckoutSession(
                instancesKey = "DefaultPaymentElementLoaderTest",
                checkoutSessionResponse = checkoutSessionResponse,
                collectedEmail = null,
                configuredElements = configuredElements,
            ),
            integrationConfiguration = integrationConfiguration,
            metadata = PaymentElementLoader.Metadata(initializedViaCompose = false),
        ).getOrThrow()

        consumeLoadingEvents()
        assertThat(eventReporter.loadStartedTurbine.awaitItem()).isNotNull()
        assertThat(eventReporter.loadSucceededTurbine.awaitItem()).isNotNull()

        return result.paymentMethodMetadata.clientAttributionMetadata
    }

    private suspend fun Scenario.assertCheckoutDoesNotLoadPaymentMethodMessaging(
        integrationConfiguration: PaymentElementLoader.Configuration,
    ) {
        val helper = FakePaymentMethodMessagePromotionsHelper()
        val handler = FakePaymentMethodMessagePromotionsExperimentHandler()
        val response = createCheckoutSessionResponse(canDetachPaymentMethod = true)
        val experimentsData = ElementsSession.ExperimentsData(
            arbId = "arb123",
            experimentAssignments = mapOf(
                ExperimentAssignment.OCS_MOBILE_PAYMENT_METHOD_MESSAGING_PROMOTIONS to "treatment"
            ),
        )
        val loader = createPaymentElementLoader(
            paymentMethodMessagePromotionsHelper = helper,
            paymentMethodMessageExperimentHandler = handler,
        )

        val state = loader.load(
            initializationMode = PaymentElementLoader.InitializationMode.CheckoutSession(
                instancesKey = "DefaultPaymentElementLoaderTest",
                checkoutSessionResponse = response.copy(
                    elementsSession = requireNotNull(response.elementsSession).copy(experimentsData = experimentsData),
                ),
                collectedEmail = null,
                configuredElements = emptyList(),
            ),
            integrationConfiguration = integrationConfiguration,
            metadata = PaymentElementLoader.Metadata(initializedViaCompose = false),
        ).getOrThrow()

        assertThat(state.paymentMethodMetadata.experimentsData).isEqualTo(experimentsData)
        helper.calls.ensureAllEventsConsumed()
        handler.logExposureCalls.ensureAllEventsConsumed()
        assertThat(eventReporter.loadStartedTurbine.awaitItem()).isNotNull()
        assertThat(eventReporter.loadSucceededTurbine.awaitItem()).isNotNull()
    }

    @Test
    fun `logs exposure and fetches messaging for pmm experiment treatment group`() = runScenario {
        val reporter = FakeEventReporter()
        val handler = DefaultPaymentMethodMessagePromotionsExperimentHandler(
            eventReporter = reporter,
            mode = EventReporter.Mode.Complete
        )
        val helper = FakePaymentMethodMessagePromotionsHelper()
        val loader = createPaymentElementLoader(
            elementsSessionRepository = FakeElementsSessionRepository(
                stripeIntent = PaymentIntentFixtures.PI_REQUIRES_PAYMENT_METHOD,
                error = null,
                linkSettings = null,
                experimentsData = ElementsSession.ExperimentsData(
                    arbId = "arb123",
                    experimentAssignments = mapOf(
                        ElementsSession.ExperimentAssignment.OCS_MOBILE_PAYMENT_METHOD_MESSAGING_PROMOTIONS to
                            "treatment"
                    )
                )
            ),
            paymentMethodMessagePromotionsHelper = helper,
            paymentMethodMessageExperimentHandler = handler
        )
        loader.load(
            initializationMode = PaymentElementLoader.InitializationMode.PaymentIntent(
                clientSecret = PaymentSheetFixtures.PAYMENT_INTENT_CLIENT_SECRET.value,
            ),
            paymentSheetConfiguration = PaymentSheet.Configuration("Some Name"),
            metadata = PaymentElementLoader.Metadata(
                initializedViaCompose = false,
            )
        )

        assertThat(helper.calls.awaitItem()).isNotNull()
        val exposure = reporter.experimentExposureCalls.awaitItem()
        assertThat(exposure.experiment.group).isEqualTo("treatment")
        assertThat(eventReporter.loadStartedTurbine.awaitItem()).isNotNull()
        assertThat(eventReporter.loadSucceededTurbine.awaitItem()).isNotNull()
    }

    @Test
    fun `starts fetching featured institutions with the loaded payment method metadata`() = runScenario {
        val featuredInstitutionsHelper = FakeFeaturedInstitutionsHelper()
        val loader = createPaymentElementLoader(
            featuredInstitutionsHelper = featuredInstitutionsHelper,
        )

        val state = loader.load(
            initializationMode = PaymentElementLoader.InitializationMode.PaymentIntent(
                clientSecret = PaymentSheetFixtures.PAYMENT_INTENT_CLIENT_SECRET.value,
            ),
            paymentSheetConfiguration = PaymentSheet.Configuration("Some Name"),
            metadata = PaymentElementLoader.Metadata(
                initializedViaCompose = false,
            )
        ).getOrThrow()

        assertThat(featuredInstitutionsHelper.fetchCalls.awaitItem()).isEqualTo(state.paymentMethodMetadata)
        assertThat(eventReporter.loadStartedTurbine.awaitItem()).isNotNull()
        assertThat(eventReporter.loadSucceededTurbine.awaitItem()).isNotNull()
    }

    @Test
    fun `logs exposure does not fetch messaging for pmm experiment control group`() = runScenario {
        val reporter = FakeEventReporter()
        val handler = DefaultPaymentMethodMessagePromotionsExperimentHandler(
            eventReporter = reporter,
            mode = EventReporter.Mode.Complete
        )
        val helper = FakePaymentMethodMessagePromotionsHelper()
        val loader = createPaymentElementLoader(
            elementsSessionRepository = FakeElementsSessionRepository(
                stripeIntent = PaymentIntentFixtures.PI_REQUIRES_PAYMENT_METHOD,
                error = null,
                linkSettings = null,
                experimentsData = ElementsSession.ExperimentsData(
                    arbId = "arb123",
                    experimentAssignments = mapOf(
                        ElementsSession.ExperimentAssignment.OCS_MOBILE_PAYMENT_METHOD_MESSAGING_PROMOTIONS to
                            "control"
                    )
                )
            ),
            paymentMethodMessagePromotionsHelper = helper,
            paymentMethodMessageExperimentHandler = handler
        )
        loader.load(
            initializationMode = PaymentElementLoader.InitializationMode.PaymentIntent(
                clientSecret = PaymentSheetFixtures.PAYMENT_INTENT_CLIENT_SECRET.value,
            ),
            paymentSheetConfiguration = PaymentSheet.Configuration("Some Name"),
            metadata = PaymentElementLoader.Metadata(
                initializedViaCompose = false,
            )
        )
        helper.calls.expectNoEvents()
        val exposure = reporter.experimentExposureCalls.awaitItem()
        assertThat(exposure.experiment.group).isEqualTo("control")
        assertThat(eventReporter.loadStartedTurbine.awaitItem()).isNotNull()
        assertThat(eventReporter.loadSucceededTurbine.awaitItem()).isNotNull()
    }

    @Test
    fun `does not log exposure or fetch messaging if not assigned to pmm experiment`() = runScenario {
        val reporter = FakeEventReporter()
        val handler = DefaultPaymentMethodMessagePromotionsExperimentHandler(
            eventReporter = reporter,
            mode = EventReporter.Mode.Complete
        )
        val helper = FakePaymentMethodMessagePromotionsHelper()
        val loader = createPaymentElementLoader(
            elementsSessionRepository = FakeElementsSessionRepository(
                stripeIntent = PaymentIntentFixtures.PI_REQUIRES_PAYMENT_METHOD,
                error = null,
                linkSettings = null,
                experimentsData = ElementsSession.ExperimentsData(
                    arbId = "arb123",
                    experimentAssignments = mapOf()
                )
            ),
            paymentMethodMessagePromotionsHelper = helper,
            paymentMethodMessageExperimentHandler = handler
        )
        loader.load(
            initializationMode = PaymentElementLoader.InitializationMode.PaymentIntent(
                clientSecret = PaymentSheetFixtures.PAYMENT_INTENT_CLIENT_SECRET.value,
            ),
            paymentSheetConfiguration = PaymentSheet.Configuration("Some Name"),
            metadata = PaymentElementLoader.Metadata(
                initializedViaCompose = false,
            )
        )
        helper.calls.expectNoEvents()
        reporter.experimentExposureCalls.expectNoEvents()
        assertThat(eventReporter.loadStartedTurbine.awaitItem()).isNotNull()
        assertThat(eventReporter.loadSucceededTurbine.awaitItem()).isNotNull()
    }

    private fun removeLastPaymentMethodTest(
        customer: PaymentSheet.CustomerConfiguration,
        shouldDisableMobilePaymentElement: Boolean = false,
        paymentMethodRemoveLastFeature: ElementsSession.Customer.Components.PaymentMethodRemoveLastFeature =
            ElementsSession.Customer.Components.PaymentMethodRemoveLastFeature.NotProvided,
        canRemoveLastPaymentMethodFromConfig: Boolean = true,
        test: (CustomerMetadata) -> Unit,
    ) = runScenario {
        val loader = createPaymentElementLoader(
            customer = createElementsSessionCustomer(
                paymentMethods = PaymentMethodFactory.cards(4),
                session = createElementsSessionCustomerSession(
                    if (shouldDisableMobilePaymentElement) {
                        ElementsSession.Customer.Components.MobilePaymentElement.Disabled
                    } else {
                        createEnabledMobilePaymentElement(
                            paymentMethodRemove =
                            ElementsSession.Customer.Components.PaymentMethodRemoveFeature.Disabled,
                            isPaymentMethodSaveEnabled = false,
                            paymentMethodRemoveLast = paymentMethodRemoveLastFeature,
                            allowRedisplayOverride = null,
                        )
                    }
                ),
                defaultPaymentMethod = null,
            )
        )

        val state = loader.load(
            initializationMode = PaymentElementLoader.InitializationMode.PaymentIntent(
                clientSecret = "client_secret"
            ),
            paymentSheetConfiguration = PaymentSheet.Configuration(
                merchantDisplayName = "Merchant, Inc.",
                customer = customer,
                allowsRemovalOfLastSavedPaymentMethod = canRemoveLastPaymentMethodFromConfig
            ),
            metadata = PaymentElementLoader.Metadata(
                initializedViaCompose = false,
            ),
        ).getOrThrow()

        test(requireNotNull(state.paymentMethodMetadata.customerMetadata))

        consumeLoadingEvents()

        assertThat(eventReporter.loadStartedTurbine.awaitItem()).isNotNull()
        assertThat(eventReporter.loadSucceededTurbine.awaitItem()).isNotNull()
    }

    @Suppress("DEPRECATION")
    private suspend fun Scenario.testExternalPaymentMethods(
        requestedExternalPaymentMethods: List<String>,
        externalPaymentMethodData: String?,
        expectedExternalPaymentMethods: List<String>?,
        expectedLogMessages: List<String>,
    ) {
        val userFacingLogger = FakeUserFacingLogger()
        val loader = createPaymentElementLoader(
            externalPaymentMethodData = externalPaymentMethodData,
            userFacingLogger = userFacingLogger
        )

        val result = loader.load(
            initializationMode = PaymentElementLoader.InitializationMode.PaymentIntent(
                clientSecret = PaymentSheetFixtures.PAYMENT_INTENT_CLIENT_SECRET.value,
            ),
            paymentSheetConfiguration = PaymentSheet.Configuration.Builder(merchantDisplayName = "Example, Inc.")
                .googlePay(ConfigFixtures.GOOGLE_PAY)
                .externalPaymentMethods(requestedExternalPaymentMethods).build(),
            metadata = PaymentElementLoader.Metadata(
                initializedViaCompose = false,
            ),
        ).getOrThrow()

        val actualExternalPaymentMethods = result.paymentMethodMetadata.externalPaymentMethodSpecs.map { it.type }
        assertThat(actualExternalPaymentMethods).isEqualTo(expectedExternalPaymentMethods)
        assertThat(userFacingLogger.getLoggedMessages()).containsExactlyElementsIn(expectedLogMessages)

        assertThat(eventReporter.loadStartedTurbine.awaitItem()).isNotNull()
        assertThat(eventReporter.loadSucceededTurbine.awaitItem()).isNotNull()
    }

    @Test
    fun `All Link holdback experiments are triggered when loading PaymentSheet when Link is unavailable`() = runScenario {
        val logLinkHoldbackExperiment = FakeLogLinkHoldbackExperiment()

        val loader = createPaymentElementLoader(
            logLinkHoldbackExperiment = logLinkHoldbackExperiment,
            stripeIntent = PaymentIntentFixtures.PI_REQUIRES_PAYMENT_METHOD.copy(
                paymentMethodTypes = listOf("card"),
            )
        )

        loader.load(
            initializationMode = PaymentElementLoader.InitializationMode.PaymentIntent("secret"),
            paymentSheetConfiguration = PaymentSheet.Configuration("Some Name"),
            metadata = PaymentElementLoader.Metadata(
                initializedViaCompose = false,
            ),
        )

        val globalHoldback = logLinkHoldbackExperiment.calls.awaitItem()
        assertThat(globalHoldback.experiment).isEqualTo(ElementsSession.ExperimentAssignment.LINK_GLOBAL_HOLD_BACK)
        val globalHoldbackAA = logLinkHoldbackExperiment.calls.awaitItem()
        assertThat(globalHoldbackAA.experiment).isEqualTo(ElementsSession.ExperimentAssignment.LINK_GLOBAL_HOLD_BACK_AA)
        val abTest = logLinkHoldbackExperiment.calls.awaitItem()
        assertThat(abTest.experiment).isEqualTo(ElementsSession.ExperimentAssignment.LINK_AB_TEST)

        assertThat(eventReporter.loadStartedTurbine.awaitItem()).isNotNull()
        assertThat(eventReporter.loadSucceededTurbine.awaitItem()).isNotNull()
    }

    @Test
    fun `All Link holdback experiments are triggered when loading PaymentSheet when Link is available`() = runScenario {
        val logLinkHoldbackExperiment = FakeLogLinkHoldbackExperiment()

        val loader = createPaymentElementLoader(
            logLinkHoldbackExperiment = logLinkHoldbackExperiment
        )

        loader.load(
            initializationMode = PaymentElementLoader.InitializationMode.PaymentIntent("secret"),
            paymentSheetConfiguration = PaymentSheet.Configuration("Some Name"),
            metadata = PaymentElementLoader.Metadata(
                initializedViaCompose = true,
            ),
        )

        val globalHoldback = logLinkHoldbackExperiment.calls.awaitItem()
        assertThat(globalHoldback.experiment).isEqualTo(ElementsSession.ExperimentAssignment.LINK_GLOBAL_HOLD_BACK)
        val globalHoldbackAA = logLinkHoldbackExperiment.calls.awaitItem()
        assertThat(globalHoldbackAA.experiment).isEqualTo(ElementsSession.ExperimentAssignment.LINK_GLOBAL_HOLD_BACK_AA)
        val abTest = logLinkHoldbackExperiment.calls.awaitItem()
        assertThat(abTest.experiment).isEqualTo(ElementsSession.ExperimentAssignment.LINK_AB_TEST)

        assertThat(eventReporter.loadStartedTurbine.awaitItem()).isNotNull()
        assertThat(eventReporter.loadSucceededTurbine.awaitItem()).isNotNull()
    }

    @Test
    fun `Loads successfully for cryptoOnramp`() = runScenario {
        val loader = createPaymentElementLoader(
            linkSettings = createLinkSettings(passthroughModeEnabled = false),
        )
        val initializationMode = PaymentElementLoader.InitializationMode.CryptoOnramp()

        val result = loader.load(
            initializationMode = initializationMode,
            paymentSheetConfiguration = PaymentSheet.Configuration("Some Name"),
            metadata = PaymentElementLoader.Metadata(
                initializedViaCompose = true,
            ),
        ).getOrThrow()

        assertThat(result.paymentMethodMetadata.integrationMetadata).isEqualTo(IntegrationMetadata.CryptoOnramp)

        assertThat(eventReporter.loadStartedTurbine.awaitItem().initializedViaCompose).isTrue()
        eventReporter.loadSucceededTurbine.awaitItem()
    }

    @Test
    fun `analyticsMetadataFactory is called with correct parameters`() = runScenario {
        val analyticsMetadataFactory = FakeDefaultPaymentElementLoaderAnalyticsMetadataFactory {
            AnalyticsMetadata(emptyMap())
        }

        val loader = createPaymentElementLoader(
            isGooglePayReady = true,
            analyticsMetadataFactory = analyticsMetadataFactory
        )

        val config = PaymentSheetFixtures.CONFIG_CUSTOMER_WITH_GOOGLEPAY
        val initializationMode = PaymentElementLoader.InitializationMode.PaymentIntent(
            clientSecret = PaymentSheetFixtures.PAYMENT_INTENT_CLIENT_SECRET.value,
        )

        loader.load(
            initializationMode = initializationMode,
            paymentSheetConfiguration = config,
            metadata = PaymentElementLoader.Metadata(
                initializedViaCompose = false,
            ),
        ).getOrThrow()

        val createCall = analyticsMetadataFactory.createCall.awaitItem()
        assertThat(createCall.initializationMode).isEqualTo(initializationMode)
        assertThat(createCall.configuration).isEqualTo(
            PaymentElementLoader.Configuration.PaymentSheet(config)
        )
        assertThat(createCall.isGooglePaySupported).isTrue()
        assertThat(createCall.customerMetadata).isNotNull()
        assertThat(createCall.integrationMetadata).isEqualTo(
            IntegrationMetadata.IntentFirst(PaymentSheetFixtures.PAYMENT_INTENT_CLIENT_SECRET.value)
        )
        assertThat(createCall.elementsSession).isNotNull()
        assertThat(createCall.linkStateResult).isNotNull()
        assertThat(createCall.isTapToAddAvailable).isFalse()
        analyticsMetadataFactory.validate()

        consumeLoadingEvents()

        assertThat(eventReporter.loadStartedTurbine.awaitItem()).isNotNull()
        assertThat(eventReporter.loadSucceededTurbine.awaitItem()).isNotNull()
    }

    @Test
    fun `Passes the resolved integration metadata to the elements session request`() = runScenario {
        PaymentElementCallbackReferences[PAYMENT_ELEMENT_CALLBACKS_IDENTIFIER] = PaymentElementCallbacks.Builder()
            .createIntentCallback { _ ->
                error("Should not be called.")
            }
            .build()
        val elementsSessionRepository = FakeElementsSessionRepository(
            stripeIntent = PaymentIntentFixtures.PI_REQUIRES_PAYMENT_METHOD,
            error = null,
            linkSettings = null,
        )
        val loader = createPaymentElementLoader(elementsSessionRepository = elementsSessionRepository)
        val initializationMode = PaymentElementLoader.InitializationMode.DeferredIntent(
            intentConfiguration = PaymentSheet.IntentConfiguration(
                mode = PaymentSheet.IntentConfiguration.Mode.Payment(
                    amount = 5000,
                    currency = "USD",
                    captureMethod = PaymentSheet.IntentConfiguration.CaptureMethod.Automatic,
                ),
            ).build(),
        )

        val state = loader.load(
            initializationMode = initializationMode,
            paymentSheetConfiguration = PaymentSheet.Configuration(merchantDisplayName = "Merchant"),
            metadata = PaymentElementLoader.Metadata(initializedViaCompose = false),
        ).getOrThrow()

        val expectedIntegrationMetadata =
            IntegrationMetadata.DeferredIntent.WithConfirmationToken(initializationMode.intentConfiguration)
        assertThat(elementsSessionRepository.lastParams?.integrationMetadata).isEqualTo(expectedIntegrationMetadata)
        assertThat(state.paymentMethodMetadata.integrationMetadata).isEqualTo(expectedIntegrationMetadata)

        assertThat(eventReporter.loadStartedTurbine.awaitItem()).isNotNull()
        assertThat(eventReporter.loadSucceededTurbine.awaitItem()).isNotNull()
    }

    @Test
    fun `analyticsMetadataFactory is called with correct parameters without customer`() = runScenario {
        PaymentElementCallbackReferences[PAYMENT_ELEMENT_CALLBACKS_IDENTIFIER] = PaymentElementCallbacks.Builder()
            .createIntentCallback { _ ->
                error("Should not be called.")
            }
            .build()

        val analyticsMetadataFactory = FakeDefaultPaymentElementLoaderAnalyticsMetadataFactory {
            AnalyticsMetadata(emptyMap())
        }

        val loader = createPaymentElementLoader(
            isGooglePayReady = false,
            linkAccountState = AccountStatus.SignedOut,
            analyticsMetadataFactory = analyticsMetadataFactory
        )

        val config = PaymentSheet.Configuration(
            merchantDisplayName = "Merchant"
        )
        val initializationMode = PaymentElementLoader.InitializationMode.DeferredIntent(
            intentConfiguration = PaymentSheet.IntentConfiguration(
                mode = PaymentSheet.IntentConfiguration.Mode.Payment(
                    amount = 5000,
                    currency = "USD",
                    captureMethod = PaymentSheet.IntentConfiguration.CaptureMethod.Automatic,
                ),
            ).build(),
        )

        loader.load(
            initializationMode = initializationMode,
            paymentSheetConfiguration = config,
            metadata = PaymentElementLoader.Metadata(
                initializedViaCompose = false,
            ),
        ).getOrThrow()

        val createCall = analyticsMetadataFactory.createCall.awaitItem()
        assertThat(createCall.initializationMode).isEqualTo(initializationMode)
        assertThat(createCall.configuration).isEqualTo(
            PaymentElementLoader.Configuration.PaymentSheet(config)
        )
        assertThat(createCall.isGooglePaySupported).isFalse()
        assertThat(createCall.customerMetadata).isNull()
        assertThat(createCall.integrationMetadata).isEqualTo(
            IntegrationMetadata.DeferredIntent.WithConfirmationToken(initializationMode.intentConfiguration)
        )
        assertThat(createCall.elementsSession).isNotNull()
        assertThat(createCall.linkStateResult).isNotNull()
        assertThat(createCall.isTapToAddAvailable).isFalse()
        analyticsMetadataFactory.validate()

        assertThat(eventReporter.loadStartedTurbine.awaitItem()).isNotNull()
        assertThat(eventReporter.loadSucceededTurbine.awaitItem()).isNotNull()
    }

    private fun testCustomPaymentMethods(
        requestedCustomPaymentMethods: List<PaymentSheet.CustomPaymentMethod>,
        returnedCustomPaymentMethods: List<ElementsSession.CustomPaymentMethod>,
        expectedCustomPaymentMethods: List<DisplayableCustomPaymentMethod>,
        expectedLogMessages: List<String>,
    ) = runScenario {
        val userFacingLogger = FakeUserFacingLogger()
        val loader = createPaymentElementLoader(
            customPaymentMethods = returnedCustomPaymentMethods,
            userFacingLogger = userFacingLogger
        )

        val result = loader.load(
            initializationMode = PaymentElementLoader.InitializationMode.PaymentIntent(
                clientSecret = PaymentSheetFixtures.PAYMENT_INTENT_CLIENT_SECRET.value,
            ),
            paymentSheetConfiguration = PaymentSheet.Configuration.Builder(merchantDisplayName = "Example, Inc.")
                .googlePay(ConfigFixtures.GOOGLE_PAY)
                .customPaymentMethods(requestedCustomPaymentMethods).build(),
            metadata = PaymentElementLoader.Metadata(
                initializedViaCompose = false,
            ),
        ).getOrThrow()

        assertThat(result.paymentMethodMetadata.displayableCustomPaymentMethods)
            .isEqualTo(expectedCustomPaymentMethods)

        assertThat(userFacingLogger.getLoggedMessages()).containsExactlyElementsIn(expectedLogMessages)

        assertThat(eventReporter.loadStartedTurbine.awaitItem()).isNotNull()
        assertThat(eventReporter.loadSucceededTurbine.awaitItem()).isNotNull()
    }

    private suspend fun Scenario.testSuccessfulLoadSendsEventsCorrectly(paymentSelection: PaymentSelection?) {
        prefsRepository.setSavedSelection(paymentSelection?.toSavedSelection())

        val loader = createPaymentElementLoader(
            linkSettings = createLinkSettings(passthroughModeEnabled = false),
        )
        val initializationMode = PaymentElementLoader.InitializationMode.PaymentIntent("secret")

        loader.load(
            initializationMode = initializationMode,
            paymentSheetConfiguration = PaymentSheet.Configuration(
                merchantDisplayName = "Some Name",
                customer = PaymentSheet.CustomerConfiguration(
                    id = "cus_123",
                    ephemeralKeySecret = "ek_123",
                ),
                googlePay = PaymentSheet.GooglePayConfiguration(
                    environment = PaymentSheet.GooglePayConfiguration.Environment.Test,
                    countryCode = "US"
                )
            ),
            metadata = PaymentElementLoader.Metadata(
                initializedViaCompose = false,
            ),
        )

        consumeLoadingEvents()

        assertThat(eventReporter.loadStartedTurbine.awaitItem().initializedViaCompose).isFalse()

        val loadSucceededCall = eventReporter.loadSucceededTurbine.awaitItem()
        assertThat(loadSucceededCall.paymentSelection).isEqualTo(paymentSelection)
    }

    private fun createLinkSettings(
        passthroughModeEnabled: Boolean,
        linkSignUpOptInFeatureEnabled: Boolean = false,
        useAttestationEndpoints: Boolean = false,
    ): ElementsSession.LinkSettings {
        return ElementsSession.LinkSettings(
            linkFundingSources = listOf("card", "bank"),
            linkPassthroughModeEnabled = passthroughModeEnabled,
            linkMode = if (passthroughModeEnabled) LinkMode.Passthrough else LinkMode.LinkPaymentMethod,
            linkFlags = mapOf(),
            disableLinkSignup = false,
            linkConsumerIncentive = null,
            useAttestationEndpoints = useAttestationEndpoints,
            suppress2faModal = false,
            disableLinkRuxInFlowController = false,
            linkEnableDisplayableDefaultValuesInEce = false,
            linkSignUpOptInFeatureEnabled = linkSignUpOptInFeatureEnabled,
            linkSignUpOptInInitialValue = false,
            linkSupportedPaymentMethodsOnboardingEnabled = listOf("CARD", "INSTANT_DEBITS"),
            linkBrand = LinkBrand.Link,
        )
    }

    private fun createElementsSessionCustomerSession(
        mobilePaymentElementComponent: ElementsSession.Customer.Components.MobilePaymentElement,
    ): ElementsSession.Customer.Session {
        return ElementsSession.Customer.Session(
            id = "cuss_1",
            customerId = "cus_1",
            liveMode = false,
            apiKey = "ek_123",
            apiKeyExpiry = 555555555,
            components = ElementsSession.Customer.Components(
                mobilePaymentElement = mobilePaymentElementComponent,
                customerSheet = ElementsSession.Customer.Components.CustomerSheet.Disabled,
            ),
        )
    }

    private fun createElementsSessionCustomer(
        paymentMethods: List<PaymentMethod> = PaymentMethodFactory.cards(1),
        email: String? = null,
        isPaymentMethodSaveEnabled: Boolean? = null,
        mobilePaymentElementComponent: ElementsSession.Customer.Components.MobilePaymentElement =
            isPaymentMethodSaveEnabled?.let {
                createEnabledMobilePaymentElement(
                    isPaymentMethodSaveEnabled = it,
                    paymentMethodRemove = ElementsSession.Customer.Components.PaymentMethodRemoveFeature.Enabled,
                    paymentMethodRemoveLast =
                    ElementsSession.Customer.Components.PaymentMethodRemoveLastFeature.NotProvided,
                    allowRedisplayOverride = null,
                    isPaymentMethodSetAsDefaultEnabled = false,
                )
            } ?: ElementsSession.Customer.Components.MobilePaymentElement.Disabled,
        session: ElementsSession.Customer.Session = ElementsSession.Customer.Session(
            id = "cuss_1",
            customerId = "cus_1",
            liveMode = false,
            apiKey = "ek_123",
            apiKeyExpiry = 555555555,
            components = ElementsSession.Customer.Components(
                mobilePaymentElement = mobilePaymentElementComponent,
                customerSheet = ElementsSession.Customer.Components.CustomerSheet.Disabled,
            ),
        ),
        defaultPaymentMethod: String? = null,
    ): ElementsSession.Customer {
        return ElementsSession.Customer(
            paymentMethods = paymentMethods,
            email = email,
            session = session,
            defaultPaymentMethod = defaultPaymentMethod,
        )
    }

    private fun createCardsWithDifferentBillingDetails(): List<PaymentMethod> = listOf(
        PaymentMethodFactory.card(
            last4 = "4242",
            billingDetails = null,
        ),
        PaymentMethodFactory.card(
            last4 = "4444",
            billingDetails = PaymentMethod.BillingDetails(
                address = Address(
                    country = "CA",
                )
            )
        ),
        PaymentMethodFactory.card(
            last4 = "4444",
            billingDetails = PaymentMethod.BillingDetails(
                address = Address(
                    country = "US",
                )
            )
        ),
        PaymentMethodFactory.card(
            last4 = "4444",
            billingDetails = PaymentMethod.BillingDetails(
                address = Address(
                    country = "US",
                )
            )
        ),
        PaymentMethodFactory.card(
            last4 = "4444",
            billingDetails = PaymentMethod.BillingDetails(
                address = Address(
                    country = "MX",
                )
            )
        ),
    )

    @Test
    fun `load populates expected timing keys`() = runScenario {
        val durationProvider = FakeDurationProvider()
        val loader = createPaymentElementLoader(
            durationProvider = durationProvider,
        )

        val result = loader.load(
            initializationMode = PaymentElementLoader.InitializationMode.PaymentIntent(
                clientSecret = PaymentSheetFixtures.PAYMENT_INTENT_CLIENT_SECRET.value,
            ),
            paymentSheetConfiguration = PaymentSheet.Configuration("Merchant"),
            metadata = PaymentElementLoader.Metadata(initializedViaCompose = false),
        )

        assertThat(result.isSuccess).isTrue()
        assertThat(
            durationProvider.completedDuration(
                DurationProvider.Key.PaymentSheetLoadSessionLoad
            )
        ).isNotNull()
        assertThat(
            durationProvider.completedDuration(
                DurationProvider.Key.PaymentSheetLoadCreateLinkState
            )
        ).isNotNull()
        assertThat(
            durationProvider.completedDuration(
                DurationProvider.Key.PaymentSheetLoadCreateCustomerState
            )
        ).isNotNull()

        assertThat(eventReporter.loadStartedTurbine.awaitItem()).isNotNull()
        assertThat(eventReporter.loadSucceededTurbine.awaitItem()).isNotNull()
    }

    @Test
    fun `prefetchPMs timing key is absent when no legacy ephemeral key customer`() = runScenario {
        val durationProvider = FakeDurationProvider()
        val loader = createPaymentElementLoader(
            durationProvider = durationProvider,
        )

        val result = loader.load(
            initializationMode = PaymentElementLoader.InitializationMode.PaymentIntent(
                clientSecret = PaymentSheetFixtures.PAYMENT_INTENT_CLIENT_SECRET.value,
            ),
            paymentSheetConfiguration = PaymentSheet.Configuration("Merchant"),
            metadata = PaymentElementLoader.Metadata(initializedViaCompose = false),
        )

        assertThat(result.isSuccess).isTrue()
        // No legacy ephemeral key customer, so fetchSavedPaymentMethods should not be timed
        assertThat(durationProvider.completedDuration(DurationProvider.Key.PaymentSheetLoadPrefetchPMs)).isNull()

        assertThat(eventReporter.loadStartedTurbine.awaitItem()).isNotNull()
        assertThat(eventReporter.loadSucceededTurbine.awaitItem()).isNotNull()
    }

    private fun runFilterScenario(
        filteredPaymentMethods: List<PaymentMethod>? = null,
        block: suspend FilterScenario.() -> Unit
    ) = runScenario {
        FakePaymentMethodFilter.test(filteredPaymentMethods) {
            block(
                FilterScenario(
                    loaderScenario = this@runScenario,
                    paymentMethodFilterScenario = this
                )
            )
        }

        consumeLoadingEvents()

        assertThat(eventReporter.loadStartedTurbine.awaitItem()).isNotNull()
        assertThat(eventReporter.loadSucceededTurbine.awaitItem()).isNotNull()
    }

    @Test
    fun `logs filtering reasons once for PaymentSheet and FlowController loads`() = runScenario {
        assertPaymentMethodFilteringLogs(
            integrationConfiguration = PaymentElementLoader.Configuration.PaymentSheet(mockConfiguration()),
        )
    }

    @Test
    fun `logs filtering reasons for embedded loads`() = runScenario {
        assertPaymentMethodFilteringLogs(
            integrationConfiguration = PaymentElementLoader.Configuration.Embedded(
                isRowSelectionImmediateAction = false,
                configuration = EmbeddedPaymentElement.Configuration.Builder("Merchant")
                    .googlePay(ConfigFixtures.GOOGLE_PAY).build(),
                paymentMethodLayout = PaymentSheet.PaymentMethodLayout.Horizontal,
            ),
        )
    }

    @Test
    fun `logs filtering reasons before failing when no payment methods are available`() = runScenario {
        val logger = FakePaymentMethodAvailabilityLogger()
        val createLinkState = FakeCreateLinkState()
        val result = createPaymentElementLoader(
            stripeIntent = PaymentIntentFixtures.PI_REQUIRES_PAYMENT_METHOD_WITHOUT_LINK.copy(
                paymentMethodTypes = listOf("sepa_debit"),
            ),
            userFacingLogger = logger,
            createLinkState = createLinkState,
        ).load(
            initializationMode = DEFAULT_INITIALIZATION_MODE,
            paymentSheetConfiguration = mockConfiguration(),
            metadata = PaymentElementLoader.Metadata(initializedViaCompose = false),
        )

        assertThat(result.exceptionOrNull()).isInstanceOf(
            PaymentSheetLoadingException.NoPaymentMethodTypesAvailable::class.java
        )
        assertThat(logger.messages.awaitItem()).isEqualTo(
            "Payment Element could not offer sepa_debit:\n" +
                "  * Configuration.allowsDelayedPaymentMethods must be set to true."
        )
        logger.messages.ensureAllEventsConsumed()
        createLinkState.calls.awaitItem()
        createLinkState.ensureAllEventsConsumed()
        eventReporter.loadStartedTurbine.awaitItem()
        eventReporter.loadFailedTurbine.awaitItem()
    }

    private suspend fun Scenario.assertPaymentMethodFilteringLogs(
        integrationConfiguration: PaymentElementLoader.Configuration,
    ) {
        val logger = FakePaymentMethodAvailabilityLogger()
        val createLinkState = FakeCreateLinkState()
        val state = createPaymentElementLoader(
            stripeIntent = PaymentIntentFixtures.PI_REQUIRES_PAYMENT_METHOD_WITHOUT_LINK.copy(
                paymentMethodTypes = listOf("card", "sepa_debit"),
            ),
            userFacingLogger = logger,
            createLinkState = createLinkState,
        ).load(
            initializationMode = DEFAULT_INITIALIZATION_MODE,
            integrationConfiguration = integrationConfiguration,
            metadata = PaymentElementLoader.Metadata(initializedViaCompose = false),
        ).getOrThrow()

        assertThat(PaymentMethodsResolver.create(state.paymentMethodMetadata).supportedTypes).containsExactly("card")
        PaymentMethodUIResolver(state.paymentMethodMetadata).sortedSupportedPaymentMethods()
        assertThat(logger.messages.awaitItem()).isEqualTo(
            "Payment Element could not offer sepa_debit:\n" +
                "  * Configuration.allowsDelayedPaymentMethods must be set to true."
        )
        logger.messages.ensureAllEventsConsumed()
        createLinkState.calls.awaitItem()
        createLinkState.ensureAllEventsConsumed()
        consumeLoadingEvents()
        eventReporter.loadStartedTurbine.awaitItem()
        eventReporter.loadSucceededTurbine.awaitItem()
    }

    @Test
    fun `logs Link availability for PaymentSheet and FlowController loads`() = runScenario {
        assertLinkAvailabilityLogs(
            integrationConfiguration = PaymentElementLoader.Configuration.PaymentSheet(mockConfiguration()),
        )
    }

    @Test
    fun `logs Link availability for embedded loads`() = runScenario {
        assertLinkAvailabilityLogs(
            integrationConfiguration = PaymentElementLoader.Configuration.Embedded(
                isRowSelectionImmediateAction = false,
                configuration = EmbeddedPaymentElement.Configuration.Builder("Merchant")
                    .googlePay(ConfigFixtures.GOOGLE_PAY).build(),
                paymentMethodLayout = PaymentSheet.PaymentMethodLayout.Horizontal,
            ),
        )
    }

    @Test
    fun `logs Link availability for Express Checkout without logging generic payment methods`() = runScenario {
        assertLinkAvailabilityLogs(
            integrationConfiguration = PaymentElementLoader.Configuration.ExpressCheckoutElement(
                commonConfiguration = mockConfiguration().asCommonConfiguration(),
            ),
            paymentMethodTypes = listOf("card", "unknown_method"),
            expectedElementName = "Express Checkout Element",
        )
    }

    private suspend fun Scenario.assertLinkAvailabilityLogs(
        integrationConfiguration: PaymentElementLoader.Configuration,
        paymentMethodTypes: List<String> = listOf("card"),
        expectedElementName: String = "Payment Element",
    ) {
        val logger = FakePaymentMethodAvailabilityLogger()
        val linkStateResult = LinkDisabledState(listOf(LinkDisabledReason.NotSupportedInElementsSession))
        val createLinkState = FakeCreateLinkState(linkStateResult)
        val state = createPaymentElementLoader(
            stripeIntent = PaymentIntentFixtures.PI_REQUIRES_PAYMENT_METHOD_WITHOUT_LINK.copy(
                paymentMethodTypes = paymentMethodTypes,
            ),
            userFacingLogger = logger,
            createLinkState = createLinkState,
        ).load(
            initializationMode = DEFAULT_INITIALIZATION_MODE,
            integrationConfiguration = integrationConfiguration,
            metadata = PaymentElementLoader.Metadata(initializedViaCompose = false),
        ).getOrThrow()

        val createCall = createLinkState.calls.awaitItem()
        assertThat(createCall.configuration).isEqualTo(integrationConfiguration.commonConfiguration)
        assertThat(createCall.initializationMode).isEqualTo(DEFAULT_INITIALIZATION_MODE)
        assertThat(createCall.elementsSession.stripeIntent.paymentMethodTypes)
            .containsExactlyElementsIn(paymentMethodTypes)
        assertThat(state.paymentMethodMetadata.linkStateResult).isEqualTo(linkStateResult)
        assertThat(logger.messages.awaitItem()).isEqualTo(
            "$expectedElementName could not offer Link:\n" +
                "  * Link is not supported by this Elements Session."
        )
        logger.messages.ensureAllEventsConsumed()
        createLinkState.ensureAllEventsConsumed()
        consumeLoadingEvents()
        eventReporter.loadStartedTurbine.awaitItem()
        eventReporter.loadSucceededTurbine.awaitItem()
    }

    private fun runScenario(
        customerRepo: FakeCustomerRepository = FakeCustomerRepository(paymentMethods = PAYMENT_METHODS),
        expectSuccessfulLoad: Boolean = false,
        block: suspend Scenario.() -> Unit
    ) {
        val testDispatcher = UnconfinedTestDispatcher()
        val eventReporter = FakeLoadingEventReporter()
        val prefsRepository = FakePrefsRepository()

        Scenario(
            testDispatcher = testDispatcher,
            eventReporter = eventReporter,
            prefsRepository = prefsRepository,
            customerRepository = customerRepo,
            preselectLinkExperiment = FakePreselectLinkExperiment(),
            userFacingLogger = FakeUserFacingLogger(),
        ).apply {
            runTest {
                block()
                if (expectSuccessfulLoad) {
                    consumeLoadingEvents()
                    assertThat(eventReporter.loadStartedTurbine.awaitItem()).isNotNull()
                    assertThat(eventReporter.loadSucceededTurbine.awaitItem()).isNotNull()
                }
            }
            eventReporter.validate()
            customerRepository.ensureAllEventsConsumed()
        }
    }

    private data class FilterScenario(
        val loaderScenario: Scenario,
        val paymentMethodFilterScenario: FakePaymentMethodFilter.Scenario,
    )

    private data class Scenario(
        val testDispatcher: TestDispatcher,
        val eventReporter: FakeLoadingEventReporter,
        val prefsRepository: FakePrefsRepository,
        val customerRepository: FakeCustomerRepository,
        val preselectLinkExperiment: FakePreselectLinkExperiment,
        val userFacingLogger: FakeUserFacingLogger,
    )

    private suspend fun Scenario.consumeLoadingEvents() {
        customerRepository.getPaymentMethodsRequests.cancelAndIgnoreRemainingEvents()
        customerRepository.retrieveCustomerRequests.cancelAndIgnoreRemainingEvents()
    }

    private fun Scenario.createPaymentElementLoader(
        isGooglePayReady: Boolean = true,
        stripeIntent: StripeIntent = PaymentIntentFixtures.PI_REQUIRES_PAYMENT_METHOD,
        customerRepo: CustomerRepository = customerRepository,
        linkAccountState: AccountStatus = AccountStatus.Verified(consentPresentation = null),
        error: Throwable? = null,
        linkSettings: ElementsSession.LinkSettings? = null,
        linkGate: LinkGate = FakeLinkGate(),
        isGooglePayEnabledFromBackend: Boolean = true,
        fallbackError: Throwable? = null,
        cardBrandChoice: ElementsSession.CardBrandChoice? = null,
        linkStore: LinkStore = FakeLinkStore(),
        customer: ElementsSession.Customer? = null,
        externalPaymentMethodData: String? = null,
        logLinkHoldbackExperiment: LogLinkHoldbackExperiment = FakeLogLinkHoldbackExperiment(),
        logFcLiteExperiment: LogFcLiteExperiment = FakeLogFcLiteExperiment(),
        errorReporter: ErrorReporter = FakeErrorReporter(),
        customPaymentMethods: List<ElementsSession.CustomPaymentMethod> = emptyList(),
        elementsSessionRepository: ElementsSessionRepository = FakeElementsSessionRepository(
            stripeIntent = stripeIntent,
            error = error,
            sessionsError = fallbackError,
            linkSettings = linkSettings,
            sessionsCustomer = customer,
            isGooglePayEnabled = isGooglePayEnabledFromBackend,
            cardBrandChoice = cardBrandChoice,
            customPaymentMethods = customPaymentMethods,
            externalPaymentMethodData = externalPaymentMethodData,
        ),
        userFacingLogger: UserFacingLogger = this.userFacingLogger,
        integrityRequestManager: IntegrityRequestManager = FakeIntegrityRequestManager(),
        tapToAddConnectionStarter: TapToAddConnectionStarter =
            FakeTapToAddConnectionStarter.create(isSupported = false),
        tapToAddAvailabilityFactory: TapToAddAvailabilityFactory =
            FakeTapToAddAvailabilityFactory(isAvailableResult = false),
        isLiveMode: Boolean = false,
        analyticsMetadataFactory: DefaultPaymentElementLoader.AnalyticsMetadataFactory =
            FakeDefaultPaymentElementLoaderAnalyticsMetadataFactory {
                AnalyticsMetadata(emptyMap())
            },
        paymentMethodFilter: PaymentMethodFilter = FakePaymentMethodFilter.noOp(),
        paymentMethodMessagePromotionsHelper: PaymentMethodMessagePromotionsHelper =
            FakePaymentMethodMessagePromotionsHelper(),
        featuredInstitutionsHelper: FeaturedInstitutionsHelper = NoOpFeaturedInstitutionsHelper(),
        durationProvider: FakeDurationProvider = FakeDurationProvider(),
        paymentMethodMessageExperimentHandler: PaymentMethodMessagePromotionsExperimentHandler =
            FakePaymentMethodMessagePromotionsExperimentHandler(),
        preselectLinkExperiment: PreselectLinkExperiment = this.preselectLinkExperiment,
        createLinkState: CreateLinkState? = null,
        loadStripeBalanceFinancialAccounts: LoadStripeBalanceFinancialAccounts =
            FakeLoadStripeBalanceFinancialAccounts(),
        elementsSessionLoader: ElementsSessionLoader = DefaultElementsSessionLoader(
            elementsSessionRepository,
            context = mock(),
        ),
    ): DefaultPaymentElementLoader {
        val retrieveCustomerEmailImpl = DefaultRetrieveCustomerEmail(
            customerRepo,
            durationProvider,
        )
        val defaultCreateLinkState = DefaultCreateLinkState(
            accountStatusProvider = { linkAccountState },
            retrieveCustomerEmail = retrieveCustomerEmailImpl,
            linkStore = linkStore,
            linkGateFactory = FakeLinkGate.Factory(linkGate),
            cardFundingFilterFactory = PaymentSheetCardFundingFilter.Factory()
        )

        return DefaultPaymentElementLoader(
            prefsRepositoryFactory = { prefsRepository },
            googlePayRepositoryFactory = object : GooglePayRepositoryFactory {
                override fun invoke(
                    environment: GooglePayEnvironment,
                    cardFundingFilter: CardFundingFilter,
                    cardBrandFilter: CardBrandFilter,
                    googlePayConfig: GooglePayConfig,
                ): GooglePayRepository {
                    return GooglePayRepository { flowOf(isGooglePayReady) }
                }
            },
            logger = Logger.noop(),
            eventReporter = eventReporter,
            errorReporter = errorReporter,
            workContext = testDispatcher,
            createLinkState = createLinkState ?: defaultCreateLinkState,
            logLinkHoldbackExperiment = logLinkHoldbackExperiment,
            logFcLiteExperiment = logFcLiteExperiment,
            externalPaymentMethodsRepository = ExternalPaymentMethodsRepository(errorReporter = FakeErrorReporter()),
            userFacingLogger = userFacingLogger,
            integrityRequestManager = integrityRequestManager,
            paymentElementCallbackIdentifier = PAYMENT_ELEMENT_CALLBACKS_IDENTIFIER,
            analyticsMetadataFactory = analyticsMetadataFactory,
            tapToAddConnectionStarter = tapToAddConnectionStarter,
            apiConfigurationResolver = FakeApiConfigurationResolver(
                resolvedApiConfiguration = if (isLiveMode) {
                    DEFAULT_API_CONFIG.copy(publishableKey = ApiKeyFixtures.FAKE_LIVE_KEY)
                } else {
                    DEFAULT_API_CONFIG
                },
            ),
            createCustomerState = CreateCustomerState(
                paymentMethodFilter = paymentMethodFilter,
                errorReporter = errorReporter,
            ),
            customerRepository = customerRepo,
            checkoutSessionLoader = CheckoutSessionLoader(),
            elementsSessionLoader = elementsSessionLoader,
            createCustomerMetadata = CreateCustomerMetadata(errorReporter),
            paymentMethodMessagePromotionsHelper = paymentMethodMessagePromotionsHelper,
            featuredInstitutionsHelper = featuredInstitutionsHelper,
            tapToAddAvailabilityFactory = tapToAddAvailabilityFactory,
            durationProvider = durationProvider,
            paymentMethodMessagePromotionsExperimentHandler = paymentMethodMessageExperimentHandler,
            preselectLinkExperiment = preselectLinkExperiment,
            loadStripeBalanceFinancialAccounts = loadStripeBalanceFinancialAccounts,
        )
    }

    private fun mockConfiguration(
        customer: PaymentSheet.CustomerConfiguration? = null,
        isGooglePayEnabled: Boolean = true,
        allowsDelayedPaymentMethods: Boolean = false,
        shippingDetails: AddressDetails? = null,
        defaultBillingDetails: PaymentSheet.BillingDetails? = null,
    ): PaymentSheet.Configuration {
        return PaymentSheet.Configuration(
            merchantDisplayName = "Merchant",
            customer = customer,
            shippingDetails = shippingDetails,
            defaultBillingDetails = defaultBillingDetails,
            allowsDelayedPaymentMethods = allowsDelayedPaymentMethods,
            googlePay = PaymentSheet.GooglePayConfiguration(
                environment = PaymentSheet.GooglePayConfiguration.Environment.Test,
                countryCode = CountryCode.US.value
            ).takeIf { isGooglePayEnabled }
        )
    }

    private companion object {
        private const val PAYMENT_ELEMENT_CALLBACKS_IDENTIFIER = "PaymentElementLoaderTest"
        private val PAYMENT_METHODS =
            listOf(PaymentMethodFixtures.CARD_PAYMENT_METHOD) + PaymentMethodFixtures.createCards(5)
        private val DEFAULT_PAYMENT_SHEET_CONFIG = PaymentSheet.Configuration(
            merchantDisplayName = "Some Name",
            customer = PaymentSheet.CustomerConfiguration(
                id = "cus_123",
                ephemeralKeySecret = "ek_123",
            ),
        )
        private val CUSTOMER_SESSION_PAYMENT_SHEET_CONFIG = PaymentSheet.Configuration(
            merchantDisplayName = "Some Name",
            customer = PaymentSheet.CustomerConfiguration.createWithCustomerSession(
                id = "cus_1",
                clientSecret = "cuss_1",
            ),
        )
        private val DEFAULT_INITIALIZATION_MODE = PaymentElementLoader.InitializationMode.PaymentIntent(
            clientSecret = PaymentSheetFixtures.PAYMENT_INTENT_CLIENT_SECRET.value,
        )
    }

    private suspend fun PaymentElementLoader.load(
        initializationMode: PaymentElementLoader.InitializationMode,
        paymentSheetConfiguration: PaymentSheet.Configuration,
        metadata: PaymentElementLoader.Metadata,
    ): Result<PaymentElementLoader.State> = load(
        initializationMode = initializationMode,
        integrationConfiguration = PaymentElementLoader.Configuration.PaymentSheet(paymentSheetConfiguration),
        metadata = metadata,
    )

    private val paymentMethodsForTestingOrdering = listOf(
        PaymentMethodFixtures.CARD_PAYMENT_METHOD.copy(id = "a1", customerId = "alice"),
        PaymentMethodFixtures.CARD_PAYMENT_METHOD.copy(id = "b2", customerId = "bob"),
        PaymentMethodFixtures.CARD_PAYMENT_METHOD.copy(id = "c3", customerId = "carol"),
        PaymentMethodFixtures.CARD_PAYMENT_METHOD.copy(id = "d4", customerId = "dan")
    )

    private suspend fun Scenario.getPaymentElementLoaderStateForTestingOfPaymentMethodsWithDefaultPaymentMethodId(
        lastUsedPaymentMethod: PaymentMethod?,
        defaultPaymentMethod: PaymentMethod?,
    ): PaymentElementLoader.State {
        val defaultPaymentMethodId = defaultPaymentMethod?.id

        lastUsedPaymentMethod?.let {
            prefsRepository.setSavedSelection(SavedSelection.PaymentMethod(lastUsedPaymentMethod.id))
        }

        val loader = createPaymentElementLoader(
            customer = createElementsSessionCustomer(
                paymentMethods = paymentMethodsForTestingOrdering,
                session = createElementsSessionCustomerSession(
                    mobilePaymentElementComponent = ElementsSession.Customer.Components.MobilePaymentElement.Enabled(
                        isPaymentMethodSetAsDefaultEnabled = true,
                        isPaymentMethodSaveEnabled = true,
                        paymentMethodRemove = ElementsSession.Customer.Components.PaymentMethodRemoveFeature.Enabled,
                        paymentMethodRemoveLast =
                        ElementsSession.Customer.Components.PaymentMethodRemoveLastFeature.NotProvided,
                        allowRedisplayOverride = null,
                    ),
                ),
                defaultPaymentMethod = defaultPaymentMethodId,
            )
        )

        val result = loader.load(
            initializationMode = PaymentElementLoader.InitializationMode.PaymentIntent("secret"),
            paymentSheetConfiguration = mockConfiguration(
                customer = PaymentSheet.CustomerConfiguration.createWithCustomerSession(
                    id = "id",
                    clientSecret = "cuss_1",
                ),
            ),
            metadata = PaymentElementLoader.Metadata(
                initializedViaCompose = false,
            ),
        ).getOrThrow()

        consumeLoadingEvents()

        assertThat(eventReporter.loadStartedTurbine.awaitItem()).isNotNull()
        assertThat(eventReporter.loadSucceededTurbine.awaitItem()).isNotNull()

        return result
    }

    private fun createCheckoutSessionResponse(
        canDetachPaymentMethod: Boolean,
        stripeIntent: StripeIntent = PaymentIntentFixtures.PI_REQUIRES_PAYMENT_METHOD,
        automaticTaxEnabled: Boolean = false,
        taxAddressSource: CheckoutSessionResponse.TaxAddressSource? = null,
    ): CheckoutSessionResponse {
        return CheckoutSessionResponseFactory.create(
            id = DEFAULT_CHECKOUT_SESSION_ID,
            amount = 5099,
            elementsSession = ElementsSession(
                mobileSession = null,
                linkSettings = null,
                stripeIntent = stripeIntent,
                merchantCountry = null,
                isGooglePayEnabled = true,
                sessionsError = null,
                externalPaymentMethodData = null,
                customer = null,
                cardBrandChoice = null,
                customPaymentMethods = emptyList(),
                elementsSessionId = "es_123",
                flags = emptyMap(),
                orderedPaymentMethodTypesAndWallets = listOf("card"),
                experimentsData = null,
                passiveCaptcha = null,
                merchantLogoUrl = null,
                elementsSessionConfigId = "config_123",
                accountId = "acct_123",
                merchantId = "acct_123",
            ),
            customer = CheckoutSessionResponse.Customer(
                email = null,
                id = "cus_test_123",
                paymentMethods = PaymentMethodFactory.cards(2),
                canDetachPaymentMethod = canDetachPaymentMethod,
            ),
            automaticTaxEnabled = automaticTaxEnabled,
            taxAddressSource = taxAddressSource,
        )
    }

    private fun createEnabledMobilePaymentElement(
        isPaymentMethodSaveEnabled: Boolean = true,
        paymentMethodRemove: ElementsSession.Customer.Components.PaymentMethodRemoveFeature =
            ElementsSession.Customer.Components.PaymentMethodRemoveFeature.Disabled,
        paymentMethodRemoveLast: ElementsSession.Customer.Components.PaymentMethodRemoveLastFeature =
            ElementsSession.Customer.Components.PaymentMethodRemoveLastFeature.NotProvided,
        allowRedisplayOverride: PaymentMethod.AllowRedisplay? = null,
        isPaymentMethodSetAsDefaultEnabled: Boolean = false,
    ): ElementsSession.Customer.Components.MobilePaymentElement {
        return ElementsSession.Customer.Components.MobilePaymentElement.Enabled(
            isPaymentMethodSaveEnabled = isPaymentMethodSaveEnabled,
            paymentMethodRemove = paymentMethodRemove,
            paymentMethodRemoveLast = paymentMethodRemoveLast,
            allowRedisplayOverride = allowRedisplayOverride,
            isPaymentMethodSetAsDefaultEnabled = isPaymentMethodSetAsDefaultEnabled,
        )
    }
}
