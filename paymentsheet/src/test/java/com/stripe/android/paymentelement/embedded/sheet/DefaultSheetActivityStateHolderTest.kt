package com.stripe.android.paymentelement.embedded.sheet

import androidx.lifecycle.SavedStateHandle
import app.cash.turbine.Turbine
import app.cash.turbine.TurbineTestContext
import app.cash.turbine.test
import com.google.common.truth.Truth.assertThat
import com.stripe.android.common.analytics.experiment.FakePrimaryButtonExperiment
import com.stripe.android.common.model.asCommonConfiguration
import com.stripe.android.common.taptoadd.FakeTapToAddHelper
import com.stripe.android.common.taptoadd.TapToAddNextStep
import com.stripe.android.core.strings.resolvableString
import com.stripe.android.link.LinkAccountUpdate
import com.stripe.android.link.TestFactory
import com.stripe.android.link.account.LinkAccountHolder
import com.stripe.android.lpmfoundations.paymentmethod.PaymentMethodMetadataFactory
import com.stripe.android.model.LinkBrand
import com.stripe.android.model.PaymentIntentFixtures
import com.stripe.android.model.PaymentMethodFixtures
import com.stripe.android.model.PaymentMethodFixtures.CARD_PAYMENT_METHOD
import com.stripe.android.model.SetupIntentFixtures
import com.stripe.android.model.StripeIntent
import com.stripe.android.paymentelement.EmbeddedPaymentElement
import com.stripe.android.paymentelement.confirmation.ConfirmationHandler
import com.stripe.android.paymentelement.confirmation.FakeConfirmationHandler
import com.stripe.android.paymentelement.embedded.DefaultEmbeddedSelectionHolder
import com.stripe.android.paymentelement.embedded.EmbeddedActivityResult
import com.stripe.android.paymentelement.embedded.EmbeddedLaunchMode
import com.stripe.android.paymentelement.embedded.EmbeddedSelectionHolder
import com.stripe.android.paymentelement.embedded.SheetAction
import com.stripe.android.paymentelement.embedded.SheetAttempt
import com.stripe.android.paymentelement.embedded.SheetAttemptHolder
import com.stripe.android.paymentelement.embedded.SheetBehavior
import com.stripe.android.paymentelement.embedded.SheetSyncedState
import com.stripe.android.paymentelement.embedded.content.EmbeddedConfirmationStateFixtures
import com.stripe.android.paymentelement.embedded.form.OnClickDelegateOverrideImpl
import com.stripe.android.paymentelement.embedded.form.OnClickOverrideDelegate
import com.stripe.android.paymentelement.embedded.form.confirmationStateComplete
import com.stripe.android.paymentelement.embedded.form.confirmationStateConfirming
import com.stripe.android.paymentsheet.FakeCustomerStateHolder
import com.stripe.android.paymentsheet.analytics.FakeEventReporter
import com.stripe.android.paymentsheet.model.PaymentSelection
import com.stripe.android.paymentsheet.state.LinkState
import com.stripe.android.paymentsheet.ui.FakeAddPaymentMethodInteractor
import com.stripe.android.paymentsheet.ui.PrimaryButton
import com.stripe.android.paymentsheet.ui.PrimaryButtonIcon
import com.stripe.android.paymentsheet.ui.PrimaryButtonProcessingState
import com.stripe.android.paymentsheet.verticalmode.FakeManageScreenInteractor
import com.stripe.android.paymentsheet.verticalmode.FakePaymentMethodVerticalLayoutInteractor
import com.stripe.android.paymentsheet.verticalmode.FakeSavedPaymentMethodConfirmInteractor
import com.stripe.android.paymentsheet.verticalmode.SavedPaymentMethodConfirmInteractor
import com.stripe.android.paymentsheet.verticalmode.VerticalModeFormInteractor
import com.stripe.android.testing.CleanupTestRule
import com.stripe.android.testing.CoroutineTestRule
import com.stripe.android.ui.core.R
import com.stripe.android.uicore.utils.stateFlowOf
import com.stripe.android.utils.FakeLinkConfigurationCoordinator
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Rule
import org.junit.Test
import org.junit.rules.RuleChain
import javax.inject.Provider

@Suppress("LargeClass")
internal class DefaultSheetActivityStateHolderTest {
    private val closeFormInteractorRule = CleanupTestRule(VerticalModeFormInteractor::close)

    private val coroutineScopeCleanupRule = CleanupTestRule<CoroutineScope> { cancel() }

    @get:Rule
    val ruleChain: RuleChain = RuleChain.outerRule(CoroutineTestRule())
        .around(closeFormInteractorRule)
        .around(coroutineScopeCleanupRule)

    @Test
    fun `PaymentSheet logs out the attempted Link selection after scope cancellation`() = testScenario(
        behavior = SheetBehaviorTestFactory.paymentSheet(),
        attempt = SheetAttempt(PaymentSelection.Link(brand = LinkBrand.Link), SheetAttempt.Origin.WalletButton),
        linkState = signedInLinkState(),
    ) {
        selectionHolder.setSelection(PaymentSelection.Saved(CARD_PAYMENT_METHOD))
        confirmationHandler.state.value = confirmationStateComplete(true)
        viewModelScope.cancel()

        assertThat(eventReporter.paymentSuccessCalls.awaitItem().paymentSelection)
            .isEqualTo(PaymentSelection.Link(brand = LinkBrand.Link))
        assertThat(linkCoordinator.logOutCalls.awaitItem()).isEqualTo(TestFactory.LINK_CONFIGURATION)
        assertThat(stateHolder.state.value.processingState).isEqualTo(PrimaryButtonProcessingState.Completed)
        eventReporter.paymentSuccessCalls.ensureAllEventsConsumed()
    }

