@file:OptIn(com.stripe.android.checkout.CheckoutSessionPreview::class)

package com.stripe.android.link.ui.wallet

import app.cash.turbine.Turbine
import app.cash.turbine.TurbineTestContext
import app.cash.turbine.test
import com.google.common.truth.Truth.assertThat
import com.stripe.android.checkout.CheckoutElementsController
import com.stripe.android.common.exception.stripeErrorMessage
import com.stripe.android.core.ApiConfiguration
import com.stripe.android.core.Logger
import com.stripe.android.core.exception.APIConnectionException
import com.stripe.android.core.model.CountryCode
import com.stripe.android.core.strings.resolvableString
import com.stripe.android.financialconnections.FinancialConnectionsSheetConfiguration
import com.stripe.android.financialconnections.FinancialConnectionsSheetResult
import com.stripe.android.financialconnections.ThemeMode
import com.stripe.android.financialconnections.model.FinancialConnectionsAccountList
import com.stripe.android.financialconnections.model.FinancialConnectionsSession
import com.stripe.android.link.LinkAccountUpdate
import com.stripe.android.link.LinkAccountUpdate.Value.UpdateReason.PaymentConfirmed
import com.stripe.android.link.LinkActivityResult
import com.stripe.android.link.LinkConfiguration
import com.stripe.android.link.LinkDismissalCoordinator
import com.stripe.android.link.LinkLaunchMode
import com.stripe.android.link.LinkPaymentMethodFilter
import com.stripe.android.link.LinkScreen
import com.stripe.android.link.LinkTotalUpdater
import com.stripe.android.link.LinkTotalUpdaterFactory
import com.stripe.android.link.RealLinkDismissalCoordinator
import com.stripe.android.link.TestFactory
import com.stripe.android.link.TestFactory.CONSUMER_PAYMENT_DETAILS_BANK_ACCOUNT
import com.stripe.android.link.TestFactory.CONSUMER_PAYMENT_DETAILS_PASSTHROUGH
import com.stripe.android.link.TestFactory.CONSUMER_SHIPPING_ADDRESSES
import com.stripe.android.link.account.FakeLinkAccountManager
import com.stripe.android.link.confirmation.DefaultCompleteLinkFlow
import com.stripe.android.link.confirmation.FakeLinkConfirmationHandler
import com.stripe.android.link.confirmation.LinkConfirmationHandler
import com.stripe.android.link.model.LinkAccount
import com.stripe.android.link.ui.PrimaryButtonState
import com.stripe.android.link.ui.completePaymentButtonLabel
import com.stripe.android.link.utils.TestNavigationManager
import com.stripe.android.lpmfoundations.paymentmethod.PaymentSheetCardFundingFilter
import com.stripe.android.model.ConsumerPaymentDetails
import com.stripe.android.model.ConsumerPaymentDetailsUpdateParams
import com.stripe.android.model.LinkBrand
import com.stripe.android.model.PaymentIntentFixtures
import com.stripe.android.model.PaymentMethod
import com.stripe.android.payments.financialconnections.FinancialConnectionsAvailability
import com.stripe.android.paymentsheet.PaymentSheet
import com.stripe.android.paymentsheet.R
import com.stripe.android.paymentsheet.repositories.CheckoutSessionResponse
import com.stripe.android.paymentsheet.repositories.CheckoutSessionResponseFactory
import com.stripe.android.paymentsheet.utils.ViewModelStoreTestRule
import com.stripe.android.testing.CoroutineTestRule
import com.stripe.android.testing.FakeLogger
import com.stripe.android.uicore.forms.FormFieldEntry
import com.stripe.android.uicore.navigation.NavigationManager
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.kotlin.mock
import org.mockito.kotlin.whenever
import org.robolectric.RobolectricTestRunner
import kotlin.time.Duration.Companion.seconds
import com.stripe.android.link.confirmation.Result as LinkConfirmationResult

@RunWith(RobolectricTestRunner::class)
class WalletViewModelTest {
    private val dispatcher = UnconfinedTestDispatcher()

    @get:Rule
    val coroutineTestRule = CoroutineTestRule(dispatcher)

    @get:Rule
    val viewModelStoreRule = ViewModelStoreTestRule()

    @Test
    fun `viewmodel should load payment methods on init`() = runTest(dispatcher) {
        val linkAccountManager = WalletLinkAccountManager()
        val configuration = TestFactory.LINK_CONFIGURATION.copy(
            stripeIntent = PaymentIntentFixtures.PI_SUCCEEDED.copy(
                linkFundingSources = listOf(ConsumerPaymentDetails.Card.TYPE)
            )
        )

        val viewModel = createViewModel(
            linkAccountManager = linkAccountManager,
            configuration = configuration,
        )

        assertThat(linkAccountManager.listPaymentDetailsCalls)
            .containsExactly(setOf(ConsumerPaymentDetails.Card.TYPE))

        val state = viewModel.uiState.value

        assertThat(state).isEqualTo(
            WalletUiState(
                paymentDetailsList = TestFactory.CONSUMER_PAYMENT_DETAILS.paymentDetails,
                email = "email@stripe.com",
                allowLogOut = true,
                selectedItemId = null,
                cardBrandFilter = configuration.cardBrandFilter,
                isProcessing = false,
                hasCompleted = false,
                userSetIsExpanded = false,
                primaryButtonLabel = TestFactory.LINK_WALLET_PRIMARY_BUTTON_LABEL,
                secondaryButtonLabel = TestFactory.LINK_WALLET_SECONDARY_BUTTON_LABEL,
                expiryDateInput = FormFieldEntry(""),
                cvcInput = FormFieldEntry(""),
                addPaymentMethodOptions = listOf(AddPaymentMethodOption.Card),
                isSettingUp = false,
                merchantName = "merchantName",
                sellerBusinessName = null,
                collectMissingBillingDetailsForExistingPaymentMethods = true,
                signupToggleEnabled = false,
                billingDetailsCollectionConfiguration = PaymentSheet.BillingDetailsCollectionConfiguration(),
                linkBrand = LinkBrand.Link,
                cardFundingFilter = PaymentSheetCardFundingFilter(PaymentSheet.CardFundingType.entries),
            )
        )
        assertThat(state.selectedItem).isEqualTo(TestFactory.CONSUMER_PAYMENT_DETAILS.paymentDetails.firstOrNull())
    }

    @Test
    fun `viewmodel should dismiss with failure on load payment method failure`() = runTest(dispatcher) {
        val error = Throwable("oops")
        val linkAccountManager = WalletLinkAccountManager()
        linkAccountManager.setLinkAccount(LinkAccountUpdate.Value(TestFactory.LINK_ACCOUNT))
        linkAccountManager.listPaymentDetailsResult = Result.failure(error)

        var linkActivityResult: LinkActivityResult? = null
        fun dismissWithResult(result: LinkActivityResult) {
            linkActivityResult = result
        }

        val logger = FakeLogger()

        createViewModel(
            linkAccountManager = linkAccountManager,
            logger = logger,
            dismissWithResult = ::dismissWithResult
        )

        assertThat(linkActivityResult)
            .isEqualTo(
                LinkActivityResult.Failed(
                    error = error,
                    linkAccountUpdate = LinkAccountUpdate.Value(TestFactory.LINK_ACCOUNT)
                )
            )
        assertThat(logger.errorLogs).isEqualTo(listOf("WalletViewModel Fatal error: " to error))
    }

    @Test
    fun `viewmodel should open payment method screen when none is available`() = runTest(dispatcher) {
        val linkAccountManager = WalletLinkAccountManager()
        linkAccountManager.listPaymentDetailsResult = Result.success(ConsumerPaymentDetails(emptyList()))

        var navScreen: LinkScreen? = null
        fun navigateAndClearStack(screen: LinkScreen) {
            navScreen = screen
        }

        val configuration = TestFactory.LINK_CONFIGURATION.copy(
            stripeIntent = PaymentIntentFixtures.PI_SUCCEEDED.copy(
                linkFundingSources = listOf(ConsumerPaymentDetails.Card.TYPE)
            )
        )

        createViewModel(
            linkAccountManager = linkAccountManager,
            navigateAndClearStack = ::navigateAndClearStack,
            configuration = configuration,
        )

        assertThat(navScreen).isEqualTo(LinkScreen.PaymentMethod)
    }

