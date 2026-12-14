package com.stripe.android.identity.camera

import com.google.common.truth.Truth.assertThat
import com.stripe.android.camera.framework.AggregateResultListener
import com.stripe.android.identity.SUCCESS_VERIFICATION_PAGE_REQUIRE_LIVE_CAPTURE
import com.stripe.android.identity.states.IDDetectorTransitioner
import com.stripe.android.identity.states.IdentityScanState.ScanType
import org.junit.Test
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds
import kotlin.time.TimeSource

internal class IdentityAggregatorTest {
    @Test
    fun `back scan times out after the back autocapture timeout`() {
        assertTimeout(ScanType.DOC_BACK, autocaptureTimeoutBack = 5000, expected = 5.seconds)
    }

    @Test
    fun `back scan times out after the autocapture timeout when the back timeout is absent`() {
        assertTimeout(ScanType.DOC_BACK, autocaptureTimeoutBack = null, expected = 10.seconds)
    }

    @Test
    fun `front scan ignores the back autocapture timeout`() {
        assertTimeout(ScanType.DOC_FRONT, autocaptureTimeoutBack = 5000, expected = 10.seconds)
    }

    private fun assertTimeout(scanType: ScanType, autocaptureTimeoutBack: Int?, expected: Duration) {
        val verificationPage = SUCCESS_VERIFICATION_PAGE_REQUIRE_LIVE_CAPTURE.let {
            it.copy(
                documentCapture = it.documentCapture.copy(
                    autocaptureTimeout = 10_000,
                    autocaptureTimeoutBack = autocaptureTimeoutBack
                )
            )
        }

        val aggregator = IdentityAggregator(scanType, UnexpectedResultListener, verificationPage)

        val transitioner = aggregator.state.transitioner as IDDetectorTransitioner
        val remaining = transitioner.timeoutAt - TimeSource.Monotonic.markNow()
        assertThat(remaining).isAtMost(expected)
        assertThat(remaining).isGreaterThan(expected - 1.seconds)
    }

    private object UnexpectedResultListener :
        AggregateResultListener<IdentityAggregator.InterimResult, IdentityAggregator.FinalResult> {
        override suspend fun onResult(result: IdentityAggregator.FinalResult) = error("Unexpected result")
        override suspend fun onInterimResult(result: IdentityAggregator.InterimResult) = error("Unexpected result")
        override suspend fun onReset() = error("Unexpected reset")
    }
}
