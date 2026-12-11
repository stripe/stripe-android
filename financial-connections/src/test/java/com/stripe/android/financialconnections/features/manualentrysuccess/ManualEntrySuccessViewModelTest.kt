package com.stripe.android.financialconnections.features.manualentrysuccess

import androidx.lifecycle.SavedStateHandle
import app.cash.turbine.test
import com.google.common.truth.Truth.assertThat
import com.stripe.android.financialconnections.ApiKeyFixtures.syncResponse
import com.stripe.android.financialconnections.CoroutineTestRule
import com.stripe.android.financialconnections.TestFinancialConnectionsAnalyticsTracker
import com.stripe.android.financialconnections.domain.GetOrFetchSync
import com.stripe.android.financialconnections.domain.NativeAuthFlowCoordinator
import com.stripe.android.financialconnections.domain.NativeAuthFlowCoordinator.Message.Complete
import com.stripe.android.financialconnections.model.FinancialConnectionsSessionManifest.Pane
import com.stripe.android.financialconnections.repository.SuccessContentRepository
import com.stripe.android.financialconnections.ui.TextResource
import com.stripe.android.testing.ViewModelStoreTestRule
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.filterIsInstance
import kotlinx.coroutines.test.runTest
import org.junit.Rule
import org.junit.Test
import org.mockito.kotlin.mock
import org.mockito.kotlin.whenever

@OptIn(ExperimentalCoroutinesApi::class)
internal class ManualEntrySuccessViewModelTest {

    @get:Rule
    val coroutineTestRule = CoroutineTestRule()

    @get:Rule
    val viewModelStoreRule = ViewModelStoreTestRule()

    @Test
    fun `init - uses the pane it's shown as for the top app bar and analytics`() = runScenario(
        pane = Pane.MANUAL_ENTRY_SUCCESS_PANE,
    ) {
        assertThat(viewModel.updateTopAppBar(viewModel.stateFlow.value).pane)
            .isEqualTo(Pane.MANUAL_ENTRY_SUCCESS_PANE)
        eventTracker.assertContainsEvent(
            expectedEventName = "linked_accounts.pane.loaded",
            expectedParams = mapOf("pane" to "manual_entry_success_pane"),
        )
    }

    @Test
    fun `init - keeps working for the manual entry success pane`() = runScenario(
        pane = Pane.MANUAL_ENTRY_SUCCESS,
    ) {
        assertThat(viewModel.updateTopAppBar(viewModel.stateFlow.value).pane).isEqualTo(Pane.MANUAL_ENTRY_SUCCESS)
        eventTracker.assertContainsEvent(
            expectedEventName = "linked_accounts.pane.loaded",
            expectedParams = mapOf("pane" to "manual_entry_success"),
        )
    }

    @Test
    fun `init - shows the stored success content`() = runScenario(
        pane = Pane.MANUAL_ENTRY_SUCCESS_PANE,
        heading = TextResource.Text("Success"),
        message = TextResource.Text("Your bank account was verified."),
    ) {
        val payload = requireNotNull(viewModel.stateFlow.value.payload())

        assertThat(payload.title).isEqualTo(TextResource.Text("Success"))
        assertThat(payload.content).isEqualTo(TextResource.Text("Your bank account was verified."))
    }

    @Test
    fun `submit - completes the session and tracks the click on the pane`() = runScenario(
        pane = Pane.MANUAL_ENTRY_SUCCESS_PANE,
    ) {
        nativeAuthFlowCoordinator().filterIsInstance<Complete>().test {
            viewModel.onSubmit()

            assertThat(awaitItem()).isEqualTo(Complete())
        }
        eventTracker.assertContainsEvent(
            expectedEventName = "linked_accounts.click.done",
            expectedParams = mapOf("pane" to "manual_entry_success_pane"),
        )
    }

    private fun runScenario(
        pane: Pane,
        heading: TextResource? = null,
        message: TextResource? = null,
        block: suspend Scenario.() -> Unit,
    ) = runTest {
        val getOrFetchSync = mock<GetOrFetchSync>()
        whenever(getOrFetchSync()).thenReturn(syncResponse())
        val successContentRepository = SuccessContentRepository(SavedStateHandle())
        if (message != null) {
            successContentRepository.set(message = message, heading = heading)
        }
        val eventTracker = TestFinancialConnectionsAnalyticsTracker()
        val nativeAuthFlowCoordinator = NativeAuthFlowCoordinator()

        val viewModel = ManualEntrySuccessViewModel(
            initialState = ManualEntrySuccessState(pane = pane),
            getOrFetchSync = getOrFetchSync,
            successContentRepository = successContentRepository,
            eventTracker = eventTracker,
            nativeAuthFlowCoordinator = nativeAuthFlowCoordinator,
        ).also { viewModelStoreRule.track(it) }

        Scenario(
            viewModel = viewModel,
            eventTracker = eventTracker,
            nativeAuthFlowCoordinator = nativeAuthFlowCoordinator,
        ).block()
    }

    private data class Scenario(
        val viewModel: ManualEntrySuccessViewModel,
        val eventTracker: TestFinancialConnectionsAnalyticsTracker,
        val nativeAuthFlowCoordinator: NativeAuthFlowCoordinator,
    )
}
