package com.stripe.android.paymentelement.embedded.sheet

import androidx.compose.ui.unit.dp
import androidx.lifecycle.SavedStateHandle
import app.cash.turbine.Turbine
import app.cash.turbine.test
import com.google.common.truth.Truth.assertThat
import com.stripe.android.common.analytics.experiment.FakePrimaryButtonExperiment
import com.stripe.android.common.model.asCommonConfiguration
import com.stripe.android.common.taptoadd.FakeTapToAddHelper
import com.stripe.android.common.taptoadd.TapToAddNextStep
import com.stripe.android.isInstanceOf
import com.stripe.android.link.TestFactory
import com.stripe.android.link.account.LinkAccountHolder
import com.stripe.android.lpmfoundations.paymentmethod.PaymentMethodMetadata
import com.stripe.android.lpmfoundations.paymentmethod.PaymentMethodMetadataFactory
import com.stripe.android.model.PaymentIntentFixtures
import com.stripe.android.model.PaymentMethodFixtures
import com.stripe.android.paymentelement.confirmation.FakeConfirmationHandler
import com.stripe.android.paymentelement.embedded.DefaultEmbeddedSelectionHolder
import com.stripe.android.paymentelement.embedded.EmbeddedActivityResult
import com.stripe.android.paymentelement.embedded.EmbeddedFormHelperFactory
import com.stripe.android.paymentelement.embedded.EmbeddedLaunchMode
import com.stripe.android.paymentelement.embedded.EmbeddedSelectionHolder
import com.stripe.android.paymentelement.embedded.SheetAction
import com.stripe.android.paymentelement.embedded.SheetAttemptHolder
import com.stripe.android.paymentelement.embedded.form.EmbeddedFormInteractorFactory
import com.stripe.android.paymentelement.embedded.form.OnClickDelegateOverrideImpl
import com.stripe.android.paymentelement.embedded.manage.EmbeddedManageScreenInteractorFactory
import com.stripe.android.paymentelement.embedded.manage.EmbeddedUpdateScreenInteractorFactory
import com.stripe.android.paymentsheet.CustomerStateHolder
import com.stripe.android.paymentsheet.DefaultCustomerStateHolder
import com.stripe.android.paymentsheet.PaymentSheet
import com.stripe.android.paymentsheet.PaymentSheetFixtures
import com.stripe.android.paymentsheet.SavedPaymentMethodMutator
import com.stripe.android.paymentsheet.addresselement.TestAutocompleteAddressInteractor
import com.stripe.android.paymentsheet.analytics.FakeEventReporter
import com.stripe.android.paymentsheet.model.PaymentSelection
import com.stripe.android.paymentsheet.state.CustomerState
import com.stripe.android.paymentsheet.state.LinkState
import com.stripe.android.paymentsheet.state.WalletLocation
import com.stripe.android.paymentsheet.ui.AddPaymentMethodInitialVisibilityTrackerData
import com.stripe.android.paymentsheet.ui.AddPaymentMethodInteractor
import com.stripe.android.paymentsheet.ui.SelectSavedPaymentMethodsInteractor
import com.stripe.android.paymentsheet.verticalmode.FakeLayoutCoordinatesFixtures
import com.stripe.android.paymentsheet.verticalmode.FakeManageScreenInteractor
import com.stripe.android.paymentsheet.verticalmode.FakeSavedPaymentMethodConfirmInteractor
import com.stripe.android.paymentsheet.verticalmode.PaymentMethodVerticalLayoutInteractor
import com.stripe.android.testing.CleanupTestRule
import com.stripe.android.testing.CoroutineTestRule
import com.stripe.android.testing.FakeErrorReporter
import com.stripe.android.uicore.utils.stateFlowOf
import com.stripe.android.utils.FakeIsNfcScanningAvailable
import com.stripe.android.utils.FakeLinkConfigurationCoordinator
import com.stripe.android.utils.FakeSavedPaymentMethodRepository
import com.stripe.android.utils.NullCardAccountRangeRepositoryFactory
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.cancel
import kotlinx.coroutines.cancelChildren
import kotlinx.coroutines.job
import kotlinx.coroutines.joinAll
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Rule
import org.junit.Test
import org.junit.rules.RuleChain
import javax.inject.Provider

@Suppress("LargeClass")
internal class InitialPaymentOptionsScreenFactoryTest {
    private val coroutineScopeCleanupRule = CleanupTestRule<CoroutineScope> { cancel() }

    @get:Rule
    val ruleChain: RuleChain = RuleChain.outerRule(CoroutineTestRule())
        .around(coroutineScopeCleanupRule)

    @Test
    fun `vertical visibility snapshot includes available wallets`() = testScenario(
        paymentMethodMetadata = PaymentMethodMetadataFactory.create(
            stripeIntent = PaymentIntentFixtures.PI_REQUIRES_PAYMENT_METHOD.copy(
                paymentMethodTypes = listOf("card", "cashapp"),
            ),
            isGooglePayReady = true,
            linkState = LinkState(
                configuration = TestFactory.LINK_CONFIGURATION,
                loginState = LinkState.LoginState.LoggedOut,
                signupMode = null,
            ),
            paymentMethodLayout = PaymentSheet.PaymentMethodLayout.Vertical,
        ),
        sheetAction = SheetAction.Confirm,
        testDispatcher = StandardTestDispatcher(),
    ) {
        val screen = factory.createInitialScreen().single() as EmbeddedNavigator.Screen.VerticalPaymentOptions
        screen.interactor.handleViewAction(
            PaymentMethodVerticalLayoutInteractor.ViewAction.UpdatePaymentMethodVisibility(
                "card", FakeLayoutCoordinatesFixtures.FULLY_VISIBLE_COORDINATES,
            )
        )
        screen.interactor.handleViewAction(
            PaymentMethodVerticalLayoutInteractor.ViewAction.UpdatePaymentMethodVisibility(
                "cashapp", FakeLayoutCoordinatesFixtures.FULLY_HIDDEN_COORDINATES,
            )
        )
        testScope.testScheduler.advanceUntilIdle()

        val call = eventReporter.initiallyDisplayedPaymentMethodsCalls.awaitItem()
        assertThat(call.visiblePaymentMethods).containsExactly("card")
        assertThat(call.hiddenPaymentMethods).containsExactly("cashapp")
        assertThat(call.isVerticalLayout).isTrue()
        assertThat(call.walletsState?.link(WalletLocation.HEADER)).isNotNull()
        assertThat(call.walletsState?.googlePay(WalletLocation.HEADER)).isNotNull()
    }

