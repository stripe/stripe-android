package com.stripe.android.test.core.ui

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.junit4.ComposeTestRule
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import com.stripe.android.test.core.DEFAULT_UI_TIMEOUT
import com.stripe.paymentelementtestpages.SheetPage.Companion.primaryButtonMatcher
import kotlin.time.Duration
import androidx.compose.ui.test.isEnabled as isNodeEnabled

class BuyButton(
    private val composeTestRule: ComposeTestRule,
    private val processingCompleteTimeout: Duration = DEFAULT_UI_TIMEOUT,
) {

    fun click() {
        composeTestRule.onNode(primaryButtonMatcher)
            .performScrollTo()
            .performClick()
    }

    fun checkEnabled(): Boolean = runCatching {
        composeTestRule.onNode(primaryButtonMatcher)
            .assertIsEnabled()
    }.isSuccess

    fun isEnabled() {
        composeTestRule.onNode(primaryButtonMatcher)
            .assertIsEnabled()
    }

    fun isDisplayed() {
        composeTestRule.onNode(primaryButtonMatcher)
            .assertIsDisplayed()
    }

    fun scrollTo() {
        composeTestRule.onNode(primaryButtonMatcher)
            .performScrollTo()
    }

    fun waitForEnabled(requireClickAction: Boolean = true) {
        val matcher = if (requireClickAction) {
            primaryButtonMatcher.and(isNodeEnabled()).and(hasClickAction())
        } else {
            primaryButtonMatcher.and(isNodeEnabled())
        }
        composeTestRule.waitUntil(
            conditionDescription = "sheet primary button to become enabled",
            timeoutMillis = DEFAULT_UI_TIMEOUT.inWholeMilliseconds,
        ) {
            composeTestRule.onAllNodes(matcher)
                .fetchSemanticsNodes(atLeastOneRootRequired = false)
                .isNotEmpty()
        }
    }

    fun waitProcessingComplete() {
        composeTestRule.waitUntil(timeoutMillis = processingCompleteTimeout.inWholeMilliseconds) {
            runCatching {
                composeTestRule.onNode(
                    primaryButtonMatcher
                ).assertIsDisplayed()
            }.isSuccess && checkEnabled()
        }
    }
}
