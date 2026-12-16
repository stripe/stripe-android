package com.stripe.android.paymentsheet

import android.content.Intent
import com.stripe.android.paymentelement.embedded.EmbeddedActivityArgs
import com.stripe.android.paymentelement.embedded.SheetSource

internal data class LaunchedPaymentSheet(
    val paymentElementCallbackIdentifier: String,
    val initializedViaCompose: Boolean,
) {
    companion object {
        fun fromIntent(intent: Intent): LaunchedPaymentSheet {
            val args = PaymentSheetContract.Args.fromIntent(intent)
                ?: EmbeddedActivityArgs.fromIntent(intent)
                ?: error("Expected a PaymentSheet launch but started ${intent.component}")
            return fromLaunchInput(args)
        }

        fun fromLaunchInput(input: Any?): LaunchedPaymentSheet {
            return when (input) {
                is PaymentSheetContract.Args -> LaunchedPaymentSheet(
                    paymentElementCallbackIdentifier = input.paymentElementCallbackIdentifier,
                    initializedViaCompose = input.initializedViaCompose,
                )
                is EmbeddedActivityArgs -> {
                    val source = input.source
                    check(source is SheetSource.SelfLoading) {
                        "Expected PaymentSheet to launch a self-loading sheet but got $source"
                    }
                    LaunchedPaymentSheet(
                        paymentElementCallbackIdentifier = input.paymentElementCallbackIdentifier,
                        initializedViaCompose = source.initializedViaCompose,
                    )
                }
                else -> error("Expected PaymentSheet launch args but got $input")
            }
        }
    }
}