    @Test
    fun `Tap to Add cancellation resets a direct vertical form to fresh options with the first card`() = testScenario(
        paymentMethodMetadata = PaymentMethodMetadataFactory.create(
            paymentMethodLayout = PaymentSheet.PaymentMethodLayout.Vertical,
            hasCustomerConfiguration = true,
        ),
        customerState = PaymentSheetFixtures.EMPTY_CUSTOMER_STATE,
    ) {
        navigator.resetTo(factory.createInitialScreen())
        assertThat(navigator.screen.value).isInstanceOf<EmbeddedNavigator.Screen.Form>()
        val helper = FakeTapToAddHelper()
        val holder = createTapToAddStateHolder(helper)
        val selection = PaymentSelection.Saved(
            PaymentMethodFixtures.CARD_PAYMENT_METHOD
        )
        customerStateHolder.addPaymentMethod(selection.paymentMethod)
        selectionHolder.setSelection(selection)

        holder.result.test {
            helper.emitNextStep(TapToAddNextStep.ShowSavedPaymentMethods(selection))
            expectNoEvents()
        }

        assertThat(navigator.screen.value).isInstanceOf<EmbeddedNavigator.Screen.VerticalPaymentOptions>()
        assertThat(navigator.canGoBack).isFalse()
        assertThat(customerStateHolder.paymentMethods.value).containsExactly(selection.paymentMethod)
        assertThat(selectionHolder.selection.value).isEqualTo(selection)
        eventReporter.showNewPaymentOptionsCalls.expectNoEvents()
    }

    @Test
    fun `Tap to Add saved confirmation resets with fresh payment options underneath`() = testScenario(
        paymentMethodMetadata = PaymentMethodMetadataFactory.create(
            paymentMethodLayout = PaymentSheet.PaymentMethodLayout.Vertical,
            hasCustomerConfiguration = true,
        ),
        customerState = PaymentSheetFixtures.EMPTY_CUSTOMER_STATE,
    ) {
        val helper = FakeTapToAddHelper()
        val holder = createTapToAddStateHolder(helper)
        val selection = PaymentSelection.Saved(
            PaymentMethodFixtures.CARD_PAYMENT_METHOD
        )
        customerStateHolder.addPaymentMethod(selection.paymentMethod)
        selectionHolder.setSelection(selection)

        holder.result.test {
            helper.emitNextStep(TapToAddNextStep.ConfirmSavedPaymentMethod(selection))
            expectNoEvents()
        }
        assertThat(navigator.screen.value).isInstanceOf<EmbeddedNavigator.Screen.SavedPaymentMethodConfirm>()
        navigator.performAction(EmbeddedNavigator.Action.Back)
        assertThat(navigator.screen.value).isInstanceOf<EmbeddedNavigator.Screen.VerticalPaymentOptions>()
        assertThat(selectionHolder.selection.value).isEqualTo(selection)
    }

    @Test
    fun `returning from Manage to vertical payment options ends editing`() = testScenario(
        customerState = PaymentSheetFixtures.EMPTY_CUSTOMER_STATE.copy(
            paymentMethods = PaymentMethodFixtures.createCards(2),
        ),
    ) {
        factory.createInitialScreen()
        navigator.performAction(
            EmbeddedNavigator.Action.GoToScreen(EmbeddedNavigator.Screen.ManageAll(FakeManageScreenInteractor()))
        )
        testScope.advanceUntilIdle()
        assertThat(eventReporter.showManageSavedPaymentMethods.awaitItem()).isEqualTo(Unit)
        savedPaymentMethodMutator.toggleEditing()
        assertThat(savedPaymentMethodMutator.editing.value).isTrue()

        navigator.performAction(EmbeddedNavigator.Action.Back)
        testScope.runCurrent()

        assertThat(savedPaymentMethodMutator.editing.value).isFalse()
    }

    @Test
    fun `vertical layout with one payment method and no saved methods opens form directly`() = testScenario(
        paymentMethodMetadata = PaymentMethodMetadataFactory.create(
            isGooglePayReady = true,
            paymentMethodLayout = PaymentSheet.PaymentMethodLayout.Vertical,
        ),
    ) {
        val screens = factory.createInitialScreen()
        assertThat(screens).hasSize(1)
        assertThat(screens.first()).isInstanceOf<EmbeddedNavigator.Screen.Form>()
    }

    @Test
    fun `vertical layout with one payment method and a saved method opens payment options`() = testScenario(
        paymentMethodMetadata = PaymentMethodMetadataFactory.create(
            paymentMethodLayout = PaymentSheet.PaymentMethodLayout.Vertical,
        ),
        customerState = PaymentSheetFixtures.EMPTY_CUSTOMER_STATE.copy(
            paymentMethods = listOf(PaymentMethodFixtures.CARD_PAYMENT_METHOD),
        ),
    ) {
        val screens = factory.createInitialScreen()
        assertThat(screens).hasSize(1)
        assertThat(screens.first()).isInstanceOf<EmbeddedNavigator.Screen.VerticalPaymentOptions>()
    }

    @Test
    fun `vertical Confirm saved tap reports selection without continuing`() = testScenario(
        sheetAction = SheetAction.Confirm,
        customerState = PaymentSheetFixtures.EMPTY_CUSTOMER_STATE.copy(
            paymentMethods = listOf(PaymentMethodFixtures.CARD_PAYMENT_METHOD),
        ),
    ) {
        val screen = factory.createInitialScreen().single() as EmbeddedNavigator.Screen.VerticalPaymentOptions
        screen.interactor.handleViewAction(
            PaymentMethodVerticalLayoutInteractor.ViewAction.SavedPaymentMethodSelected(
                PaymentMethodFixtures.CARD_PAYMENT_METHOD,
            )
        )

        val selection = PaymentSelection.Saved(PaymentMethodFixtures.CARD_PAYMENT_METHOD)
        assertThat(selectionHolder.selection.value).isEqualTo(selection)
        assertThat(eventReporter.selectPaymentOptionCalls.awaitItem()).isEqualTo(selection)
        continueCoordinator.onContinueCalls.expectNoEvents()
    }

