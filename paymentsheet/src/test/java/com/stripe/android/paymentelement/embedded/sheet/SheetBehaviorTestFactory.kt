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
            logOutLinkOnSuccess = false,
        ),
    )

    fun checkout() = SheetBehavior(
        analytics = SheetAnalyticsPolicy(
            session = SheetAnalyticsSession.HostOwned,
        ),
        confirmation = SheetConfirmationPolicy(
            allowsManualConfirmation = true,
            logOutLinkOnSuccess = false,
        ),
    )

    fun flowController() = SheetBehavior(
        analytics = SheetAnalyticsPolicy(
            session = SheetAnalyticsSession.CustomHostOwned,
        ),
        confirmation = SheetConfirmationPolicy(
            allowsManualConfirmation = false,
            logOutLinkOnSuccess = false,
        ),
    )

    fun paymentSheet() = SheetBehavior(
        analytics = SheetAnalyticsPolicy(
            session = SheetAnalyticsSession.SessionOwned,
        ),
        confirmation = SheetConfirmationPolicy(
            allowsManualConfirmation = false,
            logOutLinkOnSuccess = true,
        ),
    )
}
