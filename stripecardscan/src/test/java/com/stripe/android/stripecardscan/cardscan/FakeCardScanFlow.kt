package com.stripe.android.stripecardscan.cardscan

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Rect
import androidx.lifecycle.LifecycleOwner
import app.cash.turbine.Turbine
import com.stripe.android.camera.CameraPreviewImage
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.Flow

internal class FakeCardScanFlow : CardScanFlow {
    val listeners = Turbine<CardScanFlow.Listener>()
    val starts = Turbine<Flow<CameraPreviewImage<Bitmap>>>()
    val cancellations = Turbine<Unit>()

    val factory = CardScanFlow.Factory { _, _, listener ->
        listeners.add(listener)
        this
    }

    override fun startFlow(
        context: Context,
        imageStream: Flow<CameraPreviewImage<Bitmap>>,
        viewFinder: Rect,
        lifecycleOwner: LifecycleOwner,
        coroutineScope: CoroutineScope,
        parameters: Unit?,
        errorHandler: (Exception) -> Unit,
    ) {
        starts.add(imageStream)
    }

    override fun cancelFlow() {
        cancellations.add(Unit)
    }

    fun ensureAllEventsConsumed() {
        listeners.ensureAllEventsConsumed()
        starts.ensureAllEventsConsumed()
        cancellations.ensureAllEventsConsumed()
    }
}
