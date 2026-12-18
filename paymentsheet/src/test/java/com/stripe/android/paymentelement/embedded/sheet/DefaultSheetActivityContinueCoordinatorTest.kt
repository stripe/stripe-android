package com.stripe.android.paymentelement.embedded.sheet

import androidx.lifecycle.SavedStateHandle
import app.cash.turbine.Turbine
import com.google.common.truth.Truth.assertThat
import com.stripe.android.checkout.CheckoutSessionPreview
import com.stripe.android.checkout.CheckoutSessionTaxRegionUpdater
import com.stripe.android.checkout.analytics.FakeCheckoutAnalyticsReporter
import com.stripe.android.checkout.analytics.LocalOperation
import com.stripe.android.checkouttesting.DEFAULT_CHECKOUT_SESSION_ID
import com.stripe.android.checkouttesting.checkoutUpdate
import com.stripe.android.common.exception.stripeErrorMessage
import com.stripe.android.core.networking.ApiRequest
import com.stripe.android.core.networking.DefaultStripeNetworkClient
import com.stripe.android.link.LinkAccountUpdate
import com.stripe.android.link.account.LinkAccountHolder
import com.stripe.android.lpmfoundations.paymentmethod.IntegrationMetadata
import com.stripe.android.lpmfoundations.paymentmethod.PaymentMethodMetadata
import com.stripe.android.lpmfoundations.paymentmethod.PaymentMethodMetadataFactory
import com.stripe.android.lpmfoundations.paymentmethod.PaymentMethodMetadataFixtures.DEFAULT_API_CONFIG
import com.stripe.android.model.Address
import com.stripe.android.model.PaymentMethodFixtures
import com.stripe.android.networktesting.NetworkRule
import com.stripe.android.networktesting.testBodyFromFile
import com.stripe.android.paymentelement.embedded.DefaultEmbeddedSelectionHolder
import com.stripe.android.paymentelement.embedded.EmbeddedActivityResult
import com.stripe.android.paymentelement.embedded.EmbeddedLaunchMode
import com.stripe.android.paymentelement.embedded.EmbeddedSelectionHolder
import com.stripe.android.paymentelement.embedded.SheetAction
import com.stripe.android.paymentelement.embedded.SheetBehavior
import com.stripe.android.paymentelement.embedded.SheetSyncedState
import com.stripe.android.paymentsheet.FakeCustomerStateHolder
import com.stripe.android.paymentsheet.addresselement.FakeStripeAutocompleteRepository
import com.stripe.android.paymentsheet.addresselement.PaymentElementAutocompleteAddressInteractor
import com.stripe.android.paymentsheet.addresselement.PlaceDetailsResult
import com.stripe.android.paymentsheet.addresselement.StripeProxyAddress
import com.stripe.android.paymentsheet.addresselement.analytics.FakeAddressLauncherEventReporter
import com.stripe.android.paymentsheet.analytics.EventReporter
import com.stripe.android.paymentsheet.analytics.FakeEventReporter
import com.stripe.android.paymentsheet.model.PaymentSelection
import com.stripe.android.paymentsheet.repositories.CheckoutSessionRepository
import com.stripe.android.paymentsheet.repositories.CheckoutSessionResponse
import com.stripe.android.paymentsheet.repositories.CheckoutSessionResponseFactory
import com.stripe.android.paymentsheet.repositories.CheckoutStripeRepositoryFactory
import com.stripe.android.paymentsheet.verticalmode.FakeManageScreenInteractor
import com.stripe.android.paymentsheet.verticalmode.FakePaymentMethodVerticalLayoutInteractor
import com.stripe.android.uicore.elements.AutocompleteAddressInteractor
import com.stripe.android.utils.FakeFraudDetectionDataRepository
import kotlinx.coroutines.cancel
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import javax.inject.Provider

@OptIn(CheckoutSessionPreview::class)
@RunWith(RobolectricTestRunner::class)
internal class DefaultSheetActivityContinueCoordinatorTest {

    @get:Rule
    val networkRule = NetworkRule()

