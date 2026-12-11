package com.stripe.android.financialconnections.features.manualentry.instantmicrodeposits

import androidx.lifecycle.SavedStateHandle
import com.google.common.truth.Truth.assertThat
import com.stripe.android.financialconnections.CoroutineTestRule
import com.stripe.android.financialconnections.TestFinancialConnectionsAnalyticsTracker
import com.stripe.android.financialconnections.domain.NativeAuthFlowCoordinator
import com.stripe.android.financialconnections.model.FinancialConnectionsSessionManifest.Pane
import com.stripe.android.financialconnections.model.GenericScreenPane
import com.stripe.android.financialconnections.model.TextUpdate
import com.stripe.android.financialconnections.navigation.Destination
import com.stripe.android.financialconnections.repository.InstantMicrodepositContentRepository
import com.stripe.android.financialconnections.utils.TestNavigationManager
import com.stripe.android.testing.ViewModelStoreTestRule
import com.stripe.android.uicore.navigation.PopUpToBehavior
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.runTest
import org.junit.Rule
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
internal class ManualEntryHavingTroubleViewModelTest {

    @get:Rule
    val coroutineTestRule = CoroutineTestRule()

    @get:Rule
    val viewModelStoreRule = ViewModelStoreTestRule()

    @Test
    fun `first opening - shows the first drawer without a verify later option`() = runScenario(
        havingTroubleClicks = 0,
    ) {
        val content = requireNotNull(viewModel.stateFlow.value.content)

        assertThat(content.title).isEqualTo("Having trouble?")
        assertThat(content.message).startsWith("The deposits were sent at")
        assertThat(content.dismissLabel).isEqualTo("OK")
        assertThat(content.verifyLaterLabel).isNull()
    }

    @Test
    fun `subsequent openings - shows the second drawer with a verify later option`() = runScenario(
        havingTroubleClicks = 1,
    ) {
        val content = requireNotNull(viewModel.stateFlow.value.content)

        assertThat(content.title).isEqualTo("Still having trouble?")
        assertThat(content.message).startsWith("Wait 1–2 minutes")
        assertThat(content.message).contains("<br><br>If you don't see the deposits")
        assertThat(content.dismissLabel).isEqualTo("OK")
        assertThat(content.verifyLaterLabel).isEqualTo("Verify later")
    }

    @Test
    fun `opening the drawer increments the having trouble clicks`() = runScenario(
        havingTroubleClicks = 0,
    ) {
        assertThat(contentRepository.get().havingTroubleClicks).isEqualTo(1)
    }

    @Test
    fun `dismissing navigates back`() = runScenario {
        viewModel.onDismissClick()

        navigationManager.assertNavigatedBack()
    }

    @Test
    fun `verify later - replaces the drawer with the failed pane`() = runScenario(
        havingTroubleClicks = 1,
    ) {
        viewModel.onVerifyLaterClick()

        navigationManager.assertNavigatedTo(
            destination = Destination.ManualEntryFailed,
            pane = Pane.MANUAL_ENTRY_AMOUNTS_VERIFICATION_PANE,
            popUpTo = PopUpToBehavior.Current(inclusive = true),
        )
        eventTracker.assertContainsEvent("linked_accounts.manual_entry.rtp.verification.verify_later")
    }

    @Test
    fun `missing content - closes the drawer`() = runScenario(seedContent = false) {
        assertThat(viewModel.stateFlow.value.content).isNull()
        navigationManager.assertNavigatedBack()
    }

    private fun runScenario(
        seedContent: Boolean = true,
        havingTroubleClicks: Int = 0,
        block: suspend Scenario.() -> Unit,
    ) = runTest {
        val contentRepository = InstantMicrodepositContentRepository(SavedStateHandle())
        if (seedContent) {
            contentRepository.merge(
                TextUpdate(
                    manualEntryAmountsVerificationPane = GenericScreenPane(
                        InstantMicrodepositPreviewData.amountsVerificationScreen()
                    ),
                )
            )
        }
        repeat(havingTroubleClicks) { contentRepository.incrementHavingTroubleClicks() }
        val navigationManager = TestNavigationManager()
        val eventTracker = TestFinancialConnectionsAnalyticsTracker()

        val viewModel = ManualEntryHavingTroubleViewModel(
            initialState = ManualEntryHavingTroubleState(),
            nativeAuthFlowCoordinator = NativeAuthFlowCoordinator(),
            contentRepository = contentRepository,
            eventTracker = eventTracker,
            navigationManager = navigationManager,
        ).also { viewModelStoreRule.track(it) }

        Scenario(
            viewModel = viewModel,
            contentRepository = contentRepository,
            navigationManager = navigationManager,
            eventTracker = eventTracker,
        ).block()
    }

    private data class Scenario(
        val viewModel: ManualEntryHavingTroubleViewModel,
        val contentRepository: InstantMicrodepositContentRepository,
        val navigationManager: TestNavigationManager,
        val eventTracker: TestFinancialConnectionsAnalyticsTracker,
    )
}
