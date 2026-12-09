package com.stripe.android.identity.camera

import android.graphics.Bitmap
import com.stripe.android.camera.framework.AggregateResultListener
import com.stripe.android.camera.framework.ResultAggregator
import com.stripe.android.identity.ml.AnalyzerInput
import com.stripe.android.identity.ml.AnalyzerOutput
import com.stripe.android.identity.networking.models.VerificationPage
import com.stripe.android.identity.networking.models.VerificationPage.Companion.enable3DFaceCapture
import com.stripe.android.identity.states.FaceDetectorTransitioner
import com.stripe.android.identity.states.IDDetectorTransitioner
import com.stripe.android.identity.states.IdentityScanState
import com.stripe.android.identity.states.IdentityScanStateTransitioner
import kotlin.time.Duration.Companion.milliseconds

/**
 * [ResultAggregator] for Identity.
 *
 * Initialize the [IdentityScanState.Initial] state with corresponding
 * [IdentityScanStateTransitioner] based on [IdentityScanState.ScanType].
 */
internal class IdentityAggregator(
    identityScanType: IdentityScanState.ScanType,
    aggregateResultListener: AggregateResultListener<InterimResult, FinalResult>,
    verificationPage: VerificationPage
) : ResultAggregator<
    AnalyzerInput,
    IdentityScanState,
    AnalyzerOutput,
    IdentityAggregator.InterimResult,
    IdentityAggregator.FinalResult
    >(
    aggregateResultListener,
    IdentityScanState.Initial(
        type = identityScanType,
        transitioner =
        if (identityScanType == IdentityScanState.ScanType.SELFIE) {
            FaceDetectorTransitioner(
                requireNotNull(verificationPage.selfieCapture) {
                    "Failed to initialize FaceDetectorTransitioner - " +
                        "verificationPage.selfieCapture is null."
                },
                enable3DFaceCapture = verificationPage.enable3DFaceCapture()
            )
        } else {
            IDDetectorTransitioner(
                timeout = verificationPage.documentCapture.autocaptureTimeout.milliseconds,
                iouThreshold = verificationPage.documentCapture.motionBlurMinIou,
                blurThreshold = verificationPage.documentCapture.blurThreshold
                    ?: IDDetectorTransitioner.DEFAULT_BLUR_THRESHOLD
            )
        }
    )
) {
    private var isFirstResultReceived = false

    internal data class InterimResult(
        val identityState: IdentityScanState
    )

    internal data class FinalResult(
        val frame: AnalyzerInput,
        val result: AnalyzerOutput,
        val identityState: IdentityScanState
    )

    override suspend fun aggregateResult(
        frame: AnalyzerInput,
        result: AnalyzerOutput
    ): Pair<InterimResult, FinalResult?> {
        if (isFirstResultReceived) {
            val previousState = state
            val previousBestFrame = bestFrame()
            state = previousState.consumeTransition(frame, result)
            val interimResult = InterimResult(state)
            return interimResult to
                if (state.isFinal) {
                    FinalResult(
                        frame,
                        result,
                        state
                    )
                } else {
                    recycleFramesNotKept(frame.cameraPreviewImage.image, previousBestFrame)
                    null
                }
        } else {
            // If this is the very first result, don't transition state and post InterimResult with
            // current state(IdentityScanState.Initial).
            // This makes sure the receiver always receives IdentityScanState.Initial as the first
            // callback.
            isFirstResultReceived = true
            recycleFramesNotKept(frame.cameraPreviewImage.image, previousBestFrame = null)
            return InterimResult(state) to null
        }
    }

    private fun bestFrame() = (state.transitioner as? IDDetectorTransitioner)?.getBestFrameBitmap()

    /**
     * A document scan only keeps its best frame and its final one, so free the pixels of every
     * other frame now: they are full-size bitmaps arriving many times a second, and leaving them to
     * the garbage collector makes memory spike.
     */
    private fun recycleFramesNotKept(frame: Bitmap, previousBestFrame: Bitmap?) {
        if (state.transitioner !is IDDetectorTransitioner) return
        val bestFrame = bestFrame()
        if (frame !== bestFrame) {
            frame.recycle()
        }
        if (previousBestFrame != null && previousBestFrame !== bestFrame) {
            previousBestFrame.recycle()
        }
    }
}
