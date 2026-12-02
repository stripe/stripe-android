package com.stripe.android.checkout

import androidx.test.espresso.intent.rule.IntentsRule
import com.google.common.truth.Truth.assertThat
import com.stripe.android.checkouttesting.DEFAULT_CHECKOUT_SESSION_ID
import com.stripe.android.checkouttesting.checkoutConfirm
import com.stripe.android.checkouttesting.checkoutFetch
import com.stripe.android.checkouttesting.checkoutUpdate
import com.stripe.android.core.exception.APIException
import com.stripe.android.elements.PaymentElement
import com.stripe.android.googlepaylauncher.GooglePayPaymentDataUpdate
import com.stripe.android.model.Address
import com.stripe.android.model.PaymentMethod
import com.stripe.android.networktesting.NetworkRule
import com.stripe.android.networktesting.RequestMatchers.bodyPart
import com.stripe.android.networktesting.testBodyFromFile
import com.stripe.android.paymentelement.EmbeddedContentPage
import com.stripe.android.paymentsheet.utils.GooglePayRepositoryTestRule
import com.stripe.android.paymentsheet.utils.TestRules
import okhttp3.mockwebserver.MockResponse
import org.json.JSONObject
import org.junit.Rule
import org.junit.Test

@OptIn(CheckoutSessionPreview::class)
internal class CheckoutGooglePayAutomaticTaxTest {
    private val networkRule = NetworkRule()

    @get:Rule
    val testRules: TestRules = TestRules.create(networkRule = networkRule) {
        around(GooglePayRepositoryTestRule()).around(IntentsRule())
    }

    @Test
    fun testPaymentElementConfirmsTotalUpdatedByWalletInitializationAndCardChange() = runPaymentElementTest()

    @Test
    fun testPaymentElementRejectsTotalChangedAfterWalletApproval() = runPaymentElementTest(finalTotal = 5599)

    @Test
    fun testExpressCheckoutConfirmsTotalUpdatedByWalletInitializationAndCardChange() = runExpressCheckoutTest()

    @Test
    fun testExpressCheckoutRequiredBillingConfirmsWalletUpdatedTotal() = runExpressCheckoutTest(requiredBilling = true)

    private fun runPaymentElementTest(finalTotal: Int = WALLET_TOTAL) {
        runCheckoutPaymentElementScenario(
            networkRule = networkRule,
            checkoutInitResponse = { taxResponse(it, total = INITIAL_TOTAL, requiredBilling = false) },
            resultCallback = { result -> assertResult(result, finalTotal) },
            setup = { controller ->
                assertThat(
                    controller.configure(
                        "${DEFAULT_CHECKOUT_SESSION_ID}_secret_example",
                        CheckoutElementsController.Configuration().paymentElement(PaymentElement.Configuration()),
                    )
                ).isInstanceOf(CheckoutElementsController.OperationResult.Succeeded::class.java)
            },
        ) {
            enqueueWalletPayment(finalTotal = finalTotal, requiredBilling = false)
            EmbeddedContentPage(testRules.compose).clickOnLpm("google_pay")
            confirm()
        }
        assertGooglePayCalledWithRequiredBillingAddress()
    }

    private fun runExpressCheckoutTest(requiredBilling: Boolean = false) {
        runExpressCheckoutElementScenario(
            networkRule = networkRule,
            initialCheckoutSessionResponseFactory = {
                taxResponse(it, total = INITIAL_TOTAL, requiredBilling = requiredBilling)
            },
            resultCallback = { result -> assertResult(result, WALLET_TOTAL) },
        ) {
            enqueueWalletPayment(finalTotal = WALLET_TOTAL, requiredBilling = requiredBilling)
            ExpressCheckoutElementPage(testRules.compose).clickGooglePayButton()
        }
        assertGooglePayCalledWithRequiredBillingAddress()
    }