    @Test
    fun `Link failure and cancellation do not log out and retry success logs out once`() = testScenario(
        behavior = SheetBehaviorTestFactory.paymentSheet(),
        attempt = SheetAttempt(PaymentSelection.Link(brand = LinkBrand.Link), SheetAttempt.Origin.PrimaryButton),
        linkState = signedInLinkState(),
    ) {
        confirmationHandler.state.value = ConfirmationHandler.State.Complete(
            ConfirmationHandler.Result.Failed(
                cause = IllegalStateException(),
                message = "Failed".resolvableString,
                type = ConfirmationHandler.Result.Failed.ErrorType.Transaction(),
            )
        )
        eventReporter.paymentFailureCalls.awaitItem()
        confirmationHandler.state.value = ConfirmationHandler.State.Complete(
            ConfirmationHandler.Result.Canceled(ConfirmationHandler.Result.Canceled.Action.None)
        )
        linkCoordinator.logOutCalls.expectNoEvents()
        confirmationHandler.state.value = confirmationStateComplete(true)
        eventReporter.paymentSuccessCalls.awaitItem()
        assertThat(linkCoordinator.logOutCalls.awaitItem()).isEqualTo(TestFactory.LINK_CONFIGURATION)
    }

    @Test
    fun `PaymentSheet non-Link success does not log out a Link current row`() = testScenario(
        behavior = SheetBehaviorTestFactory.paymentSheet(),
        attempt = SheetAttempt(PaymentSelection.Saved(CARD_PAYMENT_METHOD), SheetAttempt.Origin.PrimaryButton),
        linkState = signedInLinkState(),
    ) {
        selectionHolder.setSelection(PaymentSelection.Link(brand = LinkBrand.Link))
        confirmationHandler.state.value = confirmationStateComplete(true)
        eventReporter.paymentSuccessCalls.awaitItem()
    }

    @Test
    fun `Embedded Link success does not log out`() = testScenario(
        attempt = SheetAttempt(PaymentSelection.Link(brand = LinkBrand.Link), SheetAttempt.Origin.PrimaryButton),
        linkState = signedInLinkState(),
    ) {
        confirmationHandler.state.value = confirmationStateComplete(true)
        eventReporter.paymentSuccessCalls.awaitItem()
    }

    @Test
    fun `Checkout Link success does not log out`() = testScenario(
        behavior = SheetBehaviorTestFactory.checkout(),
        attempt = SheetAttempt(PaymentSelection.Link(brand = LinkBrand.Link), SheetAttempt.Origin.PrimaryButton),
        linkState = signedInLinkState(),
    ) {
        confirmationHandler.state.value = confirmationStateComplete(true)
        eventReporter.paymentSuccessCalls.awaitItem()
    }

    @Test
    fun `logout failure preserves successful payment state`() = testScenario(
        behavior = SheetBehaviorTestFactory.paymentSheet(),
        attempt = SheetAttempt(PaymentSelection.Link(brand = LinkBrand.Link), SheetAttempt.Origin.PrimaryButton),
        linkState = signedInLinkState(),
        linkCoordinator = FakeLinkConfigurationCoordinator(logOutResult = Result.failure(IllegalStateException())),
    ) {
        confirmationHandler.state.value = confirmationStateComplete(true)
        eventReporter.paymentSuccessCalls.awaitItem()
        linkCoordinator.logOutCalls.awaitItem()
        assertThat(stateHolder.state.value.processingState).isEqualTo(PrimaryButtonProcessingState.Completed)
        assertThat(stateHolder.state.value.error).isNull()
    }

    private fun signedInLinkState() = LinkState(
        configuration = TestFactory.LINK_CONFIGURATION,
        loginState = LinkState.LoginState.LoggedIn,
        signupMode = null,
    )

    @Test
    fun `wallet result analytics uses the attempt while preserving the saved selection`() = testScenario(
        sheetAction = SheetAction.Confirm,
        attempt = SheetAttempt(PaymentSelection.GooglePay, SheetAttempt.Origin.WalletButton),
    ) {
        val savedSelection = PaymentSelection.Saved(CARD_PAYMENT_METHOD)
        selectionHolder.setSelection(savedSelection)

        confirmationHandler.state.value = ConfirmationHandler.State.Complete(
            ConfirmationHandler.Result.Failed(
                cause = IllegalStateException("Wallet failed"),
                message = "Something went wrong".resolvableString,
                type = ConfirmationHandler.Result.Failed.ErrorType.Transaction(),
            ),
        )

        assertThat(eventReporter.paymentFailureCalls.awaitItem().paymentSelection).isEqualTo(PaymentSelection.GooglePay)
        assertThat(selectionHolder.selection.value).isEqualTo(savedSelection)
        assertThat(stateHolder.state.value.error).isEqualTo("Something went wrong".resolvableString)
    }

    @Test
    fun `clears confirmation error when another saved row is selected`() = testScenario {
        val selected = PaymentSelection.Saved(CARD_PAYMENT_METHOD)
        selectionHolder.setSelection(selected)
        stateHolder.state.test {
            awaitItem()
            confirmationHandler.state.value = confirmationStateComplete(false)
            assertThat(awaitItem().error).isEqualTo("Something went wrong".resolvableString)

            selectionHolder.setSelection(PaymentSelection.Saved(CARD_PAYMENT_METHOD.copy(id = "pm_other")))

            assertThat(awaitItem().error).isNull()
        }
    }

    @Test
    fun `preserves confirmation error when selection has not changed`() = testScenario {
        val selected = PaymentSelection.Saved(CARD_PAYMENT_METHOD)
        selectionHolder.setSelection(selected)
        stateHolder.state.test {
            awaitItem()
            confirmationHandler.state.value = confirmationStateComplete(false)
            assertThat(awaitItem().error).isEqualTo("Something went wrong".resolvableString)

            selectionHolder.setSelection(selected.copy())

            expectNoEvents()
            assertThat(stateHolder.state.value.error).isEqualTo("Something went wrong".resolvableString)
        }
    }

