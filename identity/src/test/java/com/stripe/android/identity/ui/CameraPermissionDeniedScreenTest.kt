package com.stripe.android.identity.ui

import android.os.Build
import androidx.activity.ComponentActivity
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.lifecycle.Lifecycle
import androidx.navigation.NavController
import androidx.navigation.NavOptionsBuilder
import com.stripe.android.camera.AppSettingsOpenable
import com.stripe.android.identity.TestApplication
import com.stripe.android.identity.analytics.IdentityAnalyticsRequestFactory
import com.stripe.android.identity.analytics.IdentityAnalyticsRequestFactory.Companion.SCREEN_NAME_ERROR
import com.stripe.android.identity.analytics.ScreenTracker
import com.stripe.android.identity.navigation.DocumentUploadDestination
import com.stripe.android.identity.viewmodel.IdentityViewModel
import com.stripe.android.testing.createComposeCleanupRule
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.kotlin.any
import org.mockito.kotlin.doReturn
import org.mockito.kotlin.eq
import org.mockito.kotlin.mock
import org.mockito.kotlin.never
import org.mockito.kotlin.verify
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(application = TestApplication::class, sdk = [Build.VERSION_CODES.Q])
class CameraPermissionDeniedScreenTest {
    @get:Rule
    val composeTestRule = createAndroidComposeRule<ComponentActivity>()

    @get:Rule
    val composeCleanupRule = createComposeCleanupRule()

    private val mockNavController = mock<NavController>()
    private val mockScreenTracker = mock<ScreenTracker>()
    private val mockIdentityViewModel = mock<IdentityViewModel> {
        on { screenTracker } doReturn mockScreenTracker
        on { identityAnalyticsRequestFactory } doReturn mock<IdentityAnalyticsRequestFactory>()
    }
    private val mockAppSettingsOpenable = mock<AppSettingsOpenable>()

    @Test
    fun `app settings goes back only after the user returns from settings`() {
        setCameraPermissionDeniedScreen(offersFileUpload = false)

        composeTestRule.onNodeWithTag(ErrorBottomButtonTag).performClick()

        verify(mockAppSettingsOpenable).openAppSettings()
        verify(mockNavController, never()).navigateUp()

        // When the user leaves for settings and comes back
        composeTestRule.activityRule.scenario.moveToState(Lifecycle.State.CREATED)
        composeTestRule.activityRule.scenario.moveToState(Lifecycle.State.RESUMED)
        composeTestRule.waitForIdle()

        verify(mockScreenTracker).screenTransitionStart(eq(SCREEN_NAME_ERROR), any())
        verify(mockNavController).navigateUp()
    }

    @Test
    fun `file upload opens document upload when offered`() {
        setCameraPermissionDeniedScreen(offersFileUpload = true)

        composeTestRule.onNodeWithTag(ErrorTopButtonTag).performClick()

        verify(mockNavController).navigate(
            eq(DocumentUploadDestination.routeWithArgs),
            any<NavOptionsBuilder.() -> Unit>()
        )
    }

    @Test
    fun `file upload is hidden when not offered`() {
        setCameraPermissionDeniedScreen(offersFileUpload = false)

        composeTestRule.onNodeWithTag(ErrorTopButtonTag).assertDoesNotExist()
    }

    private fun setCameraPermissionDeniedScreen(offersFileUpload: Boolean) {
        composeTestRule.setContent {
            CameraPermissionDeniedScreen(
                navController = mockNavController,
                identityViewModel = mockIdentityViewModel,
                appSettingsOpenable = mockAppSettingsOpenable,
                offersFileUpload = offersFileUpload
            )
        }
    }
}
