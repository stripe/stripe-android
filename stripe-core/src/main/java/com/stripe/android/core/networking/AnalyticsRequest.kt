package com.stripe.android.core.networking

import androidx.annotation.RestrictTo
import androidx.annotation.VisibleForTesting
import kotlinx.serialization.Serializable

/**
 * Base abstraction for analytics requests.
 *
 * See [LegacyAnalyticsRequest] (q.stripe.com) and [AnalyticsRequestV2] (r.stripe.com).
 */
@RestrictTo(RestrictTo.Scope.LIBRARY_GROUP)
@Serializable
sealed class AnalyticsRequest : StripeRequest() {
    /**
     * An identifying name for this type of event.
     */
    abstract val eventName: String

    /**
     * All params describing this event.
     */
    @get:VisibleForTesting
    abstract val params: Map<String, *>

    /**
     * Timestamp in seconds when this event was created.
     */
    abstract val createdAt: Double

    /**
     * Returns a copy of this request with [params] added to its existing params.
     */
    abstract fun withAddedParams(params: Map<String, *>): AnalyticsRequest
}