    @Test
    fun `horizontal Continue saved tap delegates to the Continue coordinator`() = testScenario(
        sheetAction = SheetAction.Continue,
        paymentMethodMetadata = PaymentMethodMetadataFactory.create(
            paymentMethodLayout = PaymentSheet.PaymentMethodLayout.Horizontal,
        ),
        customerState = PaymentSheetFixtures.EMPTY_CUSTOMER_STATE.copy(
            paymentMethods = listOf(PaymentMethodFixtures.CARD_PAYMENT_METHOD),
        ),
    ) {
        val screen = factory.createInitialScreen().single() as EmbeddedNavigator.Screen.HorizontalSavedPaymentOptions
        val selection = PaymentSelection.Saved(PaymentMethodFixtures.CARD_PAYMENT_METHOD)
        screen.interactor.handleViewAction(
            SelectSavedPaymentMethodsInteractor.ViewAction.SelectPaymentMethod(selection)
        )

        assertThat(selectionHolder.selection.value).isEqualTo(selection)
        eventReporter.selectPaymentOptionCalls.expectNoEvents()
        assertThat(continueCoordinator.onContinueCalls.awaitItem()).isEqualTo(Unit)
    }

    @Test
    fun `creates initial screen successfully without wallets`() = testScenario(
        isGooglePayReady = false,
    ) {
        val screens = factory.createInitialScreen()
        assertThat(screens).hasSize(1)
    }

    @Test
    fun `screen isPerformingNetworkOperation returns false`() = testScenario {
        val screen = factory.createInitialScreen().first()
        assertThat(screen.isPerformingNetworkOperation().value).isFalse()
    }

    @Test
    fun `regular embedded keeps payment options beneath restored single method form`() = testScenario(
        launchMode = EmbeddedLaunchMode.Form("card"),
        paymentMethodMetadata = PaymentMethodMetadataFactory.create(
            paymentMethodLayout = PaymentSheet.PaymentMethodLayout.Vertical,
        ),
    ) {
        selectionHolder.setSelection(PaymentMethodFixtures.CARD_PAYMENT_SELECTION)

        val screens = factory.createInitialScreen()

        assertThat(screens).hasSize(2)
        assertThat(screens.first()).isInstanceOf<EmbeddedNavigator.Screen.VerticalPaymentOptions>()
        assertThat(screens[1]).isInstanceOf<EmbeddedNavigator.Screen.Form>()
    }

    @Test
    fun `present reopens restored single payment method directly on its form`() = testScenario(
        launchMode = EmbeddedLaunchMode.PaymentOptions,
        paymentMethodMetadata = PaymentMethodMetadataFactory.create(
            paymentMethodLayout = PaymentSheet.PaymentMethodLayout.Vertical,
        ),
    ) {
        selectionHolder.setSelection(PaymentMethodFixtures.CARD_PAYMENT_SELECTION)

        val screen = factory.createInitialScreen().single()

        assertThat(screen).isInstanceOf<EmbeddedNavigator.Screen.Form>()
        assertThat((screen as EmbeddedNavigator.Screen.Form).formInteractor.state.value.selectedPaymentMethodCode)
            .isEqualTo("card")
        assertThat(selectionHolder.selection.value).isEqualTo(PaymentMethodFixtures.CARD_PAYMENT_SELECTION)
        continueCoordinator.onContinueCalls.expectNoEvents()
    }

    @Test
    fun `present with saved payment methods retains payment options beneath restored form`() = testScenario(
        launchMode = EmbeddedLaunchMode.PaymentOptions,
        paymentMethodMetadata = PaymentMethodMetadataFactory.create(
            paymentMethodLayout = PaymentSheet.PaymentMethodLayout.Vertical,
        ),
        customerState = PaymentSheetFixtures.EMPTY_CUSTOMER_STATE.copy(
            paymentMethods = listOf(PaymentMethodFixtures.CARD_PAYMENT_METHOD),
        ),
    ) {
        selectionHolder.setSelection(PaymentMethodFixtures.CARD_PAYMENT_SELECTION)

        val screens = factory.createInitialScreen()

        assertThat(screens).hasSize(2)
        assertThat(screens.first()).isInstanceOf<EmbeddedNavigator.Screen.VerticalPaymentOptions>()
        assertThat(screens.last()).isInstanceOf<EmbeddedNavigator.Screen.Form>()
    }

    @Test
    fun `present with multiple payment methods retains payment options beneath restored form`() = testScenario(
        launchMode = EmbeddedLaunchMode.PaymentOptions,
    ) {
        selectionHolder.setSelection(PaymentMethodFixtures.CARD_PAYMENT_SELECTION)

        val screens = factory.createInitialScreen()

        assertThat(screens).hasSize(2)
        assertThat(screens.first()).isInstanceOf<EmbeddedNavigator.Screen.VerticalPaymentOptions>()
        assertThat(screens.last()).isInstanceOf<EmbeddedNavigator.Screen.Form>()
    }

    @Test
    fun `multiple vertical payment methods with a saved method create a list`() = testScenario(
        customerState = PaymentSheetFixtures.EMPTY_CUSTOMER_STATE.copy(
            paymentMethods = PaymentMethodFixtures.createCards(1),
        ),
    ) {
        val screens = factory.createInitialScreen()

        assertThat(screens).hasSize(1)
        assertThat(screens.first()).isInstanceOf<EmbeddedNavigator.Screen.VerticalPaymentOptions>()
    }

    @Test
    fun `multiple vertical payment methods create a list`() = testScenario(
        paymentMethodMetadata = PaymentMethodMetadataFactory.create(
            stripeIntent = PaymentIntentFixtures.PI_REQUIRES_PAYMENT_METHOD.copy(
                paymentMethodTypes = listOf("card", "cashapp"),
            ),
            paymentMethodLayout = PaymentSheet.PaymentMethodLayout.Vertical,
        ),
    ) {
        val screens = factory.createInitialScreen()

        assertThat(screens).hasSize(1)
        assertThat(screens.first()).isInstanceOf<EmbeddedNavigator.Screen.VerticalPaymentOptions>()
    }

    @Test
    fun `new selection without a required form does not add a form screen`() = testScenario(
        paymentMethodMetadata = PaymentMethodMetadataFactory.create(
            stripeIntent = PaymentIntentFixtures.PI_REQUIRES_PAYMENT_METHOD.copy(
                paymentMethodTypes = listOf("card", "cashapp"),
            ),
            paymentMethodLayout = PaymentSheet.PaymentMethodLayout.Vertical,
        ),
    ) {
        selectionHolder.setSelection(PaymentMethodFixtures.CASHAPP_PAYMENT_SELECTION)

        val screens = factory.createInitialScreen()

        assertThat(screens).hasSize(1)
        assertThat(screens.first()).isInstanceOf<EmbeddedNavigator.Screen.VerticalPaymentOptions>()
    }