    @Test
    fun `Confirm always shows the primary button including in PaymentOptions`() = testScenario(
        sheetAction = SheetAction.Confirm,
        launchMode = EmbeddedLaunchMode.PaymentOptions,
    ) {
        assertThat(stateHolder.isPrimaryButtonVisible(null)).isTrue()
        val card = PaymentSelection.Saved(PaymentMethodFixtures.CARD_PAYMENT_METHOD)
        assertThat(stateHolder.isPrimaryButtonVisible(card)).isTrue()
    }

    @Test
    fun `Continue shows the saved-row primary button only when confirmation is required`() = testScenario(
        sheetAction = SheetAction.Continue,
    ) {
        assertThat(stateHolder.isPrimaryButtonVisible(null)).isFalse()
        val card = PaymentSelection.Saved(PaymentMethodFixtures.CARD_PAYMENT_METHOD)
        assertThat(stateHolder.isPrimaryButtonVisible(card)).isFalse()
        assertThat(stateHolder.isPrimaryButtonVisible(PaymentSelection.Saved(PaymentMethodFixtures.US_BANK_ACCOUNT)))
            .isTrue()
    }

    @Test
    fun `state initializes correctly`() = testScenario {
        stateHolder.state.test {
            val state = awaitItem()
            assertThat(state.processingState).isEqualTo(PrimaryButtonProcessingState.Idle(null))
            assertThat(state.isEnabled).isFalse()
            assertThat(state.primaryButtonLabel).isEqualTo(
                resolvableString(
                    id = R.string.stripe_pay_button_amount,
                    formatArgs = arrayOf("$10.99")
                )
            )
            assertThat(state.primaryButtonIcon).isEqualTo(PrimaryButtonIcon.Lock)
        }
    }

    @Test
    fun `confirmation button uses experiment lock icon`() = assertConfirmationButtonIcon(PrimaryButtonIcon.Lock)

    @Test
    fun `confirmation button uses experiment no icon`() = assertConfirmationButtonIcon(PrimaryButtonIcon.None)

    @Test
    fun `confirmation button uses experiment secure icon`() = assertConfirmationButtonIcon(PrimaryButtonIcon.Secure)

    @Test
    fun `experiment icon is preserved through selection and processing updates`() = testScenario(
        primaryButtonIcon = PrimaryButtonIcon.None,
    ) {
        stateHolder.state.test {
            assertThat(awaitItem().primaryButtonIcon).isEqualTo(PrimaryButtonIcon.None)

            selectionHolder.setSelection(PaymentMethodFixtures.CARD_PAYMENT_SELECTION)
            assertThat(awaitItem().primaryButtonIcon).isEqualTo(PrimaryButtonIcon.None)
            stateHolder.updateProcessing(true)
            assertThat(awaitItem().primaryButtonIcon).isEqualTo(PrimaryButtonIcon.None)
            primaryButtonExperiment.getIconCalls.expectNoEvents()
        }
    }

    @Test
    fun `continue button does not access experiment`() = testScenario(
        config = EmbeddedPaymentElement.Configuration.Builder("Example, Inc.")
            .formSheetAction(EmbeddedPaymentElement.FormSheetAction.Continue)
            .build(),
    ) {
        stateHolder.state.test {
            assertThat(awaitItem().primaryButtonIcon).isEqualTo(PrimaryButtonIcon.None)
        }
        primaryButtonExperiment.getIconCalls.expectNoEvents()
    }

    @Test
    fun `payment options does not access experiment`() = testScenario(
        launchMode = EmbeddedLaunchMode.PaymentOptions,
        sheetAction = SheetAction.Continue,
    ) {
        stateHolder.state.test {
            assertThat(awaitItem().primaryButtonIcon).isEqualTo(PrimaryButtonIcon.None)
        }
        primaryButtonExperiment.getIconCalls.expectNoEvents()
    }

    @Test
    fun `state is initialized correctly when formSheetAction=continue`() = testScenario(
        config = EmbeddedPaymentElement.Configuration.Builder("Example, Inc.")
            .formSheetAction(EmbeddedPaymentElement.FormSheetAction.Continue)
            .build()
    ) {
        stateHolder.state.test {
            val state = awaitItem()
            assertThat(state.primaryButtonLabel).isEqualTo(
                resolvableString(R.string.stripe_continue_button_label)
            )
            assertThat(state.primaryButtonIcon).isEqualTo(PrimaryButtonIcon.None)
        }
    }

    @Test
    fun `state returns label from config if provided`() {
        testScenario(
            config = EmbeddedPaymentElement.Configuration.Builder("Example, Inc.")
                .primaryButtonLabel("Test Label")
                .build()
        ) {
            stateHolder.state.test {
                assertThat(awaitItem().primaryButtonLabel).isEqualTo("Test Label".resolvableString)
            }
        }
    }

    @Test
    fun `state returns label from config if provided when formSheetAction=continue`() {
        testScenario(
            config = EmbeddedPaymentElement.Configuration.Builder("Example, Inc.")
                .formSheetAction(EmbeddedPaymentElement.FormSheetAction.Continue)
                .primaryButtonLabel("Test Label")
                .build()
        ) {
            stateHolder.state.test {
                assertThat(awaitItem().primaryButtonLabel).isEqualTo("Test Label".resolvableString)
            }
        }
    }

    @Test
    fun `state returns correct label for setup intent`() {
        testScenario(stripeIntent = SetupIntentFixtures.SI_REQUIRES_PAYMENT_METHOD) {
            stateHolder.state.test {
                assertThat(awaitItem().primaryButtonLabel)
                    .isEqualTo(R.string.stripe_setup_button_label.resolvableString)
            }
        }
    }

