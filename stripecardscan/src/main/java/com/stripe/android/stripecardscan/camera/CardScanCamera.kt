package com.stripe.android.stripecardscan.camera

import android.app.Activity
import android.graphics.Bitmap
import android.graphics.PointF
import android.util.Size
import android.view.ViewGroup
import androidx.lifecycle.LifecycleOwner
import com.stripe.android.camera.CameraErrorListener
import com.stripe.android.camera.CameraPreviewImage
import kotlinx.coroutines.flow.Flow

internal interface CardScanCamera {
    fun bindToLifecycle(owner: LifecycleOwner)
    fun unbindFromLifecycle(owner: LifecycleOwner)
    fun isBoundToLifecycle(): Boolean
    fun withFlashSupport(onSupport: (Boolean) -> Unit)
    fun withSupportsMultipleCameras(onSupport: (Boolean) -> Unit)
    fun setTorchState(on: Boolean)
    fun isTorchOn(): Boolean
    fun changeCamera()
    fun setFocus(point: PointF)
    fun getImageStream(): Flow<CameraPreviewImage<Bitmap>>

    fun interface Factory {
        fun create(
            activity: Activity,
            preview: ViewGroup,
            minimumResolution: Size,
            errorListener: CameraErrorListener,
        ): CardScanCamera
    }
}
