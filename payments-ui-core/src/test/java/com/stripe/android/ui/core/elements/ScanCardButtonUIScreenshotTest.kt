package com.stripe.android.ui.core.elements

import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.stripe.android.screenshottesting.PaparazziRule
import com.stripe.android.ui.core.cardscan.FakeCardScanEventsReporter
import com.stripe.android.ui.core.cardscan.LocalCardScanEventsReporter
import org.junit.Rule
import org.junit.Test

internal class ScanCardButtonUIScreenshotTest {
    @get:Rule
    val paparazziRule = PaparazziRule(boxModifier = Modifier.padding(8.dp))

    @Test
    fun testRescanCard() {
        paparazziRule.snapshot {
            CompositionLocalProvider(LocalCardScanEventsReporter provides FakeCardScanEventsReporter()) {
                ScanCardButtonUI(enabled = true, isRescan = true, onClick = {})
            }
        }
    }
}
