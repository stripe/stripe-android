package com.stripe.android.paymentsheet

import com.google.common.truth.Truth.assertThat
import com.google.testing.junit.testparameterinjector.TestParameter
import com.google.testing.junit.testparameterinjector.TestParameterInjector
import com.stripe.android.networktesting.NetworkRule
import com.stripe.android.paymentsheet.utils.ApiConfigurationTestType
import com.stripe.android.paymentsheet.utils.ApiConfigurationTestTypeProvider
import com.stripe.android.model.PaymentMethod
import com.stripe.android.networktesting.RequestMatchers.bodyPart
import com.stripe.android.networktesting.RequestMatchers.host
import com.stripe.android.networktesting.RequestMatchers.method
import com.stripe.android.networktesting.RequestMatchers.not
import com.stripe.android.networktesting.RequestMatchers.path
import com.stripe.android.networktesting.RequestMatchers.query
import com.stripe.android.networktesting.TestApiKeys
import com.stripe.android.networktesting.elementsSession
import com.stripe.android.networktesting.testBodyFromFile
import com.stripe.android.paymentsheet.utils.IntegrationType
import com.stripe.android.paymentsheet.utils.MultipleInstancesTestType
import com.stripe.android.paymentsheet.utils.MultipleInstancesTestTypeProvider
import com.stripe.android.paymentsheet.utils.TestRules
import com.stripe.android.paymentsheet.utils.assertCompleted
import com.stripe.android.paymentsheet.utils.expectNoResult
import com.stripe.android.paymentsheet.utils.runMultiplePaymentSheetInstancesTest
import com.stripe.android.paymentsheet.utils.runPaymentSheetTest
import com.stripe.paymentelementnetwork.setupV1PaymentMethodsResponse
import com.stripe.paymentelementtestpages.SheetPage
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(TestParameterInjector::class)
internal class PaymentSheetDeferredTest(
    @TestParameter(valuesProvider = ApiConfigurationTestTypeProvider::class)
    private val apiConfigurationTestType: ApiConfigurationTestType,
) {
    @get:Rule
    val testRules: TestRules = TestRules.create(
        networkRule = NetworkRule(defaultMatcher = apiConfigurationTestType.defaultMatcher),
    )

    private val composeTestRule = testRules.compose
    private val networkRule = testRules.networkRule

    private val page: SheetPage = SheetPage(composeTestRule)

    private val integrationType: IntegrationType = IntegrationType.Compose

    private val defaultConfiguration = PaymentSheet.Configuration(
        merchantDisplayName = "Example, Inc.",
        paymentMethodLayout = PaymentSheet.PaymentMethodLayout.Horizontal,
    )

    @Test
    fun testDeferredIntentCardPayment() = runPaymentSheetTest(
        apiConfigurationTestType = apiConfigurationTestType,
        networkRule = networkRule,
        composeTestRule = testRules.compose,
        integrationType = integrationType,
        builder = {
            createIntentCallback { _, shouldSavePaymentMethod ->
                assertThat(shouldSavePaymentMethod).isFalse()
                CreateIntentResult.Success("pi_example_secret_example")
            }
        },
        resultCallback = ::assertCompleted,
    ) { testContext ->
        networkRule.elementsSession { response ->
            response.testBodyFromFile("elements-sessions-deferred_payment_intent_no_link.json")
        }

        testContext.presentPaymentSheet {
            presentWithIntentConfiguration(
                intentConfiguration = PaymentSheet.IntentConfiguration(
                    mode = PaymentSheet.IntentConfiguration.Mode.Payment(
                        amount = 5099,
                        currency = "usd",
                        captureMethod = PaymentSheet.IntentConfiguration.CaptureMethod.Automatic,
                    )
                ),
                configuration = apiConfigurationTestType.applyTo(defaultConfiguration),
            )
        }

        page.fillOutCardDetails()

        networkRule.enqueue(
            method("POST"),
            path("/v1/payment_methods"),
            bodyPart(
                "payment_user_agent",
                Regex("stripe-android/\\d*.\\d*.\\d*;PaymentSheet;deferred-intent;autopm")
            ),
            clientAttributionMetadataParamsForDeferredIntent(),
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
            method("POST"),
            path("/v1/payment_intents/pi_example/confirm"),
            not(
                bodyPart(
                    "payment_method_options[card][setup_future_usage]",
                    "off_session"
                )
            ),
            not(
                bodyPart(
                    "payment_method_data[payment_user_agent]",
                    Regex("stripe-android/\\d*.\\d*.\\d*;PaymentSheet;deferred-intent;autopm")
                )
            ),
        ) { response ->
            response.testBodyFromFile("payment-intent-confirm.json")
        }

        page.clickPrimaryButton()
    }

    @Test
    fun testDeferredIntentCardPayment_forSetup() = runPaymentSheetTest(
        apiConfigurationTestType = apiConfigurationTestType,
        networkRule = networkRule,
        composeTestRule = testRules.compose,
        integrationType = integrationType,
        builder = {
            createIntentCallback { _, shouldSavePaymentMethod ->
                assertThat(shouldSavePaymentMethod).isFalse()
                CreateIntentResult.Success("seti_example_secret_example")
            }
        },
        resultCallback = ::assertCompleted,
    ) { testContext ->
        networkRule.elementsSession { response ->
            response.testBodyFromFile("elements-sessions-deferred_payment_intent_no_link.json")
        }

        testContext.presentPaymentSheet {
            presentWithIntentConfiguration(
                intentConfiguration = PaymentSheet.IntentConfiguration(
                    mode = PaymentSheet.IntentConfiguration.Mode.Setup()
                ),
                configuration = apiConfigurationTestType.applyTo(defaultConfiguration),
            )
        }

        page.fillOutCardDetails()

        networkRule.enqueue(
            method("POST"),
            path("/v1/payment_methods"),
            clientAttributionMetadataParamsForDeferredIntent(),
        ) { response ->
            response.testBodyFromFile("payment-methods-create.json")
        }

        networkRule.enqueue(
            method("GET"),
            path("/v1/setup_intents/seti_example"),
        ) { response ->
            response.testBodyFromFile("setup-intent-get.json")
        }

        networkRule.enqueue(
            method("POST"),
            path("/v1/setup_intents/seti_example/confirm"),
        ) { response ->
            response.testBodyFromFile("setup-intent-confirm.json")
        }

        page.clickPrimaryButton()
    }

    @Test
    fun testDeferredIntentSavedCardPayment_forSetup() = runPaymentSheetTest(
        apiConfigurationTestType = apiConfigurationTestType,
        networkRule = networkRule,
        composeTestRule = testRules.compose,
        integrationType = integrationType,
        builder = {
            createIntentCallback { _, shouldSavePaymentMethod ->
                assertThat(shouldSavePaymentMethod).isFalse()
                CreateIntentResult.Success("seti_example_secret_example")
            }
        },
        resultCallback = ::assertCompleted,
    ) { testContext ->
        networkRule.elementsSession { response ->
            response.testBodyFromFile("elements-sessions-deferred_payment_intent_no_link.json")
        }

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

        testContext.presentPaymentSheet {
            presentWithIntentConfiguration(
                intentConfiguration = PaymentSheet.IntentConfiguration(
                    mode = PaymentSheet.IntentConfiguration.Mode.Setup()
                ),
                configuration = apiConfigurationTestType.applyTo(
                    PaymentSheet.Configuration.Builder("Example, Inc.")
                        .customer(PaymentSheet.CustomerConfiguration("cus_foobar", TestApiKeys.EPHEMERAL))
                        .paymentMethodLayout(PaymentSheet.PaymentMethodLayout.Vertical)
                        .build()
                ),
            )
        }

        page.assertSavedSelection("pm_12345")

        networkRule.enqueue(
            method("GET"),
            path("/v1/setup_intents/seti_example"),
        ) { response ->
            response.testBodyFromFile("setup-intent-get.json")
        }

        networkRule.enqueue(
            method("POST"),
            path("/v1/setup_intents/seti_example/confirm"),
            clientAttributionMetadataParamsForDeferredIntent(),
        ) { response ->
            response.testBodyFromFile("setup-intent-confirm.json")
        }

        page.clickPrimaryButton()
    }

    @Test
    fun testDeferredIntentCardPaymentWithCustomer() = runPaymentSheetTest(
        apiConfigurationTestType = apiConfigurationTestType,
        networkRule = networkRule,
        composeTestRule = testRules.compose,
        integrationType = integrationType,
        builder = {
            createIntentCallback { _, shouldSavePaymentMethod ->
                assertThat(shouldSavePaymentMethod).isFalse()
                CreateIntentResult.Success("pi_example_secret_example")
            }
        },
        resultCallback = ::assertCompleted,
    ) { testContext ->
        networkRule.elementsSession { response ->
            response.testBodyFromFile("elements-sessions-deferred_payment_intent_no_link.json")
        }

        networkRule.enqueue(
            method("GET"),
            path("/v1/payment_methods"),
            query("type", "card"),
            query("customer", "cus_foobar"),
        ) { response ->
            response.testBodyFromFile("payment-methods-get-success-empty.json")
        }

        networkRule.setupV1PaymentMethodsResponse(type = PaymentMethod.Type.USBankAccount.code)
        networkRule.setupV1PaymentMethodsResponse(type = PaymentMethod.Type.SepaDebit.code)

        testContext.presentPaymentSheet {
            presentWithIntentConfiguration(
                intentConfiguration = PaymentSheet.IntentConfiguration(
                    mode = PaymentSheet.IntentConfiguration.Mode.Payment(
                        amount = 5099,
                        currency = "usd",
                        captureMethod = PaymentSheet.IntentConfiguration.CaptureMethod.Automatic,
                    )
                ),
                configuration = apiConfigurationTestType.applyTo(
                    PaymentSheet.Configuration.Builder("Example, Inc.")
                        .customer(PaymentSheet.CustomerConfiguration("cus_foobar", TestApiKeys.EPHEMERAL))
                        .paymentMethodLayout(PaymentSheet.PaymentMethodLayout.Horizontal)
                        .build()
                ),
            )
        }

        page.fillOutCardDetails()

        networkRule.enqueue(
            method("POST"),
            path("/v1/payment_methods"),
            bodyPart(
                "payment_user_agent",
                Regex("stripe-android/\\d*.\\d*.\\d*;PaymentSheet;deferred-intent;autopm")
            ),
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
            method("POST"),
            path("/v1/payment_intents/pi_example/confirm"),
            not(
                bodyPart(
                    "payment_method_options[card][setup_future_usage]",
                    "off_session"
                )
            ),
            not(
                bodyPart(
                    "payment_method_data[payment_user_agent]",
                    Regex("stripe-android/\\d*.\\d*.\\d*;PaymentSheet;deferred-intent;autopm")
                )
            ),
        ) { response ->
            response.testBodyFromFile("payment-intent-confirm.json")
        }

        page.clickPrimaryButton()
    }

    @Test
    fun testDeferredIntentWithSavedCard_sendsClientAttributionMetadata() = runPaymentSheetTest(
        apiConfigurationTestType = apiConfigurationTestType,
        networkRule = networkRule,
        composeTestRule = testRules.compose,
        integrationType = integrationType,
        builder = {
            createIntentCallback { _, shouldSavePaymentMethod ->
                assertThat(shouldSavePaymentMethod).isFalse()
                CreateIntentResult.Success("pi_example_secret_example")
            }
        },
        resultCallback = ::assertCompleted,
    ) { testContext ->
        networkRule.elementsSession { response ->
            response.testBodyFromFile("elements-sessions-deferred_payment_intent_no_link.json")
        }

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

        testContext.presentPaymentSheet {
            presentWithIntentConfiguration(
                intentConfiguration = PaymentSheet.IntentConfiguration(
                    mode = PaymentSheet.IntentConfiguration.Mode.Payment(
                        amount = 5099,
                        currency = "usd",
                        captureMethod = PaymentSheet.IntentConfiguration.CaptureMethod.Automatic,
                    )
                ),
                configuration = apiConfigurationTestType.applyTo(
                    PaymentSheet.Configuration.Builder("Example, Inc.")
                        .customer(PaymentSheet.CustomerConfiguration("cus_foobar", TestApiKeys.EPHEMERAL))
                        .paymentMethodLayout(PaymentSheet.PaymentMethodLayout.Vertical)
                        .build()
                ),
            )
        }

        page.assertSavedSelection("pm_12345")

        networkRule.enqueue(
            method("GET"),
            path("/v1/payment_intents/pi_example"),
        ) { response ->
            response.testBodyFromFile("payment-intent-get-requires_payment_method.json")
        }

        networkRule.enqueue(
            method("POST"),
            path("/v1/payment_intents/pi_example/confirm"),
            clientAttributionMetadataParamsForDeferredIntent(),
        ) { response ->
            response.testBodyFromFile("payment-intent-confirm.json")
        }

        page.clickPrimaryButton()
    }

    @Test
    fun testDeferredIntentCardPaymentWithSaveFor() = runPaymentSheetTest(
        apiConfigurationTestType = apiConfigurationTestType,
        networkRule = networkRule,
        composeTestRule = testRules.compose,
        integrationType = integrationType,
        builder = {
            createIntentCallback { _, shouldSavePaymentMethod ->
                assertThat(shouldSavePaymentMethod).isTrue()
                CreateIntentResult.Success("pi_example_secret_example")
            }
        },
        resultCallback = ::assertCompleted,
    ) { testContext ->
        networkRule.elementsSession { response ->
            response.testBodyFromFile("elements-sessions-deferred_payment_intent_no_link.json")
        }

        networkRule.enqueue(
            method("GET"),
            path("/v1/payment_methods"),
            query("type", "card"),
            query("customer", "cus_foobar"),
        ) { response ->
            response.testBodyFromFile("payment-methods-get-success-empty.json")
        }

        networkRule.setupV1PaymentMethodsResponse(type = PaymentMethod.Type.USBankAccount.code)
        networkRule.setupV1PaymentMethodsResponse(type = PaymentMethod.Type.SepaDebit.code)

        testContext.presentPaymentSheet {
            presentWithIntentConfiguration(
                intentConfiguration = PaymentSheet.IntentConfiguration(
                    mode = PaymentSheet.IntentConfiguration.Mode.Payment(
                        amount = 5099,
                        currency = "usd",
                        captureMethod = PaymentSheet.IntentConfiguration.CaptureMethod.Automatic,
                    )
                ),
                configuration = apiConfigurationTestType.applyTo(
                    PaymentSheet.Configuration.Builder("Example, Inc.")
                        .customer(PaymentSheet.CustomerConfiguration("cus_foobar", TestApiKeys.EPHEMERAL))
                        .paymentMethodLayout(PaymentSheet.PaymentMethodLayout.Horizontal)
                        .build()
                ),
            )
        }

        page.fillOutCardDetails()
        page.checkSaveForFuture()

        networkRule.enqueue(
            method("POST"),
            path("/v1/payment_methods"),
            bodyPart(
                "payment_user_agent",
                Regex("stripe-android/\\d*.\\d*.\\d*;PaymentSheet;deferred-intent;autopm")
            ),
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
            method("POST"),
            path("/v1/payment_intents/pi_example/confirm"),
            bodyPart(
                "payment_method_options[card][setup_future_usage]",
                "off_session"
            ),
            not(
                bodyPart(
                    "payment_method_data[payment_user_agent]",
                    Regex("stripe-android/\\d*.\\d*.\\d*;PaymentSheet;deferred-intent;autopm")
                )
            ),
        ) { response ->
            response.testBodyFromFile("payment-intent-confirm.json")
        }

        page.clickPrimaryButton()
    }

    @Test
    fun testDeferredIntentFailedCardPayment() = runPaymentSheetTest(
        apiConfigurationTestType = apiConfigurationTestType,
        networkRule = networkRule,
        composeTestRule = testRules.compose,
        integrationType = integrationType,
        builder = {
            createIntentCallback { _, _ ->
                CreateIntentResult.Failure(
                    cause = Exception("We don't accept visa"),
                    displayMessage = "We don't accept visa"
                )
            }
        },
        resultCallback = ::expectNoResult,
    ) { testContext ->
        networkRule.elementsSession { response ->
            response.testBodyFromFile("elements-sessions-deferred_payment_intent_no_link.json")
        }

        testContext.presentPaymentSheet {
            presentWithIntentConfiguration(
                intentConfiguration = PaymentSheet.IntentConfiguration(
                    mode = PaymentSheet.IntentConfiguration.Mode.Payment(
                        amount = 2000,
                        currency = "usd",
                        captureMethod = PaymentSheet.IntentConfiguration.CaptureMethod.Automatic,
                    )
                ),
                configuration = apiConfigurationTestType.applyTo(defaultConfiguration),
            )
        }

        page.fillOutCardDetails()

        networkRule.enqueue(
            method("POST"),
            path("/v1/payment_methods"),
            bodyPart(
                "payment_user_agent",
                Regex("stripe-android/\\d*.\\d*.\\d*;PaymentSheet;deferred-intent;autopm")
            ),
        ) { response ->
            response.testBodyFromFile("payment-methods-create.json")
        }

        page.clickPrimaryButtonWithoutWaitingForDismissal()

        page.waitForText("We don't accept visa")
        testContext.markTestSucceeded()
    }

    @OptIn(DelicatePaymentSheetApi::class)
    @Test
    fun testDeferredIntentCardPaymentWithForcedSuccess() = runPaymentSheetTest(
        apiConfigurationTestType = apiConfigurationTestType,
        networkRule = networkRule,
        composeTestRule = testRules.compose,
        integrationType = integrationType,
        builder = {
            createIntentCallback { _, _ ->
                CreateIntentResult.Success(PaymentSheet.IntentConfiguration.COMPLETE_WITHOUT_CONFIRMING_INTENT)
            }
        },
        resultCallback = ::assertCompleted,
    ) { testContext ->
        networkRule.elementsSession { response ->
            response.testBodyFromFile("elements-sessions-deferred_payment_intent_no_link.json")
        }

        testContext.presentPaymentSheet {
            presentWithIntentConfiguration(
                intentConfiguration = PaymentSheet.IntentConfiguration(
                    mode = PaymentSheet.IntentConfiguration.Mode.Payment(
                        amount = 2000,
                        currency = "usd",
                        captureMethod = PaymentSheet.IntentConfiguration.CaptureMethod.Automatic,
                    )
                ),
                configuration = apiConfigurationTestType.applyTo(defaultConfiguration),
            )
        }

        page.fillOutCardDetails()

        networkRule.enqueue(
            method("POST"),
            path("/v1/payment_methods"),
            bodyPart(
                "payment_user_agent",
                Regex("stripe-android/\\d*.\\d*.\\d*;PaymentSheet;deferred-intent;autopm")
            ),
        ) { response ->
            response.testBodyFromFile("payment-methods-create.json")
        }

        page.clickPrimaryButton()
    }

    @Test
    fun testDeferredIntentKonbiniPayment() = runPaymentSheetTest(
        apiConfigurationTestType = apiConfigurationTestType,
        networkRule = networkRule,
        composeTestRule = testRules.compose,
        integrationType = integrationType,
        builder = {
            createIntentCallback { _, shouldSavePaymentMethod ->
                assertThat(shouldSavePaymentMethod).isFalse()
                CreateIntentResult.Success("pi_example_secret_example")
            }
        },
        resultCallback = ::assertCompleted,
    ) { testContext ->
        networkRule.elementsSession { response ->
            response.testBodyFromFile("elements-sessions-deferred_payment_intent_no_link.json")
        }

        testContext.presentPaymentSheet {
            presentWithIntentConfiguration(
                intentConfiguration = PaymentSheet.IntentConfiguration(
                    mode = PaymentSheet.IntentConfiguration.Mode.Payment(
                        amount = 5099,
                        currency = "usd",
                        captureMethod = PaymentSheet.IntentConfiguration.CaptureMethod.Automatic,
                    )
                ),
                configuration = apiConfigurationTestType.applyTo(
                    PaymentSheet.Configuration.Builder("Example, Inc")
                        .allowsDelayedPaymentMethods(true)
                        .paymentMethodLayout(PaymentSheet.PaymentMethodLayout.Horizontal)
                        .build()
                ),
            )
        }

        page.clickOnLpm("konbini")
        val phone = "1234567890"
        page.fillOutKonbini(
            fullName = "John Doe",
            email = "email@email.com",
            phone = phone,
        )

        networkRule.enqueue(
            method("POST"),
            path("/v1/payment_methods"),
            bodyPart(
                "payment_user_agent",
                Regex("stripe-android/\\d*.\\d*.\\d*;PaymentSheet;deferred-intent;autopm")
            ),
            clientAttributionMetadataParamsForDeferredIntent(),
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
            method("POST"),
            path("/v1/payment_intents/pi_example/confirm"),
            bodyPart(
                "payment_method_options[konbini][confirmation_number]",
                phone
            ),
            not(
                bodyPart(
                    "payment_method_data[payment_user_agent]",
                    Regex("stripe-android/\\d*.\\d*.\\d*;PaymentSheet;deferred-intent;autopm")
                )
            ),
        ) { response ->
            response.testBodyFromFile("payment-intent-confirm.json")
        }

        page.clickPrimaryButton()
    }

    @Test
    fun testDeferredPaymentIntent_withElementsSessionFailure() = runPaymentSheetTest(
        apiConfigurationTestType = apiConfigurationTestType,
        networkRule = networkRule,
        composeTestRule = testRules.compose,
        integrationType = integrationType,
        builder = {
            createIntentCallback { _, shouldSavePaymentMethod ->
                assertThat(shouldSavePaymentMethod).isFalse()
                CreateIntentResult.Success("pi_example_secret_example")
            }
        },
        resultCallback = ::assertCompleted,
    ) { testContext ->
        networkRule.elementsSession { response ->
            response.setResponseCode(500)
        }

        testContext.presentPaymentSheet {
            presentWithIntentConfiguration(
                intentConfiguration = PaymentSheet.IntentConfiguration(
                    mode = PaymentSheet.IntentConfiguration.Mode.Payment(
                        amount = 5099,
                        currency = "usd",
                        captureMethod = PaymentSheet.IntentConfiguration.CaptureMethod.Automatic,
                    )
                ),
                configuration = apiConfigurationTestType.applyTo(defaultConfiguration),
            )
        }

        page.fillOutCardDetails()

        networkRule.enqueue(
            method("POST"),
            path("/v1/payment_methods"),
            bodyPart(
                "payment_user_agent",
                Regex("stripe-android/\\d*.\\d*.\\d*;PaymentSheet;deferred-intent;autopm")
            ),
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
            method("POST"),
            path("/v1/payment_intents/pi_example/confirm"),
            not(
                bodyPart(
                    "payment_method_options[card][setup_future_usage]",
                    "off_session"
                )
            ),
            not(
                bodyPart(
                    "payment_method_data[payment_user_agent]",
                    Regex("stripe-android/\\d*.\\d*.\\d*;PaymentSheet;deferred-intent;autopm")
                )
            ),
        ) { response ->
            response.testBodyFromFile("payment-intent-confirm.json")
        }

        page.clickPrimaryButton()
    }

    @Test
    fun testDeferredSetupIntent_withElementsSessionFailure() = runPaymentSheetTest(
        apiConfigurationTestType = apiConfigurationTestType,
        networkRule = networkRule,
        composeTestRule = testRules.compose,
        integrationType = integrationType,
        builder = {
            createIntentCallback { _, shouldSavePaymentMethod ->
                assertThat(shouldSavePaymentMethod).isFalse()
                CreateIntentResult.Success("seti_example_secret_example")
            }
        },
        resultCallback = ::assertCompleted,
    ) { testContext ->
        networkRule.elementsSession { response ->
            response.setResponseCode(500)
        }

        testContext.presentPaymentSheet {
            presentWithIntentConfiguration(
                intentConfiguration = PaymentSheet.IntentConfiguration(
                    mode = PaymentSheet.IntentConfiguration.Mode.Setup()
                ),
                configuration = apiConfigurationTestType.applyTo(defaultConfiguration),
            )
        }

        page.fillOutCardDetails()

        networkRule.enqueue(
            method("POST"),
            path("/v1/payment_methods"),
        ) { response ->
            response.testBodyFromFile("payment-methods-create.json")
        }

        networkRule.enqueue(
            method("GET"),
            path("/v1/setup_intents/seti_example"),
        ) { response ->
            response.testBodyFromFile("setup-intent-get.json")
        }

        networkRule.enqueue(
            method("POST"),
            path("/v1/setup_intents/seti_example/confirm"),
        ) { response ->
            response.testBodyFromFile("setup-intent-confirm.json")
        }

        page.clickPrimaryButton()
    }

    @Test
    fun testDeferredIntentWithMultipleInstances(
        @TestParameter(valuesProvider = MultipleInstancesTestTypeProvider::class)
        testType: MultipleInstancesTestType,
    ) = runMultiplePaymentSheetInstancesTest(
        apiConfigurationTestType = apiConfigurationTestType,
        composeTestRule = testRules.compose,
        networkRule = networkRule,
        testType = testType,
        createIntentCallback = { _, _ ->
            CreateIntentResult.Success(clientSecret = "pi_example_secret_example")
        },
        resultCallback = ::assertCompleted,
    ) { testContext ->
        networkRule.elementsSession { response ->
            response.testBodyFromFile("elements-sessions-deferred_payment_intent_no_link.json")
        }

        testContext.presentPaymentSheet {
            presentWithIntentConfiguration(
                intentConfiguration = PaymentSheet.IntentConfiguration(
                    mode = PaymentSheet.IntentConfiguration.Mode.Payment(
                        amount = 5099,
                        currency = "usd",
                        captureMethod = PaymentSheet.IntentConfiguration.CaptureMethod.Automatic,
                    )
                ),
                configuration = apiConfigurationTestType.applyTo(defaultConfiguration),
            )
        }

        page.fillOutCardDetails()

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
            method("POST"),
            path("/v1/payment_intents/pi_example/confirm"),
        ) { response ->
            response.testBodyFromFile("payment-intent-confirm.json")
        }

        page.clickPrimaryButton()
    }
}
