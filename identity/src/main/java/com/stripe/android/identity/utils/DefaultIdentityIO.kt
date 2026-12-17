package com.stripe.android.identity.utils

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Rect
import android.net.Uri
import android.util.Size
import androidx.annotation.VisibleForTesting
import androidx.core.content.FileProvider
import com.stripe.android.camera.framework.image.constrainToSize
import com.stripe.android.camera.framework.image.crop
import com.stripe.android.camera.framework.image.cropCenter
import com.stripe.android.camera.framework.image.cropWithFill
import com.stripe.android.camera.framework.image.size
import com.stripe.android.camera.framework.util.centerOn
import com.stripe.android.camera.framework.util.intersectionWith
import com.stripe.android.camera.framework.util.maxAspectRatioInSize
import com.stripe.android.camera.framework.util.move
import com.stripe.android.camera.framework.util.toRect
import com.stripe.android.identity.ml.BoundingBox
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import javax.inject.Inject
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Default implementation of [IdentityIO].
 */
internal class DefaultIdentityIO @Inject constructor(private val context: Context) : IdentityIO {
    override fun createInternalFileUri(): ContentUriResult {
        createImageFile().also { file ->
            return ContentUriResult(
                createUriForFile(file),
                file.absolutePath
            )
        }
    }

    override fun createUriForFile(file: File): Uri = FileProvider.getUriForFile(
        context,
        "${context.packageName}.StripeIdentityFileprovider",
        file
    )

    override fun resizeUriAndCreateFileToUpload(
        originalUri: Uri,
        verificationId: String,
        isFullFrame: Boolean,
        side: String?,
        maxDimension: Int,
        compressionQuality: Float
    ): File {
        val bitmap = context.contentResolver.openInputStream(originalUri)?.use { inputStream ->
            BitmapFactory.decodeStream(inputStream)
        } ?: throw IOException("Unable to decode identity image")
        try {
            return resizeBitmapAndCreateFileToUpload(
                bitmap = bitmap,
                verificationId = verificationId,
                fileName = buildString {
                    append(verificationId)
                    side?.let { append("_$it") }
                    if (isFullFrame) append("_full_frame")
                    append(".jpeg")
                },
                maxDimension = maxDimension,
                compressionQuality = compressionQuality
            )
        } finally {
            bitmap.recycle()
        }
    }

    override fun resizeBitmapAndCreateFileToUpload(
        bitmap: Bitmap,
        verificationId: String,
        fileName: String,
        maxDimension: Int,
        compressionQuality: Float
    ): File {
        val resized = bitmap.constrainToSize(Size(maxDimension, maxDimension))
        val quality = (compressionQuality * MAX_COMPRESSION_QUALITY).toInt()
        try {
            return writeImageFile(File(context.filesDir, fileName)) { output ->
                if (!resized.compress(Bitmap.CompressFormat.JPEG, quality, output)) {
                    throw IOException("Unable to encode identity image")
                }
            }
        } finally {
            // Camera frames can also be used by other uploads and the scanner.
            if (resized !== bitmap) resized.recycle()
        }
    }

    @Synchronized
    override fun createTestModeFileToUpload(image: TestModeImage): File {
        val asset = when (image) {
            TestModeImage.DOCUMENT_FRONT -> TestModeAsset(
                path = "stripe_identity_test_mode/document_front.png",
                fileName = "stripe_identity_test_mode_document_front.png"
            )
            TestModeImage.DOCUMENT_BACK -> TestModeAsset(
                path = "stripe_identity_test_mode/document_back.png",
                fileName = "stripe_identity_test_mode_document_back.png"
            )
            TestModeImage.SELFIE -> TestModeAsset(
                path = "stripe_identity_test_mode/selfie.png",
                fileName = "stripe_identity_test_mode_selfie.png"
            )
        }

        return File(context.cacheDir, asset.fileName).also { file ->
            if (!file.exists()) {
                writeImageFile(file) { output ->
                    context.assets.open(asset.path).use { input -> input.copyTo(output) }
                }
            }
        }
    }

    private fun writeImageFile(file: File, write: (FileOutputStream) -> Unit): File {
        var completed = false
        try {
            FileOutputStream(file, false).use(write)
            completed = true
            return file
        } finally {
            if (!completed) file.delete()
        }
    }

    override fun cropAndPadBitmap(
        original: Bitmap,
        boundingBox: BoundingBox,
        paddingSize: Float
    ): Bitmap {
        val modelSize = maxAspectRatioInSize(original.size(), 1f)
        if (original.config != Bitmap.Config.ARGB_8888) {
            // Bitmap.createBitmap(source, ...) can normalize other configs. Retain that behavior.
            val modelInput = original.cropCenter(modelSize)
            return modelInput.cropWithFill(cropRegion(modelInput.width, modelInput.height, boundingBox, paddingSize))
        }

        val modelBounds = modelSize.centerOn(original.size().toRect())
        // centerOn rounds odd dimensions down; use the actual centered bounds to preserve existing crops.
        val region = cropRegion(modelBounds.width(), modelBounds.height(), boundingBox, paddingSize)
        val intersection = Rect(0, 0, modelBounds.width(), modelBounds.height()).intersectionWith(region)
        val result = Bitmap.createBitmap(region.width(), region.height(), Bitmap.Config.ARGB_8888)
        var completed = false
        try {
            val canvas = Canvas(result)
            canvas.drawColor(Color.GRAY)
            // Draw directly from the camera frame instead of allocating a center crop and an intersection crop.
            canvas.drawBitmap(
                original,
                intersection.move(modelBounds.left, modelBounds.top),
                intersection.move(-region.left, -region.top),
                null
            )
            completed = true
            return result
        } finally {
            if (!completed) result.recycle()
        }
    }

