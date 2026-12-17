package com.stripe.android.paymentsheet

import android.app.Application
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.viewmodel.compose.viewModel
import com.stripe.android.common.ui.UpdateCallbacks
import com.stripe.android.paymentelement.callbacks.PaymentElementCallbacks
import com.stripe.android.paymentelement.embedded.sheet.EmbeddedSheetContract
import com.stripe.android.utils.rememberActivity
import java.util.UUID

/**
 * Creates a [PaymentSheet] that is remembered across compositions.
 *
 * This *must* be called unconditionally, as part of the initialization path.
 *
 * @param paymentResultCallback Called with the result of the payment after [PaymentSheet] is dismissed.
 */
@Composable
@Deprecated(
    message = "This will be removed in a future release. Use PaymentSheet.Builder instead.",
    replaceWith = ReplaceWith(
        "remember(paymentResultCallback) { PaymentSheet.Builder(paymentResultCallback) }.build()"
    )
)
fun rememberPaymentSheet(
    paymentResultCallback: PaymentSheetResultCallback,
): PaymentSheet {
    val callbacks = remember {
        PaymentElementCallbacks.Builder()
            .build()
    }

    return internalRememberPaymentSheet(
        callbacks = callbacks,
        paymentResultCallback = paymentResultCallback,
    )
}

/**
 * Creates a [PaymentSheet] that is remembered across compositions. Use this method when you intend
 * to create the [com.stripe.android.model.PaymentIntent] or [com.stripe.android.model.SetupIntent]
 * on your server.
 *
 * This *must* be called unconditionally, as part of the initialization path.
 *
 * @param createIntentCallback Called when the customer confirms the payment or setup.
 * @param paymentResultCallback Called with the result of the payment after [PaymentSheet] is dismissed.
 */
@Composable
@Deprecated(
    message = "This will be removed in a future release. Use PaymentSheet.Builder instead.",
    replaceWith = ReplaceWith(
        "remember(createIntentCallback, paymentResultCallback) { " +
            "PaymentSheet.Builder(paymentResultCallback).createIntentCallback(createIntentCallback) " +
            "}.build()"
    )
)
fun rememberPaymentSheet(
    createIntentCallback: CreateIntentCallback,
    paymentResultCallback: PaymentSheetResultCallback,
): PaymentSheet {
    val callbacks = remember(createIntentCallback) {
        PaymentElementCallbacks.Builder()
            .createIntentCallback(createIntentCallback)
            .build()
    }

    return internalRememberPaymentSheet(
        callbacks = callbacks,
        paymentResultCallback = paymentResultCallback,
    )
}

/**
 * Creates a [PaymentSheet] that is remembered across compositions. Use this method if you implement any external
 * payment methods, as specified in your [PaymentSheet.Configuration].
 *
 * This *must* be called unconditionally, as part of the initialization path.
 *
 * If you intend to create the [com.stripe.android.model.PaymentIntent] or [com.stripe.android.model.SetupIntent] on
 * your server, include a [createIntentCallback].
 *
 * @param createIntentCallback If specified, called when the customer confirms the payment or setup.
 * @param paymentResultCallback Called with the result of the payment after [PaymentSheet] is dismissed.
 * @param externalPaymentMethodConfirmHandler Called when a user confirms payment for an external payment method.
 */
@Composable
@Deprecated(
    message = "This will be removed in a future release. Use PaymentSheet.Builder instead.",
    replaceWith = ReplaceWith(
        "remember(createIntentCallback, externalPaymentMethodConfirmHandler, paymentResultCallback) { " +
            "PaymentSheet.Builder(paymentResultCallback)" +
            ".createIntentCallback(createIntentCallback)" +
            ".externalPaymentMethodConfirmHandler(externalPaymentMethodConfirmHandler) " +
            "}.build()"
    )
)
@Suppress("DEPRECATION")
fun rememberPaymentSheet(
    createIntentCallback: CreateIntentCallback? = null,
    externalPaymentMethodConfirmHandler: ExternalPaymentMethodConfirmHandler,
    paymentResultCallback: PaymentSheetResultCallback,
): PaymentSheet {
    val callbacks = remember(createIntentCallback, externalPaymentMethodConfirmHandler) {
        PaymentElementCallbacks.Builder()
            .createIntentCallback(createIntentCallback)
            .externalPaymentMethodConfirmHandler(externalPaymentMethodConfirmHandler)
            .build()
    }

    return internalRememberPaymentSheet(
        callbacks = callbacks,
        paymentResultCallback = paymentResultCallback,
    )
}

@Composable
internal fun internalRememberPaymentSheet(
    callbacks: PaymentElementCallbacks,
    paymentResultCallback: PaymentSheetResultCallback,
): PaymentSheet {
    val storeKey = rememberSaveable {
        UUID.randomUUID().toString()
    }
    val viewModel = viewModel<PaymentSheet.StoreViewModel>(
        key = storeKey,
        factory = PaymentSheet.StoreViewModel.Factory,
    )

    UpdateCallbacks(viewModel.paymentElementCallbackIdentifier, callbacks)

    val onResult by rememberUpdatedState(newValue = paymentResultCallback::onPaymentSheetResult)

    val context = LocalContext.current
    val activityResultLauncher = rememberLauncherForActivityResult(
        contract = PaymentSheetContract(context),
        onResult = onResult,
    )

    val errorReporterProvider = paymentSheetErrorReporterProvider(context)
    val sheetActivityResultLauncher = rememberLauncherForActivityResult(
        contract = EmbeddedSheetContract,
        onResult = { onResult(it.toPaymentSheetResult(errorReporterProvider)) },
    )

    val lifecycleOwner = LocalLifecycleOwner.current

    val activity = rememberActivity {
        "PaymentSheet must be created in the context of an Activity"
    }

    return remember(paymentResultCallback) {
        val launcher = DefaultPaymentSheetLauncher(
            activityResultLauncher = activityResultLauncher,
            sheetActivityResultLauncher = sheetActivityResultLauncher,
            activity = activity,
            application = context.applicationContext as Application,
            lifecycleOwner = lifecycleOwner,
            callback = paymentResultCallback,
            paymentElementCallbackIdentifier = viewModel.paymentElementCallbackIdentifier,
            initializedViaCompose = true,
        )
        PaymentSheet(
            paymentSheetLauncher = launcher,
            storeViewModel = viewModel
        )
    }
}
