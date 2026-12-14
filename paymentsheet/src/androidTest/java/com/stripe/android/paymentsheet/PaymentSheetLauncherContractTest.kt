package com.stripe.android.paymentsheet

import android.app.Activity
import android.app.Instrumentation
import android.content.Intent
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.isEnabled
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.lifecycle.Lifecycle
import androidx.test.core.app.ActivityScenario
import androidx.test.espresso.Espresso.pressBack
import androidx.test.espresso.intent.Intents.intended
import androidx.test.espresso.intent.Intents.intending
import androidx.test.espresso.intent.matcher.IntentMatchers.hasComponent
import androidx.test.espresso.intent.rule.IntentsRule
import app.cash.turbine.Turbine
import com.google.common.truth.Truth.assertThat
import com.google.testing.junit.testparameterinjector.TestParameter
import com.google.testing.junit.testparameterinjector.TestParameterInjector
import com.stripe.android.core.exception.InvalidRequestException
import com.stripe.android.googlepaylauncher.GooglePayPaymentMethodLauncher
import com.stripe.android.model.PaymentMethod
import com.stripe.android.networktesting.RequestMatchers.bodyPart
import com.stripe.android.networktesting.RequestMatchers.method
import com.stripe.android.networktesting.RequestMatchers.path
import com.stripe.android.networktesting.TestApiKeys
import com.stripe.android.networktesting.elementsSession
import com.stripe.android.networktesting.testBodyFromFile
import com.stripe.android.paymentsheet.ui.GOOGLE_PAY_BUTTON_TEST_TAG
import com.stripe.android.paymentsheet.ui.PRIMARY_BUTTON_TEST_TAG
import com.stripe.android.paymentsheet.utils.ApiConfigurationTestType
import com.stripe.android.paymentsheet.utils.TestRules
import com.stripe.android.paymentsheet.utils.runPaymentSheetTest
import com.stripe.android.testing.waitUntilWithIdle
import com.stripe.paymentelementnetwork.CardPaymentMethodDetails
import com.stripe.paymentelementnetwork.setupV1PaymentMethodsResponse
import com.stripe.paymentelementtestpages.SavedPaymentMethodsPage
import com.stripe.paymentelementtestpages.SheetPage
import com.stripe.paymentelementtestpages.VerticalModePage
import kotlinx.coroutines.runBlocking
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import kotlin.time.Duration.Companion.seconds

@RunWith(TestParameterInjector::class)
internal class PaymentSheetLauncherContractTest {
    @get:Rule
    val testRules: TestRules = TestRules.create { around(IntentsRule()) }

    private val networkRule = testRules.networkRule
    private val page = SheetPage(testRules.compose)
    private val savedPage = SavedPaymentMethodsPage(testRules.compose)
    private val verticalPage = VerticalModePage(testRules.compose)
    private val apiConfiguration = ApiConfigurationTestType.PaymentConfigurationOnly
    private val firstCard = CardPaymentMethodDetails("pm_first", "4242")
    private val secondCard = CardPaymentMethodDetails("pm_second", "5556")

    @Test
    fun savedCardTapWaitsForPay(
        @TestParameter(value = ["Horizontal", "Vertical"]) layout: PaymentSheet.PaymentMethodLayout,
    ) = runSavedCardTest(layout, cancelGooglePay = false)

    @Test
    fun cancelingGooglePayPreservesSavedCard(
        @TestParameter(value = ["Horizontal", "Vertical"]) layout: PaymentSheet.PaymentMethodLayout,
    ) = runSavedCardTest(layout, cancelGooglePay = true)

    @Test
    fun dismissDeliversCanceled() {
        val results = Turbine<PaymentSheetResult>()
        runPaymentSheetTest(
            networkRule = networkRule,
            composeTestRule = testRules.compose,
            apiConfigurationTestType = apiConfiguration,
            resultCallback = results::add,
        ) { context ->
            networkRule.elementsSession { response ->
                response.testBodyFromFile("elements-sessions-requires_payment_method.json")
            }
            context.presentPaymentSheet {
                presentWithPaymentIntent("pi_example_secret_example", PaymentSheet.Configuration("Example, Inc."))
            }
            page.waitUntilVisible()
            pressBack()
        }
        assertThat(runBlocking { results.awaitItem() }).isEqualTo(PaymentSheetResult.Canceled())
        results.ensureAllEventsConsumed()
    }

    @Test
    fun loadFailureDeliversOriginalErrorDetails() = runFailureTest(
        configuration = PaymentSheet.Configuration("Example, Inc."),
        setup = {
            networkRule.elementsSession { response -> response.setResponseCode(500) }
            networkRule.enqueue(method("GET"), path("/v1/payment_intents/pi_example")) { response ->
                response.setResponseCode(400).setBody(
                    """
                    {"error": {
                        "type": "invalid_request_error",
                        "message": "Intent unavailable",
                        "code": "resource_missing"
                    }}
                    """.trimIndent()
                )
            }
        },
    ) { error ->
        assertThat(error).isInstanceOf(InvalidRequestException::class.java)
        assertThat(error.message).isEqualTo("Intent unavailable")
        assertThat((error as InvalidRequestException).stripeError?.code).isEqualTo("resource_missing")
    }

    @Test
    fun invalidConfigurationDeliversValidationError() = runFailureTest(
        configuration = PaymentSheet.Configuration(merchantDisplayName = ""),
    ) { error ->
        assertThat(error).isInstanceOf(IllegalArgumentException::class.java)
        assertThat(error.message).isEqualTo(
            "When a Configuration is passed to PaymentSheet, the Merchant display name cannot be an empty string."
        )
    }

