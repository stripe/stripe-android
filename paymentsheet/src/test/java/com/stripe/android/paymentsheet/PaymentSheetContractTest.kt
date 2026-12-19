package com.stripe.android.paymentsheet

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.os.Bundle
import androidx.test.core.app.ApplicationProvider
import com.google.common.truth.Truth.assertThat
import com.stripe.android.core.utils.FeatureFlags
import com.stripe.android.link.LinkAccountUpdate
import com.stripe.android.paymentelement.embedded.EmbeddedActivityResult
import com.stripe.android.paymentelement.embedded.EmbeddedLaunchMode
import com.stripe.android.paymentelement.embedded.SheetSyncedState
import com.stripe.android.payments.core.analytics.ErrorReporter
import com.stripe.android.paymentsheet.state.PaymentElementLoader
import com.stripe.android.testing.FakeErrorReporter
import com.stripe.android.testing.FeatureFlagTestRule
import kotlinx.coroutines.test.runTest
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
internal class PaymentSheetContractTest {
    @get:Rule
    val flagRule = FeatureFlagTestRule(FeatureFlags.paymentSheetUsesSheetActivity, false)

    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val args = PaymentSheetContract.Args(
        initializationMode = PaymentElementLoader.InitializationMode.PaymentIntent("pi_test_secret_test"),
        config = PaymentSheet.Configuration("Merchant"),
        paymentElementCallbackIdentifier = "contract-callback",
        statusBarColor = 0xFF123456.toInt(),
        initializedViaCompose = true,
    )
    private val synced = SheetSyncedState(null, LinkAccountUpdate.Value(account = null), Bundle())

    @Test
    fun `flag off preserves activity and original extras`() = runScenario {
        val intent = contract.createIntent(context, args)
        assertThat(intent.component?.className).isEqualTo(PaymentSheetActivity::class.java.name)
        assertThat(intent.flags).isEqualTo(0)
        assertThat(intent.extras?.keySet()).containsExactly(PaymentSheetContract.EXTRA_ARGS)
        assertThat(PaymentSheetContract.Args.fromIntent(intent)).isEqualTo(args)
    }

    @Test
    fun `confirmed maps to completed`() = runScenario {
        assertThat(parse(EmbeddedActivityResult.Confirmed(synced, EmbeddedLaunchMode.PaymentOptions)))
            .isEqualTo(PaymentSheetResult.Completed())
    }

    @Test
    fun `cancelled maps to canceled`() = runScenario {
        assertThat(parse(EmbeddedActivityResult.Cancelled(synced, EmbeddedLaunchMode.PaymentOptions)))
            .isEqualTo(PaymentSheetResult.Canceled())
    }

    @Test
    fun `error preserves throwable`() = runScenario {
        val error = IllegalArgumentException("original error")
        val result = parse(EmbeddedActivityResult.Error(error, EmbeddedLaunchMode.PaymentOptions))
        assertThat((result as PaymentSheetResult.Failed).error).isSameInstanceAs(error)
    }

    @Test
    fun `selection returned fails and reports unexpected error`() = runScenario {
        assertUnexpected(
            EmbeddedActivityResult.SelectionReturned(null, synced, null, EmbeddedLaunchMode.PaymentOptions),
            "SelectionReturned",
        )
    }

    @Test
    fun `manage closed fails and reports unexpected error`() = runScenario {
        assertUnexpected(
            EmbeddedActivityResult.ManageClosed(null, synced, null, false, EmbeddedLaunchMode.Manage),
            "ManageClosed",
        )
    }

    @Test
    fun `missing result preserves existing failure`() = runScenario {
        val result = contract.parseResult(Activity.RESULT_CANCELED, null) as PaymentSheetResult.Failed
        assertThat(result.error).isInstanceOf(IllegalArgumentException::class.java)
        assertThat(result.error).hasMessageThat().isEqualTo("Failed to retrieve a PaymentSheetResult.")
    }

    @Test
    fun `flag on missing result preserves existing failure`() = runScenario {
        flagRule.setEnabled(true)
        contract.createIntent(context, args)
        val result = contract.parseResult(Activity.RESULT_CANCELED, Intent()) as PaymentSheetResult.Failed
        assertThat(result.error).isInstanceOf(IllegalArgumentException::class.java)
        assertThat(result.error).hasMessageThat().isEqualTo("Failed to retrieve a PaymentSheetResult.")
    }

    @Test
    fun `unparseable sheet result preserves existing missing failure`() = runScenario {
        val intent = Intent().putExtra(EmbeddedActivityResult.EXTRA_RESULT, Bundle())
        val result = contract.parseResult(Activity.RESULT_OK, intent) as PaymentSheetResult.Failed
        assertThat(result.error).hasMessageThat().isEqualTo("Failed to retrieve a PaymentSheetResult.")
    }

    @Test
    fun `legacy result parses after flag switches on`() = runScenario {
        contract.createIntent(context, args)
        flagRule.setEnabled(true)
        val intent = Intent().putExtras(PaymentSheetContract.Result(PaymentSheetResult.Completed()).toBundle())
        assertThat(contract.parseResult(Activity.RESULT_OK, intent)).isEqualTo(PaymentSheetResult.Completed())
    }

    @Test
    fun `sheet result parses with a recreated contract after flag switches off`() = runScenario {
        flagRule.setEnabled(true)
        contract.createIntent(context, args)
        flagRule.setEnabled(false)
        val recreatedContract = PaymentSheetContract { errorReporter }
        val intent = EmbeddedActivityResult.toIntent(
            Intent(), EmbeddedActivityResult.Confirmed(synced, EmbeddedLaunchMode.PaymentOptions),
        )
        assertThat(recreatedContract.parseResult(Activity.RESULT_OK, intent)).isEqualTo(PaymentSheetResult.Completed())
    }

    private fun runScenario(block: suspend Scenario.() -> Unit) = runTest {
        val errorReporter = FakeErrorReporter()
        Scenario(PaymentSheetContract { errorReporter }, errorReporter).block()
        errorReporter.ensureAllEventsConsumed()
    }

    private class Scenario(val contract: PaymentSheetContract, val errorReporter: FakeErrorReporter) {
        fun parse(result: EmbeddedActivityResult): PaymentSheetResult = contract.parseResult(
            Activity.RESULT_OK, EmbeddedActivityResult.toIntent(Intent(), result),
        )

        suspend fun assertUnexpected(result: EmbeddedActivityResult, name: String) {
            val failure = parse(result) as PaymentSheetResult.Failed
            assertThat(failure.error).isInstanceOf(IllegalStateException::class.java)
            assertThat(failure.error).hasMessageThat()
                .isEqualTo("Unexpected PaymentSheet sheet activity result: $name.")
            val call = errorReporter.awaitCall()
            assertThat(call.errorEvent)
                .isEqualTo(ErrorReporter.UnexpectedErrorEvent.PAYMENT_SHEET_UNEXPECTED_SHEET_ACTIVITY_RESULT)
            assertThat(call.stripeException?.cause).isSameInstanceAs(failure.error)
        }
    }
}
