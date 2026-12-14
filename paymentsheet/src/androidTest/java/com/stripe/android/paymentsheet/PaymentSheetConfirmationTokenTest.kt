package com.stripe.android.paymentsheet

import com.google.testing.junit.testparameterinjector.TestParameter
import com.google.testing.junit.testparameterinjector.TestParameterInjector
import com.stripe.android.networktesting.NetworkRule
import com.stripe.android.paymentsheet.utils.ApiConfigurationTestType
import com.stripe.android.paymentsheet.utils.ApiConfigurationTestTypeProvider
import com.stripe.android.model.PaymentMethod
import com.stripe.android.networktesting.RequestMatcher
import com.stripe.android.networktesting.RequestMatchers
import com.stripe.android.networktesting.RequestMatchers.bodyPart
import com.stripe.android.networktesting.RequestMatchers.hasBodyPart
import com.stripe.android.networktesting.RequestMatchers.host
import com.stripe.android.networktesting.RequestMatchers.method
import com.stripe.android.networktesting.RequestMatchers.not
import com.stripe.android.networktesting.RequestMatchers.path
import com.stripe.android.networktesting.RequestMatchers.query
import com.stripe.android.networktesting.ResponseReplacement
import com.stripe.android.networktesting.TestApiKeys
import com.stripe.android.networktesting.createConfirmationToken
import com.stripe.android.networktesting.elementsSession
import com.stripe.android.networktesting.testBodyFromFile
import com.stripe.android.paymentsheet.utils.PaymentSheetTestRunnerContext
import com.stripe.android.paymentsheet.utils.TestRules
import com.stripe.android.paymentsheet.utils.assertCompleted
import com.stripe.android.paymentsheet.utils.runPaymentSheetTest
import com.stripe.paymentelementnetwork.setupV1PaymentMethodsResponse
import com.stripe.paymentelementtestpages.SheetPage
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(TestParameterInjector::class)
internal class PaymentSheetConfirmationTokenTest(
    @TestParameter(valuesProvider = ApiConfigurationTestTypeProvider::class)
    private val apiConfigurationTestType: ApiConfigurationTestType,
) {
    @get:Rule
    val testRules: TestRules = TestRules.create(
        networkRule = NetworkRule(defaultMatcher = apiConfigurationTestType.defaultMatcher),
    )

    private val networkRule = testRules.networkRule

    private val page: SheetPage = SheetPage(testRules.compose)

    private enum class CustomerType {
        NewCustomer,
        ReturningCustomer,
    }

    private enum class PaymentMethodType {
        Card,
        CashAppWithSetupFutureUsage,
        SavedCard,
        SavedCardWithCvcRecollection,
    }

    @Test
    fun testSuccessfulPayment_withClientContext() = testSuccessfulPayment(
        isLiveMode = false,
        customerType = CustomerType.NewCustomer,
        paymentMethodType = PaymentMethodType.Card,
    )

    @Test
    fun testSuccessfulPayment_withSavedCard() = testSuccessfulPayment(
        isLiveMode = true,
        customerType = CustomerType.ReturningCustomer,
        paymentMethodType = PaymentMethodType.SavedCard,
    )

    @Test
    fun testSuccessfulPayment_withCashAppAndSetupFutureUsage() = testSuccessfulPayment(
        isLiveMode = true,
        customerType = CustomerType.NewCustomer,
        paymentMethodType = PaymentMethodType.CashAppWithSetupFutureUsage,
    )

    @Test
    fun testSuccessfulPayment_withSavedCardAndCvcRecollection() = testSuccessfulPayment(
        isLiveMode = true,
        customerType = CustomerType.ReturningCustomer,
        paymentMethodType = PaymentMethodType.SavedCardWithCvcRecollection,
    )

    private fun testSuccessfulPayment(
        isLiveMode: Boolean,
        customerType: CustomerType,
        paymentMethodType: PaymentMethodType,
    ) {
        runPaymentSheetTest(
        apiConfigurationTestType = apiConfigurationTestType,
            networkRule = networkRule,
            composeTestRule = testRules.compose,
            isLiveMode = isLiveMode,
            builder = {
                createIntentCallback { _ ->
                    CreateIntentResult.Success("pi_example_secret_example")
                }
            },
            resultCallback = ::assertCompleted,
        ) { testContext ->
            presentSheet(testContext, customerType, paymentMethodType)
            completePaymentMethodSelection(customerType, paymentMethodType)
            confirm(isLiveMode, paymentMethodType)
        }
    }

    @Test
    fun testSuccessfulSetup() {
        runPaymentSheetTest(
        apiConfigurationTestType = apiConfigurationTestType,
            networkRule = networkRule,
            composeTestRule = testRules.compose,
            isLiveMode = false,
            builder = {
                createIntentCallback { _ ->
                    CreateIntentResult.Success("seti_example_secret_example")
                }
            },
            resultCallback = ::assertCompleted,
        ) { testContext ->
            presentSheet(testContext, CustomerType.NewCustomer, PaymentMethodType.Card, isPayment = false)
            completePaymentMethodSelection(CustomerType.NewCustomer, PaymentMethodType.Card)
            confirm(isLiveMode = false, paymentMethodType = PaymentMethodType.Card, isPayment = false)
        }
    }

    private fun presentSheet(
        testContext: PaymentSheetTestRunnerContext,
        customerType: CustomerType,
        paymentMethodType: PaymentMethodType,
        isPayment: Boolean = true,
    ) {
        val nonManualCreation = query("deferred_intent[payment_method_creation_manual]", "false")
        if (paymentMethodType == PaymentMethodType.SavedCardWithCvcRecollection) {
            networkRule.elementsSession(nonManualCreation) { response ->
                response.testBodyFromFile("elements-sessions-requires_cvc_recollection.json")
            }
        } else {
            networkRule.elementsSession(nonManualCreation) { response ->
                response.testBodyFromFile("elements-sessions-deferred_payment_intent_no_link.json")
            }
        }

        if (customerType == CustomerType.ReturningCustomer) {
            networkRule.enqueue(
                method("GET"),
                path("/v1/payment_methods"),
                query("type", "card"),
                query("customer", "cus_foobar"),
            ) { response ->
                response.testBodyFromFile("payment-methods-get-success.json")
            }

            networkRule.setupV1PaymentMethodsResponse(type = PaymentMethod.Type.USBankAccount.code)
            networkRule.setupV1PaymentMethodsResponse(type = PaymentMethod.Type.SepaDebit.code)
        }

        testContext.presentPaymentSheet {
            presentWithIntentConfiguration(
                intentConfiguration = PaymentSheet.IntentConfiguration(
                    mode = if (isPayment) {
                        PaymentSheet.IntentConfiguration.Mode.Payment(
                            amount = 5099,
                            currency = "usd",
                            captureMethod = PaymentSheet.IntentConfiguration.CaptureMethod.Automatic,
                        )
                            .setupFutureUse(
                                if (paymentMethodType == PaymentMethodType.CashAppWithSetupFutureUsage) {
                                    PaymentSheet.IntentConfiguration.SetupFutureUse.OffSession
                                } else {
                                    null
                                }
                            )
                    } else {
                        PaymentSheet.IntentConfiguration.Mode.Setup()
                    },
                )
                    .requireCvcRecollection(paymentMethodType == PaymentMethodType.SavedCardWithCvcRecollection),
                configuration = testContext.apiConfigurationTestType.applyTo(
                    PaymentSheet.Configuration.Builder("Example, Inc.")
                        .paymentMethodLayout(PaymentSheet.PaymentMethodLayout.Horizontal)
                        .also {
                            if (customerType == CustomerType.ReturningCustomer) {
                                it.customer(
                                    PaymentSheet.CustomerConfiguration(
                                        "cus_foobar",
                                        TestApiKeys.EPHEMERAL
                                    )
                                )
                            }
                        }
                        .build()
                )
            )
        }
    }

    private fun completePaymentMethodSelection(
        customerType: CustomerType,
        paymentMethodType: PaymentMethodType,
    ) {
        when (customerType) {
            CustomerType.NewCustomer -> {
                if (paymentMethodType == PaymentMethodType.CashAppWithSetupFutureUsage) {
                    page.clickOnLpm("cashapp")
                } else {
                    page.fillOutCardDetails()
                }
            }
            CustomerType.ReturningCustomer -> {
                when (paymentMethodType) {
                    PaymentMethodType.Card -> {
                        page.addPaymentMethod()
                        page.fillOutCardDetails()
                    }
                    PaymentMethodType.SavedCard -> {
                        page.clickSavedCard("4242")
                    }
                    PaymentMethodType.SavedCardWithCvcRecollection -> {
                        page.fillCvcRecollection("123")
                    }
                    PaymentMethodType.CashAppWithSetupFutureUsage -> {
                        throw NotImplementedError(
                            "We do not test this payment method with returning customer"
                        )
                    }
                }
            }
        }
    }

    private fun confirm(
        isLiveMode: Boolean,
        paymentMethodType: PaymentMethodType,
        isPayment: Boolean = true,
    ) {
        enqueueConfirmationTokenCreation(isLiveMode, paymentMethodType, isPayment)
        if (isPayment) {
            enqueuePaymentIntentConfirmation()
        } else {
            enqueueSetupIntentConfirmation()
        }
        page.clickPrimaryButton()
    }

    private fun enqueueConfirmationTokenCreation(
        isLiveMode: Boolean,
        paymentMethodType: PaymentMethodType,
        isPayment: Boolean,
    ) {
        networkRule.createConfirmationToken(
            clientContext(isLiveMode, isPayment),
            cvcRecollection(paymentMethodType),
            mandateDataAndSetupFutureUsage(paymentMethodType, isPayment),
            clientAttributionMetadataParamsForDeferredIntent(),
        ) { response ->
            if (isPayment) {
                response.testBodyFromFile("confirmation-token-create-with-new-card.json")
            } else {
                response.testBodyFromFile(
                    "confirmation-token-create-with-new-card.json",
                    listOf(
                        ResponseReplacement(
                            original = "\"payment_intent\": \"pi_example\"",
                            new = "\"setup_intent\": \"seti_example\"",
                        )
                    )
                )
            }
        }
    }

    private fun enqueuePaymentIntentConfirmation() {
        networkRule.enqueue(
            path("/v1/payment_intents/pi_example"),
        ) { response ->
            response.testBodyFromFile("payment-intent-get-requires_payment_method.json")
        }
        networkRule.enqueue(
            method("POST"),
            path("/v1/payment_intents/pi_example/confirm"),
            bodyPart("confirmation_token", "ctoken_example"),
            bodyPart("return_url", "stripesdk://payment_return_url/com.stripe.android.paymentsheet.test"),
        ) { response ->
            response.testBodyFromFile("payment-intent-confirm.json")
        }
    }

    private fun enqueueSetupIntentConfirmation() {
        networkRule.enqueue(
            path("/v1/setup_intents/seti_example"),
        ) { response ->
            response.testBodyFromFile("setup-intent-get.json")
        }
        networkRule.enqueue(
            method("POST"),
            path("/v1/setup_intents/seti_example/confirm"),
            bodyPart("confirmation_token", "ctoken_example"),
            bodyPart("return_url", "stripesdk://payment_return_url/com.stripe.android.paymentsheet.test"),
        ) { response ->
            response.testBodyFromFile("setup-intent-confirm.json")
        }
    }

    private fun clientContext(isLiveMode: Boolean, isPayment: Boolean = true): RequestMatcher {
        // The client_context param is only sent in test mode when creating a confirmation token
        return if (isLiveMode) {
            not(hasBodyPart("client_context[mode]"))
        } else {
            // we only verify client context is not null here
            bodyPart(
                "client_context[mode]",
                if (isPayment) {
                    "payment"
                } else {
                    "setup"
                }
            )
        }
    }

    private fun cvcRecollection(paymentMethodType: PaymentMethodType): RequestMatcher {
        return if (paymentMethodType == PaymentMethodType.SavedCardWithCvcRecollection) {
            bodyPart(
                "payment_method_options[card][cvc]",
                "123"
            )
        } else {
            not(hasBodyPart("payment_method_options[card][cvc]"))
        }
    }

    private fun mandateDataAndSetupFutureUsage(
        paymentMethodType: PaymentMethodType,
        isPayment: Boolean = true
    ): RequestMatcher {
        return if (paymentMethodType == PaymentMethodType.CashAppWithSetupFutureUsage) {
            RequestMatchers.composite(
                bodyPart(
                    "mandate_data[customer_acceptance][type]",
                    "online"
                ),
                bodyPart(
                    "setup_future_usage",
                    "off_session"
                ),
            )
        } else {
            RequestMatchers.composite(
                not(hasBodyPart("mandate_data[customer_acceptance][type]")),
                if (isPayment) {
                    not(hasBodyPart("setup_future_usage"))
                } else {
                    bodyPart(
                        "setup_future_usage",
                        "off_session"
                    )
                }
            )
        }
    }
}