    private fun enqueueWalletPayment(finalTotal: Int, requiredBilling: Boolean) {
        val paymentMethod = createPaymentMethodWithBillingAddress().let { original ->
            original.copy(
                billingDetails = PaymentMethod.BillingDetails(
                    address = Address(
                        country = "US",
                        city = "New York",
                        state = "NY",
                        postalCode = "10001",
                        line1 = "123 Main St",
                        line2 = null,
                    ),
                ),
            )
        }
        enqueueSuccessfulGooglePayPayment(
            paymentMethod = paymentMethod,
            paymentDataUpdates = listOf(
                walletUpdate(GooglePayPaymentDataUpdate.CallbackTrigger.Initialize, "CA", "94103"),
                walletUpdate(GooglePayPaymentDataUpdate.CallbackTrigger.PaymentMethod, "NY", "10001"),
            ),
            expectedCallbackTotals = listOf(5399L, WALLET_TOTAL.toLong()),
        )
        networkRule.checkoutUpdate(
            bodyPart("tax_region[country]", "US"),
            bodyPart("tax_region[state]", "CA"),
            bodyPart("tax_region[postal_code]", "94103"),
        ) { taxResponse(it, total = 5399, requiredBilling = requiredBilling) }
        networkRule.checkoutUpdate(
            bodyPart("tax_region[country]", "US"),
            bodyPart("tax_region[state]", "NY"),
            bodyPart("tax_region[postal_code]", "10001"),
        ) { taxResponse(it, total = WALLET_TOTAL, requiredBilling = requiredBilling) }
        if (finalTotal == WALLET_TOTAL) {
            networkRule.checkoutConfirm(
                bodyPart("payment_method", paymentMethod.id),
                bodyPart("expected_amount", WALLET_TOTAL.toString()),
            ) { response ->
                response.testBodyFromFile("checkout-session-confirm.json") { json -> updateTotal(json, WALLET_TOTAL) }
            }
        } else {
            networkRule.checkoutConfirm(
                bodyPart("payment_method", paymentMethod.id),
                bodyPart("expected_amount", WALLET_TOTAL.toString()),
                responseFactory = ::expectedAmountMismatchResponse,
            )
            networkRule.checkoutFetch(
                responseFactory = { taxResponse(it, total = finalTotal, requiredBilling = requiredBilling) },
            )
            networkRule.checkoutUpdate(bodyPart("tax_region", "")) {
                taxResponse(it, total = INITIAL_TOTAL, requiredBilling = requiredBilling)
            }
        }
    }

    private fun assertResult(result: CheckoutElementsController.Result, finalTotal: Int) {
        if (finalTotal == WALLET_TOTAL) {
            assertThat(result).isInstanceOf(CheckoutElementsController.Result.Completed::class.java)
        } else {
            assertThat(result).isInstanceOf(CheckoutElementsController.Result.Failed::class.java)
            val error = (result as CheckoutElementsController.Result.Failed).error
            assertThat(error).isInstanceOf(APIException::class.java)
            assertThat((error as APIException).stripeError?.code).isEqualTo(EXPECTED_AMOUNT_MISMATCH_CODE)
        }
    }

    private fun walletUpdate(
        trigger: GooglePayPaymentDataUpdate.CallbackTrigger,
        state: String,
        postalCode: String,
    ) = GooglePayPaymentDataUpdate(
        callbackTrigger = trigger,
        shippingAddress = null,
        billingAddress = GooglePayPaymentDataUpdate.GooglePayAddress(
            countryCode = "US",
            administrativeArea = state,
            postalCode = postalCode,
            iso3166AdministrativeArea = null,
            locality = if (state == "CA") "San Francisco" else "New York",
        ),
    )

    private fun taxResponse(response: MockResponse, total: Int, requiredBilling: Boolean) {
        response.testBodyFromFile("checkout-session-init.json") { json ->
            json.put("customer_email", "checkout@example.com")
            json.remove("link_settings")
            json.put("billing_address_collection", if (requiredBilling) "required" else "auto")
            json.put(
                "automatic_tax",
                JSONObject().put("enabled", true).put("address_source", "billing")
                    .put("status", if (total == INITIAL_TOTAL) "requires_address" else "ready"),
            )
            updateTotal(json, total)
        }
    }

    private fun updateTotal(json: JSONObject, total: Int) {
        json.getJSONArray("items").getJSONObject(0).getJSONObject("one_time_price")
            .getJSONArray("items").getJSONObject(0).getJSONObject("amount_details")
            .put("total", total).put("tax_exclusive", total - INITIAL_TOTAL)
        json.getJSONObject("total_summary").put("total", total).put("tax_exclusive", total - INITIAL_TOTAL)
    }

    private companion object {
        const val INITIAL_TOTAL = 5099
        const val WALLET_TOTAL = 5499
    }
}
