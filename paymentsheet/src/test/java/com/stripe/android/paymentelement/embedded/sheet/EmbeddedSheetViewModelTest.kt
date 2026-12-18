package com.stripe.android.paymentelement.embedded.sheet

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.result.ActivityResultCaller
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.createSavedStateHandle
import androidx.lifecycle.viewmodel.MutableCreationExtras
import app.cash.turbine.test
import com.google.common.truth.Truth.assertThat
import com.stripe.android.common.model.asCommonConfiguration
import com.stripe.android.core.networking.LegacyAnalyticsRequestFactory
import com.stripe.android.core.strings.resolvableString
import com.stripe.android.link.LinkAccountUpdate
import com.stripe.android.link.account.LinkAccountHolder
import com.stripe.android.lpmfoundations.paymentmethod.PaymentMethodMetadataFactory
import com.stripe.android.model.PaymentMethodFixtures
import com.stripe.android.paymentelement.EmbeddedPaymentElement
import com.stripe.android.paymentelement.embedded.DefaultEmbeddedSelectionHolder
import com.stripe.android.paymentelement.embedded.EmbeddedActivityArgs
import com.stripe.android.paymentelement.embedded.EmbeddedLaunchMode
import com.stripe.android.paymentelement.embedded.SheetAction
import com.stripe.android.paymentelement.embedded.SheetBehavior
import com.stripe.android.paymentelement.embedded.SheetInitialState
import com.stripe.android.paymentelement.embedded.SheetSource
import com.stripe.android.paymentsheet.DefaultCustomerStateHolder
import com.stripe.android.paymentsheet.PaymentSheetFixtures
import com.stripe.android.paymentsheet.analytics.FakeEventReporter
import com.stripe.android.paymentsheet.model.PaymentSelection
import com.stripe.android.paymentsheet.verticalmode.FakeManageScreenInteractor
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.android.controller.ActivityController

@RunWith(RobolectricTestRunner::class)
internal class EmbeddedSheetViewModelTest {
    @Test
    fun `first creation seeds all holders from launch arguments`() = runScenario {
        val initialState = (args.source as SheetSource.Loaded).initialState
        assertThat(customerStateHolder.customer.value).isEqualTo(initialState.customerState)
        assertThat(linkAccountHolder.linkAccountInfo.value).isEqualTo(initialState.linkAccountInfo)
        assertThat(selectionHolder.selection.value).isEqualTo(initialState.selection)
        assertThat(selectionHolder.getPreviousNewSelection("cashapp"))
            .isEqualTo(PaymentMethodFixtures.CASHAPP_PAYMENT_SELECTION)
        assertThat(selectionHolder.getPreviousNewSelection("card"))
            .isEqualTo(PaymentMethodFixtures.CARD_PAYMENT_SELECTION)
    }

    @Test
    fun `recreation preserves updated holder state instead of launch arguments`() = runScenario {
        val updatedSelection = PaymentMethodFixtures.CARD_PAYMENT_SELECTION.copy(
            customerRequestedSave = PaymentSelection.CustomerRequestedSave.RequestReuse,
        )
        selectionHolder.setSelection(updatedSelection)
        selectionHolder.previousNewSelections.remove("cashapp")
        val initialState = (args.source as SheetSource.Loaded).initialState
        val updatedCustomer = requireNotNull(initialState.customerState).copy(paymentMethods = emptyList())
        val updatedLink = LinkAccountUpdate.Value(null, null)
        customerStateHolder.setCustomerState(updatedCustomer)
        linkAccountHolder.set(updatedLink)

        recreate()

        selectionHolder.selection.test {
            assertThat(awaitItem()).isEqualTo(updatedSelection)
            expectNoEvents()
        }
        assertThat(selectionHolder.getPreviousNewSelection("card")).isEqualTo(updatedSelection)
        assertThat(selectionHolder.getPreviousNewSelection("cashapp")).isNull()
        assertThat(customerStateHolder.customer.value).isEqualTo(updatedCustomer)
        assertThat(linkAccountHolder.linkAccountInfo.value).isEqualTo(updatedLink)
    }

    @Test
    fun `recreation preserves cleared selection and customer state`() = runScenario {
        selectionHolder.setSelection(null)
        customerStateHolder.setCustomerState(null)

        recreate()

        assertThat(selectionHolder.selection.value).isNull()
        assertThat(customerStateHolder.customer.value).isNull()
    }

