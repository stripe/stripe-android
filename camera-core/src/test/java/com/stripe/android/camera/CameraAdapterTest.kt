package com.stripe.android.camera

import android.graphics.PointF
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class CameraAdapterTest {

    @Test
    fun `a frame that no collector receives is reported as not delivered`() {
        // Given no collector waits for frames
        val adapter = FakeCameraAdapter()

        // When a frame is sent
        val delivered = adapter.send("frame")

        // Then the caller learns it can free the frame
        assertThat(delivered).isFalse()
    }

    @Test
    fun `a frame that a collector receives is reported as delivered`() = runTest {
        // Given a collector waits for the next frame
        val adapter = FakeCameraAdapter()
        val received = async(start = CoroutineStart.UNDISPATCHED) { adapter.getImageStream().first() }

        // When a frame is sent
        val delivered = adapter.send("frame")

        // Then the caller learns the collector owns the frame
        assertThat(delivered).isTrue()
        assertThat(received.await()).isEqualTo("frame")
    }

    private class FakeCameraAdapter : CameraAdapter<String>() {
        override val implementationName = "fake"

        fun send(image: String) = sendImageToStream(image)

        override fun withFlashSupport(task: (Boolean) -> Unit) = Unit
        override fun setTorchState(on: Boolean) = Unit
        override fun isTorchOn() = false
        override fun withSupportsMultipleCameras(task: (Boolean) -> Unit) = Unit
        override fun changeCamera() = Unit
        override fun getCurrentCamera() = 0
        override fun setFocus(point: PointF) = Unit
    }
}