    @Test
    fun `flow controller continue reports selection once and returns complete synchronously`() = runScenario(
        paymentMethodMetadata = PaymentMethodMetadataFactory.create(),
        sheetBehavior = SheetBehaviorTestFactory.flowController(),
        launchMode = EmbeddedLaunchMode.PaymentOptions,
    ) {
        continueCoordinator.onContinue()

        assertThat(eventReporter.selectPaymentOptionCalls.awaitItem())
            .isEqualTo(PaymentMethodFixtures.CARD_PAYMENT_SELECTION)
        eventReporter.selectPaymentOptionCalls.expectNoEvents()
        assertThat(stateHolder.resultTurbine.awaitItem()).isEqualTo(
            completeResult(checkoutSessionResponse = null)
        )
        stateHolder.updateProcessingTurbine.expectNoEvents()
    }

    @Test
    fun `flow controller saved row tap reports selection once and returns it`() = runScenario(
        paymentMethodMetadata = PaymentMethodMetadataFactory.create(),
        selection = null,
    ) {
        val savedSelection = PaymentSelection.Saved(PaymentMethodFixtures.CARD_PAYMENT_METHOD)

        savedRowTapHandler.select(savedSelection, isUserInput = true)

        assertThat(eventReporter.selectPaymentOptionCalls.awaitItem()).isEqualTo(savedSelection)
        assertThat(stateHolder.resultTurbine.awaitItem()).isEqualTo(
            completeResult(selection = savedSelection, checkoutSessionResponse = null)
        )
    }

    @Test
    fun `flow controller horizontal wallet tap reports selection once and returns it`() = runScenario(
        paymentMethodMetadata = PaymentMethodMetadataFactory.create(),
        selection = null,
    ) {
        savedRowTapHandler.select(PaymentSelection.GooglePay, isUserInput = true)

        assertThat(eventReporter.selectPaymentOptionCalls.awaitItem()).isEqualTo(PaymentSelection.GooglePay)
        assertThat(stateHolder.resultTurbine.awaitItem()).isEqualTo(
            completeResult(selection = PaymentSelection.GooglePay, checkoutSessionResponse = null)
        )
    }

    @Test
    fun `flow controller vertical saved selection reports only on Continue`() = runScenario(
        paymentMethodMetadata = PaymentMethodMetadataFactory.create(),
        selection = null,
    ) {
        val savedSelection = PaymentSelection.Saved(PaymentMethodFixtures.CARD_PAYMENT_METHOD)
        savedRowTapHandler.updateSelection(savedSelection, isUserInput = true)
        eventReporter.selectPaymentOptionCalls.expectNoEvents()
        stateHolder.resultTurbine.expectNoEvents()

        continueCoordinator.onContinue()

        assertThat(eventReporter.selectPaymentOptionCalls.awaitItem()).isEqualTo(savedSelection)
        assertThat(stateHolder.resultTurbine.awaitItem()).isEqualTo(
            completeResult(selection = savedSelection, checkoutSessionResponse = null)
        )
    }

    @Test
    fun `flow controller saved method requiring confirmation reports only on Continue`() = runScenario(
        paymentMethodMetadata = PaymentMethodMetadataFactory.create(),
        selection = null,
    ) {
        val savedSelection = PaymentSelection.Saved(PaymentMethodFixtures.US_BANK_ACCOUNT)
        savedRowTapHandler.select(savedSelection, isUserInput = true)
        eventReporter.selectPaymentOptionCalls.expectNoEvents()
        stateHolder.resultTurbine.expectNoEvents()

        continueCoordinator.onContinue()

        assertThat(eventReporter.selectPaymentOptionCalls.awaitItem()).isEqualTo(savedSelection)
        assertThat(stateHolder.resultTurbine.awaitItem()).isEqualTo(
            completeResult(selection = savedSelection, checkoutSessionResponse = null)
        )
    }

    @Test
    fun `flow controller Continue reports a restored saved selection once`() = runScenario(
        paymentMethodMetadata = PaymentMethodMetadataFactory.create(),
        selection = PaymentSelection.Saved(PaymentMethodFixtures.CARD_PAYMENT_METHOD),
    ) {
        continueCoordinator.onContinue()

        assertThat(eventReporter.selectPaymentOptionCalls.awaitItem()).isEqualTo(selectionHolder.selection.value)
        assertThat(stateHolder.resultTurbine.awaitItem()).isEqualTo(
            completeResult(selection = selectionHolder.selection.value, checkoutSessionResponse = null)
        )
    }

    @Test
    fun `continue without tax region update is ignored while processing`() = runScenario(
        paymentMethodMetadata = PaymentMethodMetadataFactory.create(),
    ) {
        stateHolder.updateState { it.copy(isProcessing = true) }

        continueCoordinator.onContinue()

        stateHolder.resultTurbine.expectNoEvents()
        stateHolder.updateProcessingTurbine.expectNoEvents()
    }

