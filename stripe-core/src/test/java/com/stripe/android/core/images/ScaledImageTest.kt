package com.stripe.android.core.images

import com.google.common.truth.Truth.assertThat
import org.junit.Test

internal class ScaledImageTest {
    @Test
    fun `create returns null for an empty list`() {
        assertThat(ScaledImage.create(emptyList())).isNull()
    }

    @Test
    fun `uses the exact scale when available`() {
        val image = imageWithScales(3, 1, 6)
        assertThat(image.withScale(1)).isEqualTo(UrlImage("1x"))
    }

    @Test
    fun `uses a sufficient scale even when a lower scale is closer`() {
        val image = imageWithScales(3, 6)
        assertThat(image.withScale(4)).isEqualTo(UrlImage("6x"))
    }

    @Test
    fun `uses the smallest of multiple sufficient scales`() {
        val image = imageWithScales(6, 1, 3)
        assertThat(image.withScale(2)).isEqualTo(UrlImage("3x"))
    }

    @Test
    fun `uses the smallest scale below the available range`() {
        val image = imageWithScales(3, 1, 6)
        assertThat(image.withScale(Int.MIN_VALUE)).isEqualTo(UrlImage("1x"))
    }

    @Test
    fun `uses the largest scale above the available range`() {
        val image = imageWithScales(3, 1, 6)
        assertThat(image.withScale(Int.MAX_VALUE)).isEqualTo(UrlImage("6x"))
    }

    private fun imageWithScales(vararg scales: Int): ScaledImage {
        val items = scales.map { scale -> ScaledImage.Item(UrlImage("${scale}x"), scale) }
        return requireNotNull(ScaledImage.create(items)) {
            "Expected a ScaledImage for scales ${scales.contentToString()}, but create returned null."
        }
    }
}