    @Test
    fun `horizontal layout without saved methods or wallets creates payment method options screen`() = testScenario(
        paymentMethodMetadata = PaymentMethodMetadataFactory.create(
            paymentMethodLayout = PaymentSheet.PaymentMethodLayout.Horizontal,
        ),
    ) {
        val screens = factory.createInitialScreen()

        assertThat(screens).hasSize(1)
        assertThat(screens.first()).isInstanceOf<EmbeddedNavigator.Screen.HorizontalPaymentOptions>()
    }

    @Test
    fun `horizontal layout with saved methods creates saved payment options screen`() = testScenario(
        paymentMethodMetadata = PaymentMethodMetadataFactory.create(
            paymentMethodLayout = PaymentSheet.PaymentMethodLayout.Horizontal,
        ),
        customerState = PaymentSheetFixtures.EMPTY_CUSTOMER_STATE.copy(
            paymentMethods = PaymentMethodFixtures.createCards(1),
        ),
    ) {
        val screens = factory.createInitialScreen()

        assertThat(screens).hasSize(1)
        assertThat(screens.first()).isInstanceOf<EmbeddedNavigator.Screen.HorizontalSavedPaymentOptions>()
    }

    @Test
    fun `horizontal layout with multiple methods and wallets creates saved payment options screen`() = testScenario(
        paymentMethodMetadata = PaymentMethodMetadataFactory.create(
            stripeIntent = PaymentIntentFixtures.PI_REQUIRES_PAYMENT_METHOD.copy(
                paymentMethodTypes = listOf("card", "cashapp"),
            ),
            isGooglePayReady = true,
            paymentMethodLayout = PaymentSheet.PaymentMethodLayout.Horizontal,
        ),
    ) {
        val screens = factory.createInitialScreen()

        assertThat(screens).hasSize(1)
        assertThat(screens.first()).isInstanceOf<EmbeddedNavigator.Screen.HorizontalSavedPaymentOptions>()
    }

    @Test
    fun `confirming horizontal layout with multiple methods and Google Pay opens the form directly`() = testScenario(
        paymentMethodMetadata = PaymentMethodMetadataFactory.create(
            stripeIntent = PaymentIntentFixtures.PI_REQUIRES_PAYMENT_METHOD.copy(
                paymentMethodTypes = listOf("card", "cashapp"),
            ),
            isGooglePayReady = true,
            paymentMethodLayout = PaymentSheet.PaymentMethodLayout.Horizontal,
        ),
        sheetAction = SheetAction.Confirm,
    ) {
        assertThat(factory.createInitialScreen().single())
            .isInstanceOf<EmbeddedNavigator.Screen.HorizontalPaymentOptions>()
    }

    @Test
    fun `single horizontal method with Google Pay opens the form directly`() = testScenario(
        paymentMethodMetadata = PaymentMethodMetadataFactory.create(
            isGooglePayReady = true,
            paymentMethodLayout = PaymentSheet.PaymentMethodLayout.Horizontal,
        ),
    ) {
        assertThat(factory.createInitialScreen().single())
            .isInstanceOf<EmbeddedNavigator.Screen.HorizontalPaymentOptions>()
    }

    @Test
    fun `horizontal layout with only Link creates payment method options screen`() = testScenario(
        paymentMethodMetadata = PaymentMethodMetadataFactory.create(
            linkState = LinkState(
                configuration = TestFactory.LINK_CONFIGURATION,
                loginState = LinkState.LoginState.LoggedOut,
                signupMode = null,
            ),
            paymentMethodLayout = PaymentSheet.PaymentMethodLayout.Horizontal,
        ),
    ) {
        val screens = factory.createInitialScreen()

        assertThat(screens).hasSize(1)
        assertThat(screens.first()).isInstanceOf<EmbeddedNavigator.Screen.HorizontalPaymentOptions>()
        val screen = screens.single() as EmbeddedNavigator.Screen.HorizontalPaymentOptions
        reportHorizontalVisibility(screen)
        val call = eventReporter.initiallyDisplayedPaymentMethodsCalls.awaitItem()
        assertThat(call.walletsState?.link(WalletLocation.HEADER)).isNotNull()
        assertThat(call.isVerticalLayout).isFalse()
    }

    @Test
    fun `horizontal add another screen excludes wallets from visibility snapshot`() = testScenario(
        paymentMethodMetadata = PaymentMethodMetadataFactory.create(
            linkState = LinkState(
                configuration = TestFactory.LINK_CONFIGURATION,
                loginState = LinkState.LoginState.LoggedOut,
                signupMode = null,
            ),
            paymentMethodLayout = PaymentSheet.PaymentMethodLayout.Horizontal,
        ),
        customerState = PaymentSheetFixtures.EMPTY_CUSTOMER_STATE.copy(
            paymentMethods = PaymentMethodFixtures.createCards(1),
        ),
    ) {
        val screen = factory.createInitialScreen().single() as EmbeddedNavigator.Screen.HorizontalSavedPaymentOptions
        screen.interactor.handleViewAction(SelectSavedPaymentMethodsInteractor.ViewAction.AddCardPressed)
        eventReporter.showNewPaymentOptionsCalls.expectNoEvents()

        testScope.testScheduler.advanceUntilIdle()
        val addScreen = navigator.screen.value as EmbeddedNavigator.Screen.HorizontalPaymentOptions
        reportHorizontalVisibility(addScreen)
        assertThat(eventReporter.initiallyDisplayedPaymentMethodsCalls.awaitItem().walletsState).isNull()
    }