    @Test
    fun `PaymentOptions with Continue action uses continue label regardless of formSheetAction`() {
        testScenario(
            launchMode = EmbeddedLaunchMode.PaymentOptions,
            sheetAction = SheetAction.Continue,
        ) {
            stateHolder.state.test {
                val state = awaitItem()
                assertThat(state.primaryButtonLabel).isEqualTo(
                    resolvableString(R.string.stripe_continue_button_label)
                )
                assertThat(state.primaryButtonIcon).isEqualTo(PrimaryButtonIcon.None)
            }
        }
    }

    @Test
    fun `state updates isEnabled when selection is set`() = testScenario {
        stateHolder.state.test {
            assertThat(awaitItem().isEnabled).isFalse()
            selectionHolder.setSelection(PaymentMethodFixtures.CARD_PAYMENT_SELECTION)
            assertThat(awaitItem().isEnabled).isTrue()
        }
    }

    @Test
    fun `state updates processing correctly while confirming`() = testScenario {
        stateHolder.state.test {
            awaitAndVerifyInitialState()

            val selection = PaymentMethodFixtures.CARD_PAYMENT_SELECTION
            selectionHolder.setSelection(selection)

            val enabledState = awaitItem()
            assertThat(enabledState.processingState).isEqualTo(PrimaryButtonProcessingState.Idle(null))
            assertThat(enabledState.isProcessing).isFalse()
            assertThat(enabledState.isEnabled).isTrue()

            confirmationHandler.state.value = confirmationStateConfirming(selection)
            val processingState = awaitItem()
            assertThat(processingState.isEnabled).isFalse()
            assertThat(processingState.processingState).isEqualTo(PrimaryButtonProcessingState.Processing)
            assertThat(processingState.isProcessing).isTrue()
        }
    }

    @Test
    fun `state updates when confirmation is successful`() = testScenario {
        stateHolder.state.test {
            awaitAndVerifyInitialState()
            confirmationHandler.state.value = confirmationStateComplete(true)

            val completedState = awaitItem()
            assertThat(completedState.processingState).isEqualTo(PrimaryButtonProcessingState.Completed)
            assertThat(completedState.isProcessing).isFalse()
        }
    }

    @Test
    fun `state re-enables if confirmation fails`() = testScenario {
        stateHolder.state.test {
            awaitAndVerifyInitialState()
            val selection = PaymentMethodFixtures.CARD_PAYMENT_SELECTION
            selectionHolder.setSelection(selection)

            // State emitted from setting selection
            assertThat(awaitItem().isEnabled).isTrue()

            confirmationHandler.state.value = confirmationStateConfirming(selection)
            val processingState = awaitItem()
            assertThat(processingState.isProcessing).isTrue()
            assertThat(processingState.isEnabled).isFalse()
            assertThat(processingState.processingState).isEqualTo(PrimaryButtonProcessingState.Processing)

            confirmationHandler.state.value = confirmationStateComplete(false)
            val failedState = awaitItem()
            assertThat(failedState.isEnabled).isTrue()
            assertThat(failedState.isProcessing).isFalse()
            assertThat(failedState.processingState).isEqualTo(PrimaryButtonProcessingState.Idle(null))
            assertThat(failedState.error).isEqualTo("Something went wrong".resolvableString)
        }
    }

    @Test
    fun `confirming state clears errors`() = testScenario {
        stateHolder.state.test {
            awaitAndVerifyInitialState()

            confirmationHandler.state.value = confirmationStateComplete(false)
            val failedState = awaitItem()
            assertThat(failedState.error).isEqualTo("Something went wrong".resolvableString)

            confirmationHandler.state.value =
                confirmationStateConfirming(PaymentMethodFixtures.CARD_PAYMENT_SELECTION)
            val confirmingState = awaitItem()
            assertThat(confirmingState.error).isNull()
        }
    }

    @Test
    fun `canceled result clears errors`() = testScenario {
        stateHolder.state.test {
            awaitAndVerifyInitialState()

            confirmationHandler.state.value = confirmationStateComplete(false)
            assertThat(awaitItem().error).isEqualTo("Something went wrong".resolvableString)

            confirmationHandler.state.value = ConfirmationHandler.State.Complete(
                result = ConfirmationHandler.Result.Canceled(
                    action = ConfirmationHandler.Result.Canceled.Action.None
                )
            )
            val canceledState = awaitItem()
            assertThat(canceledState.error).isNull()
            assertThat(canceledState.isProcessing).isFalse()
        }
    }

    @Test
    fun `updateError updates error`() = testScenario {
        stateHolder.state.test {
            awaitAndVerifyInitialState()

            stateHolder.updateError("Something went wrong".resolvableString)
            assertThat(awaitItem().error).isEqualTo("Something went wrong".resolvableString)
        }
    }

    @Test
    fun `updateProcessing starts processing and clears error`() = testScenario {
        stateHolder.updateError("Something went wrong".resolvableString)

        stateHolder.state.test {
            assertThat(awaitItem().error).isEqualTo("Something went wrong".resolvableString)

            stateHolder.updateProcessing(true)

            val state = awaitItem()
            assertThat(state.isProcessing).isTrue()
            assertThat(state.processingState).isEqualTo(PrimaryButtonProcessingState.Processing)
            assertThat(state.isEnabled).isFalse()
            assertThat(state.error).isNull()
        }
    }

    @Test
    fun `updateProcessing stops processing and re-enables for selection`() = testScenario {
        val error = "Something went wrong".resolvableString
        selectionHolder.setSelection(PaymentMethodFixtures.CARD_PAYMENT_SELECTION)
        stateHolder.updateProcessing(true)
        stateHolder.updateError(error)

        stateHolder.state.test {
            assertThat(awaitItem().isProcessing).isTrue()

            stateHolder.updateProcessing(false)

            val state = awaitItem()
            assertThat(state.isProcessing).isFalse()
            assertThat(state.processingState).isEqualTo(PrimaryButtonProcessingState.Idle(null))
            assertThat(state.isEnabled).isTrue()
            assertThat(state.error).isEqualTo(error)
        }
    }