    @Test
    fun `viewmodel should open payment method screen when add card option clicked`() = runTest(dispatcher) {
        val navigationManager = TestNavigationManager()
        val vm = createViewModel(navigationManager = navigationManager)

        vm.onAddPaymentMethodOptionClicked(AddPaymentMethodOption.Card)

        navigationManager.assertNavigatedTo(LinkScreen.PaymentMethod.route)
    }

    @Test
    fun `viewmodel should handle state updates through the add bank payment method happy path`() = runTest(dispatcher) {
        val linkAccount = TestFactory.LINK_ACCOUNT_WITH_PK
        val newBankAccountId = "pm_9872893"
        testAddBankAccount(
            linkAccount = linkAccount,
        ) { vm, linkAccountManager ->
            val newBankAccountDetails = CONSUMER_PAYMENT_DETAILS_BANK_ACCOUNT.copy(id = newBankAccountId)
            linkAccountManager.createBankAccountPaymentDetailsResult = Result.success(newBankAccountDetails)

            awaitItem().run {
                assertThat(userSetIsExpanded).isTrue()
                assertThat(addBankAccountState).isEqualTo(AddBankAccountState.Idle)
            }

            vm.onAddPaymentMethodOptionClicked(AddPaymentMethodOption.Bank(FinancialConnectionsAvailability.Full))
            awaitItem().run {
                assertThat(addBankAccountState).isEqualTo(AddBankAccountState.Processing())
            }
            awaitItem().run {
                val expectedConfig = FinancialConnectionsSheetConfiguration(
                    financialConnectionsSessionClientSecret = TestFactory.LINK_ACCOUNT_SESSION.clientSecret,
                    apiConfiguration = ApiConfiguration.State(
                        publishableKey = linkAccount.consumerPublishableKey!!,
                        stripeAccountId = null,
                    ),
                    preCollectedConsent = null,
                    themeMode = ThemeMode.Automatic,
                )
                assertThat(addBankAccountState).isEqualTo(AddBankAccountState.Processing(expectedConfig))
            }

            vm.onPresentFinancialConnections(true)
            awaitItem().run {
                assertThat(addBankAccountState).isEqualTo(AddBankAccountState.Processing())
            }

            vm.onFinancialConnectionsResult(
                FinancialConnectionsSheetResult.Completed(mockFinancialConnectionsSession())
            )
            awaitItem().run {
                assertThat(selectedItemId).isEqualTo(newBankAccountId)
                assertThat(userSetIsExpanded).isFalse()
                assertThat(addBankAccountState).isEqualTo(AddBankAccountState.Idle)
            }
        }
    }

    @Test
    fun `viewmodel should handle link account session request error when adding bank account`() = runTest(dispatcher) {
        testAddBankAccount { vm, linkAccountManager ->
            awaitItem().run {
                assertThat(addBankAccountState).isEqualTo(AddBankAccountState.Idle)
            }

            val error = Throwable("oops")
            linkAccountManager.createLinkAccountSessionResult = Result.failure(error)
            vm.onAddPaymentMethodOptionClicked(AddPaymentMethodOption.Bank(FinancialConnectionsAvailability.Full))
            awaitItem().run {
                assertThat(addBankAccountState).isEqualTo(AddBankAccountState.Processing())
            }
            awaitItem().run {
                assertThat(addBankAccountState).isEqualTo(AddBankAccountState.Idle)
                assertThat(alertMessage).isEqualTo(error.stripeErrorMessage())
            }
        }
    }

    @Test
    fun `viewmodel should handle onFinancialConnectionsResult with Canceled`() = runTest(dispatcher) {
        testAddBankAccount { vm, _ ->
            skipItems(1)
            vm.onPresentFinancialConnections(true)
            awaitItem().run {
                assertThat(addBankAccountState).isEqualTo(AddBankAccountState.Processing())
            }

            vm.onFinancialConnectionsResult(FinancialConnectionsSheetResult.Canceled)
            awaitItem().run {
                assertThat(addBankAccountState).isEqualTo(AddBankAccountState.Idle)
            }
        }
    }

    @Test
    fun `viewmodel should handle onFinancialConnectionsResult with Failed`() = runTest(dispatcher) {
        testAddBankAccount { vm, _ ->
            skipItems(1)
            vm.onPresentFinancialConnections(true)
            awaitItem().run {
                assertThat(addBankAccountState).isEqualTo(AddBankAccountState.Processing())
            }

            val error = Throwable("oops")
            vm.onFinancialConnectionsResult(FinancialConnectionsSheetResult.Failed(error))
            awaitItem().run {
                assertThat(addBankAccountState).isEqualTo(AddBankAccountState.Idle)
                assertThat(alertMessage).isEqualTo(error.stripeErrorMessage())
            }
        }
    }

    @Test
    fun `viewmodel should init with correct Add Payment Method options`() = runTest(dispatcher) {
        val account = TestFactory.LINK_ACCOUNT_WITH_PK
        val stripeIntent = PaymentIntentFixtures.PI_SUCCEEDED.copy(
            linkFundingSources = listOf(
                ConsumerPaymentDetails.Card.TYPE,
                ConsumerPaymentDetails.BankAccount.TYPE,
            )
        )
        val configuration = TestFactory.LINK_CONFIGURATION.copy(stripeIntent = stripeIntent)

        assertThat(
            createViewModel(
                linkAccount = account,
                configuration = configuration,
            ).uiState.value.addPaymentMethodOptions
        ).containsExactly(
            AddPaymentMethodOption.Card,
            AddPaymentMethodOption.Bank(FinancialConnectionsAvailability.Full),
        )

        assertThat(
            createViewModel(
                linkAccount = TestFactory.LINK_ACCOUNT,
                configuration = configuration,
            ).uiState.value.addPaymentMethodOptions
        ).containsExactly(
            AddPaymentMethodOption.Card,
        )

        assertThat(
            createViewModel(
                linkAccount = account,
                configuration = configuration.copy(financialConnectionsAvailability = null),
            ).uiState.value.addPaymentMethodOptions
        ).containsExactly(
            AddPaymentMethodOption.Card,
        )

        assertThat(
            createViewModel(
                linkAccount = account,
                configuration = configuration.copy(stripeIntent = stripeIntent.copy(linkFundingSources = emptyList()))
            ).uiState.value.addPaymentMethodOptions
        ).isEmpty()
    }

    @Test
    fun `viewModel should open update screen when onUpdateClicked`() = runTest(dispatcher) {
        val navigationManager = TestNavigationManager()
        val vm = createViewModel(navigationManager = navigationManager)

        vm.onUpdateClicked(TestFactory.CONSUMER_PAYMENT_DETAILS_CARD)

        navigationManager.assertNavigatedTo(
            route = LinkScreen.UpdateCard(
                paymentDetailsId = TestFactory.CONSUMER_PAYMENT_DETAILS_CARD.id,
                billingDetailsUpdateFlow = null
            )
        )
    }

    @Test
    fun `expiryDateController updates uiState when input changes`() = runTest(dispatcher) {
        val viewModel = createViewModel()

        viewModel.expiryDateController.onRawValueChange("12")
        advanceUntilIdle()
        assertThat(viewModel.uiState.value.expiryDateInput).isEqualTo(FormFieldEntry("12", isComplete = false))

        val futureYear = getTwoDigitFutureYear()

        viewModel.expiryDateController.onRawValueChange("12/$futureYear")
        assertThat(viewModel.uiState.value.expiryDateInput)
            .isEqualTo(FormFieldEntry("12$futureYear", isComplete = true))
    }

    @Test
    fun `cvcController updates uiState when input changes`() = runTest(dispatcher) {
        val viewModel = createViewModel()

        viewModel.cvcController.onRawValueChange("12")
        advanceUntilIdle()
        assertThat(viewModel.uiState.value.cvcInput).isEqualTo(FormFieldEntry("12", isComplete = false))

        viewModel.cvcController.onRawValueChange("123")
        advanceUntilIdle()
        assertThat(viewModel.uiState.value.cvcInput).isEqualTo(FormFieldEntry("123", isComplete = true))
    }

