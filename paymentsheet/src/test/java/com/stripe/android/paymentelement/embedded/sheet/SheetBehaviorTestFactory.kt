package com.stripe.android.paymentelement.embedded.sheet

import com.stripe.android.paymentelement.embedded.SheetAnalyticsPolicy
import com.stripe.android.paymentelement.embedded.SheetAnalyticsSession
import com.stripe.android.paymentelement.embedded.SheetBehavior
import com.stripe.android.paymentelement.embedded.SheetConfirmationPolicy

internal object SheetBehaviorTestFactory {
    fun embedded() = SheetBehavior(
        analytics = SheetAnalyticsPolicy(
            session = SheetAnalyticsSession.HostOwned,
        ),
        confirmation = SheetConfirmationPolicy(
            allowsManualConfirmation = true,
        ),
    )

    fun checkout() = SheetBehavior(
        analytics = SheetAnalyticsPolicy(
            session = SheetAnalyticsSession.HostOwned,
        ),
        confirmation = SheetConfirmationPolicy(
            allowsManualConfirmation = true,
        ),
    )

    fun paymentSheet() = SheetBehavior(
        analytics = SheetAnalyticsPolicy(
            session = SheetAnalyticsSession.SessionOwned,
        ),
        confirmation = SheetConfirmationPolicy(
            allowsManualConfirmation = false,
        ),
    )
}
