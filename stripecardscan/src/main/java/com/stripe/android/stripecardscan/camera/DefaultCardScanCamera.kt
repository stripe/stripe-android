package com.stripe.android.stripecardscan.camera

import android.app.Activity
import android.graphics.PointF
import android.util.Size
import android.view.ViewGroup
import androidx.lifecycle.LifecycleOwner
import com.stripe.android.camera.CameraErrorListener

internal class DefaultCardScanCamera(
    activity: Activity,
    preview: ViewGroup,
    minimumResolution: Size,
    errorListener: CameraErrorListener,
) : CardScanCamera {
    private val adapter = getScanCameraAdapter(activity, preview, minimumResolution, errorListener)

    override fun bindToLifecycle(owner: LifecycleOwner) = adapter.bindToLifecycle(owner)
    override fun unbindFromLifecycle(owner: LifecycleOwner) = adapter.unbindFromLifecycle(owner)
    override fun isBoundToLifecycle() = adapter.isBoundToLifecycle()
    override fun withFlashSupport(onSupport: (Boolean) -> Unit) = adapter.withFlashSupport(onSupport)
    override fun withSupportsMultipleCameras(onSupport: (Boolean) -> Unit) =
        adapter.withSupportsMultipleCameras(onSupport)
    override fun setTorchState(on: Boolean) = adapter.setTorchState(on)
    override fun isTorchOn() = adapter.isTorchOn()
    override fun changeCamera() = adapter.changeCamera()
    override fun setFocus(point: PointF) = adapter.setFocus(point)
    override fun getImageStream() = adapter.getImageStream()
}