    @Test
    fun `embedded sheet retains the session already used by its host`() = runScenario {
        assertThat(LegacyAnalyticsRequestFactory.sessionId).isEqualTo(initialSessionId)
    }

    @Test
    fun `PaymentSheet ready sheet retains the session already used for loading`() = runScenario(
        behavior = SheetBehaviorTestFactory.paymentSheet(),
    ) {
        assertThat(LegacyAnalyticsRequestFactory.sessionId).isEqualTo(initialSessionId)
    }

    @Test
    fun `FlowController sheet retains the existing session across recreation`() = runScenario(
        behavior = SheetBehaviorTestFactory.flowController(),
    ) {
        assertThat(LegacyAnalyticsRequestFactory.sessionId).isEqualTo(initialSessionId)

        recreate()

        assertThat(LegacyAnalyticsRequestFactory.sessionId).isEqualTo(initialSessionId)
    }

    @Test
    fun `initial screen emission retains an existing error`() = runNavigationScenario {
        stateHolder.state.test {
            assertThat(awaitItem().error).isEqualTo("Existing error".resolvableString)
            stateHolder.updateErrorTurbine.expectNoEvents()
            expectNoEvents()
        }
    }

    @Test
    fun `reusing the ViewModel clears errors once per navigation`() = runNavigationScenario {
        val retainedViewModel = viewModelProvider[EmbeddedSheetViewModel::class.java]
        assertThat(viewModelProvider[EmbeddedSheetViewModel::class.java]).isSameInstanceAs(retainedViewModel)

        navigate()

        assertThat(stateHolder.updateErrorTurbine.awaitItem()).isNull()
        stateHolder.updateErrorTurbine.expectNoEvents()
    }

    @Test
    fun `clearing the ViewModel stops navigation error clearing`() = runNavigationScenario {
        navigate()
        assertThat(stateHolder.updateErrorTurbine.awaitItem()).isNull()

        viewModelStore.clear()
        navigate()

        stateHolder.updateErrorTurbine.expectNoEvents()
    }

    private fun runNavigationScenario(block: suspend NavigationScenario.() -> Unit) = runTest {
        val navigatorScope = CoroutineScope(SupervisorJob() + UnconfinedTestDispatcher(testScheduler))
        val viewModelScope = CoroutineScope(SupervisorJob() + UnconfinedTestDispatcher(testScheduler))
        val interactor = FakeManageScreenInteractor()
        val eventReporter = FakeEventReporter()
        val navigator = EmbeddedNavigator(
            coroutineScope = navigatorScope,
            initialScreen = EmbeddedNavigator.Screen.ManageAll(interactor),
            eventReporter = eventReporter,
            sheetAnalytics = EmbeddedSheetAnalytics(SavedStateHandle(), eventReporter),
            launchMode = EmbeddedLaunchMode.PaymentOptions,
        )
        eventReporter.showManageSavedPaymentMethods.awaitItem()
        val stateHolder = FakeSheetActivityStateHolder().apply {
            updateState { it.copy(error = "Existing error".resolvableString) }
        }
        val viewModelStore = ViewModelStore()
        val provider = ViewModelProvider(
            viewModelStore,
            object : ViewModelProvider.Factory {
                @Suppress("UNCHECKED_CAST")
                override fun <T : ViewModel> create(modelClass: Class<T>): T = EmbeddedSheetViewModel(
                    embeddedSheetPresentationFactory = FakeReadyPresentationFactory(),
                    customViewModelScope = viewModelScope,
                    embeddedNavigator = navigator,
                    sheetActivityStateHolder = stateHolder,
                ) as T
            }
        )
        provider[EmbeddedSheetViewModel::class.java]
        try {
            NavigationScenario(viewModelStore, provider, stateHolder) {
                navigator.performAction(
                    EmbeddedNavigator.Action.ReplaceCurrentScreen(EmbeddedNavigator.Screen.ManageAll(interactor))
                )
                runCurrent()
                interactor.closeCalls.awaitItem()
                eventReporter.showManageSavedPaymentMethods.awaitItem()
            }.block()
        } finally {
            viewModelStore.clear()
            navigatorScope.cancel()
            interactor.closeCalls.awaitItem()
        }
        stateHolder.validate()
        eventReporter.validate()
        interactor.validate()
    }

