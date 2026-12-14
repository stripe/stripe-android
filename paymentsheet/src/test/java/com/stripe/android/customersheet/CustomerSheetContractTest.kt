package com.stripe.android.customersheet

import android.app.Activity
import android.content.Intent
import android.os.BadParcelableException
import android.os.Build
import android.os.Bundle
import android.os.Parcel
import android.os.Parcelable
import com.google.common.truth.Truth.assertThat
import com.stripe.android.paymentsheet.PaymentSheet
import com.stripe.android.paymentsheet.model.PaymentSelection
import com.stripe.android.view.ActivityStarter
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.kotlin.doThrow
import org.mockito.kotlin.mock
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [Build.VERSION_CODES.S, Build.VERSION_CODES.TIRAMISU])
class CustomerSheetContractTest {

    @Test
    fun `parseResult returns null when canceled without a result`() {
        val contract = CustomerSheetContract()

        val result = contract.parseResult(Activity.RESULT_CANCELED, null)

        assertThat(result).isNull()
    }

    @Test
    fun `parseResult returns null when the intent has no result extra`() {
        val contract = CustomerSheetContract()

        val result = contract.parseResult(Activity.RESULT_OK, Intent())

        assertThat(result).isNull()
    }

    @Test
    fun `parseResult parses a canceled result from the intent`() {
        val contract = CustomerSheetContract()
        val expected = InternalCustomerSheetResult.Canceled(
            paymentSelection = null,
            appearance = PaymentSheet.Appearance(),
        )
        val intent = parcelResult(expected)

        val result = contract.parseResult(Activity.RESULT_OK, intent)

        assertThat(result).isEqualTo(expected)
    }

    @Test
    fun `parseResult reads a selected result when the incoming loader cannot load SDK classes`() {
        val contract = CustomerSheetContract()
        val expected = InternalCustomerSheetResult.Selected(
            paymentSelection = PaymentSelection.GooglePay,
            appearance = PaymentSheet.Appearance(),
        )
        val intent = parcelResult(expected).apply {
            setExtrasClassLoader(object : ClassLoader(null) {})
        }

        val result = contract.parseResult(Activity.RESULT_OK, intent)

        assertThat(result).isEqualTo(expected)
    }

    @Test
    fun `parseResult preserves a parceled error`() {
        val error = IllegalArgumentException("customer selection", IllegalStateException("details"))
        val intent = parcelResult(InternalCustomerSheetResult.Error(error))

        val exception = parseError(intent)

        assertThat(exception).isInstanceOf(IllegalArgumentException::class.java)
        assertThat(exception).hasMessageThat().isEqualTo("customer selection")
        assertThat(exception.cause).isInstanceOf(IllegalStateException::class.java)
        assertThat(exception.cause).hasMessageThat().isEqualTo("details")
    }

    @Test
    fun `parseResult reports an unreadable parcelable as an error`() {
        assertReadFailure(BadParcelableException("unreadable result"))
    }

    @Test
    fun `parseResult returns null for a result of the wrong parcelable type`() {
        val intent = Intent().putExtra(ActivityStarter.Result.EXTRA, Bundle())

        assertThat(CustomerSheetContract().parseResult(Activity.RESULT_OK, intent)).isNull()
    }

    @Suppress("DEPRECATION")
    private fun assertReadFailure(cause: Exception) {
        val intent = mock<Intent> {
            on { getParcelableExtra<Parcelable>(ActivityStarter.Result.EXTRA) } doThrow cause
        }

        val exception = parseError(intent)

        assertThat(exception).isInstanceOf(IllegalStateException::class.java)
        assertThat(exception).hasMessageThat().isEqualTo("Failed to read CustomerSheet result from Intent")
        assertThat(exception.cause).isSameInstanceAs(cause)
    }

    private fun parseError(intent: Intent): Throwable {
        val result = CustomerSheetContract().parseResult(Activity.RESULT_OK, intent)
        return (result as InternalCustomerSheetResult.Error).exception
    }

    private fun parcelResult(result: InternalCustomerSheetResult): Intent {
        val parcel = Parcel.obtain()
        return try {
            Intent().putExtras(result.toBundle()).writeToParcel(parcel, 0)
            parcel.setDataPosition(0)
            Intent.CREATOR.createFromParcel(parcel)
        } finally {
            parcel.recycle()
        }
    }
}
