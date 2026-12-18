package com.stripe.android.paymentelement.embedded.sheet

import androidx.lifecycle.SavedStateHandle
import app.cash.turbine.Turbine
import com.google.common.truth.Truth.assertThat
import com.stripe.android.model.PaymentMethodFixtures
import com.stripe.android.paymentelement.embedded.DefaultEmbeddedSelectionHolder
import com.stripe.android.paymentelement.embedded.EmbeddedSelectionHolder
import com.stripe.android.paymentelement.embedded.SheetAction
import com.stripe.android.paymentelement.embedded.SheetAttempt
import com.stripe.android.paymentelement.embedded.SheetAttemptHolder
import com.stripe.android.paymentelement.embedded.form.OnClickDelegateOverrideImpl
import com.stripe.android.paymentsheet.analytics.FakeEventReporter
import com.stripe.android.paymentsheet.model.PaymentSelection
import kotlinx.coroutines.test.runTest
import org.junit.Test

internal class SheetSubmitterTest {
    @Test
    fun `Confirm primary submit records and confirms its argument`() = runScenario(SheetAction.Confirm) {
        val selection = PaymentMethodFixtures.CARD_PAYMENT_SELECTION
        submitter.submit(selection, SheetAttempt.Origin.PrimaryButton)

        val expected = SheetAttempt(selection, SheetAttempt.Origin.PrimaryButton)
        assertThat(sheetAttemptHolder.attempt).isEqualTo(expected)
        assertThat(confirmationHelper.confirmCalls.awaitItem()).isEqualTo(expected)
        assertThat(selectionHolder.selection.value).isNull()
        selectionHolder.setSelectionCalls.expectNoEvents()
        continueCoordinator.onContinueCalls.expectNoEvents()
    }

    @Test
    fun `Confirm wallet submit preserves the previous selection`() = runScenario(
        SheetAction.Confirm,
        initialSelection = PaymentSelection.Saved(PaymentMethodFixtures.CARD_PAYMENT_METHOD),
    ) {
        val previous = PaymentSelection.Saved(PaymentMethodFixtures.CARD_PAYMENT_METHOD)

        submitter.submit(PaymentSelection.GooglePay, SheetAttempt.Origin.WalletButton)

        val expected = SheetAttempt(PaymentSelection.GooglePay, SheetAttempt.Origin.WalletButton)
        assertThat(sheetAttemptHolder.attempt).isEqualTo(expected)
        assertThat(confirmationHelper.confirmCalls.awaitItem()).isEqualTo(expected)
        assertThat(selectionHolder.selection.value).isEqualTo(previous)
        selectionHolder.setSelectionCalls.expectNoEvents()
        continueCoordinator.onContinueCalls.expectNoEvents()
    }

    @Test
    fun `Continue wallet submit selects the wallet before returning`() = runScenario(
        SheetAction.Continue,
        initialSelection = PaymentMethodFixtures.CARD_PAYMENT_SELECTION,
    ) {
        submitter.submit(PaymentSelection.GooglePay, SheetAttempt.Origin.WalletButton)

        assertThat(continueCoordinator.onContinueCalls.awaitItem()).isEqualTo(Unit)
        assertThat(selectionHolder.setSelectionCalls.awaitItem()).isEqualTo(PaymentSelection.GooglePay)
        assertThat(selectionHolder.selection.value).isEqualTo(PaymentSelection.GooglePay)
        assertThat(sheetAttemptHolder.attempt).isNull()
        confirmationHelper.confirmCalls.expectNoEvents()
    }

    @Test
    fun `Continue primary submit returns a selection requiring confirmation`() = runScenario(SheetAction.Continue) {
        val selection = PaymentSelection.Saved(PaymentMethodFixtures.US_BANK_ACCOUNT)
        assertThat(selection.requiresConfirmation).isTrue()

        submitter.submit(selection, SheetAttempt.Origin.PrimaryButton)

        assertThat(continueCoordinator.onContinueCalls.awaitItem()).isEqualTo(Unit)
        assertThat(selectionHolder.setSelectionCalls.awaitItem()).isEqualTo(selection)
        assertThat(selectionHolder.selection.value).isEqualTo(selection)
        assertThat(sheetAttemptHolder.attempt).isNull()
        confirmationHelper.confirmCalls.expectNoEvents()
    }

    @Test
    fun `form button override precedes Continue submit and reporting`() = runScenario(
        SheetAction.Continue,
        initialSelection = PaymentMethodFixtures.CARD_PAYMENT_SELECTION,
    ) {
        onClickDelegate.set { overrideCalls.add(Unit) }

        submitter.onPrimaryButtonClick()

        assertThat(overrideCalls.awaitItem()).isEqualTo(Unit)
        assertThat(sheetAttemptHolder.attempt).isNull()
        confirmationHelper.confirmCalls.expectNoEvents()
        continueCoordinator.onContinueCalls.expectNoEvents()
        eventReporter.pressConfirmButtonCalls.expectNoEvents()
    }

