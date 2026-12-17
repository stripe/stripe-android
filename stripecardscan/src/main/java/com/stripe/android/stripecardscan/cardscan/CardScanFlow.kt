package com.stripe.android.stripecardscan.cardscan

import android.graphics.Bitmap
import com.stripe.android.camera.CameraPreviewImage
import com.stripe.android.camera.framework.AggregateResultListener
import com.stripe.android.camera.framework.AnalyzerLoopErrorListener
import com.stripe.android.camera.scanui.ScanFlow
import com.stripe.android.stripecardscan.cardscan.result.MainLoopAggregator

internal interface CardScanFlow : ScanFlow<Unit?, CameraPreviewImage<Bitmap>> {
    interface Listener : AggregateResultListener<MainLoopAggregator.InterimResult, MainLoopAggregator.FinalResult>

    fun interface Factory {
        fun create(
            errorListener: AnalyzerLoopErrorListener,
            configuration: CardScanConfiguration,
            listener: Listener,
        ): CardScanFlow
    }
}