    @Test
    fun `expiryDateController and cvcController reset when new item is selected`() = runTest(dispatcher) {
        val viewModel = createViewModel()

        val futureYear = getTwoDigitFutureYear()

        viewModel.expiryDateController.onRawValueChange("12/$futureYear")
        viewModel.cvcController.onRawValueChange("123")

        assertThat(viewModel.uiState.value.expiryDateInput)
            .isEqualTo(FormFieldEntry("12$futureYear", isComplete = true))
        assertThat(viewModel.uiState.value.cvcInput).isEqualTo(FormFieldEntry("123", isComplete = true))

        val newCard = TestFactory.CONSUMER_PAYMENT_DETAILS_CARD.copy(id = "new_card_id")
        viewModel.onItemSelected(newCard)

        assertThat(viewModel.uiState.value.expiryDateInput).isEqualTo(FormFieldEntry("", isComplete = false))
        assertThat(viewModel.uiState.value.cvcInput).isEqualTo(FormFieldEntry("", isComplete = false))
    }

    @Test
    fun `selecting a valid payment method closes the payment method picker`() = runTest(dispatcher) {
        val viewModel = createViewModel()

        viewModel.uiState.test {
            assertThat(awaitItem().isExpanded).isFalse()

            viewModel.onExpandedChanged(expanded = true)

            val expandedState = awaitItem()
            assertThat(expandedState.isExpanded).isTrue()

            viewModel.onItemSelected(item = expandedState.paymentDetailsList.last())
            assertThat(awaitItem().isExpanded).isFalse()
        }
    }

    @Test
    fun `selected payment method's billing address updates the displayed total`() = runTest(dispatcher) {
        val taxRegionUpdates = Turbine<CheckoutElementsController.Address.State?>()
        val linkAccountManager = WalletLinkAccountManager()
        linkAccountManager.listPaymentDetailsResult = Result.success(
            ConsumerPaymentDetails(paymentDetails = listOf(TestFactory.CONSUMER_PAYMENT_DETAILS_CARD))
        )

        val viewModel = createViewModel(
            linkAccountManager = linkAccountManager,
            linkTotalUpdater = LinkTotalUpdaterFactory.create(
                initialCheckoutSessionResponse = automaticTaxSession(amount = 1000L),
            ) { _, address ->
                taxRegionUpdates.add(address)
                Result.success(automaticTaxSession(amount = 1100L))
            },
        )

        assertThat(taxRegionUpdates.awaitItem()?.postalCode).isEqualTo("12312")
        assertThat(viewModel.uiState.value.primaryButtonLabel).isEqualTo(
            completePaymentButtonLabel(
                stripeIntent = TestFactory.LINK_CONFIGURATION.stripeIntent,
                linkLaunchMode = LinkLaunchMode.Full(showSecondaryButton = true),
                amount = 1100L,
            )
        )
        assertThat(viewModel.uiState.value.isUpdatingTotal).isFalse()
        taxRegionUpdates.ensureAllEventsConsumed()
    }

    @Test
    fun `selecting a payment method without a billing address clears the tax of the previous one`() =
        runTest(dispatcher) {
            val taxRegionUpdates = Turbine<CheckoutElementsController.Address.State?>()
            val linkAccountManager = WalletLinkAccountManager()
            linkAccountManager.listPaymentDetailsResult = Result.success(
                ConsumerPaymentDetails(
                    paymentDetails = listOf(
                        TestFactory.CONSUMER_PAYMENT_DETAILS_CARD,
                        TestFactory.CONSUMER_PAYMENT_DETAILS_BANK_ACCOUNT,
                    )
                )
            )

            val viewModel = createViewModel(
                linkAccountManager = linkAccountManager,
                linkTotalUpdater = LinkTotalUpdaterFactory.create(
                    initialCheckoutSessionResponse = automaticTaxSession(amount = 1000L),
                ) { _, address ->
                    taxRegionUpdates.add(address)
                    Result.success(automaticTaxSession(amount = if (address == null) 1000L else 1100L))
                },
            )

            assertThat(taxRegionUpdates.awaitItem()?.postalCode).isEqualTo("12312")

            viewModel.onItemSelected(TestFactory.CONSUMER_PAYMENT_DETAILS_BANK_ACCOUNT)

            assertThat(taxRegionUpdates.awaitItem()).isNull()
            assertThat(viewModel.uiState.value.primaryButtonLabel).isEqualTo(
                completePaymentButtonLabel(
                    stripeIntent = TestFactory.LINK_CONFIGURATION.stripeIntent,
                    linkLaunchMode = LinkLaunchMode.Full(showSecondaryButton = true),
                    amount = 1000L,
                )
            )
            taxRegionUpdates.ensureAllEventsConsumed()
        }

    @Test
    fun `performPaymentConfirmation recollects billing details required for automatic tax`() = runTest(dispatcher) {
        val linkAccountManager = WalletLinkAccountManager()
        linkAccountManager.listPaymentDetailsResult = Result.success(
            ConsumerPaymentDetails(paymentDetails = listOf(TestFactory.CONSUMER_PAYMENT_DETAILS_CARD))
        )
        val navigationManager = TestNavigationManager()
        val linkConfirmationHandler = FakeLinkConfirmationHandler()

        val viewModel = createViewModel(
            linkAccountManager = linkAccountManager,
            navigationManager = navigationManager,
            linkConfirmationHandler = linkConfirmationHandler,
            requiresBillingAddressForAutomaticTax = true,
        )
        viewModel.onPrimaryButtonClicked()

        // The card's US billing address is missing the street address, city, and state needed for tax.
        navigationManager.assertNavigatedTo(
            route = LinkScreen.UpdateCard(
                paymentDetailsId = TestFactory.CONSUMER_PAYMENT_DETAILS_CARD.id,
                billingDetailsUpdateFlow = LinkScreen.UpdateCard.BillingDetailsUpdateFlow(cvc = null),
            )
        )
        assertThat(linkConfirmationHandler.calls).isEmpty()
    }

    @Test
    fun `performPaymentConfirmation fills in billing details for automatic tax from the defaults`() =
        runTest(dispatcher) {
            val card = TestFactory.CONSUMER_PAYMENT_DETAILS_CARD
            val updatedCard = card.copy(billingAddress = defaultUsBillingAddress.toConsumerBillingAddress())
            val linkAccountManager = WalletLinkAccountManager()
            linkAccountManager.listPaymentDetailsResult = Result.success(
                ConsumerPaymentDetails(paymentDetails = listOf(card))
            )
            linkAccountManager.updatePaymentDetailsResult = Result.success(
                ConsumerPaymentDetails(paymentDetails = listOf(updatedCard))
            )
            val navigationManager = TestNavigationManager()
            val linkConfirmationHandler = FakeLinkConfirmationHandler()

            val viewModel = createViewModel(
                linkAccountManager = linkAccountManager,
                navigationManager = navigationManager,
                linkConfirmationHandler = linkConfirmationHandler,
                configuration = TestFactory.LINK_CONFIGURATION.copy(
                    defaultBillingDetails = PaymentSheet.BillingDetails(address = defaultUsBillingAddress),
                ),
                requiresBillingAddressForAutomaticTax = true,
            )
            viewModel.onPrimaryButtonClicked()

            // The defaults have the street address, city, and state the card is missing, so the customer isn't asked.
            val billingAddress = linkAccountManager.updatePaymentDetailsCalls.single().toParamMap()["billing_address"]
            assertThat(billingAddress).isEqualTo(
                mapOf(
                    "country_code" to "US",
                    "postal_code" to "12312",
                    "line_1" to "1 Main St",
                    "locality" to "Seattle",
                    "administrative_area" to "WA",
                )
            )
            assertThat(navigationManager.emittedIntents).isEmpty()
            assertThat(linkConfirmationHandler.calls).containsExactly(
                FakeLinkConfirmationHandler.Call(
                    paymentDetails = updatedCard,
                    linkAccount = TestFactory.LINK_ACCOUNT,
                    cvc = null,
                )
            )
        }

