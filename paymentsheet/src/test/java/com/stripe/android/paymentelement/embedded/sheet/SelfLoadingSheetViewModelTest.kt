package com.stripe.android.paymentelement.embedded.sheet

import androidx.lifecycle.SavedStateHandle
import app.cash.turbine.Turbine
import com.google.common.truth.Truth.assertThat
import com.stripe.android.common.model.asCommonConfiguration
import com.stripe.android.link.LinkAccountUpdate
import com.stripe.android.link.TestFactory
import com.stripe.android.link.account.LinkAccountHolder
import com.stripe.android.model.LinkBrand
import com.stripe.android.model.PaymentMethodFixtures
import com.stripe.android.model.StripeIntent
import com.stripe.android.paymentelement.embedded.SheetSource
import com.stripe.android.paymentsheet.PaymentSheet
import com.stripe.android.paymentsheet.PaymentSheetFixtures
import com.stripe.android.paymentsheet.analytics.FakeEventReporter
import com.stripe.android.paymentsheet.model.PaymentSelection
import com.stripe.android.paymentsheet.state.CustomerState
import com.stripe.android.paymentsheet.state.PaymentElementLoader
import com.stripe.android.paymentsheet.state.PaymentSheetLoadingException
import com.stripe.android.testing.CoroutineTestRule
import com.stripe.android.utils.FakePaymentElementLoader
import com.stripe.android.utils.FakePaymentMethodMessagePromotionsHelper
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.isActive
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Rule
import org.junit.Test

internal class SelfLoadingSheetViewModelTest {
    private val testDispatcher = UnconfinedTestDispatcher()

    @get:Rule
    val coroutineTestRule = CoroutineTestRule(testDispatcher)

    @Test
    fun `loads with the self-loading source inputs`() = runScenario {
        assertThat(initializationMode).isEqualTo(SOURCE.initializationMode)
        assertThat(loader.lastIntegrationConfiguration).isEqualTo(
            PaymentElementLoader.Configuration.PaymentSheet(SOURCE.configuration)
        )
    }

    @Test
    fun `successful load emits loaded source`() = runScenario(
        linkAccountInfo = LinkAccountUpdate.Value(TestFactory.LINK_ACCOUNT),
        customer = PaymentSheetFixtures.EMPTY_CUSTOMER_STATE,
        paymentSelection = PaymentMethodFixtures.CARD_PAYMENT_SELECTION,
    ) {
        val loaded = viewModel.state.value as SelfLoadingSheetViewModel.State.Loaded
        assertThat(loaded.source.configuration).isEqualTo(SOURCE.configuration.asCommonConfiguration())
        assertThat(loaded.source.initialState.selection).isEqualTo(PaymentMethodFixtures.CARD_PAYMENT_SELECTION)
        assertThat(loaded.source.initialState.customerState).isEqualTo(PaymentSheetFixtures.EMPTY_CUSTOMER_STATE)
        assertThat(loaded.source.initialState.linkAccountInfo)
            .isEqualTo(LinkAccountUpdate.Value(TestFactory.LINK_ACCOUNT))
        assertThat(loaded.source.initialState.previousNewSelections.isEmpty).isTrue()
        assertThat(loaded.source.initialState.promotions)
            .isEqualTo(FakePaymentMethodMessagePromotionsHelper.promotions)
    }

    @Test
    fun `google pay selection is not used as the initial selection`() = runScenario(
        paymentSelection = PaymentSelection.GooglePay,
    ) {
        val loaded = viewModel.state.value as SelfLoadingSheetViewModel.State.Loaded
        assertThat(loaded.source.initialState.selection).isNull()
    }

    @Test
    fun `link selection is not used as the initial selection`() = runScenario(
        paymentSelection = PaymentSelection.Link(brand = LinkBrand.Link),
    ) {
        val loaded = viewModel.state.value as SelfLoadingSheetViewModel.State.Loaded
        assertThat(loaded.source.initialState.selection).isNull()
    }

    @Test
    fun `load failure emits failed state`() = runScenario(shouldFail = true) {
        val failed = viewModel.state.value as SelfLoadingSheetViewModel.State.Failed
        assertThat(failed.error).hasMessageThat().isEqualTo("oh no")
    }

    @Test
    fun `validation error emits failed state`() = runScenario(
        validationError = PaymentSheetLoadingException.PaymentIntentInTerminalState(StripeIntent.Status.Succeeded),
    ) {
        val failed = viewModel.state.value as SelfLoadingSheetViewModel.State.Failed
        assertThat(failed.error).isInstanceOf(PaymentSheetLoadingException.PaymentIntentInTerminalState::class.java)
    }

    @Test
    fun `user cancellation reports dismiss`() = runScenario {
        viewModel.onUserCancelled()

        assertThat(eventReporter.dismissCalls.awaitItem()).isEqualTo(Unit)
    }

    @Test
    fun `handing off the loaded source cancels the scope`() = runScenario {
        assertThat(customViewModelScope.isActive).isTrue()

        viewModel.onLoadedSourceHandedOff()

        assertThat(customViewModelScope.isActive).isFalse()
    }

    private fun runScenario(
        shouldFail: Boolean = false,
        linkAccountInfo: LinkAccountUpdate.Value = LinkAccountUpdate.Value(null),
        customer: CustomerState? = null,
        paymentSelection: PaymentSelection? = null,
        validationError: PaymentSheetLoadingException? = null,
        block: suspend Scenario.() -> Unit,
    ) = runTest(testDispatcher) {
        val initializationModeCalls = Turbine<PaymentElementLoader.InitializationMode>()
        val loader = FakePaymentElementLoader(
            shouldFail = shouldFail,
            customer = customer,
            paymentSelection = paymentSelection,
            validationError = validationError,
            initializationModeRecorder = initializationModeCalls,
        )
        val eventReporter = FakeEventReporter()
        val customViewModelScope = CoroutineScope(testDispatcher)
        val viewModel = SelfLoadingSheetViewModel(
            source = SOURCE,
            paymentElementLoader = loader,
            linkAccountHolder = LinkAccountHolder(SavedStateHandle()).apply { set(linkAccountInfo) },
            paymentMethodMessagePromotionsHelper = FakePaymentMethodMessagePromotionsHelper.Factory.create(),
            eventReporter = eventReporter,
            customViewModelScope = customViewModelScope,
            workContext = testDispatcher,
        )

        Scenario(
            viewModel = viewModel,
            loader = loader,
            eventReporter = eventReporter,
            customViewModelScope = customViewModelScope,
            // Every view model loads once on creation.
            initializationMode = initializationModeCalls.awaitItem(),
        ).block()

        initializationModeCalls.ensureAllEventsConsumed()
        eventReporter.validate()
    }

    private data class Scenario(
        val viewModel: SelfLoadingSheetViewModel,
        val loader: FakePaymentElementLoader,
        val eventReporter: FakeEventReporter,
        val customViewModelScope: CoroutineScope,
        val initializationMode: PaymentElementLoader.InitializationMode,
    )

    private companion object {
        val SOURCE = SheetSource.SelfLoading(
            initializationMode = PaymentElementLoader.InitializationMode.PaymentIntent(
                clientSecret = "pi_123_secret_456",
            ),
            configuration = PaymentSheet.Configuration("Merchant, Inc."),
            initializedViaCompose = false,
        )
    }
}
