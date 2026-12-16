package com.stripe.android.paymentsheet

import android.os.Build
import com.google.common.truth.Truth.assertThat
import com.google.testing.junit.testparameterinjector.TestParameter
import com.google.testing.junit.testparameterinjector.TestParameterInjector
import com.stripe.android.checkout.CheckoutElementsController
import com.stripe.android.checkout.CheckoutSessionPreview
import com.stripe.android.checkout.runCheckoutPaymentElementScenario
import com.stripe.android.checkouttesting.DEFAULT_CHECKOUT_SESSION_ID
import com.stripe.android.checkouttesting.checkoutConfirm
import com.stripe.android.core.networking.ApiRequest
import com.stripe.android.core.networking.LegacyAnalyticsRequestFactory
import com.stripe.android.core.utils.FeatureFlags
import com.stripe.android.core.version.StripeSdkVersion
import com.stripe.android.elements.PaymentElement
import com.stripe.android.networktesting.AdvancedFraudSignalsTestRule
import com.stripe.android.networktesting.NetworkRule
import com.stripe.android.networktesting.RequestMatcher
import com.stripe.android.networktesting.RequestMatchers.analyticsPayloadField
import com.stripe.android.networktesting.RequestMatchers.bodyPart
import com.stripe.android.networktesting.RequestMatchers.hasBodyPart
import com.stripe.android.networktesting.RequestMatchers.hasQueryParam
import com.stripe.android.networktesting.RequestMatchers.header
import com.stripe.android.networktesting.RequestMatchers.host
import com.stripe.android.networktesting.RequestMatchers.method
import com.stripe.android.networktesting.RequestMatchers.path
import com.stripe.android.networktesting.TestApiKeys
import com.stripe.android.networktesting.elementsSession
import com.stripe.android.networktesting.testBodyFromFile
import com.stripe.android.networktesting.withAnalyticHosts
import com.stripe.android.paymentelement.EmbeddedContentPage
import com.stripe.android.paymentelement.EmbeddedPaymentElement
import com.stripe.android.paymentelement.assertCompleted
import com.stripe.android.paymentelement.runEmbeddedPaymentElementTest
import com.stripe.android.paymentsheet.utils.ApiConfigurationTestType
import com.stripe.android.paymentsheet.utils.GooglePayRepositoryTestRule
import com.stripe.android.paymentsheet.utils.TestRules
import com.stripe.android.paymentsheet.utils.assertCompleted
import com.stripe.android.paymentsheet.utils.runPaymentSheetTest
import com.stripe.android.testing.FeatureFlagTestRule
import com.stripe.paymentelementtestpages.FormPage
import com.stripe.paymentelementtestpages.SheetPage
import org.json.JSONObject
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.util.Locale
import kotlin.time.Duration.Companion.seconds

@OptIn(CheckoutSessionPreview::class)
@RunWith(TestParameterInjector::class)
internal class AnalyticsMigrationTest {
    private val networkRule = NetworkRule(
        hostsToTrack = listOf(ApiRequest.API_HOST).withAnalyticHosts(),
        validationTimeout = 5.seconds, // Analytics requests happen async.
    )

    @get:Rule
    val testRules: TestRules = TestRules.create(networkRule = networkRule) {
        around(AdvancedFraudSignalsTestRule())
            .around(GooglePayRepositoryTestRule())
            .around(FeatureFlagTestRule(FeatureFlags.sendAnalyticsToR, isEnabled = true))
    }

    private val sheetPage = SheetPage(testRules.compose)
    private val embeddedContentPage = EmbeddedContentPage(testRules.compose)
    private val formPage = FormPage(testRules.compose)

    @Before
    fun setUp() {
        LegacyAnalyticsRequestFactory.sendAnalyticsToRStripe = false
    }

    @After
    fun tearDown() {
        LegacyAnalyticsRequestFactory.sendAnalyticsToRStripe = false
    }

