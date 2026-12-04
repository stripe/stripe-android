package com.stripe.android.networktesting

import android.annotation.SuppressLint
import com.stripe.android.core.networking.AnalyticsRequest
import com.stripe.android.core.networking.AnalyticsRequestV2

/**
 * Analytics host URLs. [NetworkRule] expects URLs in `hostsToTrack` and extracts the host itself.
 */
@SuppressLint("VisibleForTests")
private val ANALYTIC_HOSTS = listOf(
    AnalyticsRequest.HOST,
    AnalyticsRequestV2.ANALYTICS_HOST,
)

fun List<String>.withAnalyticHosts() = this + ANALYTIC_HOSTS
