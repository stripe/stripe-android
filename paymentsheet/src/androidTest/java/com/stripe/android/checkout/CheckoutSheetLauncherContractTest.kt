package com.stripe.android.checkout

import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import com.google.common.truth.Truth.assertThat
import com.google.testing.junit.testparameterinjector.TestParameter
import com.google.testing.junit.testparameterinjector.TestParameterInjector
import com.stripe.android.checkouttesting.DEFAULT_CHECKOUT_SESSION_ID
import com.stripe.android.elements.PaymentElement
import com.stripe.android.networktesting.testBodyFromFile
import com.stripe.android.paymentsheet.ui.PRIMARY_BUTTON_TEST_TAG
import com.stripe.android.paymentsheet.utils.TestRules
import com.stripe.android.testing.waitUntilWithIdle
import com.stripe.paymentelementnetwork.CardPaymentMethodDetails
import com.stripe.paymentelementtestpages.SavedPaymentMethodsPage
import com.stripe.paymentelementtestpages.SheetPage
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@OptIn(CheckoutSessionPreview::class)
@RunWith(TestParameterInjector::class)
internal class CheckoutSheetLauncherContractTest {
    @get:Rule
    val testRules: TestRules = TestRules.create()

    private val savedPage = SavedPaymentMethodsPage(testRules.compose)
    private val page = SheetPage(testRules.compose)

    @Test
    fun horizontalSavedMethodReturnsOnlyWhenAccepted(@TestParameter requiresConfirmation: Boolean) {
        val last4 = if (requiresConfirmation) "3000" else "5556"
        runCheckoutPaymentElementScenario(
            networkRule = testRules.networkRule,
            checkoutInitResponse = { response ->
                response.testBodyFromFile("checkout-session-init.json") { json ->
                    json.remove("link_settings")
                    json.put("customer_email", "checkout@example.com")
                    json.put("ordered_payment_method_types_and_wallets", JSONArray().put("card").put("sepa_debit"))
                    json.put(
                        "customer",
                        JSONObject().put("id", "cus_123").put(
                            "payment_methods",
                            savedPaymentMethods(requiresConfirmation),
                        ),
                    )
                }
            },
            setup = { controller ->
                assertThat(
                    controller.configure(
                        "${DEFAULT_CHECKOUT_SESSION_ID}_secret_example",
                        CheckoutElementsController.Configuration().paymentElement(
                            PaymentElement.Configuration()
                                .paymentMethodLayout(PaymentElement.Configuration.PaymentMethodLayout.Horizontal)
                        ),
                    )
                ).isInstanceOf(CheckoutElementsController.OperationResult.Succeeded::class.java)
            },
        ) {
            assertThat(controller.session.value?.paymentOption?.sublabel).contains("4242")
            presentPaymentOptions()
            savedPage.waitUntilVisible()
            savedPage.onSavedPaymentMethod("4242").assertIsSelected()
            savedPage.onSavedPaymentMethod(last4).performClick()

            if (requiresConfirmation) {
                page.waitUntilVisible()
                savedPage.onSavedPaymentMethod(last4).assertIsSelected()
                assertThat(controller.session.value?.paymentOption?.sublabel).contains("4242")
                testRules.compose.onNodeWithTag(PRIMARY_BUTTON_TEST_TAG).performClick()
            }

            testRules.compose.waitUntilWithIdle {
                val paymentOption = controller.session.value?.paymentOption
                val last4Label = if (requiresConfirmation) paymentOption?.label else paymentOption?.sublabel
                last4Label?.contains(last4) == true
            }
            assertThat(controller.session.value?.paymentOption?.paymentMethodType)
                .isEqualTo(if (requiresConfirmation) "sepa_debit" else "card")
            markTestSucceeded()
        }
    }

    private fun savedPaymentMethods(requiresConfirmation: Boolean): JSONArray {
        val last4 = if (requiresConfirmation) "3000" else "5556"
        val secondMethod = if (requiresConfirmation) {
            JSONObject(
                """
                {
                    "id": "pm_sepa", "object": "payment_method", "type": "sepa_debit",
                    "billing_details": {"name": "Jenny Rosen"},
                    "sepa_debit": {"country": "DE", "last4": "3000"}
                }
                """.trimIndent()
            )
        } else {
            CardPaymentMethodDetails("pm_second", last4).createJson()
        }
        return JSONArray().put(CardPaymentMethodDetails("pm_first", "4242").createJson()).put(secondMethod)
    }
}
