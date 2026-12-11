package com.stripe.android.financialconnections.features.manualentry.instantmicrodeposits

import androidx.lifecycle.SavedStateHandle
import com.google.common.truth.Truth.assertThat
import com.stripe.android.core.Logger
import com.stripe.android.financialconnections.ApiKeyFixtures
import com.stripe.android.financialconnections.CoroutineTestRule
import com.stripe.android.financialconnections.FinancialConnectionsSheetConfiguration
import com.stripe.android.financialconnections.TestFinancialConnectionsAnalyticsTracker
import com.stripe.android.financialconnections.ThemeMode
import com.stripe.android.financialconnections.domain.NativeAuthFlowCoordinator
import com.stripe.android.financialconnections.domain.PollMicrodepositStatus
import com.stripe.android.financialconnections.domain.VerifyMicrodeposit
import com.stripe.android.financialconnections.model.ClientUpdateResponse
import com.stripe.android.financialconnections.model.FinancialConnectionsSessionManifest.Pane
import com.stripe.android.financialconnections.model.GenericScreenPane
import com.stripe.android.financialconnections.model.ManualEntryFailedVerificationAttempt
import com.stripe.android.financialconnections.model.SuccessPane
import com.stripe.android.financialconnections.model.TextUpdate
import com.stripe.android.financialconnections.navigation.Destination
import com.stripe.android.financialconnections.networking.FakeInstantMicrodepositAccountsRepository
import com.stripe.android.financialconnections.networking.FakeInstantMicrodepositAccountsRepository.VerifyMicrodepositCall
import com.stripe.android.financialconnections.presentation.Async
import com.stripe.android.financialconnections.repository.InstantMicrodepositContentRepository
import com.stripe.android.financialconnections.repository.SuccessContentRepository
import com.stripe.android.financialconnections.ui.TextResource
import com.stripe.android.financialconnections.utils.TestHandleError
import com.stripe.android.financialconnections.utils.TestNavigationManager
import com.stripe.android.testing.ViewModelStoreTestRule
import com.stripe.android.uicore.navigation.PopUpToBehavior
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.runTest
import org.junit.Rule
import org.junit.Test
import kotlin.time.Duration

@OptIn(ExperimentalCoroutinesApi::class)
internal class ManualEntryAmountsVerificationViewModelTest {

    @get:Rule
    val coroutineTestRule = CoroutineTestRule()

    @get:Rule
    val viewModelStoreRule = ViewModelStoreTestRule()

    @Test
    fun `init - loads the server-driven content and starts polling`() = runScenario {
        val payload = requireNotNull(viewModel.stateFlow.value.payload())

        assertThat(payload.title).isEqualTo("Verify your bank account")
        assertThat(payload.ctaLabel).isEqualTo("Verify")
        assertThat(payload.message).startsWith("We sent 2 small deposits")
        assertThat(viewModel.stateFlow.value.havingTroubleLinkLabel).isEqualTo("Having trouble?")
        eventTracker.assertContainsEvent(
            expectedEventName = "linked_accounts.pane.loaded",
            expectedParams = mapOf("pane" to "manual_entry_amounts_verification_pane"),
        )
    }

    @Test
    fun `init - fails when the amounts verification content is missing`() = runScenario(
        seedContent = false,
        expectPoll = false,
    ) {
        assertThat(viewModel.stateFlow.value.payload).isInstanceOf(Async.Fail::class.java)
        assertThat(navigationManager.emittedIntents).isEmpty()
    }

    @Test
    fun `polling - navigates to the failed pane when delivery fails`() = runScenario(
        statusResponse = clientUpdate(
            nextPane = Pane.MANUAL_ENTRY_FAILED_PANE,
            text = TextUpdate(manualEntryFailedPane = GenericScreenPane(sendingFailureScreen)),
        ),
    ) {
        navigationManager.assertNavigatedTo(
            destination = Destination.ManualEntryFailed,
            pane = Pane.MANUAL_ENTRY_AMOUNTS_VERIFICATION_PANE,
            popUpTo = popUpToAmountsPane,
        )
        assertThat(contentRepository.get().failedPane).isEqualTo(sendingFailureScreen)
        eventTracker.assertContainsEvent("linked_accounts.manual_entry.rtp.verification.delivery_failed")
    }

