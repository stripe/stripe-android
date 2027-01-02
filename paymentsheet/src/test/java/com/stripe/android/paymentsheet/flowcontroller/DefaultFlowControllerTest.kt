package com.stripe.android.paymentsheet.flowcontroller

import android.app.Application
import android.graphics.Color
import android.os.Bundle
import androidx.activity.result.ActivityResultCallback
import androidx.activity.result.ActivityResultCaller
import androidx.activity.result.ActivityResultLauncher
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.testing.TestLifecycleOwner
import androidx.test.core.app.ApplicationProvider
import app.cash.turbine.Turbine
import app.cash.turbine.plusAssign
import app.cash.turbine.test
import com.google.common.truth.Truth.assertThat
import com.google.testing.junit.testparameterinjector.TestParameter
import com.stripe.android.ApiKeyFixtures
import com.stripe.android.DefaultCardFundingFilter
import com.stripe.android.PaymentConfiguration
import com.stripe.android.checkout.CheckoutSessionPreview
import com.stripe.android.common.configuration.ConfigurationDefaults
import com.stripe.android.common.model.asCommonConfiguration
import com.stripe.android.core.exception.APIConnectionException
import com.stripe.android.core.strings.resolvableString
import com.stripe.android.core.utils.FeatureFlags
import com.stripe.android.isInstanceOf
import com.stripe.android.link.LinkAccountUpdate
import com.stripe.android.link.LinkActivityResult
import com.stripe.android.link.LinkActivityResult.Canceled.Reason
import com.stripe.android.link.LinkExpressMode
import com.stripe.android.link.LinkPaymentLauncher
import com.stripe.android.link.LinkPaymentMethod
import com.stripe.android.link.LinkPaymentMethodSelectionLauncher
import com.stripe.android.link.TestFactory
import com.stripe.android.link.TestFactory.CONSUMER_SESSION
import com.stripe.android.link.TestFactory.VERIFICATION_STARTED_SESSION
import com.stripe.android.link.account.CustomerResetGeneration
import com.stripe.android.link.account.FakeLinkAccountManager
import com.stripe.android.link.account.LinkAccountHolder
import com.stripe.android.link.gate.FakeLinkGate
import com.stripe.android.link.model.LinkAccount
import com.stripe.android.link.ui.inline.LinkSignupMode
import com.stripe.android.lpmfoundations.paymentmethod.IntegrationMetadata
import com.stripe.android.lpmfoundations.paymentmethod.PaymentMethodMetadataFactory
import com.stripe.android.lpmfoundations.paymentmethod.PaymentMethodMetadataFixtures
import com.stripe.android.lpmfoundations.paymentmethod.PaymentSheetCardBrandFilter
import com.stripe.android.model.Address
import com.stripe.android.model.CardBrand
import com.stripe.android.model.CardParams
import com.stripe.android.model.ClientAttributionMetadata
import com.stripe.android.model.ConsumerSession
import com.stripe.android.model.LinkBrand
import com.stripe.android.model.PassiveCaptchaParams
import com.stripe.android.model.PaymentIntent
import com.stripe.android.model.PaymentIntentFixtures
import com.stripe.android.model.PaymentMethod
import com.stripe.android.model.PaymentMethodCreateParams
import com.stripe.android.model.PaymentMethodCreateParamsFixtures
import com.stripe.android.model.PaymentMethodFixtures
import com.stripe.android.model.PaymentMethodOptionsParams
import com.stripe.android.model.StripeIntent
import com.stripe.android.networktesting.NetworkRule
import com.stripe.android.paymentelement.bootstrap.Bootstrappable
import com.stripe.android.paymentelement.bootstrap.FakeBootstrappable
import com.stripe.android.paymentelement.callbacks.PaymentElementCallbackReferences
import com.stripe.android.paymentelement.callbacks.PaymentElementCallbacks
import com.stripe.android.paymentelement.confirmation.ConfirmationHandler
import com.stripe.android.paymentelement.confirmation.MutableConfirmationMetadata
import com.stripe.android.paymentelement.confirmation.PaymentMethodConfirmationOption
import com.stripe.android.paymentelement.confirmation.bacs.BacsConfirmationOption
import com.stripe.android.paymentelement.confirmation.gpay.GooglePayConfirmationOption
import com.stripe.android.paymentelement.confirmation.intent.DeferredIntentConfirmationType
import com.stripe.android.paymentelement.confirmation.intent.DeferredIntentConfirmationTypeKey
import com.stripe.android.paymentelement.confirmation.intent.InvalidDeferredIntentUsageException
import com.stripe.android.paymentelement.confirmation.link.LinkConfirmationOption
import com.stripe.android.paymentelement.confirmation.linkinline.LinkInlineSignupConfirmationOption
import com.stripe.android.paymentelement.embedded.DefaultEmbeddedSelectionHolder
import com.stripe.android.paymentelement.embedded.EmbeddedActivityArgs
import com.stripe.android.paymentelement.embedded.EmbeddedActivityResult
import com.stripe.android.paymentelement.embedded.EmbeddedLaunchMode
import com.stripe.android.paymentelement.embedded.SheetAction
import com.stripe.android.paymentelement.embedded.SheetAnalyticsSession
import com.stripe.android.paymentelement.embedded.SheetSource
import com.stripe.android.paymentelement.embedded.SheetSyncedState
import com.stripe.android.paymentelement.embedded.previousNewSelection
import com.stripe.android.paymentelement.embedded.sheet.EmbeddedSheetContract
import com.stripe.android.paymentelement.embedded.stashNewSelection
import com.stripe.android.payments.core.analytics.ErrorReporter
import com.stripe.android.payments.paymentlauncher.PaymentResult
import com.stripe.android.paymentsheet.LinkHandler
import com.stripe.android.paymentsheet.PaymentOptionContract
import com.stripe.android.paymentsheet.PaymentOptionResultCallback
import com.stripe.android.paymentsheet.PaymentOptionsActivityResult
import com.stripe.android.paymentsheet.PaymentSheet
import com.stripe.android.paymentsheet.PaymentSheetFixtures
import com.stripe.android.paymentsheet.PaymentSheetFixtures.FLOW_CONTROLLER_CALLBACK_TEST_IDENTIFIER
import com.stripe.android.paymentsheet.PaymentSheetResult
import com.stripe.android.paymentsheet.PaymentSheetResultCallback
import com.stripe.android.paymentsheet.R
import com.stripe.android.paymentsheet.addresselement.AddressDetails
import com.stripe.android.paymentsheet.analytics.EventReporter
import com.stripe.android.paymentsheet.analytics.FakeEventReporter
import com.stripe.android.paymentsheet.analytics.PaymentSheetConfirmationError
import com.stripe.android.paymentsheet.analytics.reportBillingAddressCompleted
import com.stripe.android.paymentsheet.featuredinstitutions.FakeFeaturedInstitutionsHelper
import com.stripe.android.paymentsheet.model.DefaultPaymentOptionFactory
import com.stripe.android.paymentsheet.model.ErrorPaymentOptionResource
import com.stripe.android.paymentsheet.model.FakePaymentOptionFactory
import com.stripe.android.paymentsheet.model.PaymentMethodIcons
import com.stripe.android.paymentsheet.model.PaymentOption
import com.stripe.android.paymentsheet.model.PaymentOptionFactory
import com.stripe.android.paymentsheet.model.PaymentSelection
import com.stripe.android.paymentsheet.paymentdatacollection.ach.USBankAccountFormArguments
import com.stripe.android.paymentsheet.state.CustomerState
import com.stripe.android.paymentsheet.state.LinkState
import com.stripe.android.paymentsheet.state.PaymentElementLoader
import com.stripe.android.paymentsheet.state.PaymentSheetState
import com.stripe.android.paymentsheet.ui.PrimaryButtonIcon
import com.stripe.android.paymentsheet.utils.ViewModelStoreTestRule
import com.stripe.android.paymentsheet.verticalmode.BankFormInteractor
import com.stripe.android.paymentsheet.verticalmode.PaymentMethodIncentiveInteractor
import com.stripe.android.testing.CoroutineTestRule
import com.stripe.android.testing.FakeErrorReporter
import com.stripe.android.testing.FeatureFlagTestRule
import com.stripe.android.uicore.image.DefaultStripeImageLoader
import com.stripe.android.uicore.utils.stateFlowOf
import com.stripe.android.utils.FakeLinkComponent
import com.stripe.android.utils.FakeLinkConfigurationCoordinator
import com.stripe.android.utils.FakePaymentElementLoader
import com.stripe.android.utils.PaymentElementCallbackTestRule
import com.stripe.android.utils.RelayingPaymentElementLoader
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Rule
import org.junit.rules.RuleChain
import org.junit.runner.RunWith
import org.mockito.Mockito.never
import org.mockito.Mockito.verifyNoInteractions
import org.mockito.kotlin.any
import org.mockito.kotlin.anyOrNull
import org.mockito.kotlin.argThat
import org.mockito.kotlin.argWhere
import org.mockito.kotlin.argumentCaptor
import org.mockito.kotlin.eq
import org.mockito.kotlin.isA
import org.mockito.kotlin.isNull
import org.mockito.kotlin.mock
import org.mockito.kotlin.reset
import org.mockito.kotlin.verify
import org.mockito.kotlin.whenever
import org.robolectric.RobolectricTestParameterInjector
import kotlin.test.BeforeTest
import kotlin.test.Test

@OptIn(CheckoutSessionPreview::class)
@Suppress("DEPRECATION")
@RunWith(RobolectricTestParameterInjector::class)
internal class DefaultFlowControllerTest {

    private val networkRule = NetworkRule()

    @get:Rule
    val paymentElementCallbackTestRule = PaymentElementCallbackTestRule()

    @get:Rule
    val checkoutRuleChain: RuleChain = RuleChain
        .outerRule(networkRule)

    private val paymentOptionResultCallback = mock<PaymentOptionResultCallback>()
    private val paymentResultCallback = mock<PaymentSheetResultCallback>()
    private val eventReporter = mock<EventReporter>()

    private val paymentOptionActivityLauncher =
        mock<ActivityResultLauncher<PaymentOptionContract.Args>>()

    private val sheetActivityLauncher = mock<ActivityResultLauncher<EmbeddedActivityArgs>>()

    @get:Rule
    val sheetActivityFlagRule = FeatureFlagTestRule(FeatureFlags.paymentSheetUsesSheetActivity, false)

    private val flowControllerLinkPaymentLauncher = mock<LinkPaymentLauncher>()
    private val walletsButtonLinkPaymentLauncher = mock<LinkPaymentLauncher>()

    private val lifecycleOwner = TestLifecycleOwner()

    private val testDispatcher = UnconfinedTestDispatcher()
    private val testScope = TestScope(testDispatcher)

    private val application = ApplicationProvider.getApplicationContext<Application>()
    private val context = application.applicationContext

    private val activityResultCaller: ActivityResultCaller = mock()

    private val linkGate = FakeLinkGate()

    private val linkAccountHolder = LinkAccountHolder(SavedStateHandle())

    @get:Rule
    val coroutineTestRule = CoroutineTestRule(testDispatcher)

    @get:Rule
    val viewModelStoreRule = ViewModelStoreTestRule()

    @Suppress("LongMethod")
    @BeforeTest
    fun setup() {
        PaymentConfiguration.init(application.applicationContext, ApiKeyFixtures.FAKE_PUBLISHABLE_KEY)

        whenever(
            activityResultCaller.registerForActivityResult(
                any<PaymentOptionContract>(),
                any()
            )
        ).thenReturn(paymentOptionActivityLauncher)

        whenever(
            activityResultCaller.registerForActivityResult(eq(EmbeddedSheetContract), any())
        ).thenReturn(sheetActivityLauncher)

        lifecycleOwner.currentState = Lifecycle.State.RESUMED
    }

    @Test
    fun `successful payment should fire analytics event`() = runTest {
        val viewModel = createViewModel()
        val flowController = createFlowController(viewModel = viewModel)

        flowController.configureExpectingSuccess()

        viewModel.paymentSelection = PaymentSelection.New.Card(
            PaymentMethodCreateParamsFixtures.DEFAULT_CARD,
            mock(),
            mock()
        )

        flowController.onPaymentResult(PaymentResult.Completed)

        verify(eventReporter)
            .onPaymentSuccess(
                paymentSelection = isA<PaymentSelection.New>(),
                deferredIntentConfirmationType = isNull(),
                intentId = isNull(),
            )
    }

    @Test
    fun `successful payment should clear viewmodel state`() = runTest {
        val viewModel = createViewModel()
        val flowController = createFlowController(viewModel = viewModel)

        flowController.configureExpectingSuccess()

        viewModel.paymentSelection = PaymentSelection.New.Card(
            PaymentMethodCreateParamsFixtures.DEFAULT_CARD,
            mock(),
            mock()
        )

        flowController.onPaymentResult(PaymentResult.Completed)

        assertThat(viewModel.paymentSelection).isNull()
        assertThat(viewModel.state).isNull()
        assertThat(viewModel.previousConfigureRequest).isNull()

        assertThat(flowController.getPaymentOption()).isNull()
    }

    @Test
    fun `successful payment should not clear viewmodel state if specified`() = confirmationTest {
        val viewModel = createViewModel()
        val flowController = createFlowController(viewModel = viewModel)

        flowController.configureExpectingSuccess()

        val paymentSelection = PaymentSelection.New.Card(
            PaymentMethodCreateParamsFixtures.DEFAULT_CARD,
            mock(),
            mock()
        )

        viewModel.paymentSelection = paymentSelection
        viewModel.previousNewSelections.stashNewSelection(PaymentMethodFixtures.CARD_PAYMENT_SELECTION)

        confirmationState.value = ConfirmationHandler.State.Complete(
            ConfirmationHandler.Result.Succeeded(
                intent = PaymentIntentFixtures.PI_REQUIRES_PAYMENT_METHOD,
                completedFullPaymentFlow = false,
            )
        )

        assertThat(viewModel.paymentSelection).isEqualTo(paymentSelection)
        assertThat(viewModel.previousNewSelections.previousNewSelection("card"))
            .isEqualTo(PaymentMethodFixtures.CARD_PAYMENT_SELECTION)
        assertThat(viewModel.state).isNotNull()
        assertThat(viewModel.previousConfigureRequest).isNotNull()
    }

    @Test
    fun `failed payment should fire analytics event`() = runTest {
        val viewModel = createViewModel()
        val flowController = createFlowController(viewModel = viewModel)

        flowController.configureExpectingSuccess()

        viewModel.paymentSelection = PaymentSelection.New.Card(
            PaymentMethodCreateParamsFixtures.DEFAULT_CARD,
            mock(),
            mock()
        )

        val error = APIConnectionException()
        flowController.onPaymentResult(PaymentResult.Failed(error))

        verify(eventReporter)
            .onPaymentFailure(
                paymentSelection = isA<PaymentSelection.New>(),
                error = eq(PaymentSheetConfirmationError(cause = error)),
            )
    }

    @Test
    fun `On fail due to invalid deferred intent usage, should report with expected integration error`() =
        confirmationTest {
            val eventReporter = FakeEventReporter()
            val flowController = createFlowController(
                eventReporter = eventReporter,
            ).apply {
                configureWithIntentConfiguration(
                    intentConfiguration = PaymentSheet.IntentConfiguration(
                        mode = PaymentSheet.IntentConfiguration.Mode.Payment(
                            amount = 5000,
                            currency = "USD",
                            captureMethod = PaymentSheet.IntentConfiguration.CaptureMethod.Automatic,
                        ),
                    ),
                    callback = { _, _ -> }
                )
            }

            val selection = PaymentMethodFixtures.CARD_PAYMENT_SELECTION

            flowController.onPaymentOptionResult(
                PaymentOptionsActivityResult.Succeeded(
                    paymentSelection = selection,
                    linkAccountInfo = LinkAccountUpdate.Value(null)
                )
            )

            flowController.confirm()

            val arguments = startTurbine.awaitItem()

            assertThat(arguments.confirmationOption).isEqualTo(
                PaymentMethodConfirmationOption.New(
                    createParams = selection.paymentMethodCreateParams,
                    optionsParams = selection.paymentMethodOptionsParams,
                    extraParams = selection.paymentMethodExtraParams,
                    shouldSave = selection.customerRequestedSave == PaymentSelection
                        .CustomerRequestedSave.RequestReuse,
                )
            )

            confirmationState.value = ConfirmationHandler.State.Complete(
                ConfirmationHandler.Result.Failed(
                    cause = InvalidDeferredIntentUsageException(),
                    message = "An error occurred!".resolvableString,
                    type = ConfirmationHandler.Result.Failed.ErrorType.Transaction(),
                )
            )

            val error = eventReporter.paymentFailureCalls.awaitItem().error

            assertThat(error.cause).isInstanceOf(InvalidDeferredIntentUsageException::class.java)
        }

    @Test
    fun `Sends correct event for transaction failure`() = confirmationTest {
        val viewModel = createViewModel()
        val flowController = createFlowController(viewModel = viewModel)

        val config = PaymentSheetFixtures.CONFIG_CUSTOMER_WITH_GOOGLEPAY
        val googlePayConfig = config.googlePay!!

        flowController.configureExpectingSuccess(
            configuration = config,
        )

        viewModel.paymentSelection = PaymentSelection.GooglePay

        flowController.confirm()

        val arguments = startTurbine.awaitItem()

        assertThat(arguments.confirmationOption).isEqualTo(
            GooglePayConfirmationOption(
                config = GooglePayConfirmationOption.Config(
                    environment = googlePayConfig.environment,
                    customLabel = googlePayConfig.label,
                    customAmount = googlePayConfig.amount,
                    merchantCountryCode = googlePayConfig.countryCode,
                    merchantCurrencyCode = googlePayConfig.currencyCode,
                    merchantName = config.merchantDisplayName,
                    billingDetailsCollectionConfiguration = config.billingDetailsCollectionConfiguration,
                    cardBrandFilter = PaymentSheetCardBrandFilter(config.cardBrandAcceptance),
                    cardFundingFilter = DefaultCardFundingFilter,
                ),
            )
        )

        val error = InvalidDeferredIntentUsageException()

        confirmationState.value = ConfirmationHandler.State.Complete(
            ConfirmationHandler.Result.Failed(
                cause = error,
                message = "An error occurred!".resolvableString,
                type = ConfirmationHandler.Result.Failed.ErrorType.Transaction(
                    analyticsValue = "transaction_error",
                    errorCode = "internal_error",
                ),
            )
        )

        verify(eventReporter).onPaymentFailure(
            paymentSelection = isA<PaymentSelection.GooglePay>(),
            error = eq(
                PaymentSheetConfirmationError(
                    cause = error,
                    analyticsValue = "transaction_error",
                    errorCode = "internal_error",
                )
            ),
        )
    }

