package com.stripe.android.paymentelement.embedded.form

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.click
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.performTouchInput
import app.cash.turbine.Turbine
import com.google.common.truth.Truth.assertThat
import com.stripe.android.core.strings.resolvableString
import com.stripe.android.paymentelement.embedded.sheet.SheetActivityStateHolder
import com.stripe.android.paymentsheet.ui.PrimaryButtonIcon
import com.stripe.android.paymentsheet.ui.PrimaryButtonProcessingState
import com.stripe.android.testing.CoroutineTestRule
import com.stripe.android.testing.createComposeCleanupRule
import com.stripe.paymentelementtestpages.SheetPage
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
internal class FormActivityPrimaryButtonTest {
    @get:Rule
    val composeRule = createComposeRule()

    @get:Rule
    val composeCleanupRule = createComposeCleanupRule()

    @get:Rule
    val coroutineTestRule = CoroutineTestRule(UnconfinedTestDispatcher())

    private val page = SheetPage(composeRule)

    @Test
    fun `disabled form offers validation`() = runScenario {
        page.disabledPrimaryButtonOverlay.assertIsDisplayed().performTouchInput { click() }
        assertThat(disabledClicks.awaitItem()).isEqualTo(Unit)
    }

    @Test
    fun `non-form does not offer disabled clicks`() = runScenario(isFormScreen = false) {
        page.disabledPrimaryButtonOverlay.assertDoesNotExist()
    }

    @Test
    fun `bank override can prevent disabled clicks`() = runScenario(canClickWhileDisabled = false) {
        page.disabledPrimaryButtonOverlay.assertDoesNotExist()
    }

    @Test
    fun `processing prevents disabled clicks`() = runScenario(processing = true) {
        page.disabledPrimaryButtonOverlay.assertDoesNotExist()
    }

    private fun runScenario(
        isFormScreen: Boolean = true,
        canClickWhileDisabled: Boolean = true,
        processing: Boolean = false,
        block: suspend Scenario.() -> Unit,
    ) = runTest {
        val disabledClicks = Turbine<Unit>()
        composeRule.setContent {
            FormActivityPrimaryButton(
                isFormScreen = isFormScreen,
                state = SheetActivityStateHolder.State(
                    primaryButtonLabel = "Continue".resolvableString,
                    isEnabled = false,
                    canClickWhileDisabled = canClickWhileDisabled,
                    processingState = if (processing) {
                        PrimaryButtonProcessingState.Processing
                    } else {
                        PrimaryButtonProcessingState.Idle(null)
                    },
                    isProcessing = processing,
                    primaryButtonIcon = PrimaryButtonIcon.None,
                ),
                onDisabledClick = { disabledClicks.add(Unit) },
                onClick = {},
                onProcessingCompleted = {},
            )
        }
        Scenario(disabledClicks).block()
        disabledClicks.ensureAllEventsConsumed()
    }

    private data class Scenario(val disabledClicks: Turbine<Unit>)
}
