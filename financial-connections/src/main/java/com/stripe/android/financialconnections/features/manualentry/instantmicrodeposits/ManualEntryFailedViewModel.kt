package com.stripe.android.financialconnections.features.manualentry.instantmicrodeposits

import FinancialConnectionsGenericInfoScreen
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.stripe.android.financialconnections.analytics.FinancialConnectionsAnalyticsEvent.Click
import com.stripe.android.financialconnections.analytics.FinancialConnectionsAnalyticsEvent.PaneLoaded
import com.stripe.android.financialconnections.analytics.FinancialConnectionsAnalyticsTracker
import com.stripe.android.financialconnections.di.FinancialConnectionsSheetNativeComponent
import com.stripe.android.financialconnections.domain.DetachPaymentAccount
import com.stripe.android.financialconnections.domain.HandleError
import com.stripe.android.financialconnections.domain.NativeAuthFlowCoordinator
import com.stripe.android.financialconnections.model.ClientUpdateResponse
import com.stripe.android.financialconnections.model.FinancialConnectionsSessionManifest.Pane
import com.stripe.android.financialconnections.navigation.Destination
import com.stripe.android.financialconnections.navigation.destination
import com.stripe.android.financialconnections.navigation.topappbar.TopAppBarStateUpdate
import com.stripe.android.financialconnections.presentation.Async
import com.stripe.android.financialconnections.presentation.Async.Loading
import com.stripe.android.financialconnections.presentation.Async.Uninitialized
import com.stripe.android.financialconnections.presentation.FinancialConnectionsViewModel
import com.stripe.android.financialconnections.repository.InstantMicrodepositContentRepository
import com.stripe.android.financialconnections.utils.error
import com.stripe.android.uicore.navigation.NavigationManager
import com.stripe.android.uicore.navigation.PopUpToBehavior
import dagger.assisted.Assisted
import dagger.assisted.AssistedFactory
import dagger.assisted.AssistedInject
import kotlinx.coroutines.launch

/**
 * Shown when the bank account couldn't be verified with instant microdeposits in this session:
 * - [FailureType.DeferredVerification]: the user chose to verify later.
 * - [FailureType.SendingFailure]: the instant microdeposits couldn't be delivered.
 * - [FailureType.VerificationFailure]: the user ran out of verification attempts.
 *
 * Completing the session from here doesn't mean the bank account is verified.
 */
