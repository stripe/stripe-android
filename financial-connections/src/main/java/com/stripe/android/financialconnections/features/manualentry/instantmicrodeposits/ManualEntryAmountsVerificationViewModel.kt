package com.stripe.android.financialconnections.features.manualentry.instantmicrodeposits

import FinancialConnectionsGenericInfoScreen
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.stripe.android.core.Logger
import com.stripe.android.financialconnections.analytics.FinancialConnectionsAnalyticsEvent.Click
import com.stripe.android.financialconnections.analytics.FinancialConnectionsAnalyticsEvent.PaneLoaded
import com.stripe.android.financialconnections.analytics.FinancialConnectionsAnalyticsTracker
import com.stripe.android.financialconnections.analytics.logError
import com.stripe.android.financialconnections.di.FinancialConnectionsSheetNativeComponent
import com.stripe.android.financialconnections.domain.HandleError
import com.stripe.android.financialconnections.domain.NativeAuthFlowCoordinator
import com.stripe.android.financialconnections.domain.PollMicrodepositStatus
import com.stripe.android.financialconnections.domain.VerifyMicrodeposit
import com.stripe.android.financialconnections.domain.isDeliveryFailure
import com.stripe.android.financialconnections.features.manualentry.instantmicrodeposits.AmountsVerificationEntryIds.LINK_CTA
import com.stripe.android.financialconnections.features.manualentry.instantmicrodeposits.AmountsVerificationEntryIds.LINK_CTA_AFTER_FIRST_CLICK
import com.stripe.android.financialconnections.features.manualentry.instantmicrodeposits.AmountsVerificationEntryIds.MESSAGE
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
import com.stripe.android.financialconnections.repository.SuccessContentRepository
import com.stripe.android.financialconnections.ui.TextResource
import com.stripe.android.financialconnections.utils.error
import com.stripe.android.uicore.elements.SimpleTextFieldController
import com.stripe.android.uicore.navigation.NavigationManager
import com.stripe.android.uicore.navigation.PopUpToBehavior
import com.stripe.android.uicore.utils.combineAsStateFlow
import dagger.assisted.Assisted
import dagger.assisted.AssistedFactory
import dagger.assisted.AssistedInject
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

/**
 * Lets the user enter the amounts of the two instant microdeposits sent to their bank account.
 *
 * While the user is on this pane (or a pane / drawer stacked on top of it), the delivery status of the
 * microdeposits is polled in the background. If delivery fails, the user is sent to the failed pane.
 */
