package com.stripe.android.financialconnections.features.manualentry.instantmicrodeposits

import androidx.lifecycle.SavedStateHandle
import app.cash.turbine.test
import com.google.common.truth.Truth.assertThat
import com.stripe.android.financialconnections.ApiKeyFixtures
import com.stripe.android.financialconnections.CoroutineTestRule
import com.stripe.android.financialconnections.FinancialConnectionsSheetConfiguration
import com.stripe.android.financialconnections.TestFinancialConnectionsAnalyticsTracker
import com.stripe.android.financialconnections.ThemeMode
import com.stripe.android.financialconnections.domain.DetachPaymentAccount
import com.stripe.android.financialconnections.domain.NativeAuthFlowCoordinator
import com.stripe.android.financialconnections.domain.NativeAuthFlowCoordinator.Message.Complete
import com.stripe.android.financialconnections.model.ClientUpdateResponse
import com.stripe.android.financialconnections.model.FinancialConnectionsSessionManifest.Pane
import com.stripe.android.financialconnections.model.GenericScreenPane
import com.stripe.android.financialconnections.model.TextUpdate
import com.stripe.android.financialconnections.navigation.Destination
import com.stripe.android.financialconnections.networking.FakeInstantMicrodepositAccountsRepository
import com.stripe.android.financialconnections.networking.FakeInstantMicrodepositAccountsRepository.DetachPaymentAccountCall
import com.stripe.android.financialconnections.presentation.Async
import com.stripe.android.financialconnections.repository.InstantMicrodepositContentRepository
import com.stripe.android.financialconnections.utils.TestHandleError
import com.stripe.android.financialconnections.utils.TestNavigationManager
import com.stripe.android.testing.ViewModelStoreTestRule
import com.stripe.android.uicore.navigation.PopUpToBehavior
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.filterIsInstance
import kotlinx.coroutines.test.runTest
import org.junit.Rule
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
internal class ManualEntryFailedViewModelTest {

    @get:Rule
    val coroutineTestRule = CoroutineTestRule()

    @get:Rule
    val viewModelStoreRule = ViewModelStoreTestRule()

    @Test
    fun `deferred verification - allows going back to the amounts pane`() = runScenario(
        failureType = FailureType.DeferredVerification,
    ) {
        val state = viewModel.stateFlow.value

        assertThat(requireNotNull(state.payload()).failureType).isEqualTo(FailureType.DeferredVerification)
        assertThat(state.allowBackNavigation).isTrue()
        assertThat(viewModel.updateTopAppBar(state).allowBackNavigation).isTrue()
        assertThat(viewModel.updateTopAppBar(state).canCloseWithoutConfirmation).isTrue()
    }

    @Test
    fun `sending failure - doesn't allow going back`() = runScenario(
        failureType = FailureType.SendingFailure,
    ) {
        val state = viewModel.stateFlow.value

        assertThat(requireNotNull(state.payload()).failureType).isEqualTo(FailureType.SendingFailure)
        assertThat(viewModel.updateTopAppBar(state).allowBackNavigation).isFalse()
    }

    @Test
    fun `verification failure - doesn't allow going back`() = runScenario(
        failureType = FailureType.VerificationFailure,
    ) {
        val state = viewModel.stateFlow.value

        assertThat(requireNotNull(state.payload()).failureType).isEqualTo(FailureType.VerificationFailure)
        assertThat(viewModel.updateTopAppBar(state).allowBackNavigation).isFalse()
    }

    @Test
    fun `init - tracks that the pane loaded`() = runScenario {
        eventTracker.assertContainsEvent(
            expectedEventName = "linked_accounts.pane.loaded",
            expectedParams = mapOf("pane" to "manual_entry_failed_pane"),
        )
    }

    @Test
    fun `init - fails when the failed pane content is missing`() = runScenario(seedContent = false) {
        assertThat(viewModel.stateFlow.value.payload).isInstanceOf(Async.Fail::class.java)
    }

    @Test
    fun `cta without an action completes the session`() = runScenario(
        failureType = FailureType.DeferredVerification,
    ) {
        nativeAuthFlowCoordinator().filterIsInstance<Complete>().test {
            viewModel.onCtaClick()

            assertThat(awaitItem()).isEqualTo(Complete())
        }
        assertThat(navigationManager.emittedIntents).isEmpty()
    }