    override fun cropAndPadMediaPipeFace(
        original: Bitmap,
        fullFrameBoundingBox: BoundingBox,
        sidePadding: Float,
        topPadding: Float,
        bottomPadding: Float
    ): Bitmap {
        val area = mediaPipeFaceCropArea(
            original.width,
            original.height,
            fullFrameBoundingBox,
            sidePadding,
            topPadding,
            bottomPadding
        )
        // Throws when the rounded crop is empty or leaves the frame.
        return original.crop(
            Rect(
                area.left.roundToInt(),
                area.top.roundToInt(),
                (area.left + area.width).roundToInt(),
                (area.top + area.height).roundToInt()
            )
        )
    }

    private fun cropRegion(width: Int, height: Int, boundingBox: BoundingBox, padding: Float): Rect = Rect(
        (width * boundingBox.left - padding).toInt(),
        (height * boundingBox.top - padding).toInt(),
        (width * (boundingBox.left + boundingBox.width) + padding).toInt(),
        (height * (boundingBox.top + boundingBox.height) + padding).toInt()
    )

    override fun createTFLiteFile(modelUrl: String): File {
        return File(
            context.cacheDir,
            generateTFLiteFileNameWithGitHash(modelUrl)
        )
    }

    override fun createCacheFile(): File {
        return File.createTempFile(
            generalCacheFileName(),
            ".tmp",
            context.filesDir
        )
    }

    @Throws(IOException::class)
    private fun createImageFile(): File {
        return File.createTempFile(
            "JPEG_${generalCacheFileName()}_", /* prefix */
            ".jpg", /* suffix */
            context.filesDir
        )
    }

    private fun generalCacheFileName() =
        SimpleDateFormat("yyyyMMdd_HHmmss", Locale.getDefault()).format(Date())

    // Find the githash part of the model URL and general a tflite file name.
    // Example of modelUrl: https://b.stripecdn.com/gelato/assets/50e98374a70b71b2ee7ec8c3060f187ee1d833bd/assets/id_detectors/tflite/2022-02-23/model.tflite
    // TODO(ccen): Add name and versioning of the model, calculate MD5 and build a more descriptive caching machanism.
    private fun generateTFLiteFileNameWithGitHash(modelUrl: String): String {
        return "${modelUrl.split('/')[5]}.tflite"
    }

    private data class TestModeAsset(
        val path: String,
        val fileName: String
    )

    internal data class CropArea(val left: Double, val top: Double, val width: Double, val height: Double)

    internal companion object {
        private const val EXPANDED_LEFT_SCALE = 0.98
        private const val EXPANDED_TOP_SCALE = 0.80
        private const val EXPANDED_RIGHT_SCALE = 1.02
        private const val EXPANDED_BOTTOM_SCALE = 1.025

        /**
         * Returns web's MediaPipe selfie crop for a full-frame [face], in unrounded pixels.
         */
        @VisibleForTesting
        fun mediaPipeFaceCropArea(
            frameWidthPx: Int,
            frameHeightPx: Int,
            face: BoundingBox,
            sidePadding: Float,
            topPadding: Float,
            bottomPadding: Float
        ): CropArea {
            val frameWidth = frameWidthPx.toDouble()
            val frameHeight = frameHeightPx.toDouble()

            // Web scales the pixel coordinates of the face box's edges, not its size.
            val expandedLeft = face.left * frameWidth * EXPANDED_LEFT_SCALE
            val expandedTop = face.top * frameHeight * EXPANDED_TOP_SCALE
            val expandedRight = min((face.left + face.width) * frameWidth * EXPANDED_RIGHT_SCALE, frameWidth)
            val expandedBottom = min((face.top + face.height) * frameHeight * EXPANDED_BOTTOM_SCALE, frameHeight)
            val expandedWidth = expandedRight - expandedLeft
            val expandedHeight = expandedBottom - expandedTop

            val widthBasedPadding = expandedWidth * sidePadding
            // Web clamps the origin before sizing the crop, so an edge clamp moves
            // the crop toward the image center instead of shrinking it.
            val left = max(0.0, expandedLeft - widthBasedPadding)
            val topAfterHeightPadding = max(0.0, expandedTop - expandedHeight * topPadding)
            val top = max(0.0, topAfterHeightPadding - widthBasedPadding)
            val heightWithVerticalPadding = min(
                expandedHeight + expandedHeight * (topPadding + bottomPadding),
                frameHeight
            )
            return CropArea(
                left = left,
                top = top,
                width = min(expandedWidth + 2 * widthBasedPadding, frameWidth - left),
                height = min(heightWithVerticalPadding + 2 * widthBasedPadding, frameHeight - top)
            )
        }
    }
}

private const val MAX_COMPRESSION_QUALITY = 100
