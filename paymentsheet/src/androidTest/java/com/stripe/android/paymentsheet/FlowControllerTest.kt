package com.stripe.android.paymentsheet

import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onChildren
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToIndex
import androidx.lifecycle.Lifecycle
import androidx.test.core.app.ActivityScenario
import androidx.test.espresso.Espresso
import com.google.android.gms.wallet.IsReadyToPayRequest
import com.google.android.gms.wallet.PaymentsClient
import com.google.common.truth.Truth.assertThat
import com.google.testing.junit.testparameterinjector.TestParameter
import com.google.testing.junit.testparameterinjector.TestParameterInjector
import com.stripe.android.PaymentConfiguration
import com.stripe.android.googlepaylauncher.GooglePayAvailabilityClient
import com.stripe.android.googlepaylauncher.GooglePayRepository
import com.stripe.android.model.PaymentMethod
import com.stripe.android.networktesting.NetworkRule
import com.stripe.android.networktesting.RequestMatchers.bodyPart
import com.stripe.android.networktesting.RequestMatchers.host
import com.stripe.android.networktesting.RequestMatchers.method
import com.stripe.android.networktesting.RequestMatchers.not
import com.stripe.android.networktesting.RequestMatchers.path
import com.stripe.android.networktesting.RequestMatchers.query
import com.stripe.android.networktesting.TestApiKeys
import com.stripe.android.networktesting.enqueueConsumerSessionLookup
import com.stripe.android.networktesting.elementsSession
import com.stripe.android.networktesting.testBodyFromFile
import com.stripe.android.paymentelement.WalletButtonsPage
import com.stripe.android.paymentelement.WalletButtonsPreview
import com.stripe.android.paymentsheet.PaymentSheet.PaymentMethodLayout
import com.stripe.android.paymentsheet.ui.SAVED_PAYMENT_OPTION_TEST_TAG
import com.stripe.android.paymentsheet.ui.TEST_TAG_LIST
import com.stripe.android.paymentsheet.utils.ActivityLaunchObserver
import com.stripe.android.paymentsheet.utils.ApiConfigurationTestType
import com.stripe.android.paymentsheet.utils.ApiConfigurationTestTypeProvider
import com.stripe.android.paymentsheet.utils.IntegrationType
import com.stripe.android.paymentsheet.utils.IntegrationTypeProvider
import com.stripe.android.paymentsheet.utils.MultipleInstancesTestType
import com.stripe.android.paymentsheet.utils.MultipleInstancesTestTypeProvider
import com.stripe.android.paymentsheet.utils.TestRules
import com.stripe.android.paymentsheet.utils.assertCompleted
import com.stripe.android.paymentsheet.utils.assertFailed
import com.stripe.android.paymentsheet.utils.runFlowControllerTest
import com.stripe.android.paymentsheet.utils.runMultipleFlowControllerInstancesTest
import com.stripe.android.paymentsheet.utils.withLtrIsolate
import com.stripe.android.paymentsheet.verticalmode.TEST_TAG_MANAGE_SCREEN_SAVED_PMS_LIST
import com.stripe.android.paymentsheet.verticalmode.TEST_TAG_PAYMENT_METHOD_VERTICAL_LAYOUT
import com.stripe.android.paymentsheet.verticalmode.TEST_TAG_SAVED_PAYMENT_METHOD_ROW_BUTTON
import com.stripe.android.paymentsheet.verticalmode.TEST_TAG_VIEW_MORE
import com.stripe.android.testing.waitUntilWithIdle
import com.stripe.paymentelementnetwork.setupV1PaymentMethodsResponse
import okhttp3.mockwebserver.SocketPolicy
import com.stripe.paymentelementtestpages.SheetPage
import com.stripe.paymentelementtestpages.flowControllerActivityClass
import org.junit.After
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

