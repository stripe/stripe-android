package com.stripe.android.core.networking

import android.content.Context
import androidx.annotation.RestrictTo
import androidx.work.Constraints
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.await
import com.stripe.android.core.utils.IsWorkManagerAvailable

@RestrictTo(RestrictTo.Scope.LIBRARY_GROUP)
interface AnalyticsRequestBackgroundEnqueuer {
    suspend fun enqueue(request: AnalyticsRequest): Boolean
}

@RestrictTo(RestrictTo.Scope.LIBRARY_GROUP)
class RealAnalyticsRequestBackgroundEnqueuer(
    private val context: Context,
    private val isWorkManagerAvailable: IsWorkManagerAvailable,
    private val storage: AnalyticsRequestStorage,
) : AnalyticsRequestBackgroundEnqueuer {
    override suspend fun enqueue(request: AnalyticsRequest): Boolean {
        if (!isWorkManagerAvailable()) return false

        val workManager = WorkManager.getInstance(context)
        val id = storage.store(request)
        val inputData = SendAnalyticsRequestWorker.createInputData(id)

        val constraints = Constraints.Builder()
            .setRequiredNetworkType(NetworkType.CONNECTED)
            .build()

        val workRequest = OneTimeWorkRequestBuilder<SendAnalyticsRequestWorker>()
            .addTag(SendAnalyticsRequestWorker.TAG)
            .setInputData(inputData)
            .setConstraints(constraints)
            .build()

        return runCatching { workManager.enqueue(workRequest).await() }.isSuccess
    }
}
