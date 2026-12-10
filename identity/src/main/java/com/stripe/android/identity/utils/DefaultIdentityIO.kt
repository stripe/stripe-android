package com.stripe.android.identity.utils

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.graphics.Rect
import android.net.Uri
import android.util.Size
import androidx.annotation.VisibleForTesting
import androidx.core.content.FileProvider
import androidx.exifinterface.media.ExifInterface
import com.stripe.android.camera.framework.image.constrainToSize
import com.stripe.android.camera.framework.image.crop
import com.stripe.android.camera.framework.image.cropCenter
import com.stripe.android.camera.framework.image.cropWithFill
import com.stripe.android.camera.framework.image.size
import com.stripe.android.camera.framework.image.toJpeg
import com.stripe.android.camera.framework.util.maxAspectRatioInSize
import com.stripe.android.identity.ml.BoundingBox
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.io.InputStream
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
        val image = decodeUploadImage(originalUri, maxDimension)
        File(
            context.filesDir,
            StringBuilder().also { nameBuilder ->
                nameBuilder.append(verificationId)
                side?.let {
                    nameBuilder.append("_$side")
                }
                if (isFullFrame) {
                    nameBuilder.append("_full_frame")
                }
                nameBuilder.append(".jpeg")
            }.toString()
        ).let { fileToSave ->
            FileOutputStream(fileToSave, false).use { fileOutputStream ->
                fileOutputStream.write(image.toJpeg(quality = (compressionQuality * 100).toInt()))
            }
            return fileToSave
        }
    }

    /**
     * Decode the image at [uri] as it should be displayed, rotated and mirrored by its EXIF
     * orientation, with its longer edge at most [maxDimension].
     */
    private fun decodeUploadImage(uri: Uri, maxDimension: Int): Bitmap {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        readImage(uri) { BitmapFactory.decodeStream(it, null, bounds) }
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) throw UnreadableImageException()

        val options = BitmapFactory.Options().apply {
            inSampleSize = sampleSize(max(bounds.outWidth, bounds.outHeight), maxDimension)
        }
        val decoded = readImage(uri) { BitmapFactory.decodeStream(it, null, options) }
            ?: throw UnreadableImageException()

        // The uploaded JPEG carries no EXIF, so the orientation must be applied to the pixels.
        // Best effort: an image whose metadata can't be parsed uploads as stored, as it did before.
        val exif = runCatching { readImage(uri) { ExifInterface(it) } }.getOrNull()
        // One transform resizes and orients, so at most one more bitmap is allocated.
        val transform = Matrix().apply {
            val scale = maxDimension.toFloat() / max(decoded.width, decoded.height)
            if (scale < 1f) postScale(scale, scale)
            if (exif != null) {
                // ExifInterface describes a mirrored orientation as a horizontal flip, then the rotation.
                if (exif.isFlipped) postScale(-1f, 1f)
                postRotate(exif.rotationDegrees.toFloat())
            }
        }
        if (transform.isIdentity) return decoded
        return Bitmap.createBitmap(decoded, 0, 0, decoded.width, decoded.height, transform, true)
            .also { decoded.recycle() }
    }

    private fun <T> readImage(uri: Uri, read: (InputStream) -> T): T = try {
        val stream = context.contentResolver.openInputStream(uri) ?: throw UnreadableImageException()
        stream.use(read)
    } catch (e: IOException) {
        throw UnreadableImageException(e)
    } catch (e: SecurityException) {
        throw UnreadableImageException(e)
    }

    override fun resizeBitmapAndCreateFileToUpload(
        bitmap: Bitmap,
        verificationId: String,
        fileName: String,
        maxDimension: Int,
        compressionQuality: Float
    ): File {
        File(
            context.filesDir,
            fileName
        ).let { fileToSave ->
            FileOutputStream(fileToSave, false).use { fileOutputStream ->
                fileOutputStream.write(
                    bitmap.constrainToSize(
                        Size(
                            maxDimension,
                            maxDimension
                        )
                    ).toJpeg(quality = (compressionQuality * 100).toInt())
                )
            }
            return fileToSave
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
                context.assets.open(asset.path).use { inputStream ->
                    FileOutputStream(file, false).use { fileOutputStream ->
                        inputStream.copyTo(fileOutputStream)
                    }
                }
            }
        }
    }

    override fun cropAndPadBitmap(
        original: Bitmap,
        boundingBox: BoundingBox,
        paddingSize: Float
    ): Bitmap {
        val modelInput = original.cropCenter(
            maxAspectRatioInSize(
                original.size(),
                1f
            )
        )

        return modelInput.cropWithFill(
            Rect(
                (modelInput.width * boundingBox.left - paddingSize).toInt(),
                (modelInput.height * boundingBox.top - paddingSize).toInt(),
                (modelInput.width * (boundingBox.left + boundingBox.width) + paddingSize).toInt(),
                (modelInput.height * (boundingBox.top + boundingBox.height) + paddingSize).toInt()
            )
        )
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
         * The largest power of two that decodes [longerEdge] to at least [maxDimension], so the
         * resize after decoding still produces the full upload resolution.
         */
        @VisibleForTesting
        fun sampleSize(longerEdge: Int, maxDimension: Int): Int {
            var sampleSize = 1
            while (longerEdge / (sampleSize * 2) >= maxDimension) sampleSize *= 2
            return sampleSize
        }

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
