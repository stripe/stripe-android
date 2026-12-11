package com.stripe.android.financialconnections.features.manualentry.instantmicrodeposits

import FinancialConnectionsGenericInfoScreen
import androidx.lifecycle.SavedStateHandle
import com.google.common.truth.Truth.assertThat
import com.stripe.android.financialconnections.CoroutineTestRule
import com.stripe.android.financialconnections.TestFinancialConnectionsAnalyticsTracker
import com.stripe.android.financialconnections.domain.NativeAuthFlowCoordinator
import com.stripe.android.financialconnections.model.FinancialConnectionsSessionManifest.Pane
import com.stripe.android.financialconnections.model.GenericScreenPane
import com.stripe.android.financialconnections.model.TextUpdate
import com.stripe.android.financialconnections.navigation.Destination
import com.stripe.android.financialconnections.presentation.Async
import com.stripe.android.financialconnections.repository.InstantMicrodepositContentRepository
import com.stripe.android.financialconnections.utils.TestHandleError
import com.stripe.android.financialconnections.utils.TestNavigationManager
import com.stripe.android.testing.ViewModelStoreTestRule
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.runTest
import org.junit.Rule
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
internal class ManualEntrySendingMicrodepositViewModelTest {

    @get:Rule
    val coroutineTestRule = CoroutineTestRule()

    @get:Rule
    val viewModelStoreRule = ViewModelStoreTestRule()

    @Test
    fun `init - loads the server-driven content`() = runScenario {
        val payload = requireNotNull(viewModel.stateFlow.value.payload())

        assertThat(payload.title).isEqualTo("Sending deposits")
        assertThat(payload.message).isEqualTo(
            "We're sending 2 small deposits to verify your bank account. This can take up to 2 minutes."
        )
        assertThat(payload.ctaLabel).isEqualTo("Continue")
        eventTracker.assertContainsEvent(
            expectedEventName = "linked_accounts.pane.loaded",
            expectedParams = mapOf("pane" to "manual_entry_sending_microdeposit_pane"),
        )
    }

    @Test
    fun `init - allows going back to correct the bank details`() = runScenario {
        assertThat(viewModel.updateTopAppBar(viewModel.stateFlow.value).allowBackNavigation).isTrue()
    }

    @Test
    fun `init - fails when the content is missing`() = runScenario(seedContent = false) {
        assertThat(viewModel.stateFlow.value.payload).isInstanceOf(Async.Fail::class.java)
    }

    @Test
    fun `init - falls back to the header subtitle when the body is missing`() = runScenario(
        sendingScreen = InstantMicrodepositPreviewData.sendingScreen().let {
            it.copy(header = it.header?.copy(subtitle = "Subtitle"), body = null)
        },
    ) {
        assertThat(requireNotNull(viewModel.stateFlow.value.payload()).message).isEqualTo("Subtitle")
    }

    @Test
    fun `init - fails when the title is missing`() = runScenario(
        sendingScreen = InstantMicrodepositPreviewData.sendingScreen().let {
            it.copy(header = it.header?.copy(title = null))
        },
    ) {
        assertThat(viewModel.stateFlow.value.payload).isInstanceOf(Async.Fail::class.java)
    }

    @Test
    fun `init - fails when the CTA is missing`() = runScenario(
        sendingScreen = InstantMicrodepositPreviewData.sendingScreen().copy(footer = null),
    ) {
        assertThat(viewModel.stateFlow.value.payload).isInstanceOf(Async.Fail::class.java)
    }

    @Test
    fun `continue - navigates to the amounts verification pane`() = runScenario {
        viewModel.onContinueClick()

        navigationManager.assertNavigatedTo(
            destination = Destination.ManualEntryAmountsVerification,
            pane = Pane.MANUAL_ENTRY_SENDING_MICRODEPOSIT_PANE,
        )
        eventTracker.assertContainsEvent(
            expectedEventName = "linked_accounts.manual_entry.rtp.continue",
            expectedParams = mapOf("pane" to "manual_entry_sending_microdeposit_pane"),
        )
    }

    private fun runScenario(
        seedContent: Boolean = true,
        sendingScreen: FinancialConnectionsGenericInfoScreen = InstantMicrodepositPreviewData.sendingScreen(),
        block: suspend Scenario.() -> Unit,
    ) = runTest {
        val contentRepository = InstantMicrodepositContentRepository(SavedStateHandle())
        if (seedContent) {
            contentRepository.merge(
                TextUpdate(
                    manualEntrySendingMicrodepositPane = GenericScreenPane(sendingScreen),
                )
            )
        }
        val navigationManager = TestNavigationManager()
        val eventTracker = TestFinancialConnectionsAnalyticsTracker()

        val viewModel = ManualEntrySendingMicrodepositViewModel(
            initialState = ManualEntrySendingMicrodepositState(),
            nativeAuthFlowCoordinator = NativeAuthFlowCoordinator(),
            contentRepository = contentRepository,
            eventTracker = eventTracker,
            navigationManager = navigationManager,
            handleError = TestHandleError(),
        ).also { viewModelStoreRule.track(it) }

        Scenario(
            viewModel = viewModel,
            navigationManager = navigationManager,
            eventTracker = eventTracker,
        ).block()
    }

    private data class Scenario(
        val viewModel: ManualEntrySendingMicrodepositViewModel,
        val navigationManager: TestNavigationManager,
        val eventTracker: TestFinancialConnectionsAnalyticsTracker,
    )
}