    @Test
    fun `horizontal layout restores new selection over saved payment options screen`() = testScenario(
        paymentMethodMetadata = PaymentMethodMetadataFactory.create(
            linkState = LinkState(
                configuration = TestFactory.LINK_CONFIGURATION,
                loginState = LinkState.LoginState.LoggedOut,
                signupMode = null,
            ),
            paymentMethodLayout = PaymentSheet.PaymentMethodLayout.Horizontal,
        ),
        customerState = PaymentSheetFixtures.EMPTY_CUSTOMER_STATE.copy(
            paymentMethods = PaymentMethodFixtures.createCards(1),
        ),
        // Match the activity, which collects navigator state after creating the initial screens.
        testDispatcher = StandardTestDispatcher(),
    ) {
        selectionHolder.setSelection(PaymentMethodFixtures.CARD_PAYMENT_SELECTION)

        val screens = factory.createInitialScreen()

        assertThat(selectionHolder.selection.value).isEqualTo(PaymentMethodFixtures.CARD_PAYMENT_SELECTION)
        assertThat(screens).hasSize(2)
        assertThat(screens.first()).isInstanceOf<EmbeddedNavigator.Screen.HorizontalSavedPaymentOptions>()
        assertThat(screens[1]).isInstanceOf<EmbeddedNavigator.Screen.HorizontalPaymentOptions>()
        val screen = screens[1] as EmbeddedNavigator.Screen.HorizontalPaymentOptions
        reportHorizontalVisibility(screen)
        assertThat(eventReporter.initiallyDisplayedPaymentMethodsCalls.awaitItem().walletsState).isNull()

        navigator.performAction(EmbeddedNavigator.Action.ReplaceCurrentScreen(screens.last()))
        eventReporter.showNewPaymentOptionsCalls.expectNoEvents()
        testScope.runCurrent()

        assertThat(navigator.screen.value).isSameInstanceAs(screens.last())
        assertThat(selectionHolder.selection.value).isEqualTo(PaymentMethodFixtures.CARD_PAYMENT_SELECTION)
    }

    @Test
    fun `horizontal layout restores new selection with Google Pay and no saved methods`() = testScenario(
        paymentMethodMetadata = PaymentMethodMetadataFactory.create(
            stripeIntent = PaymentIntentFixtures.PI_REQUIRES_PAYMENT_METHOD.copy(
                paymentMethodTypes = listOf("card", "cashapp"),
            ),
            isGooglePayReady = true,
            paymentMethodLayout = PaymentSheet.PaymentMethodLayout.Horizontal,
        ),
        // The activity queues navigator collection until screen construction finishes.
        testDispatcher = StandardTestDispatcher(),
    ) {
        selectionHolder.setSelection(PaymentMethodFixtures.CARD_PAYMENT_SELECTION)

        val screens = factory.createInitialScreen()

        assertThat(selectionHolder.selection.value).isEqualTo(PaymentMethodFixtures.CARD_PAYMENT_SELECTION)
        assertThat(screens).hasSize(2)
        assertThat(screens.first()).isInstanceOf<EmbeddedNavigator.Screen.HorizontalSavedPaymentOptions>()
        assertThat(screens[1]).isInstanceOf<EmbeddedNavigator.Screen.HorizontalPaymentOptions>()
    }

    @Test
    fun `horizontal layout restores custom selection over saved payment options screen`() = testScenario(
        paymentMethodMetadata = PaymentMethodMetadataFactory.create(
            displayableCustomPaymentMethods = listOf(PaymentMethodFixtures.PAYPAL_CUSTOM_PAYMENT_METHOD),
            paymentMethodLayout = PaymentSheet.PaymentMethodLayout.Horizontal,
        ),
        customerState = PaymentSheetFixtures.EMPTY_CUSTOMER_STATE.copy(
            paymentMethods = PaymentMethodFixtures.createCards(1),
        ),
        testDispatcher = StandardTestDispatcher(),
    ) {
        val selection = PaymentMethodFixtures.createCustomPaymentMethod(
            PaymentMethodFixtures.PAYPAL_CUSTOM_PAYMENT_METHOD,
        )
        selectionHolder.setSelection(selection)

        val screens = factory.createInitialScreen()

        assertThat(selectionHolder.selection.value).isEqualTo(selection)
        assertThat(screens).hasSize(2)
        assertThat(screens.first()).isInstanceOf<EmbeddedNavigator.Screen.HorizontalSavedPaymentOptions>()
        assertThat(screens[1]).isInstanceOf<EmbeddedNavigator.Screen.HorizontalPaymentOptions>()

        navigator.performAction(EmbeddedNavigator.Action.ReplaceCurrentScreen(screens.last()))
        eventReporter.showNewPaymentOptionsCalls.expectNoEvents()
        testScope.runCurrent()

        assertThat(navigator.screen.value).isSameInstanceAs(screens.last())
        assertThat(selectionHolder.selection.value).isEqualTo(selection)
    }

    @Test
    fun `horizontal layout restores external selection over saved payment options screen`() = testScenario(
        paymentMethodMetadata = PaymentMethodMetadataFactory.create(
            externalPaymentMethodSpecs = listOf(PaymentMethodFixtures.PAYPAL_EXTERNAL_PAYMENT_METHOD_SPEC),
            paymentMethodLayout = PaymentSheet.PaymentMethodLayout.Horizontal,
        ),
        customerState = PaymentSheetFixtures.EMPTY_CUSTOMER_STATE.copy(
            paymentMethods = PaymentMethodFixtures.createCards(1),
        ),
        testDispatcher = StandardTestDispatcher(),
    ) {
        val selection = PaymentMethodFixtures.createExternalPaymentMethod(
            PaymentMethodFixtures.PAYPAL_EXTERNAL_PAYMENT_METHOD_SPEC,
        )
        selectionHolder.setSelection(selection)

        val screens = factory.createInitialScreen()

        assertThat(selectionHolder.selection.value).isEqualTo(selection)
        assertThat(screens).hasSize(2)
        assertThat(screens.first()).isInstanceOf<EmbeddedNavigator.Screen.HorizontalSavedPaymentOptions>()
        assertThat(screens[1]).isInstanceOf<EmbeddedNavigator.Screen.HorizontalPaymentOptions>()

        navigator.performAction(EmbeddedNavigator.Action.ReplaceCurrentScreen(screens.last()))
        eventReporter.showNewPaymentOptionsCalls.expectNoEvents()
        testScope.runCurrent()

        assertThat(navigator.screen.value).isSameInstanceAs(screens.last())
        assertThat(selectionHolder.selection.value).isEqualTo(selection)
    }

    @Test
    fun `horizontal layout restores custom selection with Google Pay and no saved methods`() = testScenario(
        paymentMethodMetadata = PaymentMethodMetadataFactory.create(
            displayableCustomPaymentMethods = listOf(PaymentMethodFixtures.PAYPAL_CUSTOM_PAYMENT_METHOD),
            isGooglePayReady = true,
            paymentMethodLayout = PaymentSheet.PaymentMethodLayout.Horizontal,
        ),
        testDispatcher = StandardTestDispatcher(),
    ) {
        val selection = PaymentMethodFixtures.createCustomPaymentMethod(
            PaymentMethodFixtures.PAYPAL_CUSTOM_PAYMENT_METHOD,
        )
        selectionHolder.setSelection(selection)

        val screens = factory.createInitialScreen()

        assertThat(selectionHolder.selection.value).isEqualTo(selection)
        assertThat(screens).hasSize(2)
        assertThat(screens.first()).isInstanceOf<EmbeddedNavigator.Screen.HorizontalSavedPaymentOptions>()
        assertThat(screens[1]).isInstanceOf<EmbeddedNavigator.Screen.HorizontalPaymentOptions>()
    }

