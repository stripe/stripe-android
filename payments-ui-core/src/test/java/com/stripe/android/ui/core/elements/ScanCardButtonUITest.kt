package com.stripe.android.ui.core.elements

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.assertContentDescriptionEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import app.cash.turbine.ReceiveTurbine
import app.cash.turbine.Turbine
import com.google.common.truth.Truth.assertThat
import com.stripe.android.testing.CoroutineTestRule
import com.stripe.android.testing.createComposeCleanupRule
import com.stripe.android.ui.core.cardscan.FakeCardScanEventsReporter
import com.stripe.android.ui.core.cardscan.LocalCardScanEventsReporter
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
internal class ScanCardButtonUITest {
    @get:Rule
    val composeTestRule = createComposeRule()

    @get:Rule
    val composeCleanupRule = createComposeCleanupRule()

    @get:Rule
    val coroutineTestRule = CoroutineTestRule(UnconfinedTestDispatcher())

    @Test
    fun `tapping Scan card calls onClick`() = runScenario {
        scanButtonShownCall.awaitItem()
        composeTestRule.onNodeWithText("Scan card").performClick()
        clickCalls.awaitItem()
    }

    @Test
    fun `ScanCardButtonUI fires button shown event when visible`() = runScenario {
        composeTestRule.onNodeWithText("Scan card").assertExists()
        assertThat(scanButtonShownCall.awaitItem())
            .isEqualTo(FakeCardScanEventsReporter.ScanButtonShownCall)
    }

    @Test
    fun `rescan button displays and announces Rescan card`() = runScenario(isRescan = true) {
        composeTestRule.onNodeWithText("Rescan card")
            .assertIsDisplayed()
            .assertContentDescriptionEquals("Rescan card")
        scanButtonShownCall.awaitItem()
    }

    private class Scenario(
        val clickCalls: ReceiveTurbine<Unit>,
        val scanButtonShownCall: ReceiveTurbine<FakeCardScanEventsReporter.ScanButtonShownCall>,
    )

    private fun runScenario(
        isRescan: Boolean = false,
        block: suspend Scenario.() -> Unit,
    ) = runTest {
        val clickCalls = Turbine<Unit>()
        val fakeEventsReporter = FakeCardScanEventsReporter()
        val scenario = Scenario(
            clickCalls = clickCalls,
            scanButtonShownCall = fakeEventsReporter.scanButtonShownCalls,
        )

        composeTestRule.setContent {
            CompositionLocalProvider(LocalCardScanEventsReporter provides fakeEventsReporter) {
                ScanCardButtonUI(
                    enabled = true,
                    isRescan = isRescan,
                    onClick = { clickCalls.add(Unit) },
                )
            }
        }
        scenario.block()

        clickCalls.ensureAllEventsConsumed()
        fakeEventsReporter.validate()
    }
}
