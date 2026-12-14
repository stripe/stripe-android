package com.stripe.android.core.networking

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import androidx.work.WorkInfo
import androidx.work.WorkManager
import androidx.work.testing.WorkManagerTestInitHelper
import com.google.common.truth.Truth.assertThat
import com.stripe.android.core.Logger
import com.stripe.android.core.exception.APIConnectionException
import com.stripe.android.core.networking.DefaultAnalyticsRequestExecutor.Companion.FIELD_EVENT
import com.stripe.android.core.utils.FakeAnalyticsRequestStorage
import com.stripe.android.core.utils.FakeStripeNetworkClient
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withContext
import org.junit.runner.RunWith
import org.mockito.kotlin.any
import org.mockito.kotlin.eq
import org.mockito.kotlin.mock
import org.mockito.kotlin.same
import org.mockito.kotlin.verify
import org.mockito.kotlin.whenever
import org.robolectric.RobolectricTestRunner
import kotlin.test.BeforeTest
import kotlin.test.Test

@ExperimentalCoroutinesApi
@RunWith(RobolectricTestRunner::class)
class AnalyticsRequestExecutorTest {
    private val application = ApplicationProvider.getApplicationContext<Application>()
    private val logger: Logger = mock()
    private val testScope = CoroutineScope(UnconfinedTestDispatcher())
    private val stripeNetworkClient: StripeNetworkClient = mock()

    private val analyticsRequestExecutor = DefaultAnalyticsRequestExecutor(
        networkClient = stripeNetworkClient,
        logger = logger,
        enqueuer = null,
        scope = testScope,
    )

    private val analyticsRequest = LegacyAnalyticsRequest(TEST_EVENT, mapOf(FIELD_EVENT to TEST_EVENT), emptyMap())

    @BeforeTest
    fun before() {
        WorkManagerTestInitHelper.initializeTestWorkManager(application)
    }

    @Test
    fun `executeAsync should log and delegate to stripeNetworkClient`() =
        runTest {
            analyticsRequestExecutor.executeAsync(analyticsRequest)

            verify(logger).info(
                "Event: $TEST_EVENT"
            )
            verify(stripeNetworkClient).executeRequest(same(analyticsRequest))
        }

    @Test
    fun `executeAsync should log error when stripeNetworkClient fails`() =
        runTest {
            val expectedException = APIConnectionException("something went wrong")
            whenever(stripeNetworkClient.executeRequest(any())).thenThrow(expectedException)
            analyticsRequestExecutor.executeAsync(analyticsRequest)

            verify(logger).info(
                "Event: $TEST_EVENT"
            )
            verify(stripeNetworkClient).executeRequest(same(analyticsRequest))
            verify(logger).error(
                eq("Exception while making analytics request"),
                same(expectedException)
            )
        }

    @Test
    fun `Enqueues requests with WorkManager if it is available`() = runTest {
        val networkClient = FakeStripeNetworkClient()
        val storage = FakeAnalyticsRequestStorage()

        val executor = DefaultAnalyticsRequestExecutor(
            networkClient = networkClient,
            logger = Logger.noop(),
            enqueuer = RealAnalyticsRequestBackgroundEnqueuer(
                context = application,
                isWorkManagerAvailable = { true },
                storage = storage,
            ),
            scope = testScope,
        )

        executor.executeAsync(mockAnalyticsRequestV2())

        val work = findWork()
        assertThat(work?.state).isEqualTo(WorkInfo.State.ENQUEUED)

        assertThat(networkClient.executeRequestCalled).isFalse()
    }

    @Test
    fun `Executes requests directly if WorkManager isn't available`() = runTest {
        val networkClient = FakeStripeNetworkClient()
        val storage = FakeAnalyticsRequestStorage()

        val executor = DefaultAnalyticsRequestExecutor(
            networkClient = networkClient,
            logger = Logger.noop(),
            enqueuer = RealAnalyticsRequestBackgroundEnqueuer(
                context = application,
                isWorkManagerAvailable = { false },
                storage = storage,
            ),
            scope = testScope,
        )

        executor.executeAsync(mockAnalyticsRequestV2())

        assertThat(networkClient.executeRequestCalled).isTrue()
    }

    private fun mockAnalyticsRequestV2(): AnalyticsRequestV2 {
        return AnalyticsRequestV2.create(
            eventName = "event_name",
            clientId = "123",
            origin = "origin",
            params = emptyMap<String, String>(),
        )
    }

    private suspend fun findWork(): WorkInfo? {
        val workManager = WorkManager.getInstance(application)
        val tag = SendAnalyticsRequestWorker.TAG

        return withContext(Dispatchers.IO) {
            workManager.getWorkInfosByTag(tag).get().singleOrNull()
        }
    }

    private companion object {
        const val TEST_EVENT = "TEST_EVENT"
    }
}
