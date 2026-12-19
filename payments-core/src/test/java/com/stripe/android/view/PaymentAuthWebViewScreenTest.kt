package com.stripe.android.view

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.text.TextStyle
import com.stripe.android.testing.CoroutineTestRule
import com.stripe.android.testing.createComposeCleanupRule
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
internal class PaymentAuthWebViewScreenTest {
    @get:Rule
    val composeRule = createComposeRule()

    @get:Rule
    val composeCleanupRule = createComposeCleanupRule()

    @get:Rule
    val coroutineTestRule = CoroutineTestRule(UnconfinedTestDispatcher())

    @Test
    fun `shows progress indicator while page is loading`() = runScenario(isPageLoaded = false) {
        composeRule.onNodeWithTag(PAYMENT_AUTH_WEB_VIEW_PROGRESS_TEST_TAG).assertIsDisplayed()
    }

    @Test
    fun `hides progress indicator once page has loaded`() = runScenario(isPageLoaded = true) {
        composeRule.onNodeWithTag(PAYMENT_AUTH_WEB_VIEW_PROGRESS_TEST_TAG).assertDoesNotExist()
    }

    @Test
    fun `shows default title when no title is provided`() = runScenario(title = null) {
        composeRule.onNodeWithText("Secure Checkout").assertIsDisplayed()
    }

    @Test
    fun `shows provided title`() = runScenario(title = "Pay securely") {
        composeRule.onNodeWithText("Pay securely").assertIsDisplayed()
        composeRule.onNodeWithText("Secure Checkout").assertDoesNotExist()
    }

    private fun runScenario(
        isPageLoaded: Boolean = true,
        title: String? = null,
        block: () -> Unit,
    ) {
        composeRule.setContent {
            PaymentAuthWebViewScreen(
                isPageLoaded = isPageLoaded,
                webViewFactory = { context -> PaymentAuthWebView(context) },
                title = title,
                titleStyle = TextStyle.Default,
                toolbarBackgroundColor = null,
                progressIndicatorColor = null,
                navigationIcon = null,
                actions = {},
            )
        }
        block()
    }
}
