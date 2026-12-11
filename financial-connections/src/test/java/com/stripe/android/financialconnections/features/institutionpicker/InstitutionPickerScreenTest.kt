package com.stripe.android.financialconnections.features.institutionpicker

import android.content.Context
import androidx.annotation.StringRes
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performFirstLinkClick
import androidx.test.core.app.ApplicationProvider
import app.cash.turbine.Turbine
import com.google.common.truth.Truth.assertThat
import com.stripe.android.financialconnections.ApiKeyFixtures
import com.stripe.android.financialconnections.CoroutineTestRule
import com.stripe.android.financialconnections.R
import com.stripe.android.financialconnections.features.institutionpicker.InstitutionPickerState.Payload
import com.stripe.android.financialconnections.model.InstitutionResponse
import com.stripe.android.financialconnections.presentation.Async
import com.stripe.android.financialconnections.presentation.Async.Fail
import com.stripe.android.financialconnections.presentation.Async.Success
import com.stripe.android.financialconnections.ui.FinancialConnectionsPreview
import com.stripe.android.testing.createComposeCleanupRule
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TestRule
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
internal class InstitutionPickerScreenTest {
    @get:Rule
    val composeRule = createComposeRule()

    @get:Rule
    val composeCleanupRule = createComposeCleanupRule()

    @get:Rule
    val coroutineTestRule: TestRule = CoroutineTestRule(UnconfinedTestDispatcher())

    @Test
    fun `empty search shows manual entry when the search response allows it`() = runScenario(
        featuredShowManualEntry = false,
        searchInstitutions = Success(emptySearchResponse(showManualEntry = true)),
    ) {
        assertManualEntryLinkOpensManualEntry()
    }

    @Test
    fun `empty search hides manual entry when the search response disallows it`() = runScenario(
        featuredShowManualEntry = true,
        searchInstitutions = Success(emptySearchResponse(showManualEntry = false)),
    ) {
        assertManualEntryLinkIsAbsent()
    }

    @Test
    fun `empty search hides manual entry when the search response omits it`() = runScenario(
        featuredShowManualEntry = true,
        searchInstitutions = Success(emptySearchResponse(showManualEntry = null)),
    ) {
        assertManualEntryLinkIsAbsent()
    }

    @Test
    fun `failed search shows manual entry when the featured response allows it`() = runScenario(
        featuredShowManualEntry = true,
        searchInstitutions = Fail(Exception("Something went wrong")),
    ) {
        assertManualEntryLinkOpensManualEntry()
    }

    @Test
    fun `failed search hides manual entry when the featured response disallows it`() = runScenario(
        featuredShowManualEntry = false,
        searchInstitutions = Fail(Exception("Something went wrong")),
    ) {
        assertManualEntryLinkIsAbsent()
    }

    private suspend fun TestScenario.assertManualEntryLinkOpensManualEntry() {
        composeRule.onNodeWithText(manualEntryDescription())
            .assertIsDisplayed()
            .performFirstLinkClick()

        assertThat(manualEntryClicks.awaitItem()).isEqualTo(Unit)
    }

    private fun TestScenario.assertManualEntryLinkIsAbsent() {
        composeRule.onNodeWithText(string(R.string.stripe_institutionpicker_pane_error_desc))
            .assertIsDisplayed()

        composeRule.onNodeWithText(manualEntryDescription())
            .assertDoesNotExist()

        manualEntryClicks.expectNoEvents()
    }

    private fun runScenario(
        featuredShowManualEntry: Boolean,
        searchInstitutions: Async<InstitutionResponse>,
        block: suspend TestScenario.() -> Unit,
    ) = runTest {
        val manualEntryClicks = Turbine<Unit>()
        composeRule.setContent {
            FinancialConnectionsPreview {
                InstitutionPickerContent(
                    listState = rememberLazyListState(),
                    payload = Success(
                        Payload(
                            featuredInstitutions = InstitutionResponse(
                                showManualEntry = featuredShowManualEntry,
                                data = listOf(ApiKeyFixtures.institution()),
                            ),
                            searchDisabled = false,
                            featuredInstitutionsDuration = 0,
                        )
                    ),
                    institutions = searchInstitutions,
                    previewText = "Some query",
                    selectedInstitutionId = null,
                    onQueryChanged = {},
                    onInstitutionSelected = { _, _ -> },
                    onManualEntryClick = { manualEntryClicks.add(Unit) },
                    onScrollChanged = {},
                )
            }
        }

        TestScenario(manualEntryClicks = manualEntryClicks).block()

        manualEntryClicks.ensureAllEventsConsumed()
    }

    private fun manualEntryDescription(): String = buildManualEntryDescription(
        description = string(R.string.stripe_institutionpicker_pane_error_desc_with_manual_entry),
        link = string(R.string.stripe_institutionpicker_pane_error_manual_entry_link),
    ).toString()

    private fun string(@StringRes id: Int): String {
        return ApplicationProvider.getApplicationContext<Context>().getString(id)
    }

    private fun emptySearchResponse(showManualEntry: Boolean?) = InstitutionResponse(
        showManualEntry = showManualEntry,
        data = emptyList(),
    )

    private data class TestScenario(
        val manualEntryClicks: Turbine<Unit>,
    )
}
