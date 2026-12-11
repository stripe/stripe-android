package com.stripe.android.stripecardscan.cardscan

import androidx.test.core.app.ApplicationProvider
import com.google.common.truth.Truth.assertThat
import com.stripe.android.core.networking.LegacyAnalyticsRequestFactory
import com.stripe.android.core.utils.DefaultDurationProvider
import com.stripe.android.core.utils.DurationProvider
import com.stripe.android.stripecardscan.scanui.CancellationReason
import com.stripe.android.testing.FakeAnalyticsRequestExecutor
import kotlinx.coroutines.test.runTest
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.shadows.ShadowSystemClock
import java.util.concurrent.TimeUnit

@RunWith(RobolectricTestRunner::class)
internal class DefaultCardScanEventsReporterTest {

    @Test
    fun testScanStarted() = runScenario { defaultCardScanEventsReporter, fakeAnalyticsRequestExecutor ->
        defaultCardScanEventsReporter.scanStarted()

        val loggedParams = fakeAnalyticsRequestExecutor.awaitEvent("cardscan_scan_started")
        assertThat(loggedParams["elements_session_id"]).isEqualTo(ELEMENTS_SESSION_ID)
    }

    @Test
    fun testScanSucceeded() = runScenario { defaultCardScanEventsReporter, fakeAnalyticsRequestExecutor ->
        defaultCardScanEventsReporter.scanStarted()
        ShadowSystemClock.advanceBy(15, TimeUnit.SECONDS)

        defaultCardScanEventsReporter.scanSucceeded()

        fakeAnalyticsRequestExecutor.awaitEvent("cardscan_scan_started")
        val loggedParams = fakeAnalyticsRequestExecutor.awaitEvent("cardscan_success")
        assertThat(loggedParams["duration"]).isEqualTo(15f)
        assertThat(loggedParams["elements_session_id"]).isEqualTo(ELEMENTS_SESSION_ID)
    }

    @Test
    fun testScanFailed() = runScenario { defaultCardScanEventsReporter, fakeAnalyticsRequestExecutor ->
        defaultCardScanEventsReporter.scanStarted()
        ShadowSystemClock.advanceBy(11, TimeUnit.SECONDS)

        defaultCardScanEventsReporter.scanFailed(Throwable("oops"))

        fakeAnalyticsRequestExecutor.awaitEvent("cardscan_scan_started")
        val loggedParams = fakeAnalyticsRequestExecutor.awaitEvent("cardscan_failed")
        assertThat(loggedParams["duration"]).isEqualTo(11f)
        assertThat(loggedParams["error_message"]).isEqualTo("unknown")
        assertThat(loggedParams["elements_session_id"]).isEqualTo(ELEMENTS_SESSION_ID)
    }

    @Test
    fun testScanCancelledOnBackPressed() = runScenario { defaultCardScanEventsReporter, fakeAnalyticsRequestExecutor ->
        defaultCardScanEventsReporter.scanStarted()
        ShadowSystemClock.advanceBy(4, TimeUnit.SECONDS)

        defaultCardScanEventsReporter.scanCancelled(CancellationReason.Back)

        fakeAnalyticsRequestExecutor.awaitEvent("cardscan_scan_started")
        val loggedParams = fakeAnalyticsRequestExecutor.awaitEvent("cardscan_cancel")
        assertThat(loggedParams["duration"]).isEqualTo(4f)
        assertThat(loggedParams["cancellation_reason"]).isEqualTo("back")
        assertThat(loggedParams["elements_session_id"]).isEqualTo(ELEMENTS_SESSION_ID)
    }

    @Test
    fun testScanCancelledOnCameraPermissionDenied() =
        runScenario { defaultCardScanEventsReporter, fakeAnalyticsRequestExecutor ->
            defaultCardScanEventsReporter.scanCancelled(CancellationReason.CameraPermissionDenied)

            val loggedParams = fakeAnalyticsRequestExecutor.awaitEvent("cardscan_cancel")
            assertThat(loggedParams["cancellation_reason"])
                .isEqualTo("camera_permission_denied")
        }

    @Test
    fun testScanCancelledOnClosed() = runScenario { defaultCardScanEventsReporter, fakeAnalyticsRequestExecutor ->
        defaultCardScanEventsReporter.scanCancelled(CancellationReason.Closed)

        val loggedParams = fakeAnalyticsRequestExecutor.awaitEvent("cardscan_cancel")
        assertThat(loggedParams["cancellation_reason"])
            .isEqualTo("closed")
    }

    @Test
    fun testScanCancelledOnUserCannotScan() =
        runScenario { defaultCardScanEventsReporter, fakeAnalyticsRequestExecutor ->
            defaultCardScanEventsReporter.scanCancelled(CancellationReason.UserCannotScan)

            val loggedParams = fakeAnalyticsRequestExecutor.awaitEvent("cardscan_cancel")
            assertThat(loggedParams["cancellation_reason"])
                .isEqualTo("user_cannot_scan")
        }

