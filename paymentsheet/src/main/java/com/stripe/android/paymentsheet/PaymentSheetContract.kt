package com.stripe.android.paymentsheet

import android.content.Context
import android.content.Intent
import android.os.Bundle
import androidx.activity.result.contract.ActivityResultContract
import androidx.annotation.ColorInt
import androidx.annotation.VisibleForTesting
import androidx.core.os.bundleOf
import com.stripe.android.core.exception.StripeException
import com.stripe.android.core.utils.getParcelableResultExtra
import com.stripe.android.paymentelement.embedded.EmbeddedActivityResult
import com.stripe.android.payments.core.analytics.ErrorReporter
import com.stripe.android.paymentsheet.state.PaymentElementLoader
import com.stripe.android.view.ActivityStarter
import kotlinx.parcelize.Parcelize

internal class PaymentSheetContract(
    private val errorReporterProvider: () -> ErrorReporter,
) :
    ActivityResultContract<PaymentSheetContract.Args, PaymentSheetResult>() {

    constructor(context: Context) : this(
        errorReporterProvider = paymentSheetErrorReporterProvider(context),
    )

    override fun createIntent(
        context: Context,
        input: Args
    ): Intent {
        return Intent(context, PaymentSheetActivity::class.java).putExtra(EXTRA_ARGS, input)
    }

    override fun parseResult(
        resultCode: Int,
        intent: Intent?
    ): PaymentSheetResult {
        val sheetResult = intent?.getParcelableResultExtra(
            EmbeddedActivityResult.EXTRA_RESULT,
            EmbeddedActivityResult::class.java,
        )
        if (sheetResult != null) return sheetResult.toPaymentSheetResult(errorReporterProvider)

        val paymentResult = intent?.getParcelableResultExtra(EXTRA_RESULT, Result::class.java)?.paymentSheetResult
        return paymentResult ?: PaymentSheetResult.Failed(
            IllegalArgumentException("Failed to retrieve a PaymentSheetResult.")
        )
    }

    @Parcelize
    data class Args(
        internal val initializationMode: PaymentElementLoader.InitializationMode,
        internal val config: PaymentSheet.Configuration,
        internal val paymentElementCallbackIdentifier: String,
        @ColorInt internal val statusBarColor: Int?,
        val initializedViaCompose: Boolean = false,
    ) : ActivityStarter.Args {

        val googlePayConfig: PaymentSheet.GooglePayConfiguration? get() = config.googlePay

        companion object {
            internal fun fromIntent(intent: Intent): Args? {
                @Suppress("DEPRECATION")
                return intent.getParcelableExtra(EXTRA_ARGS)
            }
        }
    }

    @Parcelize
    internal data class Result(
        val paymentSheetResult: PaymentSheetResult
    ) : ActivityStarter.Result {
        override fun toBundle(): Bundle {
            return bundleOf(EXTRA_RESULT to this)
        }
    }

    @VisibleForTesting(otherwise = VisibleForTesting.PRIVATE)
    internal companion object {
        @VisibleForTesting(otherwise = VisibleForTesting.PRIVATE)
        const val EXTRA_ARGS =
            "com.stripe.android.paymentsheet.PaymentSheetContract.extra_args"
        private const val EXTRA_RESULT =
            "com.stripe.android.paymentsheet.PaymentSheetContract.extra_result"
    }
}

internal fun EmbeddedActivityResult.toPaymentSheetResult(
    errorReporterProvider: () -> ErrorReporter,
): PaymentSheetResult {
    return when (this) {
        is EmbeddedActivityResult.Confirmed -> PaymentSheetResult.Completed()
        is EmbeddedActivityResult.Cancelled -> PaymentSheetResult.Canceled()
        is EmbeddedActivityResult.Error -> PaymentSheetResult.Failed(error)
        is EmbeddedActivityResult.SelectionReturned,
        is EmbeddedActivityResult.ManageClosed -> {
            val error = IllegalStateException(
                "Unexpected PaymentSheet sheet activity result: ${this::class.java.simpleName}."
            )
            errorReporterProvider().report(
                errorEvent = ErrorReporter.UnexpectedErrorEvent.PAYMENT_SHEET_UNEXPECTED_SHEET_ACTIVITY_RESULT,
                stripeException = StripeException.create(error),
            )
            PaymentSheetResult.Failed(error)
        }
    }
}

internal fun paymentSheetErrorReporterProvider(context: Context): () -> ErrorReporter {
    val applicationContext = context.applicationContext
    return {
        ErrorReporter.createFallbackInstance(applicationContext, productUsage = setOf("PaymentSheet"))
    }
}