    @Test
    fun `repeated continue is ignored before tax region update coroutine starts`() {
        networkRule.checkoutUpdate { response ->
            response.testBodyFromFile("checkout-session-init.json")
        }

        runScenario(paymentMethodMetadata = CHECKOUT_SESSION_METADATA) {
            continueCoordinator.onContinue()

            assertThat(eventReporter.selectPaymentOptionCalls.awaitItem())
                .isEqualTo(PaymentMethodFixtures.CARD_PAYMENT_SELECTION)
            assertThat(stateHolder.state.value.isProcessing).isTrue()
            assertThat(stateHolder.updateProcessingTurbine.awaitItem()).isTrue()

            continueCoordinator.onContinue()

            stateHolder.updateProcessingTurbine.expectNoEvents()
            stateHolder.resultTurbine.expectNoEvents()
            testScope.runCurrent()

            val result = stateHolder.resultTurbine.awaitItem() as EmbeddedActivityResult.SelectionReturned
            assertThat(result.checkoutSessionResponse?.id).isEqualTo(DEFAULT_CHECKOUT_SESSION_ID)
            stateHolder.resultTurbine.expectNoEvents()
            stateHolder.updateProcessingTurbine.expectNoEvents()
        }
    }

    @Test
    fun `successful tax region update returns updated response`() {
        networkRule.checkoutUpdate { response ->
            response.testBodyFromFile("checkout-session-init.json")
        }

        runScenario(paymentMethodMetadata = CHECKOUT_SESSION_METADATA) {
            continueCoordinator.onContinue()
            assertThat(eventReporter.selectPaymentOptionCalls.awaitItem())
                .isEqualTo(PaymentMethodFixtures.CARD_PAYMENT_SELECTION)
            selectionHolder.setSelection(PaymentMethodFixtures.CASHAPP_PAYMENT_SELECTION)
            testScope.runCurrent()

            assertThat(stateHolder.updateProcessingTurbine.awaitItem()).isTrue()
            val result = stateHolder.resultTurbine.awaitItem() as EmbeddedActivityResult.SelectionReturned
            assertThat(result).isEqualTo(
                completeResult(
                    selection = PaymentMethodFixtures.CARD_PAYMENT_SELECTION,
                    checkoutSessionResponse = result.checkoutSessionResponse,
                )
            )
            assertThat(result.checkoutSessionResponse?.id).isEqualTo(DEFAULT_CHECKOUT_SESSION_ID)
        }
    }

    @Test
    fun `failed tax region update shows error and allows retry`() {
        networkRule.checkoutUpdate { response ->
            response.setResponseCode(400)
            response.setBody("""{"error":{"message":"$ERROR_MESSAGE"}}""")
        }

        runScenario(paymentMethodMetadata = CHECKOUT_SESSION_METADATA) {
            continueCoordinator.onContinue()
            assertThat(eventReporter.selectPaymentOptionCalls.awaitItem())
                .isEqualTo(PaymentMethodFixtures.CARD_PAYMENT_SELECTION)
            testScope.runCurrent()

            assertThat(stateHolder.updateProcessingTurbine.awaitItem()).isTrue()
            assertThat(stateHolder.updateProcessingTurbine.awaitItem()).isFalse()
            assertThat(stateHolder.updateErrorTurbine.awaitItem())
                .isEqualTo(IllegalStateException(ERROR_MESSAGE).stripeErrorMessage())
            stateHolder.resultTurbine.expectNoEvents()
            assertThat(stateHolder.state.value.isProcessing).isFalse()

            networkRule.checkoutUpdate { response ->
                response.testBodyFromFile("checkout-session-init.json")
            }
            continueCoordinator.onContinue()
            assertThat(eventReporter.selectPaymentOptionCalls.awaitItem())
                .isEqualTo(PaymentMethodFixtures.CARD_PAYMENT_SELECTION)
            testScope.runCurrent()

            assertThat(stateHolder.updateProcessingTurbine.awaitItem()).isTrue()
            val result = stateHolder.resultTurbine.awaitItem() as EmbeddedActivityResult.SelectionReturned
            assertThat(result.checkoutSessionResponse?.id).isEqualTo(DEFAULT_CHECKOUT_SESSION_ID)
        }
    }

