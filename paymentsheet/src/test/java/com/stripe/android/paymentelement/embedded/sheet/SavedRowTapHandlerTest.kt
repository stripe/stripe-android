package com.stripe.android.paymentelement.embedded.sheet

import androidx.lifecycle.SavedStateHandle
import app.cash.turbine.Turbine
import com.google.common.truth.Truth.assertThat
import com.stripe.android.model.PaymentMethodFixtures
import com.stripe.android.paymentelement.embedded.DefaultEmbeddedSelectionHolder
import com.stripe.android.paymentelement.embedded.SheetAction
import com.stripe.android.paymentelement.embedded.form.OnClickDelegateOverrideImpl
import com.stripe.android.paymentsheet.model.PaymentSelection
import kotlinx.coroutines.test.runTest
import org.junit.Test

internal class SavedRowTapHandlerTest {
    @Test
    fun `Confirm row tap only selects`() = runScenario(SheetAction.Confirm) {
        val card = PaymentSelection.Saved(PaymentMethodFixtures.CARD_PAYMENT_METHOD)
        handler.select(card, isUserInput = true)

        assertThat(selectionHolder.selection.value).isEqualTo(card)
        continueCoordinator.onContinueCalls.expectNoEvents()
    }

    @Test
    fun `Continue row tap returns the selected card`() = runScenario(SheetAction.Continue) {
        val card = PaymentSelection.Saved(PaymentMethodFixtures.CARD_PAYMENT_METHOD)
        handler.select(card, isUserInput = true)

        assertThat(selectionHolder.selection.value).isEqualTo(card)
        assertThat(continueCoordinator.onContinueCalls.awaitItem()).isEqualTo(Unit)
    }

    @Test
    fun `Continue row requiring confirmation stays selected without returning`() = runScenario(SheetAction.Continue) {
        val bankAccount = PaymentSelection.Saved(PaymentMethodFixtures.US_BANK_ACCOUNT)
        assertThat(bankAccount.requiresConfirmation).isTrue()

        handler.select(bankAccount, isUserInput = true)

        assertThat(selectionHolder.selection.value).isEqualTo(bankAccount)
        continueCoordinator.onContinueCalls.expectNoEvents()
    }

    @Test
    fun `restoring a Continue selection does not return it`() = runScenario(SheetAction.Continue) {
        val card = PaymentSelection.Saved(PaymentMethodFixtures.CARD_PAYMENT_METHOD)
        handler.select(card, isUserInput = false)

        assertThat(selectionHolder.selection.value).isEqualTo(card)
        continueCoordinator.onContinueCalls.expectNoEvents()
    }

    @Test
    fun `Continue row tap selects and respects the existing override`() = runScenario(SheetAction.Continue) {
        val card = PaymentSelection.Saved(PaymentMethodFixtures.CARD_PAYMENT_METHOD)
        val overrideCalls = Turbine<Unit>()
        onClickOverrideDelegate.set { overrideCalls.add(Unit) }

        handler.select(card, isUserInput = true)

        assertThat(selectionHolder.selection.value).isEqualTo(card)
        assertThat(overrideCalls.awaitItem()).isEqualTo(Unit)
        overrideCalls.ensureAllEventsConsumed()
        continueCoordinator.onContinueCalls.expectNoEvents()
    }

    private fun runScenario(action: SheetAction, block: suspend Scenario.() -> Unit) = runTest {
        val selectionHolder = DefaultEmbeddedSelectionHolder(SavedStateHandle())
        val continueCoordinator = FakeSheetActivityContinueCoordinator()
        val onClickOverrideDelegate = OnClickDelegateOverrideImpl()
        Scenario(
            handler = SavedRowTapHandler(action, selectionHolder, continueCoordinator, onClickOverrideDelegate),
            selectionHolder = selectionHolder,
            continueCoordinator = continueCoordinator,
            onClickOverrideDelegate = onClickOverrideDelegate,
        ).block()
        continueCoordinator.validate()
    }

    private data class Scenario(
        val handler: SavedRowTapHandler,
        val selectionHolder: DefaultEmbeddedSelectionHolder,
        val continueCoordinator: FakeSheetActivityContinueCoordinator,
        val onClickOverrideDelegate: OnClickDelegateOverrideImpl,
    )
}
