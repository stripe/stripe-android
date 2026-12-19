package com.stripe.android.ui.core.elements

import androidx.compose.foundation.layout.padding
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.stripe.android.screenshottesting.PaparazziRule
import org.junit.Rule
import org.junit.Test

internal class InlineCardScanElementScreenshotTest {
    @get:Rule
    val paparazziRule = PaparazziRule(boxModifier = Modifier.padding(8.dp))

    @Test
    fun testManualEntryButton() {
        paparazziRule.snapshot {
            InlineCardScanElement(enabled = true, onEnterManually = {})
        }
    }
}