    @Test
    fun `wallet keeps processing while confirming payment details it filled in billing details for`() =
        runTest(dispatcher) {
            val card = TestFactory.CONSUMER_PAYMENT_DETAILS_CARD
            val updatedCard = card.copy(billingAddress = defaultUsBillingAddress.toConsumerBillingAddress())
            val linkAccountManager = object : WalletLinkAccountManager() {
                override suspend fun updatePaymentDetails(
                    updateParams: ConsumerPaymentDetailsUpdateParams,
                    phone: String?
                ): Result<ConsumerPaymentDetails> {
                    // Like the real account manager, publish the updated payment details.
                    return super.updatePaymentDetails(updateParams, phone).onSuccess(::setConsumerPaymentDetails)
                }
            }
            linkAccountManager.listPaymentDetailsResult = Result.success(
                ConsumerPaymentDetails(paymentDetails = listOf(card))
            )
            linkAccountManager.updatePaymentDetailsResult = Result.success(
                ConsumerPaymentDetails(paymentDetails = listOf(updatedCard))
            )
            val confirmation = CompletableDeferred<Unit>()
            val linkConfirmationHandler = FakeLinkConfirmationHandler().apply {
                awaitConfirmResult = { confirmation.await() }
            }
            val dismissResults = arrayListOf<LinkActivityResult>()

            val viewModel = createViewModel(
                linkAccountManager = linkAccountManager,
                linkConfirmationHandler = linkConfirmationHandler,
                configuration = TestFactory.LINK_CONFIGURATION.copy(
                    defaultBillingDetails = PaymentSheet.BillingDetails(address = defaultUsBillingAddress),
                ),
                requiresBillingAddressForAutomaticTax = true,
                dismissWithResult = dismissResults::add,
            )
            viewModel.onPrimaryButtonClicked()

            assertThat(linkConfirmationHandler.calls.single().paymentDetails).isEqualTo(updatedCard)
            assertThat(viewModel.uiState.value.paymentDetailsList).containsExactly(updatedCard)
            assertThat(viewModel.uiState.value.isProcessing).isTrue()
            assertThat(viewModel.uiState.value.primaryButtonState).isEqualTo(PrimaryButtonState.Processing)

            confirmation.complete(Unit)

            assertThat(dismissResults.single()).isInstanceOf(LinkActivityResult.Completed::class.java)
        }

    @Test
    fun `performPaymentConfirmation recollects billing details when the defaults don't satisfy automatic tax`() =
        runTest(dispatcher) {
            val card = TestFactory.CONSUMER_PAYMENT_DETAILS_CARD
            val linkAccountManager = WalletLinkAccountManager()
            linkAccountManager.listPaymentDetailsResult = Result.success(
                ConsumerPaymentDetails(paymentDetails = listOf(card))
            )
            val navigationManager = TestNavigationManager()
            val linkConfirmationHandler = FakeLinkConfirmationHandler()

            val viewModel = createViewModel(
                linkAccountManager = linkAccountManager,
                navigationManager = navigationManager,
                linkConfirmationHandler = linkConfirmationHandler,
                configuration = TestFactory.LINK_CONFIGURATION.copy(
                    defaultBillingDetails = PaymentSheet.BillingDetails(
                        address = PaymentSheet.Address(country = "US", postalCode = "12312"),
                    ),
                ),
                requiresBillingAddressForAutomaticTax = true,
            )
            viewModel.onPrimaryButtonClicked()

            navigationManager.assertNavigatedTo(
                route = LinkScreen.UpdateCard(
                    paymentDetailsId = card.id,
                    billingDetailsUpdateFlow = LinkScreen.UpdateCard.BillingDetailsUpdateFlow(cvc = null),
                )
            )
            assertThat(linkAccountManager.updatePaymentDetailsCalls).isEmpty()
            assertThat(linkConfirmationHandler.calls).isEmpty()
        }

    @Test
    fun `performPaymentConfirmation updates expired card successfully`() = runTest(dispatcher) {
        val expiredCard = TestFactory.CONSUMER_PAYMENT_DETAILS_CARD.copy(expiryYear = 1999)
        val updatedCard = expiredCard.copy(expiryYear = 2099)
        val linkAccountManager = WalletLinkAccountManager()
        linkAccountManager.updatePaymentDetailsResult = Result.success(
            ConsumerPaymentDetails(paymentDetails = listOf(updatedCard))
        )
        linkAccountManager.listPaymentDetailsResult = Result.success(
            ConsumerPaymentDetails(paymentDetails = listOf(expiredCard))
        )
        val linkConfirmationHandler = FakeLinkConfirmationHandler()

        val viewModel = createViewModel(
            linkAccountManager = linkAccountManager,
            linkConfirmationHandler = linkConfirmationHandler
        )
        viewModel.onItemSelected(expiredCard)
        viewModel.expiryDateController.onRawValueChange("1299")
        viewModel.cvcController.onRawValueChange("123")

        viewModel.onPrimaryButtonClicked()

        assertThat(viewModel.uiState.value.isProcessing).isTrue()
        assertThat(viewModel.uiState.value.alertMessage).isNull()

        val updateParamsUsed = linkAccountManager.updatePaymentDetailsCalls.firstOrNull()
        val card = updateParamsUsed?.cardPaymentMethodCreateParamsMap
            ?.get("card") as? Map<*, *>

        assertThat(updateParamsUsed?.id).isEqualTo(expiredCard.id)
        assertThat(card).isEqualTo(
            mapOf(
                "exp_month" to updatedCard.expiryMonth.toString(),
                "exp_year" to updatedCard.expiryYear.toString()
            )
        )

        assertThat(linkConfirmationHandler.calls).containsExactly(
            FakeLinkConfirmationHandler.Call(
                paymentDetails = updatedCard,
                linkAccount = TestFactory.LINK_ACCOUNT,
                cvc = "123"
            )
        )
    }

    @Test
    fun `performPaymentConfirmation handles update failure`() = runTest(dispatcher) {
        val error = RuntimeException("Update failed")
        val expiredCard = TestFactory.CONSUMER_PAYMENT_DETAILS_CARD.copy(expiryYear = 1999)
        val linkAccountManager = WalletLinkAccountManager()
        linkAccountManager.listPaymentDetailsResult = Result.success(
            ConsumerPaymentDetails(paymentDetails = listOf(expiredCard))
        )
        linkAccountManager.updatePaymentDetailsResult = Result.failure(error)

        val linkConfirmationHandler = FakeLinkConfirmationHandler()

        val viewModel = createViewModel(
            linkAccountManager = linkAccountManager,
            linkConfirmationHandler = linkConfirmationHandler
        )
        viewModel.onItemSelected(expiredCard)
        viewModel.expiryDateController.onRawValueChange("1225")
        viewModel.cvcController.onRawValueChange("123")

        viewModel.onPrimaryButtonClicked()

        assertThat(viewModel.uiState.value.isProcessing).isFalse()
        assertThat(viewModel.uiState.value.alertMessage).isEqualTo(error.stripeErrorMessage())

        assertThat(linkConfirmationHandler.calls).isEmpty()
    }

    @Test
    fun `performPaymentConfirmation skips update for non-expired card`() = runTest(dispatcher) {
        val validCard = TestFactory.CONSUMER_PAYMENT_DETAILS_CARD.copy(expiryYear = 2099)
        val linkAccountManager = WalletLinkAccountManager()
        linkAccountManager.listPaymentDetailsResult = Result.success(
            ConsumerPaymentDetails(
                paymentDetails = listOf(
                    validCard,
                    CONSUMER_PAYMENT_DETAILS_BANK_ACCOUNT,
                    CONSUMER_PAYMENT_DETAILS_PASSTHROUGH,
                )
            )
        )

        val linkConfirmationHandler = FakeLinkConfirmationHandler()

        val viewModel = createViewModel(
            linkAccountManager = linkAccountManager,
            linkConfirmationHandler = linkConfirmationHandler
        )
        viewModel.onItemSelected(validCard)

        viewModel.onPrimaryButtonClicked()

        assertThat(linkAccountManager.updatePaymentDetailsCalls).isEmpty()

        assertThat(linkConfirmationHandler.calls).containsExactly(
            FakeLinkConfirmationHandler.Call(
                paymentDetails = validCard,
                linkAccount = TestFactory.LINK_ACCOUNT,
                cvc = null
            )
        )
    }

