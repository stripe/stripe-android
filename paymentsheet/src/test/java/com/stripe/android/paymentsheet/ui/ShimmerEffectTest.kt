package com.stripe.android.paymentsheet.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Recomposer
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.dp
import com.google.common.truth.Truth.assertThat
import com.stripe.android.testing.createComposeCleanupRule
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
internal class ShimmerEffectTest {
    @get:Rule
    val composeRule = createComposeRule()

    @get:Rule
    val composeCleanupRule = createComposeCleanupRule()

    @Test
    fun `animating the shimmer does not recompose`() {
        composeRule.mainClock.autoAdvance = false
        var contentCompositions = 0

        composeRule.setContent {
            ShimmerEffect(modifier = Modifier.size(60.dp, 40.dp).testTag(TAG)) {
                SideEffect { contentCompositions++ }
                Box(Modifier.fillMaxSize())
            }
        }
        composeRule.waitForIdle()
        val initialContentCompositions = contentCompositions
        val initialChanges = recomposerChangeCount()

        repeat(FRAMES) {
            composeRule.mainClock.advanceTimeBy(FRAME_MS)
        }

        val recompositions = recomposerChangeCount() - initialChanges
        println(
            "ShimmerEffectTest: over $FRAMES frames, recomposer applied $recompositions compositions, " +
                "content recomposed ${contentCompositions - initialContentCompositions} times"
        )
        assertThat(contentCompositions - initialContentCompositions).isEqualTo(0)
        assertThat(recompositions).isEqualTo(0)
    }

    @Test
    fun `shimmer still animates`() {
        composeRule.mainClock.autoAdvance = false
        composeRule.setContent {
            ShimmerEffect(modifier = Modifier.size(60.dp, 40.dp).testTag(TAG)) {
                Box(Modifier.fillMaxSize())
            }
        }
        composeRule.waitForIdle()

        // At ~100ms and ~200ms the gradient band overlaps the 60dp node at different positions.
        composeRule.mainClock.advanceTimeBy(FRAME_MS * 6)
        val first = composeRule.onNodeWithTag(TAG).captureToImage().toPixelMap()
        composeRule.mainClock.advanceTimeBy(FRAME_MS * 6)
        val second = composeRule.onNodeWithTag(TAG).captureToImage().toPixelMap()

        val changed = (0 until first.width).any { x ->
            (0 until first.height).any { y -> first[x, y] != second[x, y] }
        }
        assertThat(changed).isTrue()
    }

    private fun recomposerChangeCount(): Long {
        return Recomposer.runningRecomposers.value.sumOf { it.changeCount }
    }

    private companion object {
        const val TAG = "shimmer"
        const val FRAMES = 30
        const val FRAME_MS = 16L
    }
}
