package com.stripe.android.identity.camera

import android.graphics.Bitmap
import android.graphics.Rect
import com.google.common.truth.Truth.assertThat
import com.stripe.android.camera.CameraPreviewImage
import com.stripe.android.camera.framework.AggregateResultListener
import com.stripe.android.identity.SUCCESS_VERIFICATION_PAGE_REQUIRE_LIVE_CAPTURE
import com.stripe.android.identity.SUCCESS_VERIFICATION_PAGE_REQUIRE_SELFIE_LIVE_CAPTURE
import com.stripe.android.identity.ml.AnalyzerInput
import com.stripe.android.identity.ml.BoundingBox
import com.stripe.android.identity.ml.Category
import com.stripe.android.identity.ml.IDDetectorOutput
import com.stripe.android.identity.states.IDDetectorTransitioner
import com.stripe.android.identity.states.IdentityScanState
import com.stripe.android.identity.states.IdentityScanState.ScanType
import kotlinx.coroutines.test.runTest
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import kotlin.time.Duration.Companion.seconds
import kotlin.time.TimeSource

@RunWith(RobolectricTestRunner::class)
internal class IdentityAggregatorTest {

    @Test
    fun `document frames that do not become the best frame are recycled`() = runScenario {
        val first = frame()
        val found = frame()
        val notBetter = frame()

        aggregator.aggregateResult(first, output(blurScore = 0.5f))
        aggregator.aggregateResult(found, output(blurScore = 0.5f))
        aggregator.aggregateResult(frame(), output(blurScore = 0.5f))
        aggregator.aggregateResult(notBetter, output(blurScore = 0.1f))

        assertThat(first.isRecycled()).isTrue()
        assertThat(found.isRecycled()).isTrue()
        assertThat(notBetter.isRecycled()).isTrue()
    }

    @Test
    fun `the best document frame is kept until a better frame replaces it`() = runScenario {
        val good = frame()
        val better = frame()
        aggregator.aggregateResult(frame(), output(blurScore = 0.5f))
        aggregator.aggregateResult(frame(), output(blurScore = 0.5f))

        aggregator.aggregateResult(good, output(blurScore = 0.5f))
        assertThat(good.isRecycled()).isFalse()

        aggregator.aggregateResult(better, output(blurScore = 0.9f))
        assertThat(good.isRecycled()).isTrue()
        assertThat(better.isRecycled()).isFalse()
        assertThat(transitioner.getBestFrameBitmap()).isSameInstanceAs(better.cameraPreviewImage.image)
    }

    @Test
    fun `the final document frame and the best frame are not recycled`() = runScenario {
        val best = frame()
        val last = frame()
        aggregator.aggregateResult(frame(), output(blurScore = 0.5f))
        aggregator.aggregateResult(frame(), output(blurScore = 0.5f))
        aggregator.aggregateResult(best, output(blurScore = 0.5f))
        transitioner.timeoutAt = TimeSource.Monotonic.markNow() - 1.seconds

        val (_, finalResult) = aggregator.aggregateResult(last, output(blurScore = 0.5f))

        assertThat(finalResult?.identityState).isInstanceOf(IdentityScanState.TimeOut::class.java)
        assertThat(last.isRecycled()).isFalse()
        assertThat(best.isRecycled()).isFalse()
    }

    @Test
    fun `selfie frames are not recycled`() = runTest {
        val aggregator = IdentityAggregator(
            ScanType.SELFIE,
            NoOpResultListener,
            SUCCESS_VERIFICATION_PAGE_REQUIRE_SELFIE_LIVE_CAPTURE
        )
        val first = frame()

        aggregator.aggregateResult(first, output(blurScore = 0.5f))

        assertThat(first.isRecycled()).isFalse()
    }

    private fun frame() = AnalyzerInput(
        CameraPreviewImage(Bitmap.createBitmap(4, 4, Bitmap.Config.ARGB_8888), Rect()),
        Rect()
    )

    private fun AnalyzerInput.isRecycled() = cameraPreviewImage.image.isRecycled

    // A centered, well-sized front of an ID, so the frame is a best-frame candidate.
    private fun output(blurScore: Float) = IDDetectorOutput(
        boundingBox = BoundingBox(0.2f, 0.2f, 0.6f, 0.6f),
        category = Category.ID_FRONT,
        resultScore = 0.9f,
        allScores = listOf(),
        blurScore = blurScore,
    )

    private fun runScenario(block: suspend Scenario.() -> Unit) = runTest {
        val aggregator = IdentityAggregator(
            ScanType.DOC_FRONT,
            NoOpResultListener,
            SUCCESS_VERIFICATION_PAGE_REQUIRE_LIVE_CAPTURE
        )
        Scenario(
            aggregator = aggregator,
            transitioner = aggregator.state.transitioner as IDDetectorTransitioner,
        ).block()
    }

    private data class Scenario(
        val aggregator: IdentityAggregator,
        val transitioner: IDDetectorTransitioner,
    )

    private object NoOpResultListener :
        AggregateResultListener<IdentityAggregator.InterimResult, IdentityAggregator.FinalResult> {
        override suspend fun onResult(result: IdentityAggregator.FinalResult) = Unit
        override suspend fun onInterimResult(result: IdentityAggregator.InterimResult) = Unit
        override suspend fun onReset() = Unit
    }
}