    @Test
    fun `cta with the manual entry action detaches the account and restarts manual entry`() = runScenario(
        entryPane = Pane.MANUAL_ENTRY,
        failureType = FailureType.VerificationFailure,
        detachResult = Result.success(
            ClientUpdateResponse(
                manifest = ApiKeyFixtures.sessionManifest().copy(nextPane = Pane.MANUAL_ENTRY),
                text = null,
            )
        ),
    ) {
        contentRepository.markVerified()

        viewModel.onCtaClick()

        assertThat(repository.detachPaymentAccountCalls.awaitItem()).isEqualTo(
            DetachPaymentAccountCall(ApiKeyFixtures.DEFAULT_FINANCIAL_CONNECTIONS_SESSION_SECRET)
        )
        assertThat(contentRepository.get()).isEqualTo(InstantMicrodepositContentRepository.State.EMPTY)
        navigationManager.assertNavigatedTo(
            destination = Destination.ManualEntry,
            pane = Pane.MANUAL_ENTRY_FAILED_PANE,
            popUpTo = PopUpToBehavior.Route(route = Destination.ManualEntry.fullRoute, inclusive = true),
        )
    }

    @Test
    fun `cta with the manual entry action pops the flow started from the link account picker`() = runScenario(
        entryPane = Pane.LINK_ACCOUNT_PICKER,
        failureType = FailureType.VerificationFailure,
        detachResult = Result.success(
            ClientUpdateResponse(
                manifest = ApiKeyFixtures.sessionManifest().copy(nextPane = Pane.MANUAL_ENTRY),
                text = null,
            )
        ),
    ) {
        viewModel.onCtaClick()

        repository.detachPaymentAccountCalls.awaitItem()
        // Manual entry isn't in the back stack: pop up to the first pane of the flow instead.
        navigationManager.assertNavigatedTo(
            destination = Destination.ManualEntry,
            pane = Pane.MANUAL_ENTRY_FAILED_PANE,
            popUpTo = PopUpToBehavior.Route(
                route = Destination.ManualEntrySendingMicrodeposit.fullRoute,
                inclusive = true,
            ),
        )
    }

    @Test
    fun `cta with the manual entry action shows an error when detaching fails`() = runScenario(
        failureType = FailureType.VerificationFailure,
        detachResult = Result.failure(IllegalStateException("boom")),
    ) {
        viewModel.onCtaClick()

        repository.detachPaymentAccountCalls.awaitItem()
        assertThat(viewModel.stateFlow.value.detachPaymentAccount).isInstanceOf(Async.Fail::class.java)
        assertThat(navigationManager.emittedIntents).isEmpty()
    }

    private fun runScenario(
        seedContent: Boolean = true,
        entryPane: Pane = Pane.MANUAL_ENTRY,
        failureType: FailureType = FailureType.DeferredVerification,
        detachResult: Result<ClientUpdateResponse>? = null,
        block: suspend Scenario.() -> Unit,
    ) = runTest {
        val contentRepository = InstantMicrodepositContentRepository(SavedStateHandle())
        if (seedContent) {
            contentRepository.start(
                entryPane = entryPane,
                text = TextUpdate(
                    manualEntryFailedPane = GenericScreenPane(InstantMicrodepositPreviewData.failedScreen(failureType)),
                ),
            )
        }
        val repository = FakeInstantMicrodepositAccountsRepository(detachPaymentAccountResult = detachResult)
        val navigationManager = TestNavigationManager()
        val eventTracker = TestFinancialConnectionsAnalyticsTracker()
        val nativeAuthFlowCoordinator = NativeAuthFlowCoordinator()

        val viewModel = ManualEntryFailedViewModel(
            initialState = ManualEntryFailedState(),
            nativeAuthFlowCoordinator = nativeAuthFlowCoordinator,
            contentRepository = contentRepository,
            detachPaymentAccount = DetachPaymentAccount(repository, configuration),
            eventTracker = eventTracker,
            navigationManager = navigationManager,
            handleError = TestHandleError(),
        ).also { viewModelStoreRule.track(it) }

        Scenario(
            viewModel = viewModel,
            repository = repository,
            contentRepository = contentRepository,
            nativeAuthFlowCoordinator = nativeAuthFlowCoordinator,
            navigationManager = navigationManager,
            eventTracker = eventTracker,
        ).block()

        repository.ensureAllEventsConsumed()
    }

    private data class Scenario(
        val viewModel: ManualEntryFailedViewModel,
        val repository: FakeInstantMicrodepositAccountsRepository,
        val contentRepository: InstantMicrodepositContentRepository,
        val nativeAuthFlowCoordinator: NativeAuthFlowCoordinator,
        val navigationManager: TestNavigationManager,
        val eventTracker: TestFinancialConnectionsAnalyticsTracker,
    )

    private companion object {
        val configuration = FinancialConnectionsSheetConfiguration(
            ApiKeyFixtures.DEFAULT_FINANCIAL_CONNECTIONS_SESSION_SECRET,
            ApiKeyFixtures.DEFAULT_API_CONFIG,
            preCollectedConsent = null,
            themeMode = ThemeMode.Automatic,
        )
    }
}
