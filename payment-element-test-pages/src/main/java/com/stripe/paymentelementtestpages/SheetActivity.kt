package com.stripe.paymentelementtestpages

import android.app.Activity
import androidx.annotation.RestrictTo
import com.stripe.android.core.utils.FeatureFlags

@RestrictTo(RestrictTo.Scope.LIBRARY_GROUP)
fun paymentSheetActivityClass(): Class<out Activity> {
    return sheetActivityClassOr("com.stripe.android.paymentsheet.PaymentSheetActivity")
}

@RestrictTo(RestrictTo.Scope.LIBRARY_GROUP)
fun flowControllerActivityClass(): Class<out Activity> {
    return sheetActivityClassOr("com.stripe.android.paymentsheet.PaymentOptionsActivity")
}

private fun sheetActivityClassOr(legacyClassName: String): Class<out Activity> {
    // The activities are internal to paymentsheet, so shared test utilities resolve them by name.
    val className = if (FeatureFlags.paymentSheetUsesSheetActivity.isEnabled) {
        "com.stripe.android.paymentelement.embedded.sheet.EmbeddedSheetActivity"
    } else {
        legacyClassName
    }
    return Class.forName(className).asSubclass(Activity::class.java)
}