    @Test
    fun `getPaymentOption() when defaultPaymentMethodId is null should be null`() {
        val flowController = createFlowController()
        assertThat(flowController.getPaymentOption()).isNull()
    }

    @Test
    fun `getPaymentOption() passes default appearance to factory when state is null`() =
        runPaymentOptionScenario(state = null) {
            flowController.getPaymentOption()

            val call = paymentOptionFactory.createCalls.awaitItem()
            assertThat(call.selection).isEqualTo(NEW_CARD_PAYMENT_SELECTION)
            assertThat(call.linkBrand).isNull()
            assertThat(call.appearance).isEqualTo(ConfigurationDefaults.appearance)
        }

    @Test
    fun `getPaymentOption() passes configured appearance and Link brand to factory`() {
        val appearance = PaymentSheet.Appearance(
            colorsLight = PaymentSheet.Colors.Builder.light().component(Color.BLACK).build(),
        )
        val config = PaymentSheetFixtures.CONFIG_CUSTOMER.newBuilder().appearance(appearance).build()
        val state = DefaultFlowController.State(
            paymentSheetState = PAYMENT_SHEET_STATE_FULL.copy(
                config = config.asCommonConfiguration(),
                paymentMethodMetadata = PaymentMethodMetadataFactory.create(linkBrand = LinkBrand.Link),
            ),
            config = config,
            declinedLink2FA = false,
        )

        runPaymentOptionScenario(state = state) {
            flowController.getPaymentOption()

            val call = paymentOptionFactory.createCalls.awaitItem()
            assertThat(call.selection).isEqualTo(NEW_CARD_PAYMENT_SELECTION)
            assertThat(call.linkBrand).isEqualTo(LinkBrand.Link)
            assertThat(call.appearance).isEqualTo(appearance)
        }
    }

    @Test
    fun `getPaymentOption() when defaultPaymentMethodId is not null should return expected value`() = runTest {
        val paymentMethods = PaymentMethodFixtures.createCards(5)
        val last4 = paymentMethods.first().card?.last4.orEmpty()

        val flowController = createFlowController(
            customer = PaymentSheetFixtures.EMPTY_CUSTOMER_STATE.copy(paymentMethods = paymentMethods),
            paymentSelection = PaymentSelection.Saved(paymentMethods.first()),
        )

        flowController.configureExpectingSuccess(
            configuration = PaymentSheetFixtures.CONFIG_CUSTOMER_WITH_GOOGLEPAY
        )

        val paymentOption = flowController.getPaymentOption()
        assertThat(paymentOption?.drawableResourceId).isEqualTo(R.drawable.stripe_ic_paymentsheet_card_visa_ref)
        assertThat(paymentOption?.label).isEqualTo("\u2066···· $last4\u2069")
        assertThat(paymentOption?.paymentMethodType).isEqualTo("card")
    }

    @Test
    fun `getPaymentOption() for new customer without saved payment methods returns null`() = runTest {
        val paymentMethods = PaymentMethodFixtures.createCards(5)
        val last4 = paymentMethods.first().card?.last4.orEmpty()

        // Initially configure for a customer with saved payment methods
        val paymentSheetLoader = FakePaymentElementLoader(
            customer = PaymentSheetFixtures.EMPTY_CUSTOMER_STATE.copy(paymentMethods = paymentMethods),
            paymentSelection = PaymentSelection.Saved(paymentMethods.first()),
        )

        val flowController = createFlowController(paymentSheetLoader)

        flowController.configureExpectingSuccess(
            configuration = PaymentSheetFixtures.CONFIG_CUSTOMER_WITH_GOOGLEPAY
        )

        val paymentOption = flowController.getPaymentOption()
        assertThat(paymentOption?.drawableResourceId).isEqualTo(R.drawable.stripe_ic_paymentsheet_card_visa_ref)
        assertThat(paymentOption?.label).isEqualTo("\u2066···· $last4\u2069")
        assertThat(paymentOption?.paymentMethodType).isEqualTo("card")

        // Simulate a real FlowControllerInitializer that fetches the payment methods for the new
        // customer, who doesn't have any saved payment methods
        paymentSheetLoader.updatePaymentMethods(emptyList())

        flowController.configureExpectingSuccess(
            clientSecret = PaymentSheetFixtures.DIFFERENT_CLIENT_SECRET,
            configuration = PaymentSheetFixtures.CONFIG_MINIMUM,
        )

        // Should return null instead of any cached value from the previous customer
        assertThat(flowController.getPaymentOption()).isNull()
    }

    @Test
    fun `getPaymentOption() returns null when setupFutureUsage is added via reconfiguration`() = runTest {
        val intentWithoutSFU = PaymentIntentFixtures.PI_REQUIRES_PAYMENT_METHOD

        val cardSelection = PaymentSelection.New.Card(
            paymentMethodCreateParams = PaymentMethodCreateParamsFixtures.DEFAULT_CARD,
            brand = CardBrand.Visa,
            customerRequestedSave = PaymentSelection.CustomerRequestedSave.NoRequest,
        )

        val paymentSheetLoader = FakePaymentElementLoader(
            stripeIntent = intentWithoutSFU,
            paymentSelection = cardSelection,
        )

        val flowController = createFlowController(
            paymentElementLoader = paymentSheetLoader,
            paymentSelectionUpdater = DefaultPaymentSelectionUpdater(),
        )

        val intentConfig = PaymentSheet.IntentConfiguration(
            mode = PaymentSheet.IntentConfiguration.Mode.Payment(
                amount = 5000,
                currency = "usd",
                captureMethod = PaymentSheet.IntentConfiguration.CaptureMethod.Automatic,
            ),
        )

        // First configure: no setupFutureUsage — card selection is preserved
        flowController.configureWithIntentConfigurationExpectingSuccess(intentConfig)
        assertThat(flowController.getPaymentOption()).isNotNull()

        // Merchant reconfigures with setupFutureUsage = OffSession
        paymentSheetLoader.updateStripeIntent(
            intentWithoutSFU.copy(setupFutureUsage = StripeIntent.Usage.OffSession)
        )

        val intentConfigWithSFU = PaymentSheet.IntentConfiguration(
            mode = PaymentSheet.IntentConfiguration.Mode.Payment(
                amount = 5000,
                currency = "usd",
                captureMethod = PaymentSheet.IntentConfiguration.CaptureMethod.Automatic,
            ).setupFutureUse(PaymentSheet.IntentConfiguration.SetupFutureUse.OffSession),
        )
        flowController.configureWithIntentConfigurationExpectingSuccess(intentConfigWithSFU)

        // Card selection should be invalidated — user must re-open payment sheet to see mandate
        assertThat(flowController.getPaymentOption()).isNull()
    }

    @Test
    fun `init with failure should return expected value`() = runTest {
        createFlowController(
            paymentElementLoader = FakePaymentElementLoader(shouldFail = true)
        ).configureExpectingError()
    }

    @Test
    fun `presentPaymentOptions() after successful init should launch with expected args`() = runTest {
        val flowController = createFlowController(linkState = null)

        flowController.configureExpectingSuccess()

        flowController.presentPaymentOptions()

        val expectedArgs = PaymentOptionContract.Args(
            state = PaymentSheetState.Full(
                customer = PaymentSheetFixtures.EMPTY_CUSTOMER_STATE,
                config = PaymentSheet.Configuration("com.stripe.android.paymentsheet.test").asCommonConfiguration(),
                paymentSelection = null,
                validationError = null,
                paymentMethodMetadata = PaymentMethodMetadataFactory.create(
                    hasCustomerConfiguration = true,
                    allowsDelayedPaymentMethods = false,
                    paymentMethodLayout = PaymentSheet.PaymentMethodLayout.Automatic,
                ),
            ),
            configuration = PaymentSheet.Configuration("com.stripe.android.paymentsheet.test"),
            enableLogging = ENABLE_LOGGING,
            productUsage = PRODUCT_USAGE,
            linkAccountInfo = LinkAccountUpdate.Value(null),
            paymentElementCallbackIdentifier = FLOW_CONTROLLER_CALLBACK_TEST_IDENTIFIER,
            walletButtonsRendered = false,
            featuredInstitutions = null,
        )

        verify(paymentOptionActivityLauncher).launch(eq(expectedArgs), anyOrNull())
    }

    @Test
    fun `sheet activity launches with loaded state and host configuration`() = runSheetActivityScenario {
        viewModel.paymentSelection = PaymentSelection.GooglePay

        flowController.presentPaymentOptions()

        val args = argumentCaptor<EmbeddedActivityArgs>()
        verify(sheetActivityLauncher).launch(args.capture(), anyOrNull())
        verifyNoInteractions(paymentOptionActivityLauncher)
        assertThat(args.firstValue.productUsage).isEqualTo(PRODUCT_USAGE)
        assertThat(args.firstValue.paymentElementCallbackIdentifier).isEqualTo(FLOW_CONTROLLER_CALLBACK_TEST_IDENTIFIER)
        assertThat(args.firstValue.statusBarColor).isEqualTo(viewModel.statusBarColor)
        assertThat(args.firstValue.sheetAction).isEqualTo(SheetAction.Continue)
        assertThat(args.firstValue.launchMode).isEqualTo(EmbeddedLaunchMode.PaymentOptions)
        assertThat(args.firstValue.sheetBehavior.analytics.session).isEqualTo(SheetAnalyticsSession.CustomHostOwned)
        assertThat(args.firstValue.sheetBehavior.confirmation.allowsManualConfirmation).isFalse()
        assertThat(args.firstValue.sheetBehavior.confirmation.logOutLinkOnSuccess).isFalse()
        val source = args.firstValue.source as SheetSource.Loaded
        assertThat(source.metadata).isEqualTo(viewModel.state?.paymentSheetState?.paymentMethodMetadata)
        assertThat(source.configuration).isEqualTo(viewModel.state?.config?.asCommonConfiguration())
        assertThat(source.initialState.selection).isEqualTo(PaymentSelection.GooglePay)
        assertThat(source.initialState.customerState).isEqualTo(viewModel.state?.paymentSheetState?.customer)
        assertThat(source.initialState.linkAccountInfo).isEqualTo(linkAccountHolder.linkAccountInfo.value)
        assertThat(source.initialState.previousNewSelections.isEmpty).isTrue()
    }

    @Test
    fun `sheet result returns selection and synchronizes customer and Link state`() = runSheetActivityScenario {
        val selection = PaymentSelection.Saved(PaymentMethodFixtures.CARD_PAYMENT_METHOD)
        val customer = PaymentSheetFixtures.EMPTY_CUSTOMER_STATE.copy(
            paymentMethods = listOf(PaymentMethodFixtures.CARD_PAYMENT_METHOD),
        )
        val linkInfo = LinkAccountUpdate.Value(TestFactory.LINK_ACCOUNT)

        callback.onActivityResult(
            EmbeddedActivityResult.SelectionReturned(
                selection = selection,
                synced = SheetSyncedState(customer, linkInfo, Bundle()),
                checkoutSessionResponse = null,
                launchMode = EmbeddedLaunchMode.PaymentOptions,
            )
        )

        assertThat(viewModel.paymentSelection).isEqualTo(selection)
        assertThat(selection.hasAcknowledgedSepaMandate).isTrue()
        assertThat(viewModel.state?.paymentSheetState?.customer).isEqualTo(customer)
        assertThat(linkAccountHolder.linkAccountInfo.value).isEqualTo(linkInfo)
        verify(paymentOptionResultCallback).onPaymentOptionResult(
            argWhere { !it.didCancel && it.paymentOption != null }
        )
    }

    @Test
    fun `sheet cancellation synchronizes state and preserves selection`() = runSheetActivityScenario {
        viewModel.paymentSelection = PaymentSelection.GooglePay
        val linkInfo = LinkAccountUpdate.Value(TestFactory.LINK_ACCOUNT)

        callback.onActivityResult(
            EmbeddedActivityResult.Cancelled(
                synced = SheetSyncedState(null, linkInfo, Bundle()),
                launchMode = EmbeddedLaunchMode.PaymentOptions,
            )
        )

        assertThat(viewModel.paymentSelection).isEqualTo(PaymentSelection.GooglePay)
        assertThat(viewModel.state?.paymentSheetState?.customer).isNull()
        assertThat(linkAccountHolder.linkAccountInfo.value).isEqualTo(linkInfo)
        verify(paymentOptionResultCallback).onPaymentOptionResult(argWhere { it.didCancel && it.paymentOption != null })
    }

    @Test
    fun `sheet error reports cancellation`() = runSheetActivityScenario {
        callback.onActivityResult(
            EmbeddedActivityResult.Error(IllegalStateException("Failed"), EmbeddedLaunchMode.PaymentOptions)
        )

        verify(paymentOptionResultCallback).onPaymentOptionResult(argWhere { it.didCancel })
    }

    @Test
    fun `sheet launcher is unregistered when owner is destroyed`() {
        createFlowController()

        lifecycleOwner.currentState = Lifecycle.State.DESTROYED

        verify(sheetActivityLauncher).unregister()
        verify(paymentOptionActivityLauncher).unregister()
    }

    @Test
    fun `sheet launch from invalid host reports failure`() = runSheetActivityScenario {
        whenever(sheetActivityLauncher.launch(any(), anyOrNull())).thenThrow(IllegalStateException("Boom"))

        flowController.presentPaymentOptions()

        val result = argumentCaptor<PaymentSheetResult.Failed>()
        verify(paymentResultCallback).onPaymentSheetResult(result.capture())
        assertThat(result.firstValue.error).hasMessageThat().startsWith("The host activity is not in a valid state")
    }

    @Test
    fun `sheet returning no selection clears the previous selection`() = runSheetActivityScenario {
        viewModel.paymentSelection = PaymentSelection.GooglePay

        callback.onActivityResult(
            EmbeddedActivityResult.SelectionReturned(
                selection = null,
                synced = SheetSyncedState(null, LinkAccountUpdate.Value(null), Bundle()),
                checkoutSessionResponse = null,
                launchMode = EmbeddedLaunchMode.PaymentOptions,
            )
        )

        assertThat(viewModel.paymentSelection).isNull()
        verify(paymentOptionResultCallback).onPaymentOptionResult(
            argWhere { !it.didCancel && it.paymentOption == null }
        )
    }

    @Test
    fun `sheet cancel restores the updated saved payment method`() = runSheetActivityScenario {
        val initialMethod = PaymentMethodFixtures.CARD_PAYMENT_METHOD
        viewModel.paymentSelection = PaymentSelection.Saved(initialMethod)
        val updatedMethod = initialMethod.copy(
            billingDetails = PaymentMethod.BillingDetails(name = "Updated name"),
        )
        val customer = PaymentSheetFixtures.EMPTY_CUSTOMER_STATE.copy(paymentMethods = listOf(updatedMethod))

        callback.onActivityResult(
            EmbeddedActivityResult.Cancelled(
                SheetSyncedState(customer, LinkAccountUpdate.Value(null), Bundle()),
                EmbeddedLaunchMode.PaymentOptions,
            )
        )

        assertThat((viewModel.paymentSelection as PaymentSelection.Saved).paymentMethod).isEqualTo(updatedMethod)
        assertThat(viewModel.state?.paymentSheetState?.customer).isEqualTo(customer)
        verify(paymentOptionResultCallback).onPaymentOptionResult(argWhere { it.didCancel && it.paymentOption != null })
    }

    @Test
    fun `sheet cancel preserves an acknowledged saved SEPA mandate`() = runSheetActivityScenario {
        val paymentMethod = PaymentMethodFixtures.SEPA_DEBIT_PAYMENT_METHOD
        viewModel.paymentSelection = PaymentSelection.Saved(paymentMethod).also {
            it.hasAcknowledgedSepaMandate = true
        }
        val customer = PaymentSheetFixtures.EMPTY_CUSTOMER_STATE.copy(paymentMethods = listOf(paymentMethod))

        callback.onActivityResult(
            EmbeddedActivityResult.Cancelled(
                SheetSyncedState(customer, LinkAccountUpdate.Value(null), Bundle()),
                EmbeddedLaunchMode.PaymentOptions,
            )
        )

        assertThat((viewModel.paymentSelection as PaymentSelection.Saved).paymentMethod).isEqualTo(paymentMethod)
        assertThat(viewModel.paymentSelection?.hasAcknowledgedSepaMandate).isTrue()
    }

    @Test
    fun `sheet cancel clears a saved payment method removed from the customer`() = runSheetActivityScenario {
        viewModel.paymentSelection = PaymentSelection.Saved(PaymentMethodFixtures.CARD_PAYMENT_METHOD)

        callback.onActivityResult(
            EmbeddedActivityResult.Cancelled(
                SheetSyncedState(PaymentSheetFixtures.EMPTY_CUSTOMER_STATE, LinkAccountUpdate.Value(null), Bundle()),
                EmbeddedLaunchMode.PaymentOptions,
            )
        )

        assertThat(viewModel.paymentSelection).isNull()
        verify(paymentOptionResultCallback).onPaymentOptionResult(argWhere { it.didCancel && it.paymentOption == null })
    }