internal class ManualEntryFailedViewModel @AssistedInject constructor(
    @Assisted initialState: ManualEntryFailedState,
    private val nativeAuthFlowCoordinator: NativeAuthFlowCoordinator,
    private val contentRepository: InstantMicrodepositContentRepository,
    private val detachPaymentAccount: DetachPaymentAccount,
    private val eventTracker: FinancialConnectionsAnalyticsTracker,
    private val navigationManager: NavigationManager,
    private val handleError: HandleError,
) : FinancialConnectionsViewModel<ManualEntryFailedState>(initialState, nativeAuthFlowCoordinator) {

    init {
        onAsync(
            ManualEntryFailedState::payload,
            onFail = { error ->
                handleError(
                    extraMessage = "Error loading the manual entry failed pane",
                    error = error,
                    pane = PANE,
                    displayErrorScreen = true,
                )
            },
        )
        onAsync(
            ManualEntryFailedState::detachPaymentAccount,
            onSuccess = ::onPaymentAccountDetached,
            onFail = { error ->
                handleError(
                    extraMessage = "Error detaching the payment account",
                    error = error,
                    pane = PANE,
                    displayErrorScreen = true,
                )
            },
        )
        suspend {
            val screen = requireNotNull(contentRepository.get().failedPane) {
                "Missing content for $PANE"
            }
            eventTracker.track(PaneLoaded(PANE))
            ManualEntryFailedState.Payload.from(screen)
        }.execute { copy(payload = it) }
    }

    override fun updateTopAppBar(state: ManualEntryFailedState): TopAppBarStateUpdate {
        return TopAppBarStateUpdate(
            pane = PANE,
            allowBackNavigation = state.allowBackNavigation,
            error = state.payload.error,
            canCloseWithoutConfirmation = true,
        )
    }

    fun onCtaClick() {
        val payload = stateFlow.value.payload() ?: return
        if (stateFlow.value.ctaLoading) return
        eventTracker.track(Click(eventName = InstantMicrodepositEvents.CONTINUE, pane = PANE))
        if (payload.ctaAction == Pane.MANUAL_ENTRY.value) {
            // Let the user connect another bank account.
            suspend { detachPaymentAccount() }.execute { copy(detachPaymentAccount = it) }
        } else {
            viewModelScope.launch {
                setState { copy(completeSession = Loading()) }
                nativeAuthFlowCoordinator().emit(NativeAuthFlowCoordinator.Message.Complete())
            }
        }
    }

    private fun onPaymentAccountDetached(response: ClientUpdateResponse) {
        val entryPane = contentRepository.get().entryPane
        contentRepository.clear()
        navigationManager.tryNavigateTo(
            route = response.manifest.nextPane.destination(referrer = PANE),
            popUpTo = PopUpToBehavior.Route(
                route = popUpToRouteAfterDetaching(entryPane),
                inclusive = true,
            ),
        )
    }

    /**
     * Removes every pane of the flow that attached the now-detached account. Navigation ignores a popUpTo
     * route that isn't in the back stack, so it has to match how the flow was started.
     */
    private fun popUpToRouteAfterDetaching(entryPane: Pane?): String = when (entryPane) {
        // Start the manual entry flow from scratch, rather than going back to the submitted bank details.
        Pane.MANUAL_ENTRY -> Destination.ManualEntry.fullRoute
        // The sending pane is the first pane of the flow, and is always in the back stack.
        else -> Destination.ManualEntrySendingMicrodeposit.fullRoute
    }

    @AssistedFactory
    interface Factory {
        fun create(initialState: ManualEntryFailedState): ManualEntryFailedViewModel
    }

    companion object {
        internal val PANE = Pane.MANUAL_ENTRY_FAILED_PANE

        fun factory(parentComponent: FinancialConnectionsSheetNativeComponent): ViewModelProvider.Factory =
            viewModelFactory {
                initializer {
                    parentComponent.manualEntryFailedViewModelFactory.create(ManualEntryFailedState())
                }
            }
    }
}

internal data class ManualEntryFailedState(
    val payload: Async<Payload> = Uninitialized,
    val detachPaymentAccount: Async<ClientUpdateResponse> = Uninitialized,
    val completeSession: Async<Unit> = Uninitialized,
) {

    /**
     * Going back is only possible when the user chose to verify later: the amounts verification pane can
     * still succeed. After a delivery or verification failure, it can't.
     */
    val allowBackNavigation: Boolean
        get() = payload()?.failureType == FailureType.DeferredVerification

    val ctaLoading: Boolean
        get() = detachPaymentAccount is Loading || completeSession is Loading

    data class Payload(
        val title: String,
        val message: String?,
        val ctaLabel: String,
        val ctaAction: String?,
        val failureType: FailureType,
    ) {
        companion object {
            fun from(screen: FinancialConnectionsGenericInfoScreen): Payload {
                val failureType = FailureType.from(screen.textEntry(FAILED_PANE_FAILURE_TYPE_ENTRY_ID))
                val header = requireNotNull(screen.header) { "Missing failed pane header" }
                val primaryCta = requireNotNull(screen.footer?.primaryCta) { "Missing failed pane CTA" }
                return Payload(
                    title = requireNotNull(header.title) { "Missing failed pane title" },
                    message = screen.textEntry(FAILED_PANE_BODY_ENTRY_ID) ?: header.subtitle,
                    ctaLabel = primaryCta.label,
                    ctaAction = primaryCta.action,
                    failureType = failureType,
                )
            }
        }
    }
}

internal enum class FailureType(val value: String) {
    SendingFailure("sending_failure"),
    VerificationFailure("verification_failure"),
    DeferredVerification("deferred_verification"),
    Unknown("unknown");

    companion object {
        fun from(value: String?): FailureType = entries.firstOrNull { it.value == value } ?: Unknown
    }
}

private const val FAILED_PANE_BODY_ENTRY_ID = "manual_entry_failed_body"
