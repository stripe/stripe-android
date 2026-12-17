package com.stripe.android.ui.core.elements

import android.content.Context
import androidx.annotation.RestrictTo
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import com.stripe.android.core.ApiConfiguration
import com.stripe.android.core.utils.FeatureFlags
import com.stripe.android.ui.core.cardscan.CardScanLauncher
import com.stripe.android.ui.core.cardscan.CardScanLoadingState
import com.stripe.android.ui.core.cardscan.CardScanResult
import com.stripe.android.ui.core.cardscan.DefaultIsStripeCardScanAvailable
import com.stripe.android.ui.core.cardscan.rememberCardScanLauncher
import com.stripe.android.uicore.utils.collectAsState
import kotlinx.coroutines.flow.MutableStateFlow

@RestrictTo(RestrictTo.Scope.LIBRARY_GROUP)
class CardScanAction(
    private val isStripeCardScanAllowed: Boolean,
    private val isGoogleCardScanAllowed: Boolean,
    private val enableMlKitCardScan: Boolean,
    private val disableSsdOcrCardScan: Boolean,
    private val apiConfiguration: ApiConfiguration.State,
    val automaticallyLaunchedCardScanFormDataHelper: AutomaticallyLaunchedCardScanFormDataHelper?,
    private val backupAction: CardDetailsAction?,
) : CardDetailsAction {
    private val showInlineCardScan = MutableStateFlow(false)

    override val isInlineContentVisible: Boolean
        @Composable
        get() = showInlineCardScan.collectAsState().value

    private val useStripeScanner by lazy {
        isStripeCardScanAllowed && (!disableSsdOcrCardScan || enableMlKitCardScan) &&
            DefaultIsStripeCardScanAvailable().invoke()
    }

    private val useInlineScanner get() = useStripeScanner && FeatureFlags.inlineCardScan.isEnabled

    private val inlineScanSaver = Saver<MutableStateFlow<Boolean>, Boolean>(
        save = { it.value },
        restore = { requested -> showInlineCardScan.apply { value = requested && useInlineScanner } },
    )

    @Composable
    override fun Content(enabled: Boolean, onScannedCard: (ScannedCardDetails) -> Unit) {
        val context = LocalContext.current
        var hasScannedCard by rememberSaveable { mutableStateOf(false) }
        val launcher = rememberCardScanLauncher(
            useStripeScanner = useStripeScanner,
            isGoogleCardScanAllowed = isGoogleCardScanAllowed,
            enableMlKitCardScan = enableMlKitCardScan,
            disableSsdOcrCardScan = disableSsdOcrCardScan,
            apiConfiguration = apiConfiguration,
            onResult = { result ->
                (result as? CardScanResult.Completed)?.scannedCard?.let { scannedCard ->
                    hasScannedCard = true
                    onScannedCard(
                        ScannedCardDetails.Unvalidated(
                            cardNumber = scannedCard.pan,
                            expirationYear = scannedCard.expirationYear,
                            expirationMonth = scannedCard.expirationMonth,
                        )
                    )
                }
            },
        )

        if (isInlineContentVisible) return
        if (launcher == null) {
            backupAction?.Content(
                enabled = enabled,
                onScannedCard = onScannedCard,
            )
            return
        }

        val loadingState by launcher.loadingState.collectAsState()

        when (loadingState) {
            CardScanLoadingState.Loading -> Unit
            CardScanLoadingState.Available -> {
                val startCardScan = {
                    startCardScan(
                        launcher = launcher,
                        context = context,
                    )
                }
                if (automaticallyLaunchedCardScanFormDataHelper?.shouldLaunchCardScanAutomatically == true) {
                    SideEffect {
                        automaticallyLaunchedCardScanFormDataHelper.hasAutomaticallyLaunchedCardScan = true
                        startCardScan()
                    }
                }

                ScanCardButtonUI(
                    enabled = enabled,
                    isRescan = hasScannedCard,
                    onClick = startCardScan,
                )
            }
            CardScanLoadingState.Unavailable -> {
                backupAction?.Content(
                    enabled = enabled,
                    onScannedCard = onScannedCard,
                )
            }
        }
    }

    private fun startCardScan(
        launcher: CardScanLauncher,
        context: Context,
    ) {
        if (useInlineScanner) {
            showInlineCardScan.value = true
        } else {
            launcher.launch(context)
        }
    }

    @Composable
    override fun InlineContent(enabled: Boolean) {
        val visible by rememberSaveable(this, saver = inlineScanSaver) { showInlineCardScan }.collectAsState()
        if (visible) {
            InlineCardScanElement(enabled = enabled, onEnterManually = { showInlineCardScan.value = false })
        }
    }
}
