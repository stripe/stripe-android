package com.stripe.android.paymentsheet

import android.app.Application
import android.os.Build
import androidx.arch.core.executor.testing.InstantTaskExecutorRule
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.testing.TestLifecycleOwner
import androidx.lifecycle.viewModelScope
import androidx.test.core.app.ApplicationProvider
import app.cash.turbine.test
import app.cash.turbine.turbineScope
import com.google.common.truth.Truth.assertThat
import com.stripe.android.DefaultCardFundingFilter
import com.stripe.android.common.analytics.experiment.FakePrimaryButtonExperiment
import com.stripe.android.common.exception.stripeErrorMessage
import com.stripe.android.common.taptoadd.FakeTapToAddHelper
import com.stripe.android.common.taptoadd.TapToAddHelper
import com.stripe.android.common.taptoadd.TapToAddMode
import com.stripe.android.common.taptoadd.TapToAddNextStep
import com.stripe.android.core.Logger
import com.stripe.android.core.StripeError
import com.stripe.android.core.exception.APIConnectionException
import com.stripe.android.core.exception.APIException
import com.stripe.android.core.networking.LegacyAnalyticsRequestFactory
import com.stripe.android.core.strings.resolvableString
import com.stripe.android.googlepaylauncher.GooglePayPaymentMethodLauncher
import com.stripe.android.isInstanceOf
import com.stripe.android.link.LinkConfigurationCoordinator
import com.stripe.android.link.LinkExpressMode
import com.stripe.android.link.TestFactory
import com.stripe.android.link.account.LinkAccountHolder
import com.stripe.android.link.attestation.FakeLinkAttestationCheck
import com.stripe.android.link.attestation.LinkAttestationCheck
import com.stripe.android.link.model.AccountStatus
import com.stripe.android.link.ui.inline.InlineSignupViewState
import com.stripe.android.link.ui.inline.LinkSignupMode
import com.stripe.android.link.ui.inline.SignUpConsentAction
import com.stripe.android.link.ui.inline.UserInput
import com.stripe.android.link.utils.errorMessage
import com.stripe.android.lpmfoundations.SupportedPaymentMethodFixtures
import com.stripe.android.lpmfoundations.paymentmethod.CustomerMetadata
import com.stripe.android.lpmfoundations.paymentmethod.PaymentMethodsResolver
import com.stripe.android.lpmfoundations.paymentmethod.PaymentSheetCardBrandFilter
import com.stripe.android.lpmfoundations.paymentmethod.definitions.CardDefinition
import com.stripe.android.model.CardBrand
import com.stripe.android.model.ClientAttributionMetadata
import com.stripe.android.model.ConfirmPaymentIntentParams
import com.stripe.android.model.ElementsSession
import com.stripe.android.model.LinkBrand
import com.stripe.android.model.PassiveCaptchaParams
import com.stripe.android.model.PaymentIntent
import com.stripe.android.model.PaymentIntentFixtures
import com.stripe.android.model.PaymentMethod
import com.stripe.android.model.PaymentMethodCreateParams
import com.stripe.android.model.PaymentMethodCreateParamsFixtures
import com.stripe.android.model.PaymentMethodFixtures
import com.stripe.android.model.PaymentMethodFixtures.CARD_PAYMENT_METHOD
import com.stripe.android.model.PaymentMethodFixtures.CARD_PAYMENT_SELECTION
import com.stripe.android.model.PaymentMethodFixtures.CARD_WITH_NETWORKS_PAYMENT_METHOD
import com.stripe.android.model.PaymentMethodFixtures.SEPA_DEBIT_PAYMENT_METHOD
import com.stripe.android.model.PaymentMethodFixtures.toDisplayableSavedPaymentMethod
import com.stripe.android.model.PaymentMethodOptionsParams
import com.stripe.android.model.PaymentMethodUpdateParams
import com.stripe.android.model.SetupIntentFixtures
import com.stripe.android.model.StripeIntent
import com.stripe.android.model.wallets.Wallet
import com.stripe.android.paymentelement.bootstrap.Bootstrappable
import com.stripe.android.paymentelement.bootstrap.FakeBootstrappable
import com.stripe.android.paymentelement.confirmation.ConfirmationHandler
import com.stripe.android.paymentelement.confirmation.FakeConfirmationHandler
import com.stripe.android.paymentelement.confirmation.MutableConfirmationMetadata
import com.stripe.android.paymentelement.confirmation.PaymentMethodConfirmationOption
import com.stripe.android.paymentelement.confirmation.asNew
import com.stripe.android.paymentelement.confirmation.bacs.BacsConfirmationOption
import com.stripe.android.paymentelement.confirmation.gpay.GooglePayConfirmationOption
import com.stripe.android.paymentelement.confirmation.intent.DeferredIntentConfirmationType
import com.stripe.android.paymentelement.confirmation.intent.DeferredIntentConfirmationTypeKey
import com.stripe.android.paymentelement.confirmation.intent.InvalidDeferredIntentUsageException
import com.stripe.android.paymentelement.confirmation.link.LinkConfirmationOption
import com.stripe.android.paymentelement.confirmation.linkinline.LinkInlineSignupConfirmationOption
import com.stripe.android.payments.core.analytics.ErrorReporter
import com.stripe.android.paymentsheet.PaymentSheetFixtures.ARGS_DEFERRED_INTENT
import com.stripe.android.paymentsheet.PaymentSheetFixtures.BILLING_DETAILS_FORM_DETAILS
import com.stripe.android.paymentsheet.PaymentSheetFixtures.EMPTY_CUSTOMER_STATE
import com.stripe.android.paymentsheet.PaymentSheetViewModel.CheckoutIdentifier
import com.stripe.android.paymentsheet.addresselement.AddressDetails
import com.stripe.android.paymentsheet.addresselement.FakeStripeAutocompleteRepository
import com.stripe.android.paymentsheet.addresselement.analytics.FakeAddressLauncherEventReporter
import com.stripe.android.paymentsheet.analytics.EventReporter
import com.stripe.android.paymentsheet.analytics.FakeEventReporter
import com.stripe.android.paymentsheet.cvcrecollection.CvcRecollectionHandler
import com.stripe.android.paymentsheet.cvcrecollection.FakeCvcRecollectionHandler
import com.stripe.android.paymentsheet.featuredinstitutions.FakeFeaturedInstitutionsHelper
import com.stripe.android.paymentsheet.forms.FormFieldValues
import com.stripe.android.paymentsheet.model.GooglePayButtonType
import com.stripe.android.paymentsheet.model.PaymentMethodIcons
import com.stripe.android.paymentsheet.model.PaymentSelection
import com.stripe.android.paymentsheet.model.PaymentSheetViewState
import com.stripe.android.paymentsheet.model.PaymentSheetViewState.UserErrorMessage
import com.stripe.android.paymentsheet.navigation.PaymentSheetScreen
import com.stripe.android.paymentsheet.navigation.PaymentSheetScreen.AddAnotherPaymentMethod
import com.stripe.android.paymentsheet.navigation.PaymentSheetScreen.SelectSavedPaymentMethods
import com.stripe.android.paymentsheet.paymentdatacollection.cvcrecollection.Args
import com.stripe.android.paymentsheet.paymentdatacollection.cvcrecollection.CvcCompletionState
import com.stripe.android.paymentsheet.paymentdatacollection.cvcrecollection.CvcRecollectionInteractor
import com.stripe.android.paymentsheet.repositories.SavedPaymentMethodRepository
import com.stripe.android.paymentsheet.state.CustomerState
import com.stripe.android.paymentsheet.state.LinkState
import com.stripe.android.paymentsheet.state.PaymentElementLoader
import com.stripe.android.paymentsheet.state.PaymentElementLoader.InitializationMode
import com.stripe.android.paymentsheet.state.PaymentSheetLoadingException
import com.stripe.android.paymentsheet.state.PaymentSheetLoadingException.PaymentIntentInTerminalState
import com.stripe.android.paymentsheet.state.PaymentSheetLoadingException.SetupIntentInTerminalState
import com.stripe.android.paymentsheet.state.WalletLocation
import com.stripe.android.paymentsheet.state.WalletsProcessingState
import com.stripe.android.paymentsheet.ui.CardBrandChoice
import com.stripe.android.paymentsheet.ui.FORM_ELEMENT_TEST_TAG
import com.stripe.android.paymentsheet.ui.PaymentSheetScreen
import com.stripe.android.paymentsheet.ui.PrimaryButton
import com.stripe.android.paymentsheet.ui.UpdatePaymentMethodInteractor
import com.stripe.android.paymentsheet.ui.cardParamsUpdateAction
import com.stripe.android.paymentsheet.utils.LinkTestUtils
import com.stripe.android.paymentsheet.utils.ViewModelStoreTestRule
import com.stripe.android.paymentsheet.utils.prefillCreate
import com.stripe.android.paymentsheet.viewmodels.BaseSheetViewModel
import com.stripe.android.paymentsheet.viewmodels.BaseSheetViewModel.Companion.SAVE_PROCESSING
import com.stripe.android.testing.CleanupTestRule
import com.stripe.android.testing.DummyActivityResultCaller
import com.stripe.android.testing.FakeErrorReporter
import com.stripe.android.testing.PaymentIntentFactory
import com.stripe.android.testing.ResetMockRule
import com.stripe.android.testing.SessionTestRule
import com.stripe.android.testing.createComposeCleanupRule
import com.stripe.android.ui.core.Amount
import com.stripe.android.uicore.elements.FormFieldId
import com.stripe.android.uicore.forms.FormFieldEntry
import com.stripe.android.utils.BankFormScreenStateFactory
import com.stripe.android.utils.FakeIsNfcScanningAvailable
import com.stripe.android.utils.FakeLinkConfigurationCoordinator
import com.stripe.android.utils.FakePaymentElementLoader
import com.stripe.android.utils.FakeSavedPaymentMethodRepository
import com.stripe.android.utils.NullCardAccountRangeRepositoryFactory
import com.stripe.android.utils.PaymentElementCallbackTestRule
import com.stripe.android.utils.RelayingPaymentElementLoader
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.Rule
import org.junit.rules.RuleChain
import org.junit.runner.RunWith
import org.mockito.MockitoAnnotations
import org.mockito.kotlin.any
import org.mockito.kotlin.eq
import org.mockito.kotlin.isNull
import org.mockito.kotlin.mock
import org.mockito.kotlin.never
import org.mockito.kotlin.times
import org.mockito.kotlin.verify
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.IOException
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.time.Duration
import com.stripe.android.R as PaymentsCoreR

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [Build.VERSION_CODES.Q])
internal class PaymentSheetViewModelTest {
    private val testDispatcher = UnconfinedTestDispatcher()

    private val eventReporter = mock<EventReporter>()
    private val application = ApplicationProvider.getApplicationContext<Application>()

    private val cvcRecollectionHandler = FakeCvcRecollectionHandler()

    private val linkConfigurationCoordinator = FakeLinkConfigurationCoordinator()

    private val viewModelStoreRule = ViewModelStoreTestRule()

    private val coroutineScopeCleanupRule = CleanupTestRule<CoroutineScope> { cancel() }

    @get:Rule
    val composeRule = createComposeRule()

    @get:Rule
    val composeCleanupRule = createComposeCleanupRule()

    @get:Rule
    val rule = RuleChain.emptyRuleChain()
        .around(coroutineScopeCleanupRule)
        .around(viewModelStoreRule)
        .around(InstantTaskExecutorRule())
        .around(SessionTestRule())
        .around(PaymentElementCallbackTestRule())
        .around(ResetMockRule(eventReporter))

    @BeforeTest
    fun setup() {
        MockitoAnnotations.openMocks(this)
    }

    @AfterTest
    fun cleanup() {
        Dispatchers.resetMain()
    }

    @Test
    fun `creating viewmodel should regenerate analytics session ID`() {
        val beforeSessionId = LegacyAnalyticsRequestFactory.sessionId
        createViewModel()

        // Creating the view model should regenerate the analytics sessionId.
        assertThat(beforeSessionId).isNotEqualTo(LegacyAnalyticsRequestFactory.sessionId)
    }

    @Test
    @Suppress("LongMethod")
    fun `modifyPaymentMethod should use loaded customer info when modifying payment methods`() = runTest {
        Dispatchers.setMain(testDispatcher)
        val paymentMethods = listOf(CARD_WITH_NETWORKS_PAYMENT_METHOD)

        val savedPaymentMethodRepository = FakeSavedPaymentMethodRepository(
            onUpdatePaymentMethod = {
                Result.success(paymentMethods.first())
            }
        )
        val viewModel = createViewModel(
            args = ARGS_CUSTOMER_WITH_GOOGLEPAY.copy(
                config = ARGS_CUSTOMER_WITH_GOOGLEPAY.config.newBuilder()
                    .customer(
                        PaymentSheet.CustomerConfiguration(
                            id = "cus_1",
                            ephemeralKeySecret = "ek_123"
                        )
                    )
                    .build()
            ),
            customer = CustomerState(
                paymentMethods = paymentMethods,
                defaultPaymentMethodId = null,
            ),
            savedPaymentMethodRepository = savedPaymentMethodRepository
        )

        viewModel.navigationHandler.currentScreen.test {
            awaitItem()

            viewModel.savedPaymentMethodMutator.updatePaymentMethod(
                paymentMethods.first().toDisplayableSavedPaymentMethod()
            )

            val currentScreen = awaitItem()

            assertThat(currentScreen).isInstanceOf<PaymentSheetScreen.UpdatePaymentMethod>()

            if (currentScreen is PaymentSheetScreen.UpdatePaymentMethod) {
                val interactor = currentScreen.interactor

                interactor.cardParamsUpdateAction(CardBrand.Visa)

                interactor.handleViewAction(UpdatePaymentMethodInteractor.ViewAction.SaveButtonPressed)
            }

            assertThat(awaitItem()).isInstanceOf<SelectSavedPaymentMethods>()
        }

        val updateRequest = savedPaymentMethodRepository.updateRequests.awaitItem()
        assertThat(updateRequest.customerMetadata).isInstanceOf(CustomerMetadata.LegacyEphemeralKey::class.java)
        with(updateRequest.customerMetadata as CustomerMetadata.LegacyEphemeralKey) {
            assertThat(id).isEqualTo("cus_123")
            assertThat(ephemeralKeySecret).isEqualTo("ek_123")
        }
    }

    @Test
    @Suppress("LongMethod")
    fun `modifyPaymentMethod updates payment methods and sends event on successful update`() = runTest {
        Dispatchers.setMain(testDispatcher)
        val eventReporter = FakeEventReporter()
        val paymentMethods = PaymentMethodFixtures.createCards(5)

        val firstPaymentMethod = paymentMethods.first()

        val updatedPaymentMethod = firstPaymentMethod.copy(
            card = firstPaymentMethod.card?.copy(
                networks = firstPaymentMethod.card?.networks?.copy(
                    preferred = CardBrand.Visa.code
                )
            )
        )

        val savedPaymentMethodRepository = FakeSavedPaymentMethodRepository(
            onUpdatePaymentMethod = {
                Result.success(updatedPaymentMethod)
            }
        )
        val viewModel = createViewModel(
            customer = EMPTY_CUSTOMER_STATE.copy(paymentMethods = paymentMethods),
            savedPaymentMethodRepository = savedPaymentMethodRepository,
            eventReporter = eventReporter
        )

        viewModel.navigationHandler.currentScreen.test {
            awaitItem()

            viewModel.savedPaymentMethodMutator.updatePaymentMethod(
                firstPaymentMethod.toDisplayableSavedPaymentMethod()
            )

            val currentScreen = awaitItem()

            assertThat(currentScreen).isInstanceOf<PaymentSheetScreen.UpdatePaymentMethod>()

            if (currentScreen is PaymentSheetScreen.UpdatePaymentMethod) {
                val interactor = currentScreen.interactor

                interactor.cardParamsUpdateAction(
                    cardBrand = CardBrand.Visa,
                    expiryMonth = 12,
                    expiryYear = 2027,
                    billingDetails = BILLING_DETAILS_FORM_DETAILS
                )

                interactor.handleViewAction(UpdatePaymentMethodInteractor.ViewAction.SaveButtonPressed)
            }

            assertThat(awaitItem()).isInstanceOf<SelectSavedPaymentMethods>()
        }

        val updatePaymentMethodSucceededCall = eventReporter.updatePaymentMethodSucceededCalls.awaitItem()
        eventReporter.updatePaymentMethodSucceededCalls.ensureAllEventsConsumed()
        assertThat(updatePaymentMethodSucceededCall.selectedBrand).isEqualTo(CardBrand.Visa)

        val updateRequest = savedPaymentMethodRepository.updateRequests.awaitItem()
        assertThat(updateRequest.paymentMethodId).isEqualTo(firstPaymentMethod.id)

        assertThat(
            updateRequest.params.toParamMap()
        ).isEqualTo(
            PaymentMethodUpdateParams.createCard(
                networks = PaymentMethodUpdateParams.Card.Networks(
                    preferred = CardBrand.Visa.code
                ),
                expiryMonth = 12,
                expiryYear = 2027,
                billingDetails = BILLING_DETAILS_FORM_DETAILS
            ).toParamMap()
        )

        assertThat(viewModel.customerStateHolder.paymentMethods.value).isEqualTo(
            listOf(updatedPaymentMethod) + paymentMethods.takeLast(4)
        )
    }

    @Test
    fun `modifyPaymentMethod sends event on failed update`() = runTest {
        Dispatchers.setMain(testDispatcher)
        val eventReporter = FakeEventReporter()
        val paymentMethods = PaymentMethodFixtures.createCards(5)

        val firstPaymentMethod = paymentMethods.first()

        val savedPaymentMethodRepository = FakeSavedPaymentMethodRepository(
            onUpdatePaymentMethod = {
                Result.failure(Exception("No network found!"))
            }
        )
        val viewModel = createViewModel(
            customer = EMPTY_CUSTOMER_STATE.copy(paymentMethods = paymentMethods),
            savedPaymentMethodRepository = savedPaymentMethodRepository,
            eventReporter = eventReporter
        )

        viewModel.navigationHandler.currentScreen.test {
            awaitItem()

            viewModel.savedPaymentMethodMutator.updatePaymentMethod(
                firstPaymentMethod.toDisplayableSavedPaymentMethod()
            )

            val currentScreen = awaitItem()

            assertThat(currentScreen).isInstanceOf<PaymentSheetScreen.UpdatePaymentMethod>()

            if (currentScreen is PaymentSheetScreen.UpdatePaymentMethod) {
                val interactor = currentScreen.interactor

                interactor.cardParamsUpdateAction(CardBrand.Visa)

                interactor.handleViewAction(UpdatePaymentMethodInteractor.ViewAction.SaveButtonPressed)
            }
        }

        val onUpdatePaymentMethodFailedCall = eventReporter.updatePaymentMethodFailedCalls.awaitItem()
        eventReporter.updatePaymentMethodFailedCalls.ensureAllEventsConsumed()
        assertThat(onUpdatePaymentMethodFailedCall.selectedBrand).isEqualTo(CardBrand.Visa)
        assertThat(onUpdatePaymentMethodFailedCall.error.message).isEqualTo("No network found!")
    }