    @Test
    fun `form button override precedes Confirm submit and reporting`() = runScenario(
        SheetAction.Confirm,
        initialSelection = PaymentMethodFixtures.CARD_PAYMENT_SELECTION,
    ) {
        onClickDelegate.set { overrideCalls.add(Unit) }

        submitter.onPrimaryButtonClick()

        assertThat(overrideCalls.awaitItem()).isEqualTo(Unit)
        assertThat(sheetAttemptHolder.attempt).isNull()
        confirmationHelper.confirmCalls.expectNoEvents()
        continueCoordinator.onContinueCalls.expectNoEvents()
        eventReporter.pressConfirmButtonCalls.expectNoEvents()
    }

    @Test
    fun `clearing form button override permits Confirm submit and reporting`() = runScenario(
        SheetAction.Confirm,
        initialSelection = PaymentMethodFixtures.CARD_PAYMENT_SELECTION,
    ) {
        onClickDelegate.set { error("Override was cleared") }
        onClickDelegate.clear()

        submitter.onPrimaryButtonClick()

        assertThat(confirmationHelper.confirmCalls.awaitItem()).isEqualTo(
            SheetAttempt(PaymentMethodFixtures.CARD_PAYMENT_SELECTION, SheetAttempt.Origin.PrimaryButton)
        )
        assertThat(eventReporter.pressConfirmButtonCalls.awaitItem())
            .isEqualTo(PaymentMethodFixtures.CARD_PAYMENT_SELECTION)
    }

    @Test
    fun `form button without selection does not confirm or report event`() = runScenario(SheetAction.Confirm) {
        submitter.onPrimaryButtonClick()

        assertThat(sheetAttemptHolder.attempt).isNull()
        confirmationHelper.confirmCalls.expectNoEvents()
        eventReporter.pressConfirmButtonCalls.expectNoEvents()
    }

    @Test
    fun `Continue form button retains its press event`() = runScenario(
        SheetAction.Continue,
        initialSelection = PaymentMethodFixtures.CARD_PAYMENT_SELECTION,
    ) {
        submitter.onPrimaryButtonClick()

        assertThat(continueCoordinator.onContinueCalls.awaitItem()).isEqualTo(Unit)
        assertThat(eventReporter.pressConfirmButtonCalls.awaitItem())
            .isEqualTo(PaymentMethodFixtures.CARD_PAYMENT_SELECTION)
        assertThat(selectionHolder.setSelectionCalls.awaitItem())
            .isEqualTo(PaymentMethodFixtures.CARD_PAYMENT_SELECTION)
        confirmationHelper.confirmCalls.expectNoEvents()
    }

    private fun runScenario(
        action: SheetAction,
        initialSelection: PaymentSelection? = null,
        block: suspend Scenario.() -> Unit,
    ) = runTest {
        val savedStateHandle = SavedStateHandle()
        val initialHolder = DefaultEmbeddedSelectionHolder(savedStateHandle)
        initialHolder.setSelection(initialSelection)
        val selectionHolder = FakeSelectionHolder(initialHolder)
        val continueCoordinator = FakeSheetActivityContinueCoordinator()
        val confirmationHelper = FakeSheetActivityConfirmationHelper()
        val onClickDelegate = OnClickDelegateOverrideImpl()
        val overrideCalls = Turbine<Unit>()
        val eventReporter = FakeEventReporter()
        val sheetAttemptHolder = SheetAttemptHolder(savedStateHandle)
        val submitter = DefaultSheetSubmitter(
            sheetAttemptHolder = sheetAttemptHolder,
            sheetAction = action,
            selectionHolder = selectionHolder,
            continueCoordinator = continueCoordinator,
            confirmationHelper = confirmationHelper,
            onClickDelegate = onClickDelegate,
            eventReporter = eventReporter,
        )
        Scenario(
            submitter = submitter,
            sheetAttemptHolder = sheetAttemptHolder,
            selectionHolder = selectionHolder,
            continueCoordinator = continueCoordinator,
            confirmationHelper = confirmationHelper,
            onClickDelegate = onClickDelegate,
            overrideCalls = overrideCalls,
            eventReporter = eventReporter,
        ).block()
        continueCoordinator.validate()
        confirmationHelper.validate()
        eventReporter.validate()
        selectionHolder.setSelectionCalls.ensureAllEventsConsumed()
        overrideCalls.ensureAllEventsConsumed()
    }

    private class FakeSelectionHolder(
        private val delegate: EmbeddedSelectionHolder,
    ) : EmbeddedSelectionHolder by delegate {
        val setSelectionCalls = Turbine<PaymentSelection?>()

        override fun setSelection(updatedSelection: PaymentSelection?) {
            setSelectionCalls.add(updatedSelection)
            delegate.setSelection(updatedSelection)
        }
    }

    private data class Scenario(
        val submitter: DefaultSheetSubmitter,
        val sheetAttemptHolder: SheetAttemptHolder,
        val selectionHolder: FakeSelectionHolder,
        val continueCoordinator: FakeSheetActivityContinueCoordinator,
        val confirmationHelper: FakeSheetActivityConfirmationHelper,
        val onClickDelegate: OnClickDelegateOverrideImpl,
        val overrideCalls: Turbine<Unit>,
        val eventReporter: FakeEventReporter,
    )
}
