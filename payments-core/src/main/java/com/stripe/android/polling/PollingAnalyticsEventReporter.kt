package com.stripe.android.polling

import androidx.annotation.RestrictTo
import com.stripe.android.core.networking.AnalyticsRequestExecutor
import com.stripe.android.core.networking.LegacyAnalyticsRequestFactory
import com.stripe.android.core.networking.createRequest
import javax.inject.Inject

@RestrictTo(RestrictTo.Scope.LIBRARY_GROUP)
interface PollingAnalyticsEventReporter {
    fun onPollingTimedOut(paymentMethodType: String, lastKnownStatus: String?, timeLimitSeconds: Long)
}

@RestrictTo(RestrictTo.Scope.LIBRARY_GROUP)
class DefaultPollingAnalyticsEventReporter @Inject constructor(
    private val analyticsRequestExecutor: AnalyticsRequestExecutor,
    private val analyticsRequestFactory: LegacyAnalyticsRequestFactory,
) : PollingAnalyticsEventReporter {

    override fun onPollingTimedOut(paymentMethodType: String, lastKnownStatus: String?, timeLimitSeconds: Long) {
        val event = PollingAnalyticsEvent.TimedOut(paymentMethodType, lastKnownStatus, timeLimitSeconds)
        analyticsRequestExecutor.executeAsync(
            analyticsRequestFactory.createRequest(
                event = event,
                additionalParams = event.params,
            )
        )
    }
}