    @Test
    fun testPaymentSheet(
        @TestParameter analyticsToREnabled: Boolean,
    ) = runPaymentSheetTest(
        networkRule = networkRule,
        composeTestRule = testRules.compose,
        apiConfigurationTestType = ApiConfigurationTestType.PaymentConfigurationOnly,
        resultCallback = ::assertCompleted,
    ) { testContext ->
        val productUsage = setOf("PaymentSheet")

        networkRule.elementsSession { response ->
            response.testBodyFromFile("elements-sessions-requires_payment_method.json") { json ->
                json.getJSONObject("flags").put(ANALYTICS_TO_R_FLAG, analyticsToREnabled)
            }
        }
        // Reported before the session is loaded.
        validateAnalyticsRequest(eventName = "mc_load_started", productUsage = productUsage, sentToR = false)
        validateAnalyticsRequest(
            eventName = "mc_load_succeeded",
            productUsage = productUsage,
            sentToR = analyticsToREnabled,
            analyticsPayloadField("mpe_config[payment_method_layout]", "horizontal"),
        )
        validateAnalyticsRequests(
            "mc_complete_sheet_newpm_show",
            "mc_form_shown",
            "mc_cardscan_api_check_failed",
            "mc_initial_displayed_payment_methods",
            "stripe_android.card_metadata_pk_available",
            productUsage = productUsage,
            sentToR = analyticsToREnabled,
        )
        testContext.presentPaymentSheet {
            presentWithPaymentIntent(
                paymentIntentClientSecret = "pi_example_secret_example",
                configuration = PaymentSheet.Configuration(
                    merchantDisplayName = "Example, Inc.",
                    paymentMethodLayout = PaymentSheet.PaymentMethodLayout.Horizontal,
                ),
            )
        }

        validateAnalyticsRequests(
            "mc_form_interacted",
            "mc_card_number_completed",
            "mc_form_completed",
            productUsage = productUsage,
            sentToR = analyticsToREnabled,
        )

        sheetPage.fillOutCardDetails()

        networkRule.enqueue(
            host("api.stripe.com"),
            method("POST"),
            path("/v1/payment_intents/pi_example/confirm"),
        ) { response ->
            response.testBodyFromFile("payment-intent-confirm.json")
        }

        validateAnalyticsRequests(
            "mc_confirm_button_tapped",
            "stripe_android.paymenthandler.confirm.started",
            "stripe_android.confirm_returnurl_null",
            "stripe_android.payment_intent_confirmation",
            "stripe_android.paymenthandler.confirm.finished",
            "mc_complete_payment_newpm_success",
            "mc_billing_address_completed",
            productUsage = productUsage,
            sentToR = analyticsToREnabled,
        )
        sheetPage.clickPrimaryButton()
    }

