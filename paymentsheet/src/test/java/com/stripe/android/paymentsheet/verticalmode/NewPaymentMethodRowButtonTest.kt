package com.stripe.android.paymentsheet.verticalmode

import android.os.Build
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import app.cash.turbine.Turbine
import com.stripe.android.lpmfoundations.paymentmethod.PaymentMethodMetadataFactory
import com.stripe.android.lpmfoundations.paymentmethod.definitions.AffirmDefinition
import com.stripe.android.testing.CoroutineTestRule
import com.stripe.android.testing.FakeStripeImageLoader
import com.stripe.android.testing.createComposeCleanupRule
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [Build.VERSION_CODES.Q])
internal class NewPaymentMethodRowButtonTest {
    @get:Rule
    val composeRule = createComposeRule()

    @get:Rule
    val composeCleanupRule = createComposeCleanupRule()

    @get:Rule
    val coroutineTestRule = CoroutineTestRule(UnconfinedTestDispatcher())

    @Test
    fun `subtitle stays visible before and after selection`() = runScenario {
        subtitle().assertIsDisplayed()

        row().performClick()
        calls.awaitItem()
        calls.expectNoEvents()
        composeRule.runOnIdle { isSelected.value = true }
        subtitle().assertIsDisplayed()

        row().performClick()
        calls.awaitItem()
        calls.expectNoEvents()
        subtitle().assertIsDisplayed()
    }

    @Test
    fun `disabled click does not select row`() = runScenario(isEnabled = false) {
        subtitle().assertIsDisplayed()
        row().assertIsNotEnabled().performClick()

        calls.expectNoEvents()
        subtitle().assertIsDisplayed()
    }

    private fun runScenario(
        isEnabled: Boolean = true,
        block: suspend Scenario.() -> Unit,
    ) = runTest {
        val calls = Turbine<Unit>()
        val isSelected = mutableStateOf(false)
        val metadata = PaymentMethodMetadataFactory.create()
        val paymentMethod = AffirmDefinition.uiDefinitionFactory(metadata).createSupportedPaymentMethod(metadata)
            .asDisplayablePaymentMethod(
                customerSavedPaymentMethods = emptyList(),
                incentive = null,
                onClick = { calls.add(Unit) },
            )
        val imageLoader = FakeStripeImageLoader()
        composeRule.setContent {
            NewPaymentMethodRowButton(
                isEnabled = isEnabled,
                isSelected = isSelected.value,
                displayablePaymentMethod = paymentMethod,
                imageLoader = imageLoader,
            )
        }
        Scenario(isSelected, calls).block()
        calls.ensureAllEventsConsumed()
        imageLoader.ensureAllEventsConsumed()
    }

    private fun row() = composeRule.onNodeWithTag("${TEST_TAG_NEW_PAYMENT_METHOD_ROW_BUTTON}_affirm")

    private fun subtitle() = composeRule.onNodeWithText("Pay over time with Affirm")

    private data class Scenario(
        val isSelected: MutableState<Boolean>,
        val calls: Turbine<Unit>,
    )
}
