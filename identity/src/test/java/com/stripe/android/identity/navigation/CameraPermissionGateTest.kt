package com.stripe.android.identity.navigation

import android.os.Build
import androidx.compose.foundation.layout.Box
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.navigation.NavController
import androidx.navigation.NavOptionsBuilder
import androidx.navigation.navOptions
import com.google.common.truth.Truth.assertThat
import com.stripe.android.camera.CameraPermissionEnsureable
import com.stripe.android.identity.TestApplication
import com.stripe.android.identity.analytics.IdentityAnalyticsRequestFactory.Companion.SCREEN_NAME_SELFIE
import com.stripe.android.identity.viewmodel.IdentityViewModel
import com.stripe.android.testing.createComposeCleanupRule
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.kotlin.any
import org.mockito.kotlin.argumentCaptor
import org.mockito.kotlin.eq
import org.mockito.kotlin.mock
import org.mockito.kotlin.verify
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(application = TestApplication::class, sdk = [Build.VERSION_CODES.Q])
class CameraPermissionGateTest {
    @get:Rule
    val composeTestRule = createComposeRule()

    @get:Rule
    val composeCleanupRule = createComposeCleanupRule()

    private val mockNavController = mock<NavController>()
    private val mockIdentityViewModel = mock<IdentityViewModel>()
    private val mockCameraPermissionEnsureable = mock<CameraPermissionEnsureable>()

    @Test
    fun `camera content shows only after camera access is granted`() {
        setCameraPermissionGate()
        composeTestRule.onNodeWithTag(CAMERA_CONTENT_TAG).assertDoesNotExist()

        val onCameraReadyCaptor = argumentCaptor<() -> Unit>()
        verify(mockIdentityViewModel).ensureCameraPermission(
            eq(mockCameraPermissionEnsureable),
            eq(SCREEN_NAME_SELFIE),
            onCameraReadyCaptor.capture(),
            any()
        )
        composeTestRule.runOnIdle { onCameraReadyCaptor.firstValue.invoke() }

        composeTestRule.onNodeWithTag(CAMERA_CONTENT_TAG).assertExists()
    }

    @Test
    fun `denying camera access replaces the camera screen with the permission screen`() {
        setCameraPermissionGate()

        val onUserDeniedCaptor = argumentCaptor<() -> Unit>()
        verify(mockIdentityViewModel).ensureCameraPermission(any(), any(), any(), onUserDeniedCaptor.capture())
        composeTestRule.runOnIdle { onUserDeniedCaptor.firstValue.invoke() }

        val navOptionsCaptor = argumentCaptor<NavOptionsBuilder.() -> Unit>()
        verify(mockNavController).navigate(
            eq(
                CameraPermissionDeniedDestination(
                    offersFileUpload = false,
                    cameraRoute = SelfieDestination.ROUTE.route
                ).routeWithArgs
            ),
            navOptionsCaptor.capture()
        )
        val navOptions = navOptions(navOptionsCaptor.firstValue)
        assertThat(navOptions.popUpToRoute).isEqualTo(SelfieDestination.ROUTE.route)
        assertThat(navOptions.isPopUpToInclusive()).isTrue()
        composeTestRule.onNodeWithTag(CAMERA_CONTENT_TAG).assertDoesNotExist()
    }

    @Test
    fun `the file upload offer is read when the user denies camera access`() {
        // Given a session that isn't known to allow upload when the camera screen opens
        var sessionAllowsUpload = false
        setCameraPermissionGate(cameraRoute = DocumentScanDestination.ROUTE.route) { sessionAllowsUpload }
        val onUserDeniedCaptor = argumentCaptor<() -> Unit>()
        verify(mockIdentityViewModel).ensureCameraPermission(any(), any(), any(), onUserDeniedCaptor.capture())

        // When the session turns out to allow upload before the user denies access
        sessionAllowsUpload = true
        composeTestRule.runOnIdle { onUserDeniedCaptor.firstValue.invoke() }

        // Then the camera permission screen offers file upload
        verify(mockNavController).navigate(
            eq(
                CameraPermissionDeniedDestination(
                    offersFileUpload = true,
                    cameraRoute = DocumentScanDestination.ROUTE.route
                ).routeWithArgs
            ),
            any<NavOptionsBuilder.() -> Unit>()
        )
    }

    private fun setCameraPermissionGate(
        cameraRoute: String = SelfieDestination.ROUTE.route,
        offersFileUploadIfDenied: () -> Boolean = { false }
    ) {
        composeTestRule.setContent {
            CameraPermissionGate(
                navController = mockNavController,
                identityViewModel = mockIdentityViewModel,
                cameraPermissionEnsureable = mockCameraPermissionEnsureable,
                cameraRoute = cameraRoute,
                offersFileUploadIfDenied = offersFileUploadIfDenied
            ) {
                Box(modifier = Modifier.testTag(CAMERA_CONTENT_TAG))
            }
        }
        composeTestRule.waitForIdle()
    }

    private companion object {
        const val CAMERA_CONTENT_TAG = "CameraContent"
    }
}