    @Test
    fun `Continue does not start a tax update during queued Manage navigation and works after returning`() {
        val updateCalls = Turbine<Unit>()
        val response = CheckoutSessionResponseFactory.create()
        runScenario(
            paymentMethodMetadata = CHECKOUT_SESSION_METADATA,
            taxRegionUpdater = SheetTaxRegionUpdater { _, _, _ ->
                updateCalls.add(Unit)
                Result.success(response)
            },
        ) {
            val manageInteractor = FakeManageScreenInteractor()
            val manageScreen = EmbeddedNavigator.Screen.ManageAll(manageInteractor)
            navigator.performAction(EmbeddedNavigator.Action.GoToScreen(manageScreen))
            eventReporter.showManageSavedPaymentMethods.expectNoEvents()
            assertThat(navigator.screen.value).isInstanceOf(EmbeddedNavigator.Screen.VerticalPaymentOptions::class.java)

            continueCoordinator.onContinue()
            testScope.runCurrent()

            assertThat(stateHolder.state.value.isProcessing).isFalse()
            stateHolder.updateProcessingTurbine.expectNoEvents()
            stateHolder.resultTurbine.expectNoEvents()
            updateCalls.expectNoEvents()

            testScope.advanceTimeBy(250)
            testScope.runCurrent()
            assertThat(navigator.screen.value).isSameInstanceAs(manageScreen)
            assertThat(eventReporter.showManageSavedPaymentMethods.awaitItem()).isEqualTo(Unit)
            navigator.performAction(EmbeddedNavigator.Action.Back)
            assertThat(manageInteractor.closeCalls.awaitItem()).isEqualTo(Unit)
            manageInteractor.validate()

            continueCoordinator.onContinue()
            assertThat(eventReporter.selectPaymentOptionCalls.awaitItem())
                .isEqualTo(PaymentMethodFixtures.CARD_PAYMENT_SELECTION)
            testScope.runCurrent()

            assertThat(stateHolder.updateProcessingTurbine.awaitItem()).isTrue()
            assertThat(updateCalls.awaitItem()).isEqualTo(Unit)
            assertThat(stateHolder.resultTurbine.awaitItem()).isEqualTo(
                completeResult(checkoutSessionResponse = response)
            )
        }
        updateCalls.ensureAllEventsConsumed()
    }

    @Test
    fun `embedded continue does not report a payment option selection`() = runScenario(
        paymentMethodMetadata = PaymentMethodMetadataFactory.create(),
        sheetBehavior = SheetBehaviorTestFactory.embedded(),
        launchMode = EmbeddedLaunchMode.PaymentOptions,
    ) {
        continueCoordinator.onContinue()

        eventReporter.selectPaymentOptionCalls.expectNoEvents()
        assertThat(stateHolder.resultTurbine.awaitItem()).isEqualTo(
            completeResult(checkoutSessionResponse = null)
        )
    }

    @Test
    fun `form continue does not report a payment option selection`() = runScenario(
        paymentMethodMetadata = PaymentMethodMetadataFactory.create(),
        launchMode = EmbeddedLaunchMode.Form("card"),
    ) {
        continueCoordinator.onContinue()

        assertThat(stateHolder.resultTurbine.awaitItem().launchMode).isEqualTo(EmbeddedLaunchMode.Form("card"))
        eventReporter.selectPaymentOptionCalls.expectNoEvents()
    }

    @Test
    fun `continue without a selection does not report a payment option selection`() = runScenario(
        paymentMethodMetadata = PaymentMethodMetadataFactory.create(),
        selection = null,
    ) {
        continueCoordinator.onContinue()

        val result = stateHolder.resultTurbine.awaitItem() as EmbeddedActivityResult.SelectionReturned
        assertThat(result.selection).isNull()
        eventReporter.selectPaymentOptionCalls.expectNoEvents()
    }

