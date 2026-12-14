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

    /**
     * Creates [AnalyticsRequest]s for a given event.
     */
    @RestrictTo(RestrictTo.Scope.LIBRARY_GROUP)
    interface Factory {
        /**
         * @param eventName an identifying name for this type of event.
         * @param additionalParams any extra parameters that should be sent with this event.
         * @param publishableKeyOverride a publishable key to report instead of the factory's default, if supported.
         */
        fun createRequest(
            eventName: String,
            additionalParams: Map<String, Any?>,
            publishableKeyOverride: String? = null,
        ): AnalyticsRequest
    }
}

/**
 * Creates an [AnalyticsRequest] for the given [AnalyticsEvent], using [AnalyticsEvent.eventName] as the event name.
 */
@RestrictTo(RestrictTo.Scope.LIBRARY_GROUP)
fun AnalyticsRequest.Factory.createRequest(
    event: AnalyticsEvent,
    additionalParams: Map<String, Any?>,
    publishableKeyOverride: String? = null,
): AnalyticsRequest {
    return createRequest(
        eventName = event.eventName,
        additionalParams = additionalParams,
        publishableKeyOverride = publishableKeyOverride,
    )
}
