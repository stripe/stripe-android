package com.stripe.android.paymentelement.embedded.sheet

import android.os.Build
import androidx.compose.ui.test.junit4.v2.createComposeRule
import app.cash.turbine.Turbine
import com.google.common.truth.Truth.assertThat
import com.stripe.android.core.strings.resolvableString
import com.stripe.android.lpmfoundations.paymentmethod.PaymentMethodMetadata
import com.stripe.android.lpmfoundations.paymentmethod.PaymentMethodMetadataFactory
import com.stripe.android.model.PaymentIntentFixtures
import com.stripe.android.paymentsheet.FakeSelectSavedPaymentMethodsInteractor
import com.stripe.android.paymentsheet.PaymentSheet
import com.stripe.android.paymentsheet.analytics.FakeEventReporter
import com.stripe.android.paymentsheet.ui.FakeAddPaymentMethodInteractor
import com.stripe.android.paymentsheet.ui.PrimaryButtonIcon
import com.stripe.android.paymentsheet.ui.PrimaryButtonProcessingState
import com.stripe.android.paymentsheet.utils.EventReporterProvider
import com.stripe.android.paymentsheet.verticalmode.FakePaymentMethodVerticalLayoutInteractor
import com.stripe.android.testing.CoroutineTestRule
import com.stripe.android.testing.createComposeCleanupRule
import com.stripe.android.uicore.StripeTheme
import com.stripe.android.uicore.utils.stateFlowOf
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [Build.VERSION_CODES.Q])
internal class PaymentOptionsScreenProcessingCompletedTest {
    @get:Rule
    val composeRule = createComposeRule()

    @get:Rule
    val composeCleanupRule = createComposeCleanupRule()

    @get:Rule
    val coroutineTestRule = CoroutineTestRule(UnconfinedTestDispatcher())

    @Test
    fun `vertical payment options reports completed processing`() = runScenario { onProcessingCompleted ->
        EmbeddedNavigator.Screen.VerticalPaymentOptions(
            interactor = FakePaymentMethodVerticalLayoutInteractor.create(
                paymentMethodMetadata = createMetadata(PaymentSheet.PaymentMethodLayout.Vertical),
            ),
            sheetActivityState = stateFlowOf(completedState()),
            onContinueClick = {},
            onPrimaryButtonDisabledClick = {},
            onProcessingCompleted = onProcessingCompleted,
        )
    }

    @Test
    fun `horizontal payment options reports completed processing`() = runScenario { onProcessingCompleted ->
        EmbeddedNavigator.Screen.HorizontalPaymentOptions(
            interactor = FakeAddPaymentMethodInteractor(
                initialState = FakeAddPaymentMethodInteractor.createState(
                    createMetadata(PaymentSheet.PaymentMethodLayout.Horizontal),
                ),
            ),
            sheetActivityState = stateFlowOf(completedState()),
            onContinueClick = {},
            onPrimaryButtonDisabledClick = {},
            onProcessingCompleted = onProcessingCompleted,
        )
    }

    @Test
    fun `horizontal saved payment options reports completed processing`() = runScenario { onProcessingCompleted ->
        EmbeddedNavigator.Screen.HorizontalSavedPaymentOptions(
            interactor = FakeSelectSavedPaymentMethodsInteractor(),
            sheetActivityState = stateFlowOf(completedState()),
            mandateText = stateFlowOf(null),
            isContinueButtonVisible = stateFlowOf(true),
            onContinueClick = {},
            onPrimaryButtonDisabledClick = {},
            onProcessingCompleted = onProcessingCompleted,
        )
    }

    private fun runScenario(
        createScreen: (onProcessingCompleted: () -> Unit) -> EmbeddedNavigator.Screen,
    ) = runTest {
        val processingCompletedCalls = Turbine<Unit>()
        val screen = createScreen { processingCompletedCalls.add(Unit) }
        val eventReporter = FakeEventReporter()

        composeRule.setContent {
            EventReporterProvider(eventReporter) {
                StripeTheme {
                    screen.Content(showsWalletsHeader = false)
                }
            }
        }
        // Let the primary button finish its success animation.
        composeRule.mainClock.advanceTimeBy(5_000)
        composeRule.waitForIdle()

        assertThat(processingCompletedCalls.awaitItem()).isEqualTo(Unit)
        processingCompletedCalls.ensureAllEventsConsumed()
        eventReporter.validate()
    }

    private fun completedState() = SheetActivityStateHolder.State(
        primaryButtonLabel = "Pay".resolvableString,
        isEnabled = false,
        processingState = PrimaryButtonProcessingState.Completed,
        isProcessing = true,
        primaryButtonIcon = PrimaryButtonIcon.Lock,
    )

    private fun createMetadata(layout: PaymentSheet.PaymentMethodLayout): PaymentMethodMetadata {
        return PaymentMethodMetadataFactory.create(
            stripeIntent = PaymentIntentFixtures.PI_REQUIRES_PAYMENT_METHOD.copy(
                paymentMethodTypes = listOf("card", "cashapp", "klarna"),
            ),
            paymentMethodLayout = layout,
        )
    }
}
