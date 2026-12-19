package com.stripe.android.paymentelement.embedded.sheet

import androidx.activity.addCallback
import androidx.activity.result.ActivityResultCaller
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.lifecycleScope
import com.stripe.android.common.ui.BottomSheetScaffold
import com.stripe.android.paymentelement.embedded.EmbeddedActivityArgs
import com.stripe.android.paymentelement.embedded.EmbeddedActivityResult
import com.stripe.android.paymentelement.embedded.SheetAnalyticsSession
import com.stripe.android.paymentsheet.analytics.EventReporter
import com.stripe.android.paymentsheet.analytics.previouslySentDeepLinkEvent
import com.stripe.android.paymentsheet.ui.PaymentSheetTopBar
import com.stripe.android.paymentsheet.utils.EventReporterProvider
import com.stripe.android.paymentsheet.utils.applicationIsTaskOwner
import com.stripe.android.uicore.utils.collectAsState
import dagger.assisted.Assisted
import dagger.assisted.AssistedFactory
import dagger.assisted.AssistedInject
import kotlinx.coroutines.launch

internal class ReadyEmbeddedSheetPresentation @AssistedInject constructor(
    @Assisted private val activity: EmbeddedSheetActivity,
    @Assisted private val args: EmbeddedActivityArgs,
    @Assisted private val activityResultCaller: ActivityResultCaller,
    private val eventReporter: EventReporter,
    private val embeddedNavigator: EmbeddedNavigator,
    private val sheetActivityRegistrar: SheetActivityRegistrar,
    private val sheetActivityStateHolder: SheetActivityStateHolder,
    private val dismissalHandler: SheetDismissalHandler,
    private val walletsInteractor: PaymentOptionsWalletsInteractor,
    private val savedStateHandle: SavedStateHandle,
) : EmbeddedSheetPresentation {
    override fun register() {
        if (
            args.sheetBehavior.analytics.session != SheetAnalyticsSession.HostOwned &&
            !activity.applicationIsTaskOwner() && !savedStateHandle.previouslySentDeepLinkEvent
        ) {
            eventReporter.onCannotProperlyReturnFromLinkAndOtherLPMs()
            savedStateHandle.previouslySentDeepLinkEvent = true
        }

        sheetActivityRegistrar.registerAndBootstrap(
            activityResultCaller = activityResultCaller,
            lifecycleOwner = activity,
        )

        activity.lifecycleScope.launch {
            sheetActivityStateHolder.result.collect(activity::finishWithResult)
        }

        activity.onBackPressedDispatcher.addCallback {
            if (!embeddedNavigator.screen.value.isPerformingNetworkOperation().value) {
                embeddedNavigator.performAction(EmbeddedNavigator.Action.Back)
            }
        }
    }

    override fun canDismiss(): Boolean {
        return !embeddedNavigator.screen.value.isPerformingNetworkOperation().value
    }

    override fun onDismissed() {
        if (!activity.isFinishing) {
            if (args.sheetBehavior.analytics.session != SheetAnalyticsSession.HostOwned) {
                eventReporter.onDismiss()
            }
            activity.finishWithResult(dismissalHandler.createDismissalResult())
        }
    }

    @Composable
    override fun Content() {
        EventReporterProvider(eventReporter) {
            EmbeddedSheetReadyContent(
                navigator = embeddedNavigator,
                onResult = { result ->
                    if (!activity.isFinishing) {
                        val activityResult = dismissalHandler.createNavigatorResult(result)
                        if (
                            activityResult is EmbeddedActivityResult.Cancelled &&
                            args.sheetBehavior.analytics.session != SheetAnalyticsSession.HostOwned
                        ) {
                            eventReporter.onDismiss()
                        }
                        activity.finishWithResult(activityResult)
                    }
                },
            )
        }
    }

    override fun onDestroy() {
        if (args.sheetBehavior.analytics.session == SheetAnalyticsSession.HostOwned && activity.isFinishing) {
            eventReporter.onDismiss()
        }
    }

    @Composable
    private fun EmbeddedSheetReadyContent(
        navigator: EmbeddedNavigator,
        onResult: (Boolean?) -> Unit,
    ) {
        val screen by navigator.screen.collectAsState()
        val walletsState by walletsInteractor.walletsState.collectAsState()
        var hasResult by remember { mutableStateOf(false) }
        if (!hasResult) {
            val walletsHeaderState = walletsHeaderState(
                launchMode = args.launchMode,
                screen = screen,
                canGoBack = navigator.canGoBack,
                walletsState = walletsState,
            )
            Box(modifier = Modifier.padding(bottom = 20.dp)) {
                EmbeddedSheetScreenContent(
                    navigator = navigator,
                    screen = screen,
                    walletsHeaderState = walletsHeaderState,
                )
            }
            LaunchedEffect(navigator) {
                navigator.result.collect { result ->
                    hasResult = true
                    onResult(result)
                }
            }
        }
    }

    @AssistedFactory
    interface Factory : EmbeddedSheetPresentation.Factory {
        override fun create(
            activity: EmbeddedSheetActivity,
            args: EmbeddedActivityArgs,
            activityResultCaller: ActivityResultCaller,
        ): ReadyEmbeddedSheetPresentation
    }
}

@Composable
internal fun EmbeddedSheetScreenContent(
    navigator: EmbeddedNavigator,
    screen: EmbeddedNavigator.Screen,
    walletsHeaderState: SheetWalletsHeaderState?,
) {
    val density = LocalDensity.current
    var contentHeight by remember { mutableStateOf(0.dp) }
    val scrollState = rememberScrollState()
    BottomSheetScaffold(
        topBar = {
            val topBarState by remember(screen) {
                screen.topBarState()
            }.collectAsState()
            val headerText by remember(screen) {
                screen.title()
            }.collectAsState()
            val isPerformingNetworkOperation by remember(screen) {
                screen.isPerformingNetworkOperation()
            }.collectAsState()
            PaymentSheetTopBar(
                state = topBarState,
                title = headerText?.takeIf { walletsHeaderState == null },
                canNavigateBack = navigator.canGoBack,
                isEnabled = !isPerformingNetworkOperation,
                onNavigationIconPressed = { navigator.performAction(EmbeddedNavigator.Action.Back) },
            )
        },
        content = {
            walletsHeaderState?.let { state ->
                SheetWalletsHeaderContent(
                    state = state.walletsState,
                    dividerSpacing = state.dividerSpacing,
                )
            }

            Column(modifier = Modifier.animateContentSize()) {
                screen.Content(showsWalletsHeader = walletsHeaderState != null)
            }
        },
        modifier = Modifier.onGloballyPositioned {
            contentHeight = with(density) { it.size.height.toDp() }
        },
        scrollState = scrollState,
    )
}