    @Test
    fun `sheet Link re-selection preserves previous payment details when omitted`() = runSheetActivityScenario {
        viewModel.paymentSelection = LINK_SELECTION

        callback.onActivityResult(
            EmbeddedActivityResult.SelectionReturned(
                selection = LINK_SELECTION.copy(selectedPayment = null),
                synced = SheetSyncedState(null, LinkAccountUpdate.Value(TestFactory.LINK_ACCOUNT), Bundle()),
                checkoutSessionResponse = null,
                launchMode = EmbeddedLaunchMode.PaymentOptions,
            )
        )

        assertThat(viewModel.paymentSelection).isEqualTo(LINK_SELECTION)
    }

    @Test
    fun `sheet Link re-selection retains returned payment details`() = runSheetActivityScenario {
        viewModel.paymentSelection = LINK_SELECTION
        val updatedSelection = LINK_SELECTION.copy(
            selectedPayment = LinkPaymentMethod.ConsumerPaymentDetails(
                details = TestFactory.CONSUMER_PAYMENT_DETAILS_CARD,
                collectedCvc = "123",
                billingPhone = null,
            ),
        )

        callback.onActivityResult(
            EmbeddedActivityResult.SelectionReturned(
                selection = updatedSelection,
                synced = SheetSyncedState(null, LinkAccountUpdate.Value(TestFactory.LINK_ACCOUNT), Bundle()),
                checkoutSessionResponse = null,
                launchMode = EmbeddedLaunchMode.PaymentOptions,
            )
        )

        assertThat(viewModel.paymentSelection).isEqualTo(updatedSelection)
    }

    @Test
    fun `sheet Link selection after logout clears previous payment details`() = runSheetActivityScenario {
        viewModel.paymentSelection = LINK_SELECTION

        callback.onActivityResult(
            EmbeddedActivityResult.SelectionReturned(
                selection = LINK_SELECTION,
                synced = SheetSyncedState(null, LinkAccountUpdate.Value(null), Bundle()),
                checkoutSessionResponse = null,
                launchMode = EmbeddedLaunchMode.PaymentOptions,
            )
        )

        assertThat((viewModel.paymentSelection as PaymentSelection.Link).selectedPayment).isNull()
    }

    @Test
    fun `sheet cancel after Link logout clears restored payment details`() = runSheetActivityScenario {
        viewModel.paymentSelection = LINK_SELECTION

        callback.onActivityResult(
            EmbeddedActivityResult.Cancelled(
                SheetSyncedState(null, LinkAccountUpdate.Value(null), Bundle()),
                EmbeddedLaunchMode.PaymentOptions,
            )
        )

        assertThat((viewModel.paymentSelection as PaymentSelection.Link).selectedPayment).isNull()
    }

    @Test
    fun `sheet cancel preserves restored Link payment details while logged in`() = runSheetActivityScenario {
        viewModel.paymentSelection = LINK_SELECTION

        callback.onActivityResult(
            EmbeddedActivityResult.Cancelled(
                SheetSyncedState(null, LinkAccountUpdate.Value(TestFactory.LINK_ACCOUNT), Bundle()),
                EmbeddedLaunchMode.PaymentOptions,
            )
        )

        assertThat(viewModel.paymentSelection).isEqualTo(LINK_SELECTION)
    }

    @Test
    fun `sheet continue persists new selection drafts for the next launch`() = runSheetActivityScenario {
        val drafts = Bundle().apply { stashNewSelection(PaymentMethodFixtures.CARD_PAYMENT_SELECTION) }

        callback.onActivityResult(
            EmbeddedActivityResult.SelectionReturned(
                selection = PaymentSelection.GooglePay,
                synced = SheetSyncedState(null, LinkAccountUpdate.Value(null), drafts),
                checkoutSessionResponse = null,
                launchMode = EmbeddedLaunchMode.PaymentOptions,
            )
        )
        flowController.presentPaymentOptions()

        val args = argumentCaptor<EmbeddedActivityArgs>()
        verify(sheetActivityLauncher).launch(args.capture(), anyOrNull())
        val initialState = (args.firstValue.source as SheetSource.Loaded).initialState
        assertThat(initialState.previousNewSelections.previousNewSelection("card"))
            .isEqualTo(PaymentMethodFixtures.CARD_PAYMENT_SELECTION)
    }

    @Test
    fun `sheet cancel persists new selection drafts for the next launch`() = runSheetActivityScenario {
        val drafts = Bundle().apply { stashNewSelection(PaymentMethodFixtures.CASHAPP_PAYMENT_SELECTION) }

        callback.onActivityResult(
            EmbeddedActivityResult.Cancelled(
                SheetSyncedState(null, LinkAccountUpdate.Value(null), drafts),
                EmbeddedLaunchMode.PaymentOptions,
            )
        )
        flowController.presentPaymentOptions()

        val args = argumentCaptor<EmbeddedActivityArgs>()
        verify(sheetActivityLauncher).launch(args.capture(), anyOrNull())
        val initialState = (args.firstValue.source as SheetSource.Loaded).initialState
        assertThat(initialState.previousNewSelections.previousNewSelection("cashapp"))
            .isEqualTo(PaymentMethodFixtures.CASHAPP_PAYMENT_SELECTION)
    }

    @Test
    fun `bank draft removal survives sheet result and reopening while switching retains drafts`(
        @TestParameter(value = ["USBankAccount", "Link"]) bankType: PaymentMethod.Type,
        @TestParameter removeAccount: Boolean,
        @TestParameter cancel: Boolean,
    ) = runSheetActivityScenario {
        assertThat(viewModel.paymentSelection).isNull()
        val selectionHolder = DefaultEmbeddedSelectionHolder(SavedStateHandle())
        val bankSelection = PaymentMethodFixtures.US_BANK_PAYMENT_SELECTION.copy(
            paymentMethodCreateParams = if (bankType == PaymentMethod.Type.Link) {
                PaymentMethodCreateParams.createInstantDebits(
                    requiresMandate = true,
                    productUsage = emptySet(),
                    clientAttributionMetadata = PaymentMethodMetadataFixtures.CLIENT_ATTRIBUTION_METADATA,
                )
            } else {
                PaymentMethodFixtures.US_BANK_PAYMENT_SELECTION.paymentMethodCreateParams
            },
        )
        val bankArguments = bankFormArguments(selectionHolder, bankType)
        selectionHolder.setSelection(PaymentMethodFixtures.CARD_PAYMENT_SELECTION)
        bankArguments.onLinkedBankAccountChanged(bankSelection)
        assertThat(selectionHolder.getPreviousNewSelection(bankType.code)).isEqualTo(bankSelection)
        if (removeAccount) {
            bankArguments.onBankAccountReset()
            bankArguments.onLinkedBankAccountChanged(null)
        } else {
            selectionHolder.setSelection(null)
            selectionHolder.setSelection(PaymentMethodFixtures.CARD_PAYMENT_SELECTION)
        }
        val synced = SheetSyncedState(null, LinkAccountUpdate.Value(null), selectionHolder.previousNewSelections)
        callback.onActivityResult(
            if (cancel) {
                EmbeddedActivityResult.Cancelled(synced, EmbeddedLaunchMode.PaymentOptions)
            } else {
                EmbeddedActivityResult.SelectionReturned(
                    selection = selectionHolder.selection.value,
                    synced = synced,
                    checkoutSessionResponse = null,
                    launchMode = EmbeddedLaunchMode.PaymentOptions,
                )
            }
        )
        flowController.presentPaymentOptions()

        val args = argumentCaptor<EmbeddedActivityArgs>()
        verify(sheetActivityLauncher).launch(args.capture(), anyOrNull())
        val initialState = (args.firstValue.source as SheetSource.Loaded).initialState
        val reopenedHolder = DefaultEmbeddedSelectionHolder(SavedStateHandle()).apply {
            setPreviousNewSelections(initialState.previousNewSelections)
        }
        val reopenedBank = bankFormArguments(reopenedHolder, bankType)
            .draftPaymentSelection as? PaymentSelection.New.USBankAccount
        assertThat(reopenedBank?.screenState?.linkedBankAccount)
            .isEqualTo(bankSelection.screenState.linkedBankAccount.takeUnless { removeAccount })
        assertThat(reopenedHolder.getPreviousNewSelection("card"))
            .isEqualTo(PaymentMethodFixtures.CARD_PAYMENT_SELECTION)
    }

    @Test
    fun `payment completion discards new selection drafts`() = runSheetActivityScenario {
        viewModel.previousNewSelections.stashNewSelection(PaymentMethodFixtures.CARD_PAYMENT_SELECTION)
        assertThat(viewModel.previousNewSelections.isEmpty).isFalse()

        flowController.onPaymentResult(PaymentResult.Completed)

        assertThat(viewModel.previousNewSelections.isEmpty).isTrue()
    }

    @Test
    fun `session reset discards new selection drafts`() = runSheetActivityScenario {
        viewModel.previousNewSelections.stashNewSelection(PaymentMethodFixtures.CARD_PAYMENT_SELECTION)
        assertThat(viewModel.previousNewSelections.isEmpty).isFalse()

        viewModel.resetSession()

        assertThat(viewModel.previousNewSelections.isEmpty).isTrue()
    }

    @Test
    fun `sheet autocomplete address is retained for billing analytics on confirm`() = runSheetActivityScenario {
        val autocompleteAddress = Address(line1 = "123 Main St", postalCode = "94107", country = "US")
        val selection = NEW_CARD_PAYMENT_SELECTION.copy(
            paymentMethodCreateParams = PaymentMethodCreateParamsFixtures.DEFAULT_CARD.copy(
                billingDetails = PaymentMethod.BillingDetails(
                    address = autocompleteAddress.copy(postalCode = "94108"),
                ),
            ),
        )
        callback.onActivityResult(
            EmbeddedActivityResult.SelectionReturned(
                selection = selection,
                synced = SheetSyncedState(null, LinkAccountUpdate.Value(null), Bundle()),
                checkoutSessionResponse = null,
                launchMode = EmbeddedLaunchMode.PaymentOptions,
                autocompleteFilledAddress = autocompleteAddress,
            )
        )
        assertThat(viewModel.autocompleteFilledAddress).isEqualTo(autocompleteAddress)

        flowController.confirm()
        viewModel.handle.reportBillingAddressCompleted(selection, eventReporter)

        verify(eventReporter).onBillingAddressCompleted(
            addressCountryCode = "US",
            autocompleteResultSelected = true,
            editDistance = 1,
        )
    }

    @Test
    fun `sheet selection without autocomplete clears previous attribution`() = runSheetActivityScenario {
        viewModel.autocompleteFilledAddress = Address(line1 = "123 Main St", country = "US")

        callback.onActivityResult(
            EmbeddedActivityResult.SelectionReturned(
                selection = NEW_CARD_PAYMENT_SELECTION,
                synced = SheetSyncedState(null, LinkAccountUpdate.Value(null), Bundle()),
                checkoutSessionResponse = null,
                launchMode = EmbeddedLaunchMode.PaymentOptions,
            )
        )

        assertThat(viewModel.autocompleteFilledAddress).isNull()
    }

    private fun bankFormArguments(
        holder: DefaultEmbeddedSelectionHolder,
        bankType: PaymentMethod.Type,
    ): USBankAccountFormArguments {
        return USBankAccountFormArguments.createForEmbedded(
            paymentMethodMetadata = PaymentMethodMetadataFactory.create(),
            selectedPaymentMethodCode = bankType.code,
            hostedSurface = "test_surface",
            isCompleteFlow = false,
            primaryButtonIcon = stateFlowOf(PrimaryButtonIcon.None),
            draftPaymentSelection = holder.getPreviousNewSelection(bankType.code),
            bankFormInteractor = BankFormInteractor(
                onBankAccountReset = holder::clearPreviousNewSelection,
                updateSelection = holder::setSelection,
                paymentMethodIncentiveInteractor = PaymentMethodIncentiveInteractor(incentive = null),
            ),
            hasSavedPaymentMethods = false,
            autocompleteAddressInteractorFactory = null,
            onMandateTextChanged = { _, _ -> },
            onAnalyticsEvent = {},
            onUpdatePrimaryButtonUIState = {},
            onError = {},
            onFormCompleted = {},
        )
    }

    private fun runSheetActivityScenario(block: suspend SheetActivityScenario.() -> Unit) = runTest {
        sheetActivityFlagRule.setEnabled(true)
        val viewModel = createViewModel()
        val flowController = createFlowController(viewModel = viewModel, linkState = null)
        flowController.configureExpectingSuccess()
        SheetActivityScenario(viewModel, flowController, sheetResultCallback()).block()
    }

    private class SheetActivityScenario(
        val viewModel: FlowControllerViewModel,
        val flowController: DefaultFlowController,
        val callback: ActivityResultCallback<EmbeddedActivityResult>,
    )

    private fun sheetResultCallback(): ActivityResultCallback<EmbeddedActivityResult> {
        val callback = argumentCaptor<ActivityResultCallback<EmbeddedActivityResult>>()
        verify(activityResultCaller).registerForActivityResult(eq(EmbeddedSheetContract), callback.capture())
        return callback.firstValue
    }

    @Test
    fun `presentPaymentOptions() without successful init should fail`() {
        val flowController = createFlowController()

        verifyNoInteractions(paymentResultCallback)
        flowController.presentPaymentOptions()
        val resultCaptor = argumentCaptor<PaymentSheetResult.Failed>()
        verify(paymentResultCallback).onPaymentSheetResult(resultCaptor.capture())

        assertThat(resultCaptor.firstValue.error).hasMessageThat()
            .startsWith("FlowController must be successfully initialized")
    }

    @Test
    fun `presentPaymentOptions() with activity destroyed should fail`() = runTest {
        val flowController = createFlowController()
        flowController.configureExpectingSuccess(
            configuration = PaymentSheetFixtures.CONFIG_CUSTOMER_WITH_GOOGLEPAY,
        )
        lifecycleOwner.currentState = Lifecycle.State.DESTROYED
        whenever(paymentOptionActivityLauncher.launch(any(), any())).thenThrow(IllegalStateException("Boom"))
        verifyNoInteractions(paymentResultCallback)

        flowController.presentPaymentOptions()
        val resultCaptor = argumentCaptor<PaymentSheetResult.Failed>()
        verify(paymentResultCallback).onPaymentSheetResult(resultCaptor.capture())

        assertThat(resultCaptor.firstValue.error).hasMessageThat()
            .isEqualTo("The host activity is not in a valid state (DESTROYED).")
    }

    @Test
    fun `presentPaymentOptions shows Link picker when a Link payment method is already selected`() = runTest {
        linkGate.setShowRuxInFlowController(true)

        val verifiedLinkAccount = TestFactory.LINK_ACCOUNT
        val flowController = createFlowController(
            paymentSelection = PaymentSelection.Link(
                brand = LinkBrand.Link,
                selectedPayment = LinkPaymentMethod.ConsumerPaymentDetails(
                    details = TestFactory.CONSUMER_PAYMENT_DETAILS_CARD,
                    collectedCvc = null,
                    billingPhone = null
                )
            )
        )
        flowController.configureExpectingSuccess()

        // Accounts found while configuring are written after FlowController binds its Link state to the customer.
        linkAccountHolder.set(LinkAccountUpdate.Value(verifiedLinkAccount))

        flowController.presentPaymentOptions()

        verify(flowControllerLinkPaymentLauncher).present(
            configuration = any(),
            paymentMethodMetadata = any(),
            linkAccountInfo = anyOrNull(),
            launchMode = any(),
            linkExpressMode = any(),
            statusBarColor = anyOrNull(),
        )

        verify(paymentOptionActivityLauncher, never()).launch(any(), anyOrNull())
    }

    @Test
    fun `presentPaymentOptions should not launch Link 2FA after dismissing it once`() = runTest {
        linkGate.setShowRuxInFlowController(true)

        // Create a verificationStartedAccount with VerificationStarted status
        // Use auth levels that don't meet minimum so account is VerificationStarted, not Verified
        val session = CONSUMER_SESSION.copy(
            verificationSessions = listOf(VERIFICATION_STARTED_SESSION),
            currentAuthenticationLevel = ConsumerSession.AuthenticationLevel.NotAuthenticated,
            minimumAuthenticationLevel = ConsumerSession.AuthenticationLevel.OneFactorAuthentication,
        )
        val verificationStartedAccount = LinkAccount(consumerSession = session)

        // Create flow controller with Link payment method
        val flowController = createFlowController(
            paymentSelection = PaymentSelection.Link(
                brand = LinkBrand.Link,
                selectedPayment = LinkPaymentMethod.ConsumerPaymentDetails(
                    details = TestFactory.CONSUMER_PAYMENT_DETAILS_CARD,
                    collectedCvc = null,
                    billingPhone = null
                )
            )
        )

        flowController.configureExpectingSuccess()

        // Set the account holder with VerificationStarted status
        linkAccountHolder.set(LinkAccountUpdate.Value(verificationStartedAccount))

        // First call to present payment options
        flowController.presentPaymentOptions()

        // Verify Link launcher was called for the first time
        verify(flowControllerLinkPaymentLauncher).present(
            configuration = any(),
            paymentMethodMetadata = any(),
            linkAccountInfo = anyOrNull(),
            launchMode = any(),
            linkExpressMode = any(),
            statusBarColor = anyOrNull(),
        )

        // Simulate user dismissing 2FA with back press
        flowController.onLinkResultFromFlowController(
            LinkActivityResult.Canceled(
                reason = Reason.BackPressed,
                linkAccountUpdate = LinkAccountUpdate.Value(verificationStartedAccount)
            )
        )

        // Reset the mock to clear previous invocations
        reset(flowControllerLinkPaymentLauncher)

        // Try to present payment options again
        flowController.presentPaymentOptions()

        // Verify Link launcher was NOT called the second time
        verify(flowControllerLinkPaymentLauncher, never()).present(
            configuration = any(),
            paymentMethodMetadata = any(),
            linkAccountInfo = anyOrNull(),
            linkExpressMode = any(),
            launchMode = any(),
            statusBarColor = anyOrNull(),
        )

        // Verify payment option launcher was called instead
        verify(paymentOptionActivityLauncher).launch(any(), anyOrNull())
    }

