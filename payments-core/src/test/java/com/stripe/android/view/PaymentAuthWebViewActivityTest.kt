package com.stripe.android.view

import android.content.ActivityNotFoundException
import android.content.Context
import android.graphics.Color
import android.view.View
import android.view.ViewGroup
import androidx.arch.core.executor.testing.InstantTaskExecutorRule
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.junit4.v2.createEmptyComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.core.view.children
import androidx.lifecycle.Lifecycle
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import com.google.common.truth.Truth.assertThat
import com.stripe.android.ApiKeyFixtures
import com.stripe.android.PaymentConfiguration
import com.stripe.android.StripeIntentResult
import com.stripe.android.auth.PaymentBrowserAuthContract
import com.stripe.android.core.ApiConfiguration
import com.stripe.android.core.exception.StripeException
import com.stripe.android.payments.PaymentFlowResult
import com.stripe.android.stripe3ds2.init.ui.StripeToolbarCustomization
import org.junit.Rule
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import kotlin.test.BeforeTest
import kotlin.test.Test

@RunWith(RobolectricTestRunner::class)
internal class PaymentAuthWebViewActivityTest {
    @get:Rule
    val rule = InstantTaskExecutorRule()

    @get:Rule
    val composeRule = createEmptyComposeRule()

    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val contract = PaymentBrowserAuthContract()

    @BeforeTest
    fun before() {
        PaymentConfiguration.init(
            context,
            ApiKeyFixtures.FAKE_PUBLISHABLE_KEY
        )
    }

    @Test
    fun `setResult is expected value with default args`() {
        runOnActivityScenario { activityScenario ->
            activityScenario.onActivity {
                it.finish()
            }

            assertThat(contract.parseResult(REQUEST_CODE, activityScenario.result.resultData))
                .isEqualTo(
                    PaymentFlowResult.Unvalidated(
                        clientSecret = CLIENT_SECRET,
                        sourceId = "",
                        stripeAccountId = "acct_123",
                    )
                )
        }
    }

    @Test
    fun `setResult is expected value when onAuthComplete is invoked with error`() {
        runOnActivityScenario { activityScenario ->
            activityScenario.onActivity {
                it.onAuthComplete(
                    ActivityNotFoundException()
                )
                it.finish()
            }

            assertThat(contract.parseResult(REQUEST_CODE, activityScenario.result.resultData))
                .isEqualTo(
                    PaymentFlowResult.Unvalidated(
                        clientSecret = CLIENT_SECRET,
                        exception = StripeException.create(ActivityNotFoundException()),
                        flowOutcome = StripeIntentResult.Outcome.FAILED,
                        canCancelSource = true,
                        sourceId = "",
                        stripeAccountId = "acct_123",
                    )
                )
        }
    }

    @Test
    fun `shows default toolbar title and close button`() {
        runOnActivityScenario {
            composeRule.onNodeWithText("Secure Checkout").assertIsDisplayed()
            composeRule.onNodeWithTag(PAYMENT_AUTH_WEB_VIEW_CLOSE_BUTTON_TEST_TAG).assertTextEquals("CLOSE")
            composeRule.onNodeWithTag(PAYMENT_AUTH_WEB_VIEW_PROGRESS_TEST_TAG).assertIsDisplayed()
        }
    }

    @Test
    fun `shows customized toolbar title and close button`() {
        val toolbarCustomization = StripeToolbarCustomization().apply {
            setHeaderText("Pay securely")
            setButtonText("Dismiss")
            setBackgroundColor("#FF0000")
            setTextColor("#00FF00")
            setTextFontSize(18)
        }

        runOnActivityScenario(ARGS.copy(toolbarCustomization = toolbarCustomization)) {
            composeRule.onNodeWithText("Pay securely").assertIsDisplayed()
            composeRule.onNodeWithTag(PAYMENT_AUTH_WEB_VIEW_CLOSE_BUTTON_TEST_TAG).assertTextEquals("DISMISS")
        }
    }

    @Test
    fun `setResult is cancellation value when close button is clicked`() {
        runOnActivityScenario { activityScenario ->
            composeRule.onNodeWithTag(PAYMENT_AUTH_WEB_VIEW_CLOSE_BUTTON_TEST_TAG).performClick()
            composeRule.waitForIdle()

            assertThat(contract.parseResult(REQUEST_CODE, activityScenario.result.resultData))
                .isEqualTo(
                    PaymentFlowResult.Unvalidated(
                        clientSecret = CLIENT_SECRET,
                        flowOutcome = StripeIntentResult.Outcome.CANCELED,
                        sourceId = "",
                        stripeAccountId = "acct_123",
                    )
                )
        }
    }

    @Test
    fun `web view is destroyed when activity is destroyed`() {
        runOnActivityScenario { activityScenario ->
            composeRule.waitForIdle()

            var webView: PaymentAuthWebView? = null
            activityScenario.onActivity { activity ->
                webView = activity.window.decorView.findWebView()
            }
            assertThat(webView).isNotNull()
            assertThat(shadowOf(webView).wasDestroyCalled()).isFalse()

            activityScenario.moveToState(Lifecycle.State.DESTROYED)

            assertThat(shadowOf(webView).wasDestroyCalled()).isTrue()
        }
    }

    private fun View.findWebView(): PaymentAuthWebView? {
        return when (this) {
            is PaymentAuthWebView -> this
            is ViewGroup -> children.firstNotNullOfOrNull { it.findWebView() }
            else -> null
        }
    }

    private fun runOnActivityScenario(
        args: PaymentBrowserAuthContract.Args = ARGS,
        onActivityScenario: (ActivityScenario<PaymentAuthWebViewActivity>) -> Unit
    ) {
        ActivityScenario.launchActivityForResult<PaymentAuthWebViewActivity>(
            contract.createIntent(
                context,
                args
            )
        ).use {
            onActivityScenario(it)
        }
    }

    private companion object {
        private const val REQUEST_CODE = 1000
        private const val CLIENT_SECRET = "client_secret"

        private val ARGS = PaymentBrowserAuthContract.Args(
            objectId = "pi_1EceMnCRMbs6FrXfCXdF8dnx",
            requestCode = REQUEST_CODE,
            clientSecret = CLIENT_SECRET,
            url = "https://example.com",
            statusBarColor = Color.RED,
            apiConfiguration = ApiConfiguration.State(ApiKeyFixtures.FAKE_PUBLISHABLE_KEY, "acct_123"),
            isInstantApp = false,
            preferNativeApp = false,
        )
    }
}