    @Test
    fun `checkout() should confirm saved card payment methods`() = confirmationTest {
        val stripeIntent = PAYMENT_INTENT
        val viewModel = createViewModel(
            stripeIntent = stripeIntent,
        )

        val optionsParams = PaymentMethodOptionsParams.Card(
            setupFutureUsage = ConfirmPaymentIntentParams.SetupFutureUsage.OffSession,
        )

        val paymentSelection = PaymentSelection.Saved(
            paymentMethod = CARD_PAYMENT_METHOD,
            paymentMethodOptionsParams = optionsParams,
        )
        viewModel.updateSelection(paymentSelection)
        viewModel.checkout()

        val arguments = startTurbine.awaitItem()

        assertThat(arguments.confirmationOption).isEqualTo(
            PaymentMethodConfirmationOption.Saved(
                shippingInformation = null,
                paymentMethod = CARD_PAYMENT_METHOD,
                optionsParams = optionsParams,
                originatedFromWallet = false,
            )
        )
        assertThat(arguments.intent).isEqualTo(stripeIntent)
    }

    @Test
    fun `checkout() with null payment selection, should report event and show failure`() = runTest {
        val errorReporter = FakeErrorReporter()
        val viewModel = createViewModel(
            errorReporter = errorReporter,
            initialPaymentSelection = null,
        )

        viewModel.error.test {
            assertThat(awaitItem()).isNull()

            viewModel.checkout()

            assertThat(errorReporter.getLoggedErrors()).contains(
                "unexpected_error.paymentsheet.no_payment_selection"
            )

            assertThat(awaitItem()).isEqualTo(R.string.stripe_something_went_wrong.resolvableString)
        }
    }

    @Test
    fun `checkout() with invalid payment selection, should report event and show failure`() = runTest {
        val errorReporter = FakeErrorReporter()
        val viewModel = createViewModel(
            errorReporter = errorReporter,
            initialPaymentSelection = null,
        )

        viewModel.error.test {
            assertThat(awaitItem()).isNull()

            viewModel.updateSelection(PaymentSelection.Link(brand = LinkBrand.Link))
            viewModel.checkout()

            assertThat(errorReporter.getLoggedErrors()).contains(
                "unexpected_error.paymentsheet.invalid_payment_selection"
            )

            assertThat(awaitItem()).isEqualTo(R.string.stripe_something_went_wrong.resolvableString)
        }
    }

    @Test
    fun `checkout() should confirm saved us_bank_account payment methods`() = confirmationTest {
        val stripeIntent = PAYMENT_INTENT
        val viewModel = createViewModel(
            stripeIntent = stripeIntent,
        )

        val optionsParams = PaymentMethodOptionsParams.USBankAccount(
            setupFutureUsage = ConfirmPaymentIntentParams.SetupFutureUsage.OffSession
        )

        val paymentSelection = PaymentSelection.Saved(
            paymentMethod = PaymentMethodFixtures.US_BANK_ACCOUNT,
            paymentMethodOptionsParams = optionsParams,
        )

        viewModel.updateSelection(paymentSelection)
        viewModel.checkout()

        val arguments = startTurbine.awaitItem()

        assertThat(arguments.confirmationOption).isEqualTo(
            PaymentMethodConfirmationOption.Saved(
                shippingInformation = null,
                paymentMethod = PaymentMethodFixtures.US_BANK_ACCOUNT,
                optionsParams = optionsParams,
                originatedFromWallet = false,
            )
        )
        assertThat(arguments.intent).isEqualTo(stripeIntent)
    }

    @Test
    fun `checkout() for Setup Intent with saved payment method that requires mandate should include mandate`() =
        confirmationTest {
            val stripeIntent = SetupIntentFixtures.SI_REQUIRES_PAYMENT_METHOD
            val viewModel = createViewModel(
                stripeIntent = stripeIntent,
                args = ARGS_CUSTOMER_WITH_GOOGLEPAY_SETUP.copy(
                    initializationMode = InitializationMode.SetupIntent(stripeIntent.clientSecret!!),
                ),
            )

            val paymentSelection = PaymentSelection.Saved(SEPA_DEBIT_PAYMENT_METHOD)
            viewModel.updateSelection(paymentSelection)
            viewModel.checkout()

            val arguments = startTurbine.awaitItem()

            assertThat(arguments.confirmationOption).isEqualTo(
                PaymentMethodConfirmationOption.Saved(
                    shippingInformation = null,
                    paymentMethod = SEPA_DEBIT_PAYMENT_METHOD,
                    optionsParams = null,
                    originatedFromWallet = false
                )
            )
            assertThat(arguments.intent).isEqualTo(stripeIntent)
        }

    @Test
    fun `checkout() should confirm new payment methods`() = confirmationTest {
        val stripeIntent = PAYMENT_INTENT
        val viewModel = createViewModel(
            stripeIntent = stripeIntent,
        )

        val paymentSelection = PaymentSelection.New.Card(
            paymentMethodCreateParams = PaymentMethodCreateParamsFixtures.DEFAULT_CARD,
            paymentMethodOptionsParams = PaymentMethodOptionsParams.Card(
                setupFutureUsage = ConfirmPaymentIntentParams.SetupFutureUsage.OffSession
            ),
            brand = CardBrand.Visa,
            customerRequestedSave = PaymentSelection.CustomerRequestedSave.RequestReuse,
        )

        viewModel.updateSelection(paymentSelection)
        viewModel.checkout()

        val arguments = startTurbine.awaitItem()

        assertThat(arguments.confirmationOption).isEqualTo(
            PaymentMethodConfirmationOption.New(
                createParams = PaymentMethodCreateParamsFixtures.DEFAULT_CARD,
                optionsParams = PaymentMethodOptionsParams.Card(
                    setupFutureUsage = ConfirmPaymentIntentParams.SetupFutureUsage.OffSession
                ),
                extraParams = null,
                shouldSave = true,
            )
        )
        assertThat(arguments.intent).isEqualTo(stripeIntent)
    }

    @Test
    fun `checkout() with shipping should confirm new payment methods`() = confirmationTest {
        val stripeIntent = PAYMENT_INTENT
        val shippingAddress = AddressDetails(
            address = PaymentSheet.Address(
                country = "US"
            ),
            name = "Test Name"
        )
        val viewModel = createViewModel(
            stripeIntent = stripeIntent,
            shippingDetails = shippingAddress,
            args = ARGS_CUSTOMER_WITH_GOOGLEPAY.copy(
                config = ARGS_CUSTOMER_WITH_GOOGLEPAY.config.newBuilder()
                    .shippingDetails(shippingAddress)
                    .build()
            ),
        )

        val optionsParams = PaymentMethodOptionsParams.Card(
            setupFutureUsage = ConfirmPaymentIntentParams.SetupFutureUsage.OffSession
        )

        val paymentSelection = PaymentSelection.New.Card(
            paymentMethodCreateParams = PaymentMethodCreateParamsFixtures.DEFAULT_CARD,
            paymentMethodOptionsParams = optionsParams,
            brand = CardBrand.Visa,
            customerRequestedSave = PaymentSelection.CustomerRequestedSave.RequestReuse
        )

        viewModel.updateSelection(paymentSelection)
        viewModel.checkout()

        val arguments = startTurbine.awaitItem()

        assertThat(arguments.confirmationOption).isEqualTo(
            PaymentMethodConfirmationOption.New(
                createParams = PaymentMethodCreateParamsFixtures.DEFAULT_CARD,
                optionsParams = optionsParams,
                extraParams = null,
                shouldSave = true,
            )
        )
        assertThat(arguments.intent).isEqualTo(stripeIntent)
        assertThat(arguments.paymentMethodMetadata.shippingDetails).isEqualTo(shippingAddress)
    }

    @Test
    fun `Enables Link when user is logged out of their Link account`() = runTest {
        val viewModel = createViewModel(
            linkState = LinkState(
                configuration = mock(),
                loginState = LinkState.LoginState.LoggedOut,
                signupMode = null,
            ),
        )

        assertThat(viewModel.linkHandler.isLinkEnabled.value).isTrue()
    }

    @Test
    fun `Does not enable Link when the Link state can't be determined`() = runTest {
        val viewModel = createViewModel(
            linkState = null,
        )

        assertThat(viewModel.linkHandler.isLinkEnabled.value).isFalse()
    }

    @Test
    fun `Link Express is launched when viewmodel is started with logged in link account`() = confirmationTest {
        createViewModel(
            customer = EMPTY_CUSTOMER_STATE,
            linkState = LinkState(
                configuration = TestFactory.LINK_CONFIGURATION,
                loginState = LinkState.LoginState.LoggedIn,
                signupMode = null,
            ),
        )

        val confirmationArgs = startTurbine.awaitItem()
        assertThat(confirmationArgs.confirmationOption).isInstanceOf<LinkConfirmationOption>()
        val confirmationOption = confirmationArgs.confirmationOption as? LinkConfirmationOption
        assertThat(confirmationOption?.linkExpressMode).isNotEqualTo(LinkExpressMode.DISABLED)
    }

    @Test
    fun `Link Express is not launched when viewmodel is started with logged out link account`() = confirmationTest {
        createViewModel(
            linkState = LinkState(
                configuration = TestFactory.LINK_CONFIGURATION,
                loginState = LinkState.LoginState.LoggedOut,
                signupMode = null,
            ),
        )
    }

    @Test
    fun `checkout with Link starts confirmation with correct arguments`() = confirmationTest {
        val viewModel = createViewModel(
            linkState = LinkState(
                configuration = TestFactory.LINK_CONFIGURATION,
                loginState = LinkState.LoginState.LoggedOut,
                signupMode = null,
            ),
        )

        startTurbine.ensureAllEventsConsumed()

        viewModel.checkoutWithLink(LinkBrand.Link)

        val confirmationArgs = startTurbine.awaitItem()
        assertThat(confirmationArgs.confirmationOption).isInstanceOf<LinkConfirmationOption>()
        val confirmationOption = confirmationArgs.confirmationOption as? LinkConfirmationOption
        assertThat(confirmationOption?.linkExpressMode).isEqualTo(LinkExpressMode.DISABLED)
    }

    @Test
    fun `Google Pay checkout cancelled returns to Idle state`() = confirmationTest {
        val viewModel = createViewModel()

        viewModel.checkoutWithGooglePay()

        val arguments = startTurbine.awaitItem()

        assertThat(arguments.confirmationOption).isInstanceOf<GooglePayConfirmationOption>()

        confirmationState.value = ConfirmationHandler.State.Confirming(arguments.confirmationOption)

        turbineScope {
            val walletsProcessingStateTurbine = viewModel.walletsProcessingState.testIn(this)
            val processingTurbine = viewModel.processing.testIn(this)
            val contentVisibleTurbine = viewModel.contentVisible.testIn(this)

            assertThat(walletsProcessingStateTurbine.awaitItem())
                .isEqualTo(WalletsProcessingState.Processing)
            assertThat(processingTurbine.awaitItem()).isTrue()
            assertThat(contentVisibleTurbine.awaitItem()).isFalse()

            confirmationState.value = ConfirmationHandler.State.Complete(
                ConfirmationHandler.Result.Canceled(
                    action = ConfirmationHandler.Result.Canceled.Action.None,
                )
            )

            assertThat(walletsProcessingStateTurbine.awaitItem())
                .isEqualTo(WalletsProcessingState.Idle(null))
            assertThat(processingTurbine.awaitItem()).isFalse()
            assertThat(contentVisibleTurbine.awaitItem()).isTrue()

            walletsProcessingStateTurbine.cancel()
            processingTurbine.cancel()
            contentVisibleTurbine.cancel()
        }
    }

    @Test
    fun `On checkout clear the previous view state error`() = confirmationTest {
        val viewModel = createViewModel()
        viewModel.checkoutIdentifier = CheckoutIdentifier.SheetTopWallet

        turbineScope {
            val walletsProcessingStateTurbine = viewModel.walletsProcessingState.testIn(this)
            val buyButtonTurbine = viewModel.buyButtonState.testIn(this)

            assertThat(walletsProcessingStateTurbine.awaitItem())
                .isEqualTo(WalletsProcessingState.Idle(null))
            assertThat(buyButtonTurbine.awaitItem())
                .isEqualTo(null)

            viewModel.checkout()

            val arguments = startTurbine.awaitItem()

            confirmationState.value = ConfirmationHandler.State.Confirming(arguments.confirmationOption)

            assertThat(walletsProcessingStateTurbine.awaitItem())
                .isEqualTo(null)
            assertThat(buyButtonTurbine.awaitItem())
                .isEqualTo(PaymentSheetViewState.StartProcessing)

            walletsProcessingStateTurbine.cancel()
            buyButtonTurbine.cancel()
        }
    }

    @Test
    fun `Google Pay checkout failed returns to Idle state and shows error`() = confirmationTest {
        val viewModel = createViewModel()

        viewModel.checkoutWithGooglePay()

        val arguments = startTurbine.awaitItem()

        assertThat(arguments.confirmationOption).isInstanceOf<GooglePayConfirmationOption>()

        confirmationState.value = ConfirmationHandler.State.Confirming(arguments.confirmationOption)

        turbineScope {
            val walletsProcessingStateTurbine = viewModel.walletsProcessingState.testIn(this)
            val processingTurbine = viewModel.processing.testIn(this)
            val contentVisibleTurbine = viewModel.contentVisible.testIn(this)

            assertThat(walletsProcessingStateTurbine.awaitItem())
                .isEqualTo(WalletsProcessingState.Processing)
            assertThat(processingTurbine.awaitItem()).isTrue()
            assertThat(contentVisibleTurbine.awaitItem()).isFalse()

            confirmationState.value = ConfirmationHandler.State.Complete(
                ConfirmationHandler.Result.Failed(
                    cause = Exception("Test exception"),
                    message = PaymentsCoreR.string.stripe_internal_error.resolvableString,
                    type = ConfirmationHandler.Result.Failed.ErrorType.Transaction(),
                )
            )

            assertThat(contentVisibleTurbine.awaitItem()).isTrue()
            assertThat(walletsProcessingStateTurbine.awaitItem())
                .isEqualTo(WalletsProcessingState.Idle(PaymentsCoreR.string.stripe_internal_error.resolvableString))
            assertThat(processingTurbine.awaitItem()).isFalse()

            contentVisibleTurbine.cancel()
            walletsProcessingStateTurbine.cancel()
            processingTurbine.cancel()
        }
    }

    @Test
    fun `On inline link payment, should process with primary button`() = confirmationTest {
        val linkConfiguration = LinkTestUtils.createLinkConfiguration()
        val signupMode = LinkSignupMode.InsteadOfSaveForFutureUse

        val viewModel = createViewModel(
            linkState = LinkState(
                configuration = linkConfiguration,
                loginState = LinkState.LoginState.LoggedOut,
                signupMode = signupMode,
            ),
        )

        turbineScope {
            val walletsProcessingStateTurbine = viewModel.walletsProcessingState.testIn(this)
            val buyButtonStateTurbine = viewModel.buyButtonState.testIn(this)

            assertThat(walletsProcessingStateTurbine.awaitItem()).isEqualTo(null)
            assertThat(buyButtonStateTurbine.awaitItem()).isEqualTo(
                PaymentSheetViewState.Reset(null)
            )

            val linkInlineHandler = LinkInlineHandler.create()
            val formHelper = BaseSheetFormHelperFactory(viewModel).create(
                coroutineScope = viewModel.viewModelScope,
                paymentMethodMetadata = requireNotNull(viewModel.paymentMethodMetadata.value),
                linkInlineHandler = linkInlineHandler,
                shouldCreateAutomaticallyLaunchedCardScanFormDataHelper = false,
            )

            formHelper.onFormFieldValuesChanged(
                formValues = FormFieldValues(
                    fieldValuePairs = mapOf(
                        FormFieldId.CardBrand to FormFieldEntry(CardBrand.Visa.code, true),
                    ),
                    userRequestedReuse = PaymentSelection.CustomerRequestedSave.NoRequest,
                ),
                selectedPaymentMethodCode = "card",
            )

            linkInlineHandler.onStateUpdated(
                InlineSignupViewState.create(
                    signupMode = signupMode,
                    config = linkConfiguration
                ).copy(
                    userInput = UserInput.SignUp(
                        name = "John Doe",
                        email = "email@email.com",
                        phone = "+11234567890",
                        consentAction = SignUpConsentAction.Checkbox,
                        country = "CA",
                    )
                )
            )

            viewModel.checkout()

            val arguments = startTurbine.awaitItem()

            confirmationState.value = ConfirmationHandler.State.Confirming(arguments.confirmationOption)

            walletsProcessingStateTurbine.expectNoEvents()

            assertThat(buyButtonStateTurbine.awaitItem()).isEqualTo(PaymentSheetViewState.StartProcessing)

            confirmationState.value = ConfirmationHandler.State.Complete(
                ConfirmationHandler.Result.Succeeded(
                    intent = PAYMENT_INTENT,
                )
            )

            assertThat(buyButtonStateTurbine.awaitItem()).isInstanceOf<PaymentSheetViewState.FinishProcessing>()

            buyButtonStateTurbine.cancel()
            walletsProcessingStateTurbine.cancel()
        }
    }

    @Test
    fun `On inline link payment with save requested, should set 'paymentMethodOptionsParams' SFU to off_session`() =
        confirmationTest {
            val viewModel = createLinkViewModel()

            viewModel.updateSelection(
                createCardPaymentSelectionWithLink(
                    customerRequestedSave = PaymentSelection.CustomerRequestedSave.RequestReuse,
                    input = UserInput.SignUp(
                        email = "email@email.com",
                        phone = "+12267007611",
                        country = "CA",
                        name = "John Doe",
                        consentAction = SignUpConsentAction.Checkbox,
                    ),
                )
            )

            viewModel.checkout()

            val arguments = startTurbine.awaitItem()

            assertThat(arguments.confirmationOption).isInstanceOf<LinkInlineSignupConfirmationOption.New>()

            val inlineOption = arguments.confirmationOption as LinkInlineSignupConfirmationOption.New

            assertThat(inlineOption.saveOption).isEqualTo(
                LinkInlineSignupConfirmationOption.PaymentMethodSaveOption.RequestedReuse
            )
        }

    @Test
    fun `On inline link payment with save not requested, should set 'paymentMethodOptionsParams' SFU to blank`() =
        confirmationTest {
            val viewModel = createLinkViewModel()

            viewModel.updateSelection(
                createCardPaymentSelectionWithLink(
                    customerRequestedSave = PaymentSelection.CustomerRequestedSave.NoRequest,
                    input = UserInput.SignUp(
                        email = "email@email.com",
                        phone = "+12267007611",
                        country = "CA",
                        name = "John Doe",
                        consentAction = SignUpConsentAction.Checkbox,
                    ),
                )
            )

            viewModel.checkout()

            val arguments = startTurbine.awaitItem()

            assertThat(arguments.confirmationOption).isInstanceOf<LinkInlineSignupConfirmationOption.New>()

            val inlineOption = arguments.confirmationOption as LinkInlineSignupConfirmationOption.New

            assertThat(inlineOption.saveOption).isEqualTo(
                LinkInlineSignupConfirmationOption.PaymentMethodSaveOption.NoRequest
            )
        }

