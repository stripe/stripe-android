package com.stripe.android.core.networking

import androidx.annotation.RestrictTo
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * Analytics request sent to q.stripe.com, which is a legacy analytics service used mostly by
 * Payment SDK, analytics are saved in a shared DB table with payment-specific schema.
 *
 * For other SDKs, it is recommended to create a dedicated DB table just for the SDK and write to
 * this table through r.stripe.com. See [AnalyticsRequestV2] for details.
 */
@Suppress("DataClassPrivateConstructor")
@RestrictTo(RestrictTo.Scope.LIBRARY_GROUP)
@Serializable
data class LegacyAnalyticsRequest private constructor(
    override val eventName: String,
    @Serializable(with = ParamsMapSerializer::class)
    override val params: Map<String, *>,
    override val headers: Map<String, String>,
    @SerialName("created")
    override val createdAt: Double,
) : AnalyticsRequest() {
    constructor(
        eventName: String,
        params: Map<String, *>,
        headers: Map<String, String>,
    ) : this(
        eventName = eventName,
        params = params,
        headers = headers,
        createdAt = currentTimeInSeconds(),
    )

    private val query: String = QueryStringFactory.createFromParamsWithEmptyValues(params)

    override val method: Method = Method.GET

    override val mimeType: MimeType = MimeType.Form

    override val retryResponseCodes: Iterable<Int> = HTTP_TOO_MANY_REQUESTS..HTTP_TOO_MANY_REQUESTS

    override val url = listOfNotNull(
        HOST,
        query.takeIf { it.isNotEmpty() }
    ).joinToString("?")

    override fun withAddedParams(params: Map<String, *>): LegacyAnalyticsRequest {
        return copy(params = this.params + params)
    }

    @RestrictTo(RestrictTo.Scope.LIBRARY_GROUP)
    companion object {
        const val HOST = "https://q.stripe.com"
    }
}