    @Test
    fun `onLinkResultFromFlowController with back press should return the unchanged Link selection`() = runTest {
        val flowController = createFlowController(
            paymentSelection = PaymentSelection.Link(
                brand = LinkBrand.Link,
                selectedPayment = LinkPaymentMethod.ConsumerPaymentDetails(
                    details = TestFactory.CONSUMER_PAYMENT_DETAILS_CARD,
                    collectedCvc = null,
                    billingPhone = null
                )
            )
        )
        flowController.configureExpectingSuccess()

        flowController.onLinkResultFromFlowController(
            LinkActivityResult.Canceled(
                reason = Reason.BackPressed,
                linkAccountUpdate = LinkAccountUpdate.Value(TestFactory.LINK_ACCOUNT)
            )
        )

        verify(paymentOptionResultCallback).onPaymentOptionResult(
            argWhere { it.didCancel && it.paymentOption?.paymentMethodType == "link" }
        )
        verify(paymentOptionActivityLauncher, never()).launch(any(), anyOrNull())
    }

    @Test
    fun `onLinkResultFromFlowController with logout should fallback to default saved payment method`() = runTest {
        val savedPaymentMethods = PaymentMethodFixtures.createCards(3)
        val defaultPaymentMethodId = savedPaymentMethods.first().id

        val customer = PaymentSheetFixtures.EMPTY_CUSTOMER_STATE.copy(
            paymentMethods = savedPaymentMethods,
            defaultPaymentMethodId = defaultPaymentMethodId
        )

        val flowController = createFlowController(
            customer = customer,
            paymentSelection = PaymentSelection.Link(
                brand = LinkBrand.Link,
                selectedPayment = LinkPaymentMethod.ConsumerPaymentDetails(
                    details = TestFactory.CONSUMER_PAYMENT_DETAILS_CARD,
                    collectedCvc = null,
                    billingPhone = null
                )
            )
        )

        flowController.configureExpectingSuccess(
            configuration = PaymentSheetFixtures.CONFIG_CUSTOMER_WITH_GOOGLEPAY.newBuilder()
                .billingDetailsCollectionConfiguration(
                    PaymentSheet.BillingDetailsCollectionConfiguration(
                        // Enable default payment method feature
                        attachDefaultsToPaymentMethod = true
                    )
                ).build()
        )

        // Verify initial state - should have Link selected (getPaymentOption() returns null for Link)
        // Link selections don't have payment options until configured

        // Simulate Link logout through the public API
        flowController.onLinkResultFromFlowController(
            LinkActivityResult.Canceled(
                reason = Reason.LoggedOut,
                linkAccountUpdate = LinkAccountUpdate.Value(null)
            )
        )

        // Should fall back to default saved payment method - verify using getPaymentOption()
        val paymentOption = flowController.getPaymentOption()
        assertThat(paymentOption).isNotNull()
        assertThat(paymentOption?.paymentMethodType).isEqualTo("card")
        assertThat(paymentOption?.label)
            .isEqualTo("\u2066···· ${savedPaymentMethods.first().card?.last4}\u2069")

        // Verify callback was invoked with the fallback payment option
        verify(paymentOptionResultCallback).onPaymentOptionResult(
            argThat { result ->
                result.paymentOption != null &&
                    result.paymentOption.paymentMethodType == "card" &&
                    result.didCancel // should be true since canceled = true for logout
            }
        )
    }

    @Test
    fun `onLinkResultFromFlowController with logout and no default should fallback to first saved payment method`() =
        runTest {
            val savedPaymentMethods = PaymentMethodFixtures.createCards(3)

            val customer = PaymentSheetFixtures.EMPTY_CUSTOMER_STATE.copy(
                paymentMethods = savedPaymentMethods,
                defaultPaymentMethodId = null // No default set
            )

            val flowController = createFlowController(
                customer = customer,
                paymentSelection = PaymentSelection.Link(
                    brand = LinkBrand.Link,
                    selectedPayment = LinkPaymentMethod.ConsumerPaymentDetails(
                        details = TestFactory.CONSUMER_PAYMENT_DETAILS_CARD,
                        collectedCvc = null,
                        billingPhone = null
                    )
                )
            )

            flowController.configureExpectingSuccess()

            // Verify initial state - should have Link selected (getPaymentOption() returns null for Link)
            // Link selections don't have payment options until configured

            // Simulate Link logout through the public API
            flowController.onLinkResultFromFlowController(
                LinkActivityResult.Canceled(
                    reason = Reason.LoggedOut,
                    linkAccountUpdate = LinkAccountUpdate.Value(null)
                )
            )

            // Should fall back to first saved payment method (most recently used) - verify using getPaymentOption()
            val paymentOption = flowController.getPaymentOption()
            assertThat(paymentOption).isNotNull()
            assertThat(paymentOption?.paymentMethodType).isEqualTo("card")
            assertThat(paymentOption?.label)
                .isEqualTo("\u2066···· ${savedPaymentMethods.first().card?.last4}\u2069")

            // Verify callback was invoked
            verify(paymentOptionResultCallback).onPaymentOptionResult(
                argThat { result ->
                    result.paymentOption != null &&
                        result.paymentOption.paymentMethodType == "card" &&
                        result.didCancel // should be true since canceled = true for logout
                }
            )
        }

    @Test
    fun `onPaymentOptionResult() with saved payment method selection result should invoke callback with payment option`() =
        runTest {
            val flowController = createFlowController()

            flowController.configureExpectingSuccess(
                configuration = PaymentSheetFixtures.CONFIG_CUSTOMER_WITH_GOOGLEPAY,
            )

            flowController.onPaymentOptionResult(
                PaymentOptionsActivityResult.Succeeded(
                    paymentSelection = PaymentSelection.Saved(PaymentMethodFixtures.CARD_PAYMENT_METHOD),
                    linkAccountInfo = LinkAccountUpdate.Value(null)
                )
            )

            verify(paymentOptionResultCallback).onPaymentOptionResult(
                argThat {
                    paymentOption?.drawableResourceId == R.drawable.stripe_ic_paymentsheet_card_visa_ref &&
                        paymentOption.label == "\u2066···· 4242\u2069" &&
                        !didCancel
                }
            )
            val paymentOption = flowController.getPaymentOption()
            assertThat(paymentOption?.drawableResourceId).isEqualTo(R.drawable.stripe_ic_paymentsheet_card_visa_ref)
            assertThat(paymentOption?.label).isEqualTo("\u2066···· 4242\u2069")
            assertThat(paymentOption?.paymentMethodType).isEqualTo("card")
        }

    @Test
    fun `onPaymentOptionResult() with null invoke callback with null`() = runTest {
        val flowController = createFlowController(
            paymentSelection = PaymentSelection.GooglePay,
        )

        flowController.configureExpectingSuccess(
            configuration = PaymentSheetFixtures.CONFIG_CUSTOMER_WITH_GOOGLEPAY
        )

        flowController.onPaymentOptionResult(null)

        verify(paymentOptionResultCallback).onPaymentOptionResult(
            argThat {
                paymentOption == null && didCancel
            }
        )
    }

    @Test
    fun `onPaymentOptionResult() adds payment method which is added on next open`() = runTest {
        // Create a default flow controller with the paymentMethods initialized with cards.
        val initialPaymentMethods = PaymentMethodFixtures.createCards(5)
        val flowController = createFlowController(
            customer = PaymentSheetFixtures.EMPTY_CUSTOMER_STATE.copy(paymentMethods = initialPaymentMethods),
            paymentSelection = PaymentSelection.Saved(initialPaymentMethods.first())
        )
        flowController.configureExpectingSuccess(
            configuration = PaymentSheetFixtures.CONFIG_CUSTOMER_WITH_GOOGLEPAY
        )

        // Add a saved card payment method so that we can make sure it is added when we open
        // up the payment option launcher
        flowController.onPaymentOptionResult(
            PaymentOptionsActivityResult.Succeeded(
                SAVE_NEW_CARD_SELECTION,
                linkAccountInfo = LinkAccountUpdate.Value(null)
            )
        )
        flowController.presentPaymentOptions()

        verify(paymentOptionActivityLauncher).launch(
            argWhere {
                // Make sure that paymentMethods contains the new added payment methods and the initial payment methods.
                it.state.customer?.paymentMethods == initialPaymentMethods
            },
            anyOrNull(),
        )
    }

    @Test
    fun `onPaymentOptionResult() with cancelled invoke callback when initial value is null`() = runTest {
        val flowController = createFlowController()

        flowController.configureExpectingSuccess(
            configuration = PaymentSheetFixtures.CONFIG_CUSTOMER_WITH_GOOGLEPAY
        )

        flowController.onPaymentOptionResult(
            PaymentOptionsActivityResult.Canceled(
                mostRecentError = null,
                paymentSelection = null,
                linkAccountInfo = LinkAccountUpdate.Value(null)
            )
        )

        verify(paymentOptionResultCallback).onPaymentOptionResult(
            argThat {
                paymentOption == null && didCancel
            }
        )
    }

    @Test
    fun `onPaymentOptionResult() with cancelled invoke callback when initial value is a card`() = runTest {
        val flowController = createFlowController(
            paymentSelection = PaymentSelection.GooglePay,
        )

        flowController.configureExpectingSuccess(
            configuration = PaymentSheetFixtures.CONFIG_CUSTOMER_WITH_GOOGLEPAY
        )

        flowController.onPaymentOptionResult(
            PaymentOptionsActivityResult.Canceled(
                mostRecentError = null,
                paymentSelection = PaymentSelection.GooglePay,
                linkAccountInfo = LinkAccountUpdate.Value(null)
            )
        )

        verify(paymentOptionResultCallback).onPaymentOptionResult(
            argThat {
                paymentOption?.drawableResourceId == R.drawable.stripe_google_pay_mark &&
                    paymentOption.label == "Google Pay" &&
                    didCancel
            }
        )
        val paymentOption = flowController.getPaymentOption()
        assertThat(paymentOption?.drawableResourceId).isEqualTo(R.drawable.stripe_google_pay_mark)
        assertThat(paymentOption?.label).isEqualTo("Google Pay")
        assertThat(paymentOption?.paymentMethodType).isEqualTo("google_pay")
    }

    @Test
    fun `confirmPayment() without paymentSelection should not call confirmation handler`() = confirmationTest {
        val flowController = createFlowController()

        flowController.configureExpectingSuccess(
            configuration = PaymentSheetFixtures.CONFIG_CUSTOMER_WITH_GOOGLEPAY
        )

        flowController.confirm()
    }

    @Test
    fun `confirmPaymentSelection() with new card payment method should start confirmation`() = confirmationTest {
        val flowController = createFlowController(
            stripeIntent = PaymentIntentFixtures.PI_REQUIRES_PAYMENT_METHOD,
        )

        flowController.configureExpectingSuccess()

        val initialSelection = PaymentSelection.Saved(
            paymentMethod = PaymentMethodFixtures.CARD_PAYMENT_METHOD,
        )

        flowController.confirmPaymentSelection(
            paymentSelection = NEW_CARD_PAYMENT_SELECTION,
            state = PaymentSheetState.Full(
                PaymentSheetFixtures.CONFIG_CUSTOMER.asCommonConfiguration(),
                customer = PaymentSheetFixtures.EMPTY_CUSTOMER_STATE.copy(
                    paymentMethods = PAYMENT_METHODS
                ),
                paymentSelection = initialSelection,
                validationError = null,
                paymentMethodMetadata = PaymentMethodMetadataFactory.create(),
            ),
        )

        verifyPaymentSelection(
            PaymentIntentFixtures.PI_REQUIRES_PAYMENT_METHOD,
            PaymentMethodCreateParamsFixtures.DEFAULT_CARD,
        )
    }

    @Test
    fun `confirmPaymentSelection() with generic payment method should start confirmation`() = confirmationTest {
        val flowController = createFlowController(
            stripeIntent = PaymentIntentFixtures.PI_REQUIRES_PAYMENT_METHOD,
        )

        flowController.configureExpectingSuccess()

        val initialSelection = PaymentSelection.Saved(
            paymentMethod = PaymentMethodFixtures.CARD_PAYMENT_METHOD,
        )

        flowController.confirmPaymentSelection(
            paymentSelection = GENERIC_PAYMENT_SELECTION,
            state = PaymentSheetState.Full(
                PaymentSheetFixtures.CONFIG_CUSTOMER.asCommonConfiguration(),
                customer = PaymentSheetFixtures.EMPTY_CUSTOMER_STATE.copy(
                    paymentMethods = PAYMENT_METHODS
                ),
                paymentSelection = initialSelection,
                validationError = null,
                paymentMethodMetadata = PaymentMethodMetadataFactory.create(),
            ),
        )

        verifyPaymentSelection(
            PaymentIntentFixtures.PI_REQUIRES_PAYMENT_METHOD,
            GENERIC_PAYMENT_SELECTION.paymentMethodCreateParams
        )
    }

    @Test
    fun `confirmPaymentSelection() with us_bank_account payment method should start confirmation`() =
        confirmationTest {
            val flowController = createFlowController(
                stripeIntent = PaymentIntentFixtures.PI_REQUIRES_PAYMENT_METHOD,
            )

            flowController.configureExpectingSuccess()

            val paymentSelection = GENERIC_PAYMENT_SELECTION.copy(
                paymentMethodCreateParams = PaymentMethodCreateParamsFixtures.US_BANK_ACCOUNT,
                paymentMethodOptionsParams = PaymentMethodOptionsParams.USBankAccount(),
            )

            val initialSelection = PaymentSelection.Saved(
                paymentMethod = PaymentMethodFixtures.CARD_PAYMENT_METHOD,
            )

            flowController.confirmPaymentSelection(
                paymentSelection = paymentSelection,
                state = PaymentSheetState.Full(
                    PaymentSheetFixtures.CONFIG_CUSTOMER.asCommonConfiguration(),
                    customer = PaymentSheetFixtures.EMPTY_CUSTOMER_STATE.copy(
                        paymentMethods = PAYMENT_METHODS
                    ),
                    paymentSelection = initialSelection,
                    validationError = null,
                    paymentMethodMetadata = PaymentMethodMetadataFactory.create(),
                ),
            )

            verifyPaymentSelection(
                PaymentIntentFixtures.PI_REQUIRES_PAYMENT_METHOD,
                paymentSelection.paymentMethodCreateParams,
                PaymentMethodOptionsParams.USBankAccount()
            )
        }

    @Test
    fun `confirmPaymentSelection() with null payment selection, should return failure`() = runTest {
        val errorReporter = FakeErrorReporter()

        val flowController = createFlowController(
            paymentSelection = null,
            errorReporter = errorReporter,
        )

        flowController.configureExpectingSuccess()

        flowController.confirmPaymentSelection(
            paymentSelection = null,
            state = PAYMENT_SHEET_STATE_FULL,
        )

        assertThat(errorReporter.getLoggedErrors()).isEmpty()

        verify(paymentResultCallback).onPaymentSheetResult(isA<PaymentSheetResult.Failed>())
    }

    @Test
    fun `confirm() with invalid payment selection, should report event and return failure`() = runTest {
        val errorReporter = FakeErrorReporter()

        val flowController = createFlowController(
            paymentSelection = null,
            errorReporter = errorReporter,
        )

        flowController.configureExpectingSuccess()

        flowController.confirmPaymentSelection(
            paymentSelection = PaymentSelection.Link(brand = LinkBrand.Link),
            state = PAYMENT_SHEET_STATE_FULL,
        )

        assertThat(errorReporter.getLoggedErrors()).contains(
            "unexpected_error.flow_controller.invalid_payment_selection"
        )

        verify(paymentResultCallback).onPaymentSheetResult(isA<PaymentSheetResult.Failed>())
    }

    @Test
    fun `confirmPaymentSelection() with link payment method should launch LinkPaymentLauncher`() = confirmationTest {
        val flowController = createFlowController(
            paymentSelection = PaymentSelection.Link(brand = LinkBrand.Link),
            linkState = LinkState(
                configuration = TestFactory.LINK_CONFIGURATION,
                loginState = LinkState.LoginState.LoggedOut,
                signupMode = null,
            ),
            stripeIntent = PaymentIntentFixtures.PI_REQUIRES_PAYMENT_METHOD.copy(
                paymentMethodTypes = PaymentIntentFixtures.PI_REQUIRES_PAYMENT_METHOD.paymentMethodTypes.plus("link")
            )
        )

        flowController.configureExpectingSuccess(
            configuration = PaymentSheetFixtures.CONFIG_CUSTOMER_WITH_GOOGLEPAY
        )

        flowController.confirm()

        val arguments = startTurbine.awaitItem()

        assertThat(arguments.confirmationOption).isEqualTo(
            LinkConfirmationOption(
                linkExpressMode = LinkExpressMode.DISABLED,
                configuration = TestFactory.LINK_CONFIGURATION,
            )
        )
    }

    @Test
    fun `confirmPaymentSelection() with LinkInline and user not signed in should start confirmation`() =
        confirmationTest {
            val intent = PaymentIntentFixtures.PI_REQUIRES_PAYMENT_METHOD.copy(
                paymentMethodTypes = PaymentIntentFixtures
                    .PI_REQUIRES_PAYMENT_METHOD
                    .paymentMethodTypes
                    .plus("link")
            )

            val flowController = createFlowController(
                paymentSelection = PaymentSelection.Link(brand = LinkBrand.Link),
                linkState = LinkState(
                    configuration = TestFactory.LINK_CONFIGURATION,
                    loginState = LinkState.LoginState.LoggedOut,
                    signupMode = LinkSignupMode.AlongsideSaveForFutureUse,
                ),
                stripeIntent = intent,
            )

            flowController.configureExpectingSuccess(
                configuration = PaymentSheetFixtures.CONFIG_CUSTOMER_WITH_GOOGLEPAY
            )

            val paymentSelection = PaymentMethodFixtures.CARD_PAYMENT_SELECTION_WITH_LINK

            flowController.onPaymentOptionResult(
                PaymentOptionsActivityResult.Succeeded(
                    paymentSelection,
                    linkAccountInfo = LinkAccountUpdate.Value(null)
                )
            )

            flowController.confirm()

            val arguments = startTurbine.awaitItem()

            assertThat(arguments.confirmationOption).isEqualTo(
                LinkInlineSignupConfirmationOption.New(
                    createParams = paymentSelection.paymentMethodCreateParams,
                    optionsParams = paymentSelection.paymentMethodOptionsParams,
                    extraParams = paymentSelection.paymentMethodExtraParams,
                    saveOption = LinkInlineSignupConfirmationOption.PaymentMethodSaveOption.NoRequest,
                    linkConfiguration = TestFactory.LINK_CONFIGURATION,
                    userInput = requireNotNull(paymentSelection.linkInput),
                )
            )

            assertThat(arguments.intent).isEqualTo(intent)
        }