    @Test
    fun testEmbeddedPaymentElement(
        @TestParameter analyticsToREnabled: Boolean,
    ) = runEmbeddedPaymentElementTest(
        networkRule = networkRule,
        createIntentCallback = { _, _ -> CreateIntentResult.Success("pi_example_secret_12345") },
        resultCallback = ::assertCompleted,
    ) { testContext ->
        val productUsage = setOf("EmbeddedPaymentElement")

        networkRule.elementsSession { response ->
            response.testBodyFromFile("elements-sessions-requires_payment_method.json") { json ->
                json.getJSONObject("flags").put(ANALYTICS_TO_R_FLAG, analyticsToREnabled)
            }
        }

        validateAnalyticsRequest(eventName = "mc_load_started", productUsage = productUsage, sentToR = false)
        validateAnalyticsRequests(
            "mc_load_succeeded",
            "mc_embedded_sheet_newpm_show",
            "mc_initial_displayed_payment_methods",
            productUsage = productUsage,
            sentToR = analyticsToREnabled,
        )

        testContext.configure {
            formSheetAction(EmbeddedPaymentElement.FormSheetAction.Confirm)
        }

        validateAnalyticsRequests(
            "mc_carousel_payment_method_tapped",
            "mc_form_shown",
            "mc_cardscan_api_check_failed",
            "stripe_android.card_metadata_pk_available",
            productUsage = productUsage,
            sentToR = analyticsToREnabled,
        )

        embeddedContentPage.clickOnLpm("card")

        validateAnalyticsRequests(
            "mc_form_interacted",
            "mc_card_number_completed",
            "mc_form_completed",
            productUsage = productUsage,
            sentToR = analyticsToREnabled,
        )

        formPage.fillOutCardDetails()

        networkRule.enqueue(
            method("POST"),
            path("/v1/payment_methods"),
        ) { response ->
            response.testBodyFromFile("payment-methods-create.json")
        }
        networkRule.enqueue(
            method("GET"),
            path("/v1/payment_intents/pi_example"),
        ) { response ->
            response.testBodyFromFile("payment-intent-get-requires_payment_method.json")
        }
        networkRule.enqueue(
            host("api.stripe.com"),
            method("POST"),
            path("/v1/payment_intents/pi_example/confirm"),
        ) { response ->
            response.testBodyFromFile("payment-intent-confirm.json")
        }
        validateAnalyticsRequest(
            eventName = "stripe_android.payment_method_creation",
            productUsage = productUsage + setOf("deferred-intent", "autopm"),
            sentToR = analyticsToREnabled,
        )
        validateAnalyticsRequests(
            "stripe_android.payment_intent_retrieval",
            "stripe_android.paymenthandler.confirm.started",
            "stripe_android.confirm_returnurl_null",
            "stripe_android.payment_intent_confirmation",
            "stripe_android.paymenthandler.confirm.finished",
            "mc_confirm_button_tapped",
            "mc_embedded_payment_success",
            "mc_dismiss",
            productUsage = productUsage,
            sentToR = analyticsToREnabled,
        )
        sheetPage.clickPrimaryButton()

        formPage.waitUntilMissing()
    }

    @Test
    fun testCheckoutElements(
        @TestParameter analyticsToREnabled: Boolean,
    ) {
        val productUsage = setOf("checkout_elements")
        var checkoutResult: CheckoutElementsController.Result? = null

        runCheckoutPaymentElementScenario(
            networkRule = networkRule,
            resultCallback = { result -> checkoutResult = result },
            checkoutInitResponse = { response ->
                response.testBodyFromFile("checkout-session-init.json") { json ->
                    json.put("customer_email", "checkout@example.com")
                    json.remove("link_settings")
                    json.put("flags", JSONObject().put(ANALYTICS_TO_R_FLAG, analyticsToREnabled))
                }
            },
            setup = { controller ->
                // Reported before the session is loaded.
                validateAnalyticsRequest(
                    eventName = "checkout_elements.init.started",
                    productUsage = productUsage,
                    sentToR = false,
                )
                validateAnalyticsRequests(
                    "checkout_elements.init.succeeded",
                    "mc_initial_displayed_payment_methods",
                    productUsage = productUsage,
                    sentToR = analyticsToREnabled,
                )
                assertThat(
                    controller.configure(
                        "${DEFAULT_CHECKOUT_SESSION_ID}_secret_example",
                        CheckoutElementsController.Configuration().paymentElement(PaymentElement.Configuration()),
                    )
                ).isInstanceOf(CheckoutElementsController.OperationResult.Succeeded::class.java)
            },
        ) {
            validateAnalyticsRequests(
                "mc_carousel_payment_method_tapped",
                "mc_form_shown",
                "mc_cardscan_api_check_failed",
                "stripe_android.card_metadata_pk_available",
                productUsage = productUsage,
                sentToR = analyticsToREnabled,
            )
            embeddedContentPage.clickOnLpm("card")

            validateAnalyticsRequests(
                "mc_form_interacted",
                "mc_card_number_completed",
                "mc_form_completed",
                productUsage = productUsage,
                sentToR = analyticsToREnabled,
            )
            formPage.fillOutCardDetails()

            validateAnalyticsRequests(
                "mc_confirm_button_tapped",
                "mc_dismiss",
                productUsage = productUsage,
                sentToR = analyticsToREnabled,
            )
            sheetPage.clickPrimaryButton()
            formPage.waitUntilMissing()

            networkRule.checkoutConfirm(
                bodyPart("payment_method_data[type]", "card"),
                bodyPart("payment_method_data[card][number]", "4242424242424242"),
            ) { response ->
                // Every session response carries the flag, and the latest response decides the destination.
                response.testBodyFromFile("checkout-session-confirm.json") { json ->
                    json.put("flags", JSONObject().put(ANALYTICS_TO_R_FLAG, analyticsToREnabled))
                }
            }
            validateAnalyticsRequests(
                "checkout_elements.confirm.started",
                "checkout_elements.confirm.succeeded",
                productUsage = productUsage,
                sentToR = analyticsToREnabled,
            )
            confirm()
        }

        assertThat(checkoutResult).isInstanceOf(CheckoutElementsController.Result.Completed::class.java)
    }

