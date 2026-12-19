package com.stripe.android.stripecardscan.cardscan

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.DialogInterface
import android.content.pm.PackageManager
import android.os.Looper
import android.view.View
import android.view.WindowManager
import android.widget.TextView
import androidx.appcompat.app.AlertDialog
import androidx.lifecycle.Lifecycle
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import com.google.common.truth.Truth.assertThat
import com.stripe.android.camera.scanui.CameraView
import com.stripe.android.core.utils.getParcelableResultExtra
import com.stripe.android.stripecardscan.R
import com.stripe.android.stripecardscan.cardscan.exception.UnknownScanException
import com.stripe.android.stripecardscan.payment.card.ScannedCard
import com.stripe.android.stripecardscan.scanui.CancellationReason
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.shadows.ShadowDialog
import com.stripe.android.camera.R as CameraR

@RunWith(RobolectricTestRunner::class)
internal class CardScanActivityTest {
    @Test
    fun `scanSucceeded event is sent on scan completion`() = testScenario {
        activityScenario.onActivity { activity ->
            activity.cardScanEventsReporter = eventsReporter
            activity.resultListener.cardScanComplete(ScannedCard(""))
        }

        eventReporterScenario.awaitScanSucceeded()
    }

    @Test
    fun `scanFailed event is sent on scan failed`() = testScenario {
        val error = Throwable("oops")

        activityScenario.onActivity { activity ->
            activity.cardScanEventsReporter = eventsReporter
            activity.resultListener.failed(error)
        }

        assertThat(eventReporterScenario.awaitScanFailed()).isEqualTo(error)
    }

    @Test
    fun `scanCancelled event is sent on cancellation`() = testScenario {
        activityScenario.onActivity { activity ->
            activity.cardScanEventsReporter = eventsReporter
            activity.resultListener.userCanceled(CancellationReason.Back)
        }

        eventReporterScenario.awaitScanCancelled()
    }

    @Test
    fun `scanStarted event is sent on scan started`() = testScenario {
        activityScenario.onActivity { activity ->
            activity.cardScanEventsReporter = eventsReporter
            scope.launch {
                activity.onCameraStreamAvailable(flowOf())
            }
        }

        eventReporterScenario.awaitScanStarted()
    }

    @Test
    fun `camera preview fills the activity content`() = withScanner {
        onActivity { activity ->
            val content = activity.findViewById<View>(android.R.id.content)
            val preview = activity.findViewById<CameraView>(R.id.camera_view).previewFrame

            assertThat(content.width).isGreaterThan(0)
            assertThat(content.height).isGreaterThan(0)
            assertThat(preview.isShown).isTrue()
            assertThat(preview.width).isEqualTo(content.width)
            assertThat(preview.height).isEqualTo(content.height)
        }
    }

    @Test
    fun `scanner opens with the card guide and instructions visible`() = withScanner {
        onActivity { activity ->
            val border = activity.findViewById<CameraView>(R.id.camera_view).viewFinderBorderView
            val instructions = activity.findViewById<TextView>(R.id.instructions)

            assertThat(border.isShown).isTrue()
            assertThat(shadowOf(border.drawable).createdFromResId)
                .isEqualTo(R.drawable.stripe_card_border_not_found)
            assertThat(instructions.isShown).isTrue()
            assertThat(instructions.text.toString())
                .isEqualTo(activity.getString(R.string.stripe_card_scan_instructions))
        }
    }

    @Test
    fun `Back returns a Back cancellation to the caller`() = withScanner {
        onActivity { it.onBackPressedDispatcher.onBackPressed() }

        assertThat(canceledResult()).isEqualTo(CardScanSheetResult.Canceled(CancellationReason.Back))
    }

    @Test
    fun `close button returns a Closed cancellation to the caller`() = withScanner {
        onActivity { it.findViewById<View>(R.id.close_button).performClick() }

        assertThat(canceledResult()).isEqualTo(CardScanSheetResult.Canceled(CancellationReason.Closed))
    }

    @Test
    fun `resuming restores the secure window and keeps the screen on`() = withScanner {
        val flags = WindowManager.LayoutParams.FLAG_SECURE or WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON
        moveToState(Lifecycle.State.CREATED)
        onActivity {
            it.window.clearFlags(flags)
            assertThat(it.window.attributes.flags and flags).isEqualTo(0)
        }

        moveToState(Lifecycle.State.RESUMED)

        onActivity { assertThat(it.window.attributes.flags and flags).isEqualTo(flags) }
    }

    @Test
    fun `denying the requested camera permission returns a permission cancellation`() = withScanner {
        onActivity { activity ->
            val request = shadowOf(activity).lastRequestedPermission
            assertThat(request.requestedPermissions.asList()).containsExactly(Manifest.permission.CAMERA)
            activity.onRequestPermissionsResult(
                request.requestCode, request.requestedPermissions, intArrayOf(PackageManager.PERMISSION_DENIED)
            )
        }

        assertThat(canceledResult())
            .isEqualTo(CardScanSheetResult.Canceled(CancellationReason.CameraPermissionDenied))
    }

    @Test
    fun `acknowledging the unsupported camera dialog returns a failure`() = withScanner(hasCamera = false) {
        onActivity { activity ->
            val dialog = ShadowDialog.getLatestDialog() as AlertDialog
            assertThat(dialog.isShowing).isTrue()
            val message = dialog.findViewById<TextView>(android.R.id.message)
            assertThat(message?.text?.toString())
                .isEqualTo(activity.getString(CameraR.string.stripe_error_camera_unsupported))
            dialog.getButton(DialogInterface.BUTTON_POSITIVE).performClick()
            shadowOf(Looper.getMainLooper()).idle()
        }

        val failure = canceledResult() as CardScanSheetResult.Failed
        assertThat(failure.error).isInstanceOf(UnknownScanException::class.java)
    }

    private fun withScanner(
        hasCamera: Boolean = true,
        test: ActivityScenario<CardScanActivity>.() -> Unit,
    ) {
        val context = ApplicationProvider.getApplicationContext<Context>()
        shadowOf(context.packageManager).setSystemFeature(PackageManager.FEATURE_CAMERA_ANY, hasCamera)
        ActivityScenario.launchActivityForResult(CardScanActivity::class.java).use { it.test() }
    }

    private fun ActivityScenario<CardScanActivity>.canceledResult(): CardScanSheetResult? {
        val activityResult = result
        assertThat(activityResult.resultCode).isEqualTo(Activity.RESULT_CANCELED)
        return activityResult.resultData.getParcelableResultExtra(INTENT_PARAM_RESULT, CardScanSheetResult::class.java)
    }

    private fun testScenario(test: suspend TestParams.() -> Unit) = runTest {
        FakeCardScansEventReporter.test {
            val activityScenario = ActivityScenario.launch(CardScanActivity::class.java)
            val params = TestParams(
                activityScenario = activityScenario,
                eventReporterScenario = this,
                scope = this@runTest
            )
            test(params)
        }
    }

    private data class TestParams(
        val activityScenario: ActivityScenario<CardScanActivity>,
        val eventReporterScenario: FakeCardScansEventReporter.Scenario,
        val scope: TestScope
    ) {
        val eventsReporter = eventReporterScenario.eventsReporter
    }
}
