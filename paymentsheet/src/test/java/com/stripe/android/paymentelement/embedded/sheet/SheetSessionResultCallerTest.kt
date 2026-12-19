package com.stripe.android.paymentelement.embedded.sheet

import android.app.Activity
import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.result.ActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import app.cash.turbine.Turbine
import com.google.common.truth.Truth.assertThat
import com.stripe.android.common.ui.PaymentElementActivityResultCaller
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
internal class SheetSessionResultCallerTest {
    @Test
    fun `pending result from one activity is delivered to the next instance`() {
        val controller = Robolectric.buildActivity(ComponentActivity::class.java).create()
        val activity = controller.get()
        val caller = PaymentElementActivityResultCaller("EmbeddedSheetActivity", activity)
        val launcher = caller.registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { }
        launcher.launch(Intent("test"))
        val saved = Bundle()
        activity.activityResultRegistry.onSaveInstanceState(saved)
        assertThat(saved.getStringArrayList("KEY_COMPONENT_ACTIVITY_REGISTERED_KEYS"))
            .containsExactly("EmbeddedSheetActivity_${ActivityResultContracts.StartActivityForResult::class.java.name}")
        val requestCode = requireNotNull(saved.getIntegerArrayList("KEY_COMPONENT_ACTIVITY_REGISTERED_RCS")).single()
        launcher.unregister()
        activity.activityResultRegistry.dispatchResult(
            requestCode, Activity.RESULT_OK, Intent().putExtra("restored", true),
        )
        activity.activityResultRegistry.onSaveInstanceState(saved)
        controller.destroy()

        val nextController = Robolectric.buildActivity(ComponentActivity::class.java).create()
        val nextActivity = nextController.get()
        nextActivity.activityResultRegistry.onRestoreInstanceState(saved)
        val results = Turbine<ActivityResult>()
        val nextCaller = PaymentElementActivityResultCaller("EmbeddedSheetActivity", nextActivity)
        nextCaller.registerForActivityResult(ActivityResultContracts.StartActivityForResult(), results::add)

        val result = results.takeItem()
        assertThat(result.resultCode).isEqualTo(Activity.RESULT_OK)
        assertThat(result.data?.getBooleanExtra("restored", false)).isTrue()
        results.ensureAllEventsConsumed()
        nextController.destroy()
    }
}
