package com.stripe.android.stripecardscan.cardscan

import android.Manifest
import android.app.Application
import android.content.pm.PackageManager
import android.os.Looper
import androidx.test.core.app.ApplicationProvider
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.test.runTest
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.android.controller.ActivityController

@RunWith(RobolectricTestRunner::class)
internal class CardScanActivityLifecycleTest {
    @Test
    fun `resuming a bound scanner reuses recognition and destroy cancels it`() = runTest {
        val camera = FakeCardScanCamera()
        val interpreter = FakeInterpreterInitializer()
        val flow = FakeCardScanFlow()
        val activity = CardScanActivity(
            cameraFactory = camera.factory,
            scanFlowFactory = flow.factory,
            interpreter = interpreter,
        )
        val main = shadowOf(Looper.getMainLooper())

        launchScannerWithCameraPermission(activity).use { host ->
            assertThat(camera.bindings.awaitItem()).isSameInstanceAs(host.get())
            assertThat(camera.torchChanges.awaitItem()).isFalse()
            interpreter.initializations.awaitItem().invoke()
            main.idle()
            flow.listeners.awaitItem()
            assertThat(flow.starts.awaitItem()).isSameInstanceAs(camera.frames)

            host.pause().resume()
            main.idle()
            assertThat(camera.torchChanges.awaitItem()).isFalse()
            camera.bindings.expectNoEvents()
            interpreter.initializations.expectNoEvents()
            flow.starts.expectNoEvents()
            flow.cancellations.expectNoEvents()
        }

        assertThat(camera.torchChanges.awaitItem()).isFalse()
        camera.ensureAllEventsConsumed()
        flow.cancellations.awaitItem()
        flow.ensureAllEventsConsumed()
        interpreter.initializations.ensureAllEventsConsumed()
    }
}

internal fun launchScannerWithCameraPermission(
    activity: CardScanActivity,
): ActivityController<CardScanActivity> {
    val application = ApplicationProvider.getApplicationContext<Application>()
    shadowOf(application.packageManager).setSystemFeature(PackageManager.FEATURE_CAMERA_ANY, true)
    shadowOf(application).grantPermissions(Manifest.permission.CAMERA)
    val host = ActivityController.of(activity).setup()
    shadowOf(Looper.getMainLooper()).idle()
    host.get().window.decorView.viewTreeObserver.dispatchOnPreDraw()
    return host
}
