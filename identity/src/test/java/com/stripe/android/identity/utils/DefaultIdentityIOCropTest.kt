package com.stripe.android.identity.utils

import android.graphics.Bitmap
import android.graphics.Color
import androidx.test.core.app.ApplicationProvider
import com.google.common.truth.Truth.assertThat
import com.stripe.android.identity.ml.BoundingBox
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.GraphicsMode
import kotlin.test.assertFailsWith

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
internal class DefaultIdentityIOCropTest {
    private val identityIO = DefaultIdentityIO(ApplicationProvider.getApplicationContext())
    private val original = patternedBitmap(width = 900, height = 1600)

    @Test
    fun `crop matches web for a centered face`() {
        // Given a face at pixel edges (337.5, 600, 562.5, 1000)
        val face = BoundingBox(0.375f, 0.375f, 0.25f, 0.25f)

        // When the frame is cropped with the default MediaPipe padding
        val cropped = cropWithDefaultPadding(face)

        // Then the expanded box (330.75, 480, 573.75, 1025) gets 121.5 pixels on each side,
        // plus 136.25 above and 190.75 below, and web's edges are rounded
        assertWebCropArea(face, left = 209.25, top = 222.25, width = 486.0, height = 1115.0)
        assertCrop(cropped, left = 209, top = 222, width = 486, height = 1115)
    }

    @Test
    fun `zero padding crops to the expanded face box`() {
        // Given a centered face
        val face = BoundingBox(0.375f, 0.375f, 0.25f, 0.25f)

        // When the frame is cropped with explicit zero padding
        val cropped = identityIO.cropAndPadMediaPipeFace(
            original = original,
            fullFrameBoundingBox = face,
            sidePadding = 0f,
            topPadding = 0f,
            bottomPadding = 0f
        )

        // Then the crop still contains the fixed face box expansion
        assertCrop(cropped, left = 331, top = 480, width = 243, height = 545)
    }

    @Test
    fun `crop near the top left edge keeps the full padded size`() {
        // Given a face near the top-left corner
        val face = BoundingBox(0.0625f, 0.0625f, 0.25f, 0.25f)

        // When the frame is cropped with the default MediaPipe padding
        val cropped = cropWithDefaultPadding(face)

        // Then the clamped origin keeps web's full padded size
        assertWebCropArea(face, left = 0.0, top = 0.0, width = 463.5, height = 923.75)
        assertCrop(cropped, left = 0, top = 0, width = 464, height = 924)
    }

    @Test
    fun `crop near the bottom right edge is limited to the remaining pixels`() {
        // Given a face near the bottom-right corner
        val face = BoundingBox(0.75f, 0.75f, 0.25f, 0.25f)

        // When the frame is cropped with the default MediaPipe padding
        val cropped = cropWithDefaultPadding(face)

        // Then the crop ends at the frame edges, without a border
        assertWebCropArea(face, left = 542.25, top = 680.75, width = 357.75, height = 919.25)
        assertCrop(cropped, left = 542, top = 681, width = 358, height = 919)
    }

    @Test
    fun `empty face box fails to crop`() {
        assertFailsWith<IllegalArgumentException> {
            cropWithDefaultPadding(BoundingBox(0f, 0f, 0f, 0f))
        }
    }

    private fun cropWithDefaultPadding(face: BoundingBox) = identityIO.cropAndPadMediaPipeFace(
        original = original,
        fullFrameBoundingBox = face,
        sidePadding = 0.5f,
        topPadding = 0.25f,
        bottomPadding = 0.35f
    )

    private fun assertWebCropArea(face: BoundingBox, left: Double, top: Double, width: Double, height: Double) {
        val area = DefaultIdentityIO.mediaPipeFaceCropArea(900, 1600, face, 0.5f, 0.25f, 0.35f)
        // Float padding fractions add error well below a pixel.
        assertThat(area.left).isWithin(1e-3).of(left)
        assertThat(area.top).isWithin(1e-3).of(top)
        assertThat(area.width).isWithin(1e-3).of(width)
        assertThat(area.height).isWithin(1e-3).of(height)
    }

    private fun patternedBitmap(width: Int, height: Int): Bitmap {
        val pixels = IntArray(width * height) { index ->
            val x = index % width
            val y = index / width
            Color.rgb(x % 256, y % 256, (x / 256 + y / 256) % 256)
        }
        return Bitmap.createBitmap(pixels, width, height, Bitmap.Config.ARGB_8888)
    }

    private fun assertCrop(
        actual: Bitmap,
        left: Int,
        top: Int,
        width: Int,
        height: Int
    ) {
        assertThat(actual.width).isEqualTo(width)
        assertThat(actual.height).isEqualTo(height)
        assertThat(actual.sameAs(Bitmap.createBitmap(original, left, top, width, height))).isTrue()
    }
}