    @Test
    fun `confirmPaymentSelection() with Link and shipping should have shipping details in config`() =
        confirmationTest {
            val intent = PaymentIntentFixtures.PI_REQUIRES_PAYMENT_METHOD.copy(
                paymentMethodTypes = PaymentIntentFixtures
                    .PI_REQUIRES_PAYMENT_METHOD
                    .paymentMethodTypes
                    .plus("link")
            )

            val linkConfiguration = TestFactory.LINK_CONFIGURATION.copy(
                shippingDetails = AddressDetails(
                    name = "Test",
                    address = PaymentSheet.Address(),
                )
            )

            val flowController = createFlowController(
                paymentSelection = PaymentSelection.Link(brand = LinkBrand.Link),
                linkState = LinkState(
                    configuration = linkConfiguration,
                    loginState = LinkState.LoginState.LoggedOut,
                    signupMode = null,
                ),
                stripeIntent = intent,
            )

            flowController.configureExpectingSuccess(
                configuration = PaymentSheetFixtures.CONFIG_CUSTOMER_WITH_GOOGLEPAY
            )

            val paymentSelection = PaymentMethodFixtures.CARD_PAYMENT_SELECTION_WITH_LINK

            flowController.onPaymentOptionResult(
                PaymentOptionsActivityResult.Succeeded(
                    paymentSelection,
                    linkAccountInfo = LinkAccountUpdate.Value(null)
                )
            )

            flowController.confirm()

            val arguments = startTurbine.awaitItem()

            assertThat(arguments.confirmationOption).isEqualTo(
                LinkInlineSignupConfirmationOption.New(
                    createParams = paymentSelection.paymentMethodCreateParams,
                    optionsParams = paymentSelection.paymentMethodOptionsParams,
                    extraParams = paymentSelection.paymentMethodExtraParams,
                    userInput = requireNotNull(paymentSelection.linkInput),
                    linkConfiguration = linkConfiguration,
                    saveOption = LinkInlineSignupConfirmationOption.PaymentMethodSaveOption.NoRequest,
                )
            )
            assertThat(arguments.intent).isEqualTo(intent)
        }

    @Test
    fun `confirmPaymentSelection() with Link and no shipping should not have shipping details in confirm params`() =
        confirmationTest {
            val intent = PaymentIntentFixtures.PI_REQUIRES_PAYMENT_METHOD.copy(
                paymentMethodTypes = PaymentIntentFixtures
                    .PI_REQUIRES_PAYMENT_METHOD
                    .paymentMethodTypes
                    .plus("link")
            )

            val linkConfig = TestFactory.LINK_CONFIGURATION.copy(
                shippingDetails = null,
            )

            val flowController = createFlowController(
                paymentSelection = PaymentSelection.Link(brand = LinkBrand.Link),
                linkState = LinkState(
                    configuration = linkConfig,
                    loginState = LinkState.LoginState.LoggedOut,
                    signupMode = null,
                ),
                stripeIntent = intent,
            )

            flowController.configureExpectingSuccess(
                configuration = PaymentSheetFixtures.CONFIG_CUSTOMER_WITH_GOOGLEPAY
            )

            val paymentSelection = PaymentMethodFixtures.CARD_PAYMENT_SELECTION_WITH_LINK

            flowController.onPaymentOptionResult(
                PaymentOptionsActivityResult.Succeeded(
                    paymentSelection = paymentSelection,
                    linkAccountInfo = LinkAccountUpdate.Value(null)
                )
            )

            flowController.confirm()

            val arguments = startTurbine.awaitItem()

            assertThat(arguments.confirmationOption).isEqualTo(
                LinkInlineSignupConfirmationOption.New(
                    createParams = paymentSelection.paymentMethodCreateParams,
                    optionsParams = paymentSelection.paymentMethodOptionsParams,
                    extraParams = paymentSelection.paymentMethodExtraParams,
                    saveOption = LinkInlineSignupConfirmationOption.PaymentMethodSaveOption.NoRequest,
                    linkConfiguration = linkConfig,
                    userInput = requireNotNull(paymentSelection.linkInput),
                )
            )
            assertThat(arguments.intent).isEqualTo(intent)
        }

    @Test
    fun `confirm() passes default saved SEPA payment method to confirmation handler`() = confirmationTest {
        val paymentSelection = PaymentSelection.Saved(PaymentMethodFixtures.SEPA_DEBIT_PAYMENT_METHOD)
        val flowController = createFlowController(
            paymentSelection = paymentSelection,
            stripeIntent = PaymentIntentFixtures.PI_REQUIRES_PAYMENT_METHOD.copy(
                paymentMethodTypes = PaymentIntentFixtures.PI_REQUIRES_PAYMENT_METHOD
                    .paymentMethodTypes.plus("sepa_debit")
            )
        )

        flowController.configureExpectingSuccess(
            configuration = PaymentSheetFixtures.CONFIG_CUSTOMER.newBuilder()
                .allowsDelayedPaymentMethods(true)
                .build()
        )

        flowController.confirm()

        val arguments = startTurbine.awaitItem()

        assertThat(arguments.confirmationOption).isEqualTo(
            PaymentMethodConfirmationOption.Saved(
                shippingInformation = null,
                paymentMethod = PaymentMethodFixtures.SEPA_DEBIT_PAYMENT_METHOD,
                optionsParams = null,
            )
        )
    }

    @Test
    fun `confirm() selecting sepa saved payment method`() = confirmationTest {
        val paymentSelection = PaymentSelection.Saved(PaymentMethodFixtures.SEPA_DEBIT_PAYMENT_METHOD)
        val flowController = createFlowController(
            stripeIntent = PaymentIntentFixtures.PI_REQUIRES_PAYMENT_METHOD.copy(
                paymentMethodTypes = PaymentIntentFixtures.PI_REQUIRES_PAYMENT_METHOD
                    .paymentMethodTypes.plus("sepa_debit")
            )
        )

        flowController.configureExpectingSuccess(
            configuration = PaymentSheetFixtures.CONFIG_CUSTOMER.newBuilder()
                .allowsDelayedPaymentMethods(true)
                .build()
        )

        flowController.onPaymentOptionResult(
            PaymentOptionsActivityResult.Succeeded(
                paymentSelection,
                linkAccountInfo = LinkAccountUpdate.Value(null)
            )
        )

        assertThat(paymentSelection.hasAcknowledgedSepaMandate).isTrue()

        flowController.confirm()

        val arguments = startTurbine.awaitItem()

        assertThat(arguments.confirmationOption).isEqualTo(
            PaymentMethodConfirmationOption.Saved(
                shippingInformation = null,
                paymentMethod = PaymentMethodFixtures.SEPA_DEBIT_PAYMENT_METHOD,
                optionsParams = null,
                hasAcknowledgedSepaMandate = true,
            )
        )
    }

    private suspend fun FakeFlowControllerConfirmationHandler.Scenario.verifyPaymentSelection(
        intent: StripeIntent,
        paymentMethodCreateParams: PaymentMethodCreateParams,
        expectedPaymentMethodOptions: PaymentMethodOptionsParams? = null
    ) {
        val arguments = startTurbine.awaitItem()

        assertThat(arguments.confirmationOption).isEqualTo(
            PaymentMethodConfirmationOption.New(
                createParams = paymentMethodCreateParams,
                optionsParams = expectedPaymentMethodOptions,
                extraParams = null,
                shouldSave = false,
            )
        )
        assertThat(arguments.intent).isEqualTo(intent)
    }

    @Test
    fun `confirmPayment() with GooglePay should start confirmation`() = confirmationTest {
        val flowController = createFlowController()

        val config = PaymentSheetFixtures.CONFIG_CUSTOMER_WITH_GOOGLEPAY
        val googlePayConfig = config.googlePay!!

        flowController.configureExpectingSuccess(
            configuration = PaymentSheetFixtures.CONFIG_CUSTOMER_WITH_GOOGLEPAY
        )
        flowController.onPaymentOptionResult(
            PaymentOptionsActivityResult.Succeeded(
                PaymentSelection.GooglePay,
                linkAccountInfo = LinkAccountUpdate.Value(null)
            )
        )
        flowController.confirm()

        val arguments = startTurbine.awaitItem()

        assertThat(arguments.confirmationOption).isEqualTo(
            GooglePayConfirmationOption(
                config = GooglePayConfirmationOption.Config(
                    environment = googlePayConfig.environment,
                    customLabel = googlePayConfig.label,
                    customAmount = googlePayConfig.amount,
                    merchantCountryCode = googlePayConfig.countryCode,
                    merchantCurrencyCode = googlePayConfig.currencyCode,
                    merchantName = config.merchantDisplayName,
                    billingDetailsCollectionConfiguration = config.billingDetailsCollectionConfiguration,
                    cardBrandFilter = PaymentSheetCardBrandFilter(config.cardBrandAcceptance),
                    cardFundingFilter = DefaultCardFundingFilter
                ),
            )
        )
    }

    @Test
    fun `When confirm canceled should invoke callback with canceled result`() = confirmationTest {
        verifyNoInteractions(eventReporter)

        val viewModel = createViewModel()
        val flowController = createFlowController(viewModel = viewModel)

        flowController.configureExpectingSuccess(
            configuration = PaymentSheetFixtures.CONFIG_CUSTOMER_WITH_GOOGLEPAY
        )

        viewModel.paymentSelection = PaymentSelection.GooglePay

        flowController.confirm()

        val arguments = startTurbine.awaitItem()

        assertThat(arguments.confirmationOption).isInstanceOf<GooglePayConfirmationOption>()

        confirmationState.value = ConfirmationHandler.State.Complete(
            ConfirmationHandler.Result.Canceled(
                action = ConfirmationHandler.Result.Canceled.Action.InformCancellation,
            )
        )

        verify(paymentResultCallback).onPaymentSheetResult(any<PaymentSheetResult.Canceled>())
    }

    @Test
    fun `On payment error, should report stripe failure`() = confirmationTest {
        val eventReporter = FakeEventReporter()
        val flowController = createFlowController(
            eventReporter = eventReporter,
        ).apply {
            configureExpectingSuccess()
        }

        flowController.onPaymentOptionResult(
            PaymentOptionsActivityResult.Succeeded(
                paymentSelection = GENERIC_PAYMENT_SELECTION,
                linkAccountInfo = LinkAccountUpdate.Value(null)
            )
        )
        flowController.confirm()

        val arguments = startTurbine.awaitItem()

        assertThat(arguments.confirmationOption).isEqualTo(
            PaymentMethodConfirmationOption.New(
                createParams = GENERIC_PAYMENT_SELECTION.paymentMethodCreateParams,
                optionsParams = GENERIC_PAYMENT_SELECTION.paymentMethodOptionsParams,
                extraParams = GENERIC_PAYMENT_SELECTION.paymentMethodExtraParams,
                shouldSave = GENERIC_PAYMENT_SELECTION.customerRequestedSave ==
                    PaymentSelection.CustomerRequestedSave.RequestReuse,
            )
        )

        confirmationState.value = ConfirmationHandler.State.Complete(
            ConfirmationHandler.Result.Failed(
                cause = IllegalStateException("Failed!"),
                message = "Failed!".resolvableString,
                type = ConfirmationHandler.Result.Failed.ErrorType.Transaction(),
            )
        )

        val failureCall = eventReporter.paymentFailureCalls.awaitItem()

        assertThat(failureCall.error.cause).isInstanceOf(IllegalStateException::class.java)
        assertThat(failureCall.error.cause.message).isEqualTo("Failed!")
    }

    @Test
    fun `confirmPayment() with Link should launch Link`() = confirmationTest {
        val flowController = createFlowController(
            linkState = LinkState(
                configuration = TestFactory.LINK_CONFIGURATION,
                loginState = LinkState.LoginState.LoggedOut,
                signupMode = null,
            )
        )

        flowController.configureExpectingSuccess(
            configuration = PaymentSheetFixtures.CONFIG_CUSTOMER_WITH_GOOGLEPAY
        )
        flowController.onPaymentOptionResult(
            PaymentOptionsActivityResult
                .Succeeded(
                    PaymentSelection.Link(brand = LinkBrand.Link),
                    linkAccountInfo = LinkAccountUpdate.Value(null),
                )
        )
        flowController.confirm()

        val arguments = startTurbine.awaitItem()

        assertThat(arguments.confirmationOption).isEqualTo(
            LinkConfirmationOption(
                linkExpressMode = LinkExpressMode.DISABLED,
                configuration = TestFactory.LINK_CONFIGURATION,
            )
        )
    }

    @Test
    fun `onPaymentResult when succeeded should invoke callback with Completed`() = runTest {
        val flowController = createFlowController()

        flowController.configureExpectingSuccess()

        flowController.onPaymentResult(PaymentResult.Completed)

        verify(paymentResultCallback).onPaymentSheetResult(
            argWhere { paymentResult ->
                paymentResult is PaymentSheetResult.Completed
            }
        )
    }

    @Test
    fun `onPaymentResult when canceled should invoke callback with Cancelled`() = runTest {
        val flowController = createFlowController()

        flowController.configureExpectingSuccess()

        flowController.onPaymentResult(PaymentResult.Canceled)

        verify(paymentResultCallback).onPaymentSheetResult(
            argWhere { paymentResult ->
                paymentResult is PaymentSheetResult.Canceled
            }
        )
    }

    @Test
    fun `onPaymentResult when error should invoke callback with Failed and relay error message`() =
        runTest {
            val flowController = createFlowController()
            val errorMessage = "Original error message"

            flowController.onPaymentResult(PaymentResult.Failed(Throwable(errorMessage)))

            verify(paymentResultCallback).onPaymentSheetResult(
                argWhere { paymentResult ->
                    paymentResult is PaymentSheetResult.Failed &&
                        errorMessage == paymentResult.error.localizedMessage
                }
            )
        }

    @Test
    fun `onPaymentResult with Link payment successful should logout when merchant is not verified`() =
        runTest {
            val linkHandler = mock<LinkHandler>()
            val viewModel = createViewModel()

            // Configure with Link payment selection and non-verified merchant (useAttestationEndpointsForLink = false)
            val linkConfiguration = TestFactory.LINK_CONFIGURATION.copy(
                useAttestationEndpointsForLink = false
            )
            val linkState = LinkState(
                configuration = linkConfiguration,
                loginState = LinkState.LoginState.LoggedIn,
                signupMode = null,
            )
            val flowController = createFlowController(
                linkHandler = linkHandler,
                viewModel = viewModel,
                linkState = linkState,
                paymentSelection = PaymentSelection.Link(brand = LinkBrand.Link)
            )

            flowController.configureExpectingSuccess()

            // Call onPaymentResult with completed payment
            flowController.onPaymentResult(PaymentResult.Completed)

            // Verify that Link logout was called since merchant is not verified
            verify(linkHandler).logOut()
        }

    @Test
    fun `onPaymentResult with Link payment successful should not logout when merchant is verified`() =
        runTest {
            val linkHandler = mock<LinkHandler>()
            val viewModel = createViewModel()

            // Configure with Link payment selection and verified merchant (useAttestationEndpointsForLink = true)
            val linkConfiguration = TestFactory.LINK_CONFIGURATION.copy(
                useAttestationEndpointsForLink = true
            )
            val linkState = LinkState(
                configuration = linkConfiguration,
                loginState = LinkState.LoginState.LoggedIn,
                signupMode = null,
            )
            val flowController = createFlowController(
                linkHandler = linkHandler,
                viewModel = viewModel,
                linkState = linkState,
                paymentSelection = PaymentSelection.Link(brand = LinkBrand.Link)
            )

            flowController.configureExpectingSuccess()

            // Call onPaymentResult with completed payment
            flowController.onPaymentResult(PaymentResult.Completed)

            // Verify that Link logout was NOT called since merchant is verified
            verify(linkHandler, never()).logOut()
        }

    @Test
    fun `Remembers previous new payment selection when presenting payment options again`() = runTest {
        val flowController = createFlowController()

        flowController.configureExpectingSuccess()

        val previousPaymentSelection = NEW_CARD_PAYMENT_SELECTION

        flowController.onPaymentOptionResult(
            result = PaymentOptionsActivityResult.Succeeded(
                previousPaymentSelection,
                linkAccountInfo = LinkAccountUpdate.Value(null)
            ),
        )

        flowController.presentPaymentOptions()

        verify(paymentOptionActivityLauncher).launch(
            argWhere { it.state.paymentSelection == previousPaymentSelection },
            anyOrNull(),
        )
    }

    @Test
    fun `On wallet buttons not rendered and options launched, wallets rendered argument should be false`() = runTest {
        val viewModel = createViewModel()

        viewModel.walletButtonsRendered = false

        val flowController = createFlowController(viewModel = viewModel)

        flowController.configureExpectingSuccess()

        flowController.presentPaymentOptions()

        verify(paymentOptionActivityLauncher).launch(
            argWhere { !it.walletButtonsRendered },
            anyOrNull(),
        )
    }