    @Test
    fun `updateProcessing stops processing and stays disabled without selection`() = testScenario {
        stateHolder.updateProcessing(true)

        stateHolder.state.test {
            assertThat(awaitItem().isProcessing).isTrue()

            stateHolder.updateProcessing(false)

            assertThat(awaitItem().isEnabled).isFalse()
        }
    }

    @Test
    fun `updateMandate updates mandateText`() = testScenario {
        stateHolder.state.test {
            awaitAndVerifyInitialState()

            stateHolder.updateMandate("Some new mandate".resolvableString)
            assertThat(awaitItem().mandateText).isEqualTo("Some new mandate".resolvableString)
        }
    }

    @Test
    fun `disabled primary button click requests form validation`() = testScenario {
        stateHolder.validationRequested.test {
            stateHolder.onPrimaryButtonDisabledClick()

            assertThat(awaitItem()).isEqualTo(Unit)
        }
    }

    @Test
    fun `disabled primary button click invokes US bank validation`() = testScenario {
        var validationRequested = false
        stateHolder.updatePrimaryButton {
            PrimaryButton.UIState(
                label = "Continue".resolvableString,
                canClickWhileDisabled = true,
                onClick = {},
                onDisabledClick = { validationRequested = true },
                enabled = false,
                icon = PrimaryButtonIcon.None,
            )
        }

        stateHolder.onPrimaryButtonDisabledClick()

        assertThat(validationRequested).isTrue()
    }

    @Test
    fun `clearing bank override restores disabled click validation`() = testScenario {
        stateHolder.updatePrimaryButton {
            PrimaryButton.UIState(
                label = "Continue".resolvableString,
                onClick = {},
                enabled = false,
                icon = PrimaryButtonIcon.None,
                canClickWhileDisabled = false,
            )
        }
        assertThat(stateHolder.state.value.canClickWhileDisabled).isFalse()
        stateHolder.updatePrimaryButton { null }
        assertThat(stateHolder.state.value.canClickWhileDisabled).isTrue()
        stateHolder.validationRequested.test {
            stateHolder.onPrimaryButtonDisabledClick()
            assertThat(awaitItem()).isEqualTo(Unit)
        }
    }

    @Test
    fun `processing blocks bank disabled clicks`() = testScenario {
        val disabledClicks = Turbine<Unit>()
        stateHolder.updatePrimaryButton {
            PrimaryButton.UIState(
                label = "Continue".resolvableString,
                onClick = {},
                enabled = false,
                icon = PrimaryButtonIcon.None,
                canClickWhileDisabled = true,
                onDisabledClick = { disabledClicks.add(Unit) },
            )
        }
        assertThat(stateHolder.state.value.canClickWhileDisabled).isTrue()
        stateHolder.updateProcessing(true)
        stateHolder.onPrimaryButtonDisabledClick()
        disabledClicks.ensureAllEventsConsumed()
    }

    @Test
    fun `updatePrimaryButton updates primary button state`() = testScenario {
        stateHolder.state.test {
            awaitAndVerifyInitialState()

            stateHolder.updatePrimaryButton {
                PrimaryButton.UIState(
                    label = "Do something".resolvableString,
                    onClick = {},
                    enabled = true,
                    icon = PrimaryButtonIcon.Lock
                )
            }

            val updateState = awaitItem()
            assertThat(updateState.isEnabled).isTrue()
            assertThat(updateState.primaryButtonLabel).isEqualTo("Do something".resolvableString)
            assertThat(onClickOverrideDelegate.onClickOverride).isNotNull()

            stateHolder.updatePrimaryButton { null }

            val nullState = awaitItem()
            assertThat(nullState.isEnabled).isFalse()
            assertThat(nullState.primaryButtonLabel).isEqualTo(
                resolvableString(
                    id = R.string.stripe_pay_button_amount,
                    formatArgs = arrayOf("$10.99")
                )
            )
            assertThat(onClickOverrideDelegate.onClickOverride).isNull()
        }
    }

    @Test
    fun `selection update to null does not emit event if primaryButtonUiState is not null`() = testScenario {
        stateHolder.state.test {
            awaitAndVerifyInitialState()

            stateHolder.updatePrimaryButton {
                PrimaryButton.UIState(
                    label = "Do something".resolvableString,
                    onClick = {},
                    enabled = true,
                    icon = PrimaryButtonIcon.Lock
                )
            }

            val updateState = awaitItem()
            assertThat(updateState.isEnabled).isTrue()

            selectionHolder.setSelection(null)

            expectNoEvents()
        }
    }

    @Test
    fun `setting selection to null disables button`() = testScenario {
        stateHolder.state.test {
            awaitAndVerifyInitialState()

            selectionHolder.setSelection(PaymentMethodFixtures.CARD_PAYMENT_SELECTION)
            assertThat(awaitItem().isEnabled).isTrue()

            selectionHolder.setSelection(null)
            assertThat(awaitItem().isEnabled).isFalse()
        }
    }

    @Test
    fun `setting selection while processing keeps button disabled`() = testScenario {
        stateHolder.state.test {
            awaitAndVerifyInitialState()

            confirmationHandler.state.value =
                confirmationStateConfirming(PaymentMethodFixtures.CARD_PAYMENT_SELECTION)
            val processingState = awaitItem()
            assertThat(processingState.isProcessing).isTrue()
            assertThat(processingState.isEnabled).isFalse()

            selectionHolder.setSelection(PaymentMethodFixtures.CARD_PAYMENT_SELECTION)
            expectNoEvents()
        }
    }

