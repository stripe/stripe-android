package com.stripe.android.paymentelement.embedded

import androidx.lifecycle.SavedStateHandle
import com.google.common.truth.Truth.assertThat
import com.stripe.android.paymentsheet.model.PaymentSelection
import org.junit.Test

internal class SheetAttemptHolderTest {
    @Test
    fun `attempt is shared by holders using the same saved state handle`() {
        val savedStateHandle = SavedStateHandle()
        val holder = SheetAttemptHolder(savedStateHandle)
        val attempt = SheetAttempt(PaymentSelection.GooglePay, SheetAttempt.Origin.WalletButton)

        holder.attempt = attempt

        assertThat(SheetAttemptHolder(savedStateHandle).attempt).isEqualTo(attempt)
    }
}