    @Test
    fun `horizontal layout restores external selection with Google Pay and no saved methods`() = testScenario(
        paymentMethodMetadata = PaymentMethodMetadataFactory.create(
            externalPaymentMethodSpecs = listOf(PaymentMethodFixtures.PAYPAL_EXTERNAL_PAYMENT_METHOD_SPEC),
            isGooglePayReady = true,
            paymentMethodLayout = PaymentSheet.PaymentMethodLayout.Horizontal,
        ),
        testDispatcher = StandardTestDispatcher(),
    ) {
        val selection = PaymentMethodFixtures.createExternalPaymentMethod(
            PaymentMethodFixtures.PAYPAL_EXTERNAL_PAYMENT_METHOD_SPEC,
        )
        selectionHolder.setSelection(selection)

        val screens = factory.createInitialScreen()

        assertThat(selectionHolder.selection.value).isEqualTo(selection)
        assertThat(screens).hasSize(2)
        assertThat(screens.first()).isInstanceOf<EmbeddedNavigator.Screen.HorizontalSavedPaymentOptions>()
        assertThat(screens[1]).isInstanceOf<EmbeddedNavigator.Screen.HorizontalPaymentOptions>()
    }

    @Test
    fun `automatic layout with two payment methods resolves to horizontal`() = testScenario(
        paymentMethodMetadata = PaymentMethodMetadataFactory.create(
            stripeIntent = PaymentIntentFixtures.PI_REQUIRES_PAYMENT_METHOD.copy(
                paymentMethodTypes = listOf("card", "cashapp"),
            ),
            paymentMethodLayout = PaymentSheet.PaymentMethodLayout.Automatic,
        ),
    ) {
        val screens = factory.createInitialScreen()

        assertThat(screens).hasSize(1)
        assertThat(screens.first()).isInstanceOf<EmbeddedNavigator.Screen.HorizontalPaymentOptions>()
    }

    @Test
    fun `automatic layout with three payment methods resolves to vertical`() = testScenario(
        paymentMethodMetadata = PaymentMethodMetadataFactory.create(
            stripeIntent = PaymentIntentFixtures.PI_REQUIRES_PAYMENT_METHOD.copy(
                paymentMethodTypes = listOf("card", "cashapp", "klarna"),
            ),
            paymentMethodLayout = PaymentSheet.PaymentMethodLayout.Automatic,
        ),
    ) {
        val screens = factory.createInitialScreen()

        assertThat(screens).hasSize(1)
        assertThat(screens.first()).isInstanceOf<EmbeddedNavigator.Screen.VerticalPaymentOptions>()
    }

    @Test
    fun `continue click delegates to continue coordinator`() = testScenario {
        factory.onContinueClick()

        assertThat(continueCoordinator.onContinueCalls.awaitItem()).isEqualTo(Unit)
    }

    @Test
    fun `horizontal primary button reports its selection and continues`() = testScenario(
        paymentMethodMetadata = PaymentMethodMetadataFactory.create(
            paymentMethodLayout = PaymentSheet.PaymentMethodLayout.Horizontal,
        ),
    ) {
        selectionHolder.setSelection(PaymentMethodFixtures.CARD_PAYMENT_SELECTION)
        factory.onContinueClick()

        assertThat(eventReporter.pressConfirmButtonCalls.awaitItem())
            .isEqualTo(PaymentMethodFixtures.CARD_PAYMENT_SELECTION)
        assertThat(continueCoordinator.onContinueCalls.awaitItem()).isEqualTo(Unit)
    }

    @Test
    fun `continue invokes override once without completing for an existing selection`() = testScenario {
        selectionHolder.setSelection(PaymentMethodFixtures.CARD_PAYMENT_SELECTION)
        onClickOverrideDelegate.set { onClickOverrideCalls.add(Unit) }

        factory.onContinueClick()

        assertThat(onClickOverrideCalls.awaitItem()).isEqualTo(Unit)
        onClickOverrideCalls.expectNoEvents()
        continueCoordinator.onContinueCalls.expectNoEvents()
    }

    @Test
    fun `continue invokes override once without a payment selection`() = testScenario {
        assertThat(selectionHolder.selection.value).isNull()
        onClickOverrideDelegate.set { onClickOverrideCalls.add(Unit) }

        factory.onContinueClick()

        assertThat(onClickOverrideCalls.awaitItem()).isEqualTo(Unit)
        onClickOverrideCalls.expectNoEvents()
        continueCoordinator.onContinueCalls.expectNoEvents()
    }

    @Test
    fun `clearing override restores normal continuation`() = testScenario {
        onClickOverrideDelegate.set { onClickOverrideCalls.add(Unit) }
        factory.onContinueClick()
        assertThat(onClickOverrideCalls.awaitItem()).isEqualTo(Unit)
        continueCoordinator.onContinueCalls.expectNoEvents()

        onClickOverrideDelegate.clear()
        factory.onContinueClick()

        assertThat(continueCoordinator.onContinueCalls.awaitItem()).isEqualTo(Unit)
        onClickOverrideCalls.expectNoEvents()
    }

    @Test
    fun `completed processing returns a confirmed result`() = testScenario(
        customerState = PaymentSheetFixtures.EMPTY_CUSTOMER_STATE.copy(
            paymentMethods = PaymentMethodFixtures.createCards(1),
        ),
    ) {
        factory.onProcessingCompleted()

        val result = sheetActivityStateHolder.resultTurbine.awaitItem() as EmbeddedActivityResult.Confirmed
        assertThat(result.launchMode).isEqualTo(EmbeddedLaunchMode.PaymentOptions)
        assertThat(result.synced.customerState).isEqualTo(customerStateHolder.customer.value)
        assertThat(result.synced.previousNewSelections).isEqualTo(selectionHolder.previousNewSelections)
    }