    @Test
    fun `performPaymentConfirmation dismisses with Completed result on success`() = runTest(dispatcher) {
        val validCard = TestFactory.CONSUMER_PAYMENT_DETAILS_CARD.copy(expiryYear = 2099)
        val linkAccountManager = WalletLinkAccountManager()
        val account = TestFactory.LINK_ACCOUNT
        linkAccountManager.setLinkAccount(LinkAccountUpdate.Value(account))
        linkAccountManager.listPaymentDetailsResult = Result.success(
            value = ConsumerPaymentDetails(paymentDetails = listOf(validCard))
        )

        val linkConfirmationHandler = FakeLinkConfirmationHandler()

        var result: LinkActivityResult? = null
        val viewModel = createViewModel(
            linkAccountManager = linkAccountManager,
            linkConfirmationHandler = linkConfirmationHandler,
            dismissWithResult = {
                result = it
            }
        )
        viewModel.onItemSelected(validCard)

        viewModel.onPrimaryButtonClicked()

        assertThat(linkAccountManager.updatePaymentDetailsCalls).isEmpty()

        assertThat(linkConfirmationHandler.calls).containsExactly(
            FakeLinkConfirmationHandler.Call(
                paymentDetails = validCard,
                cvc = null,
                linkAccount = TestFactory.LINK_ACCOUNT
            )
        )

        assertThat(result)
            .isEqualTo(
                LinkActivityResult.Completed(
                    linkAccountUpdate = LinkAccountUpdate.Value(null, PaymentConfirmed),
                    selectedPayment = null,
                    intent = TestFactory.LINK_CONFIGURATION.stripeIntent,
                )
            )
    }

    @Test
    fun `performPaymentConfirmation displays error on failure result`() = runTest(dispatcher) {
        val confirmationResult = LinkConfirmationResult.Failed("oops".resolvableString)
        val validCard = TestFactory.CONSUMER_PAYMENT_DETAILS_CARD.copy(expiryYear = 2099)
        val linkAccountManager = WalletLinkAccountManager()
        linkAccountManager.listPaymentDetailsResult = Result.success(
            value = ConsumerPaymentDetails(paymentDetails = listOf(validCard))
        )

        val linkConfirmationHandler = FakeLinkConfirmationHandler()
        linkConfirmationHandler.confirmResult = confirmationResult

        var result: LinkActivityResult? = null
        val viewModel = createViewModel(
            linkAccountManager = linkAccountManager,
            linkConfirmationHandler = linkConfirmationHandler,
            dismissWithResult = {
                result = it
            }
        )
        viewModel.onItemSelected(validCard)

        viewModel.onPrimaryButtonClicked()

        assertThat(viewModel.uiState.value.errorMessage).isEqualTo(confirmationResult.message)
        assertThat(viewModel.uiState.value.isProcessing).isFalse()
        assertThat(result).isNull()
    }

    @Test
    fun `performPaymentConfirmation does nothing on canceled result`() = runTest(dispatcher) {
        val confirmationResult = LinkConfirmationResult.Canceled
        val validCard = TestFactory.CONSUMER_PAYMENT_DETAILS_CARD.copy(expiryYear = 2099)
        val linkAccountManager = WalletLinkAccountManager()
        linkAccountManager.listPaymentDetailsResult = Result.success(
            value = ConsumerPaymentDetails(paymentDetails = listOf(validCard))
        )

        val linkConfirmationHandler = FakeLinkConfirmationHandler()
        linkConfirmationHandler.confirmResult = confirmationResult

        var result: LinkActivityResult? = null
        val viewModel = createViewModel(
            linkAccountManager = linkAccountManager,
            linkConfirmationHandler = linkConfirmationHandler,
            dismissWithResult = {
                result = it
            }
        )
        viewModel.onItemSelected(validCard)

        viewModel.onPrimaryButtonClicked()

        assertThat(viewModel.uiState.value.errorMessage).isNull()
        assertThat(result).isNull()
    }

    @Test
    fun `onSetDefaultClicked updates payment method as default successfully`() = runTest(dispatcher) {
        val card1 = TestFactory.CONSUMER_PAYMENT_DETAILS_CARD.copy(id = "card1", isDefault = false)
        val card2 = TestFactory.CONSUMER_PAYMENT_DETAILS_CARD.copy(id = "card2", isDefault = true)
        val linkAccountManager = object : WalletLinkAccountManager() {
            override suspend fun updatePaymentDetails(
                updateParams: ConsumerPaymentDetailsUpdateParams,
                phone: String?
            ): Result<ConsumerPaymentDetails> {
                delay(CARD_PROCESSING_DELAY)
                return super.updatePaymentDetails(updateParams, phone)
            }
        }
        linkAccountManager.listPaymentDetailsResult = Result.success(
            ConsumerPaymentDetails(paymentDetails = listOf(card1, card2))
        )

        val updatedCard1 = card1.copy(isDefault = true)
        val updatedCard2 = card2.copy(isDefault = false)
        linkAccountManager.updatePaymentDetailsResult = Result.success(
            ConsumerPaymentDetails(paymentDetails = listOf(updatedCard1))
        )

        val viewModel = createViewModel(linkAccountManager = linkAccountManager)

        viewModel.onSetDefaultClicked(card1)

        assertThat(viewModel.uiState.value.cardBeingUpdated).isEqualTo(card1.id)

        dispatcher.scheduler.advanceTimeBy(CARD_PROCESSING_COMPLETION_TIME)

        assertThat(linkAccountManager.updatePaymentDetailsCalls).containsExactly(
            ConsumerPaymentDetailsUpdateParams(
                id = "card1",
                isDefault = true,
                cardPaymentMethodCreateParamsMap = null,
                clientAttributionMetadataParams = TestFactory.LINK_CONFIGURATION.clientAttributionMetadata.toParamMap(),
            )
        )
        assertThat(viewModel.uiState.value.paymentDetailsList).containsExactly(updatedCard1, updatedCard2)
        assertThat(linkAccountManager.listPaymentDetailsCalls.size).isEqualTo(1)
        assertThat(viewModel.uiState.value.isProcessing).isFalse()
        assertThat(viewModel.uiState.value.cardBeingUpdated).isNull()
        assertThat(viewModel.uiState.value.alertMessage).isNull()
    }

    @Test
    fun `onSetDefaultClicked handles update failure`() = runTest(dispatcher) {
        val error = RuntimeException("Update failed")
        val card = TestFactory.CONSUMER_PAYMENT_DETAILS_CARD.copy(id = "card1", isDefault = false)
        val linkAccountManager = WalletLinkAccountManager()
        linkAccountManager.listPaymentDetailsResult = Result.success(
            ConsumerPaymentDetails(paymentDetails = listOf(card))
        )
        linkAccountManager.updatePaymentDetailsResult = Result.failure(error)

        val logger = FakeLogger()
        val viewModel = createViewModel(
            linkAccountManager = linkAccountManager,
            logger = logger
        )

        viewModel.onSetDefaultClicked(card)

        assertThat(viewModel.uiState.value.isProcessing).isFalse()
        assertThat(viewModel.uiState.value.cardBeingUpdated).isNull()
        assertThat(viewModel.uiState.value.alertMessage).isEqualTo(error.stripeErrorMessage())
        assertThat(logger.errorLogs).contains("WalletViewModel: Failed to set payment method as default" to error)
    }