    @Test
    fun `polling - stays on the pane while the microdeposits are not reported as failed`() = runScenario {
        assertThat(navigationManager.emittedIntents).isEmpty()
        // The deferred verification content received when attaching the account is kept.
        assertThat(contentRepository.get().failedPane).isEqualTo(deferredScreen)
    }

    @Test
    fun `amounts - only keeps the two cents digits`() = runScenario {
        viewModel.firstAmountController.onValueChange("$0.3x25")

        assertThat(viewModel.firstAmountController.fieldValue.value).isEqualTo("03")
        assertThat(viewModel.isValidForm.value).isFalse()

        viewModel.secondAmountController.onValueChange("45")

        assertThat(viewModel.isValidForm.value).isTrue()
    }

    @Test
    fun `submit - with incorrect amounts shows the server error and stays on the pane`() = runScenario(
        verifyResponse = clientUpdate(
            // The backend doesn't update the next pane on incorrect attempts.
            nextPane = Pane.MANUAL_ENTRY_SENDING_MICRODEPOSIT_PANE,
            text = TextUpdate(
                manualEntryFailedVerificationAttempt = ManualEntryFailedVerificationAttempt(
                    errorMessage = "Invalid amounts. 2 verification attempts remaining.",
                ),
            ),
        ),
    ) {
        enterAmounts("10", "11")

        viewModel.onSubmit()

        assertThat(repository.verifyMicrodepositCalls.awaitItem()).isEqualTo(
            VerifyMicrodepositCall(
                clientSecret = ApiKeyFixtures.DEFAULT_FINANCIAL_CONNECTIONS_SESSION_SECRET,
                amounts = listOf(10, 11),
            )
        )
        assertThat(viewModel.stateFlow.value.errorMessage)
            .isEqualTo("Invalid amounts. 2 verification attempts remaining.")
        assertThat(navigationManager.emittedIntents).isEmpty()
        assertThat(contentRepository.get().verified).isFalse()
        eventTracker.assertContainsEvent("linked_accounts.manual_entry.rtp.verification.amounts.failed_attempt")
    }

    @Test
    fun `focusing an amount after an incorrect attempt clears it and the error`() = runScenario(
        verifyResponse = clientUpdate(
            nextPane = Pane.MANUAL_ENTRY_SENDING_MICRODEPOSIT_PANE,
            text = TextUpdate(
                manualEntryFailedVerificationAttempt = ManualEntryFailedVerificationAttempt(errorMessage = "Invalid"),
            ),
        ),
    ) {
        enterAmounts("10", "11")
        viewModel.onSubmit()
        repository.verifyMicrodepositCalls.awaitItem()

        viewModel.onSecondAmountFocused()

        assertThat(viewModel.stateFlow.value.errorMessage).isNull()
        assertThat(viewModel.firstAmountController.fieldValue.value).isEqualTo("10")
        assertThat(viewModel.secondAmountController.fieldValue.value).isEmpty()
    }

    @Test
    fun `after an incorrect attempt, focusing each amount clears it once`() = runScenario(
        verifyResponse = clientUpdate(
            nextPane = Pane.MANUAL_ENTRY_SENDING_MICRODEPOSIT_PANE,
            text = TextUpdate(
                manualEntryFailedVerificationAttempt = ManualEntryFailedVerificationAttempt(errorMessage = "Invalid"),
            ),
        ),
    ) {
        enterAmounts("10", "11")
        viewModel.onSubmit()
        repository.verifyMicrodepositCalls.awaitItem()

        viewModel.onFirstAmountFocused()
        viewModel.firstAmountController.onValueChange("32")
        viewModel.onSecondAmountFocused()

        // Each amount is cleared the first time it's focused, even once the error is gone.
        assertThat(viewModel.firstAmountController.fieldValue.value).isEqualTo("32")
        assertThat(viewModel.secondAmountController.fieldValue.value).isEmpty()

        viewModel.secondAmountController.onValueChange("45")
        viewModel.onFirstAmountFocused()
        viewModel.onSecondAmountFocused()

        // Subsequent focus changes keep the new amounts.
        assertThat(viewModel.firstAmountController.fieldValue.value).isEqualTo("32")
        assertThat(viewModel.secondAmountController.fieldValue.value).isEqualTo("45")
    }

    @Test
    fun `focusing an amount without an error keeps it`() = runScenario {
        enterAmounts("10", "11")

        viewModel.onFirstAmountFocused()

        assertThat(viewModel.firstAmountController.fieldValue.value).isEqualTo("10")
    }

