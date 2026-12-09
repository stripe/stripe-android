package com.stripe.android.camera

import android.app.Activity
import android.content.Context
import android.graphics.Bitmap
import android.graphics.ImageFormat
import android.graphics.PointF
import android.graphics.Rect
import android.hardware.camera2.CameraCaptureSession
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.hardware.camera2.CaptureRequest
import android.hardware.camera2.CaptureResult
import android.hardware.camera2.TotalCaptureResult
import android.os.Build
import android.os.Handler
import android.util.DisplayMetrics
import android.util.Log
import android.util.Size
import android.view.ViewGroup
import androidx.annotation.RestrictTo
import androidx.camera.camera2.interop.Camera2CameraInfo
import androidx.camera.camera2.interop.Camera2Interop
import androidx.camera.core.Camera
import androidx.camera.core.CameraSelector
import androidx.camera.core.DisplayOrientedMeteringPointFactory
import androidx.camera.core.FocusMeteringAction
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageProxy
import androidx.camera.core.Preview
import androidx.camera.core.TorchState
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.core.content.ContextCompat
import androidx.lifecycle.LifecycleOwner
import com.stripe.android.camera.framework.exception.ImageTypeNotSupportedException
import com.stripe.android.camera.framework.image.NV21Image
import com.stripe.android.camera.framework.image.getRenderScript
import com.stripe.android.camera.framework.image.yuvPlanesToNV21
import com.stripe.android.camera.framework.util.NANOS_PER_MILLI
import com.stripe.android.camera.framework.util.mapArray
import com.stripe.android.camera.framework.util.mapToIntArray
import com.stripe.android.camera.framework.util.size
import com.stripe.android.camera.framework.util.toByteArray
import java.util.concurrent.Executor
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import kotlin.math.max
import kotlin.math.min

/**
 * Convert a resolution to a size on the screen based only on the display size.
 */
private fun Size.resolutionToSize(displaySize: Size) = when {
    displaySize.width >= displaySize.height -> Size(
        /* width */
        max(width, height),
        /* height */
        min(width, height),
    )
    else -> Size(
        /* width */
        min(width, height),
        /* height */
        max(width, height),
    )
}

/**
 * CameraAdaptor implementation with CameraX.
 */
