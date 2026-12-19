package com.stripe.android.paymentelement.embedded.sheet

import android.app.Application
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createEmptyComposeRule
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.espresso.Espresso
import androidx.test.espresso.Espresso.onIdle
import com.google.common.truth.Truth.assertThat
import com.stripe.android.isInstanceOf
import com.stripe.android.networktesting.NetworkRule
import com.stripe.android.networktesting.ResponseReplacement
import com.stripe.android.networktesting.elementsSession
import com.stripe.android.networktesting.testBodyFromFile
import com.stripe.android.paymentelement.embedded.EmbeddedActivityArgs
import com.stripe.android.paymentelement.embedded.EmbeddedActivityResult
import com.stripe.android.paymentelement.embedded.EmbeddedLaunchMode
import com.stripe.android.paymentelement.embedded.SheetAction
import com.stripe.android.paymentelement.embedded.SheetSource
import com.stripe.android.paymentsheet.PaymentSheet
import com.stripe.android.paymentsheet.state.PaymentElementLoader
import com.stripe.android.testing.PaymentConfigurationTestRule
import com.stripe.android.testing.createComposeCleanupRule
import com.stripe.paymentelementtestpages.SheetPage
import com.stripe.paymentelementtestpages.VerticalModePage
import org.junit.Rule
import org.junit.Test
import org.junit.rules.RuleChain
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

@RunWith(RobolectricTestRunner::class)
internal class SelfLoadingEmbeddedSheetActivityTest {
    private val applicationContext = ApplicationProvider.getApplicationContext<Application>()
    private val composeTestRule = createEmptyComposeRule()
    private val networkRule = NetworkRule()
    private val verticalModePage = VerticalModePage(composeTestRule)
    private val sheetPage = SheetPage(composeTestRule)

    @get:Rule
    val ruleChain: RuleChain = RuleChain
        .outerRule(composeTestRule)
        .around(createComposeCleanupRule())
        .around(networkRule)
        .around(PaymentConfigurationTestRule(applicationContext))

    @Test
    fun `loads and shows payment options`() {
        enqueueElementsSession()

        launch { scenario ->
            verticalModePage.waitUntilVisible()
            sheetPage.loading.assertDoesNotExist()

            scenario.onActivity { activity ->
                val args = EmbeddedActivityArgs.fromIntent(activity.intent)
                assertThat(args?.source).isInstanceOf<SheetSource.Loaded>()
            }
        }
    }

    @Test
    fun `recreation while loading does not load again`() {
        val responseLatch = CountDownLatch(1)
        enqueueElementsSession(responseLatch)

        launch { scenario ->
            sheetPage.loading.assertIsDisplayed()

            scenario.recreate()
            onIdle()
            sheetPage.loading.assertIsDisplayed()

            responseLatch.countDown()
            verticalModePage.waitUntilVisible()
        }
    }

    @Test
    fun `recreation after loading restores loaded sheet without loading again`() {
        enqueueElementsSession()

        val originalIntent = createIntent("pi_1234_secret_5678")
        launch { scenario ->
            verticalModePage.waitUntilVisible()

            repeat(2) {
                // The framework may relaunch with the original intent rather than the updated one.
                scenario.onActivity { it.intent = originalIntent }
                scenario.recreate()
                onIdle()
                verticalModePage.waitUntilVisible()
                sheetPage.loading.assertDoesNotExist()
            }
        }
    }

    @Test
    fun `back while loading returns cancelled`() {
        val responseLatch = CountDownLatch(1)
        enqueueElementsSession(responseLatch)

        launch { scenario ->
            sheetPage.loading.assertIsDisplayed()

            Espresso.pressBackUnconditionally()
            onIdle()

            val result = EmbeddedSheetContract.parseResult(scenario.result.resultCode, scenario.result.resultData)
            assertThat(result).isInstanceOf<EmbeddedActivityResult.Cancelled>()
            assertThat(result.launchMode).isEqualTo(EmbeddedLaunchMode.PaymentOptions)

            responseLatch.countDown()
        }
    }

    @Test
    fun `load failure returns error`() {
        launch(clientSecret = " ") { scenario ->
            composeTestRule.waitUntil(RESPONSE_TIMEOUT_MILLIS) {
                var isFinishing = false
                scenario.onActivity { isFinishing = it.isFinishing }
                isFinishing
            }

            val result = EmbeddedSheetContract.parseResult(scenario.result.resultCode, scenario.result.resultData)
            assertThat(result).isInstanceOf<EmbeddedActivityResult.Error>()
            assertThat(result.launchMode).isEqualTo(EmbeddedLaunchMode.PaymentOptions)
            assertThat((result as EmbeddedActivityResult.Error).error)
                .hasMessageThat()
                .isEqualTo("The PaymentIntent client_secret cannot be an empty string.")
        }
    }

    private fun enqueueElementsSession(responseLatch: CountDownLatch? = null) {
        networkRule.elementsSession { response ->
            responseLatch?.let { assertThat(it.await(RESPONSE_TIMEOUT_SECONDS, TimeUnit.SECONDS)).isTrue() }
            response.testBodyFromFile(
                "elements-sessions-requires_payment_method.json",
                listOf(
                    ResponseReplacement(original = "PAYMENT_METHOD_TYPES_GO_HERE", new = "\"card\",\"cashapp\""),
                    ResponseReplacement(original = "CBC_ELIGIBLE_HERE", new = "false"),
                ),
            )
        }
    }

    private fun launch(
        clientSecret: String = "pi_1234_secret_5678",
        block: (ActivityScenario<EmbeddedSheetActivity>) -> Unit,
    ) {
        ActivityScenario.launchActivityForResult<EmbeddedSheetActivity>(
            createIntent(clientSecret)
        ).use(block)
    }

    private fun createIntent(clientSecret: String) = EmbeddedSheetContract.createIntent(
        context = applicationContext,
        input = EmbeddedActivityArgs(
            sheetAction = SheetAction.Confirm,
            sheetBehavior = SheetBehaviorTestFactory.paymentSheet(),
            productUsage = setOf("PaymentSheet"),
            statusBarColor = null,
            paymentElementCallbackIdentifier = "SelfLoadingTestIdentifier",
            launchMode = EmbeddedLaunchMode.PaymentOptions,
            source = SheetSource.SelfLoading(
                initializationMode = PaymentElementLoader.InitializationMode.PaymentIntent(clientSecret),
                configuration = PaymentSheet.Configuration.Builder("Merchant, Inc.")
                    .paymentMethodLayout(PaymentSheet.PaymentMethodLayout.Vertical)
                    .build(),
                initializedViaCompose = false,
            ),
        ),
    )

    private companion object {
        const val RESPONSE_TIMEOUT_SECONDS = 5L
        const val RESPONSE_TIMEOUT_MILLIS = 5_000L
    }
}