    @Test
    fun `TapToAddResult ShowSavedPaymentMethods sets state helper result as expected`() {
        val tapToAddHelper = FakeTapToAddHelper()
        val customerStateHolder = FakeCustomerStateHolder()
        val expectedSelection = PaymentSelection.Saved(CARD_PAYMENT_METHOD)
        testScenario(
            tapToAddHelper = tapToAddHelper,
            customerStateHolder = customerStateHolder,
        ) {
            stateHolder.result.test {
                tapToAddHelper.emitNextStep(
                    TapToAddNextStep.ShowSavedPaymentMethods(
                        paymentSelection = expectedSelection,
                    )
                )

                assertThat(awaitItem()).isEqualTo(
                    EmbeddedActivityResult.SelectionReturned(
                        selection = expectedSelection,
                        synced = SheetSyncedState(
                            customerState = customerStateHolder.customer.value,
                            linkAccountInfo = LinkAccountUpdate.Value(null),
                            previousNewSelections = selectionHolder.previousNewSelections,
                        ),
                        checkoutSessionResponse = null,
                        launchMode = EmbeddedLaunchMode.Form(
                            selectedPaymentMethodCode = "card",
                        ),
                    )
                )
            }
        }
    }

    @Test
    fun `TapToAddResult Complete sets state helper result as expected`() {
        val tapToAddHelper = FakeTapToAddHelper()
        val customerStateHolder = FakeCustomerStateHolder()
        testScenario(
            tapToAddHelper = tapToAddHelper,
            customerStateHolder = customerStateHolder,
        ) {
            stateHolder.result.test {
                tapToAddHelper.emitNextStep(TapToAddNextStep.Complete)

                assertThat(awaitItem()).isEqualTo(
                    EmbeddedActivityResult.Confirmed(
                        synced = SheetSyncedState(
                            customerState = customerStateHolder.customer.value,
                            linkAccountInfo = LinkAccountUpdate.Value(null),
                            previousNewSelections = selectionHolder.previousNewSelections,
                        ),
                        launchMode = EmbeddedLaunchMode.Form(
                            selectedPaymentMethodCode = "card",
                        ),
                    )
                )
            }
        }
    }

    @Test
    fun `TapToAddResult Continue sets state helper result as expected`() {
        val tapToAddHelper = FakeTapToAddHelper()
        val customerStateHolder = FakeCustomerStateHolder()
        testScenario(
            tapToAddHelper = tapToAddHelper,
            customerStateHolder = customerStateHolder,
        ) {
            val expectedSelection = PaymentSelection.Saved(CARD_PAYMENT_METHOD)

            stateHolder.result.test {
                tapToAddHelper.emitNextStep(
                    TapToAddNextStep.Continue(
                        paymentSelection = expectedSelection,
                    )
                )

                assertThat(awaitItem()).isEqualTo(
                    EmbeddedActivityResult.SelectionReturned(
                        selection = expectedSelection,
                        synced = SheetSyncedState(
                            customerState = customerStateHolder.customer.value,
                            linkAccountInfo = LinkAccountUpdate.Value(null),
                            previousNewSelections = selectionHolder.previousNewSelections,
                        ),
                        checkoutSessionResponse = null,
                        launchMode = EmbeddedLaunchMode.Form(
                            selectedPaymentMethodCode = "card",
                        ),
                    )
                )
            }
            assertThat(customerStateHolder.addPaymentMethodTurbine.awaitItem()).isEqualTo(
                expectedSelection.paymentMethod
            )
        }
    }

    @Test
    fun `TapToAddResult confirm saved payment method replaces current screen`() {
        val tapToAddHelper = FakeTapToAddHelper()
        val interactorFactory = RecordingSavedPaymentMethodConfirmInteractorFactory()
        val expectedSelection = PaymentSelection.Saved(CARD_PAYMENT_METHOD)
        testScenario(
            tapToAddHelper = tapToAddHelper,
            initialScreen = createHorizontalPaymentOptionsScreen(),
            savedPaymentMethodConfirmInteractorFactory = interactorFactory,
        ) {
            stateHolder.result.test {
                navigator.screen.test {
                    assertThat(awaitItem()).isInstanceOf(
                        EmbeddedNavigator.Screen.HorizontalPaymentOptions::class.java
                    )

                    tapToAddHelper.emitNextStep(
                        TapToAddNextStep.ConfirmSavedPaymentMethod(
                            paymentSelection = expectedSelection,
                        )
                    )

                    assertThat(awaitItem()).isInstanceOf(
                        EmbeddedNavigator.Screen.SavedPaymentMethodConfirm::class.java
                    )
                    assertThat(navigator.canGoBack).isFalse()
                }

                expectNoEvents()
            }

            assertThat(interactorFactory.createCalls.awaitItem()).isEqualTo(expectedSelection)
            interactorFactory.createCalls.ensureAllEventsConsumed()
        }
    }

