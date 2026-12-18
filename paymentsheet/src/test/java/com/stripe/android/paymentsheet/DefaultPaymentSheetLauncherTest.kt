package com.stripe.android.paymentsheet

import android.os.Bundle
import androidx.activity.result.ActivityResultRegistry
import androidx.activity.result.contract.ActivityResultContract
import androidx.core.app.ActivityOptionsCompat
import androidx.fragment.app.Fragment
import androidx.fragment.app.testing.launchFragmentInContainer
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.testing.TestLifecycleOwner
import androidx.test.core.app.ApplicationProvider
import app.cash.turbine.Turbine
import com.google.common.truth.Truth.assertThat
import com.stripe.android.ApiKeyFixtures
import com.stripe.android.PaymentConfiguration
import com.stripe.android.core.reactnative.ReactNativeSdkInternal
import com.stripe.android.core.reactnative.UnregisterSignal
import com.stripe.android.core.utils.FeatureFlags
import com.stripe.android.link.LinkAccountUpdate
import com.stripe.android.paymentelement.callbacks.PaymentElementCallbackReferences
import com.stripe.android.paymentelement.callbacks.PaymentElementCallbacks
import com.stripe.android.paymentelement.embedded.EmbeddedActivityArgs
import com.stripe.android.paymentelement.embedded.EmbeddedActivityResult
import com.stripe.android.paymentelement.embedded.EmbeddedLaunchMode
import com.stripe.android.paymentelement.embedded.SheetAction
import com.stripe.android.paymentelement.embedded.SheetAnalyticsSession
import com.stripe.android.paymentelement.embedded.SheetSource
import com.stripe.android.paymentelement.embedded.SheetSyncedState
import com.stripe.android.payments.core.analytics.ErrorReporter
import com.stripe.android.paymentsheet.state.PaymentElementLoader
import com.stripe.android.testing.FakeErrorReporter
import com.stripe.android.testing.FeatureFlagTestRule
import com.stripe.android.utils.PaymentElementCallbackTestRule
import kotlinx.coroutines.test.runTest
import org.junit.Rule
import org.junit.runner.RunWith
import org.mockito.kotlin.mock
import org.robolectric.RobolectricTestRunner
import kotlin.test.BeforeTest
import kotlin.test.Test

@RunWith(RobolectricTestRunner::class)
class DefaultPaymentSheetLauncherTest {
    @get:Rule
    val callbackRule = PaymentElementCallbackTestRule()

    @get:Rule
    val flagRule = FeatureFlagTestRule(FeatureFlags.paymentSheetUsesSheetActivity, false)

    @BeforeTest
    fun setup() {
        PaymentConfiguration.init(
            ApplicationProvider.getApplicationContext(),
            ApiKeyFixtures.FAKE_PUBLISHABLE_KEY
        )
    }

    @Test
    fun `init and present should return expected PaymentResult`() {
        val testRegistry = FakeActivityResultRegistry(PaymentSheetResult.Completed())

        with(
            launchFragmentInContainer(initialState = Lifecycle.State.CREATED) {
                TestFragment()
            }
        ) {
            onFragment { fragment ->
                val results = mutableListOf<PaymentSheetResult>()
                val launcher = DefaultPaymentSheetLauncher(
                    fragment = fragment,
                    registry = testRegistry,
                    callback = { results.add(it) },
                    paymentElementCallbackIdentifier = CALLBACK_IDENTIFIER,
                )

                moveToState(Lifecycle.State.RESUMED)
                launcher.present(mode = PaymentElementLoader.InitializationMode.PaymentIntent("pi_fake"))
                assertThat(results).containsExactly(PaymentSheetResult.Completed())
            }
        }
    }

    @Test
    fun `init and present should fail when activity is not resumed`() {
        val testRegistry = FakeActivityResultRegistry(error = IllegalStateException("Invalid Activity State"))

        with(
            launchFragmentInContainer(initialState = Lifecycle.State.CREATED) {
                TestFragment()
            }
        ) {
            onFragment { fragment ->
                val results = mutableListOf<PaymentSheetResult>()
                val launcher = DefaultPaymentSheetLauncher(
                    fragment = fragment,
                    registry = testRegistry,
                    callback = { results.add(it) },
                    paymentElementCallbackIdentifier = CALLBACK_IDENTIFIER,
                )

                moveToState(Lifecycle.State.DESTROYED)
                launcher.present(mode = PaymentElementLoader.InitializationMode.PaymentIntent("pi_fake"))
                assertThat(results).hasSize(1)
                assertThat((results.first() as PaymentSheetResult.Failed).error).hasMessageThat().isEqualTo(
                    "The host activity is not in a valid state (INITIALIZED)."
                )
            }
        }
    }

