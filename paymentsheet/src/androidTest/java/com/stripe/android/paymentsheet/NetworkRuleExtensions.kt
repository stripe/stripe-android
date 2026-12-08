package com.stripe.android.paymentsheet

import com.stripe.android.networktesting.NetworkRule
import com.stripe.android.networktesting.RequestMatcher
import com.stripe.android.networktesting.RequestMatchers.analyticsEventName
import com.stripe.android.networktesting.RequestMatchers.analyticsPayloadField
import com.stripe.android.networktesting.RequestMatchers.host
import com.stripe.android.networktesting.RequestMatchers.method
import com.stripe.android.networktesting.RequestMatchers.path

internal fun NetworkRule.validateAnalyticsRequest(
    eventName: String,
    productUsage: Set<String>,
    vararg requestMatchers: RequestMatcher,
    applyDefaultAuthorization: Boolean = true,
) {
    enqueue(
        host("q.stripe.com"),
        method("GET"),
        analyticsEventName(eventName),
        analyticsPayloadField("product_usage", productUsage.joinToString(",")),
        *requestMatchers,
        applyDefaultAuthorization = applyDefaultAuthorization,
    ) { response ->
        response.status = "HTTP/1.1 200 OK"
    }
}

/**
 * Expects an analytics event sent to r.stripe.com.
 */
internal fun NetworkRule.validateAnalyticsV2Request(
    eventName: String,
    vararg requestMatchers: RequestMatcher,
) {
    enqueue(
        host("r.stripe.com"),
        method("POST"),
        path("/0"),
        analyticsEventName(eventName),
        *requestMatchers,
    ) { response ->
        response.status = "HTTP/1.1 200 OK"
    }
}

/**
 * Expects an `elements.experiment_exposure` event sent to r.stripe.com for [experiment].
 */
internal fun NetworkRule.validateExperimentExposureRequest(
    experiment: String,
    assignmentGroup: String,
    vararg requestMatchers: RequestMatcher,
) {
    validateAnalyticsV2Request(
        eventName = "elements.experiment_exposure",
        analyticsPayloadField("experiment_retrieved", experiment),
        analyticsPayloadField("assignment_group", assignmentGroup),
        *requestMatchers,
    )
}
