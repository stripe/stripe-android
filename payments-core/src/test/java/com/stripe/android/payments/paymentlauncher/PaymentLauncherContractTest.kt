package com.stripe.android.payments.paymentlauncher

import android.app.Activity
import android.content.Intent
import android.os.BadParcelableException
import android.os.Build
import android.os.Bundle
import android.os.Parcel
import android.os.Parcelable
import androidx.activity.result.ActivityResult
import androidx.activity.result.ActivityResultRegistry
import androidx.activity.result.contract.ActivityResultContract
import androidx.core.app.ActivityOptionsCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.testing.TestLifecycleOwner
import app.cash.turbine.Turbine
import com.google.common.truth.Truth.assertThat
import com.stripe.android.model.PaymentIntentFixtures
import com.stripe.android.model.SetupIntentFixtures
import com.stripe.android.utils.ParcelUtils
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.kotlin.doThrow
import org.mockito.kotlin.mock
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [Build.VERSION_CODES.S, Build.VERSION_CODES.TIRAMISU])
internal class PaymentLauncherContractTest {
    private val contract = PaymentLauncherContract()

    @Test
    fun `reads a parceled PaymentIntent when the incoming loader cannot load SDK classes`() {
        val expected = InternalPaymentResult.Completed(PaymentIntentFixtures.PI_SUCCEEDED)
        val intent = parcelResult(expected).apply {
            setExtrasClassLoader(object : ClassLoader(null) {})
        }

        assertThat(contract.parseResult(Activity.RESULT_OK, intent)).isEqualTo(expected)
    }

    @Test
    fun `reads a parceled SetupIntent`() {
        val expected = InternalPaymentResult.Completed(SetupIntentFixtures.SI_SUCCEEDED)

        assertThat(contract.parseResult(Activity.RESULT_OK, parcelResult(expected))).isEqualTo(expected)
    }

    @Test
    fun `reads a parceled canceled result`() {
        val result = contract.parseResult(Activity.RESULT_OK, parcelResult(InternalPaymentResult.Canceled))

        assertThat(result).isEqualTo(InternalPaymentResult.Canceled)
    }

    @Test
    fun `reads the original failure from a parceled failed result`() {
        val error = IllegalArgumentException("confirmation", IllegalStateException("details"))
        val intent = parcelResult(InternalPaymentResult.Failed(error))

        val failure = (contract.parseResult(Activity.RESULT_OK, intent) as InternalPaymentResult.Failed).throwable

        assertThat(failure).isInstanceOf(IllegalArgumentException::class.java)
        assertThat(failure).hasMessageThat().isEqualTo("confirmation")
        assertThat(failure.cause).isInstanceOf(IllegalStateException::class.java)
        assertThat(failure.cause).hasMessageThat().isEqualTo("details")
    }

    @Test
    fun `null intent returns the missing result failure`() {
        assertMissingResult(null)
    }

    @Test
    fun `missing extra returns the missing result failure`() {
        assertMissingResult(Intent())
    }

    @Test
    fun `bad parcelable returns a failure with the original cause`() {
        assertReadFailure(BadParcelableException("unreadable result"))
    }

    @Test
    fun `nested deserialization exception returns a failure with the original cause`() {
        assertReadFailure(IllegalArgumentException("invalid nested value"))
    }

    @Test
    fun `restored registry delivers a pending completed result once`() {
        val expected = InternalPaymentResult.Completed(PaymentIntentFixtures.PI_SUCCEEDED)

        assertThat(replayPendingResult(Intent().putExtras(expected.toBundle()))).isEqualTo(expected)
    }

    @Test
    fun `restored registry delivers the missing result failure once for a pending result of the wrong type`() {
        val result = replayPendingResult(Intent().putExtra(EXTRA, Bundle())) as InternalPaymentResult.Failed

        assertThat(result.throwable).isInstanceOf(IllegalStateException::class.java)
        assertThat(result.throwable).hasMessageThat().isEqualTo("Failed to get PaymentSheetResult from Intent")
        assertThat(result.throwable.cause).isNull()
    }

    private fun assertMissingResult(intent: Intent?) {
        val result = contract.parseResult(Activity.RESULT_CANCELED, intent) as InternalPaymentResult.Failed

        assertThat(result.throwable).isInstanceOf(IllegalStateException::class.java)
        assertThat(result.throwable).hasMessageThat().isEqualTo("Failed to get PaymentSheetResult from Intent")
        assertThat(result.throwable.cause).isNull()
    }

    @Suppress("DEPRECATION")
    private fun assertReadFailure(cause: Exception) {
        val intent = mock<Intent> {
            on { getParcelableExtra<Parcelable>(EXTRA) } doThrow cause
        }

        val result = contract.parseResult(Activity.RESULT_OK, intent) as InternalPaymentResult.Failed

        assertThat(result.throwable).isInstanceOf(IllegalStateException::class.java)
        assertThat(result.throwable).hasMessageThat().isEqualTo("Failed to read PaymentLauncher result from Intent")
        assertThat(result.throwable.cause).isSameInstanceAs(cause)
    }

    private fun parcelResult(result: InternalPaymentResult): Intent {
        return ParcelUtils.copy(Intent().putExtras(result.toBundle()), Intent.CREATOR)
    }

    private fun replayPendingResult(intent: Intent): InternalPaymentResult {
        val registry = FakeActivityResultRegistry()
        val owner = TestLifecycleOwner(Lifecycle.State.CREATED)
        val callbacks = Turbine<InternalPaymentResult>()
        val launcher = registry.register(KEY, owner, contract, callbacks::add)
        launcher.launch(mock())
        assertThat(registry.dispatchResult(registry.requestCodes.takeItem(), Activity.RESULT_OK, intent)).isTrue()
        callbacks.expectNoEvents()

        val restoredRegistry = FakeActivityResultRegistry()
        val parcel = Parcel.obtain()
        try {
            parcel.writeBundle(Bundle().also(registry::onSaveInstanceState))
            parcel.setDataPosition(0)
            // Resolve the AndroidX wrapper; leave its nested result Intent as restored.
            restoredRegistry.onRestoreInstanceState(parcel.readBundle(ActivityResult::class.java.classLoader))
        } finally {
            parcel.recycle()
        }

        val restoredOwner = TestLifecycleOwner(Lifecycle.State.CREATED)
        restoredRegistry.register(KEY, restoredOwner, PaymentLauncherContract(), callbacks::add)
        callbacks.expectNoEvents()
        restoredOwner.currentState = Lifecycle.State.STARTED
        val result = callbacks.takeItem()
        restoredOwner.currentState = Lifecycle.State.CREATED
        restoredOwner.currentState = Lifecycle.State.STARTED
        callbacks.ensureAllEventsConsumed()
        registry.requestCodes.ensureAllEventsConsumed()
        restoredRegistry.requestCodes.ensureAllEventsConsumed()
        return result
    }

    private class FakeActivityResultRegistry : ActivityResultRegistry() {
        val requestCodes = Turbine<Int>()

        override fun <I, O> onLaunch(
            requestCode: Int,
            contract: ActivityResultContract<I, O>,
            input: I,
            options: ActivityOptionsCompat?,
        ) {
            requestCodes.add(requestCode)
        }
    }

    private companion object {
        const val EXTRA = "extra_args"
        const val KEY = "payment_launcher"
    }
}