    @Test
    fun `onRemoveClicked deletes payment method successfully`() = runTest(dispatcher) {
        val card1 = TestFactory.CONSUMER_PAYMENT_DETAILS_CARD.copy(id = "card1")
        val card2 = TestFactory.CONSUMER_PAYMENT_DETAILS_CARD.copy(id = "card2")
        val linkAccountManager = WalletLinkAccountManager()
        linkAccountManager.listPaymentDetailsResult = Result.success(
            ConsumerPaymentDetails(paymentDetails = listOf(card1, card2))
        )

        val viewModel = createViewModel(linkAccountManager = linkAccountManager)

        advanceUntilIdle()

        linkAccountManager.listPaymentDetailsResult = Result.success(
            ConsumerPaymentDetails(paymentDetails = listOf(card2))
        )

        viewModel.onRemoveClicked(card1)

        assertThat(linkAccountManager.deletePaymentDetailsCalls).containsExactly("card1")

        // Verify that loadPaymentDetails is called after successful deletion
        assertThat(linkAccountManager.listPaymentDetailsCalls.size).isEqualTo(2)
        assertThat(viewModel.uiState.value.paymentDetailsList).containsExactly(card2)
    }

    @Test
    fun `onRemoveClicked handles deletion failure`() = runTest(dispatcher) {
        val error = RuntimeException("Deletion failed")
        val card = TestFactory.CONSUMER_PAYMENT_DETAILS_CARD.copy(id = "card1")
        val linkAccountManager = WalletLinkAccountManager()
        linkAccountManager.listPaymentDetailsResult = Result.success(
            ConsumerPaymentDetails(paymentDetails = listOf(card))
        )
        linkAccountManager.deletePaymentDetailsResult = Result.failure(error)

        val logger = FakeLogger()
        val viewModel = createViewModel(
            linkAccountManager = linkAccountManager,
            logger = logger
        )

        viewModel.onRemoveClicked(card)

        assertThat(viewModel.uiState.value.isProcessing).isFalse()
        assertThat(viewModel.uiState.value.alertMessage).isEqualTo(error.stripeErrorMessage())
        assertThat(logger.errorLogs).contains("WalletViewModel: Failed to delete payment method" to error)
    }

    @Test
    fun `onRemoveClicked shows inline indicator correctly`() = runTest(dispatcher) {
        val error = RuntimeException("Deletion failed")
        val card = TestFactory.CONSUMER_PAYMENT_DETAILS_CARD.copy(id = "card1")
        val linkAccountManager = WalletLinkAccountManager()
        linkAccountManager.listPaymentDetailsResult = Result.success(
            ConsumerPaymentDetails(paymentDetails = listOf(card))
        )
        linkAccountManager.deletePaymentDetailsResult = Result.failure(error)

        val logger = FakeLogger()
        val viewModel = createViewModel(
            linkAccountManager = linkAccountManager,
            logger = logger
        )

        val paymentMethodsBeingUpdated = viewModel.uiState.map { it.cardBeingUpdated }.distinctUntilChanged()

        paymentMethodsBeingUpdated.test {
            assertThat(awaitItem()).isNull()

            viewModel.onRemoveClicked(card)
            assertThat(awaitItem()).isEqualTo(card.id)

            assertThat(awaitItem()).isNull()
        }
    }

    @Test
    fun `state respects card PMO SFU off session in passthrough mode`() = runTest(dispatcher) {
        val configuration = TestFactory.LINK_CONFIGURATION.copy(
            stripeIntent = PaymentIntentFixtures.PI_SUCCEEDED.copy(
                paymentMethodOptionsJsonString = PaymentIntentFixtures.getPaymentMethodOptionsJsonString(
                    code = PaymentMethod.Type.Card.code,
                    sfuValue = "off_session"
                )
            ),
            passthroughModeEnabled = true
        )

        val viewModel = createViewModel(
            configuration = configuration
        )

        assertThat(viewModel.uiState.value.isSettingUp).isTrue()
    }

    @Test
    fun `state respects card PMO SFU on session in passthrough mode`() = runTest(dispatcher) {
        val configuration = TestFactory.LINK_CONFIGURATION.copy(
            stripeIntent = PaymentIntentFixtures.PI_SUCCEEDED.copy(
                paymentMethodOptionsJsonString = PaymentIntentFixtures.getPaymentMethodOptionsJsonString(
                    code = PaymentMethod.Type.Card.code,
                    sfuValue = "on_session"
                )
            ),
            passthroughModeEnabled = true
        )

        val viewModel = createViewModel(
            configuration = configuration
        )

        assertThat(viewModel.uiState.value.isSettingUp).isTrue()
    }

    @Test
    fun `state does not respect card PMO SFU in payment method mode`() = runTest(dispatcher) {
        val configuration = TestFactory.LINK_CONFIGURATION.copy(
            stripeIntent = PaymentIntentFixtures.PI_SUCCEEDED.copy(
                paymentMethodOptionsJsonString = PaymentIntentFixtures.getPaymentMethodOptionsJsonString(
                    code = PaymentMethod.Type.Card.code,
                    sfuValue = "off_session"
                )
            ),
            passthroughModeEnabled = false
        )

        val viewModel = createViewModel(
            configuration = configuration
        )

        assertThat(viewModel.uiState.value.isSettingUp).isFalse()
    }

    @Test
    fun `state does not respect link PMO SFU in passthrough mode`() = runTest(dispatcher) {
        val configuration = TestFactory.LINK_CONFIGURATION.copy(
            stripeIntent = PaymentIntentFixtures.PI_SUCCEEDED.copy(
                paymentMethodOptionsJsonString = PaymentIntentFixtures.getPaymentMethodOptionsJsonString(
                    code = PaymentMethod.Type.Link.code,
                    sfuValue = "off_session"
                )
            ),
            passthroughModeEnabled = true
        )

        val viewModel = createViewModel(
            configuration = configuration
        )

        assertThat(viewModel.uiState.value.isSettingUp).isFalse()
    }

    @Test
    fun `state respects link PMO SFU off session in payment method mode`() = runTest(dispatcher) {
        val configuration = TestFactory.LINK_CONFIGURATION.copy(
            stripeIntent = PaymentIntentFixtures.PI_SUCCEEDED.copy(
                paymentMethodOptionsJsonString = PaymentIntentFixtures.getPaymentMethodOptionsJsonString(
                    code = PaymentMethod.Type.Link.code,
                    sfuValue = "off_session"
                )
            ),
            passthroughModeEnabled = false
        )

        val viewModel = createViewModel(
            configuration = configuration
        )

        assertThat(viewModel.uiState.value.isSettingUp).isTrue()
    }

    @Test
    fun `state respects link PMO SFU on session in payment method mode`() = runTest(dispatcher) {
        val configuration = TestFactory.LINK_CONFIGURATION.copy(
            stripeIntent = PaymentIntentFixtures.PI_SUCCEEDED.copy(
                paymentMethodOptionsJsonString = PaymentIntentFixtures.getPaymentMethodOptionsJsonString(
                    code = PaymentMethod.Type.Link.code,
                    sfuValue = "on_session"
                )
            ),
            passthroughModeEnabled = false
        )

        val viewModel = createViewModel(
            configuration = configuration
        )

        assertThat(viewModel.uiState.value.isSettingUp).isTrue()
    }

    @Test
    fun `Loads default shipping address in payment method selection mode`() = runTest(dispatcher) {
        val linkAccountManager = WalletLinkAccountManager()
        linkAccountManager.listPaymentDetailsResult = Result.success(TestFactory.CONSUMER_PAYMENT_DETAILS)
        linkAccountManager.listShippingAddressesResult = Result.success(CONSUMER_SHIPPING_ADDRESSES)

        val configuration = TestFactory.LINK_CONFIGURATION.copy(
            stripeIntent = PaymentIntentFixtures.PI_REQUIRES_PAYMENT_METHOD,
            passthroughModeEnabled = false,
        )

        var linkActivityResult: LinkActivityResult? = null
        fun dismissWithResult(result: LinkActivityResult) {
            linkActivityResult = result
        }

        val viewModel = createViewModel(
            linkAccountManager = linkAccountManager,
            configuration = configuration,
            linkLaunchMode = LinkLaunchMode.PaymentMethodSelection(
                selectedPayment = null,
            ),
            dismissWithResult = ::dismissWithResult,
        )

        viewModel.onPrimaryButtonClicked()

        val completedResult = linkActivityResult as? LinkActivityResult.Completed
        assertThat(completedResult?.shippingAddress).isEqualTo(CONSUMER_SHIPPING_ADDRESSES.addresses.first())
    }

