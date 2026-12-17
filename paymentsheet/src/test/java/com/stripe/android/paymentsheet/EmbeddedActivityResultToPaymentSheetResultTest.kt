package com.stripe.android.paymentsheet

import android.os.Bundle
import com.google.common.truth.Truth.assertThat
import com.stripe.android.link.LinkAccountUpdate
import com.stripe.android.paymentelement.embedded.EmbeddedActivityResult
import com.stripe.android.paymentelement.embedded.EmbeddedLaunchMode
import com.stripe.android.paymentelement.embedded.SheetSyncedState
import com.stripe.android.payments.core.analytics.ErrorReporter
import com.stripe.android.testing.FakeErrorReporter
import kotlinx.coroutines.test.runTest
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
internal class EmbeddedActivityResultToPaymentSheetResultTest {
    @Test
    fun `confirmed maps to completed`() = runScenario {
        val result = EmbeddedActivityResult.Confirmed(
            synced = SYNCED_STATE,
            launchMode = EmbeddedLaunchMode.PaymentOptions,
        ).toPaymentSheetResult { errorReporter }

        assertThat(result).isEqualTo(PaymentSheetResult.Completed())
    }

    @Test
    fun `cancelled maps to canceled`() = runScenario {
        val result = EmbeddedActivityResult.Cancelled(
            synced = SYNCED_STATE,
            launchMode = EmbeddedLaunchMode.PaymentOptions,
        ).toPaymentSheetResult { errorReporter }

        assertThat(result).isEqualTo(PaymentSheetResult.Canceled())
    }

    @Test
    fun `error maps to failed with the same error`() = runScenario {
        val error = IllegalStateException("Load failed")

        val result = EmbeddedActivityResult.Error(
            error = error,
            launchMode = EmbeddedLaunchMode.PaymentOptions,
        ).toPaymentSheetResult { errorReporter }

        assertThat((result as PaymentSheetResult.Failed).error).isSameInstanceAs(error)
    }

    @Test
    fun `selection returned maps to failed`() = runScenario {
        val result = EmbeddedActivityResult.SelectionReturned(
            selection = null,
            synced = SYNCED_STATE,
            checkoutSessionResponse = null,
            launchMode = EmbeddedLaunchMode.PaymentOptions,
        ).toPaymentSheetResult { errorReporter }

        assertThat((result as PaymentSheetResult.Failed).error).hasMessageThat()
            .isEqualTo("Unexpected PaymentSheet sheet activity result: SelectionReturned.")
        assertThat(result.error).isInstanceOf(IllegalStateException::class.java)
        val call = errorReporter.awaitCall()
        assertThat(call.errorEvent)
            .isEqualTo(ErrorReporter.UnexpectedErrorEvent.PAYMENT_SHEET_UNEXPECTED_SHEET_ACTIVITY_RESULT)
        assertThat(call.stripeException?.cause).isSameInstanceAs(result.error)
    }

    @Test
    fun `manage closed maps to failed`() = runScenario {
        val result = EmbeddedActivityResult.ManageClosed(
            selection = null,
            synced = SYNCED_STATE,
            checkoutSessionResponse = null,
            shouldInvokeSelectionCallback = false,
            launchMode = EmbeddedLaunchMode.Manage,
        ).toPaymentSheetResult { errorReporter }

        assertThat((result as PaymentSheetResult.Failed).error).hasMessageThat()
            .isEqualTo("Unexpected PaymentSheet sheet activity result: ManageClosed.")
        assertThat(result.error).isInstanceOf(IllegalStateException::class.java)
        val call = errorReporter.awaitCall()
        assertThat(call.errorEvent)
            .isEqualTo(ErrorReporter.UnexpectedErrorEvent.PAYMENT_SHEET_UNEXPECTED_SHEET_ACTIVITY_RESULT)
        assertThat(call.stripeException?.cause).isSameInstanceAs(result.error)
    }

    private fun runScenario(block: suspend Scenario.() -> Unit) = runTest {
        val errorReporter = FakeErrorReporter()
        Scenario(errorReporter).block()
        errorReporter.ensureAllEventsConsumed()
    }

    private class Scenario(val errorReporter: FakeErrorReporter)

    private companion object {
        val SYNCED_STATE = SheetSyncedState(
            customerState = null,
            linkAccountInfo = LinkAccountUpdate.Value(account = null),
            previousNewSelections = Bundle(),
        )
    }
}