    @Test
    @OptIn(ReactNativeSdkInternal::class)
    fun `unregister signal unregisters both React Native launchers`() {
        val signal = UnregisterSignal()
        val results = Turbine<PaymentSheetResult>()

        launchFragmentInContainer(initialState = Lifecycle.State.CREATED) {
            TestFragment()
        }.use { fragmentScenario ->
            fragmentScenario.onFragment { fragment ->
                val launcher = DefaultPaymentSheetLauncher(
                    activity = fragment.requireActivity(),
                    signal = signal,
                    callback = { results.add(it) },
                    paymentElementCallbackIdentifier = CALLBACK_IDENTIFIER,
                )

                signal.unregister()

                listOf(false, true).forEach { isSheetActivityEnabled ->
                    flagRule.setEnabled(isSheetActivityEnabled)
                    launcher.present(mode = PaymentElementLoader.InitializationMode.PaymentIntent("pi_fake"))

                    val result = results.takeItem()
                    assertThat(result).isInstanceOf(PaymentSheetResult.Failed::class.java)
                    val error = (result as PaymentSheetResult.Failed).error
                    assertThat(error).isInstanceOf(IllegalStateException::class.java)
                    assertThat(error.cause).isInstanceOf(IllegalStateException::class.java)
                    assertThat(error.cause).hasMessageThat().contains("Attempting to launch an unregistered")
                }
            }
        }

        results.ensureAllEventsConsumed()
    }

    @Test
    fun `present launches PaymentSheetContract when sheet activity flag is disabled`() = runRecordingScenario(
        result = PaymentSheetResult.Completed(),
    ) {
        launcher.present(
            mode = PaymentElementLoader.InitializationMode.PaymentIntent("pi_fake"),
            configuration = CONFIGURATION,
        )

        val input = registry.launchCalls.awaitItem() as PaymentSheetContract.Args
        assertThat(input.initializationMode).isEqualTo(PaymentElementLoader.InitializationMode.PaymentIntent("pi_fake"))
        assertThat(input.config).isEqualTo(CONFIGURATION)
        assertThat(results.awaitItem()).isEqualTo(PaymentSheetResult.Completed())
    }

    @Test
    fun `present launches self-loading sheet activity when flag is enabled`() = runRecordingScenario(
        isSheetActivityEnabled = true,
        result = EmbeddedActivityResult.Confirmed(
            synced = SYNCED_STATE,
            launchMode = EmbeddedLaunchMode.PaymentOptions,
        ),
    ) {
        launcher.present(
            mode = PaymentElementLoader.InitializationMode.PaymentIntent("pi_fake"),
            configuration = CONFIGURATION,
        )

        val input = registry.launchCalls.awaitItem() as EmbeddedActivityArgs
        assertThat(input.productUsage).containsExactly("PaymentSheet")
        assertThat(input.paymentElementCallbackIdentifier).isEqualTo(CALLBACK_IDENTIFIER)
        assertThat(input.sheetAction).isEqualTo(SheetAction.Confirm)
        assertThat(input.sheetBehavior.analytics.session).isEqualTo(SheetAnalyticsSession.SessionOwned)
        assertThat(input.sheetBehavior.confirmation.allowsManualConfirmation).isFalse()
        assertThat(input.launchMode).isEqualTo(EmbeddedLaunchMode.PaymentOptions)
        assertThat(input.source).isEqualTo(
            SheetSource.SelfLoading(
                initializationMode = PaymentElementLoader.InitializationMode.PaymentIntent("pi_fake"),
                configuration = CONFIGURATION,
                initializedViaCompose = false,
            )
        )
        assertThat(results.awaitItem()).isEqualTo(PaymentSheetResult.Completed())
    }

    @Test
    fun `present maps cancelled sheet activity result when flag is enabled`() = runRecordingScenario(
        isSheetActivityEnabled = true,
        result = EmbeddedActivityResult.Cancelled(
            synced = SYNCED_STATE,
            launchMode = EmbeddedLaunchMode.PaymentOptions,
        ),
    ) {
        launcher.present(mode = PaymentElementLoader.InitializationMode.PaymentIntent("pi_fake"))

        assertThat(registry.launchCalls.awaitItem()).isInstanceOf(EmbeddedActivityArgs::class.java)
        assertThat(results.awaitItem()).isEqualTo(PaymentSheetResult.Canceled())
    }

