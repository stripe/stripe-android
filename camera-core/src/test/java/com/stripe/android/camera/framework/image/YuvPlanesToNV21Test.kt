package com.stripe.android.camera.framework.image

import com.google.common.truth.Truth.assertThat
import org.junit.Test
import java.nio.ByteBuffer

class YuvPlanesToNV21Test {

    @Test
    fun `interleaved chroma with padded rows is copied without the padding`() {
        // One buffer holds V0 U0 V1 U1 per row, and the U plane starts one byte after the V plane.
        val chroma = byteArrayOf(
            V00, U00, V01, U01, PADDING, PADDING,
            V10, U10, V11, U11,
        )

        val nv21 = yuvPlanesToNV21(
            width = WIDTH,
            height = HEIGHT,
            planeBuffers = arrayOf(
                paddedLuma(),
                ByteBuffer.wrap(chroma, 1, chroma.size - 1).slice(),
                ByteBuffer.wrap(chroma, 0, chroma.size - 1).slice(),
            ),
            rowStrides = intArrayOf(PADDED_ROW_STRIDE, PADDED_ROW_STRIDE, PADDED_ROW_STRIDE),
            pixelStrides = intArrayOf(1, 2, 2),
            nv21 = ByteArray(WIDTH * HEIGHT * 3 / 2) { PADDING },
        )

        assertThat(nv21).isEqualTo(EXPECTED_NV21)
    }

    @Test
    fun `planar chroma with padded rows is interleaved without the padding`() {
        val nv21 = yuvPlanesToNV21(
            width = WIDTH,
            height = HEIGHT,
            planeBuffers = arrayOf(
                paddedLuma(),
                ByteBuffer.wrap(byteArrayOf(U00, U01, PADDING, U10, U11)),
                ByteBuffer.wrap(byteArrayOf(V00, V01, PADDING, V10, V11)),
            ),
            rowStrides = intArrayOf(PADDED_ROW_STRIDE, 3, 3),
            pixelStrides = intArrayOf(1, 1, 1),
            nv21 = ByteArray(WIDTH * HEIGHT * 3 / 2) { PADDING },
        )

        assertThat(nv21).isEqualTo(EXPECTED_NV21)
    }

    private fun paddedLuma() = ByteBuffer.wrap(
        LUMA.toList().chunked(WIDTH).flatMap { it + listOf(PADDING, PADDING) }.dropLast(2).toByteArray()
    )

    private companion object {
        const val WIDTH = 4
        const val HEIGHT = 4
        const val PADDED_ROW_STRIDE = 6
        const val PADDING: Byte = -1

        const val U00: Byte = 50
        const val U01: Byte = 51
        const val U10: Byte = 60
        const val U11: Byte = 61
        const val V00: Byte = 100
        const val V01: Byte = 101
        const val V10: Byte = 110
        const val V11: Byte = 111

        val LUMA = ByteArray(WIDTH * HEIGHT) { it.toByte() }
        val EXPECTED_NV21 = LUMA + byteArrayOf(V00, U00, V01, U01, V10, U10, V11, U11)
    }
}