    private fun runSavedCardTest(layout: PaymentSheet.PaymentMethodLayout, cancelGooglePay: Boolean) {
        val results = Turbine<PaymentSheetResult>()
        val selectedCard = if (layout == PaymentSheet.PaymentMethodLayout.Horizontal) secondCard else firstCard
        runPaymentSheetTest(
            networkRule = networkRule,
            composeTestRule = testRules.compose,
            apiConfigurationTestType = apiConfiguration,
            resultCallback = results::add,
        ) { context ->
            networkRule.elementsSession { response ->
                response.testBodyFromFile("elements-sessions-requires_payment_method.json")
            }
            networkRule.setupV1PaymentMethodsResponse(firstCard, secondCard)
            networkRule.setupV1PaymentMethodsResponse(type = PaymentMethod.Type.USBankAccount.code)
            networkRule.setupV1PaymentMethodsResponse(type = PaymentMethod.Type.SepaDebit.code)
            context.presentPaymentSheet {
                presentWithPaymentIntent(
                    "pi_example_secret_example",
                    PaymentSheet.Configuration.Builder("Example, Inc.")
                        .customer(PaymentSheet.CustomerConfiguration("cus_123", TestApiKeys.EPHEMERAL))
                        .paymentMethodLayout(layout)
                        .googlePay(
                            PaymentSheet.GooglePayConfiguration(
                                PaymentSheet.GooglePayConfiguration.Environment.Test,
                                "US",
                            )
                        )
                        .link(
                            PaymentSheet.LinkConfiguration.Builder()
                                .display(PaymentSheet.LinkConfiguration.Display.Never)
                                .build()
                        )
                        .build(),
                )
            }

            selectSavedCard(layout)
            testRules.compose.onNodeWithTag(PRIMARY_BUTTON_TEST_TAG).assertIsEnabled()
            results.expectNoEvents()

            if (cancelGooglePay) {
                cancelGooglePayWallet()
                if (layout == PaymentSheet.PaymentMethodLayout.Horizontal) {
                    savedPage.onSavedPaymentMethod("5556").assertIsSelected()
                } else {
                    verticalPage.assertHasSelectedSavedPaymentMethod(selectedCard.id)
                }
                results.expectNoEvents()
            }

            networkRule.enqueue(
                method("POST"),
                path("/v1/payment_intents/pi_example/confirm"),
                bodyPart("payment_method", selectedCard.id),
            ) { response ->
                response.testBodyFromFile("payment-intent-confirm.json")
            }
            page.clickPrimaryButton()
        }
        assertThat(runBlocking { results.awaitItem() }).isEqualTo(PaymentSheetResult.Completed())
        results.ensureAllEventsConsumed()
    }

    private fun selectSavedCard(layout: PaymentSheet.PaymentMethodLayout) {
        if (layout == PaymentSheet.PaymentMethodLayout.Horizontal) {
            savedPage.waitUntilVisible()
            savedPage.onSavedPaymentMethod("4242").assertIsSelected()
            page.clickSavedCard("5556")
            savedPage.onSavedPaymentMethod("5556").assertIsSelected()
        } else {
            verticalPage.waitUntilVisible()
            verticalPage.assertHasSelectedSavedPaymentMethod(firstCard.id)
            verticalPage.clickOnNewLpm("cashapp")
            verticalPage.assertLpmIsSelected("cashapp")
            verticalPage.clickSavedPaymentMethod(firstCard.id)
            verticalPage.assertHasSelectedSavedPaymentMethod(firstCard.id)
        }
    }

    private fun cancelGooglePayWallet() {
        intending(hasComponent(GOOGLE_PAY_ACTIVITY)).respondWith(
            Instrumentation.ActivityResult(
                Activity.RESULT_OK,
                Intent().putExtra("extra_result", GooglePayPaymentMethodLauncher.Result.Canceled),
            )
        )
        testRules.compose.onNodeWithTag(GOOGLE_PAY_BUTTON_TEST_TAG).performClick()
        testRules.compose.waitUntilWithIdle {
            try {
                intended(hasComponent(GOOGLE_PAY_ACTIVITY))
                true
            } catch (_: AssertionError) {
                false
            }
        }
        testRules.compose.waitUntilWithIdle {
            testRules.compose.onAllNodes(hasTestTag(PRIMARY_BUTTON_TEST_TAG).and(isEnabled()))
                .fetchSemanticsNodes(atLeastOneRootRequired = false)
                .isNotEmpty()
        }
    }

    // Validation can finish in onCreate, before the normal runner's launch observer sees a resumed sheet.
    private fun runFailureTest(
        configuration: PaymentSheet.Configuration,
        setup: () -> Unit = {},
        assertError: (Throwable) -> Unit,
    ) = runBlocking {
        val results = Turbine<PaymentSheetResult>(timeout = 30.seconds)
        setup()
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            scenario.moveToState(Lifecycle.State.CREATED)
            lateinit var sheet: PaymentSheet
            scenario.onActivity { activity ->
                apiConfiguration.initializePaymentConfiguration(activity)
                sheet = PaymentSheet.Builder(results::add).build(activity)
            }
            scenario.moveToState(Lifecycle.State.RESUMED)
            scenario.onActivity {
                sheet.presentWithPaymentIntent("pi_example_secret_example", configuration)
            }
            val result = results.awaitItem()
            assertThat(result).isInstanceOf(PaymentSheetResult.Failed::class.java)
            assertError((result as PaymentSheetResult.Failed).error)
            results.ensureAllEventsConsumed()
            networkRule.validate()
        }
    }

    private companion object {
        const val GOOGLE_PAY_ACTIVITY = "com.stripe.android.googlepaylauncher.GooglePayPaymentMethodLauncherActivity"
    }
}
