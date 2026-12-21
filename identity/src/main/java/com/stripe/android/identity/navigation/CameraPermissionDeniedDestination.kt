package com.stripe.android.identity.navigation

import androidx.navigation.NavBackStackEntry
import androidx.navigation.NavType
import androidx.navigation.navArgument

internal class CameraPermissionDeniedDestination(
    offersFileUpload: Boolean,
    cameraRoute: String
) : IdentityTopLevelDestination(
    // Replace the camera screen, so Back returns to the screen that opened the camera.
    popUpToParam = PopUpToParam(
        route = cameraRoute,
        inclusive = true
    )
) {
    override val destinationRoute = ROUTE
    override val routeWithArgs = destinationRoute.withParams(
        ARG_OFFERS_FILE_UPLOAD to offersFileUpload
    )

    companion object {
        const val CAMERA_PERMISSION_DENIED = "CameraPermissionDenied"
        const val ARG_OFFERS_FILE_UPLOAD = "offersFileUpload"

        val ROUTE = object : DestinationRoute() {
            override val routeBase = CAMERA_PERMISSION_DENIED

            override val arguments = listOf(
                navArgument(ARG_OFFERS_FILE_UPLOAD) {
                    type = NavType.BoolType
                }
            )
        }

        fun offersFileUpload(backStackEntry: NavBackStackEntry) =
            backStackEntry.getBooleanArgument(ARG_OFFERS_FILE_UPLOAD)
    }
}
