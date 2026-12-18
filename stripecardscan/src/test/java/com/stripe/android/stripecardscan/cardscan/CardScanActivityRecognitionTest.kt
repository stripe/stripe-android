package com.stripe.android.stripecardscan.cardscan

import android.graphics.Bitmap
import android.os.Looper
import android.view.View
import android.widget.TextView
import com.google.common.truth.Truth.assertThat
import com.stripe.android.camera.scanui.CameraView
import com.stripe.android.stripecardscan.R
import com.stripe.android.stripecardscan.cardscan.result.MainLoopAggregator
import com.stripe.android.stripecardscan.cardscan.result.MainLoopState
import com.stripe.android.stripecardscan.framework.image.MLImage
import com.stripe.android.stripecardscan.payment.ml.CardOcr
import kotlinx.coroutines.test.runTest
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.android.controller.ActivityController
import kotlin.time.TimeSource

@RunWith(RobolectricTestRunner::class)
internal class CardScanActivityRecognitionTest {
    @Test
    fun `ML Kit reports the card number it found`() = runScenario {
        emit(CardOcr.Prediction(PAN, source = CardOcr.Source.MlKit))

        events.awaitMlKitFoundPan()
    }

    @Test
    fun `ML Kit can report a complete expiry from a frame without a card number`() = runScenario {
        emit(CardOcr.Prediction(null, 3, 2030, CardOcr.Source.MlKit))

        events.awaitMlKitFoundExp()
    }

    @Test
    fun `partial ML Kit expiry without a card number reports no milestone`() = runScenario {
        emit(CardOcr.Prediction(null, expiryMonth = 3, source = CardOcr.Source.MlKit))
    }

    @Test
    fun `a Darknite card number reports its own milestone`() = runScenario {
        emit(CardOcr.Prediction(PAN, 3, 2030, CardOcr.Source.Darknite))

        events.awaitDarkniteFoundPan()
    }

    @Test
    fun `disagreement is reported even when the current frame has no card number`() = runScenario {
        emit(state = MainLoopState.ExpiryWait(clock, pan = PAN, hasModelDisagreement = true))

        events.awaitModelsDisagree()
    }

    @Test
    fun `finding a card shows the found guide and resetting restores the search guide`() = runScenario {
        emit(state = MainLoopState.OcrFound(clock, pan = PAN))
        assertGuide(R.drawable.stripe_card_border_found, instructionsVisible = true)

        listener.onReset()
        idleMain()
        assertGuide(R.drawable.stripe_card_border_not_found, instructionsVisible = true)
    }

    @Test
    fun `waiting for expiry keeps instructions visible and finishing hides them`() = runScenario {
        emit(state = MainLoopState.ExpiryWait(clock, pan = PAN))
        assertGuide(R.drawable.stripe_card_border_found, instructionsVisible = true)

        emit(state = MainLoopState.Finished(clock, pan = PAN))
        assertGuide(R.drawable.stripe_card_border_correct, instructionsVisible = false)
    }

    private class Scenario(
        val root: View,
        val listener: CardScanFlow.Listener,
        val events: FakeCardScansEventReporter.Scenario,
    ) {
        val clock = TimeSource.Monotonic

        suspend fun emit(
            prediction: CardOcr.Prediction = CardOcr.Prediction(null),
            state: MainLoopState = MainLoopState.Initial(clock),
        ) {
            val bitmap = Bitmap.createBitmap(1, 1, Bitmap.Config.ARGB_8888)
            val frame = CardOcr.Input(MLImage(bitmap), bitmap)
            listener.onInterimResult(MainLoopAggregator.InterimResult(prediction, frame, state))
            idleMain()
        }

        fun assertGuide(borderResource: Int, instructionsVisible: Boolean) {
            val border = root.findViewById<CameraView>(R.id.camera_view).viewFinderBorderView
            val instructions = root.findViewById<TextView>(R.id.instructions)
            assertThat(shadowOf(border.drawable).createdFromResId).isEqualTo(borderResource)
            assertThat(instructions.visibility == View.VISIBLE).isEqualTo(instructionsVisible)
        }

        fun idleMain() = shadowOf(Looper.getMainLooper()).idle()
    }

    private fun runScenario(test: suspend Scenario.() -> Unit) = runTest {
        FakeCardScansEventReporter.test {
            val flow = FakeCardScanFlow()
            ActivityController.of(CardScanActivity(scanFlowFactory = flow.factory)).setup().use { host ->
                val activity = host.get()
                activity.cardScanEventsReporter = eventsReporter
                Scenario(activity.window.decorView, flow.listeners.awaitItem(), this).test()
            }
            flow.cancellations.awaitItem()
            flow.ensureAllEventsConsumed()
        }
    }

    private companion object {
        const val PAN = "4242424242424242"
    }
}