    @Test
    fun `On link payment through launcher, should process with wallets processing state`() = confirmationTest {
        val viewModel = createViewModel(
            linkState = LinkState(
                configuration = TestFactory.LINK_CONFIGURATION,
                loginState = LinkState.LoginState.LoggedOut,
                signupMode = LinkSignupMode.InsteadOfSaveForFutureUse,
            ),
        )

        turbineScope {
            val walletsProcessingStateTurbine = viewModel.walletsProcessingState.testIn(this)
            val buyButtonStateTurbine = viewModel.buyButtonState.testIn(this)

            assertThat(walletsProcessingStateTurbine.awaitItem()).isEqualTo(null)
            assertThat(buyButtonStateTurbine.awaitItem()).isEqualTo(
                PaymentSheetViewState.Reset(null)
            )

            viewModel.checkoutWithLink(LinkBrand.Link)

            val arguments = startTurbine.awaitItem()

            assertThat(arguments.confirmationOption).isEqualTo(
                LinkConfirmationOption(
                    linkExpressMode = LinkExpressMode.DISABLED,
                    configuration = TestFactory.LINK_CONFIGURATION
                )
            )

            confirmationState.value = ConfirmationHandler.State.Confirming(arguments.confirmationOption)

            assertThat(walletsProcessingStateTurbine.awaitItem()).isEqualTo(WalletsProcessingState.Processing)
            assertThat(buyButtonStateTurbine.awaitItem()).isEqualTo(null)

            confirmationState.value = ConfirmationHandler.State.Complete(
                ConfirmationHandler.Result.Succeeded(
                    intent = PAYMENT_INTENT,
                )
            )

            assertThat(walletsProcessingStateTurbine.awaitItem()).isInstanceOf<WalletsProcessingState.Completed>()

            buyButtonStateTurbine.cancel()
            walletsProcessingStateTurbine.cancel()
        }
    }

    @Test
    fun `On confirmation result, should update ViewState`() = confirmationTest {
        val viewModel = createViewModel()

        val selection = PaymentSelection.Saved(CARD_PAYMENT_METHOD)
        viewModel.updateSelection(selection)
        viewModel.checkout()

        val arguments = startTurbine.awaitItem()

        assertThat(arguments.confirmationOption).isEqualTo(
            PaymentMethodConfirmationOption.Saved(
                shippingInformation = null,
                paymentMethod = CARD_PAYMENT_METHOD,
                optionsParams = null,
            )
        )

        turbineScope {
            val resultTurbine = viewModel.paymentSheetResult.testIn(this)
            val viewStateTurbine = viewModel.viewState.testIn(this)

            confirmationState.value = ConfirmationHandler.State.Complete(
                result = ConfirmationHandler.Result.Succeeded(
                    intent = PAYMENT_INTENT,
                )
            )

            assertThat(viewStateTurbine.awaitItem())
                .isEqualTo(PaymentSheetViewState.Reset(null))

            val finishedProcessingState = viewStateTurbine.awaitItem()
            assertThat(finishedProcessingState)
                .isInstanceOf<PaymentSheetViewState.FinishProcessing>()

            (finishedProcessingState as PaymentSheetViewState.FinishProcessing).onComplete()

            assertThat(resultTurbine.awaitItem())
                .isEqualTo(PaymentSheetResult.Completed())

            verify(eventReporter)
                .onPaymentSuccess(
                    paymentSelection = selection,
                    deferredIntentConfirmationType = null,
                    intentId = "pi_1F7J1aCRMbs6FrXfaJcvbxF6",
                )

            resultTurbine.cancel()
            viewStateTurbine.cancel()
        }
    }

    @Test
    fun `On confirmation result, with non-success outcome should report failure event`() = confirmationTest {
        val eventReporter = FakeEventReporter()
        val viewModel = createViewModel(eventReporter = eventReporter)
        val selection = PaymentSelection.Saved(CARD_PAYMENT_METHOD)
        val error = APIException()

        eventReporter.showExistingPaymentOptionsCalls.awaitItem()
        viewModel.updateSelection(selection)
        viewModel.checkout()

        val arguments = startTurbine.awaitItem()

        assertThat(arguments.confirmationOption).isEqualTo(
            PaymentMethodConfirmationOption.Saved(
                shippingInformation = null,
                paymentMethod = CARD_PAYMENT_METHOD,
                optionsParams = null,
            )
        )

        viewModel.paymentMethodMetadata.test {
            confirmationState.value = ConfirmationHandler.State.Complete(
                result = ConfirmationHandler.Result.Failed(
                    cause = error,
                    message = error.errorMessage,
                    type = ConfirmationHandler.Result.Failed.ErrorType.Transaction(),
                )
            )
            val failureCall = eventReporter.paymentFailureCalls.awaitItem()
            assertThat(failureCall.paymentSelection).isEqualTo(selection)
            assertThat(failureCall.error.cause).isSameInstanceAs(error)
            assertThat(failureCall.error.analyticsValue).isNull()
            assertThat(failureCall.error.errorCode).isNull()

            val stripeIntent = awaitItem()?.stripeIntent
            assertThat(stripeIntent).isEqualTo(PAYMENT_INTENT)
        }
        eventReporter.validate()
    }

    @Test
    fun `Internal confirmation failure shows error without reporting payment failure`() =
        assertRecoverableConfirmationFailure(ConfirmationHandler.Result.Failed.ErrorType.Internal)

    @Test
    fun `Merchant integration confirmation failure shows error without reporting payment failure`() =
        assertRecoverableConfirmationFailure(ConfirmationHandler.Result.Failed.ErrorType.MerchantIntegration)

    @Test
    fun `Fatal confirmation failure closes sheet without reporting payment failure`() = confirmationTest {
        val eventReporter = FakeEventReporter()
        val viewModel = createViewModel(eventReporter = eventReporter)
        val error = IllegalStateException("Fatal confirmation error")

        eventReporter.showExistingPaymentOptionsCalls.awaitItem()
        viewModel.updateSelection(PaymentSelection.Saved(CARD_PAYMENT_METHOD))
        viewModel.checkout()
        startTurbine.awaitItem()

        viewModel.paymentSheetResult.test {
            confirmationState.value = ConfirmationHandler.State.Complete(
                ConfirmationHandler.Result.Failed(
                    cause = error,
                    message = "Unable to continue".resolvableString,
                    type = ConfirmationHandler.Result.Failed.ErrorType.Fatal,
                )
            )

            val result = awaitItem()
            assertThat(result).isInstanceOf<PaymentSheetResult.Failed>()
            assertThat((result as PaymentSheetResult.Failed).error).isSameInstanceAs(error)
        }
        eventReporter.paymentFailureCalls.expectNoEvents()
        eventReporter.validate()
    }