    @Test
    fun `On wallet buttons rendered and options launched, wallets rendered argument should be true`() = runTest {
        val viewModel = createViewModel()

        viewModel.walletButtonsRendered = true

        val flowController = createFlowController(viewModel = viewModel)

        flowController.configureExpectingSuccess()

        flowController.presentPaymentOptions()

        verify(paymentOptionActivityLauncher).launch(
            argWhere { it.walletButtonsRendered },
            anyOrNull(),
        )
    }

    @Test
    fun `Calls confirmation handler with deferred intents`() = confirmationTest {
        val intentConfiguration = PaymentSheet.IntentConfiguration(
            mode = PaymentSheet.IntentConfiguration.Mode.Payment(
                amount = 12345,
                currency = "usd",
                captureMethod = PaymentSheet.IntentConfiguration.CaptureMethod.Automatic,
            )
        )
        val flowController = createAndConfigureFlowControllerForDeferred(
            intentConfiguration = intentConfiguration,
            paymentIntent = PaymentIntentFixtures.PI_SUCCEEDED.copy(
                amount = 12345,
                currency = "usd"
            )
        )

        val paymentSelection = PaymentSelection.Saved(PaymentMethodFixtures.CARD_PAYMENT_METHOD)

        flowController.onPaymentOptionResult(
            PaymentOptionsActivityResult.Succeeded(
                paymentSelection,
                linkAccountInfo = LinkAccountUpdate.Value(null)
            )
        )

        flowController.confirm()

        val arguments = startTurbine.awaitItem()

        assertThat(arguments.confirmationOption).isEqualTo(
            PaymentMethodConfirmationOption.Saved(
                shippingInformation = null,
                paymentMethod = PaymentMethodFixtures.CARD_PAYMENT_METHOD,
                optionsParams = null,
                hasAcknowledgedSepaMandate = true,
            )
        )
        assertThat(arguments.paymentMethodMetadata.integrationMetadata)
            .isEqualTo(IntegrationMetadata.DeferredIntent.WithPaymentMethod(intentConfiguration.build()))
    }

    @Test
    fun `Completes if confirmation handler succeeds with deferred intents`() = confirmationTest {
        val flowController = createAndConfigureFlowControllerForDeferred(
            paymentIntent = PaymentIntentFixtures.PI_SUCCEEDED,
        )

        val paymentSelection = PaymentSelection.Saved(PaymentMethodFixtures.CARD_PAYMENT_METHOD)

        flowController.onPaymentOptionResult(
            PaymentOptionsActivityResult.Succeeded(
                paymentSelection,
                linkAccountInfo = LinkAccountUpdate.Value(null)
            )
        )

        flowController.confirm()

        val arguments = startTurbine.awaitItem()

        assertThat(arguments.confirmationOption).isInstanceOf<PaymentMethodConfirmationOption.Saved>()

        confirmationState.value = ConfirmationHandler.State.Complete(
            ConfirmationHandler.Result.Succeeded(
                intent = PaymentIntentFixtures.PI_SUCCEEDED,
            )
        )

        verify(paymentResultCallback).onPaymentSheetResult(PaymentSheetResult.Completed())
    }

    @Test
    fun `Returns failure if confirmation handler returns a failure with deferred intents`() = confirmationTest {
        val flowController = createAndConfigureFlowControllerForDeferred()

        val paymentSelection = PaymentSelection.Saved(PaymentMethodFixtures.CARD_PAYMENT_METHOD)

        flowController.onPaymentOptionResult(
            PaymentOptionsActivityResult.Succeeded(
                paymentSelection,
                linkAccountInfo = LinkAccountUpdate.Value(null)
            )
        )

        flowController.confirm()

        val arguments = startTurbine.awaitItem()

        assertThat(arguments.confirmationOption).isInstanceOf<PaymentMethodConfirmationOption.Saved>()

        confirmationState.value = ConfirmationHandler.State.Complete(
            ConfirmationHandler.Result.Failed(
                cause = Exception("something went wrong"),
                message = "something went wrong".resolvableString,
                type = ConfirmationHandler.Result.Failed.ErrorType.Transaction(),
            )
        )

        verify(paymentResultCallback).onPaymentSheetResult(
            argWhere {
                (it as PaymentSheetResult.Failed).error.message == "something went wrong"
            }
        )
    }

    @Test
    fun `Returns failure if attempting to confirm while configure calls is in-flight`() = runTest {
        val mockLoader = RelayingPaymentElementLoader()
        val flowController = createFlowController(paymentElementLoader = mockLoader)

        mockLoader.enqueueSuccess()

        flowController.configureExpectingSuccess()

        // Simulate that the user has selected a payment method
        flowController.onPaymentOptionResult(
            PaymentOptionsActivityResult
                .Succeeded(PaymentSelection.GooglePay, linkAccountInfo = LinkAccountUpdate.Value(null))
        )

        // Not enqueueing any loader response, so that the call is considered in-flight

        flowController.configureWithPaymentIntent(
            paymentIntentClientSecret = PaymentSheetFixtures.CLIENT_SECRET,
            configuration = PaymentSheet.Configuration(
                merchantDisplayName = "Monsters, Inc.",
            ),
        ) { _, _ ->
            throw AssertionError("ConfirmCallback shouldn't have been called")
        }

        flowController.confirm()

        val expectedError = "FlowController.confirm() can only be called if the most " +
            "recent call to configureWithPaymentIntent(), configureWithSetupIntent() or " +
            "configureWithIntentConfiguration() has completed successfully."

        val argumentCaptor = argumentCaptor<PaymentSheetResult>()
        verify(paymentResultCallback).onPaymentSheetResult(argumentCaptor.capture())

        val result = argumentCaptor.firstValue as? PaymentSheetResult.Failed
        assertThat(result?.error?.message).isEqualTo(expectedError)
    }

    @Test
    fun `Returns failure if attempting to confirm before configuring`() = runTest {
        val mockLoader = RelayingPaymentElementLoader()
        val flowController = createFlowController(paymentElementLoader = mockLoader)

        flowController.confirm()

        val expectedError = "FlowController must be successfully initialized " +
            "using configureWithPaymentIntent(), configureWithSetupIntent() or " +
            "configureWithIntentConfiguration() before calling confirm()."

        val argumentCaptor = argumentCaptor<PaymentSheetResult>()
        verify(paymentResultCallback).onPaymentSheetResult(argumentCaptor.capture())

        val result = argumentCaptor.firstValue as? PaymentSheetResult.Failed
        assertThat(result?.error?.message).isEqualTo(expectedError)
    }

    @Test
    fun `Returns failure if attempting to confirm if last configure call has failed`() = runTest {
        val mockLoader = RelayingPaymentElementLoader()
        val flowController = createFlowController(paymentElementLoader = mockLoader)

        mockLoader.enqueueSuccess()

        flowController.configureExpectingSuccess()

        // Simulate that the user has selected a payment method
        flowController.onPaymentOptionResult(
            PaymentOptionsActivityResult
                .Succeeded(PaymentSelection.GooglePay, linkAccountInfo = LinkAccountUpdate.Value(null))
        )

        mockLoader.enqueueFailure()

        flowController.configureExpectingError(
            clientSecret = PaymentSheetFixtures.CLIENT_SECRET,
            configuration = PaymentSheet.Configuration(
                merchantDisplayName = "Monsters, Inc.",
            ),
        )

        flowController.confirm()

        val expectedError = "FlowController.confirm() can only be called if the most " +
            "recent call to configureWithPaymentIntent(), configureWithSetupIntent() or " +
            "configureWithIntentConfiguration() has completed successfully."

        val argumentCaptor = argumentCaptor<PaymentSheetResult>()
        verify(paymentResultCallback).onPaymentSheetResult(argumentCaptor.capture())

        val result = argumentCaptor.firstValue as? PaymentSheetResult.Failed
        assertThat(result?.error?.message).isEqualTo(expectedError)
    }

    @Test
    fun `Does not present payment options if last configure call has failed`() = runTest {
        val mockLoader = RelayingPaymentElementLoader()
        val flowController = createFlowController(paymentElementLoader = mockLoader)

        mockLoader.enqueueSuccess()

        flowController.configureExpectingSuccess()

        mockLoader.enqueueFailure()

        flowController.configureExpectingError(
            clientSecret = PaymentSheetFixtures.CLIENT_SECRET,
            configuration = PaymentSheet.Configuration(
                merchantDisplayName = "Example, Inc.",
            ),
        )

        flowController.presentPaymentOptions()

        verify(paymentOptionActivityLauncher, never()).launch(any())
    }

    @Test
    fun `Does not present payment options if last configure call is in-flight`() = runTest {
        val mockLoader = RelayingPaymentElementLoader()
        val flowController = createFlowController(paymentElementLoader = mockLoader)

        mockLoader.enqueueSuccess()

        flowController.configureExpectingSuccess()

        // Not enqueueing any loader response, so that the call is considered in-flight

        flowController.configureWithPaymentIntent(
            paymentIntentClientSecret = PaymentSheetFixtures.CLIENT_SECRET,
            configuration = PaymentSheet.Configuration(
                merchantDisplayName = "Example, Inc.",
            ),
        ) { _, _ ->
            throw AssertionError("ConfirmCallback shouldn't have been called")
        }

        flowController.presentPaymentOptions()

        verify(paymentOptionActivityLauncher, never()).launch(any())
    }

    @Test
    fun `Sends no deferred_intent_confirmation_type for non-deferred intent confirmation`() = confirmationTest {
        val flowController = createFlowController().apply {
            configureExpectingSuccess()
        }

        val paymentMethod = PaymentMethodFixtures.CARD_PAYMENT_METHOD
        val savedSelection = PaymentSelection.Saved(paymentMethod)

        flowController.onPaymentOptionResult(
            PaymentOptionsActivityResult.Succeeded(savedSelection, linkAccountInfo = LinkAccountUpdate.Value(null))
        )
        flowController.confirm()

        val arguments = startTurbine.awaitItem()

        assertThat(arguments.confirmationOption).isInstanceOf<PaymentMethodConfirmationOption.Saved>()

        confirmationState.value = ConfirmationHandler.State.Complete(
            ConfirmationHandler.Result.Succeeded(
                intent = PaymentIntentFixtures.PI_SUCCEEDED,
            )
        )

        verify(eventReporter).onPaymentSuccess(
            paymentSelection = eq(savedSelection),
            deferredIntentConfirmationType = isNull(),
            intentId = any(),
        )
    }

    @Test
    fun `Sends correct deferred_intent_confirmation_type for client-side confirmation of deferred intent`() =
        confirmationTest {
            val flowController = createAndConfigureFlowControllerForDeferred()

            val paymentMethod = PaymentMethodFixtures.CARD_PAYMENT_METHOD
            val savedSelection = PaymentSelection.Saved(paymentMethod)

            flowController.onPaymentOptionResult(
                PaymentOptionsActivityResult.Succeeded(savedSelection, linkAccountInfo = LinkAccountUpdate.Value(null))
            )
            flowController.confirm()

            val arguments = startTurbine.awaitItem()

            assertThat(arguments.confirmationOption).isInstanceOf<PaymentMethodConfirmationOption.Saved>()

            confirmationState.value = ConfirmationHandler.State.Complete(
                ConfirmationHandler.Result.Succeeded(
                    intent = PaymentIntentFixtures.PI_SUCCEEDED,
                    metadata = MutableConfirmationMetadata().apply {
                        set(DeferredIntentConfirmationTypeKey, DeferredIntentConfirmationType.Client)
                    },
                )
            )

            verify(eventReporter).onPaymentSuccess(
                paymentSelection = eq(savedSelection),
                deferredIntentConfirmationType = eq(DeferredIntentConfirmationType.Client),
                intentId = any(),
            )
        }

    @Test
    fun `Sends correct deferred_intent_confirmation_type for server-side confirmation of deferred intent`() =
        confirmationTest {
            val flowController = createAndConfigureFlowControllerForDeferred()

            val paymentMethod = PaymentMethodFixtures.CARD_PAYMENT_METHOD
            val savedSelection = PaymentSelection.Saved(paymentMethod)

            flowController.onPaymentOptionResult(
                PaymentOptionsActivityResult.Succeeded(savedSelection, linkAccountInfo = LinkAccountUpdate.Value(null))
            )
            flowController.confirm()

            val arguments = startTurbine.awaitItem()

            assertThat(arguments.confirmationOption).isInstanceOf<PaymentMethodConfirmationOption.Saved>()

            confirmationState.value = ConfirmationHandler.State.Complete(
                ConfirmationHandler.Result.Succeeded(
                    intent = PaymentIntentFixtures.PI_SUCCEEDED,
                    metadata = MutableConfirmationMetadata().apply {
                        set(DeferredIntentConfirmationTypeKey, DeferredIntentConfirmationType.Server)
                    },
                )
            )

            verify(eventReporter).onPaymentSuccess(
                paymentSelection = eq(savedSelection),
                deferredIntentConfirmationType = eq(DeferredIntentConfirmationType.Server),
                intentId = any(),
            )
        }

    @Test
    fun `Confirms Google Pay with custom label and amount if provided`() = confirmationTest {
        val expectedLabel = "My custom label"
        val expectedAmount = 1099L

        val flowController = createFlowController()

        val config = PaymentSheet.Configuration(
            merchantDisplayName = "My merchant",
            googlePay = PaymentSheet.GooglePayConfiguration(
                environment = PaymentSheet.GooglePayConfiguration.Environment.Test,
                countryCode = "CA",
                currencyCode = "CAD",
                amount = expectedAmount,
                label = expectedLabel,
            )
        )

        flowController.configureExpectingSuccess(
            clientSecret = PaymentSheetFixtures.CLIENT_SECRET,
            configuration = config,
        )

        flowController.onPaymentOptionResult(
            PaymentOptionsActivityResult
                .Succeeded(
                    paymentSelection = PaymentSelection.GooglePay,
                    linkAccountInfo = LinkAccountUpdate.Value(null)
                )
        )

        flowController.confirm()

        val arguments = startTurbine.awaitItem()

        assertThat(arguments.confirmationOption).isEqualTo(
            GooglePayConfirmationOption(
                config = GooglePayConfirmationOption.Config(
                    environment = PaymentSheet.GooglePayConfiguration.Environment.Test,
                    merchantCountryCode = "CA",
                    merchantCurrencyCode = "CAD",
                    customAmount = expectedAmount,
                    customLabel = expectedLabel,
                    merchantName = "My merchant",
                    billingDetailsCollectionConfiguration = config.billingDetailsCollectionConfiguration,
                    cardBrandFilter = PaymentSheetCardBrandFilter(config.cardBrandAcceptance),
                    cardFundingFilter = DefaultCardFundingFilter,
                ),
            )
        )
    }

    @Test
    fun `Confirms Bacs with correct confirmation option`() = confirmationTest {
        val flowController = createFlowController()

        val appearance = PaymentSheet.Appearance.Builder()
            .colorsDark(PaymentSheet.Colors.defaultLight)
            .build()

        flowController.configureExpectingSuccess(
            clientSecret = PaymentSheetFixtures.SETUP_CLIENT_SECRET,
            configuration = PaymentSheet.Configuration.Builder(
                merchantDisplayName = "My merchant"
            )
                .appearance(appearance)
                .build()
        )

        val selection = createBacsPaymentSelection()

        flowController.onPaymentOptionResult(
            PaymentOptionsActivityResult.Succeeded(
                paymentSelection = selection,
                linkAccountInfo = LinkAccountUpdate.Value(null)
            )
        )

        flowController.confirm()

        val arguments = startTurbine.awaitItem()

        assertThat(arguments.confirmationOption).isEqualTo(
            BacsConfirmationOption(
                createParams = selection.paymentMethodCreateParams,
                optionsParams = selection.paymentMethodOptionsParams,
            )
        )
    }

    @Test
    fun `Clears out CreateIntentCallback when lifecycle owner is destroyed`() {
        PaymentElementCallbackReferences[FLOW_CONTROLLER_CALLBACK_TEST_IDENTIFIER] = PaymentElementCallbacks.Builder()
            .createIntentCallback { _, _ ->
                error("I’m alive")
            }
            .build()

        createFlowController()

        lifecycleOwner.handleLifecycleEvent(Lifecycle.Event.ON_PAUSE)
        assertThat(
            PaymentElementCallbackReferences[FLOW_CONTROLLER_CALLBACK_TEST_IDENTIFIER]
                ?.createIntentCallback
        ).isNotNull()

        lifecycleOwner.handleLifecycleEvent(Lifecycle.Event.ON_STOP)
        assertThat(
            PaymentElementCallbackReferences[FLOW_CONTROLLER_CALLBACK_TEST_IDENTIFIER]
                ?.createIntentCallback
        ).isNotNull()

        lifecycleOwner.handleLifecycleEvent(Lifecycle.Event.ON_DESTROY)
        assertThat(
            PaymentElementCallbackReferences[FLOW_CONTROLLER_CALLBACK_TEST_IDENTIFIER]
                ?.createIntentCallback
        ).isNull()
    }

    @Test
    fun `Clears out externalPaymentMethodConfirmHandler when lifecycle owner is destroyed`() {
        PaymentElementCallbackReferences[FLOW_CONTROLLER_CALLBACK_TEST_IDENTIFIER] = PaymentElementCallbacks.Builder()
            .externalPaymentMethodConfirmHandler { _, _ ->
                error("I’m alive")
            }
            .build()

        createFlowController()

        lifecycleOwner.handleLifecycleEvent(Lifecycle.Event.ON_PAUSE)
        assertThat(
            PaymentElementCallbackReferences[FLOW_CONTROLLER_CALLBACK_TEST_IDENTIFIER]
                ?.externalPaymentMethodConfirmHandler
        ).isNotNull()

        lifecycleOwner.handleLifecycleEvent(Lifecycle.Event.ON_STOP)
        assertThat(
            PaymentElementCallbackReferences[FLOW_CONTROLLER_CALLBACK_TEST_IDENTIFIER]
                ?.externalPaymentMethodConfirmHandler
        ).isNotNull()

        lifecycleOwner.handleLifecycleEvent(Lifecycle.Event.ON_DESTROY)
        assertThat(
            PaymentElementCallbackReferences[FLOW_CONTROLLER_CALLBACK_TEST_IDENTIFIER]
                ?.externalPaymentMethodConfirmHandler
        ).isNull()
    }

