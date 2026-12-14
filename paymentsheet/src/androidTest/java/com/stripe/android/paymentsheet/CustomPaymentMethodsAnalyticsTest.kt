package com.stripe.android.paymentsheet

import com.google.testing.junit.testparameterinjector.TestParameter
import com.google.testing.junit.testparameterinjector.TestParameterInjector
import android.content.Context
import android.net.Uri
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.stripe.android.networktesting.withAnalyticHosts
import com.stripe.android.paymentsheet.utils.ApiConfigurationTestType
import com.stripe.android.paymentsheet.utils.ApiConfigurationTestTypeProvider
import com.stripe.android.core.networking.ApiRequest
import com.stripe.android.networktesting.AdvancedFraudSignalsTestRule
import com.stripe.android.networktesting.NetworkRule
import com.stripe.android.networktesting.RequestMatcher
import com.stripe.android.networktesting.RequestMatchers.analyticsPayloadField
import com.stripe.android.networktesting.elementsSession
import com.stripe.android.networktesting.testBodyFromFile
import com.stripe.android.paymentelement.CustomPaymentMethodResult
import com.stripe.android.paymentelement.CustomPaymentMethodResultHandler
import com.stripe.android.paymentsheet.utils.GooglePayRepositoryTestRule
import com.stripe.android.paymentsheet.utils.IntegrationType
import com.stripe.android.paymentsheet.utils.TestRules
import com.stripe.android.paymentsheet.utils.assertCompleted
import com.stripe.android.paymentsheet.utils.runPaymentSheetTest
import com.stripe.paymentelementtestpages.SheetPage
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import kotlin.time.Duration.Companion.seconds

@RunWith(TestParameterInjector::class)
internal class CustomPaymentMethodsAnalyticsTest(
    @TestParameter(valuesProvider = ApiConfigurationTestTypeProvider::class)
    private val apiConfigurationTestType: ApiConfigurationTestType,
) {
    private val networkRule = NetworkRule(
        defaultMatcher = apiConfigurationTestType.defaultMatcher,
        hostsToTrack = listOf(ApiRequest.API_HOST).withAnalyticHosts(),
        validationTimeout = 5.seconds, // Analytics requests happen async.
    )
    private val applicationContext = ApplicationProvider.getApplicationContext<Context>()

    @get:Rule
    val testRules: TestRules = TestRules.create(networkRule = networkRule) {
        around(GooglePayRepositoryTestRule())
            .around(AdvancedFraudSignalsTestRule())
    }

    private val page = SheetPage(testRules.compose)

    @Test
    fun testSuccessful() = runPaymentSheetTest(
        apiConfigurationTestType = apiConfigurationTestType,
        networkRule = networkRule,
        composeTestRule = testRules.compose,
        integrationType = IntegrationType.Compose,
        builder = {
            confirmCustomPaymentMethodCallback { _, _ ->
                CustomPaymentMethodResultHandler.handleCustomPaymentMethodResult(
                    context = applicationContext,
                    customPaymentMethodResult = CustomPaymentMethodResult.completed(),
                )
            }
        },
        resultCallback = ::assertCompleted,
    ) { context ->
        networkRule.elementsSession { response ->
            response.testBodyFromFile("elements-sessions-cpms.json")
        }

        validateAnalyticsRequest(eventName = "mc_load_started")
        validateAnalyticsRequest(
            eventName = "mc_load_succeeded",
            analyticsPayloadField("mpe_config[custom_payment_methods]", "cpmt_123")
        )
        validateAnalyticsRequest(eventName = "mc_complete_sheet_newpm_show")
        validateAnalyticsRequest(eventName = "mc_form_shown")
        validateAnalyticsRequest(
            eventName = "mc_initial_displayed_payment_methods",
            analyticsPayloadField("hidden_payment_methods", ""),
            analyticsPayloadField("visible_payment_methods", Uri.encode("cpmt_123,card")),
            analyticsPayloadField("payment_method_layout", "horizontal"),
        )

        context.presentPaymentSheet {
            presentWithPaymentIntent(
                paymentIntentClientSecret = "pi_example_secret_example",
                configuration = apiConfigurationTestType.applyTo(
                    PaymentSheet.Configuration.Builder(merchantDisplayName = "Merchant, Inc.")
                        .customPaymentMethods(
                            listOf(
                                PaymentSheet.CustomPaymentMethod(
                                    id = "cpmt_123",
                                    subtitle = "Pay now",
                                    disableBillingDetailCollection = true,
                                )
                            )
                        )
                        .paymentMethodLayout(PaymentSheet.PaymentMethodLayout.Horizontal)
                        .paymentMethodOrder(listOf("cpmt_123", "card"))
                        .build()
                )
            )
        }

        validateAnalyticsRequest(eventName = "mc_confirm_button_tapped")
        validateAnalyticsRequest(
            eventName = "paymentsheet.custom_payment_method.launch_success",
            analyticsPayloadField("custom_payment_method_type", "cpmt_123")
        )
        validateAnalyticsRequest(
            eventName = "mc_complete_payment_newpm_success",
            analyticsPayloadField("selected_lpm", "cpmt_123")
        )

        page.clickPrimaryButton()
    }

    private fun validateAnalyticsRequest(
        eventName: String,
        vararg requestMatchers: RequestMatcher
    ) {
        networkRule.validateAnalyticsRequest(
            eventName = eventName,
            productUsage = setOf("PaymentSheet"),
            requestMatchers = requestMatchers,
        )
    }
}
