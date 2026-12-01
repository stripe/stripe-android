package com.stripe.android.identity

import android.content.pm.ActivityInfo
import android.content.res.Configuration
import android.os.Build
import com.google.common.truth.Truth.assertThat
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [Build.VERSION_CODES.Q])
internal class IdentityActivityOrientationTest {
    @Test
    @Config(qualifiers = "sw599dp-land")
    fun `phone is locked to portrait even when held in landscape`() = runScenario {
        activity.restrictOrientationOnPhones(activity.resources.configuration)

        assertThat(activity.requestedOrientation).isEqualTo(ActivityInfo.SCREEN_ORIENTATION_PORTRAIT)
    }

    @Test
    @Config(qualifiers = "sw360dp")
    fun `unfolding to a large screen releases the portrait lock`() = runScenario {
        activity.restrictOrientationOnPhones(activity.resources.configuration)
        assertThat(activity.requestedOrientation).isEqualTo(ActivityInfo.SCREEN_ORIENTATION_PORTRAIT)

        val unfolded = Configuration(activity.resources.configuration).apply {
            smallestScreenWidthDp = 673
        }
        activity.restrictOrientationOnPhones(unfolded)

        assertThat(activity.requestedOrientation).isEqualTo(ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED)
    }

    private fun runScenario(block: Scenario.() -> Unit) {
        Robolectric.buildActivity(IdentityActivity::class.java).use { controller ->
            Scenario(controller.get()).apply(block)
        }
    }

    private data class Scenario(val activity: IdentityActivity)
}
