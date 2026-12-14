package com.stripe.android.core.networking

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import androidx.work.Data
import androidx.work.ListenableWorker
import androidx.work.testing.TestListenableWorkerBuilder
import com.google.common.truth.Truth.assertThat
import com.stripe.android.core.exception.APIConnectionException
import com.stripe.android.core.exception.InvalidRequestException
import com.stripe.android.core.utils.FakeAnalyticsRequestStorage
import com.stripe.android.core.utils.FakeStripeNetworkClient
import kotlinx.coroutines.test.runTest
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
internal class SendAnalyticsRequestWorkerTest {

    private val application = ApplicationProvider.getApplicationContext<Application>()

    @Test
    fun `Returns success upon successful network response`() = runTest {
        runWorkerTest(
            executeRequest = { StripeResponse(200, body = null) },
            expectedResult = ListenableWorker.Result.success(),
        )
    }

    @Test
    fun `Returns retry upon retryable network response`() = runTest {
        runWorkerTest(
            executeRequest = { throw APIConnectionException() },
            expectedResult = ListenableWorker.Result.retry(),
        )
    }

    @Test
    fun `Returns failure upon network response that can't be retried`() = runTest {
        runWorkerTest(
            executeRequest = { throw InvalidRequestException() },
            expectedResult = ListenableWorker.Result.failure(),
        )
    }

    @Test
    fun `Returns failure upon exceeding max attempts`() = runTest {
        runWorkerTest(
            executeRequest = { throw APIConnectionException() },
            expectedResult = ListenableWorker.Result.failure(),
            currentRunAttempt = 4,
        )
    }

    @Test
    fun `Keeps the stored request after a retry and deletes it once delivered`() = runTest {
        var attempts = 0
        SendAnalyticsRequestWorker.setNetworkClient(
            FakeStripeNetworkClient(
                executeRequest = {
                    attempts++
                    if (attempts == 1) throw APIConnectionException()
                    StripeResponse(200, body = null)
                }
            )
        )

        val storage = RealAnalyticsRequestStorage(application)
        SendAnalyticsRequestWorker.setStorage(storage)

        val id = storage.store(mockAnalyticsRequest())
        val input = SendAnalyticsRequestWorker.createInputData(id)

        val firstResult = buildWorker(input, runAttemptCount = 0).doWork()
        assertThat(firstResult).isEqualTo(ListenableWorker.Result.retry())
        assertThat(storage.retrieve(id)).isNotNull()

        val secondResult = buildWorker(input, runAttemptCount = 1).doWork()
        assertThat(secondResult).isEqualTo(ListenableWorker.Result.success())
        assertThat(attempts).isEqualTo(2)
        assertThat(storage.retrieve(id)).isNull()
    }

    @Test
    fun `Deletes the stored request after success`() = runTest {
        val storage = runWorkerTest(
            executeRequest = { StripeResponse(200, body = null) },
            expectedResult = ListenableWorker.Result.success(),
        )
        assertThat(storage.isEmpty()).isTrue()
    }

    private fun buildWorker(input: Data, runAttemptCount: Int) =
        TestListenableWorkerBuilder<SendAnalyticsRequestWorker>(application)
            .setInputData(input)
            .setRunAttemptCount(runAttemptCount)
            .build()

    private suspend fun runWorkerTest(
        executeRequest: () -> StripeResponse<String>,
        expectedResult: ListenableWorker.Result,
        currentRunAttempt: Int = 0,
    ): FakeAnalyticsRequestStorage {
        val networkClient = FakeStripeNetworkClient(executeRequest = executeRequest)
        SendAnalyticsRequestWorker.setNetworkClient(networkClient)

        val storage = FakeAnalyticsRequestStorage()
        SendAnalyticsRequestWorker.setStorage(storage)

        val request = mockAnalyticsRequest()
        val id = storage.store(request)
        val input = SendAnalyticsRequestWorker.createInputData(id)

        val worker = TestListenableWorkerBuilder<SendAnalyticsRequestWorker>(application)
            .setInputData(input)
            .setRunAttemptCount(currentRunAttempt)
            .build()

        val result = worker.doWork()
        assertThat(result).isEqualTo(expectedResult)
        return storage
    }

    private fun mockAnalyticsRequest(): AnalyticsRequestV2 {
        return AnalyticsRequestV2.create(
            eventName = "event_name",
            clientId = "123",
            origin = "origin",
            params = emptyMap<String, String>(),
        )
    }
}
