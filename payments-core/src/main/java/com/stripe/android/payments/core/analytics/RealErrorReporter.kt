package com.stripe.android.payments.core.analytics

import androidx.annotation.RestrictTo
import com.stripe.android.core.exception.StripeException
import com.stripe.android.core.networking.AnalyticsRequestExecutor
import com.stripe.android.core.networking.LegacyAnalyticsRequestFactory
import com.stripe.android.core.networking.createRequest
import javax.inject.Inject

/**
 * [ErrorReporter] which sends error analytics via [AnalyticsRequestExecutor].
 */
@RestrictTo(RestrictTo.Scope.LIBRARY_GROUP)
class RealErrorReporter @Inject constructor(
    private val analyticsRequestExecutor: AnalyticsRequestExecutor,
    private val analyticsRequestFactory: LegacyAnalyticsRequestFactory
) : ErrorReporter {
    override fun report(
        errorEvent: ErrorReporter.ErrorEvent,
        stripeException: StripeException?,
        additionalNonPiiParams: Map<String, String>,
        publishableKeyOverride: String?
    ) {
        val paramsFromStripeException = if (stripeException == null) {
            emptyMap()
        } else {
            ErrorReporter.getAdditionalParamsFromStripeException(stripeException = stripeException)
        }
        val additionalParams = paramsFromStripeException + additionalNonPiiParams
        analyticsRequestExecutor.executeAsync(
            analyticsRequestFactory.createRequest(errorEvent, additionalParams, publishableKeyOverride)
        )
    }
}