    @Test
    fun `Clears out confirmCustomPaymentMethodCallback when lifecycle owner is destroyed`() {
        PaymentElementCallbackReferences[FLOW_CONTROLLER_CALLBACK_TEST_IDENTIFIER] = PaymentElementCallbacks.Builder()
            .confirmCustomPaymentMethodCallback { _, _ ->
                error("I’m alive")
            }
            .build()

        createFlowController()

        lifecycleOwner.handleLifecycleEvent(Lifecycle.Event.ON_PAUSE)
        assertThat(
            PaymentElementCallbackReferences[FLOW_CONTROLLER_CALLBACK_TEST_IDENTIFIER]
                ?.confirmCustomPaymentMethodCallback
        ).isNotNull()

        lifecycleOwner.handleLifecycleEvent(Lifecycle.Event.ON_STOP)
        assertThat(
            PaymentElementCallbackReferences[FLOW_CONTROLLER_CALLBACK_TEST_IDENTIFIER]
                ?.confirmCustomPaymentMethodCallback
        ).isNotNull()

        lifecycleOwner.handleLifecycleEvent(Lifecycle.Event.ON_DESTROY)
        assertThat(
            PaymentElementCallbackReferences[FLOW_CONTROLLER_CALLBACK_TEST_IDENTIFIER]
                ?.confirmCustomPaymentMethodCallback
        ).isNull()
    }

    @Test
    fun `On confirm existing payment method & PI, should send expected params to handler`() = confirmationTest {
        val shippingDetails = AddressDetails(
            name = "John Doe",
            phoneNumber = "11234567890",
            address = PaymentSheet.Address(
                line1 = "123 Apple Street",
                line2 = "Unit 47",
                city = "South San Francisco",
                state = "CA",
                country = "US",
                postalCode = "99899",
            )
        )

        val flowController = createFlowController(shippingDetails = shippingDetails)

        flowController.configureWithPaymentIntent(
            paymentIntentClientSecret = "pi_123",
            configuration = PaymentSheet.Configuration(
                merchantDisplayName = "Merchant, Inc.",
                shippingDetails = shippingDetails,
            )
        ) { _, _ ->
            // Do nothing
        }

        flowController.onPaymentOptionResult(
            PaymentOptionsActivityResult.Succeeded(
                paymentSelection = PaymentSelection.Saved(
                    paymentMethod = PaymentMethodFixtures.CARD_PAYMENT_METHOD,
                    paymentMethodOptionsParams = PaymentMethodOptionsParams.Card(
                        cvc = "505"
                    )
                ),
                linkAccountInfo = LinkAccountUpdate.Value(null)
            )
        )

        flowController.confirm()

        val arguments = startTurbine.awaitItem()

        assertThat(arguments.confirmationOption).isEqualTo(
            PaymentMethodConfirmationOption.Saved(
                shippingInformation = null,
                paymentMethod = PaymentMethodFixtures.CARD_PAYMENT_METHOD,
                optionsParams = PaymentMethodOptionsParams.Card(
                    cvc = "505"
                ),
                originatedFromWallet = false,
                hasAcknowledgedSepaMandate = true,
            )
        )
        assertThat(arguments.paymentMethodMetadata.shippingDetails).isEqualTo(shippingDetails)
    }

    @Test
    fun `On confirm new payment method & SI, should send expected params to interceptor`() = confirmationTest {
        val flowController = createFlowController()

        flowController.configureWithSetupIntent(
            setupIntentClientSecret = "si_123",
            configuration = PaymentSheet.Configuration(
                merchantDisplayName = "Merchant, Inc.",
                shippingDetails = null
            )
        ) { _, _ ->
            // Do nothing
        }

        val card = PaymentMethodCreateParams.createCard(
            cardParams = CardParams(
                number = "4242424242424242",
                expMonth = 7,
                expYear = 2027
            )
        )

        flowController.onPaymentOptionResult(
            PaymentOptionsActivityResult.Succeeded(
                paymentSelection = PaymentSelection.New.Card(
                    paymentMethodCreateParams = card,
                    brand = CardBrand.Visa,
                    customerRequestedSave = PaymentSelection.CustomerRequestedSave.RequestReuse,
                ),
                linkAccountInfo = LinkAccountUpdate.Value(null)
            )
        )

        flowController.confirm()

        val arguments = startTurbine.awaitItem()

        assertThat(arguments.confirmationOption).isEqualTo(
            PaymentMethodConfirmationOption.New(
                createParams = card,
                optionsParams = null,
                extraParams = null,
                shouldSave = true,
            )
        )
        assertThat(arguments.paymentMethodMetadata.shippingDetails).isNull()
    }

    @Test
    fun `bootstrappable is bootstrapped after flowController is configured`() = runTest {
        val bootstrappable = FakeBootstrappable()
        val viewModel = createViewModel()
        val flowController = createFlowController(
            viewModel = viewModel,
            bootstrappable = bootstrappable,
        )
        flowController.configureExpectingSuccess()
        viewModel.stateFlow.test {
            val paymentMethodMetadata = awaitItem()?.paymentSheetState?.paymentMethodMetadata
            assertThat(bootstrappable.bootstrapCalls.awaitItem()).isEqualTo(paymentMethodMetadata)
        }
        bootstrappable.ensureAllEventsConsumed()
    }

    private fun runPaymentOptionScenario(
        state: DefaultFlowController.State?,
        block: suspend PaymentOptionScenario.() -> Unit,
    ) = runTest {
        val paymentOptionFactory = FakePaymentOptionFactory(
            result = PaymentOption(
                drawableResourceId = 0,
                label = "Payment option",
                paymentMethodType = "card",
                billingDetails = null,
                _shippingDetails = null,
                _labels = PaymentOption.Labels(label = "Payment option"),
                paymentOptionResource = ErrorPaymentOptionResource,
            ),
        )
        val viewModel = createViewModel()
        viewModel.state = state
        viewModel.paymentSelection = NEW_CARD_PAYMENT_SELECTION
        val flowController = createFlowController(
            paymentElementLoader = FakePaymentElementLoader(),
            viewModel = viewModel,
            paymentOptionFactory = paymentOptionFactory,
        )

        PaymentOptionScenario(flowController, paymentOptionFactory).block()

        paymentOptionFactory.ensureAllEventsConsumed()
    }

    private data class PaymentOptionScenario(
        val flowController: DefaultFlowController,
        val paymentOptionFactory: FakePaymentOptionFactory,
    )

    private suspend fun FakeFlowControllerConfirmationHandler.Scenario.createAndConfigureFlowControllerForDeferred(
        paymentIntent: PaymentIntent = PaymentIntentFixtures.PI_SUCCEEDED,
        intentConfiguration: PaymentSheet.IntentConfiguration = PaymentSheet.IntentConfiguration(
            mode = PaymentSheet.IntentConfiguration.Mode.Payment(
                amount = 12345,
                currency = "usd",
                captureMethod = PaymentSheet.IntentConfiguration.CaptureMethod.Automatic,
            )
        ),
    ): DefaultFlowController {
        val deferredIntent = paymentIntent.copy(id = null, clientSecret = null)
        return createFlowController(
            stripeIntent = deferredIntent
        ).apply {
            configureWithIntentConfiguration(
                intentConfiguration = intentConfiguration,
                configuration = null,
                callback = { _, error ->
                    assertThat(error).isNull()
                },
            )
        }
    }

    @Test
    fun `identical configure after resetCustomer reloads and doesn't reuse the Link account`() = runTest {
        val loadCalls = Turbine<PaymentElementLoader.InitializationMode>()
        val linkAccountManager = FakeLinkAccountManager()
        val flowController = createFlowController(
            paymentElementLoader = createLinkLoader(loadCalls = loadCalls),
            linkHandler = createLinkHandler(linkAccountManager),
        )
        flowController.configureWithLinkAccount(FIRST_CUSTOMER_CONFIG)
        loadCalls.awaitItem()

        PaymentSheet.resetCustomer(context)
        flowController.configureExpectingSuccess(configuration = FIRST_CUSTOMER_CONFIG)

        assertThat(loadCalls.awaitItem()).isNotNull()
        assertThat(linkAccountHolder.linkAccountInfo.value.account).isNull()
        assertThat(linkAccountManager.awaitLogoutCallAccount()).isEqualTo(TestFactory.LINK_ACCOUNT)
        linkAccountManager.expectNoLogoutCalls()
        loadCalls.ensureAllEventsConsumed()
    }

    @Test
    fun `configure after resetCustomer doesn't carry over the Link selection`() = runTest {
        val viewModel = createViewModel()
        val flowController = createFlowController(
            paymentElementLoader = createLinkLoader(paymentSelection = null),
            viewModel = viewModel,
            paymentSelectionUpdater = KEEP_PREVIOUS_SELECTION_UPDATER,
        )
        flowController.configureWithLinkAccount(FIRST_CUSTOMER_CONFIG)
        viewModel.paymentSelection = LINK_SELECTION

        PaymentSheet.resetCustomer(context)
        flowController.configureExpectingSuccess(configuration = FIRST_CUSTOMER_CONFIG)

        assertThat(viewModel.paymentSelection).isNull()
        assertThat(linkAccountHolder.linkAccountInfo.value.account).isNull()
    }

    @Test
    fun `identical configure for the same customer keeps Link state without reloading`() = runTest {
        val viewModel = createViewModel()
        val loadCalls = Turbine<PaymentElementLoader.InitializationMode>()
        val linkAccountManager = FakeLinkAccountManager()
        val flowController = createFlowController(
            paymentElementLoader = createLinkLoader(loadCalls = loadCalls),
            viewModel = viewModel,
            linkHandler = createLinkHandler(linkAccountManager),
        )
        flowController.configureWithLinkAccount(FIRST_CUSTOMER_CONFIG)
        loadCalls.awaitItem()

        flowController.configureExpectingSuccess(configuration = FIRST_CUSTOMER_CONFIG)

        loadCalls.expectNoEvents()
        assertThat(linkAccountHolder.linkAccountInfo.value.account).isEqualTo(TestFactory.LINK_ACCOUNT)
        assertThat(viewModel.paymentSelection).isEqualTo(LINK_SELECTION)
        linkAccountManager.expectNoLogoutCalls()
    }

    @Test
    fun `reloading for the same customer keeps Link state`() = runTest {
        val viewModel = createViewModel()
        val flowController = createFlowController(
            paymentElementLoader = createLinkLoader(paymentSelection = null),
            viewModel = viewModel,
            paymentSelectionUpdater = KEEP_PREVIOUS_SELECTION_UPDATER,
        )
        flowController.configureWithLinkAccount(FIRST_CUSTOMER_CONFIG)
        viewModel.paymentSelection = LINK_SELECTION

        flowController.configureExpectingSuccess(
            clientSecret = OTHER_CLIENT_SECRET,
            configuration = FIRST_CUSTOMER_CONFIG,
        )

        assertThat(linkAccountHolder.linkAccountInfo.value.account).isEqualTo(TestFactory.LINK_ACCOUNT)
        assertThat(viewModel.paymentSelection).isEqualTo(LINK_SELECTION)
    }

    @Test
    fun `configuring a different customer discards Link state without logging out remotely`() = runTest {
        val viewModel = createViewModel()
        val linkAccountManager = FakeLinkAccountManager()
        val flowController = createFlowController(
            paymentElementLoader = createLinkLoader(paymentSelection = null),
            viewModel = viewModel,
            linkHandler = createLinkHandler(linkAccountManager),
            paymentSelectionUpdater = KEEP_PREVIOUS_SELECTION_UPDATER,
        )
        flowController.configureWithLinkAccount(FIRST_CUSTOMER_CONFIG)
        viewModel.paymentSelection = LINK_SELECTION

        flowController.configureExpectingSuccess(configuration = SECOND_CUSTOMER_CONFIG)

        assertThat(linkAccountHolder.linkAccountInfo.value.account).isNull()
        assertThat(viewModel.paymentSelection).isNull()
        assertThat(linkAccountHolder.scope?.customerId).isEqualTo(SECOND_CUSTOMER_ID)
        linkAccountManager.expectNoLogoutCalls()
    }

    @Test
    fun `reloading as a guest doesn't reuse Link state based on missing customer identities`() = runTest {
        val viewModel = createViewModel()
        val linkAccountManager = FakeLinkAccountManager()
        val flowController = createFlowController(
            paymentElementLoader = createLinkLoader(paymentSelection = null),
            viewModel = viewModel,
            linkHandler = createLinkHandler(linkAccountManager),
            paymentSelectionUpdater = KEEP_PREVIOUS_SELECTION_UPDATER,
        )
        flowController.configureWithLinkAccount(PaymentSheetFixtures.CONFIG_MINIMUM)
        viewModel.paymentSelection = LINK_SELECTION

        flowController.configureExpectingSuccess(
            clientSecret = OTHER_CLIENT_SECRET,
            configuration = PaymentSheetFixtures.CONFIG_MINIMUM,
        )

        assertThat(linkAccountHolder.linkAccountInfo.value.account).isNull()
        assertThat(viewModel.paymentSelection).isNull()
        linkAccountManager.expectNoLogoutCalls()
    }

    @Test
    fun `restored Link state is kept for the same customer when no reset happened`() = runTest {
        val savedStateHandle = SavedStateHandle()
        val flowController = createFlowController(
            paymentElementLoader = createLinkLoader(),
            linkAccountHolder = LinkAccountHolder(savedStateHandle),
        )
        flowController.configureExpectingSuccess(configuration = FIRST_CUSTOMER_CONFIG)
        LinkAccountHolder(savedStateHandle).set(LinkAccountUpdate.Value(TestFactory.LINK_ACCOUNT))

        val restoredHolder = LinkAccountHolder(savedStateHandle.restored())
        val linkAccountManager = FakeLinkAccountManager()
        val recreatedFlowController = createFlowController(
            paymentElementLoader = createLinkLoader(),
            linkHandler = createLinkHandler(linkAccountManager),
            linkAccountHolder = restoredHolder,
        )
        recreatedFlowController.configureExpectingSuccess(configuration = FIRST_CUSTOMER_CONFIG)

        assertThat(restoredHolder.linkAccountInfo.value.account).isEqualTo(TestFactory.LINK_ACCOUNT)
        linkAccountManager.expectNoLogoutCalls()
    }

    @Test
    fun `restored Link state from before a reset is discarded and never logged out remotely`() = runTest {
        val savedStateHandle = SavedStateHandle()
        val holder = LinkAccountHolder(savedStateHandle)
        val flowController = createFlowController(
            paymentElementLoader = createLinkLoader(),
            linkAccountHolder = holder,
        )
        flowController.configureExpectingSuccess(configuration = FIRST_CUSTOMER_CONFIG)
        holder.set(LinkAccountUpdate.Value(TestFactory.LINK_ACCOUNT))

        PaymentSheet.resetCustomer(context)
        val restoredHolder = LinkAccountHolder(savedStateHandle.restored())
        val linkAccountManager = FakeLinkAccountManager()
        val recreatedFlowController = createFlowController(
            paymentElementLoader = createLinkLoader(),
            linkHandler = createLinkHandler(linkAccountManager),
            linkAccountHolder = restoredHolder,
        )
        recreatedFlowController.configureExpectingSuccess(configuration = FIRST_CUSTOMER_CONFIG)

        assertThat(restoredHolder.linkAccountInfo.value.account).isNull()
        linkAccountManager.expectNoLogoutCalls()
    }

    @Test
    fun `untagged Link state is discarded on configure and never logged out remotely`() = runTest {
        val linkAccountManager = FakeLinkAccountManager()
        val flowController = createFlowController(
            paymentElementLoader = createLinkLoader(),
            linkHandler = createLinkHandler(linkAccountManager),
        )
        // Simulates state saved before Link state was bound to a customer.
        linkAccountHolder.set(LinkAccountUpdate.Value(TestFactory.LINK_ACCOUNT))

        flowController.configureExpectingSuccess(configuration = FIRST_CUSTOMER_CONFIG)

        assertThat(linkAccountHolder.linkAccountInfo.value.account).isNull()
        linkAccountManager.expectNoLogoutCalls()
    }

    @Test
    fun `resetCustomer invalidates every FlowController and logs out each live session`() = runTest {
        val linkAccountManager = FakeLinkAccountManager()
        val linkHandler = createLinkHandler(linkAccountManager)
        val firstHolder = LinkAccountHolder(SavedStateHandle())
        val secondHolder = LinkAccountHolder(SavedStateHandle())
        val firstFlowController = createFlowController(
            paymentElementLoader = createLinkLoader(),
            viewModel = createViewModel(),
            linkHandler = linkHandler,
            linkAccountHolder = firstHolder,
        )
        val secondFlowController = createFlowController(
            paymentElementLoader = createLinkLoader(),
            viewModel = createViewModel(),
            linkHandler = linkHandler,
            linkAccountHolder = secondHolder,
        )
        firstFlowController.configureExpectingSuccess(configuration = FIRST_CUSTOMER_CONFIG)
        firstHolder.set(LinkAccountUpdate.Value(TestFactory.LINK_ACCOUNT))
        secondFlowController.configureExpectingSuccess(configuration = SECOND_CUSTOMER_CONFIG)
        secondHolder.set(LinkAccountUpdate.Value(TestFactory.LINK_ACCOUNT_WITH_PK))

        PaymentSheet.resetCustomer(context)
        firstFlowController.configureExpectingSuccess(configuration = FIRST_CUSTOMER_CONFIG)
        secondFlowController.configureExpectingSuccess(configuration = SECOND_CUSTOMER_CONFIG)

        assertThat(firstHolder.linkAccountInfo.value.account).isNull()
        assertThat(secondHolder.linkAccountInfo.value.account).isNull()
        assertThat(linkAccountManager.awaitLogoutCallAccount()).isEqualTo(TestFactory.LINK_ACCOUNT)
        assertThat(linkAccountManager.awaitLogoutCallAccount()).isEqualTo(TestFactory.LINK_ACCOUNT_WITH_PK)
        linkAccountManager.expectNoLogoutCalls()
    }

