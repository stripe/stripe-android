package com.stripe.android.core.networking

import androidx.annotation.RestrictTo
import androidx.annotation.VisibleForTesting

/**
 * Base abstraction for analytics requests.
 *
 * See [LegacyAnalyticsRequest] (q.stripe.com) and [AnalyticsRequestV2] (r.stripe.com).
 */
@RestrictTo(RestrictTo.Scope.LIBRARY_GROUP)
abstract class AnalyticsRequest : StripeRequest() {
    /**
     * An identifying name for this type of event.
     */
    abstract val eventName: String

    /**
     * All params describing this event.
     */
    @get:VisibleForTesting
    abstract val params: Map<String, *>
}
