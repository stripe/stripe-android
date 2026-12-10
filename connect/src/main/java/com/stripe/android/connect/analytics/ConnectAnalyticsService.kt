package com.stripe.android.connect.analytics

import android.app.Application
import com.stripe.android.core.Logger
import com.stripe.android.core.networking.AnalyticsRequestV2Factory
import com.stripe.android.core.networking.DefaultAnalyticsRequestExecutor
import com.stripe.android.core.networking.DefaultStripeNetworkClient
import com.stripe.android.core.networking.RealAnalyticsRequestBackgroundEnqueuer
import com.stripe.android.core.networking.RealAnalyticsRequestStorage
import com.stripe.android.core.utils.RealIsWorkManagerAvailable
import dagger.assisted.Assisted
import dagger.assisted.AssistedFactory
import dagger.assisted.AssistedInject

/**
 * Analytics service configured for Connect SDK.
 * Consumers should prefer [ComponentAnalyticsService] instead as this service is very simple.
 */
internal interface ConnectAnalyticsService {
    fun track(eventName: String, params: Map<String, Any?>)
}

internal interface ConnectAnalyticsServiceFactory {
    fun create(application: Application): ConnectAnalyticsService
}

internal class DefaultConnectAnalyticsService @AssistedInject constructor(
    @Assisted application: Application,
    logger: Logger,
) : ConnectAnalyticsService {
    private val analyticsRequestStorage = RealAnalyticsRequestStorage(application)
    private val networkClient = DefaultStripeNetworkClient()
    private val isWorkerAvailable = RealIsWorkManagerAvailable(
        isEnabledForMerchant = { true }
    )

    private val requestExecutor = DefaultAnalyticsRequestExecutor(
        networkClient = networkClient,
        logger = logger,
        enqueuer = RealAnalyticsRequestBackgroundEnqueuer(
            context = application,
            isWorkManagerAvailable = isWorkerAvailable,
            storage = analyticsRequestStorage,
        ),
    )

    private val requestFactory = AnalyticsRequestV2Factory(
        context = application,
        clientId = CLIENT_ID,
        origin = ORIGIN,
    )

    override fun track(eventName: String, params: Map<String, Any?>) {
        val request = requestFactory.createRequest(
            eventName = eventName,
            additionalParams = params,
            includeSDKParams = true,
        )
        requestExecutor.executeAsync(request)
    }

    @AssistedFactory
    interface Factory : ConnectAnalyticsServiceFactory {
        override fun create(application: Application): DefaultConnectAnalyticsService
    }

    internal companion object {
        const val CLIENT_ID = "mobile_connect_sdk"
        const val ORIGIN = "stripe-connect-android"
    }
}