    @Test
    fun testMlKitFoundPanSentOncePerSession() =
        runScenario { defaultCardScanEventsReporter, fakeAnalyticsRequestExecutor ->
        defaultCardScanEventsReporter.scanStarted()
        ShadowSystemClock.advanceBy(2, TimeUnit.SECONDS)

        defaultCardScanEventsReporter.scanMlKitFoundPan()
        defaultCardScanEventsReporter.scanMlKitFoundPan()

        fakeAnalyticsRequestExecutor.awaitEvent("cardscan_scan_started")
        val loggedParams = fakeAnalyticsRequestExecutor.awaitEvent("cardscan_mlkit_found_pan")
        assertThat(loggedParams["duration"]).isEqualTo(2f)
        assertThat(loggedParams["elements_session_id"]).isEqualTo(ELEMENTS_SESSION_ID)
    }

    @Test
    fun testMlKitFoundExpSentOncePerSession() =
        runScenario { defaultCardScanEventsReporter, fakeAnalyticsRequestExecutor ->
        defaultCardScanEventsReporter.scanStarted()
        ShadowSystemClock.advanceBy(3, TimeUnit.SECONDS)

        defaultCardScanEventsReporter.scanMlKitFoundExp()
        defaultCardScanEventsReporter.scanMlKitFoundExp()

        fakeAnalyticsRequestExecutor.awaitEvent("cardscan_scan_started")
        val loggedParams = fakeAnalyticsRequestExecutor.awaitEvent("cardscan_mlkit_found_exp")
        assertThat(loggedParams["duration"]).isEqualTo(3f)
        assertThat(loggedParams["elements_session_id"]).isEqualTo(ELEMENTS_SESSION_ID)
    }

    @Test
    fun testDarkniteFoundPanSentOncePerSession() =
        runScenario { defaultCardScanEventsReporter, fakeAnalyticsRequestExecutor ->
        defaultCardScanEventsReporter.scanStarted()
        ShadowSystemClock.advanceBy(4, TimeUnit.SECONDS)

        defaultCardScanEventsReporter.scanDarkniteFoundPan()
        defaultCardScanEventsReporter.scanDarkniteFoundPan()

        fakeAnalyticsRequestExecutor.awaitEvent("cardscan_scan_started")
        val loggedParams = fakeAnalyticsRequestExecutor.awaitEvent("cardscan_darknite_found_pan")
        assertThat(loggedParams["duration"]).isEqualTo(4f)
        assertThat(loggedParams["elements_session_id"]).isEqualTo(ELEMENTS_SESSION_ID)
    }

    @Test
    fun testModelsDisagreeSentOncePerSession() =
        runScenario { defaultCardScanEventsReporter, fakeAnalyticsRequestExecutor ->
        defaultCardScanEventsReporter.scanStarted()
        ShadowSystemClock.advanceBy(5, TimeUnit.SECONDS)

        defaultCardScanEventsReporter.scanModelsDisagree()
        defaultCardScanEventsReporter.scanModelsDisagree()

        fakeAnalyticsRequestExecutor.awaitEvent("cardscan_scan_started")
        val loggedParams = fakeAnalyticsRequestExecutor.awaitEvent("cardscan_models_disagree")
        assertThat(loggedParams["duration"]).isEqualTo(5f)
        assertThat(loggedParams["elements_session_id"]).isEqualTo(ELEMENTS_SESSION_ID)
    }

    @Test
    fun testMilestonesDoNotEmitWithoutActiveSession() =
        runScenario { defaultCardScanEventsReporter, fakeAnalyticsRequestExecutor ->
        defaultCardScanEventsReporter.scanMlKitFoundPan()
        defaultCardScanEventsReporter.scanMlKitFoundExp()
        defaultCardScanEventsReporter.scanDarkniteFoundPan()
        defaultCardScanEventsReporter.scanModelsDisagree()

        fakeAnalyticsRequestExecutor.requestTurbine.expectNoEvents()
    }

    private fun runScenario(
        testBlock: suspend (DefaultCardScanEventsReporter, FakeAnalyticsRequestExecutor) -> Unit
    ) = runTest {
        val analyticsRequestExecutor = FakeAnalyticsRequestExecutor()
        val durationProvider = DefaultDurationProvider.instance
        // Clear any leftover state from prior tests sharing the singleton.
        durationProvider.end(DurationProvider.Key.CardScan)
        val eventsReporter = DefaultCardScanEventsReporter(
            analyticsRequestExecutor = analyticsRequestExecutor,
            analyticsRequestFactory = LegacyAnalyticsRequestFactory(
                context = ApplicationProvider.getApplicationContext(),
                publishableKeyProvider = { "" },
                networkTypeProvider = { "" },
                pluginTypeProvider = { null }
            ),
            durationProvider = durationProvider,
            cardScanConfiguration = CardScanConfiguration(ELEMENTS_SESSION_ID)
        )

        testBlock(eventsReporter, analyticsRequestExecutor)

        analyticsRequestExecutor.validate()
    }

    companion object {
        private const val ELEMENTS_SESSION_ID = "elements_session_id"
    }
}
