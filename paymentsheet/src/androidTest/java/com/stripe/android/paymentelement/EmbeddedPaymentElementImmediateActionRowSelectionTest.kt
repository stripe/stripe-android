package com.stripe.android.paymentelement

import androidx.test.espresso.Espresso
import app.cash.turbine.Turbine
import com.google.common.truth.Truth.assertThat
import com.google.testing.junit.testparameterinjector.TestParameter
import com.google.testing.junit.testparameterinjector.TestParameterInjector
import com.stripe.android.model.PaymentMethod
import com.stripe.android.networktesting.NetworkRule
import com.stripe.android.networktesting.RequestMatchers.host
import com.stripe.android.networktesting.RequestMatchers.method
import com.stripe.android.networktesting.RequestMatchers.path
import com.stripe.android.networktesting.TestApiKeys
import com.stripe.android.networktesting.elementsSession
import com.stripe.android.networktesting.testBodyFromFile
import com.stripe.android.paymentsheet.CreateIntentResult
import com.stripe.android.paymentsheet.PaymentSheet
import com.stripe.android.paymentsheet.utils.ApiConfigurationTestType
import com.stripe.android.paymentsheet.utils.ApiConfigurationTestTypeProvider
import com.stripe.android.paymentsheet.utils.TestRules
import com.stripe.android.paymentsheet.utils.withLtrIsolate
import com.stripe.paymentelementnetwork.CardPaymentMethodDetails
import com.stripe.paymentelementnetwork.setupPaymentMethodDetachResponse
import com.stripe.paymentelementnetwork.setupV1PaymentMethodsResponse
import com.stripe.paymentelementtestpages.EditPage
import com.stripe.paymentelementtestpages.ManagePage
import com.stripe.paymentelementtestpages.FormPage
import com.stripe.paymentelementtestpages.SheetPage
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(TestParameterInjector::class)
internal class EmbeddedPaymentElementImmediateActionRowSelectionTest(
    @TestParameter(valuesProvider = ApiConfigurationTestTypeProvider::class)
    private val apiConfigurationTestType: ApiConfigurationTestType,
) {
    private val networkRule = NetworkRule(defaultMatcher = apiConfigurationTestType.defaultMatcher)

    @get:Rule
    val testRules: TestRules = TestRules.create(networkRule = networkRule)

    private val embeddedContentPage = EmbeddedContentPage(testRules.compose)
    private val managePage = ManagePage(testRules.compose)
    private val editPage = EditPage(testRules.compose)
    private val sheetPage = SheetPage(testRules.compose)
    private val formPage = FormPage(testRules.compose)

    private val card1 = CardPaymentMethodDetails("pm_12345", "4242")
    private val card2 = CardPaymentMethodDetails("pm_67890", "5544")

    private val paymentWithSetupFutureUsageIntentConfiguration = PaymentSheet.IntentConfiguration(
        mode = PaymentSheet.IntentConfiguration.Mode.Payment(
            amount = 5000,
            currency = "USD",
            captureMethod = PaymentSheet.IntentConfiguration.CaptureMethod.Automatic,
        )
            .setupFutureUse(PaymentSheet.IntentConfiguration.SetupFutureUse.OffSession)
    )

    @Test
    fun testSuccessfulCardPayment_withFormSheetActionContinue() {
        runEmbeddedPaymentElementRowSelectionTest(
            responseTestBodyFileName = "elements-sessions-requires_payment_method.json",
        ) { testContext ->
            testContext.configure {
                embeddedViewDisplaysMandateText(false)
                formSheetAction(EmbeddedPaymentElement.FormSheetAction.Continue)
            }
            embeddedContentPage.clickOnLpm("card")
            formPage.waitUntilVisible()
            formPage.fillOutCardDetails()
            sheetPage.clickPrimaryButton()
            testContext.assertNextCardRowSelectionItem("4242")
            testContext.consumePaymentOptionEvent("card", "4242")

            enqueueDeferredIntentConfirmationRequests()

            testContext.confirm()
            assertThat(testContext.paymentOptionTurbine.awaitItem()).isNull()
        }
    }

    @Test
    fun testSuccessfulCardPayment_withFormEdit_withFormSheetActionContinue() {
        runEmbeddedPaymentElementRowSelectionTest(
            responseTestBodyFileName = "elements-sessions-requires_payment_method.json",
        ) { testContext ->
            testContext.configure {
                embeddedViewDisplaysMandateText(false)
                formSheetAction(EmbeddedPaymentElement.FormSheetAction.Continue)
            }
            embeddedContentPage.clickOnLpm("card")
            formPage.waitUntilVisible()
            formPage.fillOutCardDetails(cardNumber = "5555555555554444")
            sheetPage.clickPrimaryButton()
            testContext.assertNextCardRowSelectionItem("4444")
            testContext.consumePaymentOptionEvent("card", "4444")

            formPage.waitUntilMissing()
            embeddedContentPage.assertHasSelectedLpm("card")
            embeddedContentPage.clickOnLpm("card")
            formPage.waitUntilVisible()
            formPage.fillOutCardDetails(cardNumber = "4242424242424242")
            sheetPage.clickPrimaryButton()
            testContext.assertNextCardRowSelectionItem("4242")
            testContext.consumePaymentOptionEvent("card", "4242")

            enqueueDeferredIntentConfirmationRequests()
            testContext.confirm()
            assertThat(testContext.paymentOptionTurbine.awaitItem()).isNull()
        }
    }

    @Test
    fun testSuccessfulCardPayment_withReselection_withFormSheetActionContinue() {
        runEmbeddedPaymentElementRowSelectionTest(
            responseTestBodyFileName = "elements-sessions-requires_payment_method.json",
        ) { testContext ->
            testContext.configure {
                embeddedViewDisplaysMandateText(false)
                formSheetAction(EmbeddedPaymentElement.FormSheetAction.Continue)
            }
            embeddedContentPage.clickOnLpm("card")
            formPage.waitUntilVisible()
            formPage.fillOutCardDetails()
            sheetPage.clickPrimaryButton()
            testContext.assertNextCardRowSelectionItem("4242")
            testContext.consumePaymentOptionEvent("card", "4242")

            formPage.waitUntilMissing()
            embeddedContentPage.assertHasSelectedLpm("card")
            embeddedContentPage.clickOnLpm("card")
            formPage.waitUntilVisible()
            sheetPage.clickPrimaryButton()
            testContext.assertNextCardRowSelectionItem("4242")

            enqueueDeferredIntentConfirmationRequests()
            testContext.confirm()
            assertThat(testContext.paymentOptionTurbine.awaitItem()).isNull()
        }
    }

    @Test
    fun testSuccessfulCardPayment_withFormSheetActionConfirm() {
        runEmbeddedPaymentElementRowSelectionTest(
            responseTestBodyFileName = "elements-sessions-requires_payment_method.json",
        ) { testContext ->
            testContext.configure {
                embeddedViewDisplaysMandateText(false)
                formSheetAction(EmbeddedPaymentElement.FormSheetAction.Confirm)
            }
            embeddedContentPage.clickOnLpm("card")
            formPage.fillOutCardDetails()

            enqueueDeferredIntentConfirmationRequests()

            sheetPage.clickPrimaryButton()

            // rowSelectionCallback should not be invoked because formSheetAction = confirm.
            testContext.rowSelectionCalls.expectNoEvents()

            testContext.markTestSucceeded()
        }
    }

    @Test
    fun testSuccessfulNonFormRowPayment_withFormSheetActionContinue() {
        runEmbeddedPaymentElementRowSelectionTest(
            responseTestBodyFileName = "elements-sessions-requires_payment_method.json",
        ) { testContext ->
            testContext.configure {
                embeddedViewDisplaysMandateText(false)
                formSheetAction(EmbeddedPaymentElement.FormSheetAction.Continue)
            }
            embeddedContentPage.clickOnLpm("cashapp")
            testContext.assertNextRowSelectionItem("cashapp", "Cash App Pay")
            testContext.consumePaymentOptionEvent("cashapp", "Cash App Pay")

            enqueueDeferredIntentConfirmationRequests()

            testContext.confirm()
            assertThat(testContext.paymentOptionTurbine.awaitItem()).isNull()
        }
    }

    @Test
    fun testSuccessfulNonFormRowPayment_withReselection_withFormSheetActionContinue() {
        runEmbeddedPaymentElementRowSelectionTest(
            responseTestBodyFileName = "elements-sessions-requires_payment_method.json",
        ) { testContext ->
            testContext.configure {
                embeddedViewDisplaysMandateText(false)
                formSheetAction(EmbeddedPaymentElement.FormSheetAction.Continue)
            }
            embeddedContentPage.clickOnLpm("cashapp")
            testContext.assertNextRowSelectionItem("cashapp", "Cash App Pay")
            testContext.consumePaymentOptionEvent("cashapp", "Cash App Pay")

            embeddedContentPage.clickOnLpm("cashapp")
            testContext.assertNextRowSelectionItem("cashapp", "Cash App Pay")

            enqueueDeferredIntentConfirmationRequests()

            testContext.confirm()
            assertThat(testContext.paymentOptionTurbine.awaitItem()).isNull()
        }
    }

    @Test
    fun testSuccessfulNonFormRowPayment_withFormSheetActionConfirm() {
        runEmbeddedPaymentElementRowSelectionTest(
            responseTestBodyFileName = "elements-sessions-requires_payment_method.json",
        ) { testContext ->
            testContext.configure {
                embeddedViewDisplaysMandateText(false)
                formSheetAction(EmbeddedPaymentElement.FormSheetAction.Confirm)
            }
            embeddedContentPage.clickOnLpm("cashapp")
            testContext.assertNextRowSelectionItem("cashapp", "Cash App Pay")
            testContext.consumePaymentOptionEvent("cashapp", "Cash App Pay")

            enqueueDeferredIntentConfirmationRequests()
            testContext.confirm()
            assertThat(testContext.paymentOptionTurbine.awaitItem()).isNull()
        }
    }

    @Test
    fun testSavedCardSelection_withFormSheetActionContinue() {
        runEmbeddedPaymentElementRowSelectionTest(
            responseTestBodyFileName = "elements-sessions-deferred_payment_intent_no_link.json",
            shouldSetupV1PaymentMethodsResponse = true,
        ) { testContext ->
            testContext.configure {
                embeddedViewDisplaysMandateText(false)
                customer(PaymentSheet.CustomerConfiguration("cus_123", TestApiKeys.EPHEMERAL))
                formSheetAction(EmbeddedPaymentElement.FormSheetAction.Continue)
            }
            testContext.consumePaymentOptionEvent("card", "4242")

            embeddedContentPage.clickViewMore()
            managePage.waitUntilVisible()
            managePage.selectPaymentMethod(card1.id)
            testContext.assertNextCardRowSelectionItem("4242")

            enqueueSavedCardIntentConfirmationRequests()
            testContext.confirm()
            assertThat(testContext.paymentOptionTurbine.awaitItem()).isNull()
        }
    }

    @Test
    fun testSavedCardChangeSelection_withFormSheetActionContinue() {
        runEmbeddedPaymentElementRowSelectionTest(
            responseTestBodyFileName = "elements-sessions-deferred_payment_intent_no_link.json",
            shouldSetupV1PaymentMethodsResponse = true,
        ) { testContext ->
            testContext.configure {
                embeddedViewDisplaysMandateText(false)
                customer(PaymentSheet.CustomerConfiguration("cus_123", TestApiKeys.EPHEMERAL))
                formSheetAction(EmbeddedPaymentElement.FormSheetAction.Continue)
            }
            testContext.consumePaymentOptionEvent("card", "4242")

            embeddedContentPage.clickViewMore()
            managePage.waitUntilVisible()
            managePage.selectPaymentMethod(card1.id)
            testContext.assertNextCardRowSelectionItem("4242")

            managePage.waitUntilNotVisible()
            embeddedContentPage.clickViewMore()
            managePage.waitUntilVisible()
            managePage.selectPaymentMethod(card2.id)
            testContext.assertNextCardRowSelectionItem("5544")
            testContext.consumePaymentOptionEvent("card", "5544")

            enqueueSavedCardIntentConfirmationRequests()
            testContext.confirm()
            assertThat(testContext.paymentOptionTurbine.awaitItem()).isNull()
        }
    }

    @Test
    fun testSavedCardReselection_withFormSheetActionContinue() {
        runEmbeddedPaymentElementRowSelectionTest(
            responseTestBodyFileName = "elements-sessions-deferred_payment_intent_no_link.json",
            shouldSetupV1PaymentMethodsResponse = true,
        ) { testContext ->
            testContext.configure {
                embeddedViewDisplaysMandateText(false)
                customer(PaymentSheet.CustomerConfiguration("cus_123", TestApiKeys.EPHEMERAL))
                formSheetAction(EmbeddedPaymentElement.FormSheetAction.Continue)
            }
            testContext.consumePaymentOptionEvent("card", "4242")

            embeddedContentPage.clickViewMore()
            managePage.waitUntilVisible()
            managePage.selectPaymentMethod(card1.id)
            testContext.assertNextCardRowSelectionItem("4242")

            managePage.waitUntilNotVisible()
            embeddedContentPage.clickViewMore()
            managePage.waitUntilVisible()
            managePage.selectPaymentMethod(card1.id)
            testContext.assertNextCardRowSelectionItem("4242")

            enqueueSavedCardIntentConfirmationRequests()
            testContext.confirm()
            assertThat(testContext.paymentOptionTurbine.awaitItem()).isNull()
        }
    }

    @Test
    fun testSavedCardRowSelection_withFormSheetActionContinue() {
        runEmbeddedPaymentElementRowSelectionTest(
            responseTestBodyFileName = "elements-sessions-deferred_payment_intent_no_link.json",
            shouldSetupV1PaymentMethodsResponse = true,
        ) { testContext ->
            testContext.configure {
                embeddedViewDisplaysMandateText(false)
                formSheetAction(EmbeddedPaymentElement.FormSheetAction.Continue)
                customer(PaymentSheet.CustomerConfiguration("cus_123", TestApiKeys.EPHEMERAL))
            }
            testContext.consumePaymentOptionEvent("card", "4242")

            embeddedContentPage.clickOnSavedPM(card1.id)
            testContext.assertNextCardRowSelectionItem("4242")

            enqueueSavedCardIntentConfirmationRequests()
            testContext.confirm()
            assertThat(testContext.paymentOptionTurbine.awaitItem()).isNull()
        }
    }

    @Test
    fun testSavedCardRowReselection_withFormSheetActionContinue() {
        runEmbeddedPaymentElementRowSelectionTest(
            responseTestBodyFileName = "elements-sessions-deferred_payment_intent_no_link.json",
            shouldSetupV1PaymentMethodsResponse = true,
        ) { testContext ->
            testContext.configure {
                embeddedViewDisplaysMandateText(false)
                formSheetAction(EmbeddedPaymentElement.FormSheetAction.Continue)
                customer(PaymentSheet.CustomerConfiguration("cus_123", TestApiKeys.EPHEMERAL))
            }
            testContext.consumePaymentOptionEvent("card", "4242")

            embeddedContentPage.clickOnSavedPM(card1.id)
            testContext.assertNextCardRowSelectionItem("4242")

            embeddedContentPage.clickOnSavedPM(card1.id)
            testContext.assertNextCardRowSelectionItem("4242")

            enqueueSavedCardIntentConfirmationRequests()
            testContext.confirm()
            assertThat(testContext.paymentOptionTurbine.awaitItem()).isNull()
        }
    }

    @Test
    fun testRemoveCard_doesNotInvokeCallback() {
        runEmbeddedPaymentElementRowSelectionTest(
            responseTestBodyFileName = "elements-sessions-deferred_payment_intent_no_link.json",
            shouldSetupV1PaymentMethodsResponse = true,
        ) { testContext ->
            testContext.configure {
                embeddedViewDisplaysMandateText(false)
                customer(PaymentSheet.CustomerConfiguration("cus_123", TestApiKeys.EPHEMERAL))
            }
            testContext.consumePaymentOptionEvent("card", "4242")

            embeddedContentPage.clickViewMore()
            managePage.waitUntilVisible()
            managePage.clickEdit()
            managePage.clickEdit(card1.id)
            editPage.waitUntilVisible()

            networkRule.setupPaymentMethodDetachResponse(card1.id)

            editPage.clickRemove()
            managePage.waitUntilVisible()
            managePage.waitUntilGone(card1.id)
            managePage.clickDone()
            managePage.clickDone()
            Espresso.pressBack()
            assertThat(testContext.paymentOptionTurbine.awaitItem()).isNull()

            testContext.rowSelectionCalls.expectNoEvents()

            testContext.markTestSucceeded()
        }
    }

    @Test
    fun testMandateIsShownInForm() {
        runEmbeddedPaymentElementRowSelectionTest(
            responseTestBodyFileName = "elements-sessions-requires_payment_method.json",
            expectedShouldSavePaymentMethodValue = true
        ) { testContext ->
            testContext.configure(intentConfiguration = paymentWithSetupFutureUsageIntentConfiguration)
            embeddedContentPage.clickOnLpm("cashapp")
            formPage.waitUntilVisible()
            sheetPage.clickPrimaryButton()
            testContext.assertNextRowSelectionItem("cashapp", "Cash App Pay")
            testContext.consumePaymentOptionEvent("cashapp", "Cash App Pay")

            enqueueDeferredIntentConfirmationRequests(isSetupFutureUsage = true)
            testContext.confirm()
            assertThat(testContext.paymentOptionTurbine.awaitItem()).isNull()
        }
    }

    @Test
    fun testImmediateActionCallbackIsImmediatelyInvoked() {
        runEmbeddedPaymentElementRowSelectionTest(
            responseTestBodyFileName = "elements-sessions-requires_payment_method.json",
            expectedShouldSavePaymentMethodValue = true
        ) { testContext ->
            testContext.configure(intentConfiguration = paymentWithSetupFutureUsageIntentConfiguration) {
                embeddedViewDisplaysMandateText(false)
            }
            embeddedContentPage.clickOnLpm("cashapp")
            testContext.assertNextRowSelectionItem("cashapp", "Cash App Pay")
            testContext.consumePaymentOptionEvent("cashapp", "Cash App Pay")

            enqueueDeferredIntentConfirmationRequests(isSetupFutureUsage = true)
            testContext.confirm()
            assertThat(testContext.paymentOptionTurbine.awaitItem()).isNull()
        }
    }

    private fun runEmbeddedPaymentElementRowSelectionTest(
        responseTestBodyFileName: String,
        shouldSetupV1PaymentMethodsResponse: Boolean = false,
        expectedShouldSavePaymentMethodValue: Boolean = false,
        testBlock: suspend (EmbeddedPaymentElementTestRunnerContext) -> Unit,
    ) {
        val rowSelectionCalls = Turbine<RowSelectionCall>()
        runEmbeddedPaymentElementTest(
            networkRule = networkRule,
            apiConfigurationTestType = apiConfigurationTestType,
            createIntentCallback = { _, shouldSavePaymentMethod ->
                assertThat(shouldSavePaymentMethod).isEqualTo(expectedShouldSavePaymentMethodValue)
                CreateIntentResult.Success("pi_example_secret_12345")
            },
            builder = {
                rowSelectionBehavior =
                    EmbeddedPaymentElement.RowSelectionBehavior.immediateAction { embeddedPaymentElement ->
                        val paymentOption = embeddedPaymentElement.paymentOption.value
                        rowSelectionCalls.add(
                            RowSelectionCall(
                                paymentMethodType = paymentOption?.paymentMethodType,
                                paymentOptionLabel = paymentOption?.label.toString(),
                            )
                        )
                    }
            },
            rowSelectionCalls = rowSelectionCalls,
            resultCallback = ::assertCompleted,
        ) { testContext ->
            networkRule.elementsSession { response ->
                response.testBodyFromFile(responseTestBodyFileName)
            }
            if (shouldSetupV1PaymentMethodsResponse) {
                networkRule.setupV1PaymentMethodsResponse(card1, card2)
                networkRule.setupV1PaymentMethodsResponse(type = PaymentMethod.Type.USBankAccount.code)
                networkRule.setupV1PaymentMethodsResponse(type = PaymentMethod.Type.SepaDebit.code)
            }
            testBlock(testContext)
        }
    }

    private suspend fun EmbeddedPaymentElementTestRunnerContext.assertNextRowSelectionItem(
        paymentMethodType: String,
        label: String
    ) {
        val nextItem = rowSelectionCalls.awaitItem()
        assertThat(nextItem.paymentMethodType).isEqualTo(paymentMethodType)
        assertThat(nextItem.paymentOptionLabel).isEqualTo(label)
    }

    private suspend fun EmbeddedPaymentElementTestRunnerContext.assertNextCardRowSelectionItem(last4: String) {
        val nextItem = rowSelectionCalls.awaitItem()
        assertThat(nextItem.paymentMethodType).isEqualTo("card")
        assertThat(nextItem.paymentOptionLabel).isEqualTo(getCardLabel(last4))
    }

    private fun getCardLabel(last4: String): String {
        return "···· $last4".withLtrIsolate()
    }

    private fun enqueueDeferredIntentConfirmationRequests(isSetupFutureUsage: Boolean = false) {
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
            if (isSetupFutureUsage) {
                response.testBodyFromFile("payment-intent-sfu-get-requires_payment_method.json")
            } else {
                response.testBodyFromFile("payment-intent-get-requires_payment_method.json")
            }
        }
        networkRule.enqueue(
            host("api.stripe.com"),
            method("POST"),
            path("/v1/payment_intents/pi_example/confirm"),
        ) { response ->
            response.testBodyFromFile("payment-intent-confirm.json")
        }
    }

    private fun enqueueSavedCardIntentConfirmationRequests() {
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
    }
}