    private class NavigationScenario(
        val viewModelStore: ViewModelStore,
        val viewModelProvider: ViewModelProvider,
        val stateHolder: FakeSheetActivityStateHolder,
        val navigate: suspend () -> Unit,
    )

    internal class FakeReadyPresentationFactory : ReadyEmbeddedSheetPresentation.Factory {
        override fun create(
            activity: EmbeddedSheetActivity,
            args: EmbeddedActivityArgs,
            activityResultCaller: ActivityResultCaller,
        ): ReadyEmbeddedSheetPresentation = error("Presentation should not be created")
    }

    private fun runScenario(
        behavior: SheetBehavior = SheetBehaviorTestFactory.embedded(),
        block: suspend Scenario.() -> Unit,
    ) = runTest {
        val scenario = Scenario(behavior)
        try {
            scenario.block()
        } finally {
            scenario.close()
        }
    }

    private class Scenario(behavior: SheetBehavior) {
        val initialSessionId = LegacyAnalyticsRequestFactory.sessionId
        private val readyState = SheetSource.Loaded(
            metadata = PaymentMethodMetadataFactory.create(),
            configuration = EmbeddedPaymentElement.Configuration.Builder("Example, Inc.")
                .build()
                .asCommonConfiguration(),
            initialState = SheetInitialState(
                selection = PaymentMethodFixtures.CARD_PAYMENT_SELECTION,
                previousNewSelections = Bundle().apply {
                    putParcelable("cashapp", PaymentMethodFixtures.CASHAPP_PAYMENT_SELECTION)
                },
                customerState = PaymentSheetFixtures.EMPTY_CUSTOMER_STATE.copy(
                    paymentMethods = listOf(PaymentMethodFixtures.CARD_PAYMENT_METHOD),
                ),
                linkAccountInfo = LinkAccountUpdate.Value(
                    account = null,
                    lastUpdateReason = LinkAccountUpdate.Value.UpdateReason.LoggedOut,
                ),
            ),
        )
        val args = EmbeddedActivityArgs(
            sheetAction = SheetAction.Continue,
            sheetBehavior = behavior,
            productUsage = setOf("PaymentSheet.FlowController"),
            paymentElementCallbackIdentifier = "EmbeddedSheetViewModelTest",
            statusBarColor = null,
            launchMode = EmbeddedLaunchMode.PaymentOptions,
            source = readyState,
        )
        private var controller = createController(null)
        private var savedStateHandle = createViewModel()

        val selectionHolder: DefaultEmbeddedSelectionHolder
            get() = DefaultEmbeddedSelectionHolder(savedStateHandle)
        val linkAccountHolder: LinkAccountHolder
            get() = LinkAccountHolder(savedStateHandle)
        val customerStateHolder: DefaultCustomerStateHolder
            get() = DefaultCustomerStateHolder(
                customerMetadata = MutableStateFlow(readyState.metadata.customerMetadata),
                paymentMethodMetadataFlow = MutableStateFlow(readyState.metadata),
                savedStateHandle = savedStateHandle,
                selection = selectionHolder.selection,
            )

        fun recreate() {
            val savedState = Bundle()
            controller.saveInstanceState(savedState)
            close()
            controller = createController(savedState)
            savedStateHandle = createViewModel()
        }

        fun close() {
            controller.pause().stop().destroy()
            controller.get().viewModelStore.clear()
        }

        private fun createController(savedState: Bundle?): ActivityController<ComponentActivity> {
            return Robolectric.buildActivity(ComponentActivity::class.java)
                .create(savedState).start().resume()
        }

        private fun createViewModel(): SavedStateHandle {
            val activity = controller.get()
            val extras = MutableCreationExtras(activity.defaultViewModelCreationExtras).apply {
                set(ViewModelProvider.NewInstanceFactory.VIEW_MODEL_KEY, "EmbeddedSheetViewModel")
            }
            val viewModel = EmbeddedSheetViewModel.Factory(readyState) { args }
                .create(EmbeddedSheetViewModel::class.java, extras)
            activity.viewModelStore.put("EmbeddedSheetViewModel", viewModel)
            return extras.createSavedStateHandle()
        }
    }
}
