package com.stripe.android.identity.ml

import android.graphics.Bitmap
import android.graphics.Color
import com.google.common.truth.Truth.assertThat
import com.stripe.android.identity.ml.IDDetectorAnalyzer.Companion.INPUT_CHANNELS
import com.stripe.android.identity.ml.IDDetectorAnalyzer.Companion.INPUT_HEIGHT
import com.stripe.android.identity.ml.IDDetectorAnalyzer.Companion.INPUT_WIDTH
import com.stripe.android.identity.ml.IDDetectorAnalyzer.Companion.NORMALIZE_MEAN
import com.stripe.android.identity.ml.IDDetectorAnalyzer.Companion.NORMALIZE_STD
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.GraphicsMode
import org.tensorflow.lite.DataType
import org.tensorflow.lite.support.common.ops.NormalizeOp
import org.tensorflow.lite.support.image.ImageProcessor
import org.tensorflow.lite.support.image.TensorImage
import org.tensorflow.lite.support.image.ops.ResizeOp

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
internal class IDDetectorAnalyzerTest {

    @Test
    fun `model input matches LiteRT resize and normalize`() {
        // Non-square, with different red, green and blue values, so a swapped channel shows up.
        val image = Bitmap.createBitmap(300, 200, Bitmap.Config.ARGB_8888).apply {
            for (x in 0 until width) {
                for (y in 0 until height) {
                    setPixel(x, y, Color.rgb(x % 256, y, (x * y) % 256))
                }
            }
        }
        val expected = ImageProcessor.Builder()
            .add(ResizeOp(INPUT_HEIGHT, INPUT_WIDTH, ResizeOp.ResizeMethod.BILINEAR))
            .add(NormalizeOp(NORMALIZE_MEAN, NORMALIZE_STD))
            .build()
            .process(TensorImage(DataType.FLOAT32).apply { load(image) })
            .tensorBuffer
            .floatArray
        val values = FloatArray(INPUT_WIDTH * INPUT_HEIGHT * INPUT_CHANNELS)

        IDDetectorAnalyzer.toModelInputValues(image, IntArray(INPUT_WIDTH * INPUT_HEIGHT), values)

        assertThat(values).isEqualTo(expected)
    }
}
