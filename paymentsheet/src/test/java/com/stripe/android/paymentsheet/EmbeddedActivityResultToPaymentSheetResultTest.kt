package com.stripe.android.paymentsheet

import android.os.Bundle
import com.google.common.truth.Truth.assertThat
import com.stripe.android.link.LinkAccountUpdate
import com.stripe.android.paymentelement.embedded.EmbeddedActivityResult
import com.stripe.android.paymentelement.embedded.EmbeddedLaunchMode
import com.stripe.android.paymentelement.embedded.SheetSyncedState
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
internal class EmbeddedActivityResultToPaymentSheetResultTest {
    @Test
    fun `confirmed maps to completed`() {
        val result = EmbeddedActivityResult.Confirmed(
            synced = SYNCED_STATE,
            launchMode = EmbeddedLaunchMode.PaymentOptions,
        ).toPaymentSheetResult()

        assertThat(result).isEqualTo(PaymentSheetResult.Completed())
    }

    @Test
    fun `cancelled maps to canceled`() {
        val result = EmbeddedActivityResult.Cancelled(
            synced = SYNCED_STATE,
            launchMode = EmbeddedLaunchMode.PaymentOptions,
        ).toPaymentSheetResult()

        assertThat(result).isEqualTo(PaymentSheetResult.Canceled())
    }

    @Test
    fun `error maps to failed with the same error`() {
        val error = IllegalStateException("Load failed")

        val result = EmbeddedActivityResult.Error(
            error = error,
            launchMode = EmbeddedLaunchMode.PaymentOptions,
        ).toPaymentSheetResult()

        assertThat((result as PaymentSheetResult.Failed).error).isSameInstanceAs(error)
    }

    @Test
    fun `selection returned maps to failed`() {
        val result = EmbeddedActivityResult.SelectionReturned(
            selection = null,
            synced = SYNCED_STATE,
            checkoutSessionResponse = null,
            launchMode = EmbeddedLaunchMode.PaymentOptions,
        ).toPaymentSheetResult()

        assertThat((result as PaymentSheetResult.Failed).error).hasMessageThat()
            .isEqualTo("PaymentSheet received an unexpected sheet result: SelectionReturned")
    }

    @Test
    fun `manage closed maps to failed`() {
        val result = EmbeddedActivityResult.ManageClosed(
            selection = null,
            synced = SYNCED_STATE,
            checkoutSessionResponse = null,
            shouldInvokeSelectionCallback = false,
            launchMode = EmbeddedLaunchMode.Manage,
        ).toPaymentSheetResult()

        assertThat((result as PaymentSheetResult.Failed).error).hasMessageThat()
            .isEqualTo("PaymentSheet received an unexpected sheet result: ManageClosed")
    }

    private companion object {
        val SYNCED_STATE = SheetSyncedState(
            customerState = null,
            linkAccountInfo = LinkAccountUpdate.Value(account = null),
            previousNewSelections = Bundle(),
        )
    }
}