    @Test
    fun `Does not load default shipping address if not payment method selection mode`() = runTest(dispatcher) {
        val linkAccountManager = WalletLinkAccountManager()
        linkAccountManager.listPaymentDetailsResult = Result.success(TestFactory.CONSUMER_PAYMENT_DETAILS)
        linkAccountManager.listShippingAddressesResult = Result.success(CONSUMER_SHIPPING_ADDRESSES)

        val configuration = TestFactory.LINK_CONFIGURATION.copy(
            stripeIntent = PaymentIntentFixtures.PI_REQUIRES_PAYMENT_METHOD,
            passthroughModeEnabled = false,
        )

        var linkActivityResult: LinkActivityResult? = null
        fun dismissWithResult(result: LinkActivityResult) {
            linkActivityResult = result
        }

        val viewModel = createViewModel(
            linkAccountManager = linkAccountManager,
            configuration = configuration,
            linkLaunchMode = LinkLaunchMode.Full(showSecondaryButton = true),
            dismissWithResult = ::dismissWithResult,
        )

        viewModel.onPrimaryButtonClicked()

        val completedResult = linkActivityResult as? LinkActivityResult.Completed
        assertThat(completedResult?.shippingAddress).isNull()
    }

    @Test
    fun `Failure while loading default shipping address still allows completion`() = runTest(dispatcher) {
        val linkAccountManager = WalletLinkAccountManager()
        linkAccountManager.listPaymentDetailsResult = Result.success(TestFactory.CONSUMER_PAYMENT_DETAILS)
        linkAccountManager.listShippingAddressesResult = Result.failure(APIConnectionException())

        val configuration = TestFactory.LINK_CONFIGURATION.copy(
            stripeIntent = PaymentIntentFixtures.PI_REQUIRES_PAYMENT_METHOD,
            passthroughModeEnabled = false,
        )

        var linkActivityResult: LinkActivityResult? = null
        fun dismissWithResult(result: LinkActivityResult) {
            linkActivityResult = result
        }

        val viewModel = createViewModel(
            linkAccountManager = linkAccountManager,
            configuration = configuration,
            linkLaunchMode = LinkLaunchMode.PaymentMethodSelection(
                selectedPayment = null,
            ),
            dismissWithResult = ::dismissWithResult,
        )

        viewModel.onPrimaryButtonClicked()

        val completedResult = linkActivityResult as? LinkActivityResult.Completed
        assertThat(completedResult?.shippingAddress).isNull()
    }

    @Test
    fun `paymentSelectionHint is present based on enablePaymentSelectionHint`() = runTest(dispatcher) {
        listOf(
            false to null,
            true to resolvableString(R.string.stripe_wallet_prefer_debit_card_hint),
        ).forEach { (enableHint, expectedHint) ->
            val configuration = TestFactory.LINK_CONFIGURATION.copy(
                stripeIntent = PaymentIntentFixtures.PI_SUCCEEDED.copy(
                    linkFundingSources = listOf(ConsumerPaymentDetails.Card.TYPE)
                ),
                flags = mapOf("link_show_prefer_debit_card_hint" to enableHint)
            )

            val viewModel = createViewModel(
                configuration = configuration,
                linkLaunchMode = LinkLaunchMode.PaymentMethodSelection(selectedPayment = null)
            )

            assertThat(viewModel.uiState.value.paymentSelectionHint)
                .isEqualTo(expectedHint)
        }
    }

    @Test
    fun `secondaryButtonLabel is present based on canContinueWithoutLink`() = runTest(dispatcher) {
        val launchMode = LinkLaunchMode.PaymentMethodSelection(
            selectedPayment = null,
            canContinueWithoutLink = true
        )
        listOf(
            launchMode to resolvableString(R.string.stripe_wallet_continue_another_way),
            launchMode.copy(canContinueWithoutLink = false) to null,
        ).forEach { (mode, expected) ->
            assertThat(createViewModel(linkLaunchMode = mode).uiState.value.secondaryButtonLabel)
                .isEqualTo(expected)
        }
    }

    @Test
    fun `secondaryButtonLabel is absent when full mode hides the secondary button`() = runTest(dispatcher) {
        val viewModel = createViewModel(
            linkLaunchMode = LinkLaunchMode.Full(showSecondaryButton = false)
        )

        assertThat(viewModel.uiState.value.secondaryButtonLabel).isNull()
    }

    @Test
    fun `filters payment methods`() = runTest(dispatcher) {
        val (cardPayment, _, linkAccountManager) = createPaymentMethodFilterTestData()

        val viewModel = createViewModel(
            linkAccountManager = linkAccountManager,
            linkLaunchMode = createPaymentMethodSelectionMode(
                paymentMethodFilters = listOf(LinkPaymentMethodFilter.Card)
            )
        )

        advanceUntilIdle()

        assertThat(viewModel.uiState.value.paymentDetailsList).containsExactly(cardPayment)
    }

    @Test
    fun `shows all payment methods when no filter applied`() = runTest(dispatcher) {
        val (cardPayment, bankPayment, linkAccountManager) = createPaymentMethodFilterTestData()

        val viewModel = createViewModel(
            linkAccountManager = linkAccountManager,
            linkLaunchMode = createPaymentMethodSelectionMode(paymentMethodFilters = null)
        )

        advanceUntilIdle()

        assertThat(viewModel.uiState.value.paymentDetailsList).containsExactly(cardPayment, bankPayment)
    }

    @Test
    fun `navigates to PaymentMethod when Card filter results in empty list`() = runTest(dispatcher) {
        val linkAccountManager = WalletLinkAccountManager()
        linkAccountManager.listPaymentDetailsResult = Result.success(
            ConsumerPaymentDetails(paymentDetails = listOf(CONSUMER_PAYMENT_DETAILS_BANK_ACCOUNT))
        )

        val configuration = TestFactory.LINK_CONFIGURATION.copy(
            stripeIntent = PaymentIntentFixtures.PI_SUCCEEDED.copy(
                linkFundingSources = listOf(ConsumerPaymentDetails.Card.TYPE)
            )
        )

        var navigatedScreen: LinkScreen? = null

        createViewModel(
            linkAccountManager = linkAccountManager,
            configuration = configuration,
            linkLaunchMode = createPaymentMethodSelectionMode(
                paymentMethodFilters = listOf(LinkPaymentMethodFilter.Card)
            ),
            navigateAndClearStack = { screen -> navigatedScreen = screen }
        )

        advanceUntilIdle()

        assertThat(navigatedScreen).isEqualTo(LinkScreen.PaymentMethod)
    }

    @Test
    fun `presents AddBankAccount when BankAccount filter results in empty list`() = runTest(dispatcher) {
        val linkAccountManager = WalletLinkAccountManager()
        linkAccountManager.listPaymentDetailsResult = Result.success(
            ConsumerPaymentDetails(paymentDetails = listOf(TestFactory.CONSUMER_PAYMENT_DETAILS_CARD))
        )

        val configuration = TestFactory.LINK_CONFIGURATION.copy(
            stripeIntent = PaymentIntentFixtures.PI_SUCCEEDED.copy(
                linkFundingSources = listOf(ConsumerPaymentDetails.BankAccount.TYPE)
            )
        )

        val vm = createViewModel(
            linkAccount = TestFactory.LINK_ACCOUNT_WITH_PK,
            configuration = configuration,
            linkAccountManager = linkAccountManager,
            linkLaunchMode = createPaymentMethodSelectionMode(
                paymentMethodFilters = listOf(LinkPaymentMethodFilter.BankAccount)
            ),
            navigateAndClearStack = {}
        )

        assertThat(vm.uiState.value.addBankAccountState)
            .isInstanceOf(AddBankAccountState.Processing::class.java)
    }