    @Test
    fun `continue returns the address filled by autocomplete`() = runScenario(
        paymentMethodMetadata = PaymentMethodMetadataFactory.create(),
    ) {
        autocompleteRepository.detailsResult = Result.success(
            PlaceDetailsResult(
                StripeProxyAddress(
                    line1 = "123 Main St",
                    line2 = null,
                    city = "San Francisco",
                    state = "CA",
                    postalCode = "94107",
                    country = "US",
                )
            )
        )
        autocompleteFactory.create().onPredictionSelected("place_1")
        testScope.runCurrent()
        val detailsCall = autocompleteRepository.fetchPlaceDetailsCalls.awaitItem()
        assertThat(detailsCall.placeId).isEqualTo("place_1")
        assertThat(addressEventReporter.autocompleteDetailsFetchStartedCalls.awaitItem()).isEqualTo(Unit)
        val selectedCall = addressEventReporter.autocompleteSelectedCalls.awaitItem()
        assertThat(selectedCall.placeId).isEqualTo("place_1")
        assertThat(selectedCall.sessionToken).isEqualTo(detailsCall.sessionToken)

        continueCoordinator.onContinue()

        assertThat(eventReporter.selectPaymentOptionCalls.awaitItem())
            .isEqualTo(PaymentMethodFixtures.CARD_PAYMENT_SELECTION)
        val result = stateHolder.resultTurbine.awaitItem() as EmbeddedActivityResult.SelectionReturned
        assertThat(result.autocompleteFilledAddress).isEqualTo(
            Address(
                line1 = "123 Main St",
                city = "San Francisco",
                state = "CA",
                postalCode = "94107",
                country = "US",
            )
        )
    }

    @Test
    fun `analytics mode follows the sheet host`() {
        assertThat(SheetBehaviorModule.provideEventReporterMode(SheetBehaviorTestFactory.flowController()))
            .isEqualTo(EventReporter.Mode.Custom)
        assertThat(SheetBehaviorModule.provideEventReporterMode(SheetBehaviorTestFactory.embedded()))
            .isEqualTo(EventReporter.Mode.Embedded)
        assertThat(SheetBehaviorModule.provideEventReporterMode(SheetBehaviorTestFactory.paymentSheet()))
            .isEqualTo(EventReporter.Mode.Complete)
    }

    @Suppress("LongMethod")
    private fun runScenario(
        paymentMethodMetadata: PaymentMethodMetadata,
        selection: PaymentSelection? = PaymentMethodFixtures.CARD_PAYMENT_SELECTION,
        launchMode: EmbeddedLaunchMode = LAUNCH_MODE,
        sheetBehavior: SheetBehavior = SheetBehaviorTestFactory.flowController(),
        taxRegionUpdater: SheetTaxRegionUpdater = SheetTaxRegionUpdater(checkoutSessionTaxRegionUpdater()),
        block: suspend Scenario.() -> Unit,
    ) = runTest {
        val selectionHolder = DefaultEmbeddedSelectionHolder(SavedStateHandle()).apply {
            setSelection(selection)
        }
        val customerStateHolder = FakeCustomerStateHolder()
        val stateHolder = FakeSheetActivityStateHolder()
        val eventReporter = FakeEventReporter()
        val interactor = FakePaymentMethodVerticalLayoutInteractor.create()
        val navigator = EmbeddedNavigator(
            coroutineScope = backgroundScope,
            initialScreen = EmbeddedNavigator.Screen.VerticalPaymentOptions(
                interactor = interactor,
                sheetActivityState = stateHolder.state,
                onContinueClick = {},
                onPrimaryButtonDisabledClick = {},
                onProcessingCompleted = {},
            ),
            eventReporter = eventReporter,
            sheetAnalytics = EmbeddedSheetAnalytics(SavedStateHandle(), eventReporter),
            launchMode = EmbeddedLaunchMode.PaymentOptions,
        )
        assertThat(eventReporter.showNewPaymentOptionsCalls.awaitItem()).isEqualTo(Unit)
        val autocompleteRepository = FakeStripeAutocompleteRepository()
        val addressEventReporter = FakeAddressLauncherEventReporter()
        val autocompleteFactory = PaymentElementAutocompleteAddressInteractor.Factory(
            autocompleteConfig = AutocompleteAddressInteractor.Config(setOf("US")),
            stripeAutocompleteRepository = autocompleteRepository,
            coroutineScope = backgroundScope,
            shouldUseAutocompleteProxyEndpointsProvider = { true },
            eventReporter = addressEventReporter,
        )
        val continueCoordinator = DefaultSheetActivityContinueCoordinator(
            taxRegionUpdater = taxRegionUpdater,
            paymentMethodMetadata = paymentMethodMetadata,
            stateHolder = stateHolder,
            selectionHolder = selectionHolder,
            customerStateHolder = customerStateHolder,
            linkAccountHolder = LinkAccountHolder(SavedStateHandle()),
            launchMode = launchMode,
            eventReporter = eventReporter,
            sheetBehavior = sheetBehavior,
            autocompleteAddressInteractorFactory = autocompleteFactory,
            embeddedNavigatorProvider = Provider { navigator },
            coroutineScope = this,
        )

        Scenario(
            continueCoordinator = continueCoordinator,
            stateHolder = stateHolder,
            selectionHolder = selectionHolder,
            customerStateHolder = customerStateHolder,
            testScope = this,
            navigator = navigator,
            eventReporter = eventReporter,
            savedRowTapHandler = SavedRowTapHandler(
                sheetAction = SheetAction.Continue,
                selectionHolder = selectionHolder,
                continueCoordinator = continueCoordinator,
                eventReporter = eventReporter,
            ),
            autocompleteRepository = autocompleteRepository,
            addressEventReporter = addressEventReporter,
            autocompleteFactory = autocompleteFactory,
        ).block()

        backgroundScope.cancel()
        assertThat(interactor.closeCalls.awaitItem()).isEqualTo(Unit)
        interactor.validate()
        eventReporter.validate()
        stateHolder.validate()
        customerStateHolder.validate()
        autocompleteRepository.ensureAllEventsConsumed()
        addressEventReporter.validate()
    }

