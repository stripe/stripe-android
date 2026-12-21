package com.stripe.android.identity.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.navigation.NavController
import com.stripe.android.camera.AppSettingsOpenable
import com.stripe.android.identity.R
import com.stripe.android.identity.analytics.IdentityAnalyticsRequestFactory
import com.stripe.android.identity.navigation.DocumentUploadDestination
import com.stripe.android.identity.navigation.navigateTo
import com.stripe.android.identity.viewmodel.IdentityViewModel

@Composable
internal fun CameraPermissionDeniedScreen(
    navController: NavController,
    identityViewModel: IdentityViewModel,
    appSettingsOpenable: AppSettingsOpenable,
    offersFileUpload: Boolean
) {
    var openedAppSettings by rememberSaveable { mutableStateOf(false) }

    // Go back only when the user returns from settings. The screen before the camera can open the camera again
    // right away, as the initial loading screen does, and it must ask for access while the app is in front.
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        if (openedAppSettings) {
            openedAppSettings = false
            identityViewModel.screenTracker.screenTransitionStart(
                IdentityAnalyticsRequestFactory.SCREEN_NAME_ERROR
            )
            navController.navigateUp()
        }
    }

    ErrorScreen(
        identityViewModel = identityViewModel,
        title = stringResource(id = R.string.stripe_camera_permission),
        message1 = stringResource(id = R.string.stripe_grant_camera_permission_text),
        message2 = if (offersFileUpload) {
            stringResource(R.string.stripe_upload_file_generic_text)
        } else {
            null
        },
        topButton = if (offersFileUpload) {
            ErrorScreenButton(
                buttonText = stringResource(id = R.string.stripe_file_upload)
            ) {
                identityViewModel.screenTracker.screenTransitionStart(
                    IdentityAnalyticsRequestFactory.SCREEN_NAME_ERROR
                )
                navController.navigateTo(DocumentUploadDestination)
            }
        } else {
            null
        },
        bottomButton = ErrorScreenButton(
            buttonText = stringResource(id = R.string.stripe_app_settings)
        ) {
            identityViewModel.identityAnalyticsRequestFactory.cameraPermissionAppSettingsClicked()
            openedAppSettings = true
            appSettingsOpenable.openAppSettings()
        }
    )
}