@RestrictTo(RestrictTo.Scope.LIBRARY_GROUP)
class CameraXAdapter(
    private val activity: Activity,
    private val previewView: ViewGroup,
    private val minimumResolution: Size,
    private val cameraErrorListener: CameraErrorListener,
    private val startWithBackCamera: Boolean = true
) : CameraAdapter<CameraPreviewImage<Bitmap>>() {

    override val implementationName: String = "CameraX"

    private var lensFacing: Int = LENS_UNINITIALIZED

    private val mainThreadHandler = Handler(activity.mainLooper)

    private var preview: Preview? = null
    private var imageAnalyzer: ImageAnalysis? = null
    private var camera: Camera? = null

    // Looked up once per bound camera: it's a system call, and every analysis frame reads it.
    @Volatile
    private var cameraCharacteristics: CameraCharacteristics? = null

    private var previewImplementationMode = PreviewView.ImplementationMode.PERFORMANCE
    private val cameraProviderFuture = ProcessCameraProvider.getInstance(activity)
    private lateinit var lifecycleOwner: LifecycleOwner

    // latest camera metadata from analyzer frames
    private var latestExposureIso: Float? = null
    private var latestExposureDuration: Long? = null

    private val cameraListeners = mutableListOf<(Camera) -> Unit>()

    /** Blocking camera operations are performed using this executor */
    private lateinit var cameraExecutor: ExecutorService

    /** Reused for each frame, and only touched on [cameraExecutor]. */
    private var nv21Buffer = ByteArray(0)

    private val display by lazy {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            activity.display
        } else {
            null
        }
            ?: @Suppress("Deprecation")
            activity.windowManager.defaultDisplay
    }

    private val displayRotation by lazy { display.rotation }
    private val displayMetrics by lazy { DisplayMetrics().also { display.getRealMetrics(it) } }
    private val displaySize by lazy {
        Size(
            displayMetrics.widthPixels,
            displayMetrics.heightPixels
        )
    }

    private val previewTextureView by lazy {
        PreviewView(activity).apply {
            implementationMode = previewImplementationMode
        }
    }

    fun useCompatiblePreview() {
        previewImplementationMode = PreviewView.ImplementationMode.COMPATIBLE
    }

    override fun withFlashSupport(task: (Boolean) -> Unit) {
        withCamera { task(it.cameraInfo.hasFlashUnit()) }
    }

    override fun setTorchState(on: Boolean) {
        camera?.cameraControl?.enableTorch(on)
    }

    override fun isTorchOn(): Boolean =
        camera?.cameraInfo?.torchState?.value == TorchState.ON

    override fun withSupportsMultipleCameras(task: (Boolean) -> Unit) {
        withCameraProvider {
            task(hasBackCamera(it) && hasFrontCamera(it))
        }
    }

    @androidx.camera.camera2.interop.ExperimentalCamera2Interop
    override fun changeCamera() {
        withCameraProvider {
            lensFacing = when {
                lensFacing == CameraSelector.LENS_FACING_BACK && hasFrontCamera(it) -> CameraSelector.LENS_FACING_FRONT
                lensFacing == CameraSelector.LENS_FACING_FRONT && hasBackCamera(it) -> CameraSelector.LENS_FACING_BACK
                hasBackCamera(it) -> CameraSelector.LENS_FACING_BACK
                hasFrontCamera(it) -> CameraSelector.LENS_FACING_FRONT
                else -> CameraSelector.LENS_FACING_BACK
            }

            bindCameraUseCases(it)
        }
    }

    override fun getCurrentCamera(): Int = lensFacing

    /**
     * Get the camera lens model from the current camera.
     * Returns the device model with lens facing since individual camera lens models aren't directly exposed.
     */
    fun getCameraLensModel(): String? {
        return camera?.let {
            // Determine lens facing
            val facing = when (lensFacing) {
                CameraSelector.LENS_FACING_BACK -> "back"
                CameraSelector.LENS_FACING_FRONT -> "front"
                else -> "unknown"
            }
            // Return device model with lens facing
            // Format: "Manufacturer Model (facing)"
            "${Build.MANUFACTURER} ${Build.MODEL} ($facing)"
        }
    }

    fun getFocalLength(): Float? =
        cameraCharacteristics?.get(CameraCharacteristics.LENS_INFO_AVAILABLE_FOCAL_LENGTHS)?.firstOrNull()

    /** Return current exposure ISO if available. May be null if not yet measured. */
    fun getExposureIso(): Float? {
        return latestExposureIso
    }

    /** Return current exposure duration in milliseconds if available. May be null if not yet measured. */
    fun getExposureDuration(): Long? {
        return latestExposureDuration?.let { it / NANOS_PER_MILLI }
    }

    /**
     * Return whether the current camera is a virtual/logical camera (combining multiple physical cameras).
     * Returns true if it's a logical multi-camera, false if it's a single physical camera, null if unknown.
     */
    fun isVirtualCamera(): Boolean? =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            cameraCharacteristics?.let {
                val capabilities = it.get(CameraCharacteristics.REQUEST_AVAILABLE_CAPABILITIES) ?: intArrayOf()
                capabilities.contains(CameraCharacteristics.REQUEST_AVAILABLE_CAPABILITIES_LOGICAL_MULTI_CAMERA)
            }
        } else {
            null
        }

    override fun setFocus(point: PointF) {
        camera?.let { cam ->
            val meteringPointFactory = DisplayOrientedMeteringPointFactory(
                display,
                cam.cameraInfo,
                displaySize.width.toFloat(),
                displaySize.height.toFloat(),
            )
            val action =
                FocusMeteringAction.Builder(meteringPointFactory.createPoint(point.x, point.y))
                    .build()
            cam.cameraControl.startFocusAndMetering(action)
        }
    }

    @androidx.camera.camera2.interop.ExperimentalCamera2Interop
    override fun onCreate() {
        // Initialize our background executor
        cameraExecutor = Executors.newSingleThreadExecutor()

        previewView.post {
            previewView.removeAllViews()
            previewView.addView(previewTextureView)

            previewTextureView.layoutParams.apply {
                width = ViewGroup.LayoutParams.MATCH_PARENT
                height = ViewGroup.LayoutParams.MATCH_PARENT
            }

            previewTextureView.requestLayout()

            setUpCamera()
        }
    }

    override fun onDestroyed() {
        super.onDestroyed()
        withCameraProvider {
            it.unbindAll()
            cameraExecutor.shutdown()
        }
    }

    override fun unbindFromLifecycle(lifecycleOwner: LifecycleOwner) {
        super.unbindFromLifecycle(lifecycleOwner)
        withCameraProvider { cameraProvider ->
            preview?.let { preview ->
                cameraProvider.unbind(preview)
            }
        }
    }

    @androidx.camera.camera2.interop.ExperimentalCamera2Interop
    private fun setUpCamera() {
        withCameraProvider {
            lensFacing = if (startWithBackCamera && hasBackCamera(it)) {
                CameraSelector.LENS_FACING_BACK
            } else if (!startWithBackCamera && hasFrontCamera(it)) {
                CameraSelector.LENS_FACING_FRONT
            } else {
                mainThreadHandler.post {
                    cameraErrorListener.onCameraUnsupportedError(IllegalStateException("No camera is available"))
                }
                CameraSelector.LENS_FACING_BACK
            }
            bindCameraUseCases(it)
        }
    }

    @Synchronized
    @androidx.camera.camera2.interop.ExperimentalCamera2Interop
    private fun bindCameraUseCases(cameraProvider: ProcessCameraProvider) {
        // CameraSelector
        val cameraSelector = CameraSelector.Builder().requireLensFacing(lensFacing).build()

        preview = Preview.Builder()
            .setTargetRotation(displayRotation)
            .setTargetResolution(previewView.size())
            .build()

        val analysisBuilder = ImageAnalysis.Builder()
            .setTargetRotation(displayRotation)
            .setTargetResolution(minimumResolution.resolutionToSize(displaySize))
            .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
            .setImageQueueDepth(1)
            // CameraX rotates the YUV image natively, which is faster than rotating the bitmap.
            .setOutputImageRotationEnabled(true)
        runCatching {
            Camera2Interop.Extender(analysisBuilder).setSessionCaptureCallback(
                object : CameraCaptureSession.CaptureCallback() {
                    override fun onCaptureCompleted(
                        session: CameraCaptureSession,
                        request: CaptureRequest,
                        result: TotalCaptureResult
                    ) {
                        latestExposureIso = result.get(CaptureResult.SENSOR_SENSITIVITY)?.toFloat()
                        latestExposureDuration = result.get(CaptureResult.SENSOR_EXPOSURE_TIME)
                    }
                }
            )
        }
        imageAnalyzer = analysisBuilder
            .build()
            .also { analysis ->
                analysis.setAnalyzer(cameraExecutor, ::sendFrameToStream)
            }

        cameraProvider.unbindAll()

        try {
            val newCamera = cameraProvider.bindToLifecycle(
                lifecycleOwner,
                cameraSelector,
                preview,
                imageAnalyzer
            )
            notifyCameraListeners(newCamera)
            camera = newCamera
            cameraCharacteristics = runCatching {
                val cameraManager = activity.getSystemService(Context.CAMERA_SERVICE) as CameraManager
                cameraManager.getCameraCharacteristics(Camera2CameraInfo.from(newCamera.cameraInfo).cameraId)
            }.getOrNull()

            preview?.setSurfaceProvider(previewTextureView.surfaceProvider)
        } catch (t: Throwable) {
            Log.e(logTag, "Use case camera binding failed", t)
            mainThreadHandler.post { cameraErrorListener.onCameraOpenError(t) }
        }
    }

    private fun sendFrameToStream(image: ImageProxy) {
        val bitmap = image.toNV21Image().toBitmap(getRenderScript(activity))
        image.close()
        val delivered = sendImageToStream(
            CameraPreviewImage(
                image = bitmap,
                viewBounds = Rect(
                    previewView.left,
                    previewView.top,
                    previewView.width,
                    previewView.height
                ),
                exposureIso = latestExposureIso,
                focalLength = getFocalLength(),
                exposureDurationNs = latestExposureDuration,
                isVirtualCamera = this.isVirtualCamera()
            )
        )
        // Nobody took the frame, so free its pixels now instead of at the next garbage collection.
        if (!delivered) {
            bitmap.recycle()
        }
    }

    private fun ImageProxy.toNV21Image() = when (format) {
        ImageFormat.NV21 -> NV21Image(width, height, planes[0].buffer.toByteArray())
        ImageFormat.YUV_420_888 -> {
            val size = width * height + width * height / 2
            if (nv21Buffer.size != size) {
                nv21Buffer = ByteArray(size)
            }
            NV21Image(
                width,
                height,
                yuvPlanesToNV21(
                    width,
                    height,
                    planes.mapArray { it.buffer },
                    planes.mapToIntArray { it.rowStride },
                    planes.mapToIntArray { it.pixelStride },
                    nv21Buffer,
                ),
            )
        }
        else -> throw ImageTypeNotSupportedException(format)
    }

    private fun notifyCameraListeners(camera: Camera) {
        val listenerIterator = cameraListeners.iterator()
        while (listenerIterator.hasNext()) {
            listenerIterator.next()(camera)
            listenerIterator.remove()
        }
    }

    @Synchronized
    private fun <T> withCamera(task: (Camera) -> T) {
        val camera = this.camera
        if (camera != null) {
            task(camera)
        } else {
            cameraListeners.add { task(it) }
        }
    }

    override fun bindToLifecycle(lifecycleOwner: LifecycleOwner) {
        super.bindToLifecycle(lifecycleOwner)
        this.lifecycleOwner = lifecycleOwner
    }

    /** Returns true if the device has an available back camera. False otherwise */
    private fun hasBackCamera(cameraProvider: ProcessCameraProvider): Boolean =
        cameraProvider.hasCamera(CameraSelector.DEFAULT_BACK_CAMERA)

    /** Returns true if the device has an available front camera. False otherwise */
    private fun hasFrontCamera(cameraProvider: ProcessCameraProvider): Boolean =
        cameraProvider.hasCamera(CameraSelector.DEFAULT_FRONT_CAMERA)

    /**
     * Run a task with the camera provider.
     */
    private fun withCameraProvider(
        executor: Executor = ContextCompat.getMainExecutor(activity),
        task: (ProcessCameraProvider) -> Unit,
    ) {
        cameraProviderFuture.addListener({ task(cameraProviderFuture.get()) }, executor)
    }

    private companion object {
        val logTag: String = CameraXAdapter::class.java.simpleName
        val LENS_UNINITIALIZED = -1
    }
}
