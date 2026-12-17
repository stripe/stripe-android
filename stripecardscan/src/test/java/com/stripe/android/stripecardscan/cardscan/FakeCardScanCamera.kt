package com.stripe.android.stripecardscan.cardscan

import android.graphics.Bitmap
import android.graphics.PointF
import androidx.lifecycle.LifecycleOwner
import app.cash.turbine.Turbine
import com.stripe.android.camera.CameraPreviewImage
import com.stripe.android.stripecardscan.camera.CardScanCamera
import kotlinx.coroutines.flow.emptyFlow

internal class FakeCardScanCamera : CardScanCamera {
    val factory = CardScanCamera.Factory { _, _, _, _ -> this }
    val frames = emptyFlow<CameraPreviewImage<Bitmap>>()
    val unbindings = Turbine<LifecycleOwner>()
    val bindings = Turbine<LifecycleOwner>()
    val torchChanges = Turbine<Boolean>()
    val cameraChanges = Turbine<Unit>()
    val focusPoints = Turbine<PointF>()
    private var owner: LifecycleOwner? = null
    private var torchOn = false

    override fun bindToLifecycle(owner: LifecycleOwner) {
        this.owner = owner
        bindings.add(owner)
    }

    override fun unbindFromLifecycle(owner: LifecycleOwner) {
        check(this.owner == owner)
        this.owner = null
        unbindings.add(owner)
    }

    override fun isBoundToLifecycle() = owner != null
    override fun getImageStream() = frames
    override fun withFlashSupport(onSupport: (Boolean) -> Unit) = onSupport(true)
    override fun withSupportsMultipleCameras(onSupport: (Boolean) -> Unit) = onSupport(true)
    override fun isTorchOn() = torchOn

    override fun setTorchState(on: Boolean) {
        torchOn = on
        torchChanges.add(on)
    }

    override fun changeCamera() = cameraChanges.add(Unit)
    override fun setFocus(point: PointF) = focusPoints.add(point)

    fun ensureAllEventsConsumed() {
        bindings.ensureAllEventsConsumed()
        unbindings.ensureAllEventsConsumed()
        torchChanges.ensureAllEventsConsumed()
        cameraChanges.ensureAllEventsConsumed()
        focusPoints.ensureAllEventsConsumed()
    }
}
