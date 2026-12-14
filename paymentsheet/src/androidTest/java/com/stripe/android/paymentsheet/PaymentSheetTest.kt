package com.stripe.android.paymentsheet

import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.test.espresso.intent.rule.IntentsRule
import com.google.testing.junit.testparameterinjector.TestParameter
import com.google.testing.junit.testparameterinjector.TestParameterInjector
import com.stripe.android.paymentsheet.utils.ApiConfigurationTestType
import com.stripe.android.paymentsheet.utils.ApiConfigurationTestTypeProvider
import com.stripe.android.model.CardBrand
import com.stripe.android.model.PaymentMethod
import com.stripe.android.networktesting.NetworkRule
import com.stripe.android.networktesting.RequestMatchers.bodyPart
import com.stripe.android.networktesting.RequestMatchers.doesNotContainHeader
import com.stripe.android.networktesting.RequestMatchers.header
import com.stripe.android.networktesting.RequestMatchers.host
import com.stripe.android.networktesting.RequestMatchers.method
import com.stripe.android.networktesting.RequestMatchers.path
import com.stripe.android.networktesting.RequestMatchers.query
import com.stripe.android.networktesting.ResponseReplacement
import com.stripe.android.networktesting.TestApiKeys
import com.stripe.android.networktesting.elementsSession
import com.stripe.android.networktesting.testBodyFromFile
import com.stripe.android.paymentsheet.ui.TEST_TAG_MODIFY_BADGE
import com.stripe.android.paymentsheet.utils.IntegrationType
import com.stripe.android.paymentsheet.utils.IntegrationTypeProvider
import com.stripe.android.paymentsheet.utils.TestRules
import com.stripe.android.paymentsheet.utils.UsBankAccountFormTestUtils
import com.stripe.android.paymentsheet.utils.assertCompleted
import com.stripe.android.paymentsheet.utils.assertFailed
import com.stripe.android.paymentsheet.utils.expectNoResult
import com.stripe.android.paymentsheet.utils.runPaymentSheetTest
import com.stripe.android.testing.PaymentMethodFactory
import com.stripe.paymentelementnetwork.setupV1PaymentMethodsResponse
import com.stripe.paymentelementtestpages.FormPage
import okhttp3.mockwebserver.SocketPolicy
import com.stripe.paymentelementtestpages.SheetPage
import org.json.JSONArray
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(TestParameterInjector::class)
internal class PaymentSheetTest(
    @TestParameter(valuesProvider = ApiConfigurationTestTypeProvider::class)
    private val apiConfigurationTestType: ApiConfigurationTestType,
) {
    private val networkRule = NetworkRule(defaultMatcher = apiConfigurationTestType.defaultMatcher)

    @get:Rule
    val testRules: TestRules = TestRules.create(networkRule = networkRule) {
        around(IntentsRule())
    }

    private val composeTestRule = testRules.compose

    private val page: SheetPage = SheetPage(composeTestRule)

    @TestParameter(valuesProvider = IntegrationTypeProvider::class)
    lateinit var integrationType: IntegrationType

    private val defaultConfiguration = PaymentSheet.Configuration(
        merchantDisplayName = "Example, Inc.",
        paymentMethodLayout = PaymentSheet.PaymentMethodLayout.Horizontal,
    )

    @Test
    fun testSuccessfulCardPayment() = runPaymentSheetTest(
        apiConfigurationTestType = apiConfigurationTestType,
        networkRule = networkRule,
        composeTestRule = testRules.compose,
        integrationType = integrationType,
        resultCallback = ::assertCompleted,
    ) { testContext ->
        networkRule.elementsSession { response ->
            response.testBodyFromFile("elements-sessions-requires_payment_method.json")
        }

        testContext.presentPaymentSheet {
            presentWithPaymentIntent(
                paymentIntentClientSecret = "pi_example_secret_example",
                configuration = apiConfigurationTestType.applyTo(defaultConfiguration),
            )
        }

        page.fillOutCardDetails()

        networkRule.enqueue(
            method("POST"),
            path("/v1/payment_intents/pi_example/confirm"),
            clientAttributionMetadataParamsInPaymentMethodData(),
            topLevelClientAttributionMetadataParams(),
        ) { response ->
            response.testBodyFromFile("payment-intent-confirm.json")
        }

        page.clickPrimaryButtonWithoutWaitingForDismissal()
    }

    @Test
    fun testSuccessfulPayByBankPayment() = runPaymentSheetTest(
        apiConfigurationTestType = apiConfigurationTestType,
        networkRule = networkRule,
        composeTestRule = testRules.compose,
        integrationType = integrationType,
        resultCallback = ::assertCompleted,
    ) { testContext ->
        networkRule.elementsSession { response ->
            response.testBodyFromFile("elements-sessions-pay_by_bank.json")
        }

        testContext.presentPaymentSheet {
            presentWithPaymentIntent(
                paymentIntentClientSecret = "pi_example_secret_example",
                configuration = apiConfigurationTestType.applyTo(defaultConfiguration),
            )
        }

        page.clickOnLpm("pay_by_bank")

        networkRule.enqueue(
            method("POST"),
            path("/v1/payment_intents/pi_example/confirm"),
            clientAttributionMetadataParamsInPaymentMethodData(),
            topLevelClientAttributionMetadataParams(),
        ) { response ->
            response.testBodyFromFile("payment-intent-confirm.json")
        }

        page.clickPrimaryButton()
    }

    @Test
    fun testSuccessfulLpmPayment() = runPaymentSheetTest(
        apiConfigurationTestType = apiConfigurationTestType,
        networkRule = networkRule,
        composeTestRule = testRules.compose,
        integrationType = integrationType,
        resultCallback = ::assertCompleted,
    ) { testContext ->
        networkRule.elementsSession { response ->
            response.testBodyFromFile("elements-sessions-requires_payment_method.json")
        }

        testContext.presentPaymentSheet {
            presentWithPaymentIntent(
                paymentIntentClientSecret = "pi_example_secret_example",
                configuration = apiConfigurationTestType.applyTo(defaultConfiguration),
            )
        }

        page.clickOnLpm("cashapp")

        networkRule.enqueue(
            method("POST"),
            path("/v1/payment_intents/pi_example/confirm"),
            clientAttributionMetadataParamsInPaymentMethodData(),
            topLevelClientAttributionMetadataParams(),
        ) { response ->
            response.testBodyFromFile("payment-intent-confirm.json")
        }

        page.clickPrimaryButton()
    }

    @Test
    fun testSuccessfulUsBankPayment() = runPaymentSheetTest(
        apiConfigurationTestType = apiConfigurationTestType,
        networkRule = networkRule,
        composeTestRule = testRules.compose,
        integrationType = integrationType,
        resultCallback = ::assertCompleted,
    ) { testContext ->
        UsBankAccountFormTestUtils.setupSuccessfulCompletionOfUsBankAccountForm()

        networkRule.elementsSession { response ->
            response.testBodyFromFile("elements-sessions-requires_payment_method.json")
        }

        testContext.presentPaymentSheet {
            presentWithPaymentIntent(
                paymentIntentClientSecret = "pi_example_secret_example",
                configuration = apiConfigurationTestType.applyTo(
                    PaymentSheet.Configuration(
                        merchantDisplayName = "Example, Inc.",
                        paymentMethodLayout = PaymentSheet.PaymentMethodLayout.Horizontal,
                        allowsDelayedPaymentMethods = true,
                    )
                ),
            )
        }

        page.clickOnLpm("us_bank_account")
        val formPage = FormPage(composeTestRule)

        formPage.fillOutName()
        formPage.fillOutEmail()
        page.clickPrimaryButtonWithoutWaitingForDismissal()

        networkRule.enqueue(
            method("POST"),
            path("/v1/payment_intents/pi_example/confirm"),
            clientAttributionMetadataParamsInPaymentMethodData(),
            topLevelClientAttributionMetadataParams(),
        ) { response ->
            response.testBodyFromFile("payment-intent-confirm.json")
        }

        page.clickPrimaryButton()
    }

    @Test
    fun testSocketErrorCardPayment() = runPaymentSheetTest(
        apiConfigurationTestType = apiConfigurationTestType,
        networkRule = networkRule,
        composeTestRule = testRules.compose,
        integrationType = integrationType,
        resultCallback = ::expectNoResult,
    ) { testContext ->
        networkRule.elementsSession { response ->
            response.testBodyFromFile("elements-sessions-requires_payment_method.json")
        }

        testContext.presentPaymentSheet {
            presentWithPaymentIntent(
                paymentIntentClientSecret = "pi_example_secret_example",
                configuration = apiConfigurationTestType.applyTo(defaultConfiguration),
            )
        }

        page.fillOutCardDetails()

        networkRule.enqueue(
            method("POST"),
            path("/v1/payment_intents/pi_example/confirm"),
        ) { response ->
            response.socketPolicy = SocketPolicy.DISCONNECT_AFTER_REQUEST
        }

        page.clickPrimaryButtonWithoutWaitingForDismissal()
        page.waitForText("An error occurred. Check your connection and try again.")
        page.assertNoText("IOException", substring = true)
        testContext.markTestSucceeded()
    }

    @Test
    fun testInsufficientFundsCardPayment() = runPaymentSheetTest(
        apiConfigurationTestType = apiConfigurationTestType,
        networkRule = networkRule,
        composeTestRule = testRules.compose,
        integrationType = integrationType,
        resultCallback = ::expectNoResult,
    ) { testContext ->
        networkRule.elementsSession { response ->
            response.testBodyFromFile("elements-sessions-requires_payment_method.json")
        }

        testContext.presentPaymentSheet {
            presentWithPaymentIntent(
                paymentIntentClientSecret = "pi_example_secret_example",
                configuration = apiConfigurationTestType.applyTo(defaultConfiguration),
            )
        }

        page.fillOutCardDetails()

        networkRule.enqueue(
            method("POST"),
            path("/v1/payment_intents/pi_example/confirm"),
        ) { response ->
            response.setResponseCode(402)
            response.testBodyFromFile("payment-intent-confirm-insufficient-funds.json")
        }

        page.clickPrimaryButtonWithoutWaitingForDismissal()
        page.waitForText("Your card has insufficient funds.")
        page.assertNoText("StripeException", substring = true)
        testContext.markTestSucceeded()
    }

    @Test
    fun testSuccessfulDelayedSuccessPayment() = runPaymentSheetTest(
        apiConfigurationTestType = apiConfigurationTestType,
        networkRule = networkRule,
        composeTestRule = testRules.compose,
        integrationType = integrationType,
        successTimeoutSeconds = 10L,
        resultCallback = ::assertCompleted,
    ) { testContext ->
        networkRule.elementsSession { response ->
            response.testBodyFromFile("elements-sessions-requires_payment_method.json")
        }

        testContext.presentPaymentSheet {
            presentWithPaymentIntent(
                paymentIntentClientSecret = "pi_example_secret_example",
                configuration = apiConfigurationTestType.applyTo(defaultConfiguration),
            )
        }

        page.fillOutCardDetails()

        networkRule.enqueue(
            method("POST"),
            path("/v1/payment_intents/pi_example/confirm"),
        ) { response ->
            response.testBodyFromFile("payment-intent-confirm_with-requires_action-status.json")
        }

        networkRule.enqueue(
            method("GET"),
            path("/v1/payment_intents/pi_example"),
        ) { response ->
            response.testBodyFromFile("payment-intent-get-success.json")
        }

        page.clickPrimaryButton()
    }

    @Test
    fun testFailureWhenSetupRequestsFail() = runPaymentSheetTest(
        apiConfigurationTestType = apiConfigurationTestType,
        networkRule = networkRule,
        composeTestRule = testRules.compose,
        integrationType = integrationType,
        resultCallback = ::assertFailed,
    ) { testContext ->
        networkRule.elementsSession { response ->
            response.setResponseCode(500)
        }

        networkRule.enqueue(
            method("GET"),
            path("/v1/payment_intents/pi_example"),
        ) { response ->
            response.setResponseCode(400)
        }

        testContext.presentPaymentSheet {
            presentWithPaymentIntent(
                paymentIntentClientSecret = "pi_example_secret_example",
                configuration = apiConfigurationTestType.applyTo(defaultConfiguration),
            )
        }
    }

    @Test
    fun testPaymentIntentWithCardBrandChoiceSuccess_Selector() = runPaymentSheetTest(
        apiConfigurationTestType = apiConfigurationTestType,
        networkRule = networkRule,
        composeTestRule = testRules.compose,
        integrationType = integrationType,
        resultCallback = ::assertCompleted,
    ) { testContext ->
        networkRule.elementsSession { response ->
            response.testBodyFromFile("elements-sessions-requires_payment_method_with_cbc.json")
        }

        testContext.presentPaymentSheet {
            presentWithPaymentIntent(
                paymentIntentClientSecret = "pi_example_secret_example",
                configuration = apiConfigurationTestType.applyTo(defaultConfiguration),
            )
        }

        page.fillOutCardDetailsWithCardBrandChoiceSelector()

        networkRule.enqueue(
            method("POST"),
            path("/v1/payment_intents/pi_example/confirm"),
            bodyPart(
                "payment_method_data[card][networks][preferred]",
                "cartes_bancaires"
            ),
        ) { response ->
            response.testBodyFromFile("payment-intent-confirm.json")
        }

        page.clickPrimaryButton()
    }

    @Test
    fun testPaymentIntentWithCardBrandChoiceSuccess_PreferredBrands_Deselect() = runPaymentSheetTest(
        apiConfigurationTestType = apiConfigurationTestType,
        networkRule = networkRule,
        composeTestRule = testRules.compose,
        integrationType = integrationType,
        resultCallback = ::assertCompleted,
    ) { testContext ->
        networkRule.elementsSession { response ->
            response.testBodyFromFile("elements-sessions-requires_payment_method_with_cbc.json")
        }

        testContext.presentPaymentSheet {
            presentWithPaymentIntent(
                paymentIntentClientSecret = "pi_example_secret_example",
                configuration = apiConfigurationTestType.applyTo(
                    PaymentSheet.Configuration(
                        merchantDisplayName = "Example, Inc.",
                        paymentMethodLayout = PaymentSheet.PaymentMethodLayout.Horizontal,
                        preferredNetworks = listOf(CardBrand.CartesBancaires)
                    )
                ),
            )
        }

        // Cartes Bancaire selected by default, re-click will deselect
        page.fillOutCardDetailsWithCardBrandChoiceSelector()

        networkRule.enqueue(
            method("POST"),
            path("/v1/payment_intents/pi_example/confirm")
        ) { response ->
            response.testBodyFromFile("payment-intent-confirm.json")
        }

        page.clickPrimaryButton()
    }

    @Test
    fun testPaymentIntentReturnsFailureWhenAlreadySucceeded() = runPaymentSheetTest(
        apiConfigurationTestType = apiConfigurationTestType,
        networkRule = networkRule,
        composeTestRule = testRules.compose,
        integrationType = integrationType,
        resultCallback = ::assertFailed,
    ) { testContext ->
        networkRule.elementsSession { response ->
            response.testBodyFromFile("elements-sessions-payment_intent_success.json")
        }

        testContext.presentPaymentSheet {
            presentWithPaymentIntent(
                paymentIntentClientSecret = "pi_example_secret_example",
                configuration = apiConfigurationTestType.applyTo(defaultConfiguration),
            )
        }
    }

    @Test
    fun testCardMetadataQueryExecutedOncePerCardSessionForBin() {
        repeat(2) {
            runPaymentSheetTest(
        apiConfigurationTestType = apiConfigurationTestType,
                networkRule = networkRule,
                composeTestRule = testRules.compose,
                integrationType = integrationType,
                resultCallback = ::assertCompleted,
            ) { testContext ->
                networkRule.elementsSession { response ->
                    response.testBodyFromFile("elements-sessions-requires_payment_method_with_cbc.json")
                }

                testContext.presentPaymentSheet {
                    presentWithPaymentIntent(
                        paymentIntentClientSecret = "pi_example_secret_example",
                        configuration = apiConfigurationTestType.applyTo(defaultConfiguration),
                    )
                }

                networkRule.enqueue(
                    method("GET"),
                    path("edge-internal/card-metadata"),
                    header("Authorization", "Bearer ${TestApiKeys.PUBLISHABLE}"),
                    doesNotContainHeader("Stripe-Account"),
                    applyDefaultAuthorization = false,
                ) { response ->
                    response.testBodyFromFile("card-metadata-get.json")
                }

                page.fillOutCardDetails()
                page.clearCard()
                page.fillCard()
                page.clearCard()
                page.fillCard()

                networkRule.enqueue(
                    method("POST"),
                    path("/v1/payment_intents/pi_example/confirm")
                ) { response ->
                    response.testBodyFromFile("payment-intent-confirm.json")
                }

                page.clickPrimaryButton()
            }
        }
    }

    @Test
    fun testPaymentIntentWithCvcRecollection() = runPaymentSheetTest(
        apiConfigurationTestType = apiConfigurationTestType,
        networkRule = networkRule,
        composeTestRule = testRules.compose,
        integrationType = integrationType,
        resultCallback = ::assertCompleted,
    ) { testContext ->
        networkRule.elementsSession { response ->
            response.testBodyFromFile("elements-sessions-requires_cvc_recollection.json")
        }

        networkRule.enqueue(
            host("api.stripe.com"),
            method("GET"),
            path("/v1/payment_methods"),
            query("type", PaymentMethod.Type.Card.code)
        ) { response ->
            response.testBodyFromFile("payment-methods-get-success.json")
        }

        networkRule.setupV1PaymentMethodsResponse(type = PaymentMethod.Type.USBankAccount.code)
        networkRule.setupV1PaymentMethodsResponse(type = PaymentMethod.Type.SepaDebit.code)

        testContext.presentPaymentSheet {
            presentWithPaymentIntent(
                paymentIntentClientSecret = "pi_example_secret_example",
                configuration = apiConfigurationTestType.applyTo(
                    PaymentSheet.Configuration(
                        merchantDisplayName = "Merchant, Inc.",
                        customer = PaymentSheet.CustomerConfiguration(
                            id = "cus_1",
                            ephemeralKeySecret = TestApiKeys.EPHEMERAL,
                        ),
                        paymentMethodLayout = PaymentSheet.PaymentMethodLayout.Horizontal,
                    )
                ),
            )
        }

        networkRule.enqueue(
            method("POST"),
            path("/v1/payment_intents/pi_example/confirm"),
            bodyPart("payment_method_options[card][cvc]", "123")
        ) { response ->
            response.testBodyFromFile("payment-intent-confirm.json")
        }

        page.fillCvcRecollection("123")
        page.clickPrimaryButton()
    }

    @Test
    fun testDeferredIntentWithCvcRecollection() = runPaymentSheetTest(
        apiConfigurationTestType = apiConfigurationTestType,
        networkRule = networkRule,
        composeTestRule = testRules.compose,
        resultCallback = ::assertCompleted,
        builder = {
            createIntentCallback { _, _ ->
                CreateIntentResult.Success("pi_example_secret_example")
            }
        }
    ) { testContext ->
        networkRule.elementsSession(
            query("deferred_intent[payment_method_options][card][require_cvc_recollection]", "true")
        ) { response ->
            val cardsArray = JSONArray()

            val cardPaymentMethodId = "pm_54545454"
            cardsArray.put(PaymentMethodFactory.convertCardToJson(PaymentMethodFactory.card(cardPaymentMethodId)))

            response.testBodyFromFile(
                filename = "elements-sessions-deferred_intent_and_default_pms_enabled.json",
                replacements = listOf(
                    ResponseReplacement(
                        "DEFAULT_PAYMENT_METHOD_HERE",
                        "\"$cardPaymentMethodId\""
                    ),
                    ResponseReplacement(
                        "[PAYMENT_METHODS_HERE]",
                        cardsArray.toString(2),
                    )
                )
            )
        }

        testContext.presentPaymentSheet {
            presentWithIntentConfiguration(
                intentConfiguration = PaymentSheet.IntentConfiguration(
                    mode = PaymentSheet.IntentConfiguration.Mode.Payment(
                        amount = 5000,
                        currency = "USD",
                        captureMethod = PaymentSheet.IntentConfiguration.CaptureMethod.Automatic,
                    ),
                )
                    .requireCvcRecollection(true),
                configuration = apiConfigurationTestType.applyTo(
                    defaultConfiguration.newBuilder()
                        .customer(
                            customer = PaymentSheet.CustomerConfiguration.createWithCustomerSession(
                                id = "cus_1",
                                clientSecret = "cuss_654321",
                            )
                        )
                        .link(
                            PaymentSheet.LinkConfiguration.Builder()
                                .display(PaymentSheet.LinkConfiguration.Display.Never)
                                .build()
                        )
                        .build()
                ),
            )
        }

        page.fillCvcRecollection("123")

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
            bodyPart("payment_method_options[card][cvc]", "123")
        ) { response ->
            response.testBodyFromFile("payment-intent-confirm.json")
        }

        page.clickPrimaryButton()
    }

    @Test
    fun testSavedUsBankAccountMandateNotDisplayDuringCardCheckout() = runPaymentSheetTest(
        apiConfigurationTestType = apiConfigurationTestType,
        networkRule = networkRule,
        composeTestRule = testRules.compose,
        integrationType = integrationType,
        resultCallback = ::assertCompleted,
    ) { testContext ->
        networkRule.elementsSession { response ->
            response.testBodyFromFile("elements-sessions-requires_payment_method.json")
        }

        networkRule.enqueue(
            host("api.stripe.com"),
            method("GET"),
            path("/v1/payment_methods"),
            query("type", "card"),
        ) { response ->
            response.testBodyFromFile("payment-methods-get-success-empty.json")
        }

        networkRule.enqueue(
            host("api.stripe.com"),
            method("GET"),
            path("/v1/payment_methods"),
            query("type", "us_bank_account"),
        ) { response ->
            response.testBodyFromFile("payment-methods-get-success-us-bank.json")
        }

        networkRule.setupV1PaymentMethodsResponse(type = PaymentMethod.Type.SepaDebit.code)

        testContext.presentPaymentSheet {
            presentWithPaymentIntent(
                paymentIntentClientSecret = "pi_example_secret_example",
                configuration = apiConfigurationTestType.applyTo(
                    PaymentSheet.Configuration.Builder(
                        merchantDisplayName = "Merchant, Inc."
                    )
                        .customer(
                            customer = PaymentSheet.CustomerConfiguration(
                                id = "cus_1",
                                ephemeralKeySecret = TestApiKeys.EPHEMERAL,
                            )
                        )
                        .allowsDelayedPaymentMethods(true)
                        .link(PaymentSheet.LinkConfiguration.Builder().display(PaymentSheet.LinkConfiguration.Display.Never).build())
                        .build()
                )
            )
        }

        page.assertSavedSelection("pm_6789")
        page.assertHasMandate("By continuing, you agree to authorize payments", substring = true)
        page.clickOnLpm("card", forVerticalMode = true)
        page.fillOutCardDetails()

        networkRule.enqueue(
            method("POST"),
            path("/v1/payment_intents/pi_example/confirm"),
        ) { response ->
            response.setResponseCode(500)
        }

        page.clickPrimaryButtonWithoutWaitingForDismissal()
        page.assertMandateIsMissing()
        testContext.markTestSucceeded()
    }

    @Test
    fun testSavedUsBankPayment_sendsClientAttributionMetadata() = runPaymentSheetTest(
        apiConfigurationTestType = apiConfigurationTestType,
        networkRule = networkRule,
        composeTestRule = testRules.compose,
        integrationType = integrationType,
        resultCallback = ::assertCompleted,
    ) { testContext ->
        networkRule.elementsSession { response ->
            response.testBodyFromFile("elements-sessions-requires_payment_method.json")
        }

        networkRule.enqueue(
            host("api.stripe.com"),
            method("GET"),
            path("/v1/payment_methods"),
            query("type", "card"),
        ) { response ->
            response.testBodyFromFile("payment-methods-get-success-empty.json")
        }

        networkRule.enqueue(
            host("api.stripe.com"),
            method("GET"),
            path("/v1/payment_methods"),
            query("type", "us_bank_account"),
        ) { response ->
            response.testBodyFromFile("payment-methods-get-success-us-bank.json")
        }

        networkRule.setupV1PaymentMethodsResponse(type = PaymentMethod.Type.SepaDebit.code)

        testContext.presentPaymentSheet {
            presentWithPaymentIntent(
                paymentIntentClientSecret = "pi_example_secret_example",
                configuration = apiConfigurationTestType.applyTo(
                    PaymentSheet.Configuration.Builder(
                        merchantDisplayName = "Merchant, Inc."
                    )
                        .customer(
                            customer = PaymentSheet.CustomerConfiguration(
                                id = "cus_1",
                                ephemeralKeySecret = TestApiKeys.EPHEMERAL,
                            )
                        )
                        .allowsDelayedPaymentMethods(true)
                        .link(PaymentSheet.LinkConfiguration.Builder().display(PaymentSheet.LinkConfiguration.Display.Never).build())
                        .build()
                )
            )
        }

        page.assertSavedSelection("pm_6789")

        networkRule.enqueue(
            method("POST"),
            path("/v1/payment_intents/pi_example/confirm"),
            topLevelClientAttributionMetadataParams(),
        ) { response ->
            response.testBodyFromFile("payment-intent-confirm.json")
        }

        page.clickPrimaryButton()
    }

    @Test
    fun testSavedCardPayment_sendsClientAttributionMetadata() = runPaymentSheetTest(
        apiConfigurationTestType = apiConfigurationTestType,
        networkRule = networkRule,
        composeTestRule = testRules.compose,
        integrationType = integrationType,
        resultCallback = ::assertCompleted,
    ) { testContext ->
        networkRule.elementsSession { response ->
            response.testBodyFromFile("elements-sessions-requires_payment_method.json")
        }

        networkRule.enqueue(
            host("api.stripe.com"),
            method("GET"),
            path("/v1/payment_methods"),
            query("type", "card"),
        ) { response ->
            response.testBodyFromFile("payment-methods-get-success.json")
        }

        networkRule.setupV1PaymentMethodsResponse(type = PaymentMethod.Type.SepaDebit.code)

        networkRule.enqueue(
            host("api.stripe.com"),
            method("GET"),
            path("/v1/payment_methods"),
            query("type", "us_bank_account"),
        ) { response ->
            response.testBodyFromFile("payment-methods-get-success-empty.json")
        }

        testContext.presentPaymentSheet {
            presentWithPaymentIntent(
                paymentIntentClientSecret = "pi_example_secret_example",
                configuration = apiConfigurationTestType.applyTo(
                    PaymentSheet.Configuration.Builder(
                        merchantDisplayName = "Merchant, Inc."
                    )
                        .customer(
                            customer = PaymentSheet.CustomerConfiguration(
                                id = "cus_1",
                                ephemeralKeySecret = TestApiKeys.EPHEMERAL,
                            )
                        )
                        .allowsDelayedPaymentMethods(true)
                        .link(PaymentSheet.LinkConfiguration.Builder().display(PaymentSheet.LinkConfiguration.Display.Never).build())
                        .build()
                )
            )
        }

        page.assertSavedSelection("pm_12345")

        networkRule.enqueue(
            method("POST"),
            path("/v1/payment_intents/pi_example/confirm"),
            topLevelClientAttributionMetadataParams(),
        ) { response ->
            response.testBodyFromFile("payment-intent-confirm.json")
        }

        page.clickPrimaryButton()
    }

    @Test
    fun testPrimaryButtonAccessibility() = runPaymentSheetTest(
        apiConfigurationTestType = apiConfigurationTestType,
        networkRule = networkRule,
        composeTestRule = testRules.compose,
        integrationType = integrationType,
        resultCallback = ::assertCompleted,
    ) { testContext ->
        networkRule.elementsSession { response ->
            response.testBodyFromFile("elements-sessions-requires_payment_method.json")
        }

        testContext.presentPaymentSheet {
            presentWithPaymentIntent(
                paymentIntentClientSecret = "pi_example_secret_example",
                configuration = apiConfigurationTestType.applyTo(defaultConfiguration),
            )
        }

        page.fillOutCardDetails()

        page.assertPrimaryButton(
            expectedStateDescription = "Pay \$50.99",
            canPay = true
        )

        page.clearCard()

        page.assertPrimaryButton(
            expectedStateDescription = "Pay \$50.99",
            canPay = false
        )

        testContext.markTestSucceeded()
    }

    @Test
    fun testFocusFirstEditBadgeOnEdit() = runPaymentSheetTest(
        apiConfigurationTestType = apiConfigurationTestType,
        networkRule = networkRule,
        composeTestRule = testRules.compose,
        integrationType = integrationType,
        resultCallback = ::assertCompleted,
    ) { testContext ->
        networkRule.elementsSession { response ->
            response.testBodyFromFile("elements-sessions-requires_cvc_recollection.json")
        }

        networkRule.enqueue(
            host("api.stripe.com"),
            method("GET"),
            path("/v1/payment_methods"),
            query("type", PaymentMethod.Type.Card.code)
        ) { response ->
            response.testBodyFromFile("payment-methods-get-success.json")
        }

        networkRule.setupV1PaymentMethodsResponse(type = PaymentMethod.Type.USBankAccount.code)
        networkRule.setupV1PaymentMethodsResponse(type = PaymentMethod.Type.SepaDebit.code)

        testContext.presentPaymentSheet {
            presentWithPaymentIntent(
                paymentIntentClientSecret = "pi_example_secret_example",
                configuration = apiConfigurationTestType.applyTo(
                    PaymentSheet.Configuration(
                        merchantDisplayName = "Merchant, Inc.",
                        customer = PaymentSheet.CustomerConfiguration(
                            id = "cus_1",
                            ephemeralKeySecret = TestApiKeys.EPHEMERAL,
                        ),
                        paymentMethodLayout = PaymentSheet.PaymentMethodLayout.Horizontal,
                    )
                ),
            )
        }

        page.clickEditButton()

        // Check that the first badge is focused
        composeTestRule
            .onAllNodesWithTag(TEST_TAG_MODIFY_BADGE)[0]
            .assertIsFocused()

        testContext.markTestSucceeded()
    }

    @Test
    fun testTermsDisplayNeverHidesMandate() = runPaymentSheetTest(
        apiConfigurationTestType = apiConfigurationTestType,
        networkRule = networkRule,
        composeTestRule = testRules.compose,
        integrationType = integrationType,
        builder = {
            createIntentCallback { _ ->
                error("Not expected to be called.")
            }
        },
        resultCallback = ::assertCompleted,
    ) { testContext ->
        networkRule.elementsSession { response ->
            response.testBodyFromFile("elements-sessions-requires_payment_method.json")
        }

        val configurationWithTermsDisplayNever = PaymentSheet.Configuration.Builder(
            merchantDisplayName = "Example, Inc."
        )
            .termsDisplay(
                mapOf(
                    PaymentMethod.Type.Card to PaymentSheet.TermsDisplay.NEVER
                )
            )
            .paymentMethodLayout(PaymentSheet.PaymentMethodLayout.Horizontal)
            .build()

        testContext.presentPaymentSheet {
            presentWithIntentConfiguration(
                intentConfiguration = PaymentSheet.IntentConfiguration(
                    mode = PaymentSheet.IntentConfiguration.Mode.Payment(
                        amount = 5000,
                        currency = "USD",
                        captureMethod = PaymentSheet.IntentConfiguration.CaptureMethod.Automatic,
                    )
                        .setupFutureUse(PaymentSheet.IntentConfiguration.SetupFutureUse.OffSession)
                ),
                configuration = apiConfigurationTestType.applyTo(configurationWithTermsDisplayNever),
            )
        }

        page.assertMandateIsMissing()
        testContext.markTestSucceeded()
    }

    @Test
    fun testSocketErrorElementsSessions() = runPaymentSheetTest(
        apiConfigurationTestType = apiConfigurationTestType,
        networkRule = networkRule,
        composeTestRule = testRules.compose,
        integrationType = integrationType,
        resultCallback = ::assertFailed,
    ) { testContext ->
        networkRule.elementsSession { response ->
            response.socketPolicy = SocketPolicy.DISCONNECT_AFTER_REQUEST
        }

        testContext.presentPaymentSheet {
            presentWithPaymentIntent(
                paymentIntentClientSecret = "pi_example_secret_example",
                configuration = apiConfigurationTestType.applyTo(defaultConfiguration),
            )
        }
    }

    @Test
    fun testOBO_PassedToElementsSessionCall() = runPaymentSheetTest(
        apiConfigurationTestType = apiConfigurationTestType,
        networkRule = networkRule,
        composeTestRule = testRules.compose,
        integrationType = integrationType,
        builder = {
            createIntentCallback { _ ->
                error("Not expected to be called.")
            }
        },
        resultCallback = ::assertCompleted,
    ) { testContext ->
        val oboMerchantID = "acct_connected_1234"

        networkRule.elementsSession(
            query("deferred_intent[on_behalf_of]", oboMerchantID)
        ) { response ->
            response.testBodyFromFile("elements-sessions-requires_payment_method.json")
        }

        testContext.presentPaymentSheet {
            presentWithIntentConfiguration(
                intentConfiguration = PaymentSheet.IntentConfiguration(
                    mode = PaymentSheet.IntentConfiguration.Mode.Payment(
                        amount = 5000,
                        currency = "USD",
                        captureMethod = PaymentSheet.IntentConfiguration.CaptureMethod.Automatic,
                    ),
                )
                    .onBehalfOf(oboMerchantID),
                configuration = apiConfigurationTestType.applyTo(defaultConfiguration),
            )
        }

        page.waitForCardForm()

        testContext.markTestSucceeded()
    }

    @Test
    fun testSavedCard_isDisplayedForDashboard() = runPaymentSheetTest(
        apiConfigurationTestType = apiConfigurationTestType,
        networkRule = networkRule,
        composeTestRule = testRules.compose,
        integrationType = integrationType,
        resultCallback = ::assertCompleted,
    ) { testContext ->
        networkRule.elementsSession { response ->
            response.testBodyFromFile("elements-sessions-requires_payment_method.json")
        }

        networkRule.enqueue(
            host("api.stripe.com"),
            method("GET"),
            path("/v1/payment_methods"),
            query("type", "card"),
            header("Authorization", "Bearer uk_12345"),
            applyDefaultAuthorization = false,
        ) { response ->
            response.testBodyFromFile("payment-methods-get-success.json")
        }

        networkRule.setupV1PaymentMethodsResponse(
            type = PaymentMethod.Type.USBankAccount.code,
            applyDefaultAuthorization = false,
        )
        networkRule.setupV1PaymentMethodsResponse(
            type = PaymentMethod.Type.SepaDebit.code,
            applyDefaultAuthorization = false,
        )

        testContext.presentPaymentSheet {
            presentWithPaymentIntent(
                paymentIntentClientSecret = "pi_example_secret_example",
                configuration = apiConfigurationTestType.applyTo(
                    PaymentSheet.Configuration.Builder(
                        merchantDisplayName = "Merchant, Inc."
                    )
                        .customer(
                            customer = PaymentSheet.CustomerConfiguration(
                                id = "cus_1",
                                ephemeralKeySecret = "uk_12345",
                            )
                        )
                        .link(PaymentSheet.LinkConfiguration.Builder().display(PaymentSheet.LinkConfiguration.Display.Never).build())
                        .build()
                )
            )
        }

        page.assertSavedSelection("pm_12345")

        networkRule.enqueue(
            method("POST"),
            path("/v1/payment_intents/pi_example/confirm"),
            topLevelClientAttributionMetadataParams(),
        ) { response ->
            response.testBodyFromFile("payment-intent-confirm.json")
        }

        page.clickPrimaryButton()
    }
}