internal class ManualEntryAmountsVerificationViewModel @AssistedInject constructor(
    @Assisted initialState: ManualEntryAmountsVerificationState,
    nativeAuthFlowCoordinator: NativeAuthFlowCoordinator,
    private val contentRepository: InstantMicrodepositContentRepository,
    private val successContentRepository: SuccessContentRepository,
    private val pollMicrodepositStatus: PollMicrodepositStatus,
    private val verifyMicrodeposit: VerifyMicrodeposit,
    private val eventTracker: FinancialConnectionsAnalyticsTracker,
    private val navigationManager: NavigationManager,
    private val handleError: HandleError,
    private val logger: Logger,
) : FinancialConnectionsViewModel<ManualEntryAmountsVerificationState>(initialState, nativeAuthFlowCoordinator) {

    // Keep form fields outside of State for immediate updates.
    val firstAmountController = MicrodepositAmountConfig.createController(initialValue = null)
    val secondAmountController = MicrodepositAmountConfig.createController(initialValue = null)

    /**
     * Whether both amounts are complete and can be submitted.
     */
    val isValidForm: StateFlow<Boolean> = combineAsStateFlow(
        firstAmountController.isComplete,
        secondAmountController.isComplete,
    ) { firstComplete, secondComplete -> firstComplete && secondComplete }

    private var pollingJob: Job? = null

    init {
        observeAsyncs()
        observeHavingTroubleClicks()
        suspend {
            val screen = requireNotNull(contentRepository.get().amountsVerificationPane) {
                "Missing content for $PANE"
            }
            eventTracker.track(PaneLoaded(PANE))
            ManualEntryAmountsVerificationState.Payload.from(screen)
        }.execute { copy(payload = it) }
    }

    override fun updateTopAppBar(state: ManualEntryAmountsVerificationState): TopAppBarStateUpdate {
        return TopAppBarStateUpdate(
            pane = PANE,
            allowBackNavigation = false,
            error = state.payload.error,
        )
    }

    private fun observeAsyncs() {
        onAsync(
            ManualEntryAmountsVerificationState::payload,
            onSuccess = { startPolling() },
            onFail = { error ->
                handleError(
                    extraMessage = "Error loading the amounts verification pane",
                    error = error,
                    pane = PANE,
                    displayErrorScreen = true,
                )
            },
        )
        onAsync(
            ManualEntryAmountsVerificationState::verifyMicrodeposit,
            onSuccess = ::handleVerifyResponse,
            onFail = { error ->
                eventTracker.logError(
                    extraMessage = "Error verifying microdeposit amounts",
                    error = error,
                    logger = logger,
                    pane = PANE,
                )
            },
        )
    }

    private fun observeHavingTroubleClicks() {
        viewModelScope.launch {
            contentRepository.state
                .map { it.havingTroubleClicks }
                .distinctUntilChanged()
                .collect { clicks -> setState { copy(havingTroubleClicks = clicks) } }
        }
    }

    private fun startPolling() {
        if (pollingJob?.isActive == true) return
        pollingJob = viewModelScope.launch {
            pollMicrodepositStatus().collect { result ->
                result.fold(
                    onSuccess = { response ->
                        contentRepository.merge(response.text)
                        if (response.isDeliveryFailure()) {
                            eventTracker.track(
                                Click(eventName = InstantMicrodepositEvents.DELIVERY_FAILED, pane = PANE)
                            )
                            navigateToFailedPane()
                        }
                    },
                    onFailure = { error ->
                        // Polling failures are not fatal: delivery is assumed unless a failure is reported.
                        eventTracker.logError(
                            extraMessage = "Error polling microdeposit status",
                            error = error,
                            logger = logger,
                            pane = PANE,
                        )
                    }
                )
            }
        }
    }

    private fun stopPolling() {
        pollingJob?.cancel()
        pollingJob = null
    }

    /**
     * Amounts to clear the next time they're focused, after an incorrect attempt.
     */
    private val amountsToClearOnFocus = mutableSetOf<SimpleTextFieldController>()

    /**
     * After an incorrect attempt, focusing each amount clears it once, so the user can enter new amounts without
     * deleting the previous ones. Focusing either amount also clears the error.
     */
    fun onFirstAmountFocused() {
        clearAfterIncorrectAttempt(firstAmountController)
    }

    fun onSecondAmountFocused() {
        clearAfterIncorrectAttempt(secondAmountController)
    }

    private fun clearAfterIncorrectAttempt(controller: SimpleTextFieldController) {
        if (amountsToClearOnFocus.remove(controller)) {
            controller.onRawValueChange("")
        }
        if (stateFlow.value.errorMessage != null) {
            setState { copy(errorMessage = null) }
        }
    }

    fun onSubmit() {
        if (!isValidForm.value || stateFlow.value.verifyMicrodeposit is Loading) return
        val amounts = listOf(firstAmountController, secondAmountController).map { it.fieldValue.value.toInt() }
        eventTracker.track(Click(eventName = InstantMicrodepositEvents.AMOUNTS_SUBMIT, pane = PANE))
        setState { copy(errorMessage = null) }
        suspend {
            verifyMicrodeposit(amounts)
        }.execute { copy(verifyMicrodeposit = it) }
    }

    private fun handleVerifyResponse(response: ClientUpdateResponse) {
        val text = response.text
        val failedAttempt = text?.manualEntryFailedVerificationAttempt
        val successPane = text?.successPane
        when {
            failedAttempt != null -> {
                // Incorrect amounts, with attempts remaining. The manifest's next pane isn't updated in this
                // case, so we stay on this pane and show the server-provided error inline.
                eventTracker.track(Click(eventName = InstantMicrodepositEvents.AMOUNTS_FAILED_ATTEMPT, pane = PANE))
                amountsToClearOnFocus.addAll(listOf(firstAmountController, secondAmountController))
                setState { copy(errorMessage = failedAttempt.errorMessage) }
            }
            successPane != null -> {
                eventTracker.track(Click(eventName = InstantMicrodepositEvents.AMOUNTS_SUCCESS, pane = PANE))
                contentRepository.markVerified()
                successContentRepository.set(
                    heading = TextResource.Text(successPane.caption),
                    message = TextResource.Text(successPane.subCaption),
                )
                val nextPane = response.manifest.nextPane
                    .takeUnless { it in INSTANT_MICRODEPOSIT_VERIFICATION_PANES }
                    ?: Pane.MANUAL_ENTRY_SUCCESS_PANE
                stopPolling()
                navigationManager.tryNavigateTo(
                    route = nextPane.destination(referrer = PANE),
                    popUpTo = popUpToThisPane(),
                )
            }
            text?.manualEntryFailedPane != null -> {
                // Verification attempts exhausted.
                eventTracker.track(Click(eventName = InstantMicrodepositEvents.AMOUNTS_EXHAUSTED_ATTEMPTS, pane = PANE))
                contentRepository.merge(text)
                navigateToFailedPane()
            }
            else -> {
                // Surfaced (and logged) as a verification error, letting the user try again.
                val error = IllegalStateException("Unexpected verify microdeposit response")
                setState { copy(verifyMicrodeposit = Async.Fail(error)) }
            }
        }
    }

    fun onHavingTroubleClick() {
        eventTracker.track(Click(eventName = InstantMicrodepositEvents.HAVING_TROUBLE_LINK_CLICKED, pane = PANE))
        navigationManager.tryNavigateTo(
            route = Destination.ManualEntryHavingTroubleDrawer(referrer = PANE),
        )
    }

    private fun navigateToFailedPane() {
        stopPolling()
        navigationManager.tryNavigateTo(
            route = Destination.ManualEntryFailed(referrer = PANE),
            // Remove this pane (and anything on top of it) so the user can't go back to an amounts form
            // that can no longer succeed.
            popUpTo = popUpToThisPane(),
        )
    }

    private fun popUpToThisPane() = PopUpToBehavior.Route(
        route = Destination.ManualEntryAmountsVerification.fullRoute,
        inclusive = true,
    )

    override fun onCleared() {
        stopPolling()
        super.onCleared()
    }

    @AssistedFactory
    interface Factory {
        fun create(initialState: ManualEntryAmountsVerificationState): ManualEntryAmountsVerificationViewModel
    }

    companion object {
        internal val PANE = Pane.MANUAL_ENTRY_AMOUNTS_VERIFICATION_PANE

        private val INSTANT_MICRODEPOSIT_VERIFICATION_PANES = setOf(
            null,
            Pane.MANUAL_ENTRY_SENDING_MICRODEPOSIT_PANE,
            Pane.MANUAL_ENTRY_AMOUNTS_VERIFICATION_PANE,
        )

        fun factory(parentComponent: FinancialConnectionsSheetNativeComponent): ViewModelProvider.Factory =
            viewModelFactory {
                initializer {
                    parentComponent.manualEntryAmountsVerificationViewModelFactory.create(
                        ManualEntryAmountsVerificationState()
                    )
                }
            }
    }
}

