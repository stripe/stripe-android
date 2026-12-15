package com.stripe.android.ui.core.cardscan

import androidx.activity.compose.LocalActivityResultRegistryOwner
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.core.app.ActivityOptionsCompat
import com.stripe.android.core.ApiConfiguration
import com.stripe.android.ui.core.cardscan.CardScanGoogleLauncher.Companion.rememberCardScanGoogleLauncher
import com.stripe.android.ui.core.cardscan.CardScanStripeLauncher.Companion.rememberCardScanStripeLauncher
import com.stripe.android.uicore.utils.AnimationConstants

@Composable
internal fun rememberCardScanLauncher(
    isStripeCardScanAllowed: Boolean = false,
    isGoogleCardScanAllowed: Boolean,
    enableMlKitCardScan: Boolean = false,
    disableSsdOcrCardScan: Boolean = false,
    apiConfiguration: ApiConfiguration.State,
    onResult: (CardScanResult) -> Unit,
    isStripeCardScanAvailable: IsStripeCardScanAvailable = DefaultIsStripeCardScanAvailable(),
): CardScanLauncher? {
    // Only create launcher if ActivityResultRegistry is available (e.g., not in screenshot tests)
    LocalActivityResultRegistryOwner.current ?: return null

    val eventsReporter = LocalCardScanEventsReporter.current
    val elementsSessionId = LocalElementsSessionId.current

    val hasActiveStripeScanner = !disableSsdOcrCardScan || enableMlKitCardScan
    return if (isStripeCardScanAllowed && isStripeCardScanAvailable() && hasActiveStripeScanner) {
        rememberCardScanStripeLauncher(
            eventsReporter = eventsReporter,
            apiConfiguration = apiConfiguration,
            enableMlKitCardScan = enableMlKitCardScan,
            elementsSessionId = elementsSessionId,
            disableSsdOcrCardScan = disableSsdOcrCardScan,
            onResult = onResult,
        )
    } else if (isGoogleCardScanAllowed) {
        val context = LocalContext.current
        val options = rememberActivityOptionsCompat()
        rememberCardScanGoogleLauncher(
            context = context,
            eventsReporter = eventsReporter,
            options = options,
            onResult = onResult,
        )
    } else {
        null
    }
}

@Composable
private fun rememberActivityOptionsCompat(): ActivityOptionsCompat {
    val context = LocalContext.current
    return remember(context) {
        ActivityOptionsCompat.makeCustomAnimation(
            context,
            AnimationConstants.FADE_IN,
            AnimationConstants.FADE_OUT,
        )
    }
}
