package com.stripe.android.financialconnections.features.manualentry.instantmicrodeposits

import FinancialConnectionsGenericInfoScreen
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.stripe.android.financialconnections.analytics.FinancialConnectionsAnalyticsEvent.Click
import com.stripe.android.financialconnections.analytics.FinancialConnectionsAnalyticsEvent.PaneLoaded
import com.stripe.android.financialconnections.analytics.FinancialConnectionsAnalyticsTracker
import com.stripe.android.financialconnections.di.FinancialConnectionsSheetNativeComponent
import com.stripe.android.financialconnections.domain.HandleError
import com.stripe.android.financialconnections.domain.NativeAuthFlowCoordinator
import com.stripe.android.financialconnections.model.FinancialConnectionsSessionManifest.Pane
import com.stripe.android.financialconnections.navigation.Destination
import com.stripe.android.financialconnections.navigation.topappbar.TopAppBarStateUpdate
import com.stripe.android.financialconnections.presentation.Async
import com.stripe.android.financialconnections.presentation.Async.Uninitialized
import com.stripe.android.financialconnections.presentation.FinancialConnectionsViewModel
import com.stripe.android.financialconnections.repository.InstantMicrodepositContentRepository
import com.stripe.android.financialconnections.utils.error
import com.stripe.android.uicore.navigation.NavigationManager
import dagger.assisted.Assisted
import dagger.assisted.AssistedFactory
import dagger.assisted.AssistedInject

/**
 * Lets the user know that Stripe is sending two instant microdeposits to their bank account.
 *
 * The microdeposits were already initiated when the bank account was attached, so continuing from this pane
 * doesn't send them again.
 */
internal class ManualEntrySendingMicrodepositViewModel @AssistedInject constructor(
    @Assisted initialState: ManualEntrySendingMicrodepositState,
    nativeAuthFlowCoordinator: NativeAuthFlowCoordinator,
    private val contentRepository: InstantMicrodepositContentRepository,
    private val eventTracker: FinancialConnectionsAnalyticsTracker,
    private val navigationManager: NavigationManager,
    private val handleError: HandleError,
) : FinancialConnectionsViewModel<ManualEntrySendingMicrodepositState>(initialState, nativeAuthFlowCoordinator) {

    init {
        onAsync(
            ManualEntrySendingMicrodepositState::payload,
            onFail = { error ->
                handleError(
                    extraMessage = "Error loading the sending microdeposit pane",
                    error = error,
                    pane = PANE,
                    displayErrorScreen = true,
                )
            },
        )
        suspend {
            val screen = requireNotNull(contentRepository.get().sendingPane) {
                "Missing content for $PANE"
            }
            eventTracker.track(PaneLoaded(PANE))
            ManualEntrySendingMicrodepositState.Payload.from(screen)
        }.execute { copy(payload = it) }
    }

    override fun updateTopAppBar(state: ManualEntrySendingMicrodepositState): TopAppBarStateUpdate {
        return TopAppBarStateUpdate(
            pane = PANE,
            // Going back lets the user correct their bank details. Re-submitting attaches a new bank account.
            allowBackNavigation = true,
            error = state.payload.error,
        )
    }

    fun onContinueClick() {
        eventTracker.track(Click(eventName = InstantMicrodepositEvents.CONTINUE, pane = PANE))
        // Amounts verification is the only verification method supported on mobile, so the CTA's action
        // (`manual_entry_amounts_verification_pane`) always resolves to the same destination.
        // This is local navigation only: the microdeposits were already sent.
        navigationManager.tryNavigateTo(
            route = Destination.ManualEntryAmountsVerification(referrer = PANE),
        )
    }

    @AssistedFactory
    interface Factory {
        fun create(initialState: ManualEntrySendingMicrodepositState): ManualEntrySendingMicrodepositViewModel
    }

    companion object {
        internal val PANE = Pane.MANUAL_ENTRY_SENDING_MICRODEPOSIT_PANE

        fun factory(parentComponent: FinancialConnectionsSheetNativeComponent): ViewModelProvider.Factory =
            viewModelFactory {
                initializer {
                    parentComponent.manualEntrySendingMicrodepositViewModelFactory.create(
                        ManualEntrySendingMicrodepositState()
                    )
                }
            }
    }
}

internal data class ManualEntrySendingMicrodepositState(
    val payload: Async<Payload> = Uninitialized,
) {
    data class Payload(
        val title: String,
        val message: String?,
        val ctaLabel: String,
    ) {
        companion object {
            fun from(screen: FinancialConnectionsGenericInfoScreen): Payload {
                val header = requireNotNull(screen.header) { "Missing sending pane header" }
                return Payload(
                    title = requireNotNull(header.title) { "Missing sending pane title" },
                    message = screen.textEntry(SENDING_PANE_BODY_ENTRY_ID) ?: header.subtitle,
                    ctaLabel = requireNotNull(screen.footer?.primaryCta?.label) { "Missing sending pane CTA" },
                )
            }
        }
    }
}

private const val SENDING_PANE_BODY_ENTRY_ID = "manual_entry_sending_microdeposit_text_body"
