package com.stripe.android.identity.utils

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.Color.BLACK
import android.graphics.Color.BLUE
import android.graphics.Color.GREEN
import android.graphics.Color.RED
import android.graphics.Color.WHITE
import android.net.Uri
import androidx.exifinterface.media.ExifInterface
import androidx.test.core.app.ApplicationProvider
import com.google.common.truth.Truth.assertThat
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.GraphicsMode
import java.io.File
import kotlin.test.assertFailsWith

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
internal class DefaultIdentityIOTest {
    @Test
    fun `createTestModeFileToUpload creates document front placeholder`() = runScenario(
        image = TestModeImage.DOCUMENT_FRONT,
        assetPath = "stripe_identity_test_mode/document_front.png"
    ) {
        assertThat(file.name).isEqualTo("stripe_identity_test_mode_document_front.png")
        assertThat(file.readBytes()).isEqualTo(assetBytes)
    }

    @Test
    fun `createTestModeFileToUpload creates document back placeholder`() = runScenario(
        image = TestModeImage.DOCUMENT_BACK,
        assetPath = "stripe_identity_test_mode/document_back.png"
    ) {
        assertThat(file.name).isEqualTo("stripe_identity_test_mode_document_back.png")
        assertThat(file.readBytes()).isEqualTo(assetBytes)
    }

    @Test
    fun `createTestModeFileToUpload creates selfie placeholder`() = runScenario(
        image = TestModeImage.SELFIE,
        assetPath = "stripe_identity_test_mode/selfie.png"
    ) {
        assertThat(file.name).isEqualTo("stripe_identity_test_mode_selfie.png")
        assertThat(file.readBytes()).isEqualTo(assetBytes)
    }

    @Test
    fun `resizeUriAndCreateFileToUpload keeps an image without orientation metadata as is`() {
        val uploaded = upload(writeQuadrantImage(Bitmap.CompressFormat.PNG))

        assertThat(uploaded.width to uploaded.height).isEqualTo(80 to 40)
        assertThat(uploaded.quadrants()).containsExactly(RED, GREEN, BLUE, WHITE).inOrder()
    }

    @Test
    fun `resizeUriAndCreateFileToUpload rotates an image by its EXIF orientation`() {
        val uploaded = upload(writeQuadrantImage(orientation = ExifInterface.ORIENTATION_ROTATE_90))

        assertThat(uploaded.width to uploaded.height).isEqualTo(40 to 80)
        assertThat(uploaded.quadrants()).containsExactly(BLUE, RED, WHITE, GREEN).inOrder()
    }

    @Test
    fun `resizeUriAndCreateFileToUpload mirrors and rotates an image by its EXIF orientation`() {
        val uploaded = upload(writeQuadrantImage(orientation = ExifInterface.ORIENTATION_TRANSPOSE))

        assertThat(uploaded.width to uploaded.height).isEqualTo(40 to 80)
        assertThat(uploaded.quadrants()).containsExactly(RED, BLUE, GREEN, WHITE).inOrder()
    }

    @Test
    fun `resizeUriAndCreateFileToUpload resizes a large image to maxDimension`() {
        val uploaded = upload(writeQuadrantImage(width = 400, height = 200), maxDimension = 90)

        assertThat(uploaded.width to uploaded.height).isEqualTo(90 to 45)
        assertThat(uploaded.quadrants()).containsExactly(RED, GREEN, BLUE, WHITE).inOrder()
    }

    @Test
    fun `resizeUriAndCreateFileToUpload decodes a large image at a reduced size`() {
        // A one-pixel checkerboard comes out flat only when the decoder skips pixels. Resizing a
        // full-resolution decode instead leaves a visible pattern.
        val uploaded = upload(writeCheckerboardImage(width = 400, height = 200), maxDimension = 90)

        val pixels = IntArray(uploaded.width * uploaded.height)
        uploaded.getPixels(pixels, 0, uploaded.width, 0, 0, uploaded.width, uploaded.height)
        val brightness = pixels.map { Color.red(it) }
        assertThat(brightness.max() - brightness.min()).isLessThan(32)
    }

