package com.stripe.android.checkout

import android.os.Build
import android.os.StrictMode
import android.os.strictmode.IncorrectContextUseViolation
import androidx.annotation.RequiresApi
import com.google.common.truth.Truth.assertThat
import com.stripe.android.checkouttesting.DEFAULT_CHECKOUT_SESSION_ID
import com.stripe.android.checkouttesting.promotionCodeApply
import com.stripe.android.elements.PaymentElement
import com.stripe.android.networktesting.NetworkRule
import com.stripe.android.networktesting.RequestMatchers.bodyPart
import com.stripe.android.networktesting.testBodyFromFile
import com.stripe.android.paymentsheet.utils.TestRules
import com.stripe.android.testing.RetryRule
import org.json.JSONObject
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test
import java.util.concurrent.ConcurrentLinkedQueue
import kotlin.time.Duration.Companion.seconds

@OptIn(CheckoutSessionPreview::class)
internal class CheckoutPromotionCodeHCaptchaTest {
    private val networkRule = NetworkRule(validationTimeout = 5.seconds)

    // Minting a token depends on hcaptcha.com, so only this test retries on CI.
    @get:Rule
    val testRules: TestRules = TestRules.create(
        networkRule = networkRule,
        retryRule = RetryRule(5),
    )

    @Test
    @RequiresApi(Build.VERSION_CODES.S)
    fun testPromotionCodeApplySendsPassiveCaptchaToken() {
        assumeTrue(Build.VERSION.SDK_INT >= Build.VERSION_CODES.S)
        runCheckoutPaymentElementScenario(
            networkRule = networkRule,
            checkoutInitResponse = { response ->
                response.testBodyFromFile("checkout-session-init.json") { json ->
                    json.put("customer_email", "checkout@example.com")
                    json.remove("link_settings")
                    json.put("flags", JSONObject().put("elements_enable_passive_captcha", true))
                    json.put("passive_captcha", JSONObject().put("site_key", HCAPTCHA_SITE_KEY))
                }
            },
            setup = { controller ->
                assertThat(
                    controller.configure(
                        DEFAULT_CLIENT_SECRET,
                        CheckoutElementsController.Configuration().paymentElement(PaymentElement.Configuration()),
                    )
                )
                    .isInstanceOf(CheckoutElementsController.OperationResult.Succeeded::class.java)
            },
        ) {
            networkRule.promotionCodeApply(
                "10OFF",
                bodyPart("promotion_code[passive_captcha_token]", HCAPTCHA_TOKEN),
            ) { response ->
                response.testBodyFromFile("checkout-session-init.json") { json ->
                    json.put("customer_email", "checkout@example.com")
                    json.remove("link_settings")
                }
            }

            val violations = ConcurrentLinkedQueue<IncorrectContextUseViolation>()
            val previousPolicy = StrictMode.getVmPolicy()
            try {
                StrictMode.setVmPolicy(
                    StrictMode.VmPolicy.Builder()
                        .detectIncorrectContextUse()
                        .penaltyListener({ it.run() }) { violation ->
                            if (violation is IncorrectContextUseViolation) {
                                violations.add(violation)
                            }
                        }
                        .build()
                )
                assertThat(controller.applyPromotionCode("10OFF"))
                    .isInstanceOf(CheckoutElementsController.OperationResult.Succeeded::class.java)
                assertThat(violations).isEmpty()
                markTestSucceeded()
            } finally {
                StrictMode.setVmPolicy(previousPolicy)
            }
        }
    }

    private companion object {
        const val DEFAULT_CLIENT_SECRET = "${DEFAULT_CHECKOUT_SESSION_ID}_secret_example"

        // hCaptcha's test site key always mints this token.
        const val HCAPTCHA_SITE_KEY = "20000000-ffff-ffff-ffff-000000000002"
        const val HCAPTCHA_TOKEN = "20000000-aaaa-bbbb-cccc-000000000002"
    }
}
