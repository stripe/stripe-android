package com.stripe.android.paymentsheet.example.samples.ui.shared

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.material.Snackbar
import androidx.compose.material.SnackbarHost
import androidx.compose.material.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color

/**
 * Shows the status messages sent to [hostState] in a snackbar at the bottom of the screen.
 */
@Composable
internal fun StatusSnackbarHost(
    hostState: SnackbarHostState,
    modifier: Modifier = Modifier,
) {
    Box(
        contentAlignment = Alignment.BottomCenter,
        modifier = modifier.fillMaxSize(),
    ) {
        SnackbarHost(
            hostState = hostState,
            modifier = Modifier.navigationBarsPadding(),
        ) { snackbarData ->
            Snackbar(
                snackbarData = snackbarData,
                backgroundColor = Color.Black,
                contentColor = Color.White,
            )
        }
    }
}