    private fun validateAnalyticsRequests(
        vararg eventNames: String,
        productUsage: Set<String>,
        sentToR: Boolean,
    ) {
        eventNames.forEach { eventName ->
            validateAnalyticsRequest(eventName = eventName, productUsage = productUsage, sentToR = sentToR)
        }
    }

    private fun validateAnalyticsRequest(
        eventName: String,
        productUsage: Set<String>,
        sentToR: Boolean,
        vararg requestMatchers: RequestMatcher,
    ) {
        if (sentToR) {
            networkRule.validateAnalyticsV2Request(
                eventName = eventName,
                analyticsPayloadField("product_usage", productUsage.joinToString(",")),
                // The legacy payload is kept, alongside the fields required by r.stripe.com.
                bodyPart("event", eventName),
                bodyPart("publishable_key", TestApiKeys.PUBLISHABLE),
                *dataPayloadMatchers(sentToR = true),
                *rStripeMatchers(),
                *requestMatchers,
            )
        } else {
            // The publishable key is validated by the default authorization of the request.
            networkRule.validateAnalyticsRequest(
                eventName = eventName,
                productUsage = productUsage,
                *dataPayloadMatchers(sentToR = false),
                *requestMatchers,
            )
        }
    }

    private fun dataPayloadMatchers(sentToR: Boolean): Array<RequestMatcher> {
        val expectedValues = mapOf(
            "analytics_ua" to "analytics.stripe_android-1.0",
            "bindings_version" to StripeSdkVersion.VERSION_NAME,
            "os_name" to Build.VERSION.CODENAME,
            "os_release" to Build.VERSION.RELEASE,
            "os_version" to Build.VERSION.SDK_INT.toString(),
            "device_type" to "${Build.MANUFACTURER}_${Build.BRAND}_${Build.MODEL}",
            "locale" to Locale.getDefault().toString(),
        ).map { (name, value) -> analyticsPayloadField(name, value) }

        // The values of these depend on the device, the host app, or when the event was created.
        val expectedFields = listOf(
            "is_development",
            "session_id",
            "timestamp",
            "app_name",
            "app_version",
            "app_min_os_version",
        ).map { name -> if (sentToR) hasBodyPart(name) else hasQueryParam(name) }

        return (expectedValues + expectedFields).toTypedArray()
    }

    private fun rStripeMatchers(): Array<RequestMatcher> {
        return arrayOf(
            bodyPart("client_id", "stripe-mobile-payments-sdk"),
            bodyPart("event_id", UUID_REGEX),
            hasBodyPart("created"),
            bodyPart("uses_work_manager", "false"),
            header("origin", "stripe-mobile-payments-sdk-android"),
            header("user-agent", "Stripe/v1 android/${StripeSdkVersion.VERSION_NAME}"),
        )
    }

    private companion object {
        const val ANALYTICS_TO_R_FLAG = "ocs_mobile_enable_analytics_to_r"
        val UUID_REGEX = Regex("[0-9a-f]{8}(-[0-9a-f]{4}){3}-[0-9a-f]{12}")
    }
}
