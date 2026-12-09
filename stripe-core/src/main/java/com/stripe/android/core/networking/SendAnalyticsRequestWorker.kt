package com.stripe.android.core.networking

import android.content.Context
import androidx.annotation.VisibleForTesting
import androidx.work.CoroutineWorker
import androidx.work.Data
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import com.stripe.android.core.exception.InvalidRequestException

private const val DataKey = "data"
private const val MaxAttempts = 5

internal class SendAnalyticsRequestWorker(
    appContext: Context,
    params: WorkerParameters,
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result = withRequest { request ->
        runCatching {
            networkClient.executeRequest(request)
        }.fold(
            onSuccess = {
                Result.success()
            },
            onFailure = { error ->
                if (error.shouldRetry && runAttemptCount < MaxAttempts - 1) {
                    Result.retry()
                } else {
                    Result.failure()
                }
            },
        )
    }

    private suspend inline fun withRequest(block: (AnalyticsRequest) -> Result): Result {
        val id = inputData.getString(DataKey) ?: return Result.failure()
        val request = storage(applicationContext).retrieve(id) ?: return Result.failure()
        val workManagerRequest = request.withWorkManagerParams(runAttemptCount)

        val result = block(workManagerRequest)

        if (result != Result.retry()) {
            storage(applicationContext).delete(id)
        }

        return result
    }

    private fun AnalyticsRequest.withWorkManagerParams(runAttemptCount: Int): AnalyticsRequest {
        // Our very scientific formula to determine if an event was fired immediately or
        // with a delay due to unsatisfied conditions.
        val wasDelayed = currentTimeInSeconds() - createdAt > InstantAnalyticsExecutionCutOff

        return withAddedParams(
            mapOf(
                PARAM_USES_WORK_MANAGER to true,
                PARAM_IS_RETRY to (runAttemptCount > 0),
                PARAM_DELAYED to wasDelayed,
            )
        )
    }

    internal companion object {

        const val TAG = "SendAnalyticsRequestWorker"

        private const val PARAM_USES_WORK_MANAGER = "uses_work_manager"
        private const val PARAM_IS_RETRY = "is_retry"
        private const val PARAM_DELAYED = "delayed"

        private var networkClient: StripeNetworkClient = DefaultStripeNetworkClient()
        private var storage: (Context) -> AnalyticsRequestStorage = {
            RealAnalyticsRequestStorage(it.applicationContext)
        }

        fun createInputData(id: String): Data {
            return workDataOf(DataKey to id)
        }

        @VisibleForTesting
        fun setNetworkClient(networkClient: StripeNetworkClient) {
            this.networkClient = networkClient
        }

        @VisibleForTesting
        fun setStorage(storage: AnalyticsRequestStorage) {
            this.storage = { storage }
        }
    }
}

private val Throwable.shouldRetry: Boolean
    get() = this !is InvalidRequestException
