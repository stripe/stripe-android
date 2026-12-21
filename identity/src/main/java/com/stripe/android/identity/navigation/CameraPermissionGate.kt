package com.stripe.android.identity.navigation

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.navigation.NavController
import com.stripe.android.camera.CameraPermissionEnsureable
import com.stripe.android.identity.ui.LoadingScreen
import com.stripe.android.identity.viewmodel.IdentityViewModel

/** Each camera screen asks for camera access itself, so no screen before it has to. */
@Composable
internal fun CameraPermissionGate(
    navController: NavController,
    identityViewModel: IdentityViewModel,
    cameraPermissionEnsureable: CameraPermissionEnsureable,
    cameraRoute: String,
    offersFileUploadIfDenied: () -> Boolean,
    content: @Composable () -> Unit
) {
    var cameraReady by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        identityViewModel.ensureCameraPermission(
            cameraPermissionEnsureable = cameraPermissionEnsureable,
            screenName = cameraRoute.routeToScreenName(),
            onCameraReady = { cameraReady = true },
            onUserDeniedCameraPermission = {
                navController.navigateTo(
                    CameraPermissionDeniedDestination(
                        offersFileUpload = offersFileUploadIfDenied(),
                        cameraRoute = cameraRoute
                    )
                )
            }
        )
    }

    if (cameraReady) {
        content()
    } else {
        LoadingScreen()
    }
}