    @Test
    fun `present reports unexpected manage closed sheet result when flag is enabled`() = runRecordingScenario(
        isSheetActivityEnabled = true,
        result = EmbeddedActivityResult.ManageClosed(
            selection = null,
            synced = SYNCED_STATE,
            checkoutSessionResponse = null,
            shouldInvokeSelectionCallback = false,
            launchMode = EmbeddedLaunchMode.Manage,
        ),
    ) {
        launcher.present(mode = PaymentElementLoader.InitializationMode.PaymentIntent("pi_fake"))

        assertThat(registry.launchCalls.awaitItem()).isInstanceOf(EmbeddedActivityArgs::class.java)
        val result = results.awaitItem() as PaymentSheetResult.Failed
        assertThat(result.error).isInstanceOf(IllegalStateException::class.java)
        assertThat(result.error).hasMessageThat()
            .isEqualTo("Unexpected PaymentSheet sheet activity result: ManageClosed.")
        val call = errorReporter.awaitCall()
        assertThat(call.errorEvent)
            .isEqualTo(ErrorReporter.UnexpectedErrorEvent.PAYMENT_SHEET_UNEXPECTED_SHEET_ACTIVITY_RESULT)
        assertThat(call.stripeException?.cause).isSameInstanceAs(result.error)
    }

    @Test
    fun `Clears out CreateIntentCallback when lifecycle owner is destroyed`() {
        PaymentElementCallbackReferences[CALLBACK_IDENTIFIER] = PaymentElementCallbacks.Builder()
            .createIntentCallback { _, _ ->
                error("I’m alive")
            }
            .build()

        val lifecycleOwner = TestLifecycleOwner()

        DefaultPaymentSheetLauncher(
            activityResultLauncher = mock(),
            sheetActivityResultLauncher = mock(),
            activity = mock(),
            lifecycleOwner = lifecycleOwner,
            application = ApplicationProvider.getApplicationContext(),
            callback = mock(),
            paymentElementCallbackIdentifier = CALLBACK_IDENTIFIER,
        )

        lifecycleOwner.handleLifecycleEvent(Lifecycle.Event.ON_PAUSE)
        assertThat(PaymentElementCallbackReferences[CALLBACK_IDENTIFIER]).isNotNull()

        lifecycleOwner.handleLifecycleEvent(Lifecycle.Event.ON_STOP)
        assertThat(PaymentElementCallbackReferences[CALLBACK_IDENTIFIER]).isNotNull()

        lifecycleOwner.handleLifecycleEvent(Lifecycle.Event.ON_DESTROY)
        assertThat(PaymentElementCallbackReferences[CALLBACK_IDENTIFIER]).isNull()
    }

    @Test
    fun `Clears out externalPaymentMethodConfirmHandler when lifecycle owner is destroyed`() {
        PaymentElementCallbackReferences[CALLBACK_IDENTIFIER] = PaymentElementCallbacks.Builder()
            .externalPaymentMethodConfirmHandler { _, _ ->
                error("I’m alive")
            }
            .build()

        val lifecycleOwner = TestLifecycleOwner()

        DefaultPaymentSheetLauncher(
            activityResultLauncher = mock(),
            sheetActivityResultLauncher = mock(),
            activity = mock(),
            lifecycleOwner = lifecycleOwner,
            application = ApplicationProvider.getApplicationContext(),
            callback = mock(),
            paymentElementCallbackIdentifier = CALLBACK_IDENTIFIER,
        )

        lifecycleOwner.handleLifecycleEvent(Lifecycle.Event.ON_PAUSE)
        assertThat(
            PaymentElementCallbackReferences[CALLBACK_IDENTIFIER]
                ?.externalPaymentMethodConfirmHandler
        ).isNotNull()

        lifecycleOwner.handleLifecycleEvent(Lifecycle.Event.ON_STOP)
        assertThat(
            PaymentElementCallbackReferences[CALLBACK_IDENTIFIER]
                ?.externalPaymentMethodConfirmHandler
        ).isNotNull()

        lifecycleOwner.handleLifecycleEvent(Lifecycle.Event.ON_DESTROY)
        assertThat(
            PaymentElementCallbackReferences[CALLBACK_IDENTIFIER]
                ?.externalPaymentMethodConfirmHandler
        ).isNull()
    }

