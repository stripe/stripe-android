package com.stripe.android.paymentelement.embedded.sheet

import androidx.lifecycle.SavedStateHandle
import app.cash.turbine.Turbine
import com.google.common.truth.Truth.assertThat
import com.stripe.android.model.PaymentMethodFixtures
import com.stripe.android.paymentelement.embedded.DefaultEmbeddedSelectionHolder
import com.stripe.android.paymentelement.embedded.EmbeddedSelectionHolder
import com.stripe.android.paymentelement.embedded.SheetAction
import com.stripe.android.paymentelement.embedded.form.OnClickDelegateOverrideImpl
import com.stripe.android.paymentsheet.analytics.FakeEventReporter
import com.stripe.android.paymentsheet.model.PaymentSelection
import kotlinx.coroutines.test.runTest
import org.junit.Test

internal class SheetSubmitterTest {
    @Test
    fun `Confirm primary submit selects and confirms its argument`() = runScenario(SheetAction.Confirm) {
        val selection = PaymentMethodFixtures.CARD_PAYMENT_SELECTION
        submitter.submit(selection)

        assertThat(confirmationHelper.confirmCalls.awaitItem()).isEqualTo(selection)
        assertThat(selectionHolder.selection.value).isEqualTo(selection)
        assertThat(selectionHolder.setSelectionCalls.awaitItem()).isEqualTo(selection)
        continueCoordinator.onContinueCalls.expectNoEvents()
    }

    @Test
    fun `Confirm wallet submit selects the wallet before confirming`() = runScenario(
        SheetAction.Confirm,
        initialSelection = PaymentSelection.Saved(PaymentMethodFixtures.CARD_PAYMENT_METHOD),
    ) {
        submitter.submit(PaymentSelection.GooglePay)

        assertThat(confirmationHelper.confirmCalls.awaitItem()).isEqualTo(PaymentSelection.GooglePay)
        assertThat(selectionHolder.selection.value).isEqualTo(PaymentSelection.GooglePay)
        assertThat(selectionHolder.setSelectionCalls.awaitItem()).isEqualTo(PaymentSelection.GooglePay)
        continueCoordinator.onContinueCalls.expectNoEvents()
    }

    @Test
    fun `Continue wallet submit selects the wallet before returning`() = runScenario(
        SheetAction.Continue,
        initialSelection = PaymentMethodFixtures.CARD_PAYMENT_SELECTION,
    ) {
        submitter.submit(PaymentSelection.GooglePay)

        assertThat(continueCoordinator.onContinueCalls.awaitItem()).isEqualTo(Unit)
        assertThat(selectionHolder.setSelectionCalls.awaitItem()).isEqualTo(PaymentSelection.GooglePay)
        assertThat(selectionHolder.selection.value).isEqualTo(PaymentSelection.GooglePay)
        confirmationHelper.confirmCalls.expectNoEvents()
    }

    @Test
    fun `Continue primary submit returns a selection requiring confirmation`() = runScenario(SheetAction.Continue) {
        val selection = PaymentSelection.Saved(PaymentMethodFixtures.US_BANK_ACCOUNT)
        assertThat(selection.requiresConfirmation).isTrue()

        submitter.submit(selection)

        assertThat(continueCoordinator.onContinueCalls.awaitItem()).isEqualTo(Unit)
        assertThat(selectionHolder.setSelectionCalls.awaitItem()).isEqualTo(selection)
        assertThat(selectionHolder.selection.value).isEqualTo(selection)
        confirmationHelper.confirmCalls.expectNoEvents()
    }

    @Test
    fun `form button override precedes Continue submit`() = runScenario(SheetAction.Continue) {
        val calls = Turbine<Unit>()
        onClickDelegate.set { calls.add(Unit) }

        submitter.onPrimaryButtonClick()

        assertThat(calls.awaitItem()).isEqualTo(Unit)
        calls.ensureAllEventsConsumed()
        confirmationHelper.confirmCalls.expectNoEvents()
        continueCoordinator.onContinueCalls.expectNoEvents()
    }

    @Test
    fun `clearing form button override permits Confirm submit`() = runScenario(
        SheetAction.Confirm,
        initialSelection = PaymentMethodFixtures.CARD_PAYMENT_SELECTION,
    ) {
        onClickDelegate.set { error("Override was cleared") }
        onClickDelegate.clear()

        submitter.onPrimaryButtonClick()

        assertThat(confirmationHelper.confirmCalls.awaitItem()).isEqualTo(
            PaymentMethodFixtures.CARD_PAYMENT_SELECTION
        )
        assertThat(eventReporter.pressConfirmButtonCalls.awaitItem())
            .isEqualTo(PaymentMethodFixtures.CARD_PAYMENT_SELECTION)
        assertThat(selectionHolder.setSelectionCalls.awaitItem())
            .isEqualTo(PaymentMethodFixtures.CARD_PAYMENT_SELECTION)
    }

    @Test
    fun `form button without selection does not confirm or report event`() = runScenario(SheetAction.Confirm) {
        submitter.onPrimaryButtonClick()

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
        val initialHolder = DefaultEmbeddedSelectionHolder(SavedStateHandle())
        initialHolder.setSelection(initialSelection)
        val selectionHolder = FakeSelectionHolder(initialHolder)
        val continueCoordinator = FakeSheetActivityContinueCoordinator()
        val confirmationHelper = FakeSheetActivityConfirmationHelper()
        val onClickDelegate = OnClickDelegateOverrideImpl()
        val eventReporter = FakeEventReporter()
        val submitter = DefaultSheetSubmitter(
            sheetAction = action,
            selectionHolder = selectionHolder,
            continueCoordinator = continueCoordinator,
            confirmationHelper = confirmationHelper,
            onClickDelegate = onClickDelegate,
            eventReporter = eventReporter,
        )
        Scenario(
            submitter = submitter,
            selectionHolder = selectionHolder,
            continueCoordinator = continueCoordinator,
            confirmationHelper = confirmationHelper,
            onClickDelegate = onClickDelegate,
            eventReporter = eventReporter,
        ).block()
        continueCoordinator.validate()
        confirmationHelper.validate()
        eventReporter.validate()
        selectionHolder.setSelectionCalls.ensureAllEventsConsumed()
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
        val selectionHolder: FakeSelectionHolder,
        val continueCoordinator: FakeSheetActivityContinueCoordinator,
        val confirmationHelper: FakeSheetActivityConfirmationHelper,
        val onClickDelegate: OnClickDelegateOverrideImpl,
        val eventReporter: FakeEventReporter,
    )
}
