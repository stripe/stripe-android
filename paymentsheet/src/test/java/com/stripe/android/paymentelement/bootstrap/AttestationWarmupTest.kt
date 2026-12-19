package com.stripe.android.paymentelement.bootstrap

import com.google.common.truth.Truth.assertThat
import com.stripe.android.attestation.FakeAttestationWarmer
import com.stripe.android.attestation.analytics.FakeAttestationAnalyticsEventsReporter
import com.stripe.android.attestation.analytics.FakeAttestationAnalyticsEventsReporter.Call
import com.stripe.android.lpmfoundations.paymentmethod.PaymentMethodMetadataFactory
import com.stripe.android.payments.core.analytics.ErrorReporter
import com.stripe.android.testing.FakeErrorReporter
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Test

internal class AttestationWarmupTest {

    @Test
    fun `bootstrap starts the warmer and reports success when attestation is enabled`() = runScenario {
        warmup.bootstrap(PaymentMethodMetadataFactory.create(attestOnIntentConfirmation = true))

        assertThat(eventsReporter.awaitCall()).isEqualTo(Call.Prepare)
        attestationWarmer.awaitStartCall()
        assertThat(eventsReporter.awaitCall()).isEqualTo(Call.PrepareSucceeded)
    }

    @Test
    fun `bootstrap does nothing when attestation is disabled`() = runScenario {
        warmup.bootstrap(PaymentMethodMetadataFactory.create(attestOnIntentConfirmation = false))
    }

    @Test
    fun `bootstrap reports the failure when the warmer fails`() {
        val exception = RuntimeException("Preparation failed")

        runScenario(warmerResult = Result.failure(exception)) {
            warmup.bootstrap(PaymentMethodMetadataFactory.create(attestOnIntentConfirmation = true))

            assertThat(eventsReporter.awaitCall()).isEqualTo(Call.Prepare)
            attestationWarmer.awaitStartCall()
            assertThat(eventsReporter.awaitCall()).isEqualTo(Call.PrepareFailed(exception))

            val errorCall = errorReporter.awaitCall()
            assertThat(errorCall.errorEvent).isEqualTo(
                ErrorReporter.ExpectedErrorEvent.INTENT_CONFIRMATION_HANDLER_ATTESTATION_FAILED_TO_PREPARE
            )
            assertThat(errorCall.stripeException?.message).isEqualTo("Preparation failed")
        }
    }

    private fun runScenario(
        warmerResult: Result<Unit> = Result.success(Unit),
        block: suspend Scenario.() -> Unit,
    ) = runTest {
        val errorReporter = FakeErrorReporter()
        val attestationWarmer = FakeAttestationWarmer(result = warmerResult)
        val eventsReporter = FakeAttestationAnalyticsEventsReporter()
        val warmup = AttestationWarmup(
            errorReporter = errorReporter,
            attestationWarmer = attestationWarmer,
            coroutineScope = this,
            workContext = UnconfinedTestDispatcher(testScheduler),
            attestationAnalyticsEventsReporter = eventsReporter,
        )

        Scenario(
            warmup = warmup,
            errorReporter = errorReporter,
            attestationWarmer = attestationWarmer,
            eventsReporter = eventsReporter,
        ).apply { block() }

        errorReporter.ensureAllEventsConsumed()
        attestationWarmer.ensureAllEventsConsumed()
        eventsReporter.ensureAllEventsConsumed()
    }

    private data class Scenario(
        val warmup: AttestationWarmup,
        val errorReporter: FakeErrorReporter,
        val attestationWarmer: FakeAttestationWarmer,
        val eventsReporter: FakeAttestationAnalyticsEventsReporter,
    )
}