    @Test
    fun `submit - with correct amounts marks the account verified and navigates to the next pane`() = runScenario(
        verifyResponse = clientUpdate(
            nextPane = Pane.MANUAL_ENTRY_SUCCESS_PANE,
            text = TextUpdate(successPane = SuccessPane(caption = "Success", subCaption = "Bank account verified.")),
        ),
    ) {
        enterAmounts("32", "45")

        viewModel.onSubmit()

        assertThat(repository.verifyMicrodepositCalls.awaitItem().amounts).containsExactly(32, 45).inOrder()
        assertThat(contentRepository.get().verified).isTrue()
        assertThat(successContentRepository.get()).isEqualTo(
            SuccessContentRepository.State(
                heading = TextResource.Text("Success"),
                message = TextResource.Text("Bank account verified."),
            )
        )
        navigationManager.assertNavigatedTo(
            destination = Destination.ManualEntrySuccessPane,
            pane = Pane.MANUAL_ENTRY_AMOUNTS_VERIFICATION_PANE,
            popUpTo = popUpToAmountsPane,
        )
        eventTracker.assertContainsEvent("linked_accounts.manual_entry.rtp.verification.amounts.success")
    }

    @Test
    fun `submit - with correct amounts follows a different next pane from the backend`() = runScenario(
        verifyResponse = clientUpdate(
            nextPane = Pane.NETWORKING_LINK_SIGNUP_PANE,
            text = TextUpdate(successPane = SuccessPane(caption = "Success", subCaption = "Verified.")),
        ),
    ) {
        enterAmounts("32", "45")

        viewModel.onSubmit()

        repository.verifyMicrodepositCalls.awaitItem()
        navigationManager.assertNavigatedTo(
            destination = Destination.NetworkingLinkSignup,
            pane = Pane.MANUAL_ENTRY_AMOUNTS_VERIFICATION_PANE,
            popUpTo = popUpToAmountsPane,
        )
    }

    @Test
    fun `submit - after exhausting attempts navigates to the failed pane`() = runScenario(
        verifyResponse = clientUpdate(
            nextPane = Pane.MANUAL_ENTRY_FAILED_PANE,
            text = TextUpdate(manualEntryFailedPane = GenericScreenPane(verificationFailureScreen)),
        ),
    ) {
        enterAmounts("10", "11")

        viewModel.onSubmit()

        repository.verifyMicrodepositCalls.awaitItem()
        assertThat(contentRepository.get().failedPane).isEqualTo(verificationFailureScreen)
        assertThat(contentRepository.get().verified).isFalse()
        navigationManager.assertNavigatedTo(
            destination = Destination.ManualEntryFailed,
            pane = Pane.MANUAL_ENTRY_AMOUNTS_VERIFICATION_PANE,
            popUpTo = popUpToAmountsPane,
        )
        eventTracker.assertContainsEvent(
            "linked_accounts.manual_entry.rtp.verification.amounts.exhausted_attempts"
        )
    }

    @Test
    fun `submit - with an invalid form does nothing`() = runScenario {
        enterAmounts("1", "11")

        viewModel.onSubmit()

        assertThat(viewModel.stateFlow.value.verifyMicrodeposit).isEqualTo(Async.Uninitialized)
    }

    @Test
    fun `submit - surfaces network errors without navigating`() = runScenario(
        verifyResult = Result.failure(IllegalStateException("Network error")),
    ) {
        enterAmounts("32", "45")

        viewModel.onSubmit()

        repository.verifyMicrodepositCalls.awaitItem()
        assertThat(viewModel.stateFlow.value.verifyMicrodeposit).isInstanceOf(Async.Fail::class.java)
        assertThat(navigationManager.emittedIntents).isEmpty()
    }

    @Test
    fun `having trouble - opens the troubleshooting drawer`() = runScenario {
        viewModel.onHavingTroubleClick()

        navigationManager.assertNavigatedTo(
            destination = Destination.ManualEntryHavingTroubleDrawer,
            pane = Pane.MANUAL_ENTRY_AMOUNTS_VERIFICATION_PANE,
        )
        eventTracker.assertContainsEvent(
            "linked_accounts.manual_entry.rtp.verification.having_trouble_link_clicked"
        )
    }

