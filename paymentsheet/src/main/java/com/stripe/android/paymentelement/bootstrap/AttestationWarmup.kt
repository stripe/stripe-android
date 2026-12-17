package com.stripe.android.paymentelement.bootstrap

import com.stripe.android.attestation.analytics.AttestationAnalyticsEventsReporter
import com.stripe.android.core.exception.StripeException
import com.stripe.android.core.injection.IOContext
import com.stripe.android.lpmfoundations.paymentmethod.PaymentMethodMetadata
import com.stripe.android.payments.core.analytics.ErrorReporter
import com.stripe.android.payments.core.analytics.ErrorReporter.ExpectedErrorEvent
import com.stripe.attestation.AttestationWarmer
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import javax.inject.Inject
import kotlin.coroutines.CoroutineContext

internal class AttestationWarmup @Inject constructor(
    private val errorReporter: ErrorReporter,
    private val attestationWarmer: AttestationWarmer,
    @AttestationWarmupScope private val coroutineScope: CoroutineScope,
    @IOContext private val workContext: CoroutineContext,
    private val attestationAnalyticsEventsReporter: AttestationAnalyticsEventsReporter,
) : Bootstrappable {
    override fun bootstrap(paymentMethodMetadata: PaymentMethodMetadata) {
        if (paymentMethodMetadata.attestOnIntentConfirmation.not()) return
        coroutineScope.launch(workContext) {
            attestationAnalyticsEventsReporter.prepare()
            attestationWarmer.start()
                .onSuccess {
                    attestationAnalyticsEventsReporter.prepareSucceeded()
                }.onFailure { error ->
                    attestationAnalyticsEventsReporter.prepareFailed(error)
                    errorReporter.report(
                        ExpectedErrorEvent.INTENT_CONFIRMATION_HANDLER_ATTESTATION_FAILED_TO_PREPARE,
                        stripeException = StripeException.create(error)
                    )
                }
        }
    }
}