internal data class ManualEntryAmountsVerificationState(
    val payload: Async<Payload> = Uninitialized,
    val verifyMicrodeposit: Async<ClientUpdateResponse> = Uninitialized,
    /**
     * Server-provided error shown inline after entering incorrect amounts.
     */
    val errorMessage: String? = null,
    val havingTroubleClicks: Int = 0,
) {

    val havingTroubleLinkLabel: String?
        get() = payload()?.let {
            if (havingTroubleClicks > 0) it.havingTroubleLinkLabelAfterFirstClick else it.havingTroubleLinkLabel
        }

    data class Payload(
        val title: String,
        val message: String?,
        val ctaLabel: String,
        val havingTroubleLinkLabel: String?,
        val havingTroubleLinkLabelAfterFirstClick: String?,
    ) {
        companion object {
            fun from(screen: FinancialConnectionsGenericInfoScreen): Payload {
                val linkLabel = screen.textEntry(LINK_CTA)
                val header = requireNotNull(screen.header) { "Missing amounts verification header" }
                return Payload(
                    title = requireNotNull(header.title) { "Missing amounts verification title" },
                    message = screen.textEntry(MESSAGE) ?: header.subtitle,
                    ctaLabel = requireNotNull(screen.footer?.primaryCta?.label) {
                        "Missing amounts verification CTA"
                    },
                    havingTroubleLinkLabel = linkLabel,
                    havingTroubleLinkLabelAfterFirstClick = screen.textEntry(LINK_CTA_AFTER_FIRST_CLICK) ?: linkLabel,
                )
            }
        }
    }
}
