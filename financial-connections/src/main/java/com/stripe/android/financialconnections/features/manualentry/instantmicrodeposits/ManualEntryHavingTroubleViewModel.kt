package com.stripe.android.financialconnections.features.manualentry.instantmicrodeposits

import FinancialConnectionsGenericInfoScreen
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.stripe.android.financialconnections.analytics.FinancialConnectionsAnalyticsEvent.Click
import com.stripe.android.financialconnections.analytics.FinancialConnectionsAnalyticsTracker
import com.stripe.android.financialconnections.di.FinancialConnectionsSheetNativeComponent
import com.stripe.android.financialconnections.domain.NativeAuthFlowCoordinator
import com.stripe.android.financialconnections.features.manualentry.instantmicrodeposits.AmountsVerificationEntryIds.DRAWER_BODY
import com.stripe.android.financialconnections.features.manualentry.instantmicrodeposits.AmountsVerificationEntryIds.DRAWER_CTA
import com.stripe.android.financialconnections.features.manualentry.instantmicrodeposits.AmountsVerificationEntryIds.DRAWER_HEADING
import com.stripe.android.financialconnections.features.manualentry.instantmicrodeposits.AmountsVerificationEntryIds.STILL_HAVING_TROUBLE_CTA
import com.stripe.android.financialconnections.features.manualentry.instantmicrodeposits.AmountsVerificationEntryIds.STILL_HAVING_TROUBLE_FOLLOW_UP
import com.stripe.android.financialconnections.features.manualentry.instantmicrodeposits.AmountsVerificationEntryIds.STILL_HAVING_TROUBLE_HEADING
import com.stripe.android.financialconnections.features.manualentry.instantmicrodeposits.AmountsVerificationEntryIds.STILL_HAVING_TROUBLE_INSTRUCTIONS
import com.stripe.android.financialconnections.model.FinancialConnectionsSessionManifest.Pane
import com.stripe.android.financialconnections.navigation.Destination
import com.stripe.android.financialconnections.navigation.topappbar.TopAppBarStateUpdate
import com.stripe.android.financialconnections.presentation.FinancialConnectionsViewModel
import com.stripe.android.financialconnections.repository.InstantMicrodepositContentRepository
import com.stripe.android.uicore.navigation.NavigationManager
import com.stripe.android.uicore.navigation.PopUpToBehavior
import dagger.assisted.Assisted
import dagger.assisted.AssistedFactory
import dagger.assisted.AssistedInject

/**
 * Troubleshooting drawer shown from the amounts verification pane.
 *
 * The first time it's opened, it asks the user to wait a few minutes. On subsequent openings, it also
 * suggests refreshing their bank portal, and offers to verify the bank account later instead.
 */
internal class ManualEntryHavingTroubleViewModel @AssistedInject constructor(
    @Assisted initialState: ManualEntryHavingTroubleState,
    nativeAuthFlowCoordinator: NativeAuthFlowCoordinator,
    private val contentRepository: InstantMicrodepositContentRepository,
    private val eventTracker: FinancialConnectionsAnalyticsTracker,
    private val navigationManager: NavigationManager,
) : FinancialConnectionsViewModel<ManualEntryHavingTroubleState>(initialState, nativeAuthFlowCoordinator) {

    init {
        val repositoryState = contentRepository.get()
        val content = repositoryState.amountsVerificationPane?.let { screen ->
            ManualEntryHavingTroubleState.Content.from(
                screen = screen,
                stillHavingTrouble = repositoryState.havingTroubleClicks > 0,
            )
        }
        setState { copy(content = content) }
        // Opening the drawer at least once switches the link on the amounts pane to "Still having trouble?",
        // regardless of how the drawer is dismissed.
        contentRepository.incrementHavingTroubleClicks()
        if (content == null) {
            navigationManager.tryNavigateBack()
        }
    }

    override fun updateTopAppBar(state: ManualEntryHavingTroubleState): TopAppBarStateUpdate? {
        return null
    }

    fun onDismissClick() {
        navigationManager.tryNavigateBack()
    }

    fun onVerifyLaterClick() {
        eventTracker.track(Click(eventName = InstantMicrodepositEvents.VERIFY_LATER, pane = REFERRER))
        navigationManager.tryNavigateTo(
            route = Destination.ManualEntryFailed(referrer = REFERRER),
            // Replace the drawer, keeping the amounts verification pane in the back stack
            // so the user can come back to it.
            popUpTo = PopUpToBehavior.Current(inclusive = true),
        )
    }

    @AssistedFactory
    interface Factory {
        fun create(initialState: ManualEntryHavingTroubleState): ManualEntryHavingTroubleViewModel
    }

    companion object {
        private val REFERRER = Pane.MANUAL_ENTRY_AMOUNTS_VERIFICATION_PANE

        fun factory(parentComponent: FinancialConnectionsSheetNativeComponent): ViewModelProvider.Factory =
            viewModelFactory {
                initializer {
                    parentComponent.manualEntryHavingTroubleViewModelFactory.create(
                        ManualEntryHavingTroubleState()
                    )
                }
            }
    }
}

internal data class ManualEntryHavingTroubleState(
    val content: Content? = null,
) {

    data class Content(
        val title: String,
        val message: String,
        val dismissLabel: String,
        /**
         * Only offered once the user is still having trouble after the first drawer.
         */
        val verifyLaterLabel: String?,
    ) {
        companion object {
            fun from(
                screen: FinancialConnectionsGenericInfoScreen,
                stillHavingTrouble: Boolean,
            ): Content? {
                val dismissLabel = screen.textEntry(DRAWER_CTA) ?: return null
                return if (stillHavingTrouble) {
                    val instructions = screen.textEntry(STILL_HAVING_TROUBLE_INSTRUCTIONS) ?: return null
                    val followUp = screen.textEntry(STILL_HAVING_TROUBLE_FOLLOW_UP)
                    Content(
                        title = screen.textEntry(STILL_HAVING_TROUBLE_HEADING) ?: return null,
                        // The message is rendered as HTML, so paragraphs are separated with line breaks.
                        message = listOfNotNull(instructions, followUp).joinToString(separator = "<br><br>"),
                        dismissLabel = dismissLabel,
                        verifyLaterLabel = screen.textEntry(STILL_HAVING_TROUBLE_CTA),
                    )
                } else {
                    Content(
                        title = screen.textEntry(DRAWER_HEADING) ?: return null,
                        message = screen.textEntry(DRAWER_BODY) ?: return null,
                        dismissLabel = dismissLabel,
                        verifyLaterLabel = null,
                    )
                }
            }
        }
    }
}