    @Test
    fun `resizeUriAndCreateFileToUpload throws UnreadableImageException for data that isn't an image`() {
        val file = File(context.cacheDir, "not_an_image.jpg").apply { writeText("not an image") }

        assertFailsWith<UnreadableImageException> { upload(file) }
    }

    @Test
    fun `resizeUriAndCreateFileToUpload throws UnreadableImageException for a missing file`() {
        assertFailsWith<UnreadableImageException> { upload(File(context.cacheDir, "missing.jpg")) }
    }

    @Test
    fun `sampleSize is the largest power of two that keeps the longer edge at least maxDimension`() {
        assertThat(DefaultIdentityIO.sampleSize(longerEdge = 999, maxDimension = 1000)).isEqualTo(1)
        assertThat(DefaultIdentityIO.sampleSize(longerEdge = 1999, maxDimension = 1000)).isEqualTo(1)
        assertThat(DefaultIdentityIO.sampleSize(longerEdge = 2000, maxDimension = 1000)).isEqualTo(2)
        assertThat(DefaultIdentityIO.sampleSize(longerEdge = 8160, maxDimension = 1000)).isEqualTo(8)
    }

    private val context: Context = ApplicationProvider.getApplicationContext()

    private fun upload(file: File, maxDimension: Int = 1000): Bitmap {
        val uploaded = DefaultIdentityIO(context).resizeUriAndCreateFileToUpload(
            originalUri = Uri.fromFile(file),
            verificationId = "session",
            isFullFrame = false,
            side = "front",
            maxDimension = maxDimension,
            compressionQuality = 1f
        )
        return requireNotNull(BitmapFactory.decodeFile(uploaded.path))
    }

    /**
     * Writes an image whose quadrants are, in reading order, red, green, blue and white.
     */
    private fun writeQuadrantImage(
        format: Bitmap.CompressFormat = Bitmap.CompressFormat.JPEG,
        width: Int = 80,
        height: Int = 40,
        orientation: Int? = null
    ): File {
        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        listOf(RED, GREEN, BLUE, WHITE).forEachIndexed { index, color ->
            val quadrantWidth = width / 2
            val quadrantHeight = height / 2
            bitmap.setPixels(
                IntArray(quadrantWidth * quadrantHeight) { color },
                0,
                quadrantWidth,
                index % 2 * quadrantWidth,
                index / 2 * quadrantHeight,
                quadrantWidth,
                quadrantHeight
            )
        }
        val file = File(context.cacheDir, "source.${format.name.lowercase()}")
        file.outputStream().use { bitmap.compress(format, 100, it) }
        orientation?.let {
            ExifInterface(file.path).apply {
                setAttribute(ExifInterface.TAG_ORIENTATION, it.toString())
                saveAttributes()
            }
        }
        return file
    }

    private fun writeCheckerboardImage(width: Int, height: Int): File {
        val pixels = IntArray(width * height) { index ->
            if ((index % width + index / width) % 2 == 0) BLACK else WHITE
        }
        val bitmap = Bitmap.createBitmap(pixels, width, height, Bitmap.Config.ARGB_8888)
        return File(context.cacheDir, "checkerboard.png").apply {
            outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        }
    }

    /**
     * The colors at the centers of the top left, top right, bottom left and bottom right quadrants,
     * snapped to the nearest quadrant color to absorb JPEG artifacts.
     */
    private fun Bitmap.quadrants(): List<Int> = listOf(1 to 1, 3 to 1, 1 to 3, 3 to 3).map { (x, y) ->
        val pixel = getPixel(width * x / 4, height * y / 4)
        listOf(RED, GREEN, BLUE, WHITE).minBy { color ->
            listOf(Color::red, Color::green, Color::blue).sumOf { channel ->
                (channel(pixel) - channel(color)).let { it * it }
            }
        }
    }

    private fun runScenario(
        image: TestModeImage,
        assetPath: String,
        block: Scenario.() -> Unit
    ) {
        val assetBytes = context.assets.open(assetPath).use { it.readBytes() }
        val file = DefaultIdentityIO(context).createTestModeFileToUpload(image)

        Scenario(
            file = file,
            assetBytes = assetBytes
        ).apply(block)
    }

    private data class Scenario(
        val file: File,
        val assetBytes: ByteArray
    )
}
