package com.stripe.android.core.networking

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters

@Deprecated(
    "WorkManager persists the fully qualified class name of enqueued workers. Kept only for " +
        "work enqueued by earlier SDK versions. Use SendAnalyticsRequestWorker."
)
internal class SendAnalyticsRequestV2Worker(
    appContext: Context,
    params: WorkerParameters,
) : CoroutineWorker(appContext, params) {

    private val delegate = SendAnalyticsRequestWorker(appContext, params)

    override suspend fun doWork(): Result = delegate.doWork()
}