    @Suppress("LongMethod")
    private fun testScenario(
        launchMode: EmbeddedLaunchMode = EmbeddedLaunchMode.PaymentOptions,
        isGooglePayReady: Boolean = true,
        paymentMethodMetadata: PaymentMethodMetadata = PaymentMethodMetadataFactory.create(
            stripeIntent = PaymentIntentFixtures.PI_REQUIRES_PAYMENT_METHOD.copy(
                paymentMethodTypes = listOf("card", "cashapp"),
            ),
            isGooglePayReady = isGooglePayReady,
            paymentMethodLayout = PaymentSheet.PaymentMethodLayout.Vertical,
        ),
        customerState: CustomerState? = null,
        sheetAction: SheetAction = SheetAction.Continue,
        testDispatcher: TestDispatcher = UnconfinedTestDispatcher(),
        block: suspend Scenario.() -> Unit,
    ) = runTest {
        val savedStateHandle = SavedStateHandle()
        val selectionHolder = DefaultEmbeddedSelectionHolder(savedStateHandle)
        val customerStateHolder = DefaultCustomerStateHolder(
            savedStateHandle = savedStateHandle,
            selection = selectionHolder.selection,
            customerMetadata = stateFlowOf(paymentMethodMetadata.customerMetadata),
            paymentMethodMetadataFlow = stateFlowOf(paymentMethodMetadata),
        )
        customerStateHolder.setCustomerState(customerState)
        val eventReporter = FakeEventReporter()
        val testScope = TestScope(testDispatcher).also { coroutineScopeCleanupRule.track(it) }
        val sheetActivityStateHolder = FakeSheetActivityStateHolder()
        val continueCoordinator = FakeSheetActivityContinueCoordinator()
        val onClickOverrideDelegate = OnClickDelegateOverrideImpl()
        val sheetSubmitter = DefaultSheetSubmitter(
            sheetAttemptHolder = SheetAttemptHolder(savedStateHandle),
            sheetAction = sheetAction,
            selectionHolder = selectionHolder,
            continueCoordinator = continueCoordinator,
            confirmationHelper = FakeSheetActivityConfirmationHelper(),
            onClickDelegate = onClickOverrideDelegate,
            eventReporter = eventReporter,
        )
        val onClickOverrideCalls = Turbine<Unit>()
        val autocompleteAddressInteractorFactory = TestAutocompleteAddressInteractor.noOpFactory()
        val formHelperFactory = EmbeddedFormHelperFactory(
            linkConfigurationCoordinator = FakeLinkConfigurationCoordinator(),
            cardAccountRangeRepositoryFactory = NullCardAccountRangeRepositoryFactory,
            embeddedSelectionHolder = selectionHolder,
            savedStateHandle = savedStateHandle,
            isNfcScanningAvailable = FakeIsNfcScanningAvailable(result = false),
            errorReporter = FakeErrorReporter(),
        )
        val updateScreenInteractorFactory = FakeEmbeddedUpdateScreenInteractorFactory()
        val manageInteractorFactory = EmbeddedManageScreenInteractorFactory {
            FakeManageScreenInteractor()
        }
        val linkAccountHolder = LinkAccountHolder(SavedStateHandle())
        val walletsInteractor = PaymentOptionsWalletsInteractor(
            editing = stateFlowOf(false),
            paymentMethodMetadata = paymentMethodMetadata,
            customerStateHolder = customerStateHolder,
            selectionHolder = selectionHolder,
            linkAccountHolder = linkAccountHolder,
            sheetSubmitter = sheetSubmitter,
            sheetActivityStateHolder = sheetActivityStateHolder,
            sheetAction = sheetAction,
        )
        val formScreenFactory = DefaultEmbeddedFormScreenFactory(
            formFactory = EmbeddedNavigator.Screen.Form.Factory(
                interactorFactory = EmbeddedFormInteractorFactory(
                    customerStateHolder = customerStateHolder,
                    paymentMethodMetadata = paymentMethodMetadata,
                    embeddedSelectionHolder = selectionHolder,
                    embeddedFormHelperFactory = formHelperFactory,
                    viewModelScope = testScope,
                    sheetActivityStateHolder = sheetActivityStateHolder,
                    tapToAddHelper = FakeTapToAddHelper.noOp(),
                    eventReporter = FakeEventReporter(),
                    sheetAnalytics = EmbeddedSheetAnalytics(SavedStateHandle(), FakeEventReporter()),
                    autocompleteAddressInteractorFactory = autocompleteAddressInteractorFactory,
                ),
                sheetActivityStateHolder = sheetActivityStateHolder,
                sheetSubmitter = FakeSheetSubmitter(),
                embeddedSelectionHolder = selectionHolder,
                customerStateHolder = customerStateHolder,
                linkAccountHolder = linkAccountHolder,
            ),
        )

        val fakeInteractor =
            com.stripe.android.paymentsheet.verticalmode.FakePaymentMethodVerticalLayoutInteractor.create()
        val initialScreen = EmbeddedNavigator.Screen.VerticalPaymentOptions(
            interactor = fakeInteractor,
            sheetActivityState = sheetActivityStateHolder.state,
            onContinueClick = {},
            onPrimaryButtonDisabledClick = {},
            onProcessingCompleted = {},
        )
        val navigator = EmbeddedNavigator(
            coroutineScope = testScope,
            eventReporter = eventReporter,
            sheetAnalytics = EmbeddedSheetAnalytics(SavedStateHandle(), eventReporter),
            launchMode = EmbeddedLaunchMode.PaymentOptions,
            initialScreen = initialScreen,
        )
        assertThat(eventReporter.showNewPaymentOptionsCalls.awaitItem()).isEqualTo(Unit)

        val addPaymentMethodInteractorFactory = EmbeddedAddPaymentMethodInteractorFactory(
            paymentMethodMetadata = paymentMethodMetadata,
            embeddedSelectionHolder = selectionHolder,
            embeddedFormHelperFactory = formHelperFactory,
            viewModelScope = testScope,
            sheetActivityStateHolder = sheetActivityStateHolder,
            tapToAddHelper = FakeTapToAddHelper.noOp(),
            eventReporter = eventReporter,
            sheetAnalytics = EmbeddedSheetAnalytics(SavedStateHandle(), eventReporter),
            customerStateHolder = customerStateHolder,
            autocompleteAddressInteractorFactory = autocompleteAddressInteractorFactory,
            walletsInteractor = walletsInteractor,
        )
        val savedPaymentMethodMutator = SavedPaymentMethodMutator(
            paymentMethodMetadataFlow = stateFlowOf(paymentMethodMetadata),
            eventReporter = eventReporter,
            coroutineScope = testScope,
            workContext = testScope.coroutineContext,
            uiContext = testScope.coroutineContext,
            savedPaymentMethodRepository = FakeSavedPaymentMethodRepository(),
            selection = selectionHolder.selection,
            setSelection = selectionHolder::setSelection,
            customerStateHolder = customerStateHolder,
            prePaymentMethodRemoveActions = {},
            postPaymentMethodRemoveActions = {},
            onUpdatePaymentMethod = { _, _, _, _, _ -> },
            isLinkEnabled = stateFlowOf(paymentMethodMetadata.shouldShowLinkButton),
            isNotPaymentFlow = true,
            linkAccount = stateFlowOf(null),
        )

        val factory = InitialPaymentOptionsScreenFactory(
            launchMode = launchMode,
            paymentMethodMetadata = paymentMethodMetadata,
            customerStateHolder = customerStateHolder,
            selectionHolder = selectionHolder,
            eventReporter = eventReporter,
            embeddedNavigatorProvider = Provider { navigator },
            embeddedFormHelperFactory = formHelperFactory,
            viewModelScope = testScope,
            manageInteractorFactory = manageInteractorFactory,
            updateScreenInteractorFactory = updateScreenInteractorFactory,
            sheetActivityStateHolder = sheetActivityStateHolder,
            formScreenFactory = formScreenFactory,
            linkAccountHolder = linkAccountHolder,
            addPaymentMethodInteractorFactory = addPaymentMethodInteractorFactory,
            sheetSubmitter = sheetSubmitter,
            savedRowTapHandler = SavedRowTapHandler(
                sheetAction = sheetAction,
                selectionHolder = selectionHolder,
                continueCoordinator = continueCoordinator,
                eventReporter = eventReporter,
            ),
            savedPaymentMethodMutator = savedPaymentMethodMutator,
            walletsInteractor = walletsInteractor,
        )

        try {
            Scenario(
                factory = factory,
                paymentMethodMetadata = paymentMethodMetadata,
                savedPaymentMethodMutator = savedPaymentMethodMutator,
                selectionHolder = selectionHolder,
                customerStateHolder = customerStateHolder,
                navigator = navigator,
                continueCoordinator = continueCoordinator,
                onClickOverrideDelegate = onClickOverrideDelegate,
                onClickOverrideCalls = onClickOverrideCalls,
                eventReporter = eventReporter,
                testScope = testScope,
                sheetActivityStateHolder = sheetActivityStateHolder,
            ).block()
            eventReporter.validate()
            sheetActivityStateHolder.resultTurbine.ensureAllEventsConsumed()
            continueCoordinator.validate()
            onClickOverrideCalls.ensureAllEventsConsumed()
        } finally {
            testScope.coroutineContext.cancelChildren()
            testScope.coroutineContext.job.children.toList().joinAll()
        }
    }

