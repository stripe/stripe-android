package com.stripe.android.paymentsheet.repositories

import com.stripe.android.core.networking.LegacyAnalyticsRequestFactory

internal object CheckoutStripeRepositoryFactory {
    fun clientParams() = ElementsSessionClientParams(
        mobileAppId = "com.stripe.android.paymentsheet.test",
        mobileSessionIdProvider = { LegacyAnalyticsRequestFactory.sessionId.toString() },
    )
}