    private fun checkoutSessionTaxRegionUpdater(): CheckoutSessionTaxRegionUpdater {
        val analyticsReporter = FakeCheckoutAnalyticsReporter()
        val checkoutSessionRepository = CheckoutSessionRepository(
            elementsSessionClientParams = CheckoutStripeRepositoryFactory.clientParams(),
            fraudDetectionDataRepository = FakeFraudDetectionDataRepository.create(),
            stripeNetworkClient = DefaultStripeNetworkClient(),
            analyticsReporter = analyticsReporter,
            apiRequestOptionsProvider = {
                ApiRequest.Options(
                    apiKey = DEFAULT_API_CONFIG.publishableKey,
                    stripeAccount = DEFAULT_API_CONFIG.stripeAccountId,
                )
            },
        )

        return CheckoutSessionTaxRegionUpdater(
            checkoutSessionRepository,
            localOperationFactory = LocalOperation.Factory { operation, params ->
                LocalOperation(operation, params, analyticsReporter)
            },
        )
    }

    private data class Scenario(
        val continueCoordinator: DefaultSheetActivityContinueCoordinator,
        val stateHolder: FakeSheetActivityStateHolder,
        val selectionHolder: EmbeddedSelectionHolder,
        val customerStateHolder: FakeCustomerStateHolder,
        val testScope: TestScope,
        val navigator: EmbeddedNavigator,
        val eventReporter: FakeEventReporter,
        val savedRowTapHandler: SavedRowTapHandler,
        val autocompleteRepository: FakeStripeAutocompleteRepository,
        val addressEventReporter: FakeAddressLauncherEventReporter,
        val autocompleteFactory: PaymentElementAutocompleteAddressInteractor.Factory,
    ) {
        fun completeResult(
            selection: PaymentSelection? = PaymentMethodFixtures.CARD_PAYMENT_SELECTION,
            checkoutSessionResponse: CheckoutSessionResponse?,
        ): EmbeddedActivityResult.SelectionReturned {
            return EmbeddedActivityResult.SelectionReturned(
                selection = selection,
                synced = SheetSyncedState(
                    customerState = customerStateHolder.customer.value,
                    linkAccountInfo = LinkAccountUpdate.Value(null),
                    previousNewSelections = selectionHolder.previousNewSelections,
                ),
                checkoutSessionResponse = checkoutSessionResponse,
                launchMode = LAUNCH_MODE,
            )
        }
    }

    private companion object {
        const val ERROR_MESSAGE = "Tax region update failed"
        val LAUNCH_MODE = EmbeddedLaunchMode.PaymentOptions
        val CHECKOUT_SESSION_METADATA = PaymentMethodMetadataFactory.create(
            integrationMetadata = IntegrationMetadata.CheckoutSession(
                collectedEmail = null,
                instancesKey = "test_instances_key",
                checkoutSessionResponse = CheckoutSessionResponseFactory.create(
                    automaticTaxEnabled = true,
                    taxAddressSource = CheckoutSessionResponse.TaxAddressSource.BILLING,
                ),
            )
        )
    }
}