    @Test
    fun `having trouble - link label changes once the drawer has been opened`() = runScenario {
        contentRepository.incrementHavingTroubleClicks()

        assertThat(viewModel.stateFlow.value.havingTroubleLinkLabel).isEqualTo("Still having trouble?")
    }

    private fun TestScenario.enterAmounts(first: String, second: String) {
        viewModel.firstAmountController.onValueChange(first)
        viewModel.secondAmountController.onValueChange(second)
    }

    private fun clientUpdate(nextPane: Pane, text: TextUpdate?) = ClientUpdateResponse(
        manifest = ApiKeyFixtures.sessionManifest().copy(nextPane = nextPane),
        text = text,
    )

    private fun runScenario(
        seedContent: Boolean = true,
        expectPoll: Boolean = true,
        statusResponse: ClientUpdateResponse = clientUpdate(
            nextPane = Pane.MANUAL_ENTRY_SENDING_MICRODEPOSIT_PANE,
            text = TextUpdate(),
        ),
        verifyResponse: ClientUpdateResponse? = null,
        verifyResult: Result<ClientUpdateResponse>? = verifyResponse?.let { Result.success(it) },
        block: suspend TestScenario.() -> Unit,
    ) = runTest {
        val repository = FakeInstantMicrodepositAccountsRepository(
            microdepositStatusResults = mutableListOf(Result.success(statusResponse)),
            verifyMicrodepositResult = verifyResult,
        )
        val contentRepository = InstantMicrodepositContentRepository(SavedStateHandle())
        if (seedContent) {
            contentRepository.merge(
                TextUpdate(
                    manualEntryAmountsVerificationPane = GenericScreenPane(
                        InstantMicrodepositPreviewData.amountsVerificationScreen()
                    ),
                    manualEntryFailedPane = GenericScreenPane(deferredScreen),
                )
            )
        }
        val successContentRepository = SuccessContentRepository(SavedStateHandle())
        val eventTracker = TestFinancialConnectionsAnalyticsTracker()
        val navigationManager = TestNavigationManager()

        val viewModel = ManualEntryAmountsVerificationViewModel(
            initialState = ManualEntryAmountsVerificationState(),
            nativeAuthFlowCoordinator = NativeAuthFlowCoordinator(),
            contentRepository = contentRepository,
            successContentRepository = successContentRepository,
            // Only poll once, to keep tests deterministic.
            pollMicrodepositStatus = PollMicrodepositStatus(
                repository = repository,
                configuration = configuration,
                pollInterval = Duration.INFINITE,
            ),
            verifyMicrodeposit = VerifyMicrodeposit(repository, configuration),
            eventTracker = eventTracker,
            navigationManager = navigationManager,
            handleError = TestHandleError(),
            logger = Logger.noop(),
        ).also { viewModelStoreRule.track(it) }

        if (expectPoll) {
            repository.microdepositStatusCalls.awaitItem()
        }

        TestScenario(
            viewModel = viewModel,
            repository = repository,
            contentRepository = contentRepository,
            successContentRepository = successContentRepository,
            eventTracker = eventTracker,
            navigationManager = navigationManager,
        ).block()

        repository.ensureAllEventsConsumed()
    }

    private data class TestScenario(
        val viewModel: ManualEntryAmountsVerificationViewModel,
        val repository: FakeInstantMicrodepositAccountsRepository,
        val contentRepository: InstantMicrodepositContentRepository,
        val successContentRepository: SuccessContentRepository,
        val eventTracker: TestFinancialConnectionsAnalyticsTracker,
        val navigationManager: TestNavigationManager,
    )

    private companion object {
        val configuration = FinancialConnectionsSheetConfiguration(
            ApiKeyFixtures.DEFAULT_FINANCIAL_CONNECTIONS_SESSION_SECRET,
            ApiKeyFixtures.DEFAULT_API_CONFIG,
            preCollectedConsent = null,
            themeMode = ThemeMode.Automatic,
        )

        val deferredScreen = InstantMicrodepositPreviewData.failedScreen(FailureType.DeferredVerification)
        val sendingFailureScreen = InstantMicrodepositPreviewData.failedScreen(FailureType.SendingFailure)
        val verificationFailureScreen = InstantMicrodepositPreviewData.failedScreen(FailureType.VerificationFailure)

        val popUpToAmountsPane = PopUpToBehavior.Route(
            route = Destination.ManualEntryAmountsVerification.fullRoute,
            inclusive = true,
        )
    }
}
