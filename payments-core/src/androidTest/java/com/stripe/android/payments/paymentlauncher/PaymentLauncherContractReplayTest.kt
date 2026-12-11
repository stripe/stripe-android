package com.stripe.android.payments.paymentlauncher

import android.app.Activity
import android.content.Intent
import android.os.Bundle
import android.os.Parcel
import androidx.activity.result.ActivityResult
import androidx.activity.result.ActivityResultRegistry
import androidx.activity.result.contract.ActivityResultContract
import androidx.core.app.ActivityOptionsCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.cash.turbine.Turbine
import com.google.common.truth.Truth.assertThat
import com.stripe.android.model.StripeIntent
import com.stripe.android.testing.PaymentIntentFactory
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Runs on a device because the crash depends on the device's class loaders: an [Intent] rebuilt
 * from saved state resolves its extras with the boot class loader, which can't see SDK classes.
 * Robolectric loads everything through one class loader and can't reproduce that.
 */
@RunWith(AndroidJUnit4::class)
internal class PaymentLauncherContractReplayTest {

    @Test
    fun pendingResultSavedAndRestoredThroughParcelIsDeliveredOnce() {
        val expected = InternalPaymentResult.Completed(
            PaymentIntentFactory.create(status = StripeIntent.Status.Succeeded)
        )
        val results = Turbine<InternalPaymentResult>()

        // The result arrives while no callback is active, so AndroidX keeps it as pending.
        val registry = FakeActivityResultRegistry()
        val owner = TestOwner()
        val launcher = registry.register(KEY, owner, PaymentLauncherContract(), results::add)
        launcher.launch(ARGS)
        val delivered = registry.dispatchResult(
            registry.requestCodes.takeItem(),
            Activity.RESULT_OK,
            Intent().putExtras(expected.toBundle()),
        )
        assertThat(delivered).isTrue()
        results.expectNoEvents()

        // Save the registry, push the state through a Parcel as process death would, and restore it.
        val restoredRegistry = FakeActivityResultRegistry()
        val parcel = Parcel.obtain()
        try {
            parcel.writeBundle(Bundle().also(registry::onSaveInstanceState))
            parcel.setDataPosition(0)
            // The framework gives the activity's saved state the app class loader. The result
            // Intent nested inside the pending ActivityResult still comes back without one.
            restoredRegistry.onRestoreInstanceState(parcel.readBundle(ActivityResult::class.java.classLoader))
        } finally {
            parcel.recycle()
        }

        val restoredOwner = TestOwner()
        restoredRegistry.register(KEY, restoredOwner, PaymentLauncherContract(), results::add)
        results.expectNoEvents()

        restoredOwner.moveTo(Lifecycle.State.STARTED)
        assertThat(results.takeItem()).isEqualTo(expected)

        restoredOwner.moveTo(Lifecycle.State.CREATED)
        restoredOwner.moveTo(Lifecycle.State.STARTED)
        results.ensureAllEventsConsumed()
        registry.requestCodes.ensureAllEventsConsumed()
        restoredRegistry.requestCodes.ensureAllEventsConsumed()
    }

    private class TestOwner : LifecycleOwner {
        private val registry = LifecycleRegistry.createUnsafe(this).apply {
            currentState = Lifecycle.State.CREATED
        }

        override val lifecycle: Lifecycle = registry

        fun moveTo(state: Lifecycle.State) {
            registry.currentState = state
        }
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
        const val KEY = "payment_launcher"

        val ARGS = PaymentLauncherContract.Args.HashedPaymentIntentNextActionArgs(
            stripeAccountId = null,
            enableLogging = false,
            productUsage = emptySet(),
            hashedValue = "",
            includePaymentSheetNextHandlers = false,
            betas = emptySet(),
            statusBarColor = null,
        )
    }
}