@RunWith(TestParameterInjector::class)
internal class FlowControllerTest(
    @TestParameter(valuesProvider = ApiConfigurationTestTypeProvider::class)
    private val apiConfigurationTestType: ApiConfigurationTestType,
) {
    private val networkRule = NetworkRule(defaultMatcher = apiConfigurationTestType.defaultMatcher)

    @get:Rule
    val testRules: TestRules = TestRules.create(networkRule = networkRule)

    private val composeTestRule = testRules.compose

    private val page: SheetPage = SheetPage(composeTestRule)
    private val walletButtonsPage = WalletButtonsPage(testRules.compose)

    private val defaultConfiguration = PaymentSheet.Configuration.Builder("Example, Inc.")
        .paymentMethodLayout(PaymentSheet.PaymentMethodLayout.Horizontal)
        .build()

    @After
    fun teardown() {
        GooglePayRepository.resetFactory()
    }

    @Test
    fun testSuccessfulCardPayment(
        @TestParameter(valuesProvider = IntegrationTypeProvider ::class) integrationType: IntegrationType,
    ) = runFlowControllerTest(
        apiConfigurationTestType = apiConfigurationTestType,
        networkRule = networkRule,
        integrationType = integrationType,
        resultCallback = ::assertCompleted,
    ) { testContext ->
        networkRule.elementsSession { response ->
            response.testBodyFromFile("elements-sessions-requires_payment_method.json")
        }

        testContext.configureFlowController {
            configureWithPaymentIntent(
                paymentIntentClientSecret = "pi_example_secret_example",
                configuration = apiConfigurationTestType.applyTo(defaultConfiguration),
                callback = { success, error ->
                    assertThat(success).isTrue()
                    assertThat(error).isNull()
                    presentPaymentOptions()
                }
            )
        }

        page.fillOutCardDetails()

        networkRule.enqueue(
            method("POST"),
            path("/v1/payment_intents/pi_example/confirm"),
        ) { response ->
            response.testBodyFromFile("payment-intent-confirm.json")
        }

        page.clickPrimaryButton()

        testContext.consumePaymentOptionEventForFlowController("card", "4242")
        testContext.consumeNullPaymentOptionEventForFlowController()
    }

    @Test
    fun testSuccessfulCardPaymentWithVerticalMode(
        @TestParameter(valuesProvider = IntegrationTypeProvider ::class) integrationType: IntegrationType,
    ) = runFlowControllerTest(
        apiConfigurationTestType = apiConfigurationTestType,
        networkRule = networkRule,
        integrationType = integrationType,
        resultCallback = ::assertCompleted,
    ) { testContext ->
        networkRule.elementsSession { response ->
            response.testBodyFromFile("elements-sessions-requires_payment_method.json")
        }

        testContext.configureFlowController {
            configureWithPaymentIntent(
                paymentIntentClientSecret = "pi_example_secret_example",
                configuration = apiConfigurationTestType.applyTo(
                    PaymentSheet.Configuration.Builder("Example, Inc.")
                        .paymentMethodLayout(PaymentSheet.PaymentMethodLayout.Vertical)
                        .build()
                ),
                callback = { success, error ->
                    assertThat(success).isTrue()
                    assertThat(error).isNull()
                    presentPaymentOptions()
                }
            )
        }

        page.clickOnLpm("card", forVerticalMode = true)
        page.fillOutCardDetails()

        networkRule.enqueue(
            method("POST"),
            path("/v1/payment_intents/pi_example/confirm"),
        ) { response ->
            response.testBodyFromFile("payment-intent-confirm.json")
        }

        page.clickPrimaryButton()

        testContext.consumePaymentOptionEventForFlowController("card", "4242")
        testContext.consumeNullPaymentOptionEventForFlowController()
    }

    @Test
    fun testCardRelaunchesIntoFormPage(
        @TestParameter(valuesProvider = IntegrationTypeProvider ::class) integrationType: IntegrationType,
    ) {
        runFlowControllerTest(
        apiConfigurationTestType = apiConfigurationTestType,
            networkRule = networkRule,
            integrationType = integrationType,
            callConfirmOnPaymentOptionCallback = false,
            resultCallback = ::assertCompleted,
        ) { testContext ->
            networkRule.elementsSession { response ->
                response.testBodyFromFile("elements-sessions-requires_payment_method.json")
            }

            testContext.configureFlowController {
                configureWithPaymentIntent(
                    paymentIntentClientSecret = "pi_example_secret_example",
                    configuration = apiConfigurationTestType.applyTo(
                        PaymentSheet.Configuration.Builder("Example, Inc.")
                            .paymentMethodLayout(PaymentSheet.PaymentMethodLayout.Vertical)
                            .build()
                    ),
                    callback = { success, error ->
                        assertThat(success).isTrue()
                        assertThat(error).isNull()
                        presentPaymentOptions()
                    }
                )
            }

            page.clickOnLpm("card", forVerticalMode = true)
            page.fillOutCardDetails()

            page.clickPrimaryButton()
            testContext.consumePaymentOptionEventForFlowController("card", "4242")

            testContext.flowController.presentPaymentOptions()

            page.assertIsOnFormPage()

            testContext.markTestSucceeded()
        }
    }

    @Test
    fun testCashappRelaunchesIntoListPageWithCashappSelected(
        @TestParameter(valuesProvider = IntegrationTypeProvider ::class) integrationType: IntegrationType,
    ) {
        runFlowControllerTest(
        apiConfigurationTestType = apiConfigurationTestType,
            networkRule = networkRule,
            integrationType = integrationType,
            callConfirmOnPaymentOptionCallback = false,
            resultCallback = ::assertCompleted,
        ) { testContext ->
            networkRule.elementsSession { response ->
                response.testBodyFromFile("elements-sessions-requires_payment_method.json")
            }

            testContext.configureFlowController {
                configureWithPaymentIntent(
                    paymentIntentClientSecret = "pi_example_secret_example",
                    configuration = apiConfigurationTestType.applyTo(
                        PaymentSheet.Configuration.Builder("Example, Inc.")
                            .paymentMethodLayout(PaymentSheet.PaymentMethodLayout.Vertical)
                            .build()
                    ),
                    callback = { success, error ->
                        assertThat(success).isTrue()
                        assertThat(error).isNull()
                        presentPaymentOptions()
                    }
                )
            }

            page.clickOnLpm("cashapp", forVerticalMode = true)
            page.assertLpmSelected("cashapp")

            page.clickPrimaryButton()
            testContext.consumePaymentOptionEventForFlowController("cashapp", "Cash App Pay")

            testContext.flowController.presentPaymentOptions()

            page.assertLpmSelected("cashapp")
            page.clickPrimaryButton()
            testContext.consumePaymentOptionEventForFlowController("cashapp", "Cash App Pay")

            testContext.markTestSucceeded()
        }
    }

    @Test
    fun testCorrectMandatesDisplayedAfterNavigation(
        @TestParameter(valuesProvider = IntegrationTypeProvider ::class) integrationType: IntegrationType,
    ) {
        runFlowControllerTest(
        apiConfigurationTestType = apiConfigurationTestType,
            networkRule = networkRule,
            integrationType = integrationType,
            callConfirmOnPaymentOptionCallback = false,
            builder = {
                createIntentCallback { _ ->
                    error("Not expected to be called.")
                }
            },
            resultCallback = ::assertCompleted,
        ) { testContext ->
            networkRule.elementsSession { response ->
                response.testBodyFromFile("elements-sessions-deferred_payment_intent.json")
            }

            testContext.configureFlowController {
                configureWithIntentConfiguration(
                    intentConfiguration = PaymentSheet.IntentConfiguration(
                        mode = PaymentSheet.IntentConfiguration.Mode.Payment(
                            amount = 5099,
                            currency = "usd",
                            captureMethod = PaymentSheet.IntentConfiguration.CaptureMethod.Automatic,
                        )
                            .setupFutureUse(PaymentSheet.IntentConfiguration.SetupFutureUse.OffSession)
                    ),
                    configuration = apiConfigurationTestType.applyTo(
                        PaymentSheet.Configuration.Builder("Example, Inc.")
                            .build()
                    ),
                    callback = { success, error ->
                        assertThat(success).isTrue()
                        assertThat(error).isNull()
                        presentPaymentOptions()
                    }
                )
            }

            page.clickOnLpm("cashapp", forVerticalMode = true)
            page.assertLpmSelected("cashapp")
            page.assertHasMandate("By continuing, you authorize Example, Inc. to debit your Cash App account for this payment and future payments in accordance with Example, Inc.'s terms, until this authorization is revoked. You can change this anytime in your Cash App Settings.")

            page.clickOnLpm("card", forVerticalMode = true)
            page.waitForCardForm()
            page.assertHasMandate("By providing your card information, you allow Example, Inc. to charge your card for future payments in accordance with their terms.")

            Espresso.pressBack()

            page.assertLpmSelected("cashapp")
            page.assertHasMandate("By continuing, you authorize Example, Inc. to debit your Cash App account for this payment and future payments in accordance with Example, Inc.'s terms, until this authorization is revoked. You can change this anytime in your Cash App Settings.")

            testContext.markTestSucceeded()
        }
    }

    @Test
    fun testFailedElementsSessionCall(
        @TestParameter(valuesProvider = IntegrationTypeProvider ::class) integrationType: IntegrationType,
    ) = runFlowControllerTest(
        apiConfigurationTestType = apiConfigurationTestType,
        networkRule = networkRule,
        integrationType = integrationType,
        resultCallback = ::assertCompleted,
    ) { testContext ->
        networkRule.elementsSession { response ->
            response.setResponseCode(500)
        }

        networkRule.enqueue(
            method("GET"),
            path("/v1/payment_intents/pi_example"),
        ) { response ->
            response.testBodyFromFile("payment-intent-get-requires_payment_method.json")
        }

        testContext.configureFlowController {
            configureWithPaymentIntent(
                paymentIntentClientSecret = "pi_example_secret_example",
                configuration = apiConfigurationTestType.applyTo(defaultConfiguration),
                callback = { success, error ->
                    assertThat(success).isTrue()
                    assertThat(error).isNull()
                    presentPaymentOptions()
                }
            )
        }

        page.fillOutCardDetails()

        networkRule.enqueue(
            method("POST"),
            path("/v1/payment_intents/pi_example/confirm"),
        ) { response ->
            response.testBodyFromFile("payment-intent-confirm.json")
        }

        page.clickPrimaryButton()

        testContext.consumePaymentOptionEventForFlowController("card", "4242")
        testContext.consumeNullPaymentOptionEventForFlowController()
    }

    @Test
    fun testElementsSessionSocketError() {
        lateinit var flowController: PaymentSheet.FlowController
        val scenario = ActivityScenario.launch(MainActivity::class.java)

        scenario.moveToState(Lifecycle.State.CREATED)
        scenario.onActivity {
            apiConfigurationTestType.initializePaymentConfiguration(it)
            @Suppress("Deprecation")
            flowController = PaymentSheet.FlowController.create(
                activity = it,
                paymentOptionCallback = {
                    throw AssertionError("Not expected")
                },
                paymentResultCallback = {
                    throw AssertionError("Not expected")
                },
            )
        }
        scenario.moveToState(Lifecycle.State.RESUMED)

        val countDownLatch = CountDownLatch(1)

        networkRule.elementsSession { response ->
            response.socketPolicy = SocketPolicy.DISCONNECT_AFTER_REQUEST
        }

        scenario.onActivity {
            flowController.configureWithPaymentIntent(
                paymentIntentClientSecret = "pi_example_secret_example",
                configuration = apiConfigurationTestType.applyTo(defaultConfiguration),
                callback = { success, error ->
                    assertThat(success).isFalse()
                    assertThat(error).isNotNull()
                    countDownLatch.countDown()
                }
            )
        }

        assertThat(countDownLatch.await(5, TimeUnit.SECONDS)).isTrue()
    }

    @Test
    fun testFailedConfirmCall(
        @TestParameter(valuesProvider = IntegrationTypeProvider ::class) integrationType: IntegrationType,
    ) {
        runFlowControllerTest(
        apiConfigurationTestType = apiConfigurationTestType,
            networkRule = networkRule,
            integrationType = integrationType,
            resultCallback = ::assertFailed,
        ) { testContext ->
            networkRule.elementsSession { response ->
                response.testBodyFromFile("elements-sessions-requires_payment_method.json")
            }

            testContext.configureFlowController {
                configureWithPaymentIntent(
                    paymentIntentClientSecret = "pi_example_secret_example",
                    configuration = apiConfigurationTestType.applyTo(defaultConfiguration),
                    callback = { success, error ->
                        assertThat(success).isTrue()
                        assertThat(error).isNull()
                        presentPaymentOptions()
                    }
                )
            }

            page.fillOutCardDetails()

            networkRule.enqueue(
                method("POST"),
                path("/v1/payment_intents/pi_example/confirm"),
            ) { response ->
                response.setResponseCode(400)
            }

            page.clickPrimaryButton()

            testContext.consumePaymentOptionEventForFlowController("card", "4242")
        }
    }

    @Test
    fun testActivityRecreationDoesNotMakeSubsequentCallsToElementsSession() {
        networkRule.elementsSession { response ->
            response.testBodyFromFile("elements-sessions-requires_payment_method.json")
        }

        val paymentOptionCallbackCountDownLatch = CountDownLatch(1)
        val scenario = ActivityScenario.launch(MainActivity::class.java)
        lateinit var flowController: PaymentSheet.FlowController

        fun initializeActivity() {
            scenario.moveToState(Lifecycle.State.CREATED)
            scenario.onActivity {
                apiConfigurationTestType.initializePaymentConfiguration(it)

                @Suppress("Deprecation")
                val unsynchronizedController = PaymentSheet.FlowController.create(
                    activity = it,
                    paymentOptionCallback = { paymentOption ->
                        assertThat(paymentOption?.label).isEqualTo("···· 4242".withLtrIsolate())
                        paymentOptionCallbackCountDownLatch.countDown()
                    },
                    paymentResultCallback = {
                        throw AssertionError("Not expected")
                    },
                )

                flowController = unsynchronizedController
            }
            scenario.moveToState(Lifecycle.State.RESUMED)
        }

        initializeActivity()
        val activityLaunchObserver = ActivityLaunchObserver(flowControllerActivityClass())
        scenario.onActivity {
            flowController.configureWithPaymentIntent(
                paymentIntentClientSecret = "pi_example_secret_example",
                configuration = apiConfigurationTestType.applyTo(defaultConfiguration),
                callback = { success, error ->
                    assertThat(success).isTrue()
                    assertThat(error).isNull()
                    activityLaunchObserver.prepareForLaunch(it)
                    flowController.presentPaymentOptions()
                }
            )
        }

        activityLaunchObserver.awaitLaunch()

        page.fillOutCardDetails()
        page.clickPrimaryButton()

        assertThat(paymentOptionCallbackCountDownLatch.await(5, TimeUnit.SECONDS)).isTrue()

        scenario.recreate()
        initializeActivity()

        val configureCallbackCountDownLatch = CountDownLatch(1)
        scenario.onActivity {
            flowController.configureWithPaymentIntent(
                paymentIntentClientSecret = "pi_example_secret_example",
                configuration = apiConfigurationTestType.applyTo(defaultConfiguration),
                callback = { success, error ->
                    assertThat(success).isTrue()
                    assertThat(error).isNull()
                    assertThat(flowController.getPaymentOption()?.label)
                        .isEqualTo("···· 4242".withLtrIsolate())
                    configureCallbackCountDownLatch.countDown()
                }
            )
        }

        assertThat(configureCallbackCountDownLatch.await(5, TimeUnit.SECONDS)).isTrue()
    }

    @Test
    fun testCallsElementsSessionsForSeparateConfiguredClientSecrets() {
        val scenario = ActivityScenario.launch(MainActivity::class.java)
        lateinit var flowController: PaymentSheet.FlowController

        scenario.moveToState(Lifecycle.State.CREATED)
        scenario.onActivity {
            apiConfigurationTestType.initializePaymentConfiguration(it)
            @Suppress("Deprecation")
            flowController = PaymentSheet.FlowController.create(
                activity = it,
                paymentOptionCallback = {
                    throw AssertionError("Not expected")
                },
                paymentResultCallback = {
                    throw AssertionError("Not expected")
                },
            )
        }
        scenario.moveToState(Lifecycle.State.RESUMED)

        fun configureFlowController(paymentIntentClientSecret: String) {
            val countDownLatch = CountDownLatch(1)

            scenario.onActivity {
                flowController.configureWithPaymentIntent(
                    paymentIntentClientSecret = paymentIntentClientSecret,
                    configuration = apiConfigurationTestType.applyTo(defaultConfiguration),
                    callback = { success, error ->
                        assertThat(success).isTrue()
                        assertThat(error).isNull()
                        countDownLatch.countDown()
                    }
                )
            }

            assertThat(countDownLatch.await(5, TimeUnit.SECONDS)).isTrue()
        }

        networkRule.elementsSession(
            query("client_secret", "pi_example_secret_example"),
        ) { response ->
            response.testBodyFromFile("elements-sessions-requires_payment_method.json")
        }
        configureFlowController("pi_example_secret_example")

        networkRule.elementsSession(
            query("client_secret", "pi_example2_secret_example2"),
        ) { response ->
            response.testBodyFromFile("elements-sessions-requires_payment_method.json")
        }
        configureFlowController("pi_example2_secret_example2")
    }

    @Test
    fun testDeferredIntentCardPayment(
        @TestParameter(valuesProvider = IntegrationTypeProvider ::class) integrationType: IntegrationType,
    ) = runFlowControllerTest(
        apiConfigurationTestType = apiConfigurationTestType,
        networkRule = networkRule,
        integrationType = integrationType,
        builder = {
            createIntentCallback { _, _ ->
                CreateIntentResult.Success("pi_example_secret_example")
            }
        },
        resultCallback = ::assertCompleted,
    ) { testContext ->
        networkRule.elementsSession { response ->
            response.testBodyFromFile("elements-sessions-deferred_payment_intent.json")
        }

        testContext.configureFlowController {
            configureWithIntentConfiguration(
                intentConfiguration = PaymentSheet.IntentConfiguration(
                    mode = PaymentSheet.IntentConfiguration.Mode.Payment(
                        amount = 5099,
                        currency = "usd",
                        captureMethod = PaymentSheet.IntentConfiguration.CaptureMethod.Automatic,
                    )
                ),
                configuration = apiConfigurationTestType.applyTo(defaultConfiguration),
                callback = { success, error ->
                    assertThat(success).isTrue()
                    assertThat(error).isNull()
                    presentPaymentOptions()
                }
            )
        }

        page.fillOutCardDetails()

        networkRule.enqueue(
            method("POST"),
            path("/v1/payment_methods"),
            bodyPart(
                "payment_user_agent",
                Regex("stripe-android/\\d*.\\d*.\\d*;PaymentSheet.FlowController;deferred-intent;autopm")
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
                    "payment_method_data[payment_user_agent]",
                    Regex("stripe-android/\\d*.\\d*.\\d*;PaymentSheet.FlowController;deferred-intent;autopm")
                )
            ),
        ) { response ->
            response.testBodyFromFile("payment-intent-confirm.json")
        }

        page.clickPrimaryButton()

        testContext.consumePaymentOptionEventForFlowController("card", "4242")
        testContext.consumeNullPaymentOptionEventForFlowController()
    }

    @Test
    fun testDeferredIntentWithMultipleInstances(
        @TestParameter(valuesProvider = MultipleInstancesTestTypeProvider::class)
        testType: MultipleInstancesTestType,
    ) = runMultipleFlowControllerInstancesTest(
        apiConfigurationTestType = apiConfigurationTestType,
        networkRule = networkRule,
        testType = testType,
        createIntentCallback = { _, _ -> CreateIntentResult.Success("pi_example_secret_example") },
        resultCallback = ::assertCompleted,
    ) { testContext ->
        networkRule.elementsSession { response ->
            response.testBodyFromFile("elements-sessions-deferred_payment_intent.json")
        }

        testContext.configureFlowController {
            configureWithIntentConfiguration(
                intentConfiguration = PaymentSheet.IntentConfiguration(
                    mode = PaymentSheet.IntentConfiguration.Mode.Payment(
                        amount = 5099,
                        currency = "usd",
                        captureMethod = PaymentSheet.IntentConfiguration.CaptureMethod.Automatic,
                    )
                ),
                configuration = apiConfigurationTestType.applyTo(defaultConfiguration),
                callback = { success, error ->
                    assertThat(success).isTrue()
                    assertThat(error).isNull()
                    presentPaymentOptions()
                }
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

        testContext.consumePaymentOptionEventForFlowController("card", "4242")
        testContext.consumeNullPaymentOptionEventForFlowController()
    }

    @Test
    fun testDeferredIntentFailedCardPayment(
        @TestParameter(valuesProvider = IntegrationTypeProvider ::class) integrationType: IntegrationType,
    ) = runFlowControllerTest(
        apiConfigurationTestType = apiConfigurationTestType,
        networkRule = networkRule,
        integrationType = integrationType,
        builder = {
            createIntentCallback { _, _ ->
                CreateIntentResult.Failure(
                    cause = Exception("We don't accept visa"),
                    displayMessage = "We don't accept visa"
                )
            }
        },
        resultCallback = { result ->
            assertThat(result).isInstanceOf(PaymentSheetResult.Failed::class.java)
            assertThat((result as PaymentSheetResult.Failed).error.cause?.message)
                .isEqualTo("We don't accept visa")
        },
    ) { testContext ->
        networkRule.elementsSession { response ->
            response.testBodyFromFile("elements-sessions-deferred_payment_intent.json")
        }

        testContext.configureFlowController {
            configureWithIntentConfiguration(
                intentConfiguration = PaymentSheet.IntentConfiguration(
                    mode = PaymentSheet.IntentConfiguration.Mode.Payment(
                        amount = 5099,
                        currency = "usd",
                        captureMethod = PaymentSheet.IntentConfiguration.CaptureMethod.Automatic,
                    )
                ),
                configuration = apiConfigurationTestType.applyTo(defaultConfiguration),
                callback = { success, error ->
                    assertThat(success).isTrue()
                    assertThat(error).isNull()
                    presentPaymentOptions()
                }
            )
        }

        page.fillOutCardDetails()

        networkRule.enqueue(
            method("POST"),
            path("/v1/payment_methods"),
            bodyPart(
                "payment_user_agent",
                Regex("stripe-android/\\d*.\\d*.\\d*;PaymentSheet.FlowController;deferred-intent;autopm")
            ),
        ) { response ->
            response.testBodyFromFile("payment-methods-create.json")
        }

        page.clickPrimaryButton()

        testContext.consumePaymentOptionEventForFlowController("card", "4242")
    }

    @OptIn(DelicatePaymentSheetApi::class)
    @Test
    fun testDeferredIntentCardPaymentWithForcedSuccess(
        @TestParameter(valuesProvider = IntegrationTypeProvider ::class) integrationType: IntegrationType,
    ) = runFlowControllerTest(
        apiConfigurationTestType = apiConfigurationTestType,
        networkRule = networkRule,
        integrationType = integrationType,
        builder = {
            createIntentCallback { _, _ ->
                CreateIntentResult.Success(PaymentSheet.IntentConfiguration.COMPLETE_WITHOUT_CONFIRMING_INTENT)
            }
        },
        resultCallback = ::assertCompleted,
    ) { testContext ->
        networkRule.elementsSession { response ->
            response.testBodyFromFile("elements-sessions-deferred_payment_intent.json")
        }

        testContext.configureFlowController {
            configureWithIntentConfiguration(
                intentConfiguration = PaymentSheet.IntentConfiguration(
                    mode = PaymentSheet.IntentConfiguration.Mode.Payment(
                        amount = 2000,
                        currency = "usd",
                        captureMethod = PaymentSheet.IntentConfiguration.CaptureMethod.Automatic,
                    )
                ),
                configuration = apiConfigurationTestType.applyTo(defaultConfiguration),
                callback = { success, error ->
                    assertThat(success).isTrue()
                    assertThat(error).isNull()
                    presentPaymentOptions()
                }
            )
        }

        page.fillOutCardDetails()

        networkRule.enqueue(
            method("POST"),
            path("/v1/payment_methods"),
            bodyPart(
                "payment_user_agent",
                Regex("stripe-android/\\d*.\\d*.\\d*;PaymentSheet.FlowController;deferred-intent;autopm")
            ),
        ) { response ->
            response.testBodyFromFile("payment-methods-create.json")
        }

        page.clickPrimaryButton()

        testContext.consumePaymentOptionEventForFlowController("card", "4242")
        testContext.consumeNullPaymentOptionEventForFlowController()
    }

    @Test
    fun testDeferredIntentCardPaymentWithInvalidStripeIntent(
        @TestParameter(valuesProvider = IntegrationTypeProvider ::class) integrationType: IntegrationType,
    ) = runFlowControllerTest(
        apiConfigurationTestType = apiConfigurationTestType,
        networkRule = networkRule,
        integrationType = integrationType,
        builder = {
            createIntentCallback { _, _ ->
                CreateIntentResult.Success("pi_example_secret_example")
            }
        },
        resultCallback = { result ->
            val failureResult = result as? PaymentSheetResult.Failed
            assertThat(failureResult?.error?.message).isEqualTo(
                "Your PaymentIntent currency (usd) does not match " +
                    "the PaymentSheet.IntentConfiguration currency (cad)."
            )
        },
    ) { testContext ->
        networkRule.elementsSession { response ->
            response.testBodyFromFile("elements-sessions-deferred_payment_intent.json")
        }

        testContext.configureFlowController {
            configureWithIntentConfiguration(
                intentConfiguration = PaymentSheet.IntentConfiguration(
                    mode = PaymentSheet.IntentConfiguration.Mode.Payment(
                        // This currency is different from USD in the created intent, which
                        // will cause the validator to fail this transaction.
                        amount = 5099,
                        currency = "cad",
                        captureMethod = PaymentSheet.IntentConfiguration.CaptureMethod.Automatic,
                    )
                ),
                configuration = apiConfigurationTestType.applyTo(defaultConfiguration),
                callback = { success, error ->
                    assertThat(success).isTrue()
                    assertThat(error).isNull()
                    presentPaymentOptions()
                }
            )
        }

        page.fillOutCardDetails()

        networkRule.enqueue(
            method("POST"),
            path("/v1/payment_methods"),
            bodyPart(
                "payment_user_agent",
                Regex("stripe-android/\\d*.\\d*.\\d*;PaymentSheet.FlowController;deferred-intent;autopm")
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

        page.clickPrimaryButton()

        testContext.consumePaymentOptionEventForFlowController("card", "4242")
    }

    @Test
    fun testCvcRecollection(
        @TestParameter(valuesProvider = IntegrationTypeProvider ::class) integrationType: IntegrationType,
    ) = runFlowControllerTest(
        apiConfigurationTestType = apiConfigurationTestType,
        networkRule = networkRule,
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

        testContext.configureFlowController {
            configureWithPaymentIntent(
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
                callback = { success, error ->
                    assertThat(success).isTrue()
                    assertThat(error).isNull()
                    presentPaymentOptions()
                }
            )
        }

        composeTestRule.onNode(
            hasTestTag(SAVED_PAYMENT_OPTION_TEST_TAG)
                .and(hasText("4242", substring = true))
        ).performClick()

        val paymentOption = testContext.configureCallbackTurbine.awaitItem()
        assertThat(paymentOption?.label).isEqualTo("···· 4242".withLtrIsolate())
        assertThat(paymentOption?.paymentMethodType).isEqualTo("card")

        page.fillCvcRecollection("123")

        networkRule.enqueue(
            method("POST"),
            path("/v1/payment_intents/pi_example/confirm"),
            bodyPart("payment_method_options[card][cvc]", "123")
        ) { response ->
            response.testBodyFromFile("payment-intent-confirm.json")
        }

        composeTestRule
            .onNodeWithText("Confirm")
            .performClick()

        testContext.consumeNullPaymentOptionEventForFlowController()
    }

    @Test
    fun testSavedCardsInVerticalMode(
        @TestParameter(valuesProvider = IntegrationTypeProvider ::class) integrationType: IntegrationType,
    ) = runFlowControllerTest(
        apiConfigurationTestType = apiConfigurationTestType,
        networkRule = networkRule,
        integrationType = integrationType,
        callConfirmOnPaymentOptionCallback = false,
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

        testContext.configureFlowController {
            configureWithPaymentIntent(
                paymentIntentClientSecret = "pi_example_secret_example",
                configuration = apiConfigurationTestType.applyTo(
                    PaymentSheet.Configuration.Builder(merchantDisplayName = "Merchant, Inc.")
                        .customer(
                            PaymentSheet.CustomerConfiguration(
                                id = "cus_1",
                                ephemeralKeySecret = TestApiKeys.EPHEMERAL,
                            )
                        )
                        .paymentMethodLayout(PaymentSheet.PaymentMethodLayout.Vertical)
                        .build()
                ),
                callback = { success, error ->
                    assertThat(success).isTrue()
                    assertThat(error).isNull()
                    presentPaymentOptions()
                }
            )
        }

        composeTestRule.waitUntilWithIdle {
            composeTestRule
                .onAllNodes(hasTestTag(TEST_TAG_PAYMENT_METHOD_VERTICAL_LAYOUT))
                .fetchSemanticsNodes(atLeastOneRootRequired = false)
                .isNotEmpty()
        }
        composeTestRule.onNodeWithTag(TEST_TAG_VIEW_MORE).performClick()

        composeTestRule.waitUntilWithIdle {
            composeTestRule
                .onAllNodes(hasTestTag(TEST_TAG_MANAGE_SCREEN_SAVED_PMS_LIST))
                .fetchSemanticsNodes(atLeastOneRootRequired = false)
                .isNotEmpty()
        }
        composeTestRule.onNodeWithTag("${TEST_TAG_SAVED_PAYMENT_METHOD_ROW_BUTTON}_pm_67890").performClick()

        testContext.configureCallbackTurbine.expectNoEvents()
        page.clickPrimaryButton()
        testContext.consumePaymentOptionEventForFlowController("card", "4242")
        testContext.markTestSucceeded()
    }

    /**
     * Tests the default ordering of payment methods when Elements session fetch fails.
     *
     * This test verifies that:
     * 1. When Elements session request fails (400 response)
     * 2. And a subsequent payment intent fetch succeeds
     * 3. The payment methods are displayed in the expected default order:
     *    - Card
     *    - Afterpay/Clearpay
     *    - Klarna
     *    - Affirm
     *    Note: US Bank Account and Link are excluded based on configuration
     */
    @Test
    fun testDefaultPaymentMethodOrderWithFailedSession(
        @TestParameter(valuesProvider = IntegrationTypeProvider ::class) integrationType: IntegrationType,
    ) = runFlowControllerTest(
        apiConfigurationTestType = apiConfigurationTestType,
        networkRule = networkRule,
        integrationType = integrationType,
        resultCallback = ::assertCompleted,
    ) { testContext ->
        networkRule.elementsSession { response ->
            response.setResponseCode(500)
        }

        networkRule.enqueue(
            method("GET"),
            path("/v1/payment_intents/pi_example"),
        ) { response ->
            response.testBodyFromFile("payment-intent-get-requires_payment_method.json")
        }

        testContext.configureFlowController {
            configureWithPaymentIntent(
                paymentIntentClientSecret = "pi_example_secret_example",
                configuration = apiConfigurationTestType.applyTo(
                    PaymentSheet.Configuration.Builder("Example, Inc.")
                        .allowsDelayedPaymentMethods(true)
                        .paymentMethodLayout(PaymentSheet.PaymentMethodLayout.Horizontal)
                        .build()
                ),
                callback = { success, error ->
                    assertThat(success).isTrue()
                    assertThat(error).isNull()
                    presentPaymentOptions()
                }
            )
        }

        val actualTags = composeTestRule
            .onNodeWithTag(TEST_TAG_LIST, true)
            .onChildren()
            .fetchSemanticsNodes(atLeastOneRootRequired = false)
            .map { it.config[SemanticsProperties.TestTag] }

        assertThat(actualTags).isEqualTo(
            listOf(
                "card",
                "afterpay_clearpay",
                "klarna",
                "us_bank_account",
            ).map { TEST_TAG_LIST + it }
        )

        // Scroll to check that Affirm is included, we expect it to be last in the list.
        composeTestRule.onNodeWithTag(TEST_TAG_LIST).performScrollToIndex(4)
        composeTestRule.onNodeWithTag(TEST_TAG_LIST + "affirm").assertIsDisplayed()

        testContext.markTestSucceeded()
    }

    @Test
    fun testWalletButtonsShown() = runFlowControllerTest(
        apiConfigurationTestType = apiConfigurationTestType,
        networkRule = networkRule,
        showWalletButtons = true,
        resultCallback = ::assertCompleted,
    ) { testContext ->
        val isConfigured = CountDownLatch(1)

        GooglePayRepository.googlePayAvailabilityClientFactory = object : GooglePayAvailabilityClient.Factory {
            override fun create(paymentsClient: PaymentsClient): GooglePayAvailabilityClient {
                return object : GooglePayAvailabilityClient {
                    override suspend fun isReady(request: IsReadyToPayRequest): Boolean {
                        return true
                    }
                }
            }
        }

        networkRule.elementsSession { response ->
            response.testBodyFromFile("elements-sessions-requires_pm_with_link_and_cs.json")
        }

        networkRule.enqueueConsumerSessionLookup()

        testContext.flowController.configureWithPaymentIntent(
            paymentIntentClientSecret = "pi_123_secret_123",
            configuration = apiConfigurationTestType.applyTo(
                PaymentSheet.Configuration.Builder(
                    merchantDisplayName = "Example, Inc."
                )
                    .customer(
                        PaymentSheet.CustomerConfiguration.createWithCustomerSession(
                            id = "cus_1",
                            clientSecret = "cuss_123",
                        )
                    )
                    .googlePay(
                        PaymentSheet.GooglePayConfiguration(
                            environment = PaymentSheet.GooglePayConfiguration.Environment.Test,
                            countryCode = "US",
                        )
                    )
                    .build()
            ),
            callback = { _, _ ->
                isConfigured.countDown()
            },
        )

        isConfigured.await(5, TimeUnit.SECONDS)

        walletButtonsPage.assertLinkIsDisplayed()
        walletButtonsPage.assertGooglePayIsDisplayed()

        testContext.markTestSucceeded()
    }

    @OptIn(WalletButtonsPreview::class)
    @Test
    fun testWalletsShownInExpectedScreensWhenFilteringWalletButtons() = runFlowControllerTest(
        apiConfigurationTestType = apiConfigurationTestType,
        networkRule = networkRule,
        showWalletButtons = true,
        resultCallback = ::assertCompleted,
    ) { testContext ->
        val isConfigured = CountDownLatch(1)

        GooglePayRepository.googlePayAvailabilityClientFactory = object : GooglePayAvailabilityClient.Factory {
            override fun create(paymentsClient: PaymentsClient): GooglePayAvailabilityClient {
                return object : GooglePayAvailabilityClient {
                    override suspend fun isReady(request: IsReadyToPayRequest): Boolean {
                        return true
                    }
                }
            }
        }

        networkRule.elementsSession { response ->
            response.testBodyFromFile("elements-sessions-requires_pm_with_link_and_cs.json")
        }

        networkRule.enqueueConsumerSessionLookup()

        val activityLaunchObserver = ActivityLaunchObserver(flowControllerActivityClass())

        testContext.scenario.onActivity {
            activityLaunchObserver.prepareForLaunch(it)
            testContext.flowController.configureWithPaymentIntent(
                paymentIntentClientSecret = "pi_123_secret_123",
                configuration = apiConfigurationTestType.applyTo(
                    PaymentSheet.Configuration.Builder(
                        merchantDisplayName = "Example, Inc."
                    )
                        .paymentMethodLayout(PaymentMethodLayout.Vertical)
                        .customer(
                            PaymentSheet.CustomerConfiguration.createWithCustomerSession(
                                id = "cus_1",
                                clientSecret = "cuss_123",
                            )
                        )
                        .googlePay(
                            PaymentSheet.GooglePayConfiguration(
                                environment = PaymentSheet.GooglePayConfiguration.Environment.Test,
                                countryCode = "US",
                            )
                        )
                        .walletButtons(
                            PaymentSheet.WalletButtonsConfiguration(
                                willDisplayExternally = true,
                                visibility = PaymentSheet.WalletButtonsConfiguration.Visibility(
                                    walletButtonsView = mapOf(
                                        PaymentSheet.WalletButtonsConfiguration.Wallet.GooglePay to
                                            PaymentSheet.WalletButtonsConfiguration.WalletButtonsViewVisibility.Never,
                                        PaymentSheet.WalletButtonsConfiguration.Wallet.Link to
                                            PaymentSheet.WalletButtonsConfiguration.WalletButtonsViewVisibility.Always,
                                    ),
                                )
                            )
                        )
                        .build()
                ),
                callback = { _, _ ->
                    isConfigured.countDown()
                },
            )
        }

        isConfigured.await(5, TimeUnit.SECONDS)

        walletButtonsPage.assertGooglePayIsNotDisplayed()
        walletButtonsPage.assertLinkIsDisplayed()

        testContext.flowController.presentPaymentOptions()
        activityLaunchObserver.awaitLaunch()

        composeTestRule.waitForIdle()
        page.assertGooglePayIsDisplayed()

        testContext.markTestSucceeded()
    }

    @Test
    fun testFlowControllerConfigurationBuilderWithTermsDisplayNever(
        @TestParameter(valuesProvider = IntegrationTypeProvider ::class) integrationType: IntegrationType,
    ) = runFlowControllerTest(
        apiConfigurationTestType = apiConfigurationTestType,
        networkRule = networkRule,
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

        testContext.configureFlowController {
            configureWithIntentConfiguration(
                intentConfiguration = PaymentSheet.IntentConfiguration(
                    mode = PaymentSheet.IntentConfiguration.Mode.Payment(
                        amount = 5000,
                        currency = "USD",
                        captureMethod = PaymentSheet.IntentConfiguration.CaptureMethod.Automatic,
                    )
                        .setupFutureUse(PaymentSheet.IntentConfiguration.SetupFutureUse.OffSession)
                ),
                configuration = apiConfigurationTestType.applyTo(
                    PaymentSheet.Configuration.Builder("Example, Inc.")
                        .termsDisplay(
                            mapOf(
                                com.stripe.android.model.PaymentMethod.Type.Card to PaymentSheet.TermsDisplay.NEVER
                            )
                        )
                        .paymentMethodLayout(PaymentSheet.PaymentMethodLayout.Horizontal)
                        .build()
                ),
                callback = { success, error ->
                    assertThat(success).isTrue()
                    assertThat(error).isNull()
                    presentPaymentOptions()
                }
            )
        }

        page.assertMandateIsMissing()
        testContext.markTestSucceeded()
    }

    @Test
    fun testOBO_PassedToElementsSessionCall(
        @TestParameter(valuesProvider = IntegrationTypeProvider ::class) integrationType: IntegrationType,
    ) = runFlowControllerTest(
        apiConfigurationTestType = apiConfigurationTestType,
        networkRule = networkRule,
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
        val isConfiguredLatch = CountDownLatch(1)

        testContext.configureFlowController {
            configureWithIntentConfiguration(
                intentConfiguration = PaymentSheet.IntentConfiguration(
                    mode = PaymentSheet.IntentConfiguration.Mode.Payment(
                        amount = 5099,
                        currency = "usd",
                        captureMethod = PaymentSheet.IntentConfiguration.CaptureMethod.Automatic,
                    ),
                )
                    .onBehalfOf(oboMerchantID),
                configuration = apiConfigurationTestType.applyTo(
                    PaymentSheet.Configuration.Builder("Example, Inc.")
                        .build()
                ),
                callback = { success, error ->
                    assertThat(success).isTrue()
                    assertThat(error).isNull()
                    presentPaymentOptions()
                    isConfiguredLatch.countDown()
                }
            )
        }
        assertThat(isConfiguredLatch.await(5, TimeUnit.SECONDS)).isTrue()
        testContext.markTestSucceeded()
    }
}