    @Test
    fun `navigates to NoFundingSources when no payment method options available`() = runTest(dispatcher) {
        val linkAccountManager = WalletLinkAccountManager()
        linkAccountManager.listPaymentDetailsResult = Result.success(
            ConsumerPaymentDetails(paymentDetails = listOf(TestFactory.CONSUMER_PAYMENT_DETAILS_CARD))
        )

        var dismissResult: LinkActivityResult? = null
        var navigatedScreen: LinkScreen? = null
        val configuration = TestFactory.LINK_CONFIGURATION.copy(
            stripeIntent = PaymentIntentFixtures.PI_SUCCEEDED.copy(linkFundingSources = emptyList()),
            financialConnectionsAvailability = null
        )

        createViewModel(
            configuration = configuration,
            linkAccountManager = linkAccountManager,
            linkLaunchMode = createPaymentMethodSelectionMode(
                paymentMethodFilters = listOf(LinkPaymentMethodFilter.BankAccount)
            ),
            navigateAndClearStack = { screen -> navigatedScreen = screen },
            dismissWithResult = { result -> dismissResult = result }
        )

        advanceUntilIdle()

        assertThat(navigatedScreen).isEqualTo(LinkScreen.NoFundingSources)
        assertThat(dismissResult).isNull()
    }

    @Test
    fun `dismisses with Canceled when financial connections canceled with empty payment list`() = runTest(dispatcher) {
        val linkAccountManager = WalletLinkAccountManager()
        linkAccountManager.listPaymentDetailsResult = Result.success(
            ConsumerPaymentDetails(paymentDetails = emptyList())
        )

        var dismissResult: LinkActivityResult? = null
        val viewModel = createViewModel(
            linkAccountManager = linkAccountManager,
            dismissWithResult = { result -> dismissResult = result }
        )

        advanceUntilIdle()
        viewModel.onFinancialConnectionsResult(FinancialConnectionsSheetResult.Canceled)

        assertThat(dismissResult).isInstanceOf(LinkActivityResult.Canceled::class.java)
    }

    private data class PaymentMethodFilterTestData(
        val cardPayment: ConsumerPaymentDetails.Card,
        val bankPayment: ConsumerPaymentDetails.BankAccount,
        val linkAccountManager: WalletLinkAccountManager
    )

    private fun createPaymentMethodFilterTestData(): PaymentMethodFilterTestData {
        val cardPayment = TestFactory.CONSUMER_PAYMENT_DETAILS_CARD
        val bankPayment = CONSUMER_PAYMENT_DETAILS_BANK_ACCOUNT
        val linkAccountManager = WalletLinkAccountManager()
        linkAccountManager.listPaymentDetailsResult = Result.success(
            ConsumerPaymentDetails(paymentDetails = listOf(cardPayment, bankPayment))
        )
        return PaymentMethodFilterTestData(cardPayment, bankPayment, linkAccountManager)
    }

    private val defaultUsBillingAddress = PaymentSheet.Address(
        line1 = "1 Main St",
        city = "Seattle",
        state = "WA",
        postalCode = "12312",
        country = "US",
    )

    private fun PaymentSheet.Address.toConsumerBillingAddress(): ConsumerPaymentDetails.BillingAddress {
        return ConsumerPaymentDetails.BillingAddress(
            name = null,
            line1 = line1,
            line2 = line2,
            locality = city,
            administrativeArea = state,
            postalCode = postalCode,
            countryCode = country?.let { CountryCode.create(it) },
        )
    }

    private fun automaticTaxSession(amount: Long): CheckoutSessionResponse {
        return CheckoutSessionResponseFactory.create(
            amount = amount,
            automaticTaxEnabled = true,
            taxAddressSource = CheckoutSessionResponse.TaxAddressSource.BILLING,
        )
    }

    private fun createPaymentMethodSelectionMode(
        selectedPayment: ConsumerPaymentDetails.PaymentDetails? = null,
        paymentMethodFilters: List<LinkPaymentMethodFilter>? = null
    ) = LinkLaunchMode.PaymentMethodSelection(
        selectedPayment = selectedPayment,
        paymentMethodFilters = paymentMethodFilters
    )

    private fun createViewModel(
        linkAccount: LinkAccount = TestFactory.LINK_ACCOUNT,
        linkAccountManager: WalletLinkAccountManager = WalletLinkAccountManager(),
        navigationManager: NavigationManager = TestNavigationManager(),
        logger: Logger = FakeLogger(),
        linkConfirmationHandler: LinkConfirmationHandler = FakeLinkConfirmationHandler(),
        dismissalCoordinator: LinkDismissalCoordinator = RealLinkDismissalCoordinator(),
        navigateAndClearStack: (route: LinkScreen) -> Unit = {},
        dismissWithResult: (LinkActivityResult) -> Unit = {},
        configuration: LinkConfiguration = TestFactory.LINK_CONFIGURATION,
        linkLaunchMode: LinkLaunchMode = LinkLaunchMode.Full(showSecondaryButton = true),
        linkTotalUpdater: LinkTotalUpdater = LinkTotalUpdaterFactory.disabled(),
        requiresBillingAddressForAutomaticTax: Boolean = false,
    ): WalletViewModel {
        return WalletViewModel(
            configuration = configuration,
            linkAccount = linkAccount,
            linkAccountManager = linkAccountManager,
            logger = logger,
            navigateAndClearStack = navigateAndClearStack,
            dismissWithResult = dismissWithResult,
            navigationManager = navigationManager,
            dismissalCoordinator = dismissalCoordinator,
            completeLinkFlow = DefaultCompleteLinkFlow(
                linkConfirmationHandler = linkConfirmationHandler,
                linkAccountManager = linkAccountManager,
                dismissalCoordinator = dismissalCoordinator,
                linkLaunchMode = linkLaunchMode
            ),
            linkLaunchMode = linkLaunchMode,
            linkTotalUpdater = linkTotalUpdater,
            requiresBillingAddressForAutomaticTax = requiresBillingAddressForAutomaticTax,
            addPaymentMethodOptions = AddPaymentMethodOptions(
                linkAccount = linkAccount,
                configuration = configuration,
                linkLaunchMode = linkLaunchMode
            )
        ).also { viewModelStoreRule.track(it) }
    }

    private suspend fun testAddBankAccount(
        linkAccount: LinkAccount = TestFactory.LINK_ACCOUNT_WITH_PK,
        validate: suspend TurbineTestContext<WalletUiState>.(WalletViewModel, WalletLinkAccountManager) -> Unit,
    ) {
        val linkAccountManager = WalletLinkAccountManager()
        val vm = createViewModel(
            linkAccount = linkAccount,
            linkAccountManager = linkAccountManager,
        )
        vm.onExpandedChanged(true)

        vm.uiState.test { validate(vm, linkAccountManager) }
    }

    private fun mockFinancialConnectionsSession(): FinancialConnectionsSession {
        val financialConnectionsSession = mock<FinancialConnectionsSession>()
        whenever(financialConnectionsSession.id).thenReturn("123")
        whenever(financialConnectionsSession.accounts).thenReturn(
            FinancialConnectionsAccountList(
                data = listOf(TestFactory.FINANCIAL_CONNECTIONS_CHECKING_ACCOUNT),
                hasMore = false,
                url = "url",
            )
        )
        return financialConnectionsSession
    }

    companion object {
        private val CARD_PROCESSING_DELAY = 1.seconds
        private val CARD_PROCESSING_COMPLETION_TIME = 1.1.seconds
    }
}

private open class WalletLinkAccountManager : FakeLinkAccountManager() {
    val listPaymentDetailsCalls = arrayListOf<Set<String>>()
    val updatePaymentDetailsCalls = arrayListOf<ConsumerPaymentDetailsUpdateParams>()
    val deletePaymentDetailsCalls = arrayListOf<String>()

    override suspend fun listPaymentDetails(paymentMethodTypes: Set<String>): Result<ConsumerPaymentDetails> {
        listPaymentDetailsCalls.add(paymentMethodTypes)
        return super.listPaymentDetails(paymentMethodTypes)
    }

    override suspend fun updatePaymentDetails(
        updateParams: ConsumerPaymentDetailsUpdateParams,
        phone: String?
    ): Result<ConsumerPaymentDetails> {
        updatePaymentDetailsCalls.add(updateParams)
        return super.updatePaymentDetails(updateParams, phone)
    }

    override suspend fun deletePaymentDetails(paymentDetailsId: String): Result<Unit> {
        deletePaymentDetailsCalls.add(paymentDetailsId)
        return super.deletePaymentDetails(paymentDetailsId)
    }
}
