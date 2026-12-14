package com.stripe.android.paymentsheet

import com.stripe.android.model.DeferredIntentParams
import com.stripe.android.model.PaymentIntent
import com.stripe.android.model.StripeIntent
import com.stripe.android.paymentelement.PaymentMethodOptionsSetupFutureUsagePreview
import com.stripe.android.paymentsheet.paymentmethodoptions.setupfutureusage.toJsonObjectString

internal fun PaymentSheet.IntentConfiguration.State.toDeferredIntentParams(
    paymentMethodCreationManual: Boolean?,
): DeferredIntentParams {
    return DeferredIntentParams(
        mode = mode.toDeferredIntentMode(requireCvcRecollection),
        paymentMethodTypes = paymentMethodTypes,
        allowedPaymentMethodTypes = allowedPaymentMethodTypes,
        excludedPaymentMethodTypes = excludedPaymentMethodTypes,
        onBehalfOf = onBehalfOf,
        paymentMethodConfigurationId = paymentMethodConfigurationId,
        paymentMethodCreationManual = paymentMethodCreationManual,
    )
}

@OptIn(PaymentMethodOptionsSetupFutureUsagePreview::class)
private fun PaymentSheet.IntentConfiguration.Mode.State.toDeferredIntentMode(
    requireCvcRecollection: Boolean,
): DeferredIntentParams.Mode {
    return when (this) {
        is PaymentSheet.IntentConfiguration.Mode.Payment.State -> {
            DeferredIntentParams.Mode.Payment(
                amount = amount,
                currency = currency,
                setupFutureUsage = setupFutureUse?.toIntentUsage(),
                captureMethod = captureMethod.toIntentCaptureMethod(),
                paymentMethodOptionsJsonString = paymentMethodOptions.toJsonObjectString(requireCvcRecollection)
            )
        }
        is PaymentSheet.IntentConfiguration.Mode.Setup.State -> {
            DeferredIntentParams.Mode.Setup(
                currency = currency,
                setupFutureUsage = setupFutureUse.toIntentUsage(),
            )
        }
    }
}

private fun PaymentSheet.IntentConfiguration.SetupFutureUse.toIntentUsage(): StripeIntent.Usage {
    return when (this) {
        PaymentSheet.IntentConfiguration.SetupFutureUse.OnSession -> StripeIntent.Usage.OnSession
        PaymentSheet.IntentConfiguration.SetupFutureUse.OffSession -> StripeIntent.Usage.OffSession
        PaymentSheet.IntentConfiguration.SetupFutureUse.None -> throw IllegalArgumentException(
            "PaymentSheet.IntentConfiguration setupFutureUse cannot be set to None"
        )
    }
}

private fun PaymentSheet.IntentConfiguration.CaptureMethod.toIntentCaptureMethod(): PaymentIntent.CaptureMethod {
    return when (this) {
        PaymentSheet.IntentConfiguration.CaptureMethod.Automatic -> PaymentIntent.CaptureMethod.Automatic
        PaymentSheet.IntentConfiguration.CaptureMethod.AutomaticAsync -> PaymentIntent.CaptureMethod.AutomaticAsync
        PaymentSheet.IntentConfiguration.CaptureMethod.Manual -> PaymentIntent.CaptureMethod.Manual
    }
}
