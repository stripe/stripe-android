package com.stripe.android.core.networking

import androidx.annotation.RestrictTo
import androidx.work.WorkManager
import com.stripe.android.core.Logger
import com.stripe.android.core.injection.IOContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.DelicateCoroutinesApi
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.GlobalScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.plus
import javax.inject.Inject
import kotlin.coroutines.CoroutineContext

/**
 * Executes fire-and-forget analytics requests. If [WorkManager] is available (see [enqueuer]),
 * the request is persisted and enqueued with [WorkManager]. Otherwise, it's sent directly.
 */
@RestrictTo(RestrictTo.Scope.LIBRARY_GROUP)
class DefaultAnalyticsRequestExecutor(
    private val networkClient: StripeNetworkClient,
    private val logger: Logger,
    private val enqueuer: AnalyticsRequestBackgroundEnqueuer?,
    private val scope: CoroutineScope = DefaultScope,
) : AnalyticsRequestExecutor {
    /**
     * Creates an executor that never uses [WorkManager].
     */
    constructor() : this(
        networkClient = DefaultStripeNetworkClient(workContext = Dispatchers.IO, logger = Logger.noop()),
        logger = Logger.noop(),
        enqueuer = null,
    )

    /**
     * Creates an executor that never uses [WorkManager].
     */
    constructor(
        logger: Logger,
        workContext: CoroutineContext,
    ) : this(
        networkClient = DefaultStripeNetworkClient(
            workContext = workContext,
            logger = logger
        ),
        logger = logger,
        enqueuer = null,
        scope = DefaultScope,
    )

    @Inject
    constructor(
        logger: Logger,
        @IOContext workContext: CoroutineContext,
        enqueuer: AnalyticsRequestBackgroundEnqueuer,
    ) : this(
        networkClient = DefaultStripeNetworkClient(
            workContext = workContext,
            logger = logger
        ),
        logger = logger,
        enqueuer = enqueuer,
        scope = DefaultScope,
    )

    /**
     * Make the request and ignore the response.
     */
    override fun executeAsync(request: AnalyticsRequest) {
        if (!AnalyticsRequestExecutor.ENABLED) return

        logger.info("Event: ${request.eventName}")

        scope.launch {
            val isEnqueued = enqueuer?.enqueue(request) ?: false

            if (!isEnqueued) {
                executeRequest(request)
            }
        }
    }

    private suspend fun executeRequest(request: AnalyticsRequest) {
        runCatching {
            networkClient.executeRequest(request)
        }.onFailure {
            logger.error("Exception while making analytics request", it)
        }
    }

    internal companion object {
        const val FIELD_EVENT = "event"

        @OptIn(DelicateCoroutinesApi::class)
        val DefaultScope: CoroutineScope = GlobalScope + Dispatchers.IO
    }
}
