package com.stripe.android.paymentelement.embedded.sheet

import androidx.lifecycle.SavedStateHandle
import com.google.common.truth.Truth.assertThat
import com.stripe.android.model.PaymentMethodFixtures
import com.stripe.android.paymentelement.embedded.DefaultEmbeddedSelectionHolder
import com.stripe.android.paymentelement.embedded.SheetAction
import com.stripe.android.paymentsheet.analytics.FakeEventReporter
import com.stripe.android.paymentsheet.model.PaymentSelection
import kotlinx.coroutines.test.runTest
import org.junit.Test

internal class SavedRowTapHandlerTest {
    @Test
    fun `Confirm row tap selects and reports without continuing`() = runScenario(SheetAction.Confirm) {
        val card = PaymentSelection.Saved(PaymentMethodFixtures.CARD_PAYMENT_METHOD)
        handler.select(card, isUserInput = true)

        assertThat(selectionHolder.selection.value).isEqualTo(card)
        continueCoordinator.onContinueCalls.expectNoEvents()
        assertThat(eventReporter.selectPaymentOptionCalls.awaitItem()).isEqualTo(card)
    }

    @Test
    fun `Confirm reports a changed inline wallet selection`() = runScenario(SheetAction.Confirm) {
        selectionHolder.setSelection(PaymentSelection.Saved(PaymentMethodFixtures.CARD_PAYMENT_METHOD))

        handler.select(PaymentSelection.GooglePay, isUserInput = true)

        assertThat(selectionHolder.selection.value).isEqualTo(PaymentSelection.GooglePay)
        assertThat(eventReporter.selectPaymentOptionCalls.awaitItem()).isEqualTo(PaymentSelection.GooglePay)
        continueCoordinator.onContinueCalls.expectNoEvents()
    }

    @Test
    fun `Confirm does not report programmatic selection changes`() = runScenario(SheetAction.Confirm) {
        selectionHolder.setSelection(PaymentSelection.Saved(PaymentMethodFixtures.US_BANK_ACCOUNT))
        val card = PaymentSelection.Saved(PaymentMethodFixtures.CARD_PAYMENT_METHOD)

        handler.select(card, isUserInput = false)

        assertThat(selectionHolder.selection.value).isEqualTo(card)
        eventReporter.selectPaymentOptionCalls.expectNoEvents()
        continueCoordinator.onContinueCalls.expectNoEvents()
    }

    @Test
    fun `Continue row tap returns the selected card`() = runScenario(SheetAction.Continue) {
        val card = PaymentSelection.Saved(PaymentMethodFixtures.CARD_PAYMENT_METHOD)
        handler.select(card, isUserInput = true)

        assertThat(selectionHolder.selection.value).isEqualTo(card)
        assertThat(continueCoordinator.onContinueCalls.awaitItem()).isEqualTo(Unit)
        eventReporter.selectPaymentOptionCalls.expectNoEvents()
    }

    @Test
    fun `Continue row requiring confirmation stays selected without returning`() = runScenario(SheetAction.Continue) {
        val bankAccount = PaymentSelection.Saved(PaymentMethodFixtures.US_BANK_ACCOUNT)
        assertThat(bankAccount.requiresConfirmation).isTrue()

        handler.select(bankAccount, isUserInput = true)

        eventReporter.selectPaymentOptionCalls.expectNoEvents()
        assertThat(selectionHolder.selection.value).isEqualTo(bankAccount)
        continueCoordinator.onContinueCalls.expectNoEvents()
    }

    @Test
    fun `restoring a Continue selection does not return it`() = runScenario(SheetAction.Continue) {
        val card = PaymentSelection.Saved(PaymentMethodFixtures.CARD_PAYMENT_METHOD)
        handler.select(card, isUserInput = false)
        eventReporter.selectPaymentOptionCalls.expectNoEvents()

        assertThat(selectionHolder.selection.value).isEqualTo(card)
        continueCoordinator.onContinueCalls.expectNoEvents()
    }

    @Test
    fun `selecting an equal saved payment method does not report again`() = runScenario(SheetAction.Confirm) {
        val card = PaymentSelection.Saved(PaymentMethodFixtures.CARD_PAYMENT_METHOD)
        selectionHolder.setSelection(card)

        handler.select(card.copy(), isUserInput = true)

        assertThat(selectionHolder.selection.value).isEqualTo(card)
        eventReporter.selectPaymentOptionCalls.expectNoEvents()
    }

    @Test
    fun `changing saved payment methods reports the new selection`() = runScenario(SheetAction.Confirm) {
        selectionHolder.setSelection(PaymentSelection.Saved(PaymentMethodFixtures.US_BANK_ACCOUNT))
        val card = PaymentSelection.Saved(PaymentMethodFixtures.CARD_PAYMENT_METHOD)

        handler.updateSelection(card, isUserInput = true)

        assertThat(selectionHolder.selection.value).isEqualTo(card)
        assertThat(eventReporter.selectPaymentOptionCalls.awaitItem()).isEqualTo(card)
        continueCoordinator.onContinueCalls.expectNoEvents()
    }

    @Test
    fun `clearing a selection does not report`() = runScenario(SheetAction.Confirm) {
        selectionHolder.setSelection(PaymentSelection.Saved(PaymentMethodFixtures.CARD_PAYMENT_METHOD))

        handler.updateSelection(null, isUserInput = true)

        assertThat(selectionHolder.selection.value).isNull()
        eventReporter.selectPaymentOptionCalls.expectNoEvents()
    }

    private fun runScenario(action: SheetAction, block: suspend Scenario.() -> Unit) = runTest {
        val selectionHolder = DefaultEmbeddedSelectionHolder(SavedStateHandle())
        val continueCoordinator = FakeSheetActivityContinueCoordinator()
        val eventReporter = FakeEventReporter()
        Scenario(
            handler = SavedRowTapHandler(
                sheetAction = action,
                selectionHolder = selectionHolder,
                continueCoordinator = continueCoordinator,
                eventReporter = eventReporter,
            ),
            selectionHolder = selectionHolder,
            continueCoordinator = continueCoordinator,
            eventReporter = eventReporter,
        ).block()
        continueCoordinator.validate()
        eventReporter.validate()
    }

    private data class Scenario(
        val handler: SavedRowTapHandler,
        val selectionHolder: DefaultEmbeddedSelectionHolder,
        val continueCoordinator: FakeSheetActivityContinueCoordinator,
        val eventReporter: FakeEventReporter,
    )
}
