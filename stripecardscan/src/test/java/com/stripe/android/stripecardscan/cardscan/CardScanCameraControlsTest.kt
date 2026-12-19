package com.stripe.android.stripecardscan.cardscan

import android.graphics.PointF
import android.view.MotionEvent
import android.view.View
import android.widget.ImageView
import com.google.common.truth.Truth.assertThat
import com.stripe.android.camera.scanui.CameraView
import com.stripe.android.stripecardscan.R
import kotlinx.coroutines.test.runTest
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.android.controller.ActivityController

@RunWith(RobolectricTestRunner::class)
internal class CardScanCameraControlsTest {
    @Test
    fun `torch button toggles the camera torch and its icon`() = runScenario { host, camera ->
        val button = host.get().findViewById<ImageView>(R.id.torch_button)
        button.performClick()
        assertThat(camera.torchChanges.awaitItem()).isTrue()
        assertThat(shadowOf(button.drawable).createdFromResId).isEqualTo(R.drawable.stripe_flash_on_dark)

        button.performClick()
        assertThat(camera.torchChanges.awaitItem()).isFalse()
        assertThat(shadowOf(button.drawable).createdFromResId).isEqualTo(R.drawable.stripe_flash_off_dark)
    }

    @Test
    fun `swap button switches the camera`() = runScenario { host, camera ->
        host.get().findViewById<View>(R.id.swap_camera_button).performClick()

        camera.cameraChanges.awaitItem()
    }

    @Test
    fun `touching the card guide focuses the camera at the touched preview point`() = runScenario { host, camera ->
        val border = host.get().findViewById<CameraView>(R.id.camera_view).viewFinderBorderView
        val x = 20f
        val y = 30f
        val touch = MotionEvent.obtain(0, 0, MotionEvent.ACTION_DOWN, x, y, 0)
        try {
            border.dispatchTouchEvent(touch)
        } finally {
            touch.recycle()
        }

        assertThat(camera.focusPoints.awaitItem()).isEqualTo(PointF(border.left + x, border.top + y))
    }

    @Test
    fun `pausing switches off a torch the customer turned on`() = runScenario { host, camera ->
        host.get().findViewById<View>(R.id.torch_button).performClick()
        assertThat(camera.torchChanges.awaitItem()).isTrue()

        host.pause()
        assertThat(camera.torchChanges.awaitItem()).isFalse()
        host.resume()
    }

    private fun runScenario(test: suspend (ActivityController<CardScanActivity>, FakeCardScanCamera) -> Unit) =
        runTest {
            val camera = FakeCardScanCamera()
            val interpreter = FakeInterpreterInitializer()
            val activity = CardScanActivity(cameraFactory = camera.factory, interpreter = interpreter)
            launchScannerWithCameraPermission(activity).use { host ->
                assertThat(camera.bindings.awaitItem()).isSameInstanceAs(host.get())
                assertThat(camera.torchChanges.awaitItem()).isFalse()
                interpreter.initializations.awaitItem()
                test(host, camera)
            }
            assertThat(camera.torchChanges.awaitItem()).isFalse()
            camera.ensureAllEventsConsumed()
            interpreter.initializations.ensureAllEventsConsumed()
        }
}
