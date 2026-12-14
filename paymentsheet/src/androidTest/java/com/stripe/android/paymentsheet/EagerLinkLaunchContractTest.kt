package com.stripe.android.paymentsheet

import android.app.Instrumentation
import android.content.Intent
import androidx.core.os.BundleCompat
import androidx.test.espresso.intent.Intents.getIntents
import androidx.test.espresso.intent.Intents.intending
import androidx.test.espresso.intent.matcher.IntentMatchers.hasComponent
import androidx.test.espresso.intent.rule.IntentsRule
import com.google.common.truth.Truth.assertThat
import com.stripe.android.checkout.CheckoutElementsController
import com.stripe.android.checkout.CheckoutSessionPreview
import com.stripe.android.checkout.runCheckoutPaymentElementScenario
import com.stripe.android.checkouttesting.DEFAULT_CHECKOUT_SESSION_ID
import com.stripe.android.core.utils.FeatureFlags
import com.stripe.android.elements.PaymentElement
import com.stripe.android.link.LinkAccountUpdate
import com.stripe.android.link.LinkActivity
import com.stripe.android.link.LinkActivityContract
import com.stripe.android.link.LinkActivityResult
import com.stripe.android.link.LinkExpressMode
import com.stripe.android.link.NativeLinkArgs
import com.stripe.android.networktesting.RequestMatchers.method
import com.stripe.android.networktesting.RequestMatchers.path
import com.stripe.android.networktesting.elementsSession
import com.stripe.android.networktesting.testBodyFromFile
import com.stripe.android.paymentelement.EmbeddedContentPage
import com.stripe.android.paymentelement.EmbeddedPaymentElement
import com.stripe.android.paymentelement.runEmbeddedPaymentElementTest
import com.stripe.android.paymentsheet.utils.ApiConfigurationTestType
import com.stripe.android.paymentsheet.utils.TestRules
import com.stripe.android.paymentsheet.utils.runPaymentSheetTest
import com.stripe.android.testing.FeatureFlagTestRule
import com.stripe.android.testing.waitUntilWithIdle
import com.stripe.paymentelementtestpages.SheetPage
import org.junit.Rule
import org.junit.Test

@OptIn(CheckoutSessionPreview::class)
internal class EagerLinkLaunchContractTest {
    @get:Rule
    val testRules = TestRules.create {
        around(IntentsRule())
            .around(FeatureFlagTestRule(FeatureFlags.nativeLinkEnabled, true))
            .around(FeatureFlagTestRule(FeatureFlags.nativeLinkAttestationEnabled, false))
    }

    private val networkRule = testRules.networkRule
    private val page = SheetPage(testRules.compose)

    @Test
    fun paymentSheetEagerlyLaunchesLinkForEligibleAccount() = runPaymentSheetTest(
        networkRule = networkRule,
        composeTestRule = testRules.compose,
        apiConfigurationTestType = ApiConfigurationTestType.PaymentConfigurationOnly,
        resultCallback = { error("Opening the sheet must not deliver a payment result: $it") },
    ) { context ->
        enqueueElementsSession()
        prepareEligibleLinkAccount()

        context.presentPaymentSheet {
            presentWithPaymentIntent(
                "pi_example_secret_example",
                PaymentSheet.Configuration(
                    merchantDisplayName = "Merchant, Inc.",
                    paymentMethodLayout = PaymentSheet.PaymentMethodLayout.Horizontal,
                    defaultBillingDetails = PaymentSheet.BillingDetails(email = "test@stripe.com"),
                ),
            )
        }

        testRules.compose.waitUntilWithIdle {
            getIntents().any(hasComponent(LinkActivity::class.java.name)::matches)
        }
        val linkIntent = getIntents().single(hasComponent(LinkActivity::class.java.name)::matches)
        val args = requireNotNull(
            BundleCompat.getParcelable(
                requireNotNull(linkIntent.extras), LinkActivity.EXTRA_ARGS, NativeLinkArgs::class.java,
            )
        )
        assertThat(args.linkExpressMode).isEqualTo(LinkExpressMode.ENABLED_NO_WEB_FALLBACK)
        page.assertIsOnFormPage()
        context.markTestSucceeded()
    }

    @Test
    fun embeddedDoesNotEagerlyLaunchLinkForEligibleAccount() = runEmbeddedPaymentElementTest(
        networkRule = networkRule,
        createIntentCallback = { _, _ -> error("Opening the form must not create an intent") },
        resultCallback = { error("Opening the form must not deliver a payment result: $it") },
    ) { context ->
        enqueueElementsSession()
        prepareEligibleLinkAccount()

        context.configure {
            formSheetAction(EmbeddedPaymentElement.FormSheetAction.Confirm)
                .defaultBillingDetails(PaymentSheet.BillingDetails(email = "test@stripe.com"))
        }

        EmbeddedContentPage(testRules.compose).clickOnLpm("card")
        assertFormWithoutLinkLaunch()
        context.markTestSucceeded()
    }

    @Test
    fun checkoutDoesNotEagerlyLaunchLinkForEligibleAccount() {
        prepareEligibleLinkAccount()
        runCheckoutPaymentElementScenario(
            networkRule = networkRule,
            checkoutInitResponse = { response ->
                response.testBodyFromFile("checkout-session-init.json") { json ->
                    json.put("customer_email", "test@stripe.com")
                }
            },
            setup = { controller ->
                assertThat(
                    controller.configure(
                        "${DEFAULT_CHECKOUT_SESSION_ID}_secret_example",
                        CheckoutElementsController.Configuration().paymentElement(PaymentElement.Configuration()),
                    )
                ).isInstanceOf(CheckoutElementsController.OperationResult.Succeeded::class.java)
            },
        ) {
            EmbeddedContentPage(testRules.compose).clickOnLpm("card")
            assertFormWithoutLinkLaunch()
            markTestSucceeded()
        }
    }

    private fun enqueueElementsSession() {
        networkRule.elementsSession { response ->
            response.testBodyFromFile("elements-sessions-requires_payment_method.json")
        }
    }

    private fun prepareEligibleLinkAccount() {
        // No customer/saved methods, native Link, and an existing account needing verification make
        // setupLinkWithEagerLaunch return true. Disabling attestation endpoints makes its attestation
        // check succeed without Play Integrity, as in PaymentSheet's native Link tests.
        networkRule.enqueue(method("POST"), path("/v1/consumers/sessions/lookup")) { response ->
            response.testBodyFromFile("consumer-session-lookup-exists-success.json")
        }
        // If a caller regresses to eager launch, let Link cancel back to the form so the intent
        // assertion below catches it even if the form is usable again.
        intending(hasComponent(LinkActivity::class.java.name)).respondWith(
            Instrumentation.ActivityResult(
                LinkActivity.RESULT_COMPLETE,
                Intent().putExtra(
                    LinkActivityContract.EXTRA_RESULT,
                    LinkActivityResult.Canceled(linkAccountUpdate = LinkAccountUpdate.None),
                ),
            )
        )
    }

    private fun assertFormWithoutLinkLaunch() {
        page.assertIsOnFormPage()
        assertThat(getIntents().map { it.component?.className }).containsNoneOf(
            "com.stripe.android.link.LinkActivity",
            "com.stripe.android.link.LinkForegroundActivity",
        )
    }
}