    @Test
    fun `PaymentOptions Continue TapToAdd confirmation preserves previous screen and closes replaced form`() {
        val tapToAddHelper = FakeTapToAddHelper()
        val confirmInteractor = FakeSavedPaymentMethodConfirmInteractor()
        val interactorFactory = RecordingSavedPaymentMethodConfirmInteractorFactory(confirmInteractor)
        val expectedSelection = PaymentSelection.Saved(CARD_PAYMENT_METHOD)
        val paymentOptionsInteractor = FakePaymentMethodVerticalLayoutInteractor.create()
        val paymentOptionsScreen = createVerticalPaymentOptionsScreen(paymentOptionsInteractor)
        val formInteractor = RecordingVerticalModeFormInteractor()
        closeFormInteractorRule.track(formInteractor)
        val formScreen = createFormScreen(formInteractor)
        testScenario(
            sheetAction = SheetAction.Continue,
            tapToAddHelper = tapToAddHelper,
            launchMode = EmbeddedLaunchMode.PaymentOptions,
            initialBackStack = listOf(paymentOptionsScreen, formScreen),
            savedPaymentMethodConfirmInteractorFactory = interactorFactory,
        ) {
            stateHolder.result.test {
                navigator.screen.test {
                    assertThat(awaitItem()).isSameInstanceAs(formScreen)

                    tapToAddHelper.emitNextStep(
                        TapToAddNextStep.ConfirmSavedPaymentMethod(
                            paymentSelection = expectedSelection,
                        )
                    )

                    assertThat(awaitItem()).isInstanceOf(
                        EmbeddedNavigator.Screen.SavedPaymentMethodConfirm::class.java
                    )
                    assertThat(navigator.canGoBack).isTrue()
                    assertThat(formInteractor.closeCalls.awaitItem()).isEqualTo(Unit)

                    navigator.performAction(EmbeddedNavigator.Action.Back)

                    assertThat(awaitItem()).isSameInstanceAs(paymentOptionsScreen)
                    assertThat(navigator.canGoBack).isFalse()
                    assertThat(confirmInteractor.closeCalls.awaitItem()).isEqualTo(Unit)
                }

                expectNoEvents()
            }

            assertThat(interactorFactory.createCalls.awaitItem()).isEqualTo(expectedSelection)
            interactorFactory.validate()
            formInteractor.validate()
            confirmInteractor.validate()
            paymentOptionsInteractor.validate()
        }
    }

    private fun assertConfirmationButtonIcon(icon: PrimaryButtonIcon) = testScenario(primaryButtonIcon = icon) {
        stateHolder.state.test {
            assertThat(awaitItem().primaryButtonIcon).isEqualTo(icon)
        }
    }

    private class Scenario(
        val selectionHolder: EmbeddedSelectionHolder,
        val stateHolder: DefaultSheetActivityStateHolder,
        val confirmationHandler: FakeConfirmationHandler,
        val onClickOverrideDelegate: OnClickOverrideDelegate,
        val navigator: EmbeddedNavigator,
        val primaryButtonExperiment: FakePrimaryButtonExperiment,
        val eventReporter: FakeEventReporter,
        val linkCoordinator: FakeLinkConfigurationCoordinator,
        val viewModelScope: CoroutineScope,
    )

    @Suppress("LongMethod")
    private fun testScenario(
        stripeIntent: StripeIntent = PaymentIntentFixtures.PI_REQUIRES_PAYMENT_METHOD,
        primaryButtonIcon: PrimaryButtonIcon = PrimaryButtonIcon.Lock,
        config: EmbeddedPaymentElement.Configuration = EmbeddedConfirmationStateFixtures.defaultState().configuration,
        sheetAction: SheetAction = when (config.formSheetAction) {
            EmbeddedPaymentElement.FormSheetAction.Confirm -> SheetAction.Confirm
            EmbeddedPaymentElement.FormSheetAction.Continue -> SheetAction.Continue
        },
        attempt: SheetAttempt? = null,
        behavior: SheetBehavior = SheetBehaviorTestFactory.embedded(),
        linkState: LinkState? = null,
        linkCoordinator: FakeLinkConfigurationCoordinator = FakeLinkConfigurationCoordinator(),
        tapToAddHelper: FakeTapToAddHelper = FakeTapToAddHelper.noOp(),
        customerStateHolder: FakeCustomerStateHolder = FakeCustomerStateHolder(),
        launchMode: EmbeddedLaunchMode = EmbeddedLaunchMode.Form(
            selectedPaymentMethodCode = "card",
        ),
        initialScreen: EmbeddedNavigator.Screen = EmbeddedNavigator.Screen.ManageAll(
            FakeManageScreenInteractor()
        ),
        initialBackStack: List<EmbeddedNavigator.Screen> = listOf(initialScreen),
        savedPaymentMethodConfirmInteractorFactory: SavedPaymentMethodConfirmInteractor.Factory =
            FakeSavedPaymentMethodConfirmInteractor.Factory(),
        block: suspend Scenario.() -> Unit
    ) = runTest {
        val paymentMethodMetadata = PaymentMethodMetadataFactory.create(
            stripeIntent = stripeIntent,
            linkState = linkState,
        )
        val eventReporter = FakeEventReporter()
        val primaryButtonExperiment = FakePrimaryButtonExperiment(icon = primaryButtonIcon)
        val selectionHolder = DefaultEmbeddedSelectionHolder(SavedStateHandle())
        val onClickOverrideDelegate = OnClickDelegateOverrideImpl()
        val confirmationHandler = FakeConfirmationHandler()
        val viewModelScope = TestScope(UnconfinedTestDispatcher()).also { coroutineScopeCleanupRule.track(it) }
        val navigator = EmbeddedNavigator(
            coroutineScope = viewModelScope,
            initialBackStack = initialBackStack,
            eventReporter = FakeEventReporter(),
            sheetAnalytics = EmbeddedSheetAnalytics(SavedStateHandle(), FakeEventReporter()),
            launchMode = EmbeddedLaunchMode.PaymentOptions,
        )
        lateinit var screenFactory: SavedPaymentMethodConfirmScreenFactory
        val stateHolder = DefaultSheetActivityStateHolder(
            initialPaymentOptionsScreenFactoryProvider = Provider { error("Unexpected payment options reset") },
            sheetBehavior = behavior,
            linkConfigurationCoordinator = linkCoordinator,
            paymentMethodMetadata = paymentMethodMetadata,
            selectionHolder = selectionHolder,
            configuration = config.asCommonConfiguration(),
            sheetAction = sheetAction,
            sheetAttemptHolder = SheetAttemptHolder(SavedStateHandle()).also { it.attempt = attempt },
            coroutineScope = viewModelScope,
            onClickDelegate = onClickOverrideDelegate,
            eventReporter = eventReporter,
            primaryButtonExperiment = primaryButtonExperiment,
            confirmationHandler = confirmationHandler,
            tapToAddHelper = tapToAddHelper,
            customerStateHolder = customerStateHolder,
            linkAccountHolder = LinkAccountHolder(SavedStateHandle()),
            launchMode = launchMode,
            embeddedNavigatorProvider = Provider { navigator },
            savedPaymentMethodConfirmScreenFactoryProvider = Provider { screenFactory },
        )
        if (sheetAction == SheetAction.Confirm) {
            assertThat(primaryButtonExperiment.getIconCalls.awaitItem()).isEqualTo(paymentMethodMetadata)
        } else {
            primaryButtonExperiment.getIconCalls.expectNoEvents()
        }
        screenFactory = SavedPaymentMethodConfirmScreenFactory(
            interactorFactory = savedPaymentMethodConfirmInteractorFactory,
            sheetActivityStateHolder = stateHolder,
            sheetSubmitter = FakeSheetSubmitter(),
            embeddedSelectionHolder = selectionHolder,
            customerStateHolder = customerStateHolder,
            linkAccountHolder = LinkAccountHolder(SavedStateHandle()),
            launchMode = launchMode,
        )

        Scenario(
            eventReporter = eventReporter,
            selectionHolder = selectionHolder,
            stateHolder = stateHolder,
            confirmationHandler = confirmationHandler,
            onClickOverrideDelegate = onClickOverrideDelegate,
            navigator = navigator,
            primaryButtonExperiment = primaryButtonExperiment,
            linkCoordinator = linkCoordinator,
            viewModelScope = viewModelScope,
        ).block()
        linkCoordinator.logOutCalls.ensureAllEventsConsumed()
        primaryButtonExperiment.validate()
        eventReporter.experimentExposureCalls.ensureAllEventsConsumed()
    }

