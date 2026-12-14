package com.stripe.android.financialconnections.domain

import app.cash.turbine.test
import com.google.common.truth.Truth.assertThat
import com.stripe.android.financialconnections.ApiKeyFixtures
import com.stripe.android.financialconnections.FinancialConnectionsSheetConfiguration
import com.stripe.android.financialconnections.ThemeMode
import com.stripe.android.financialconnections.model.ClientUpdateResponse
import com.stripe.android.financialconnections.model.GenericScreenPane
import com.stripe.android.financialconnections.model.InstantMicrodepositTestScreens
import com.stripe.android.financialconnections.model.TextUpdate
import com.stripe.android.financialconnections.networking.FakeInstantMicrodepositAccountsRepository
import com.stripe.android.financialconnections.networking.FakeInstantMicrodepositAccountsRepository.MicrodepositStatusCall
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runTest
import org.junit.Test
import kotlin.time.Duration.Companion.seconds

@OptIn(ExperimentalCoroutinesApi::class)
internal class PollMicrodepositStatusTest {

    @Test
    fun `polls immediately, then at the configured interval`() = runScenario(
        results = listOf(Result.success(deliveredResponse), Result.success(deliveredResponse)),
    ) {
        pollMicrodepositStatus().test {
            assertThat(awaitItem().getOrNull()).isEqualTo(deliveredResponse)
            assertThat(testScope.currentTime).isEqualTo(0)
            assertThat(repository.microdepositStatusCalls.awaitItem()).isEqualTo(
                MicrodepositStatusCall(ApiKeyFixtures.DEFAULT_FINANCIAL_CONNECTIONS_SESSION_SECRET)
            )

            assertThat(awaitItem().getOrNull()).isEqualTo(deliveredResponse)
            assertThat(testScope.currentTime).isEqualTo(POLL_INTERVAL.inWholeMilliseconds)
            repository.microdepositStatusCalls.awaitItem()

            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun `stops polling once delivery failure is reported`() = runScenario(
        results = listOf(Result.success(deliveredResponse), Result.success(failedResponse)),
    ) {
        pollMicrodepositStatus().test {
            assertThat(awaitItem().getOrNull()).isEqualTo(deliveredResponse)
            assertThat(awaitItem().getOrNull()).isEqualTo(failedResponse)
            awaitComplete()
        }
        repository.microdepositStatusCalls.awaitItem()
        repository.microdepositStatusCalls.awaitItem()
    }

    @Test
    fun `keeps polling after a failed request`() = runScenario(
        results = listOf(Result.failure(IllegalStateException("boom")), Result.success(deliveredResponse)),
    ) {
        pollMicrodepositStatus().test {
            assertThat(awaitItem().exceptionOrNull()).hasMessageThat().isEqualTo("boom")
            assertThat(awaitItem().getOrNull()).isEqualTo(deliveredResponse)
            cancelAndIgnoreRemainingEvents()
        }
        repository.microdepositStatusCalls.awaitItem()
        repository.microdepositStatusCalls.awaitItem()
    }

    @Test
    fun `stops polling after the max number of attempts`() = runScenario(
        results = List(PollMicrodepositStatus.MAX_ATTEMPTS) { Result.success(deliveredResponse) },
    ) {
        pollMicrodepositStatus().test {
            repeat(PollMicrodepositStatus.MAX_ATTEMPTS) {
                assertThat(awaitItem().isSuccess).isTrue()
                repository.microdepositStatusCalls.awaitItem()
            }
            awaitComplete()
        }
    }

    private fun runScenario(
        results: List<Result<ClientUpdateResponse>>,
        block: suspend Scenario.() -> Unit,
    ) = runTest {
        val repository = FakeInstantMicrodepositAccountsRepository(
            microdepositStatusResults = results.toMutableList(),
        )
        Scenario(
            testScope = this,
            repository = repository,
            pollMicrodepositStatus = PollMicrodepositStatus(
                repository = repository,
                configuration = configuration,
                pollInterval = POLL_INTERVAL,
            ),
        ).block()
        repository.ensureAllEventsConsumed()
    }

    private data class Scenario(
        val testScope: TestScope,
        val repository: FakeInstantMicrodepositAccountsRepository,
        val pollMicrodepositStatus: PollMicrodepositStatus,
    )

    private companion object {
        val POLL_INTERVAL = 10.seconds

        val configuration = FinancialConnectionsSheetConfiguration(
            ApiKeyFixtures.DEFAULT_FINANCIAL_CONNECTIONS_SESSION_SECRET,
            ApiKeyFixtures.DEFAULT_API_CONFIG,
            preCollectedConsent = null,
            themeMode = ThemeMode.Automatic,
        )

        val deliveredResponse = ClientUpdateResponse(
            manifest = ApiKeyFixtures.sessionManifest(),
            text = TextUpdate(),
        )

        val failedResponse = ClientUpdateResponse(
            manifest = ApiKeyFixtures.sessionManifest(),
            text = TextUpdate(
                manualEntryFailedPane = GenericScreenPane(
                    screen = InstantMicrodepositTestScreens.sendingFailure,
                ),
            ),
        )
    }
}