    @Test
    fun `failed remote logout doesn't affect local invalidation`() = runTest {
        val viewModel = createViewModel()
        val linkAccountManager = FakeLinkAccountManager().apply {
            logOutResult = Result.failure(APIConnectionException())
        }
        val flowController = createFlowController(
            paymentElementLoader = createLinkLoader(),
            viewModel = viewModel,
            linkHandler = createLinkHandler(linkAccountManager),
        )
        flowController.configureWithLinkAccount(FIRST_CUSTOMER_CONFIG)

        PaymentSheet.resetCustomer(context)
        flowController.configureExpectingSuccess(configuration = FIRST_CUSTOMER_CONFIG)

        assertThat(linkAccountManager.awaitLogoutCallAccount()).isEqualTo(TestFactory.LINK_ACCOUNT)
        assertThat(linkAccountHolder.linkAccountInfo.value.account).isNull()
        assertThat(viewModel.state).isNotNull()
        linkAccountManager.expectNoLogoutCalls()
    }

    @Test
    fun `resetCustomer without a Link session doesn't log out remotely`() = runTest {
        val viewModel = createViewModel()
        val linkAccountManager = FakeLinkAccountManager()
        val flowController = createFlowController(
            paymentElementLoader = createLinkLoader(),
            viewModel = viewModel,
            linkHandler = createLinkHandler(linkAccountManager),
        )
        flowController.configureExpectingSuccess(configuration = FIRST_CUSTOMER_CONFIG)

        PaymentSheet.resetCustomer(context)
        flowController.configureExpectingSuccess(configuration = FIRST_CUSTOMER_CONFIG)

        assertThat(viewModel.state).isNotNull()
        linkAccountManager.expectNoLogoutCalls()
    }

    @Test
    fun `resetCustomer before FlowController is configured is a no-op`() = runTest {
        val linkAccountManager = FakeLinkAccountManager()
        val flowController = createFlowController(
            paymentElementLoader = createLinkLoader(),
            linkHandler = createLinkHandler(linkAccountManager),
        )

        PaymentSheet.resetCustomer(context)

        assertThat(flowController.getPaymentOption()).isNull()
        flowController.configureExpectingSuccess(configuration = FIRST_CUSTOMER_CONFIG)
        linkAccountManager.expectNoLogoutCalls()
    }

    @Test
    fun `repeated resetCustomer calls log out a session only once`() = runTest {
        val linkAccountManager = FakeLinkAccountManager()
        val flowController = createFlowController(
            paymentElementLoader = createLinkLoader(),
            linkHandler = createLinkHandler(linkAccountManager),
        )
        flowController.configureWithLinkAccount(FIRST_CUSTOMER_CONFIG)

        PaymentSheet.resetCustomer(context)
        flowController.configureExpectingSuccess(configuration = FIRST_CUSTOMER_CONFIG)
        assertThat(linkAccountManager.awaitLogoutCallAccount()).isEqualTo(TestFactory.LINK_ACCOUNT)
        PaymentSheet.resetCustomer(context)
        PaymentSheet.resetCustomer(context)
        flowController.configureExpectingSuccess(configuration = FIRST_CUSTOMER_CONFIG)
        flowController.configureExpectingSuccess(configuration = FIRST_CUSTOMER_CONFIG)

        assertThat(linkAccountHolder.linkAccountInfo.value.account).isNull()
        linkAccountManager.expectNoLogoutCalls()
    }

    private suspend fun PaymentSheet.FlowController.configureWithLinkAccount(
        configuration: PaymentSheet.Configuration,
    ) {
        configureExpectingSuccess(configuration = configuration)
        linkAccountHolder.set(LinkAccountUpdate.Value(TestFactory.LINK_ACCOUNT))
    }

    private fun createLinkLoader(
        paymentSelection: PaymentSelection? = LINK_SELECTION,
        loadCalls: Turbine<PaymentElementLoader.InitializationMode>? = null,
    ): FakePaymentElementLoader {
        return FakePaymentElementLoader(
            customer = CUSTOMER_WITH_PAYMENT_METHODS,
            stripeIntent = PaymentIntentFixtures.PI_REQUIRES_PAYMENT_METHOD,
            paymentSelection = paymentSelection,
            linkState = LINK_STATE,
            initializationModeRecorder = loadCalls,
        )
    }

    private fun createLinkHandler(linkAccountManager: FakeLinkAccountManager): LinkHandler {
        return LinkHandler(
            linkConfigurationCoordinator = FakeLinkConfigurationCoordinator(
                component = FakeLinkComponent(linkAccountManager = linkAccountManager),
            ),
        )
    }

    /**
     * Simulates restoring saved state after process death.
     */
    private fun SavedStateHandle.restored(): SavedStateHandle {
        return SavedStateHandle(keys().associateWith { key -> get<Any?>(key) })
    }

    private fun confirmationTest(
        block: suspend FakeFlowControllerConfirmationHandler.Scenario.(scope: TestScope) -> Unit,
    ) = runTest {
        FakeFlowControllerConfirmationHandler.test(
            initialState = ConfirmationHandler.State.Idle,
        ) {
            block(this@runTest)
        }
    }

    private suspend fun FakeFlowControllerConfirmationHandler.Scenario.createFlowController(
        customer: CustomerState? = PaymentSheetFixtures.EMPTY_CUSTOMER_STATE,
        paymentSelection: PaymentSelection? = null,
        stripeIntent: StripeIntent = PaymentIntentFixtures.PI_REQUIRES_PAYMENT_METHOD,
        linkState: LinkState? = LinkState(
            configuration = mock(),
            loginState = LinkState.LoginState.LoggedIn,
            signupMode = null,
        ),
        shippingDetails: AddressDetails? = null,
        viewModel: FlowControllerViewModel = createViewModel(),
        errorReporter: ErrorReporter = FakeErrorReporter(),
        eventReporter: EventReporter = this@DefaultFlowControllerTest.eventReporter,
        passiveCaptchaParams: PassiveCaptchaParams? = null,
        clientAttributionMetadata: ClientAttributionMetadata? = null,
    ): DefaultFlowController {
        return createFlowController(
            FakePaymentElementLoader(
                customer = customer,
                stripeIntent = stripeIntent,
                paymentSelection = paymentSelection,
                linkState = linkState,
                passiveCaptchaParams = passiveCaptchaParams,
                clientAttributionMetadata = clientAttributionMetadata,
                shippingDetails = shippingDetails,
            ),
            viewModel,
            errorReporter,
            eventReporter,
            handler,
        ).also {
            val registerCall = registerTurbine.awaitItem()

            assertThat(registerCall.activityResultCaller).isEqualTo(activityResultCaller)
            assertThat(registerCall.lifecycleOwner).isEqualTo(lifecycleOwner)
        }
    }

    private fun createFlowController(
        customer: CustomerState? = PaymentSheetFixtures.EMPTY_CUSTOMER_STATE,
        paymentSelection: PaymentSelection? = null,
        stripeIntent: StripeIntent = PaymentIntentFixtures.PI_REQUIRES_PAYMENT_METHOD,
        linkState: LinkState? = LinkState(
            configuration = mock(),
            loginState = LinkState.LoginState.LoggedIn,
            signupMode = null,
        ),
        viewModel: FlowControllerViewModel = createViewModel(),
        errorReporter: ErrorReporter = FakeErrorReporter(),
        eventReporter: EventReporter = this.eventReporter,
        confirmationHandler: FlowControllerConfirmationHandler? = null,
        linkHandler: LinkHandler? = null,
        passiveCaptchaParams: PassiveCaptchaParams? = null,
        bootstrappable: Bootstrappable = FakeBootstrappable(),
    ): DefaultFlowController {
        return createFlowController(
            FakePaymentElementLoader(
                customer = customer,
                stripeIntent = stripeIntent,
                paymentSelection = paymentSelection,
                linkState = linkState,
                passiveCaptchaParams = passiveCaptchaParams
            ),
            viewModel,
            errorReporter,
            eventReporter,
            confirmationHandler,
            linkHandler,
            bootstrappable = bootstrappable,
        )
    }

    private fun createFlowController(
        paymentElementLoader: PaymentElementLoader,
        viewModel: FlowControllerViewModel = createViewModel(),
        errorReporter: ErrorReporter = FakeErrorReporter(),
        eventReporter: EventReporter = this.eventReporter,
        confirmationHandler: FlowControllerConfirmationHandler? = null,
        linkHandler: LinkHandler? = null,
        paymentSelectionUpdater: PaymentSelectionUpdater = PaymentSelectionUpdater { _, _, newState, _, _ ->
            newState.paymentSelection
        },
        paymentOptionFactory: PaymentOptionFactory = DefaultPaymentOptionFactory(
            iconLoader = PaymentSelection.IconLoader(
                resources = context.resources,
                imageLoader = DefaultStripeImageLoader(context),
                errorReporter = errorReporter,
            ),
            cardArtDrawableLoader = { null },
            context = context,
        ),
        linkAccountHolder: LinkAccountHolder = this.linkAccountHolder,
        bootstrappable: Bootstrappable = FakeBootstrappable(),
    ): DefaultFlowController {
        val resolvedLinkHandler = linkHandler ?: mock()
        return DefaultFlowController(
            viewModelScope = testScope,
            lifecycleOwner = lifecycleOwner,
            activityResultCaller = activityResultCaller,
            paymentOptionFactory = paymentOptionFactory,
            paymentOptionResultCallback = paymentOptionResultCallback,
            paymentResultCallback = paymentResultCallback,
            context = context,
            eventReporter = eventReporter,
            viewModel = viewModel,
            enableLogging = ENABLE_LOGGING,
            productUsage = PRODUCT_USAGE,
            configurationHandler = FlowControllerConfigurationHandler(
                paymentElementLoader = paymentElementLoader,
                uiContext = testDispatcher,
                viewModel = viewModel,
                paymentSelectionUpdater = paymentSelectionUpdater,
                bootstrappable = bootstrappable,
                linkAccountHolder = linkAccountHolder,
                linkHandler = resolvedLinkHandler,
                customerResetGeneration = CustomerResetGeneration(context),
            ),
            errorReporter = errorReporter,
            initializedViaCompose = false,
            linkHandler = resolvedLinkHandler,
            paymentElementCallbackIdentifier = FLOW_CONTROLLER_CALLBACK_TEST_IDENTIFIER,
            linkAccountHolder = linkAccountHolder,
            flowControllerLinkLauncher = flowControllerLinkPaymentLauncher,
            walletsButtonLinkLauncher = walletsButtonLinkPaymentLauncher,
            activityResultRegistryOwner = mock(),
            linkPaymentMethodSelectionLauncher = LinkPaymentMethodSelectionLauncher(
                launcher = flowControllerLinkPaymentLauncher,
                linkGateFactory = FakeLinkGate.Factory(linkGate),
                linkAccountHolder = linkAccountHolder,
                statusBarColor = viewModel.statusBarColor,
            ),
            confirmationHandler = confirmationHandler ?: FakeFlowControllerConfirmationHandler(),
            featuredInstitutionsHelper = FakeFeaturedInstitutionsHelper(),
        )
    }

    private fun createViewModel(): FlowControllerViewModel {
        return viewModelStoreRule.track(
            FlowControllerViewModel(
                application = ApplicationProvider.getApplicationContext(),
                handle = SavedStateHandle(),
                statusBarColor = STATUS_BAR_COLOR,
                paymentElementCallbackIdentifier = FLOW_CONTROLLER_CALLBACK_TEST_IDENTIFIER,
            )
        )
    }

    private fun createBacsPaymentSelection(): PaymentSelection.New.GenericPaymentMethod {
        return PaymentSelection.New.GenericPaymentMethod(
            label = "Test".resolvableString,
            icons = null,
            paymentMethodCreateParams = PaymentMethodCreateParams.create(
                bacsDebit = PaymentMethodCreateParams.BacsDebit(
                    accountNumber = BACS_ACCOUNT_NUMBER,
                    sortCode = BACS_SORT_CODE
                ),
                billingDetails = PaymentMethod.BillingDetails(
                    name = BACS_NAME,
                    email = BACS_EMAIL
                )
            ),
            customerRequestedSave = PaymentSelection.CustomerRequestedSave.NoRequest,
        )
    }

    private companion object {
        private val NEW_CARD_PAYMENT_SELECTION = PaymentSelection.New.Card(
            PaymentMethodCreateParamsFixtures.DEFAULT_CARD,
            CardBrand.Discover,
            PaymentSelection.CustomerRequestedSave.NoRequest
        )
        private val GENERIC_PAYMENT_SELECTION = PaymentSelection.New.GenericPaymentMethod(
            icons = PaymentMethodIcons(R.drawable.stripe_ic_paymentsheet_card_visa_ref),
            label = "Bancontact".resolvableString,
            paymentMethodCreateParams = PaymentMethodCreateParamsFixtures.BANCONTACT,
            customerRequestedSave = PaymentSelection.CustomerRequestedSave.NoRequest,
        )
        private val EXTERNAL_PAYMENT_SELECTION = PaymentSelection.ExternalPaymentMethod(
            type = "paypal",
            billingDetails = null,
            icons = null,
            label = "Paypal".resolvableString,
        )

        private val SAVE_NEW_CARD_SELECTION = PaymentSelection.New.Card(
            PaymentMethodCreateParamsFixtures.DEFAULT_CARD,
            CardBrand.Visa,
            customerRequestedSave = PaymentSelection.CustomerRequestedSave.RequestReuse
        )
        private val PAYMENT_METHODS =
            listOf(PaymentMethodFixtures.CARD_PAYMENT_METHOD) + PaymentMethodFixtures.createCards(5)

        private val PAYMENT_SHEET_STATE_FULL = PaymentSheetState.Full(
            PaymentSheetFixtures.CONFIG_CUSTOMER.asCommonConfiguration(),
            customer = PaymentSheetFixtures.EMPTY_CUSTOMER_STATE.copy(
                paymentMethods = PAYMENT_METHODS
            ),
            paymentSelection = null,
            validationError = null,
            paymentMethodMetadata = PaymentMethodMetadataFactory.create(),
        )

        private const val FIRST_CUSTOMER_ID = "cus_first"
        private const val SECOND_CUSTOMER_ID = "cus_second"
        private const val OTHER_CLIENT_SECRET = "pi_other_secret_other"

        private val FIRST_CUSTOMER_CONFIG = PaymentSheetFixtures.CONFIG_CUSTOMER.newBuilder()
            .customer(PaymentSheet.CustomerConfiguration(id = FIRST_CUSTOMER_ID, ephemeralKeySecret = "ek_first"))
            .build()
        private val SECOND_CUSTOMER_CONFIG = PaymentSheetFixtures.CONFIG_CUSTOMER.newBuilder()
            .customer(PaymentSheet.CustomerConfiguration(id = SECOND_CUSTOMER_ID, ephemeralKeySecret = "ek_second"))
            .build()

        private val CUSTOMER_WITH_PAYMENT_METHODS = PaymentSheetFixtures.EMPTY_CUSTOMER_STATE.copy(
            paymentMethods = PAYMENT_METHODS,
        )
        private val LINK_STATE = LinkState(
            configuration = TestFactory.LINK_CONFIGURATION,
            loginState = LinkState.LoginState.LoggedIn,
            signupMode = null,
        )
        private val LINK_SELECTION = PaymentSelection.Link(
            brand = LinkBrand.Link,
            selectedPayment = LinkPaymentMethod.ConsumerPaymentDetails(
                details = TestFactory.CONSUMER_PAYMENT_DETAILS_CARD,
                collectedCvc = null,
                billingPhone = null,
            ),
        )
        private val KEEP_PREVIOUS_SELECTION_UPDATER = PaymentSelectionUpdater { selection, _, newState, _, _ ->
            selection ?: newState.paymentSelection
        }

        private const val ENABLE_LOGGING = false
        private val PRODUCT_USAGE = setOf("TestProductUsage")

        private val STATUS_BAR_COLOR = Color.GREEN

        private const val BACS_ACCOUNT_NUMBER = "00012345"
        private const val BACS_SORT_CODE = "108800"
        private const val BACS_NAME = "John Doe"
        private const val BACS_EMAIL = "johndoe@email.com"
    }
}

private suspend fun PaymentSheet.FlowController.configureExpectingSuccess(
    clientSecret: String = PaymentSheetFixtures.CLIENT_SECRET,
    configuration: PaymentSheet.Configuration? = null,
) {
    val configureTurbine = Turbine<Throwable?>()
    configureWithPaymentIntent(
        paymentIntentClientSecret = clientSecret,
        configuration = configuration,
    ) { _, error ->
        configureTurbine += error
    }
    assertThat(configureTurbine.awaitItem()).isNull()
}

private suspend fun PaymentSheet.FlowController.configureWithIntentConfigurationExpectingSuccess(
    intentConfiguration: PaymentSheet.IntentConfiguration,
    configuration: PaymentSheet.Configuration? = null,
) {
    val configureTurbine = Turbine<Throwable?>()
    configureWithIntentConfiguration(
        intentConfiguration = intentConfiguration,
        configuration = configuration,
    ) { _, error ->
        configureTurbine += error
    }
    assertThat(configureTurbine.awaitItem()).isNull()
}

private suspend fun PaymentSheet.FlowController.configureExpectingError(
    clientSecret: String = PaymentSheetFixtures.CLIENT_SECRET,
    configuration: PaymentSheet.Configuration? = null,
) {
    val configureTurbine = Turbine<Throwable?>()
    configureWithPaymentIntent(
        paymentIntentClientSecret = clientSecret,
        configuration = configuration,
    ) { _, error ->
        configureTurbine += error
    }
    assertThat(configureTurbine.awaitItem()).isNotNull()
}