    @Test
    fun `On fail due to invalid deferred intent usage, should report with expected integration error`() =
        confirmationTest {
            val eventReporter = FakeEventReporter()
            val viewModel = createViewModel(
                eventReporter = eventReporter,
            )

            viewModel.updateSelection(CARD_PAYMENT_SELECTION)
            viewModel.checkout()

            assertThat(startTurbine.awaitItem()).isNotNull()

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
    fun `on confirmation result, should update emit generic error on IOExceptions`() = confirmationTest {
        val eventReporter = FakeEventReporter()
        val viewModel = createViewModel(eventReporter = eventReporter)
        eventReporter.showExistingPaymentOptionsCalls.awaitItem()

        viewModel.viewState.test {
            val error = IOException("very helpful error message")

            confirmationState.value = ConfirmationHandler.State.Complete(
                result = ConfirmationHandler.Result.Failed(
                    cause = error,
                    message = R.string.stripe_something_went_wrong.resolvableString,
                    type = ConfirmationHandler.Result.Failed.ErrorType.Transaction(),
                )
            )

            assertThat(awaitItem())
                .isEqualTo(
                    PaymentSheetViewState.Reset(null)
                )
            assertThat(awaitItem())
                .isEqualTo(
                    PaymentSheetViewState.Reset(
                        UserErrorMessage(R.string.stripe_something_went_wrong.resolvableString)
                    )
                )
        }
        eventReporter.paymentFailureCalls.expectNoEvents()
        eventReporter.validate()
    }

    @Test
    fun `On confirmation result, should update emit Stripe API errors`() = confirmationTest {
        val viewModel = createViewModel()

        viewModel.viewState.test {
            val errorMessage = "very helpful error message"
            val error = APIException(StripeError(message = errorMessage))

            confirmationState.value = ConfirmationHandler.State.Complete(
                result = ConfirmationHandler.Result.Failed(
                    cause = error,
                    message = errorMessage.resolvableString,
                    type = ConfirmationHandler.Result.Failed.ErrorType.Transaction(),
                )
            )

            assertThat(awaitItem())
                .isEqualTo(
                    PaymentSheetViewState.Reset(null)
                )
            assertThat(awaitItem())
                .isEqualTo(
                    PaymentSheetViewState.Reset(
                        UserErrorMessage(errorMessage.resolvableString)
                    )
                )
        }
    }

    @Test
    fun `fetchPaymentIntent() should update ViewState LiveData`() = runTest {
        val viewModel = createViewModel()
        viewModel.viewState.test {
            assertThat(awaitItem())
                .isEqualTo(
                    PaymentSheetViewState.Reset(null)
                )
        }
    }

    @Test
    fun `Loading payment sheet state should propagate errors`() = runTest {
        val viewModel = createViewModel(shouldFailLoad = true)
        viewModel.paymentSheetResult.test {
            assertThat(awaitItem())
                .isInstanceOf<PaymentSheetResult.Failed>()
        }
    }

    @Test
    fun `Verify supported payment methods includes afterpay if no shipping and no allow flag`() {
        val viewModel = createViewModel(
            args = ARGS_CUSTOMER_WITH_GOOGLEPAY.copy(
                config = ARGS_CUSTOMER_WITH_GOOGLEPAY.config.newBuilder()
                    .shippingDetails(null)
                    .build()
            ),
            stripeIntent = PaymentIntentFixtures.PI_WITH_SHIPPING.copy(
                paymentMethodTypes = listOf("afterpay_clearpay"),
                shipping = null,
            ),
        )

        assertThat(viewModel.supportedPaymentMethodTypes).containsExactly("afterpay_clearpay")
    }

    @Test
    fun `Verify supported payment methods include afterpay if allow flag but no shipping`() {
        val viewModel = createViewModel(
            args = ARGS_CUSTOMER_WITH_GOOGLEPAY.copy(
                config = ARGS_CUSTOMER_WITH_GOOGLEPAY.config
            ),
            stripeIntent = PaymentIntentFixtures.PI_WITH_SHIPPING.copy(
                paymentMethodTypes = listOf("afterpay_clearpay"),
                shipping = null,
            ),
        )

        assertThat(viewModel.supportedPaymentMethodTypes).containsExactly("afterpay_clearpay")
    }

    @Test
    fun `Verify supported payment methods include afterpay if shipping but no allow flag`() {
        val viewModel = createViewModel(
            args = ARGS_CUSTOMER_WITH_GOOGLEPAY.copy(
                config = ARGS_CUSTOMER_WITH_GOOGLEPAY.config
            ),
            stripeIntent = PaymentIntentFixtures.PI_WITH_SHIPPING.copy(
                paymentMethodTypes = listOf("afterpay_clearpay"),
            ),
        )

        assertThat(viewModel.supportedPaymentMethodTypes).containsExactly("afterpay_clearpay")
    }

    @Test
    fun `Google Pay is not available if it's not ready`() = runTest {
        val viewModel = createViewModel(isGooglePayReady = false)
        viewModel.paymentMethodMetadata.test {
            assertThat(awaitItem()?.isGooglePayReady).isFalse()
        }
    }

    @Test
    fun `Google Pay is available if it is ready`() = runTest {
        val viewModel = createViewModel(isGooglePayReady = true)
        viewModel.paymentMethodMetadata.test {
            assertThat(awaitItem()?.isGooglePayReady).isTrue()
        }
    }

    @Test
    fun `googlePayLauncherConfig for SetupIntent with currencyCode should be valid`() {
        val viewModel = createViewModel(ARGS_CUSTOMER_WITH_GOOGLEPAY_SETUP)
        assertThat(viewModel.googlePayLauncherConfig)
            .isNotNull()
    }

    @Test
    fun `'buttonType' from 'GooglePayConfiguration' should be parsed to proper 'GooglePayButtonType'`() = runTest {
        testButtonTypeParsedToProperGooglePayButtonType(
            PaymentSheet.GooglePayConfiguration.ButtonType.Plain,
            GooglePayButtonType.Plain
        )

        testButtonTypeParsedToProperGooglePayButtonType(
            PaymentSheet.GooglePayConfiguration.ButtonType.Pay,
            GooglePayButtonType.Pay
        )

        testButtonTypeParsedToProperGooglePayButtonType(
            PaymentSheet.GooglePayConfiguration.ButtonType.Book,
            GooglePayButtonType.Book
        )

        testButtonTypeParsedToProperGooglePayButtonType(
            PaymentSheet.GooglePayConfiguration.ButtonType.Buy,
            GooglePayButtonType.Buy
        )

        testButtonTypeParsedToProperGooglePayButtonType(
            PaymentSheet.GooglePayConfiguration.ButtonType.Donate,
            GooglePayButtonType.Donate
        )

        testButtonTypeParsedToProperGooglePayButtonType(
            PaymentSheet.GooglePayConfiguration.ButtonType.Checkout,
            GooglePayButtonType.Checkout
        )

        testButtonTypeParsedToProperGooglePayButtonType(
            PaymentSheet.GooglePayConfiguration.ButtonType.Order,
            GooglePayButtonType.Order
        )

        testButtonTypeParsedToProperGooglePayButtonType(
            PaymentSheet.GooglePayConfiguration.ButtonType.Subscribe,
            GooglePayButtonType.Subscribe
        )
    }

    @Test
    fun `getSupportedPaymentMethods() filters payment methods with delayed settlement`() {
        val viewModel = createViewModel(
            stripeIntent = PAYMENT_INTENT.copy(
                paymentMethodTypes = listOf(
                    PaymentMethod.Type.Card.code,
                    PaymentMethod.Type.Ideal.code,
                    PaymentMethod.Type.SepaDebit.code,
                ),
            ),
        )

        assertThat(
            viewModel.supportedPaymentMethodTypes
        ).containsExactly("card", "ideal")
    }

    @Test
    fun `getSupportedPaymentMethods() does not filter payment methods when supportsDelayedSettlement = true`() {
        val viewModel = createViewModel(
            args = ARGS_CUSTOMER_WITH_GOOGLEPAY.copy(
                config = PaymentSheet.Configuration(
                    merchantDisplayName = "Example, Inc.",
                    allowsDelayedPaymentMethods = true
                )
            ),
            stripeIntent = PAYMENT_INTENT.copy(
                paymentMethodTypes = listOf(
                    PaymentMethod.Type.Card.code,
                    PaymentMethod.Type.Ideal.code,
                    PaymentMethod.Type.SepaDebit.code,
                ),
            ),
        )

        assertThat(
            viewModel.supportedPaymentMethodTypes
        ).containsExactly("card", "ideal", "sepa_debit")
    }

    @Test
    fun `Resets selection correctly after cancelling Google Pay`() = confirmationTest {
        val viewModel = createViewModel(
            initialPaymentSelection = null,
        )

        val initialSelection = PaymentSelection.New.Card(
            PaymentMethodCreateParamsFixtures.DEFAULT_CARD,
            CardBrand.Visa,
            customerRequestedSave = PaymentSelection.CustomerRequestedSave.RequestNoReuse
        )

        viewModel.selection.test {
            // New valid card
            assertThat(awaitItem()).isNull()
            viewModel.updateSelection(initialSelection)
            viewModel.transitionToAddPaymentScreen()
            assertThat(awaitItem()).isEqualTo(initialSelection)
            viewModel.checkoutWithGooglePay()

            val arguments = startTurbine.awaitItem()

            assertThat(arguments.confirmationOption).isInstanceOf<GooglePayConfirmationOption>()

            confirmationState.value = ConfirmationHandler.State.Complete(
                ConfirmationHandler.Result.Canceled(
                    action = ConfirmationHandler.Result.Canceled.Action.None,
                )
            )

            // Still using the initial PaymentSelection
            expectNoEvents()
        }
    }

    @Test
    fun `updateSelection() posts mandate text when selected payment is us_bank_account`() {
        val viewModel = createViewModel()

        viewModel.updateSelection(
            PaymentSelection.Saved(PaymentMethodFixtures.US_BANK_ACCOUNT)
        )

        assertThat(viewModel.mandateHandler.mandateText.value?.text?.resolve(application))
            .isEqualTo(
                "By continuing, you agree to authorize payments pursuant to " +
                    "<a href=\"https://stripe.com/ach-payments/authorization\">these terms</a>."
            )
        assertThat(viewModel.mandateHandler.mandateText.value?.showAbovePrimaryButton).isFalse()

        viewModel.updateSelection(
            PaymentSelection.New.GenericPaymentMethod(
                icons = null,
                label = "".resolvableString,
                paymentMethodCreateParams = PaymentMethodCreateParamsFixtures.US_BANK_ACCOUNT,
                customerRequestedSave = PaymentSelection.CustomerRequestedSave.NoRequest,
            )
        )

        assertThat(viewModel.mandateHandler.mandateText.value).isNull()

        viewModel.updateSelection(
            PaymentSelection.Saved(CARD_PAYMENT_METHOD)
        )

        assertThat(viewModel.mandateHandler.mandateText.value).isNull()
    }

    @Test
    fun `updateSelection() posts mandate text when selected payment is sepa`() {
        val viewModel = createViewModel()

        viewModel.updateSelection(
            PaymentSelection.Saved(SEPA_DEBIT_PAYMENT_METHOD)
        )

        assertThat(viewModel.mandateHandler.mandateText.value?.text?.resolve(application))
            .isEqualTo(
                "By providing your payment information and confirming this payment, you authorise (A) Merchant, Inc. " +
                    "and Stripe, our payment service provider, to send instructions to your bank to debit your " +
                    "account and (B) your bank to debit your account in accordance with those instructions. As part" +
                    " of your rights, you are entitled to a refund from your bank under the terms and conditions of" +
                    " your agreement with your bank. A refund must be claimed within 8 weeks starting from the date" +
                    " on which your account was debited. Your rights are explained in a statement that you can " +
                    "obtain from your bank. You agree to receive notifications for future debits up to 2 days before" +
                    " they occur."
            )
        assertThat(viewModel.mandateHandler.mandateText.value?.showAbovePrimaryButton).isTrue()

        viewModel.updateSelection(
            PaymentSelection.Saved(CARD_PAYMENT_METHOD)
        )

        assertThat(viewModel.mandateHandler.mandateText.value).isNull()
    }

    @Test
    fun `updatePrimaryButtonState updates the primary button state`() = runTest {
        val viewModel = createViewModel()

        viewModel.primaryButtonState.test {
            assertThat(awaitItem()).isNull()

            viewModel.updatePrimaryButtonState(PrimaryButton.State.Ready)

            assertThat(awaitItem()).isEqualTo(PrimaryButton.State.Ready)
        }
    }

    @Test
    fun `Content should be hidden when Google Pay is visible`() = confirmationTest {
        val viewModel = createViewModel()

        viewModel.contentVisible.test {
            assertThat(awaitItem()).isTrue()
            viewModel.checkoutWithGooglePay()

            val arguments = startTurbine.awaitItem()

            confirmationState.value = ConfirmationHandler.State.Confirming(arguments.confirmationOption)

            assertThat(awaitItem()).isFalse()

            confirmationState.value = ConfirmationHandler.State.Complete(
                ConfirmationHandler.Result.Canceled(
                    action = ConfirmationHandler.Result.Canceled.Action.None,
                )
            )

            assertThat(awaitItem()).isTrue()
        }
    }

    @Test
    fun `Content should be hidden when Link is visible`() = confirmationTest {
        val viewModel = createViewModel(
            linkState = LinkState(
                configuration = TestFactory.LINK_CONFIGURATION,
                loginState = LinkState.LoginState.LoggedOut,
                signupMode = null,
            ),
        )

        viewModel.contentVisible.test {
            assertThat(awaitItem()).isTrue()

            viewModel.checkoutWithLink(LinkBrand.Link)

            val arguments = startTurbine.awaitItem()

            confirmationState.value = ConfirmationHandler.State.Confirming(arguments.confirmationOption)

            assertThat(awaitItem()).isFalse()
        }
    }

    @Test
    fun `Does not show processing WalletsProcessingState when using Link Express`() = confirmationTest {
        val viewModel = createViewModel(
            customer = EMPTY_CUSTOMER_STATE,
            linkState = LinkState(
                configuration = TestFactory.LINK_CONFIGURATION,
                loginState = LinkState.LoginState.NeedsVerification,
                signupMode = null,
            ),
        )

        viewModel.walletsProcessingState.test {
            assertThat(awaitItem()).isNull()

            val arguments = startTurbine.awaitItem()

            assertThat(arguments.confirmationOption).isEqualTo(
                LinkConfirmationOption(
                    configuration = TestFactory.LINK_CONFIGURATION,
                    linkExpressMode = LinkExpressMode.ENABLED_NO_WEB_FALLBACK
                )
            )

            confirmationState.value = ConfirmationHandler.State.Confirming(arguments.confirmationOption)

            assertThat(awaitItem()).isEqualTo(WalletsProcessingState.Idle(error = null))
        }
    }

    @Test
    fun `launched with correct screen when in horizontal mode`() = runTest {
        val viewModel = createViewModel(
            args = ARGS_CUSTOMER_WITH_GOOGLEPAY.copy(
                config = ARGS_CUSTOMER_WITH_GOOGLEPAY.config.newBuilder()
                    .paymentMethodLayout(PaymentSheet.PaymentMethodLayout.Horizontal)
                    .build()
            ),
        )
        viewModel.navigationHandler.currentScreen.test {
            assertThat(awaitItem()).isInstanceOf<SelectSavedPaymentMethods>()
        }
    }

    @Test
    fun `launched with correct screen when in vertical mode`() = runTest {
        val viewModel = createViewModel(
            args = ARGS_CUSTOMER_WITH_GOOGLEPAY.copy(
                config = ARGS_CUSTOMER_WITH_GOOGLEPAY.config.newBuilder()
                    .paymentMethodLayout(PaymentSheet.PaymentMethodLayout.Vertical)
                    .build()
            ),
        )
        viewModel.navigationHandler.currentScreen.test {
            assertThat(awaitItem()).isInstanceOf<PaymentSheetScreen.VerticalMode>()
        }
    }

    @Test
    fun `handleBackPressed is consumed when processing is true`() = runTest {
        val viewModel = createViewModel(customer = EMPTY_CUSTOMER_STATE)
        viewModel.savedStateHandle[SAVE_PROCESSING] = true
        viewModel.navigationHandler.currentScreen.test {
            assertThat(awaitItem()).isInstanceOf<PaymentSheetScreen.VerticalModeForm>()
            viewModel.handleBackPressed()
        }
    }

    @Test
    fun `handleBackPressed delivers cancelled when pressing back on last screen`() = runTest {
        val viewModel = createViewModel(customer = EMPTY_CUSTOMER_STATE)
        viewModel.navigationHandler.currentScreen.test {
            assertThat(awaitItem()).isInstanceOf<PaymentSheetScreen.VerticalModeForm>()
            viewModel.paymentSheetResult.test {
                viewModel.handleBackPressed()
                assertThat(awaitItem()).isEqualTo(PaymentSheetResult.Canceled())
            }
        }
    }

    @Test
    fun `handleBackPressed goes from AddAnother to SelectSaved screen`() = runTest {
        val viewModel = createViewModel(
            customer = EMPTY_CUSTOMER_STATE.copy(
                paymentMethods = listOf(CARD_PAYMENT_METHOD)
            )
        )
        viewModel.transitionToAddPaymentScreen()
        viewModel.navigationHandler.currentScreen.test {
            assertThat(awaitItem()).isInstanceOf<AddAnotherPaymentMethod>()
            viewModel.handleBackPressed()
            assertThat(awaitItem()).isInstanceOf<SelectSavedPaymentMethods>()
        }
    }

    @Test
    fun `current screen is VerticalModeForm if only card is supported and payment methods is empty`() = runTest {
        val viewModel = createViewModel(customer = EMPTY_CUSTOMER_STATE)

        viewModel.navigationHandler.currentScreen.test {
            assertThat(awaitItem()).isInstanceOf<PaymentSheetScreen.VerticalModeForm>()
        }
    }

    @Test
    fun `single non-card payment method uses vertical form without saved methods in automatic`() = runTest {
        val viewModel = createViewModel(
            args = ARGS_CUSTOMER_WITH_GOOGLEPAY.copy(
                config = ARGS_CUSTOMER_WITH_GOOGLEPAY.config.newBuilder()
                    .paymentMethodLayout(PaymentSheet.PaymentMethodLayout.Automatic)
                    .build(),
            ),
            stripeIntent = PAYMENT_INTENT.copy(paymentMethodTypes = listOf("cashapp")),
            customer = EMPTY_CUSTOMER_STATE,
        )

        assertThat(viewModel.supportedPaymentMethodTypes).containsExactly("cashapp")

        viewModel.navigationHandler.currentScreen.test {
            assertThat(awaitItem()).isInstanceOf<PaymentSheetScreen.VerticalModeForm>()
        }
    }

    @Test
    fun `single non-card payment method uses vertical form without saved methods in horizontal`() = runTest {
        val viewModel = createViewModel(
            args = ARGS_CUSTOMER_WITH_GOOGLEPAY.copy(
                config = ARGS_CUSTOMER_WITH_GOOGLEPAY.config.newBuilder()
                    .paymentMethodLayout(PaymentSheet.PaymentMethodLayout.Horizontal)
                    .build(),
            ),
            stripeIntent = PAYMENT_INTENT.copy(paymentMethodTypes = listOf("cashapp")),
            customer = EMPTY_CUSTOMER_STATE,
        )

        assertThat(viewModel.supportedPaymentMethodTypes).containsExactly("cashapp")

        viewModel.navigationHandler.currentScreen.test {
            assertThat(awaitItem()).isInstanceOf<PaymentSheetScreen.VerticalModeForm>()
        }
    }

    @Test
    fun `current screen is SelectSavedPaymentMethods if payment methods is not empty`() = runTest {
        val viewModel = createViewModel(
            customer = EMPTY_CUSTOMER_STATE.copy(
                paymentMethods = listOf(CARD_PAYMENT_METHOD)
            )
        )

        viewModel.navigationHandler.currentScreen.test {
            assertThat(awaitItem()).isInstanceOf<SelectSavedPaymentMethods>()
        }
    }

    @Test
    fun `Produces the correct form arguments when payment intent is off-session`() {
        val viewModel = createViewModel(
            stripeIntent = PaymentIntentFixtures.PI_OFF_SESSION,
        )

        val observedArgs = BaseSheetFormHelperFactory(viewModel).create(
            coroutineScope = viewModel.viewModelScope,
            paymentMethodMetadata = requireNotNull(viewModel.paymentMethodMetadata.value),
            linkInlineHandler = LinkInlineHandler.create(),
            shouldCreateAutomaticallyLaunchedCardScanFormDataHelper = false,
        ).createFormArguments(
            paymentMethodCode = SupportedPaymentMethodFixtures.card.code,
        )

        assertThat(observedArgs).isEqualTo(
            PaymentSheetFixtures.COMPOSE_FRAGMENT_ARGS.copy(
                paymentMethodCode = CardDefinition.type.code,
                amount = Amount(
                    value = 1099,
                    currencyCode = "usd",
                ),
                hasIntentToSetup = true,
                billingDetails = PaymentSheet.BillingDetails(),
            )
        )
    }

    @Test
    fun `On load with initial Google Pay selection, selection should be null & primary button disabled`() = runTest {
        val viewModel = createViewModel(
            stripeIntent = PaymentIntentFixtures.PI_REQUIRES_PAYMENT_METHOD,
            initialPaymentSelection = PaymentSelection.GooglePay,
        )

        viewModel.selection.test {
            assertThat(awaitItem()).isNull()
        }

        viewModel.primaryButtonUiState.test {
            val uiState = awaitItem()

            assertThat(uiState).isNotNull()
            assertThat(uiState?.enabled).isFalse()
        }
    }

    @Test
    fun `On load with initial Link selection, selection should be null & primary button disabled`() = runTest {
        val viewModel = createViewModel(
            stripeIntent = PaymentIntentFixtures.PI_REQUIRES_PAYMENT_METHOD,
            initialPaymentSelection = PaymentSelection.GooglePay,
        )

        viewModel.selection.test {
            assertThat(awaitItem()).isNull()
        }

        viewModel.primaryButtonUiState.test {
            val uiState = awaitItem()

            assertThat(uiState).isNotNull()
            assertThat(uiState?.enabled).isFalse()
        }
    }

    @Test
    fun `Sends correct event when navigating to initial form screen`() = runTest {
        val viewModel = createViewModel(
            stripeIntent = PaymentIntentFixtures.PI_REQUIRES_PAYMENT_METHOD,
            customer = null,
        )

        turbineScope {
            val receiver = viewModel.navigationHandler.currentScreen.testIn(this)

            verify(eventReporter).onShowNewPaymentOptions()

            receiver.cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun `Sends correct event when navigating to initial form screen with Link enabled`() = runTest {
        val viewModel = createViewModel(
            stripeIntent = PaymentIntentFixtures.PI_REQUIRES_PAYMENT_METHOD,
            linkState = LinkState(
                configuration = mock(),
                loginState = LinkState.LoginState.NeedsVerification,
                signupMode = null,
            ),
            customer = null,
            savedPaymentMethodRepository = FakeSavedPaymentMethodRepository(PAYMENT_METHODS),
            linkConfigurationCoordinator = FakeLinkConfigurationCoordinator(
                linkAttestationCheck = FakeLinkAttestationCheck().apply {
                    result = LinkAttestationCheck.Result.AccountError(
                        error = Exception("Cannot attest!")
                    )
                }
            )
        )

        turbineScope {
            val receiver = viewModel.navigationHandler.currentScreen.testIn(this)

            verify(eventReporter).onShowNewPaymentOptions()

            receiver.cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun `Sends correct event when navigating to initial form screen with active Link session`() = runTest {
        val viewModel = createViewModel(
            stripeIntent = PaymentIntentFixtures.PI_REQUIRES_PAYMENT_METHOD,
            linkState = LinkState(
                configuration = mock(),
                loginState = LinkState.LoginState.LoggedIn,
                signupMode = null,
            ),
            customer = null,
            savedPaymentMethodRepository = FakeSavedPaymentMethodRepository(PAYMENT_METHODS),
            linkConfigurationCoordinator = FakeLinkConfigurationCoordinator(
                linkAttestationCheck = FakeLinkAttestationCheck().apply {
                    result = LinkAttestationCheck.Result.AccountError(
                        error = Exception("Cannot attest!")
                    )
                }
            )
        )

        turbineScope {
            val receiver = viewModel.navigationHandler.currentScreen.testIn(this)

            verify(eventReporter).onShowNewPaymentOptions()

            receiver.cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun `Sends correct event when navigating to EditPaymentMethod screen`() = runTest {
        val cards = listOf(CARD_WITH_NETWORKS_PAYMENT_METHOD)

        val viewModel = createViewModel(
            stripeIntent = PaymentIntentFixtures.PI_REQUIRES_PAYMENT_METHOD,
            customer = EMPTY_CUSTOMER_STATE.copy(paymentMethods = cards),
        )

        viewModel.savedPaymentMethodMutator.updatePaymentMethod(
            CARD_WITH_NETWORKS_PAYMENT_METHOD.toDisplayableSavedPaymentMethod()
        )

        verify(eventReporter).onShowEditablePaymentOption()
    }

    @Test
    fun `Sends correct event when navigating out of EditPaymentMethod screen`() = runTest {
        val cards = listOf(CARD_WITH_NETWORKS_PAYMENT_METHOD)

        val viewModel = createViewModel(
            stripeIntent = PaymentIntentFixtures.PI_REQUIRES_PAYMENT_METHOD,
            customer = EMPTY_CUSTOMER_STATE.copy(paymentMethods = cards),
        )

        viewModel.savedPaymentMethodMutator.updatePaymentMethod(
            CARD_WITH_NETWORKS_PAYMENT_METHOD.toDisplayableSavedPaymentMethod()
        )
        viewModel.handleBackPressed()

        verify(eventReporter).onHideEditablePaymentOption()
    }

    @Test
    fun `updateSelection with new payment method updates the current selection`() = runTest {
        val viewModel = createViewModel(initialPaymentSelection = null)

        viewModel.selection.test {
            val newSelection = PaymentSelection.New.Card(
                PaymentMethodCreateParamsFixtures.DEFAULT_CARD,
                CardBrand.Visa,
                customerRequestedSave = PaymentSelection.CustomerRequestedSave.RequestNoReuse
            )
            assertThat(awaitItem()).isNull()
            viewModel.updateSelection(newSelection)
            assertThat(awaitItem())
                .isEqualTo(newSelection)
            assertThat(viewModel.newPaymentSelection).isEqualTo(
                NewPaymentOptionSelection.New(
                    newSelection
                )
            )
        }
    }

    @Test
    fun `updateSelection with external payment method updates the current selection`() = runTest {
        val viewModel = createViewModel(initialPaymentSelection = null)

        viewModel.selection.test {
            val newSelection = PaymentSelection.ExternalPaymentMethod(
                type = "external_fawry",
                billingDetails = null,
                label = "Fawry".resolvableString,
                icons = PaymentMethodIcons("some_url"),
            )
            assertThat(awaitItem()).isNull()
            viewModel.updateSelection(newSelection)
            assertThat(awaitItem()).isEqualTo(newSelection)
            assertThat(viewModel.newPaymentSelection).isEqualTo(
                NewPaymentOptionSelection.External(
                    newSelection
                )
            )
        }
    }

    @Test
    fun `updateSelection with custom payment method updates the current selection`() = runTest {
        val viewModel = createViewModel(initialPaymentSelection = null)

        viewModel.selection.test {
            val newSelection = PaymentSelection.CustomPaymentMethod(
                id = "cpmt_1",
                billingDetails = null,
                label = "BufoPay".resolvableString,
                icons = PaymentMethodIcons(light = "some_url", dark = "some_url"),
            )
            assertThat(awaitItem()).isNull()
            viewModel.updateSelection(newSelection)
            assertThat(awaitItem()).isEqualTo(newSelection)
            assertThat(viewModel.newPaymentSelection).isEqualTo(
                NewPaymentOptionSelection.Custom(
                    newSelection
                )
            )
        }
    }

    @Test
    fun `updateSelection with saved payment method updates the current selection`() = runTest {
        val viewModel = createViewModel(initialPaymentSelection = null)

        viewModel.selection.test {
            val savedSelection = PaymentSelection.Saved(
                CARD_PAYMENT_METHOD
            )
            assertThat(awaitItem()).isNull()
            viewModel.updateSelection(savedSelection)
            assertThat(awaitItem()).isEqualTo(savedSelection)
            assertThat(viewModel.newPaymentSelection).isEqualTo(null)
        }
    }

    @Test
    fun `Shows Google Pay wallet button if Google Pay is available`() = runTest {
        val viewModel = createViewModel(isGooglePayReady = true)

        viewModel.walletsState.test {
            assertThat(awaitItem()?.googlePay(WalletLocation.HEADER)).isNotNull()
        }
    }

    @Test
    fun `Hides Google Pay wallet button if Google Pay is not available`() = runTest {
        val viewModel = createViewModel(
            isGooglePayReady = false,
            linkState = LinkState(
                configuration = mock(),
                loginState = LinkState.LoginState.LoggedOut,
                signupMode = null,
            ),
        )

        viewModel.walletsState.test {
            val state = awaitItem()
            assertThat(state).isNotNull()
            assertThat(state?.googlePay(WalletLocation.HEADER)).isNull()
        }
    }

    @Test
    fun `Shows Link wallet button if Link is available`() = runTest {
        val viewModel = createViewModel(
            linkState = LinkState(
                configuration = mock(),
                loginState = LinkState.LoginState.LoggedOut,
                signupMode = null,
            )
        )

        viewModel.walletsState.test {
            assertThat(awaitItem()?.link(WalletLocation.HEADER)).isNotNull()
            expectNoEvents()
        }
    }

    @Test
    fun `Hides Link wallet button if Link is not available`() = runTest {
        val intent = PAYMENT_INTENT.copy(paymentMethodTypes = listOf("card"))
        val viewModel = createViewModel(stripeIntent = intent, isGooglePayReady = true)

        viewModel.walletsState.test {
            val state = awaitItem()
            assertThat(state).isNotNull()
            assertThat(state?.link(WalletLocation.HEADER)).isNull()
        }
    }

    @Test
    fun `Shows the correct divider text if PaymentIntent only supports card`() = runTest {
        val intent = PAYMENT_INTENT.copy(paymentMethodTypes = listOf("card"))
        val viewModel = createViewModel(
            isGooglePayReady = true,
            stripeIntent = intent,
        )

        viewModel.walletsState.test {
            val textResource = awaitItem()?.dividerTextResource
            assertThat(textResource).isEqualTo(R.string.stripe_paymentsheet_or_pay_with_card)
        }
    }

    @Test
    fun `Shows the correct divider text if PaymentIntent supports multiple payment method types`() = runTest {
        val intent = PAYMENT_INTENT.copy(paymentMethodTypes = listOf("card", "cashapp"))
        val viewModel = createViewModel(
            isGooglePayReady = true,
            args = ARGS_CUSTOMER_WITH_GOOGLEPAY.copy(
                config = ARGS_CUSTOMER_WITH_GOOGLEPAY.config.newBuilder()
                    .allowsDelayedPaymentMethods(true)
                    .build(),
            ),
            stripeIntent = intent,
        )

        viewModel.walletsState.test {
            val textResource = awaitItem()?.dividerTextResource
            assertThat(textResource).isEqualTo(R.string.stripe_paymentsheet_or_pay_using)
        }
    }

    @Test
    fun `Shows the correct divider text if SetupIntent only supports card and`() = runTest {
        val intent = SETUP_INTENT.copy(paymentMethodTypes = listOf("card"))
        val viewModel = createViewModel(
            isGooglePayReady = true,
            stripeIntent = intent,
        )

        viewModel.walletsState.test {
            val textResource = awaitItem()?.dividerTextResource
            assertThat(textResource).isEqualTo(R.string.stripe_paymentsheet_or_use_a_card)
        }
    }

    @Test
    fun `Shows the correct divider text if SetupIntent supports multiple payment method types`() = runTest {
        val intent = SETUP_INTENT.copy(paymentMethodTypes = listOf("card", "cashapp"))
        val viewModel = createViewModel(
            isGooglePayReady = true,
            args = ARGS_CUSTOMER_WITH_GOOGLEPAY.copy(
                config = ARGS_CUSTOMER_WITH_GOOGLEPAY.config.newBuilder()
                    .allowsDelayedPaymentMethods(true)
                    .build(),
            ),
            stripeIntent = intent,
        )

        viewModel.walletsState.test {
            val textResource = awaitItem()?.dividerTextResource
            assertThat(textResource).isEqualTo(R.string.stripe_paymentsheet_or_use)
        }
    }

    @Test
    fun `Completes if confirmation handler returns a successful result`() = confirmationTest {
        val viewModel = createViewModelForDeferredIntent()

        viewModel.paymentSheetResult.test {
            val savedSelection = PaymentSelection.Saved(CARD_PAYMENT_METHOD)
            viewModel.updateSelection(savedSelection)
            viewModel.checkout()

            val arguments = startTurbine.awaitItem()

            assertThat(arguments.confirmationOption).isEqualTo(
                PaymentMethodConfirmationOption.Saved(
                    shippingInformation = null,
                    paymentMethod = CARD_PAYMENT_METHOD,
                    optionsParams = null,
                    originatedFromWallet = false
                )
            )

            confirmationState.value = ConfirmationHandler.State.Complete(
                ConfirmationHandler.Result.Succeeded(
                    intent = PAYMENT_INTENT,
                )
            )

            val finishingState = viewModel.viewState.value as PaymentSheetViewState.FinishProcessing
            finishingState.onComplete()

            assertThat(awaitItem()).isEqualTo(PaymentSheetResult.Completed())
        }
    }

    @Test
    fun `Displays failure if confirmation handler returns a failure`() = confirmationTest {
        val viewModel = createViewModelForDeferredIntent()

        val paymentMethod = CARD_PAYMENT_METHOD
        val error = "oh boy this didn't work"

        viewModel.viewState.test {
            assertThat(awaitItem()).isEqualTo(PaymentSheetViewState.Reset())

            val savedSelection = PaymentSelection.Saved(paymentMethod)
            viewModel.updateSelection(savedSelection)
            viewModel.checkout()

            val arguments = startTurbine.awaitItem()

            assertThat(arguments.confirmationOption).isEqualTo(
                PaymentMethodConfirmationOption.Saved(
                    shippingInformation = null,
                    paymentMethod = CARD_PAYMENT_METHOD,
                    optionsParams = null,
                    originatedFromWallet = false
                )
            )

            confirmationState.value = ConfirmationHandler.State.Confirming(arguments.confirmationOption)

            assertThat(awaitItem()).isEqualTo(PaymentSheetViewState.StartProcessing)

            confirmationState.value = ConfirmationHandler.State.Complete(
                ConfirmationHandler.Result.Failed(
                    cause = Exception(error),
                    message = error.resolvableString,
                    type = ConfirmationHandler.Result.Failed.ErrorType.Transaction(),
                )
            )

            assertThat(awaitItem()).isEqualTo(PaymentSheetViewState.Reset(UserErrorMessage(error.resolvableString)))
        }
    }

    @Test
    fun `Web Link wallet failure survives replay of unchanged card form selection`() = confirmationTest {
        Dispatchers.setMain(testDispatcher)
        val viewModel = createWebLinkDeferredSetupViewModel()

        val initialScreen = viewModel.navigationHandler.currentScreen.value
        composeRule.setContent { PaymentSheetScreen(viewModel) }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag(FORM_ELEMENT_TEST_TAG).assertIsDisplayed()
        assertThat(viewModel.selection.value).isNull()
        returnFromWebLinkWithWallet(viewModel)

        val message = "We don't accept this card".resolvableString
        viewModel.viewState.test {
            awaitItem()
            confirmationState.value = ConfirmationHandler.State.Complete(
                ConfirmationHandler.Result.Failed(
                    cause = IllegalStateException("Deferred setup failed"),
                    message = message,
                    type = ConfirmationHandler.Result.Failed.ErrorType.Transaction(),
                )
            )
            assertThat(awaitItem()).isEqualTo(PaymentSheetViewState.Reset(UserErrorMessage(message)))
            composeRule.waitForIdle()
            cancelAndIgnoreRemainingEvents()
        }

        assertThat(viewModel.navigationHandler.currentScreen.value).isSameInstanceAs(initialScreen)
        assertThat(viewModel.selection.value).isNull()
        assertThat(viewModel.walletsProcessingState.value).isEqualTo(WalletsProcessingState.Idle(message))
        composeRule.onNodeWithTag(FORM_ELEMENT_TEST_TAG).assertIsDisplayed()
        composeRule.onNodeWithText("We don't accept this card").assertIsDisplayed()

        viewModel.updateSelection(CARD_PAYMENT_SELECTION)
        composeRule.waitForIdle()
        assertThat(viewModel.walletsProcessingState.value).isEqualTo(WalletsProcessingState.Idle(null))
        composeRule.onNodeWithText("We don't accept this card").assertDoesNotExist()
    }

    private fun FakeConfirmationHandler.Scenario.createWebLinkDeferredSetupViewModel(): PaymentSheetViewModel {
        val intentConfiguration = PaymentSheet.IntentConfiguration(
            mode = PaymentSheet.IntentConfiguration.Mode.Setup()
                .setupFutureUse(PaymentSheet.IntentConfiguration.SetupFutureUse.OnSession),
        )
        return createViewModel(
            args = ARGS_DEFERRED_INTENT.copy(
                initializationMode = InitializationMode.DeferredIntent(intentConfiguration.build()),
            ),
            stripeIntent = SETUP_INTENT.copy(
                id = null,
                clientSecret = null,
                paymentMethodTypes = listOf("card"),
            ),
            customer = EMPTY_CUSTOMER_STATE,
            initialPaymentSelection = null,
            linkState = LinkState(
                configuration = LINK_CONFIG,
                loginState = LinkState.LoginState.LoggedOut,
                signupMode = null,
            ),
            confirmationHandlerFactory = { handler },
        )
    }

    private suspend fun FakeConfirmationHandler.Scenario.returnFromWebLinkWithWallet(
        viewModel: PaymentSheetViewModel,
    ) {
        viewModel.checkoutWithLink(LinkBrand.Link)
        val linkOption = startTurbine.awaitItem().confirmationOption
        confirmationState.value = ConfirmationHandler.State.Confirming(linkOption)
        assertThat(viewModel.contentVisible.value).isFalse()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag(FORM_ELEMENT_TEST_TAG).assertDoesNotExist()

        val walletPaymentMethod = CARD_PAYMENT_METHOD.copy(
            card = CARD_PAYMENT_METHOD.card?.copy(wallet = Wallet.LinkWallet("4242")),
        )
        confirmationState.value = ConfirmationHandler.State.Confirming(
            PaymentMethodConfirmationOption.Saved(
                shippingInformation = null,
                paymentMethod = walletPaymentMethod,
                optionsParams = null,
                originatedFromWallet = true,
            )
        )
        assertThat(viewModel.contentVisible.value).isTrue()
    }

    @Test
    fun `Sends no deferred_intent_confirmation_type for non-deferred intent confirmation`() = confirmationTest {
        val viewModel = createViewModel()

        val paymentMethod = CARD_PAYMENT_METHOD
        val savedSelection = PaymentSelection.Saved(paymentMethod)

        viewModel.updateSelection(savedSelection)
        viewModel.checkout()

        val arguments = startTurbine.awaitItem()

        assertThat(arguments.confirmationOption).isEqualTo(
            PaymentMethodConfirmationOption.Saved(
                shippingInformation = null,
                paymentMethod = paymentMethod,
                optionsParams = null,
            )
        )

        confirmationState.value = ConfirmationHandler.State.Complete(
            result = ConfirmationHandler.Result.Succeeded(
                intent = PAYMENT_INTENT,
            )
        )

        verify(eventReporter).onPaymentSuccess(
            paymentSelection = eq(savedSelection),
            deferredIntentConfirmationType = isNull(),
            intentId = any(),
        )
    }

    @Test
    fun `Sends correct deferred_intent_confirmation_type for none confirmation type of deferred intent`() =
        confirmationTest {
            val viewModel = createViewModelForDeferredIntent()

            val paymentMethod = CARD_PAYMENT_METHOD
            val savedSelection = PaymentSelection.Saved(paymentMethod)

            viewModel.updateSelection(savedSelection)
            viewModel.checkout()

            val arguments = startTurbine.awaitItem()

            assertThat(arguments.confirmationOption).isEqualTo(
                PaymentMethodConfirmationOption.Saved(
                    shippingInformation = null,
                    paymentMethod = CARD_PAYMENT_METHOD,
                    optionsParams = null,
                    originatedFromWallet = false
                )
            )

            confirmationState.value = ConfirmationHandler.State.Complete(
                ConfirmationHandler.Result.Succeeded(
                    intent = PAYMENT_INTENT,
                    metadata = MutableConfirmationMetadata().apply {
                        set(DeferredIntentConfirmationTypeKey, DeferredIntentConfirmationType.None)
                    },
                )
            )

            verify(eventReporter).onPaymentSuccess(
                paymentSelection = eq(savedSelection),
                deferredIntentConfirmationType = eq(DeferredIntentConfirmationType.None),
                intentId = any(),
            )
        }

    @Test
    fun `Sends correct deferred_intent_confirmation_type for client-side confirmation of deferred intent`() =
        confirmationTest {
            val viewModel = createViewModelForDeferredIntent()

            val paymentMethod = CARD_PAYMENT_METHOD
            val savedSelection = PaymentSelection.Saved(paymentMethod)

            viewModel.updateSelection(savedSelection)
            viewModel.checkout()

            val arguments = startTurbine.awaitItem()

            assertThat(arguments.confirmationOption).isEqualTo(
                PaymentMethodConfirmationOption.Saved(
                    shippingInformation = null,
                    paymentMethod = CARD_PAYMENT_METHOD,
                    optionsParams = null,
                    originatedFromWallet = false
                )
            )

            confirmationState.value = ConfirmationHandler.State.Complete(
                ConfirmationHandler.Result.Succeeded(
                    intent = PAYMENT_INTENT,
                    metadata = MutableConfirmationMetadata().apply {
                        set(DeferredIntentConfirmationTypeKey, DeferredIntentConfirmationType.Client)
                    }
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
            val viewModel = createViewModelForDeferredIntent()

            val paymentMethod = CARD_PAYMENT_METHOD
            val savedSelection = PaymentSelection.Saved(paymentMethod)

            viewModel.updateSelection(savedSelection)
            viewModel.checkout()

            val arguments = startTurbine.awaitItem()

            assertThat(arguments.confirmationOption).isEqualTo(
                PaymentMethodConfirmationOption.Saved(
                    shippingInformation = null,
                    paymentMethod = CARD_PAYMENT_METHOD,
                    optionsParams = null,
                    originatedFromWallet = false
                )
            )

            confirmationState.value = ConfirmationHandler.State.Complete(
                ConfirmationHandler.Result.Succeeded(
                    intent = PAYMENT_INTENT,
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
    fun `Sends dismiss event when the user cancels the flow with non-deferred intent`() = runTest {
        val viewModel = createViewModel()
        viewModel.onUserCancel()
        verify(eventReporter).onDismiss()
    }

    @Test
    fun `Sends dismiss event when the user cancels the flow with deferred intent`() = runTest {
        val viewModel = createViewModelForDeferredIntent()
        viewModel.onUserCancel()
        verify(eventReporter).onDismiss()
    }

    @Test
    fun `Sends no confirm pressed event when opening US bank account auth flow`() = runTest {
        val paymentIntent = PAYMENT_INTENT.copy(
            amount = 9999,
            currency = "CAD",
            paymentMethodTypes = listOf("card", "us_bank_account"),
        )

        val viewModel = createViewModel(stripeIntent = paymentIntent)

        // Mock the filled out US Bank Account form by updating the selection
        val usBankAccount = PaymentSelection.New.USBankAccount(
            label = "Test",
            icons = null,
            paymentMethodCreateParams = PaymentMethodCreateParams(
                code = PaymentMethod.Type.USBankAccount.code,
                requiresMandate = false,
            ),
            customerRequestedSave = mock(),
            input = PaymentSelection.New.USBankAccount.Input(
                name = "",
                email = null,
                phone = null,
                address = null,
                saveForFutureUse = false,
            ),
            instantDebits = null,
            screenState = BankFormScreenStateFactory.createWithSession("session_1234"),
        )
        viewModel.updateSelection(usBankAccount)

        viewModel.checkout()

        verify(eventReporter, never()).onPressConfirmButton(any())
    }

    @Test
    fun `Launches Google Pay with custom label if provided for payment intent`() = confirmationTest {
        val expectedLabel = "My custom label"
        val expectedAmount = 12345L

        val args = ARGS_CUSTOMER_WITH_GOOGLEPAY.copy(
            config = ARGS_CUSTOMER_WITH_GOOGLEPAY.config.newBuilder()
                .googlePay(
                    PaymentSheet.GooglePayConfiguration(
                        environment = PaymentSheet.GooglePayConfiguration.Environment.Test,
                        countryCode = "CA",
                        currencyCode = "CAD",
                        amount = expectedAmount,
                        label = expectedLabel,
                    )
                )
                .build()
        )

        val viewModel = createViewModel(
            args = args,
            isGooglePayReady = true,
        )

        viewModel.checkoutWithGooglePay()

        val arguments = startTurbine.awaitItem()

        assertThat(arguments.confirmationOption).isInstanceOf<GooglePayConfirmationOption>()

        val googlePayConfirmationOption = arguments.confirmationOption as GooglePayConfirmationOption

        assertThat(googlePayConfirmationOption.config.customLabel).isEqualTo(expectedLabel)
        assertThat(googlePayConfirmationOption.config.customAmount).isEqualTo(expectedAmount)
    }

    @Test
    fun `Launches Google Pay with custom label and amount if provided for setup intent`() = confirmationTest {
        val expectedLabel = "My custom label"
        val expectedAmount = 1234L

        val args = ARGS_CUSTOMER_WITH_GOOGLEPAY_SETUP.copy(
            config = ARGS_CUSTOMER_WITH_GOOGLEPAY_SETUP.config.newBuilder()
                .googlePay(
                    PaymentSheet.GooglePayConfiguration(
                        environment = PaymentSheet.GooglePayConfiguration.Environment.Test,
                        countryCode = "CA",
                        currencyCode = "CAD",
                        amount = expectedAmount,
                        label = expectedLabel,
                    )
                )
                .build()
        )

        val viewModel = createViewModel(
            args = args,
            isGooglePayReady = true,
            stripeIntent = SETUP_INTENT,
        )

        viewModel.checkoutWithGooglePay()

        val arguments = startTurbine.awaitItem()

        assertThat(arguments.confirmationOption).isInstanceOf<GooglePayConfirmationOption>()

        val googlePayConfirmationOption = arguments.confirmationOption as GooglePayConfirmationOption

        assertThat(googlePayConfirmationOption.config.customLabel).isEqualTo(expectedLabel)
        assertThat(googlePayConfirmationOption.config.customAmount).isEqualTo(expectedAmount)
    }

    @Test
    fun `Start confirmation with Bacs debit selected and filled`() = confirmationTest {
        val viewModel = createViewModel()
        val bacsPaymentSelection = createBacsPaymentSelection()

        viewModel.updateSelection(bacsPaymentSelection)
        viewModel.checkout()

        val arguments = startTurbine.awaitItem()

        assertThat(arguments.confirmationOption).isEqualTo(
            BacsConfirmationOption(
                createParams = bacsPaymentSelection.paymentMethodCreateParams,
                optionsParams = bacsPaymentSelection.paymentMethodOptionsParams,
            )
        )
    }

    @Test
    fun `Requires email and phone with Google Pay when collection mode is set to always`() {
        val args = ARGS_CUSTOMER_WITH_GOOGLEPAY_SETUP.copy(
            config = ARGS_CUSTOMER_WITH_GOOGLEPAY_SETUP.config.newBuilder()
                .googlePay(
                    PaymentSheet.GooglePayConfiguration(
                        environment = PaymentSheet.GooglePayConfiguration.Environment.Test,
                        countryCode = "CA",
                        currencyCode = "CAD",
                    )
                )
                .billingDetailsCollectionConfiguration(
                    PaymentSheet.BillingDetailsCollectionConfiguration(
                        phone = PaymentSheet.BillingDetailsCollectionConfiguration.CollectionMode.Always,
                        email = PaymentSheet.BillingDetailsCollectionConfiguration.CollectionMode.Always,
                    )
                )
                .build()
        )

        val viewModel = createViewModel(
            args = args,
            isGooglePayReady = true,
            stripeIntent = SETUP_INTENT,
        )

        val isEmailRequired = viewModel.googlePayLauncherConfig?.isEmailRequired
        val isBillingRequired = viewModel.googlePayLauncherConfig?.billingAddressConfig?.isRequired
        val isPhoneRequired = viewModel.googlePayLauncherConfig?.billingAddressConfig?.isPhoneNumberRequired

        assertThat(isEmailRequired).isTrue()
        assertThat(isBillingRequired).isTrue()
        assertThat(isPhoneRequired).isTrue()
    }

    @Test
    fun `Requires full billing details with Google Pay when collection mode is set to full`() {
        val args = ARGS_CUSTOMER_WITH_GOOGLEPAY_SETUP.copy(
            config = ARGS_CUSTOMER_WITH_GOOGLEPAY_SETUP.config.newBuilder()
                .googlePay(
                    PaymentSheet.GooglePayConfiguration(
                        environment = PaymentSheet.GooglePayConfiguration.Environment.Test,
                        countryCode = "CA",
                        currencyCode = "CAD",
                    )
                )
                .billingDetailsCollectionConfiguration(
                    PaymentSheet.BillingDetailsCollectionConfiguration(
                        address = PaymentSheet.BillingDetailsCollectionConfiguration.AddressCollectionMode.Full,
                    )
                )
                .build()
        )

        val viewModel = createViewModel(
            args = args,
            isGooglePayReady = true,
            stripeIntent = SETUP_INTENT,
        )

        val isBillingRequired = viewModel.googlePayLauncherConfig?.billingAddressConfig?.isRequired
        val format = viewModel.googlePayLauncherConfig?.billingAddressConfig?.format
        val isPhoneRequired = viewModel.googlePayLauncherConfig?.billingAddressConfig?.isPhoneNumberRequired

        assertThat(isBillingRequired).isTrue()
        assertThat(format).isEqualTo(GooglePayPaymentMethodLauncher.BillingAddressConfig.Format.Full)
        assertThat(isPhoneRequired).isFalse()
    }

    @Test
    fun `Does not require email and phone with Google Pay when collection mode is not set to always`() {
        val args = ARGS_CUSTOMER_WITH_GOOGLEPAY_SETUP.copy(
            config = ARGS_CUSTOMER_WITH_GOOGLEPAY_SETUP.config.newBuilder()
                .billingDetailsCollectionConfiguration(
                    PaymentSheet.BillingDetailsCollectionConfiguration(
                        phone = PaymentSheet.BillingDetailsCollectionConfiguration.CollectionMode.Automatic,
                        email = PaymentSheet.BillingDetailsCollectionConfiguration.CollectionMode.Automatic,
                    )
                )
                .googlePay(
                    PaymentSheet.GooglePayConfiguration(
                        environment = PaymentSheet.GooglePayConfiguration.Environment.Test,
                        countryCode = "CA",
                        currencyCode = "CAD",
                    )
                )
                .build()
        )

        val viewModel = createViewModel(
            args = args,
            isGooglePayReady = true,
            stripeIntent = SETUP_INTENT,
        )

        val isEmailRequired = viewModel.googlePayLauncherConfig?.isEmailRequired
        val isBillingRequired = viewModel.googlePayLauncherConfig?.billingAddressConfig?.isRequired
        val isPhoneRequired = viewModel.googlePayLauncherConfig?.billingAddressConfig?.isPhoneNumberRequired

        assertThat(isEmailRequired).isFalse()
        assertThat(isBillingRequired).isFalse()
        assertThat(isPhoneRequired).isFalse()
    }

    @Test
    fun `Does not require billing details with Google Pay when collection mode is set to never`() {
        val args = ARGS_CUSTOMER_WITH_GOOGLEPAY_SETUP.copy(
            config = ARGS_CUSTOMER_WITH_GOOGLEPAY_SETUP.config.newBuilder()
                .billingDetailsCollectionConfiguration(
                    PaymentSheet.BillingDetailsCollectionConfiguration(
                        address = PaymentSheet.BillingDetailsCollectionConfiguration.AddressCollectionMode.Never,
                    )
                )
                .googlePay(
                    PaymentSheet.GooglePayConfiguration(
                        environment = PaymentSheet.GooglePayConfiguration.Environment.Test,
                        countryCode = "CA",
                        currencyCode = "CAD",
                    )
                )
                .build()
        )

        val viewModel = createViewModel(
            args = args,
            isGooglePayReady = true,
            stripeIntent = SETUP_INTENT,
        )

        val isEmailRequired = viewModel.googlePayLauncherConfig?.isEmailRequired
        val isBillingRequired = viewModel.googlePayLauncherConfig?.billingAddressConfig?.isRequired
        val isPhoneRequired = viewModel.googlePayLauncherConfig?.billingAddressConfig?.isPhoneNumberRequired

        assertThat(isEmailRequired).isFalse()
        assertThat(isBillingRequired).isFalse()
        assertThat(isPhoneRequired).isFalse()
    }

    @Test
    fun `On checkout with Google Pay, should report success as expected`() = confirmationTest {
        val eventReporter = FakeEventReporter()
        val viewModel = createViewModel(
            args = ARGS_CUSTOMER_WITH_GOOGLEPAY,
            isGooglePayReady = true,
            eventReporter = eventReporter,
        )

        viewModel.checkoutWithGooglePay()

        val config = ARGS_CUSTOMER_WITH_GOOGLEPAY.config
        val googlePayConfig = ARGS_CUSTOMER_WITH_GOOGLEPAY.googlePayConfig!!

        val arguments = startTurbine.awaitItem()

        assertThat(arguments.confirmationOption).isEqualTo(
            GooglePayConfirmationOption(
                config = GooglePayConfirmationOption.Config(
                    environment = googlePayConfig.environment,
                    customLabel = googlePayConfig.label,
                    customAmount = googlePayConfig.amount,
                    merchantName = config.merchantDisplayName,
                    merchantCountryCode = googlePayConfig.countryCode,
                    merchantCurrencyCode = googlePayConfig.currencyCode,
                    billingDetailsCollectionConfiguration = config.billingDetailsCollectionConfiguration,
                    cardBrandFilter = PaymentSheetCardBrandFilter(config.cardBrandAcceptance),
                    cardFundingFilter = DefaultCardFundingFilter,
                ),
            )
        )

        confirmationState.value = ConfirmationHandler.State.Complete(
            ConfirmationHandler.Result.Succeeded(
                intent = PaymentIntentFixtures.PI_SUCCEEDED,
            )
        )

        val paymentSuccessCall = eventReporter.paymentSuccessCalls.awaitItem()

        assertThat(paymentSuccessCall.paymentSelection).isEqualTo(PaymentSelection.GooglePay)
    }

    @Test
    fun `On checkout with Google Pay, should report failure as expected`() = confirmationTest {
        val eventReporter = FakeEventReporter()
        val viewModel = createViewModel(
            args = ARGS_CUSTOMER_WITH_GOOGLEPAY,
            isGooglePayReady = true,
            eventReporter = eventReporter,
        )

        eventReporter.showExistingPaymentOptionsCalls.awaitItem()
        viewModel.checkoutWithGooglePay()

        val config = ARGS_CUSTOMER_WITH_GOOGLEPAY.config
        val googlePayConfig = ARGS_CUSTOMER_WITH_GOOGLEPAY.googlePayConfig!!

        val arguments = startTurbine.awaitItem()

        assertThat(arguments.confirmationOption).isEqualTo(
            GooglePayConfirmationOption(
                config = GooglePayConfirmationOption.Config(
                    environment = googlePayConfig.environment,
                    customLabel = googlePayConfig.label,
                    customAmount = googlePayConfig.amount,
                    merchantName = config.merchantDisplayName,
                    merchantCountryCode = googlePayConfig.countryCode,
                    merchantCurrencyCode = googlePayConfig.currencyCode,
                    billingDetailsCollectionConfiguration = config.billingDetailsCollectionConfiguration,
                    cardBrandFilter = PaymentSheetCardBrandFilter(config.cardBrandAcceptance),
                    cardFundingFilter = DefaultCardFundingFilter,
                ),
            )
        )

        val error = IllegalStateException("This failed!")
        confirmationState.value = ConfirmationHandler.State.Complete(
            ConfirmationHandler.Result.Failed(
                cause = error,
                message = "This failed".resolvableString,
                type = ConfirmationHandler.Result.Failed.ErrorType.Transaction(
                    analyticsValue = "googlePay_10",
                    errorCode = "10",
                ),
            )
        )

        val paymentFailureCall = eventReporter.paymentFailureCalls.awaitItem()

        assertThat(paymentFailureCall.paymentSelection).isEqualTo(PaymentSelection.GooglePay)
        assertThat(paymentFailureCall.error.cause).isSameInstanceAs(error)
        assertThat(paymentFailureCall.error.analyticsValue).isEqualTo("googlePay_10")
        assertThat(paymentFailureCall.error.errorCode).isEqualTo("10")
        eventReporter.validate()
    }

    @Test
    fun `On checkout with Link, should report success as expected`() = confirmationTest {
        val eventReporter = FakeEventReporter()
        val viewModel = createViewModel(
            args = ARGS_CUSTOMER_WITH_GOOGLEPAY,
            linkState = LinkState(
                configuration = LINK_CONFIG,
                loginState = LinkState.LoginState.LoggedOut,
                signupMode = null
            ),
            eventReporter = eventReporter,
        )

        viewModel.checkoutWithLink(LinkBrand.Link)

        val arguments = startTurbine.awaitItem()

        assertThat(arguments.confirmationOption).isEqualTo(
            LinkConfirmationOption(
                linkExpressMode = LinkExpressMode.DISABLED,
                configuration = LINK_CONFIG,
            )
        )

        confirmationState.value = ConfirmationHandler.State.Complete(
            ConfirmationHandler.Result.Succeeded(
                intent = PaymentIntentFixtures.PI_SUCCEEDED,
            )
        )

        val paymentSuccessCall = eventReporter.paymentSuccessCalls.awaitItem()

        assertThat(paymentSuccessCall.paymentSelection)
            .isEqualTo(PaymentSelection.Link(brand = LinkBrand.Link, linkExpressMode = LinkExpressMode.DISABLED))
    }

    @Test
    fun `On checkout with Link, should report failure as expected`() = confirmationTest {
        val eventReporter = FakeEventReporter()
        val viewModel = createViewModel(
            args = ARGS_CUSTOMER_WITH_GOOGLEPAY,
            linkState = LinkState(
                configuration = LINK_CONFIG,
                loginState = LinkState.LoginState.LoggedOut,
                signupMode = null
            ),
            eventReporter = eventReporter,
        )

        viewModel.checkoutWithLink(LinkBrand.Link)

        val arguments = startTurbine.awaitItem()

        assertThat(arguments.confirmationOption).isEqualTo(
            LinkConfirmationOption(
                linkExpressMode = LinkExpressMode.DISABLED,
                configuration = LINK_CONFIG,
            )
        )

        confirmationState.value = ConfirmationHandler.State.Complete(
            ConfirmationHandler.Result.Failed(
                cause = IllegalStateException("This failed!"),
                message = "This failed".resolvableString,
                type = ConfirmationHandler.Result.Failed.ErrorType.Transaction(
                    analyticsValue = "googlePay_10",
                    errorCode = "10",
                ),
            )
        )

        val paymentFailureCall = eventReporter.paymentFailureCalls.awaitItem()

        assertThat(paymentFailureCall.paymentSelection)
            .isEqualTo(PaymentSelection.Link(brand = LinkBrand.Link, linkExpressMode = LinkExpressMode.DISABLED))
    }

    @Test
    fun `On checkout with Link Express, should report success as expected`() = confirmationTest {
        val eventReporter = FakeEventReporter()

        createViewModel(
            args = ARGS_CUSTOMER_WITH_GOOGLEPAY,
            customer = EMPTY_CUSTOMER_STATE,
            linkState = LinkState(
                configuration = LINK_CONFIG,
                loginState = LinkState.LoginState.LoggedIn,
                signupMode = null
            ),
            linkConfigurationCoordinator = FakeLinkConfigurationCoordinator(),
            eventReporter = eventReporter,
        )

        val arguments = startTurbine.awaitItem()

        assertThat(arguments.confirmationOption).isEqualTo(
            LinkConfirmationOption(
                linkExpressMode = LinkExpressMode.ENABLED_NO_WEB_FALLBACK,
                configuration = LINK_CONFIG,
            )
        )

        confirmationState.value = ConfirmationHandler.State.Complete(
            ConfirmationHandler.Result.Succeeded(
                intent = PaymentIntentFixtures.PI_SUCCEEDED,
            )
        )

        val paymentSuccessCall = eventReporter.paymentSuccessCalls.awaitItem()

        assertThat(paymentSuccessCall.paymentSelection)
            .isEqualTo(
                PaymentSelection.Link(
                    brand = LinkBrand.Link,
                    linkExpressMode = LinkExpressMode.ENABLED_NO_WEB_FALLBACK,
                )
            )
    }

    @Test
    fun `On checkout with Link Express, should report failure as expected`() = confirmationTest {
        val eventReporter = FakeEventReporter()

        createViewModel(
            args = ARGS_CUSTOMER_WITH_GOOGLEPAY,
            customer = EMPTY_CUSTOMER_STATE,
            linkState = LinkState(
                configuration = LINK_CONFIG,
                loginState = LinkState.LoginState.LoggedIn,
                signupMode = null
            ),
            linkConfigurationCoordinator = FakeLinkConfigurationCoordinator(),
            eventReporter = eventReporter,
        )

        val arguments = startTurbine.awaitItem()

        assertThat(arguments.confirmationOption).isEqualTo(
            LinkConfirmationOption(
                linkExpressMode = LinkExpressMode.ENABLED_NO_WEB_FALLBACK,
                configuration = LINK_CONFIG,
            )
        )

        confirmationState.value = ConfirmationHandler.State.Complete(
            ConfirmationHandler.Result.Failed(
                cause = IllegalStateException("This failed!"),
                message = "This failed".resolvableString,
                type = ConfirmationHandler.Result.Failed.ErrorType.Transaction(
                    analyticsValue = "googlePay_10",
                    errorCode = "10",
                ),
            )
        )

        val paymentFailureCall = eventReporter.paymentFailureCalls.awaitItem()

        assertThat(paymentFailureCall.paymentSelection)
            .isEqualTo(
                PaymentSelection.Link(
                    brand = LinkBrand.Link,
                    linkExpressMode = LinkExpressMode.ENABLED_NO_WEB_FALLBACK,
                )
            )
    }

    @Test
    fun `Can complete payment after switching to another LPM from card selection with inline Link signup state`() =
        confirmationTest {
            val signupMode = LinkSignupMode.InsteadOfSaveForFutureUse
            val viewModel = createViewModel(
                customer = EMPTY_CUSTOMER_STATE,
                stripeIntent = PAYMENT_INTENT.copy(
                    paymentMethodTypes = listOf("card", "link", "bancontact")
                ),
                linkState = LinkState(LINK_CONFIG, LinkState.LoginState.LoggedOut, signupMode),
            )

            viewModel.primaryButtonUiState.test {
                assertThat(awaitItem()?.enabled).isFalse()

                val linkInlineHandler = LinkInlineHandler.create()
                val formHelper = BaseSheetFormHelperFactory(viewModel).create(
                    coroutineScope = viewModel.viewModelScope,
                    paymentMethodMetadata = requireNotNull(viewModel.paymentMethodMetadata.value),
                    linkInlineHandler = linkInlineHandler,
                    shouldCreateAutomaticallyLaunchedCardScanFormDataHelper = false,
                )

                formHelper.onFormFieldValuesChanged(
                    formValues = FormFieldValues(
                        fieldValuePairs = mapOf(
                            FormFieldId.CardBrand to FormFieldEntry(CardBrand.Visa.code, true),
                        ),
                        userRequestedReuse = PaymentSelection.CustomerRequestedSave.NoRequest,
                    ),
                    selectedPaymentMethodCode = "card",
                )

                val buyButton = awaitItem()

                assertThat(buyButton?.enabled).isTrue()

                linkInlineHandler.onStateUpdated(
                    InlineSignupViewState.create(
                        signupMode = signupMode,
                        config = LINK_CONFIG,
                    ).copy(
                        isExpanded = true,
                        userInput = UserInput.SignUp(
                            name = "John Doe",
                            email = "johndoe@email.com",
                            phone = "+15555555555",
                            consentAction = SignUpConsentAction.CheckboxWithPrefilledEmailAndPhone,
                            country = "US",
                        )
                    )
                )

                expectNoEvents()

                formHelper.onFormFieldValuesChanged(
                    formValues = FormFieldValues(
                        fieldValuePairs = mapOf(
                            FormFieldId.Country to FormFieldEntry("CA", true),
                        ),
                        userRequestedReuse = PaymentSelection.CustomerRequestedSave.NoRequest,
                    ),
                    selectedPaymentMethodCode = "bancontact",
                )

                buyButton?.onClick?.invoke()

                val arguments = startTurbine.awaitItem()

                assertThat(arguments.confirmationOption).isInstanceOf<PaymentMethodConfirmationOption.New>()

                val newConfirmationOption = arguments.confirmationOption.asNew()

                assertThat(newConfirmationOption.shouldSave).isFalse()

                confirmationState.value = ConfirmationHandler.State.Confirming(arguments.confirmationOption)

                assertThat(awaitItem()?.enabled).isFalse()
            }
        }

    @Test
    fun `Returns payment success when confirm state is restored if result is returned before state loads`() =
        testConfirmationStateRestorationAfterPaymentSuccess(loadStateBeforePaymentResult = false)

    @Test
    fun `Returns payment success after process death if state is loaded before result is returned`() =
        testConfirmationStateRestorationAfterPaymentSuccess(loadStateBeforePaymentResult = true)

    @Test
    fun `Returns payment success after process death if result is lost but payment succeeded`() =
        testLoadingFinishedIntentAfterLostResult(
            stripeIntent = PaymentIntentFactory.create(status = StripeIntent.Status.Succeeded),
            validationError = PaymentIntentInTerminalState(StripeIntent.Status.Succeeded),
            expectedResult = PaymentSheetResult.Completed(),
        )

    @Test
    fun `Returns payment success after process death if result is lost but payment requires capture`() =
        testLoadingFinishedIntentAfterLostResult(
            stripeIntent = PaymentIntentFactory.create(status = StripeIntent.Status.RequiresCapture),
            validationError = PaymentIntentInTerminalState(StripeIntent.Status.RequiresCapture),
            expectedResult = PaymentSheetResult.Completed(),
        )

    @Test
    fun `Returns success after process death if result is lost but setup succeeded`() =
        testLoadingFinishedIntentAfterLostResult(
            stripeIntent = SetupIntentFixtures.SI_SUCCEEDED,
            validationError = SetupIntentInTerminalState(StripeIntent.Status.Succeeded),
            expectedResult = PaymentSheetResult.Completed(),
        )

    @Test
    fun `Returns payment success after process death if status check failed but payment succeeded`() {
        val connectionError = APIConnectionException()

        testLoadingFinishedIntentAfterLostResult(
            confirmationResult = ConfirmationHandler.Result.Failed(
                cause = connectionError,
                message = connectionError.stripeErrorMessage(),
                type = ConfirmationHandler.Result.Failed.ErrorType.Transaction(),
            ),
            stripeIntent = PaymentIntentFactory.create(status = StripeIntent.Status.Succeeded),
            validationError = PaymentIntentInTerminalState(StripeIntent.Status.Succeeded),
            expectedResult = PaymentSheetResult.Completed(),
        )
    }

    @Test
    fun `Returns failure after process death if result is lost and payment was canceled`() {
        val validationError = PaymentIntentInTerminalState(StripeIntent.Status.Canceled)

        testLoadingFinishedIntentAfterLostResult(
            stripeIntent = PaymentIntentFactory.create(status = StripeIntent.Status.Canceled),
            validationError = validationError,
            expectedResult = PaymentSheetResult.Failed(validationError),
        )
    }

    @Test
    fun `Returns failure if payment already succeeded and there was no process death`() {
        val validationError = PaymentIntentInTerminalState(StripeIntent.Status.Succeeded)

        testLoadingFinishedIntentAfterLostResult(
            hasReloadedFromProcessDeath = false,
            stripeIntent = PaymentIntentFactory.create(status = StripeIntent.Status.Succeeded),
            validationError = validationError,
            expectedResult = PaymentSheetResult.Failed(validationError),
        )
    }

    @Test
    fun `on initial navigation to AddPaymentMethod screen, should report form shown event`() = runTest {
        createViewModel(
            isGooglePayReady = true,
            stripeIntent = SETUP_INTENT,
            customer = EMPTY_CUSTOMER_STATE,
        )

        verify(eventReporter).onPaymentMethodFormShown("card")
    }

    @Test
    fun `on navigate to AddPaymentMethod screen, should report form shown event`() = runTest {
        val viewModel = createViewModel(
            args = ARGS_CUSTOMER_WITH_GOOGLEPAY_SETUP,
            isGooglePayReady = true,
            stripeIntent = SETUP_INTENT,
        )

        viewModel.transitionToAddPaymentScreen()

        verify(eventReporter).onPaymentMethodFormShown("card")
    }

    @Test
    fun `on leaving form and returning, should report form shown event on each navigation event`() = runTest {
        val viewModel = createViewModel(
            args = ARGS_CUSTOMER_WITH_GOOGLEPAY_SETUP,
            isGooglePayReady = true,
            stripeIntent = SETUP_INTENT,
        )

        viewModel.transitionToAddPaymentScreen()
        viewModel.handleBackPressed()
        viewModel.transitionToAddPaymentScreen()

        verify(eventReporter, times(2)).onPaymentMethodFormShown("card")
    }

    @Test
    fun `on 'modifyPaymentMethod' with no customer available, should not attempt update`() = runTest {
        val savedPaymentMethodRepository = FakeSavedPaymentMethodRepository()

        val viewModel = createViewModel(
            customer = null,
            savedPaymentMethodRepository = savedPaymentMethodRepository,
        )

        viewModel.navigationHandler.currentScreen.test {
            awaitItem()

            viewModel.savedPaymentMethodMutator.updatePaymentMethod(
                CARD_WITH_NETWORKS_PAYMENT_METHOD.toDisplayableSavedPaymentMethod()
            )

            val currentScreen = awaitItem()

            assertThat(currentScreen).isInstanceOf<PaymentSheetScreen.UpdatePaymentMethod>()

            if (currentScreen is PaymentSheetScreen.UpdatePaymentMethod) {
                val interactor = currentScreen.interactor
                interactor.cardParamsUpdateAction(CardBrand.Visa)

                savedPaymentMethodRepository.validate()
            }
        }
    }

    @Test
    fun `When a CardBrandChoice is disabled, label should be appended with (not accepted)`() {
        // Create a disabled CardBrandChoice
        val choice = CardBrandChoice(
            brand = CardBrand.Visa,
            enabled = false
        )

        val resolvedLabel = choice.label.resolve(ApplicationProvider.getApplicationContext())
        // Verify "(not accepted)" is appended to the display label
        assertThat(resolvedLabel).contains("(not accepted)")
    }

    @Test
    fun `isCvcRecollectionEnabled returns paymentMethodOptionsJsonString value or false if null`() = runTest {
        val viewModel = createViewModel()

        cvcRecollectionHandler.cvcRecollectionEnabled = false
        assertThat(viewModel.isCvcRecollectionEnabled()).isFalse()

        cvcRecollectionHandler.cvcRecollectionEnabled = true
        assertThat(viewModel.isCvcRecollectionEnabled()).isTrue()
    }

    @Test
    fun `CurrentScreen is SelectSavedPaymentMethods with correct CVC Recollection State`() = runTest {
        val stripeIntent = PaymentIntentFactory.create(
            paymentMethodOptionsJsonString = getPaymentMethodOptionJsonStringWithCvcRecollectionValue(true)
        )
        cvcRecollectionHandler.cvcRecollectionEnabled = true
        val viewModel = createViewModel(
            customer = EMPTY_CUSTOMER_STATE.copy(
                paymentMethods = listOf(CARD_PAYMENT_METHOD)
            ),
            stripeIntent = stripeIntent
        )
        viewModel.navigationHandler.currentScreen.test {
            val screen = awaitItem()
            assertThat(screen).isInstanceOf<SelectSavedPaymentMethods>()
            assertThat(
                (screen as SelectSavedPaymentMethods).cvcRecollectionState
            ).isInstanceOf<SelectSavedPaymentMethods.CvcRecollectionState.Required>()
        }
    }

    @Test
    fun `getCvcRecollectionState returns correct state for complete flow`() = runTest {
        var stripeIntent = PaymentIntentFactory.create(
            paymentMethodOptionsJsonString = getPaymentMethodOptionJsonStringWithCvcRecollectionValue(true)
        )
        var viewModel = createViewModel(
            stripeIntent = stripeIntent
        )

        cvcRecollectionHandler.cvcRecollectionEnabled = true

        assertThat(viewModel.getCvcRecollectionState())
            .isInstanceOf<SelectSavedPaymentMethods.CvcRecollectionState.Required>()

        stripeIntent = PaymentIntentFactory.create(
            paymentMethodOptionsJsonString = getPaymentMethodOptionJsonStringWithCvcRecollectionValue(false)
        )
        viewModel = createViewModel(
            stripeIntent = stripeIntent
        )

        cvcRecollectionHandler.cvcRecollectionEnabled = false

        assertThat(viewModel.getCvcRecollectionState())
            .isInstanceOf<SelectSavedPaymentMethods.CvcRecollectionState.NotRequired>()
    }

    @Test
    fun `On confirm with existing payment method, calls confirm with expected parameters`() = confirmationTest {
        val initializationMode = InitializationMode.PaymentIntent(clientSecret = "pi_123")
        val intent = PaymentIntentFixtures.PI_REQUIRES_PAYMENT_METHOD
        val viewModel = createViewModel(
            args = ARGS_CUSTOMER_WITH_GOOGLEPAY.copy(
                initializationMode = initializationMode,
            ),
            stripeIntent = intent,
        )

        val paymentSelection = PaymentSelection.Saved(CARD_PAYMENT_METHOD)
        viewModel.updateSelection(paymentSelection)
        viewModel.checkout()

        val arguments = startTurbine.awaitItem()

        assertThat(arguments.confirmationOption).isEqualTo(
            PaymentMethodConfirmationOption.Saved(
                shippingInformation = null,
                paymentMethod = CARD_PAYMENT_METHOD,
                optionsParams = null,
                originatedFromWallet = false,
            )
        )
    }

    @Test
    fun `getCvcRecollectionState returns correct state for deferred flow`() = runTest {
        cvcRecollectionHandler.cvcRecollectionEnabled = false
        val viewModel = createViewModel(args = ARGS_DEFERRED_INTENT)

        assertThat(viewModel.getCvcRecollectionState())
            .isInstanceOf<SelectSavedPaymentMethods.CvcRecollectionState.NotRequired>()

        cvcRecollectionHandler.cvcRecollectionEnabled = true

        assertThat(viewModel.getCvcRecollectionState())
            .isInstanceOf<SelectSavedPaymentMethods.CvcRecollectionState.Required>()

        cvcRecollectionHandler.cvcRecollectionEnabled = false

        assertThat(viewModel.getCvcRecollectionState())
            .isInstanceOf<SelectSavedPaymentMethods.CvcRecollectionState.NotRequired>()
    }

    @Test
    fun `requiresCvcRecollection should return correct value`() {
        var viewModel = createViewModel(
            args = ARGS_CUSTOMER_WITH_GOOGLEPAY.copy(
                config = ARGS_CUSTOMER_WITH_GOOGLEPAY.config.newBuilder()
                    .paymentMethodLayout(PaymentSheet.PaymentMethodLayout.Vertical)
                    .build()
            )
        )

        val savedSelection = PaymentSelection.Saved(CARD_PAYMENT_METHOD)

        cvcRecollectionHandler.requiresCVCRecollection = true
        assertThat(viewModel.shouldLaunchCvcRecollectionScreen(savedSelection)).isTrue()
        assertThat(viewModel.shouldAttachCvc(savedSelection)).isFalse()

        viewModel.checkout()
        assertThat(viewModel.shouldLaunchCvcRecollectionScreen(savedSelection)).isFalse()
        assertThat(viewModel.shouldAttachCvc(savedSelection)).isFalse()

        cvcRecollectionHandler.requiresCVCRecollection = false
        assertThat(viewModel.shouldAttachCvc(savedSelection)).isFalse()
        assertThat(viewModel.shouldLaunchCvcRecollectionScreen(savedSelection)).isFalse()

        viewModel = createViewModel()

        cvcRecollectionHandler.requiresCVCRecollection = true
        assertThat(viewModel.shouldLaunchCvcRecollectionScreen(savedSelection)).isFalse()
        assertThat(viewModel.shouldAttachCvc(savedSelection)).isTrue()

        cvcRecollectionHandler.requiresCVCRecollection = false
        assertThat(viewModel.shouldAttachCvc(savedSelection)).isFalse()
        assertThat(viewModel.shouldLaunchCvcRecollectionScreen(savedSelection)).isFalse()
    }

    @Test
    fun `CvcRecollection screen should be displayed on checkout when required in vertical mode`() = runTest {
        val viewModel = createViewModel(
            args = ARGS_CUSTOMER_WITH_GOOGLEPAY.copy(
                config = ARGS_CUSTOMER_WITH_GOOGLEPAY.config.newBuilder()
                    .paymentMethodLayout(PaymentSheet.PaymentMethodLayout.Vertical)
                    .build()
            ),
        )

        cvcRecollectionHandler.requiresCVCRecollection = true
        cvcRecollectionHandler.cvcRecollectionEnabled = true
        viewModel.checkout()

        viewModel.navigationHandler.currentScreen.test {
            val screen = awaitItem()
            assertThat(screen).isInstanceOf<PaymentSheetScreen.CvcRecollection>()
        }
    }

    @Test
    fun `CvcRecollection state update should update payment selection`() = runTest {
        val cvcRecollectionInteractor = FakeCvcRecollectionInteractor()
        val viewModel = createViewModel(
            args = ARGS_CUSTOMER_WITH_GOOGLEPAY.copy(
                config = ARGS_CUSTOMER_WITH_GOOGLEPAY.config.newBuilder()
                    .paymentMethodLayout(PaymentSheet.PaymentMethodLayout.Vertical)
                    .build()
            ),
            cvcRecollectionInteractor = cvcRecollectionInteractor
        )

        cvcRecollectionHandler.requiresCVCRecollection = true
        cvcRecollectionHandler.cvcRecollectionEnabled = true
        viewModel.checkout()

        viewModel.selection.test {
            awaitItem()

            cvcRecollectionInteractor.updateCompletionState(CvcCompletionState.Completed("444"))
            assertThat(selectionCvc(awaitItem())).isEqualTo("444")

            cvcRecollectionInteractor.updateCompletionState(CvcCompletionState.Incomplete)
            assertThat(selectionCvc(awaitItem())).isEqualTo("")
        }
    }

    @Test
    fun `CvcRecollection screen should not be displayed on checkout when required but in horizontal mode`() = runTest {
        val viewModel = createViewModel(
            args = ARGS_CUSTOMER_WITH_GOOGLEPAY
        )

        cvcRecollectionHandler.requiresCVCRecollection = true
        cvcRecollectionHandler.cvcRecollectionEnabled = true
        viewModel.checkout()

        viewModel.navigationHandler.currentScreen.test {
            val screen = awaitItem()
            assertThat(screen).isInstanceOf<SelectSavedPaymentMethods>()
        }
    }

    @Test
    fun `CvcRecollection screen should not be displayed on checkout when not required in vertical mode`() = runTest {
        val viewModel = createViewModel(
            args = ARGS_CUSTOMER_WITH_GOOGLEPAY.copy(
                config = ARGS_CUSTOMER_WITH_GOOGLEPAY.config.newBuilder()
                    .paymentMethodLayout(PaymentSheet.PaymentMethodLayout.Vertical)
                    .build()
            ),
        )

        cvcRecollectionHandler.requiresCVCRecollection = false
        cvcRecollectionHandler.cvcRecollectionEnabled = true
        viewModel.checkout()

        viewModel.navigationHandler.currentScreen.test {
            val screen = awaitItem()
            assertThat(screen).isInstanceOf<PaymentSheetScreen.VerticalMode>()
        }
    }

    @Test
    fun `On register for activity result, should register confirmation handler`() =
        confirmationTest {
            DummyActivityResultCaller.test {
                FakeTapToAddHelper.Factory.test {
                    val lifecycleOwner = TestLifecycleOwner()
                    val viewModel = createViewModel(
                        tapToAddHelperFactory = tapToAddHelperFactory,
                    )

                    viewModel.registerForActivityResult(
                        activityResultCaller = activityResultCaller,
                        lifecycleOwner = lifecycleOwner,
                    )

                    val confirmationRegisterCall = registerTurbine.awaitItem()

                    assertThat(confirmationRegisterCall.activityResultCaller)
                        .isEqualTo(activityResultCaller)
                    assertThat(confirmationRegisterCall.lifecycleOwner).isEqualTo(lifecycleOwner)

                    val createCall = createCalls.awaitItem()

                    assertThat(createCall.tapToAddMode).isEqualTo(TapToAddMode.Complete)
                    assertThat(createCall.coroutineScope).isEqualTo(viewModel.viewModelScope)
                }
            }
        }

    @Test
    fun `bootstrappable is bootstrapped after payment sheet is loaded`() = runTest {
        val bootstrappable = FakeBootstrappable()
        val viewModel = createViewModel(
            paymentElementLoader = FakePaymentElementLoader(
                stripeIntent = PAYMENT_INTENT,
            ),
            bootstrappable = bootstrappable,
        )

        val bootstrappedMetadata = bootstrappable.bootstrapCalls.awaitItem()
        viewModel.paymentMethodMetadata.test {
            val paymentMethodMetadata = awaitItem()
            assertThat(paymentMethodMetadata).isEqualTo(bootstrappedMetadata)
        }
        bootstrappable.ensureAllEventsConsumed()
    }

    @Test
    fun `Tap to add helper is created with mode complete`() = runTest {
        FakeTapToAddHelper.Factory.test {
            createViewModel(
                tapToAddHelperFactory = tapToAddHelperFactory,
            )

            val createCall = createCalls.awaitItem()
            assertThat(createCall.tapToAddMode).isEqualTo(TapToAddMode.Complete)
        }
    }

    @Test
    fun `When tap to add result is Complete, activity completes with completed status`() = runTest {
        FakeTapToAddHelper.Factory.test {
            val viewModel = createViewModel(
                tapToAddHelperFactory = tapToAddHelperFactory,
            )

            createCalls.awaitItem()

            viewModel.paymentSheetResult.test {
                tapToAddHelperFactory.getCreatedHelper()?.emitNextStep(
                    TapToAddNextStep.Complete
                )

                val result = awaitItem()
                assertThat(result).isInstanceOf<PaymentSheetResult.Completed>()
            }
        }
    }

    @Test
    fun `When tap to add result is Continue, error is reported`() = runTest {
        val errorReporter = FakeErrorReporter()

        FakeTapToAddHelper.Factory.test {
            createViewModel(
                tapToAddHelperFactory = tapToAddHelperFactory,
                errorReporter = errorReporter,
            )

            createCalls.awaitItem()

            tapToAddHelperFactory.getCreatedHelper()?.emitNextStep(
                TapToAddNextStep.Continue(
                    PaymentSelection.Saved(CARD_PAYMENT_METHOD)
                )
            )

            assertThat(errorReporter.getLoggedErrors()).containsExactly(
                ErrorReporter.UnexpectedErrorEvent.TAP_TO_ADD_PAYMENT_SHEET_RECEIVED_CONTINUE_RESULT.eventName
            )
        }
    }

    @Test
    fun `When tap to add next step is confirm spm, screens are updated`() = runTest {
        val expectedPaymentSelection = PaymentSelection.Saved(CARD_PAYMENT_METHOD)
        val customerStateHolder = FakeCustomerStateHolder()

        FakeTapToAddHelper.Factory.test {
            val viewModel = createViewModel(
                tapToAddHelperFactory = tapToAddHelperFactory,
                customerStateHolder = customerStateHolder,
            )

            createCalls.awaitItem()

            viewModel.navigationHandler.currentScreen.test {
                awaitItem()

                tapToAddHelperFactory.getCreatedHelper()?.emitNextStep(
                    TapToAddNextStep.ConfirmSavedPaymentMethod(
                        expectedPaymentSelection
                    )
                )

                assertThat(awaitItem()).isInstanceOf<PaymentSheetScreen.SavedPaymentMethodConfirm>()
            }
        }
    }

    @Test
    fun `When tap to add result is is show spm, screens are updated`() = runTest {
        FakeTapToAddHelper.Factory.test {
            val viewModel = createViewModel(
                tapToAddHelperFactory = tapToAddHelperFactory,
            )

            createCalls.awaitItem()

            viewModel.navigationHandler.currentScreen.test {
                awaitItem()

                tapToAddHelperFactory.getCreatedHelper()?.emitNextStep(
                    TapToAddNextStep.ShowSavedPaymentMethods(
                        PaymentSelection.Saved(
                            CARD_PAYMENT_METHOD
                        )
                    )
                )

                assertThat(awaitItem()).isInstanceOf<SelectSavedPaymentMethods>()
            }
        }
    }

    @Test
    fun `reportBillingAddressCompleted fires on successful payment with new card`() = confirmationTest {
        val eventReporter = FakeEventReporter()
        val viewModel = createViewModel(eventReporter = eventReporter)

        viewModel.updateSelection(CARD_PAYMENT_SELECTION)
        viewModel.checkout()

        assertThat(startTurbine.awaitItem()).isNotNull()

        confirmationState.value = ConfirmationHandler.State.Complete(
            ConfirmationHandler.Result.Succeeded(intent = PAYMENT_INTENT)
        )

        val call = eventReporter.billingAddressCompletedCalls.awaitItem()
        assertThat(call.addressCountryCode).isEqualTo("US")
        assertThat(call.autocompleteResultSelected).isFalse()
        assertThat(call.editDistance).isNull()
    }

    @Test
    fun `reportBillingAddressCompleted does not fire for saved payment methods`() = confirmationTest {
        val eventReporter = FakeEventReporter()
        val viewModel = createViewModel(eventReporter = eventReporter)

        viewModel.updateSelection(PaymentSelection.Saved(CARD_PAYMENT_METHOD))
        viewModel.checkout()

        assertThat(startTurbine.awaitItem()).isNotNull()

        confirmationState.value = ConfirmationHandler.State.Complete(
            ConfirmationHandler.Result.Succeeded(intent = PAYMENT_INTENT)
        )

        eventReporter.billingAddressCompletedCalls.ensureAllEventsConsumed()
    }

    @Test
    fun `reportBillingAddressCompleted uses SavedStateHandle fallback after process death`() =
        confirmationTest(
            hasReloadedFromProcessDeath = true,
            emitNullResults = false,
        ) {
            val eventReporter = FakeEventReporter()
            val savedStateHandle = SavedStateHandle(
                mapOf(
                    "IN_PROGRESS_PAYMENT_SELECTION" to CARD_PAYMENT_SELECTION,
                    "BILLING_AUTOCOMPLETE_USED" to true,
                    "BILLING_AUTOCOMPLETE_EDIT_DISTANCE" to 3,
                )
            )
            val stripeIntent = PaymentIntentFactory.create(
                status = StripeIntent.Status.Succeeded
            )
            val paymentSheetLoader = RelayingPaymentElementLoader()
            val viewModel = createViewModel(
                eventReporter = eventReporter,
                savedStateHandle = savedStateHandle,
                stripeIntent = stripeIntent,
                paymentElementLoader = paymentSheetLoader,
            )

            viewModel.paymentSheetResult.test {
                paymentSheetLoader.enqueueSuccess(stripeIntent = stripeIntent)

                awaitResultTurbine.add(
                    ConfirmationHandler.Result.Succeeded(intent = stripeIntent)
                )

                assertThat(awaitItem()).isEqualTo(PaymentSheetResult.Completed())
            }

            val call = eventReporter.billingAddressCompletedCalls.awaitItem()
            assertThat(call.addressCountryCode).isEqualTo("US")
            assertThat(call.autocompleteResultSelected).isTrue()
            assertThat(call.editDistance).isEqualTo(3)
        }

    private fun testConfirmationStateRestorationAfterPaymentSuccess(
        loadStateBeforePaymentResult: Boolean
    ) = confirmationTest(
        hasReloadedFromProcessDeath = true,
        emitNullResults = false,
    ) {
        val stripeIntent = PaymentIntentFactory.create(status = StripeIntent.Status.Succeeded)

        val paymentSheetLoader = RelayingPaymentElementLoader()

        val viewModel = createViewModel(
            stripeIntent = stripeIntent,
            paymentElementLoader = paymentSheetLoader,
        )

        fun loadState() {
            paymentSheetLoader.enqueueSuccess(
                stripeIntent = stripeIntent,
                validationError = PaymentIntentInTerminalState(StripeIntent.Status.Succeeded),
            )
        }

        fun emitPaymentResult() {
            awaitResultTurbine.add(
                ConfirmationHandler.Result.Succeeded(
                    intent = stripeIntent,
                )
            )
        }

        viewModel.paymentSheetResult.test {
            expectNoEvents()

            if (loadStateBeforePaymentResult) {
                loadState()
            } else {
                emitPaymentResult()
            }

            expectNoEvents()

            if (loadStateBeforePaymentResult) {
                emitPaymentResult()
            } else {
                loadState()
            }

            assertThat(awaitItem()).isEqualTo(PaymentSheetResult.Completed())
        }
    }

    private fun testLoadingFinishedIntentAfterLostResult(
        stripeIntent: StripeIntent,
        validationError: PaymentSheetLoadingException,
        expectedResult: PaymentSheetResult,
        hasReloadedFromProcessDeath: Boolean = true,
        confirmationResult: ConfirmationHandler.Result = ConfirmationHandler.Result.Canceled(
            action = ConfirmationHandler.Result.Canceled.Action.None,
        ),
    ) = confirmationTest(
        hasReloadedFromProcessDeath = hasReloadedFromProcessDeath,
        emitNullResults = false,
    ) {
        val paymentSheetLoader = RelayingPaymentElementLoader()

        val viewModel = createViewModel(
            stripeIntent = stripeIntent,
            paymentElementLoader = paymentSheetLoader,
        )

        viewModel.paymentSheetResult.test {
            awaitResultTurbine.add(confirmationResult)
            paymentSheetLoader.enqueueSuccess(
                stripeIntent = stripeIntent,
                validationError = validationError,
            )

            assertThat(awaitItem()).isEqualTo(expectedResult)
        }
    }

    private fun FakeConfirmationHandler.Scenario.createViewModel(
        args: PaymentSheetContract.Args = ARGS_CUSTOMER_WITH_GOOGLEPAY,
        stripeIntent: StripeIntent = PAYMENT_INTENT,
        customer: CustomerState? = EMPTY_CUSTOMER_STATE.copy(paymentMethods = PAYMENT_METHODS),
        linkConfigurationCoordinator: LinkConfigurationCoordinator =
            this@PaymentSheetViewModelTest.linkConfigurationCoordinator,
        savedPaymentMethodRepository: SavedPaymentMethodRepository =
            FakeSavedPaymentMethodRepository(customer?.paymentMethods ?: emptyList()),
        shouldFailLoad: Boolean = false,
        linkState: LinkState? = null,
        isGooglePayReady: Boolean = false,
        delay: Duration = Duration.ZERO,
        initialPaymentSelection: PaymentSelection? =
            customer?.paymentMethods?.firstOrNull()?.let { PaymentSelection.Saved(it) },
        validationError: PaymentSheetLoadingException? = null,
        savedStateHandle: SavedStateHandle = SavedStateHandle(),
        passiveCaptchaParams: PassiveCaptchaParams? = null,
        clientAttributionMetadata: ClientAttributionMetadata? = null,
        shippingDetails: AddressDetails? = null,
        paymentElementLoader: PaymentElementLoader = FakePaymentElementLoader(
            stripeIntent = stripeIntent,
            shouldFail = shouldFailLoad,
            linkState = linkState,
            customer = customer,
            delay = delay,
            isGooglePayAvailable = isGooglePayReady,
            paymentSelection = initialPaymentSelection,
            validationError = validationError,
            passiveCaptchaParams = passiveCaptchaParams,
            clientAttributionMetadata = clientAttributionMetadata,
            shippingDetails = shippingDetails,
        ),
        errorReporter: ErrorReporter = FakeErrorReporter(),
        eventReporter: EventReporter = this@PaymentSheetViewModelTest.eventReporter,
        cvcRecollectionHandler: CvcRecollectionHandler = this@PaymentSheetViewModelTest.cvcRecollectionHandler,
        cvcRecollectionInteractor: FakeCvcRecollectionInteractor = FakeCvcRecollectionInteractor(),
        tapToAddHelperFactory: TapToAddHelper.Factory = FakeTapToAddHelper.Factory.noOp(),
        customerStateHolder: CustomerStateHolder? = null,
    ): PaymentSheetViewModel {
        return createViewModel(
            args = args,
            stripeIntent = stripeIntent,
            customer = customer,
            linkConfigurationCoordinator = linkConfigurationCoordinator,
            savedPaymentMethodRepository = savedPaymentMethodRepository,
            shouldFailLoad = shouldFailLoad,
            linkState = linkState,
            isGooglePayReady = isGooglePayReady,
            delay = delay,
            initialPaymentSelection = initialPaymentSelection,
            validationError = validationError,
            savedStateHandle = savedStateHandle,
            paymentElementLoader = paymentElementLoader,
            errorReporter = errorReporter,
            eventReporter = eventReporter,
            cvcRecollectionHandler = cvcRecollectionHandler,
            cvcRecollectionInteractor = cvcRecollectionInteractor,
            confirmationHandlerFactory = { handler },
            tapToAddHelperFactory = tapToAddHelperFactory,
            customerStateHolder = customerStateHolder,
        )
    }

    private fun createViewModel(
        args: PaymentSheetContract.Args = ARGS_CUSTOMER_WITH_GOOGLEPAY,
        stripeIntent: StripeIntent = PAYMENT_INTENT,
        customer: CustomerState? = EMPTY_CUSTOMER_STATE.copy(paymentMethods = PAYMENT_METHODS),
        linkConfigurationCoordinator: LinkConfigurationCoordinator = this.linkConfigurationCoordinator,
        savedPaymentMethodRepository: SavedPaymentMethodRepository = FakeSavedPaymentMethodRepository(
            customer?.paymentMethods ?: emptyList()
        ),
        shouldFailLoad: Boolean = false,
        linkState: LinkState? = null,
        isGooglePayReady: Boolean = false,
        delay: Duration = Duration.ZERO,
        initialPaymentSelection: PaymentSelection? =
            customer?.paymentMethods?.firstOrNull()?.let { PaymentSelection.Saved(it) },
        validationError: PaymentSheetLoadingException? = null,
        savedStateHandle: SavedStateHandle = SavedStateHandle(),
        experimentsData: ElementsSession.ExperimentsData? = null,
        paymentElementLoader: PaymentElementLoader = FakePaymentElementLoader(
            stripeIntent = stripeIntent,
            shouldFail = shouldFailLoad,
            linkState = linkState,
            customer = customer,
            delay = delay,
            isGooglePayAvailable = isGooglePayReady,
            paymentSelection = initialPaymentSelection,
            validationError = validationError,
            experimentsData = experimentsData,
        ),
        errorReporter: ErrorReporter = FakeErrorReporter(),
        eventReporter: EventReporter = this.eventReporter,
        cvcRecollectionHandler: CvcRecollectionHandler = this.cvcRecollectionHandler,
        cvcRecollectionInteractor: FakeCvcRecollectionInteractor = FakeCvcRecollectionInteractor(),
        confirmationHandlerFactory: ConfirmationHandler.Factory? = null,
        tapToAddHelperFactory: TapToAddHelper.Factory = FakeTapToAddHelper.Factory.noOp(),
        customerStateHolder: CustomerStateHolder? = null,
        bootstrappable: Bootstrappable = FakeBootstrappable(),
    ): PaymentSheetViewModel {
        val resolvedConfirmationHandlerFactory = confirmationHandlerFactory ?: ConfirmationHandler.Factory {
            FakeConfirmationHandler().apply {
                awaitResultTurbine.add(null)
                awaitResultTurbine.add(null)
            }
        }
        val confirmationHandlerScope = coroutineScopeCleanupRule.track(
            CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
        )
        val confirmationHandler = resolvedConfirmationHandlerFactory.create(confirmationHandlerScope)
        val viewModel = TestViewModelFactory.create(
            linkConfigurationCoordinator = linkConfigurationCoordinator,
            savedStateHandle = savedStateHandle,
        ) { linkHandler, thisSavedStateHandle ->
            PaymentSheetViewModel(
                args = args,
                eventReporter = eventReporter,
                paymentElementLoader = paymentElementLoader,
                savedPaymentMethodRepository = savedPaymentMethodRepository,
                logger = Logger.noop(),
                workContext = testDispatcher,
                savedStateHandle = thisSavedStateHandle,
                linkHandler = linkHandler,
                confirmationHandler = confirmationHandler,
                cardAccountRangeRepositoryFactory = NullCardAccountRangeRepositoryFactory,
                errorReporter = errorReporter,
                cvcRecollectionHandler = cvcRecollectionHandler,
                cvcRecollectionInteractorFactory = object : CvcRecollectionInteractor.Factory {
                    override fun create(
                        args: Args,
                        processing: StateFlow<Boolean>,
                        coroutineScope: CoroutineScope,
                    ): CvcRecollectionInteractor {
                        return cvcRecollectionInteractor
                    }
                },
                tapToAddHelperFactory = tapToAddHelperFactory,
                isNfcScanningAvailable = FakeIsNfcScanningAvailable(result = false),
                mode = EventReporter.Mode.Complete,
                primaryButtonExperiment = FakePrimaryButtonExperiment(),
                customerStateHolderFactory = object : CustomerStateHolder.Factory {
                    override fun create(viewModel: BaseSheetViewModel): CustomerStateHolder {
                        return customerStateHolder ?: DefaultCustomerStateHolder.Factory.create(viewModel)
                    }
                },
                customViewModelScope = coroutineScopeCleanupRule.track(CoroutineScope(Dispatchers.Unconfined)),
                featuredInstitutionsHelper = FakeFeaturedInstitutionsHelper(),
                linkAccountHolder = LinkAccountHolder(thisSavedStateHandle),
                stripeAutocompleteRepository = FakeStripeAutocompleteRepository(),
                addressLauncherEventReporter = FakeAddressLauncherEventReporter(),
                bootstrappable = bootstrappable,
            )
        }
        return viewModelStoreRule.track(viewModel)
    }

    private fun FakeConfirmationHandler.Scenario.createLinkViewModel(): PaymentSheetViewModel {
        val linkConfigurationCoordinator = FakeLinkConfigurationCoordinator(
            attachNewCardToAccountResult = Result.success(LinkTestUtils.LINK_PASSTHROUGH_PAYMENT_DETAILS),
            accountStatus = AccountStatus.Verified(consentPresentation = null),
        )

        return createViewModel(
            linkConfigurationCoordinator = linkConfigurationCoordinator,
            confirmationHandlerFactory = {
                handler
            },
            linkState = LinkState(
                configuration = LinkTestUtils.createLinkConfiguration(),
                loginState = LinkState.LoginState.LoggedOut,
                signupMode = null,
            )
        )
    }

    private fun FakeConfirmationHandler.Scenario.createViewModelForDeferredIntent(
        args: PaymentSheetContract.Args = ARGS_CUSTOMER_WITH_GOOGLEPAY,
        paymentIntent: PaymentIntent = PAYMENT_INTENT,
    ): PaymentSheetViewModel {
        return createViewModelForDeferredIntent(
            args = args,
            paymentIntent = paymentIntent,
            confirmationHandlerFactory = { handler },
        )
    }

    private fun createViewModelForDeferredIntent(
        args: PaymentSheetContract.Args = ARGS_CUSTOMER_WITH_GOOGLEPAY,
        confirmationHandlerFactory: ConfirmationHandler.Factory? = null,
        paymentIntent: PaymentIntent = PAYMENT_INTENT,
    ): PaymentSheetViewModel {
        val deferredIntent = paymentIntent.copy(id = null, clientSecret = null)

        val intentConfig = PaymentSheet.IntentConfiguration(
            mode = PaymentSheet.IntentConfiguration.Mode.Payment(
                amount = 12345,
                currency = "usd",
                captureMethod = PaymentSheet.IntentConfiguration.CaptureMethod.Automatic,
            ),
        )

        return createViewModel(
            args = args.copy(initializationMode = InitializationMode.DeferredIntent(intentConfig.build())),
            confirmationHandlerFactory = confirmationHandlerFactory,
            stripeIntent = deferredIntent,
        )
    }

    private suspend fun testButtonTypeParsedToProperGooglePayButtonType(
        buttonType: PaymentSheet.GooglePayConfiguration.ButtonType,
        googlePayButtonType: GooglePayButtonType
    ) {
        val viewModel = createViewModel(
            isGooglePayReady = true,
            args = ARGS_CUSTOMER_WITH_GOOGLEPAY_SETUP.copy(
                config = ARGS_CUSTOMER_WITH_GOOGLEPAY_SETUP.config.newBuilder()
                    .googlePay(
                        ARGS_CUSTOMER_WITH_GOOGLEPAY_SETUP.googlePayConfig?.prefillCreate(
                            buttonType = buttonType,
                        )
                    )
                    .build()
            )
        )

        viewModel.walletsState.test {
            assertThat(awaitItem()?.googlePay(WalletLocation.HEADER)?.buttonType).isEqualTo(googlePayButtonType)
        }
    }

    private fun createCardPaymentSelectionWithLink(
        customerRequestedSave: PaymentSelection.CustomerRequestedSave,
        input: UserInput,
    ): PaymentSelection.New.Card {
        return PaymentSelection.New.Card(
            paymentMethodCreateParams = PaymentMethodCreateParamsFixtures.DEFAULT_CARD,
            brand = CardBrand.Visa,
            customerRequestedSave = customerRequestedSave,
            linkInput = input,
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

    private fun selectionCvc(selection: PaymentSelection?): String? {
        val saved = (selection as? PaymentSelection.Saved) ?: return null
        val card = (saved.paymentMethodOptionsParams as? PaymentMethodOptionsParams.Card) ?: return null
        return card.cvc
    }

    private fun assertRecoverableConfirmationFailure(
        type: ConfirmationHandler.Result.Failed.ErrorType,
    ) = confirmationTest {
        val eventReporter = FakeEventReporter()
        val viewModel = createViewModel(eventReporter = eventReporter)
        val message = "Unable to confirm payment".resolvableString

        eventReporter.showExistingPaymentOptionsCalls.awaitItem()
        viewModel.updateSelection(PaymentSelection.Saved(CARD_PAYMENT_METHOD))
        viewModel.checkout()
        val arguments = startTurbine.awaitItem()

        viewModel.paymentSheetResult.test {
            viewModel.viewState.test {
                assertThat(awaitItem()).isEqualTo(PaymentSheetViewState.Reset())
                confirmationState.value = ConfirmationHandler.State.Confirming(arguments.confirmationOption)
                assertThat(awaitItem()).isEqualTo(PaymentSheetViewState.StartProcessing)

                confirmationState.value = ConfirmationHandler.State.Complete(
                    ConfirmationHandler.Result.Failed(
                        cause = IllegalStateException("Confirmation error"),
                        message = message,
                        type = type,
                    )
                )

                assertThat(awaitItem()).isEqualTo(PaymentSheetViewState.Reset(UserErrorMessage(message)))
            }
            expectNoEvents()
        }

        eventReporter.paymentFailureCalls.expectNoEvents()
        eventReporter.validate()
    }

    private fun confirmationTest(
        hasReloadedFromProcessDeath: Boolean = false,
        emitNullResults: Boolean = true,
        block: suspend FakeConfirmationHandler.Scenario.(scope: TestScope) -> Unit,
    ) = runTest {
        FakeConfirmationHandler.test(
            hasReloadedFromProcessDeath = hasReloadedFromProcessDeath,
            initialState = ConfirmationHandler.State.Idle,
        ) {
            if (emitNullResults) {
                awaitResultTurbine.add(null)
                awaitResultTurbine.add(null)
            }

            block(this@runTest)
        }
    }

    private fun getPaymentMethodOptionJsonStringWithCvcRecollectionValue(enabled: Boolean): String {
        return "{\"card\":{\"require_cvc_recollection\":$enabled}}"
    }

    private val BaseSheetViewModel.supportedPaymentMethodTypes: List<String>
        get() = paymentMethodMetadata.value?.let(PaymentMethodsResolver::create)?.supportedTypes.orEmpty()

    private companion object {
        private val ARGS_CUSTOMER_WITH_GOOGLEPAY_SETUP =
            PaymentSheetFixtures.ARGS_CUSTOMER_WITH_GOOGLEPAY_SETUP
        private val ARGS_CUSTOMER_WITH_GOOGLEPAY = PaymentSheetFixtures.ARGS_CUSTOMER_WITH_GOOGLEPAY

        private val PAYMENT_METHODS = listOf(CARD_PAYMENT_METHOD)

        val PAYMENT_INTENT = PaymentIntentFixtures.PI_REQUIRES_PAYMENT_METHOD
        val SETUP_INTENT = SetupIntentFixtures.SI_REQUIRES_PAYMENT_METHOD

        private const val BACS_ACCOUNT_NUMBER = "00012345"
        private const val BACS_SORT_CODE = "108800"
        private const val BACS_NAME = "John Doe"
        private const val BACS_EMAIL = "johndoe@email.com"

        private val LINK_CONFIG = TestFactory.LINK_CONFIGURATION
    }
}