    private class Scenario(
        val factory: InitialPaymentOptionsScreenFactory,
        val paymentMethodMetadata: PaymentMethodMetadata,
        val savedPaymentMethodMutator: SavedPaymentMethodMutator,
        val selectionHolder: EmbeddedSelectionHolder,
        val customerStateHolder: CustomerStateHolder,
        val navigator: EmbeddedNavigator,
        val continueCoordinator: FakeSheetActivityContinueCoordinator,
        val onClickOverrideDelegate: OnClickDelegateOverrideImpl,
        val onClickOverrideCalls: Turbine<Unit>,
        val eventReporter: FakeEventReporter,
        val testScope: TestScope,
        val sheetActivityStateHolder: FakeSheetActivityStateHolder,
    ) {
        fun reportHorizontalVisibility(screen: EmbeddedNavigator.Screen.HorizontalPaymentOptions) {
            screen.interactor.handleViewAction(
                AddPaymentMethodInteractor.ViewAction.UpdatePaymentMethodVisibility(
                    AddPaymentMethodInitialVisibilityTrackerData(
                        paymentMethodCodes = listOf("card"),
                        tabWidth = 100.dp,
                        screenWidth = 100.dp,
                        innerPadding = 0.dp,
                    )
                )
            )
        }

        suspend fun createTapToAddStateHolder(helper: FakeTapToAddHelper): SheetActivityStateHolder {
            val linkAccountHolder = LinkAccountHolder(SavedStateHandle())
            lateinit var confirmationFactory: SavedPaymentMethodConfirmScreenFactory
            val experiment = FakePrimaryButtonExperiment()
            val holder = DefaultSheetActivityStateHolder(
                paymentMethodMetadata = paymentMethodMetadata,
                selectionHolder = selectionHolder,
                configuration = PaymentSheet.Configuration("Merchant").asCommonConfiguration(),
                sheetAction = SheetAction.Confirm,
                sheetBehavior = SheetBehaviorTestFactory.paymentSheet(),
                linkConfigurationCoordinator = FakeLinkConfigurationCoordinator(),
                sheetAttemptHolder = SheetAttemptHolder(SavedStateHandle()),
                onClickDelegate = OnClickDelegateOverrideImpl(),
                eventReporter = FakeEventReporter(),
                primaryButtonExperiment = experiment,
                coroutineScope = testScope,
                confirmationHandler = FakeConfirmationHandler(),
                tapToAddHelper = helper,
                customerStateHolder = customerStateHolder,
                linkAccountHolder = linkAccountHolder,
                launchMode = EmbeddedLaunchMode.PaymentOptions,
                embeddedNavigatorProvider = Provider { navigator },
                initialPaymentOptionsScreenFactoryProvider = Provider { factory },
                savedPaymentMethodConfirmScreenFactoryProvider = Provider { confirmationFactory },
            )
            assertThat(experiment.getIconCalls.awaitItem()).isEqualTo(paymentMethodMetadata)
            experiment.validate()
            confirmationFactory = SavedPaymentMethodConfirmScreenFactory(
                interactorFactory = FakeSavedPaymentMethodConfirmInteractor.Factory(),
                sheetActivityStateHolder = holder,
                sheetSubmitter = FakeSheetSubmitter(),
                embeddedSelectionHolder = selectionHolder,
                customerStateHolder = customerStateHolder,
                linkAccountHolder = linkAccountHolder,
                launchMode = EmbeddedLaunchMode.PaymentOptions,
            )
            return holder
        }
    }
}

private class FakeEmbeddedUpdateScreenInteractorFactory : EmbeddedUpdateScreenInteractorFactory {
    override fun createUpdateScreenInteractor(
        displayableSavedPaymentMethod: com.stripe.android.paymentsheet.DisplayableSavedPaymentMethod,
    ): com.stripe.android.paymentsheet.ui.UpdatePaymentMethodInteractor {
        return com.stripe.android.paymentsheet.ui.FakeUpdatePaymentMethodInteractor()
    }
}