    @Test
    fun `Clears out confirmCustomPaymentMethodCallback when lifecycle owner is destroyed`() {
        PaymentElementCallbackReferences[CALLBACK_IDENTIFIER] = PaymentElementCallbacks.Builder()
            .confirmCustomPaymentMethodCallback { _, _ ->
                error("I’m alive")
            }
            .build()

        val lifecycleOwner = TestLifecycleOwner()

        DefaultPaymentSheetLauncher(
            activityResultLauncher = mock(),
            sheetActivityResultLauncher = mock(),
            activity = mock(),
            lifecycleOwner = lifecycleOwner,
            application = ApplicationProvider.getApplicationContext(),
            callback = mock(),
            paymentElementCallbackIdentifier = CALLBACK_IDENTIFIER,
        )

        lifecycleOwner.handleLifecycleEvent(Lifecycle.Event.ON_PAUSE)
        assertThat(
            PaymentElementCallbackReferences[CALLBACK_IDENTIFIER]
                ?.confirmCustomPaymentMethodCallback
        ).isNotNull()

        lifecycleOwner.handleLifecycleEvent(Lifecycle.Event.ON_STOP)
        assertThat(
            PaymentElementCallbackReferences[CALLBACK_IDENTIFIER]
                ?.confirmCustomPaymentMethodCallback
        ).isNotNull()

        lifecycleOwner.handleLifecycleEvent(Lifecycle.Event.ON_DESTROY)
        assertThat(
            PaymentElementCallbackReferences[CALLBACK_IDENTIFIER]
                ?.confirmCustomPaymentMethodCallback
        ).isNull()
    }

    private class FakeActivityResultRegistry(
        private val result: PaymentSheetResult? = null,
        private val error: Throwable? = null
    ) : ActivityResultRegistry() {
        override fun <I, O> onLaunch(
            requestCode: Int,
            contract: ActivityResultContract<I, O>,
            input: I,
            options: ActivityOptionsCompat?
        ) {
            if (error != null) {
                throw error
            }
            dispatchResult(
                requestCode,
                result
            )
        }
    }

    private class RecordingActivityResultRegistry(
        private val result: Any?,
    ) : ActivityResultRegistry() {
        val launchCalls = Turbine<Any?>()

        override fun <I, O> onLaunch(
            requestCode: Int,
            contract: ActivityResultContract<I, O>,
            input: I,
            options: ActivityOptionsCompat?
        ) {
            launchCalls.add(input)
            dispatchResult(requestCode, result)
        }
    }

    private fun runRecordingScenario(
        isSheetActivityEnabled: Boolean = false,
        result: Any?,
        block: suspend RecordingScenario.() -> Unit,
    ) = runTest {
        flagRule.setEnabled(isSheetActivityEnabled)
        val registry = RecordingActivityResultRegistry(result)
        val results = Turbine<PaymentSheetResult>()
        val errorReporter = FakeErrorReporter()

        launchFragmentInContainer(initialState = Lifecycle.State.CREATED) {
            TestFragment()
        }.use { fragmentScenario ->
            lateinit var launcher: DefaultPaymentSheetLauncher
            fragmentScenario.onFragment { fragment ->
                launcher = DefaultPaymentSheetLauncher(
                    fragment = fragment,
                    registry = registry,
                    callback = { results.add(it) },
                    paymentElementCallbackIdentifier = CALLBACK_IDENTIFIER,
                    errorReporterProvider = { errorReporter },
                )
            }
            fragmentScenario.moveToState(Lifecycle.State.RESUMED)

            RecordingScenario(
                launcher = launcher,
                registry = registry,
                results = results,
                errorReporter = errorReporter,
            ).block()
        }

        registry.launchCalls.ensureAllEventsConsumed()
        results.ensureAllEventsConsumed()
        errorReporter.ensureAllEventsConsumed()
    }

    private class RecordingScenario(
        val launcher: DefaultPaymentSheetLauncher,
        val registry: RecordingActivityResultRegistry,
        val results: Turbine<PaymentSheetResult>,
        val errorReporter: FakeErrorReporter,
    )

    internal class TestFragment : Fragment()

    private companion object {
        const val CALLBACK_IDENTIFIER = "launcher-callback-id"

        val CONFIGURATION = PaymentSheet.Configuration("Merchant, Inc.")

        val SYNCED_STATE = SheetSyncedState(
            customerState = null,
            linkAccountInfo = LinkAccountUpdate.Value(account = null),
            previousNewSelections = Bundle(),
        )
    }
}
