package com.stripe.paymentelementtestpages

import android.app.Activity
import androidx.annotation.RestrictTo

@RestrictTo(RestrictTo.Scope.LIBRARY_GROUP)
fun paymentSheetActivityClass(): Class<out Activity> {
    // The activity is internal to paymentsheet, so shared test utilities resolve it by name.
    return Class.forName("com.stripe.android.paymentsheet.PaymentSheetActivity")
        .asSubclass(Activity::class.java)
}
