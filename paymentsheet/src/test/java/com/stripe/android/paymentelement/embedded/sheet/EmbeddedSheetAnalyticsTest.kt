package com.stripe.android.paymentelement.embedded.sheet

import androidx.lifecycle.SavedStateHandle
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.test.runTest
import kotlin.test.Test

internal class EmbeddedSheetAnalyticsTest {
    @Test
    fun `repeated edits report once until interacting with a different form`() = runScenario {
        analytics.reportFieldInteraction("card")
        analytics.reportFieldInteraction("card")
        analytics.reportFieldInteraction("us_bank_account")
        analytics.reportFieldInteraction("us_bank_account")
        analytics.reportFieldInteraction("card")

        assertThat(reporter.events.awaitItem()).isEqualTo("form_interacted:card")
        assertThat(reporter.events.awaitItem()).isEqualTo("form_interacted:us_bank_account")
        assertThat(reporter.events.awaitItem()).isEqualTo("form_interacted:card")
    }

    @Test
    fun `form shown reports once until showing a different form`() = runScenario {
        analytics.reportFormShown("card")
        analytics.reportFormShown("card")
        analytics.reportFormShown("us_bank_account")
        analytics.reportFormShown("us_bank_account")
        analytics.reportFormShown("card")

        assertThat(reporter.events.awaitItem()).isEqualTo("form_shown:card")
        assertThat(reporter.events.awaitItem()).isEqualTo("form_shown:us_bank_account")
        assertThat(reporter.events.awaitItem()).isEqualTo("form_shown:card")
    }

    @Test
    fun `saved options reset form markers while sheet presentation stays deduplicated`() = runScenario {
        analytics.reportFormShown("card")
        analytics.reportPaymentOptions(isSaved = false)
        analytics.reportFieldInteraction("card")
        assertThat(reporter.events.awaitItem()).isEqualTo("form_shown:card")
        assertThat(reporter.events.awaitItem()).isEqualTo("presented_sheet:new")
        assertThat(reporter.events.awaitItem()).isEqualTo("form_interacted:card")

        analytics.reportPaymentOptions(isSaved = true)
        analytics.reportFormShown("card")
        analytics.reportPaymentOptions(isSaved = false)
        analytics.reportFieldInteraction("card")
        assertThat(reporter.events.awaitItem()).isEqualTo("form_shown:card")
        assertThat(reporter.events.awaitItem()).isEqualTo("form_interacted:card")
    }

    @Test
    fun `restored state suppresses form shown interaction and sheet presentation`() = runScenario {
        analytics.reportFormShown("card")
        analytics.reportPaymentOptions(isSaved = false)
        analytics.reportFieldInteraction("card")
        assertThat(reporter.events.awaitItem()).isEqualTo("form_shown:card")
        assertThat(reporter.events.awaitItem()).isEqualTo("presented_sheet:new")
        assertThat(reporter.events.awaitItem()).isEqualTo("form_interacted:card")

        val restoredState = SavedStateHandle(savedStateHandle.keys().associateWith { savedStateHandle.get<Any?>(it) })
        val recreated = EmbeddedSheetAnalytics(restoredState, reporter)
        recreated.reportFormShown("card")
        recreated.reportPaymentOptions(isSaved = false)
        recreated.reportFieldInteraction("card")
        reporter.events.expectNoEvents()

        recreated.reportFormShown("us_bank_account")
        recreated.reportFieldInteraction("us_bank_account")
        assertThat(reporter.events.awaitItem()).isEqualTo("form_shown:us_bank_account")
        assertThat(reporter.events.awaitItem()).isEqualTo("form_interacted:us_bank_account")
    }

    private fun runScenario(block: suspend Scenario.() -> Unit) = runTest {
        val reporter = FakeEmbeddedSheetAnalyticsEventReporter()
        val savedStateHandle = SavedStateHandle()
        Scenario(EmbeddedSheetAnalytics(savedStateHandle, reporter), reporter, savedStateHandle).block()
        reporter.events.ensureAllEventsConsumed()
    }

    private class Scenario(
        val analytics: EmbeddedSheetAnalytics,
        val reporter: FakeEmbeddedSheetAnalyticsEventReporter,
        val savedStateHandle: SavedStateHandle,
    )
}