    private class RecordingSavedPaymentMethodConfirmInteractorFactory(
        private val interactor: SavedPaymentMethodConfirmInteractor = FakeSavedPaymentMethodConfirmInteractor(),
    ) : SavedPaymentMethodConfirmInteractor.Factory {
        val createCalls = Turbine<PaymentSelection.Saved>()

        override fun create(
            initialSelection: PaymentSelection.Saved,
            updateSelection: (PaymentSelection.Saved) -> Unit,
        ): SavedPaymentMethodConfirmInteractor {
            createCalls.add(initialSelection)
            return interactor
        }

        fun validate() {
            createCalls.ensureAllEventsConsumed()
        }
    }

    private class RecordingVerticalModeFormInteractor : VerticalModeFormInteractor {
        override val state: StateFlow<VerticalModeFormInteractor.State>
            get() = error("Not expected")

        val handleViewActionCalls = Turbine<VerticalModeFormInteractor.ViewAction>()
        val closeCalls = Turbine<Unit>()

        override fun handleViewAction(viewAction: VerticalModeFormInteractor.ViewAction) {
            handleViewActionCalls.add(viewAction)
        }

        override fun close() {
            closeCalls.add(Unit)
        }

        fun validate() {
            handleViewActionCalls.ensureAllEventsConsumed()
            closeCalls.ensureAllEventsConsumed()
        }
    }

    private fun createFormScreen(
        interactor: VerticalModeFormInteractor,
    ): EmbeddedNavigator.Screen.Form {
        return EmbeddedNavigator.Screen.Form(
            formInteractor = interactor,
            sheetActivityStateHolder = FakeSheetActivityStateHolder(),
            sheetSubmitter = FakeSheetSubmitter(),
            embeddedSelectionHolder = DefaultEmbeddedSelectionHolder(SavedStateHandle()),
            customerStateHolder = FakeCustomerStateHolder(),
            linkAccountHolder = LinkAccountHolder(SavedStateHandle()),
            launchMode = EmbeddedLaunchMode.Form(selectedPaymentMethodCode = "card"),
        )
    }

    private fun createVerticalPaymentOptionsScreen(
        interactor: FakePaymentMethodVerticalLayoutInteractor,
    ): EmbeddedNavigator.Screen.VerticalPaymentOptions {
        return EmbeddedNavigator.Screen.VerticalPaymentOptions(
            interactor = interactor,
            sheetActivityState = stateFlowOf(
                SheetActivityStateHolder.State(
                    primaryButtonLabel = "Continue".resolvableString,
                    isEnabled = true,
                    processingState = PrimaryButtonProcessingState.Idle(null),
                    isProcessing = false,
                    primaryButtonIcon = PrimaryButtonIcon.None,
                )
            ),
            onContinueClick = {},
            onPrimaryButtonDisabledClick = {},
            onProcessingCompleted = {},
        )
    }

    private fun createHorizontalPaymentOptionsScreen(): EmbeddedNavigator.Screen.HorizontalPaymentOptions {
        return EmbeddedNavigator.Screen.HorizontalPaymentOptions(
            interactor = FakeAddPaymentMethodInteractor(
                FakeAddPaymentMethodInteractor.createState(
                    coroutineScope = coroutineScopeCleanupRule.track(CoroutineScope(Dispatchers.Unconfined)),
                )
            ),
            sheetActivityState = stateFlowOf(
                SheetActivityStateHolder.State(
                    primaryButtonLabel = "Continue".resolvableString,
                    isEnabled = true,
                    processingState = PrimaryButtonProcessingState.Idle(null),
                    isProcessing = false,
                    primaryButtonIcon = PrimaryButtonIcon.None,
                )
            ),
            onContinueClick = {},
            onPrimaryButtonDisabledClick = {},
            onProcessingCompleted = {},
        )
    }

    private suspend fun TurbineTestContext<SheetActivityStateHolder.State>.awaitAndVerifyInitialState() {
        val initialState = awaitItem()
        assertThat(initialState.processingState).isEqualTo(PrimaryButtonProcessingState.Idle(null))
        assertThat(initialState.isEnabled).isFalse()
        assertThat(initialState.isProcessing).isFalse()
    }
}
