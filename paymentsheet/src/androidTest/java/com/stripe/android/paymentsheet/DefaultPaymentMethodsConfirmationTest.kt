package com.stripe.android.paymentsheet

import androidx.test.espresso.intent.rule.IntentsRule
import com.google.testing.junit.testparameterinjector.TestParameter
import com.google.testing.junit.testparameterinjector.TestParameterInjector
import com.stripe.android.networktesting.NetworkRule
import com.stripe.android.paymentsheet.utils.ApiConfigurationTestType
import com.stripe.android.paymentsheet.utils.ApiConfigurationTestTypeProvider
import com.stripe.android.paymentsheet.utils.ConfirmationType
import com.stripe.android.paymentsheet.utils.ConfirmationTypeProvider
import com.stripe.android.paymentsheet.utils.DefaultPaymentMethodsUtils
import com.stripe.android.paymentsheet.utils.PaymentMethodType
import com.stripe.android.paymentsheet.utils.PaymentMethodTypeProvider
import com.stripe.android.paymentsheet.utils.PaymentSheetLayoutType
import com.stripe.android.paymentsheet.utils.ProductIntegrationTestRunnerContext
import com.stripe.android.paymentsheet.utils.ProductIntegrationType
import com.stripe.android.paymentsheet.utils.ProductIntegrationTypeProvider
import com.stripe.android.paymentsheet.utils.TestRules
import com.stripe.android.paymentsheet.utils.assertCompleted
import com.stripe.android.paymentsheet.utils.runProductIntegrationTest
import com.stripe.android.testing.PaymentMethodFactory
import com.stripe.paymentelementtestpages.FormPage
import com.stripe.paymentelementtestpages.SheetPage
import com.stripe.paymentelementtestpages.VerticalModePage
import org.junit.Rule
import org.junit.Test
import org.junit.rules.RuleChain
import org.junit.runner.RunWith

@RunWith(TestParameterInjector::class)
internal class DefaultPaymentMethodsConfirmationTest(
    @TestParameter(valuesProvider = ApiConfigurationTestTypeProvider::class)
    private val apiConfigurationTestType: ApiConfigurationTestType,
) {
    private val testRules: TestRules = TestRules.create(
        networkRule = NetworkRule(defaultMatcher = apiConfigurationTestType.defaultMatcher),
    )

    @get:Rule
    val rules: RuleChain = RuleChain.emptyRuleChain()
        .around(IntentsRule())
        .around(testRules)

    private val composeTestRule = testRules.compose
    private val networkRule = testRules.networkRule

    @TestParameter(valuesProvider = ProductIntegrationTypeProvider::class)
    lateinit var integrationType: ProductIntegrationType

    @TestParameter(valuesProvider = ConfirmationTypeProvider::class)
    lateinit var confirmationType: ConfirmationType

    @TestParameter(valuesProvider = PaymentMethodTypeProvider::class)
    lateinit var paymentMethodType: PaymentMethodType

    // Confirmation behavior between horizontal and vertical doesn't differ, so we're testing with vertical mode only.
    private val layoutType: PaymentSheetLayoutType = PaymentSheetLayoutType.Vertical

    @Test
    fun setNewPMAsDefault_withSavedPaymentMethods_sendsSetAsDefaultParamInConfirmCall() = runProductIntegrationTest(
        apiConfigurationTestType = apiConfigurationTestType,
        networkRule = networkRule,
        composeTestRule = testRules.compose,
        builder = {
            confirmationType.createIntentCallback?.let {
                createIntentCallback(it)
            }
        },
        integrationType = integrationType,
        resultCallback = ::assertCompleted,
    ) { testContext ->
        val paymentSheetPage = SheetPage(composeTestRule)

        val cards = listOf(
            PaymentMethodFactory.card(last4 = "4242", id = "pm_1"),
            PaymentMethodFactory.card(last4 = "1001", id = "pm_2")
        )

        DefaultPaymentMethodsUtils.enqueueElementsSessionResponse(
            networkRule = networkRule,
            cards = cards,
            isDeferredIntent = confirmationType.isDeferredIntent,
        )

        DefaultPaymentMethodsUtils.launch(
            testContext = testContext,
            composeTestRule = composeTestRule,
            paymentMethodLayout = layoutType.paymentMethodLayout,
            hasSavedPaymentMethods = true,
            isDeferredIntent = confirmationType.isDeferredIntent,
            paymentMethodType = paymentMethodType,
        )

        navigateToFormForLpm()

        paymentMethodType.fillOutFormDetails(composeTestRule = composeTestRule)
        paymentSheetPage.checkSaveForFuture()
        paymentSheetPage.checkSetAsDefaultCheckbox()

        paymentSheetPage.assertSetAsDefaultCheckboxChecked()

        confirmationType.enqueuePaymentIntentConfirmWithExpectedSetAsDefault(
            networkRule = networkRule,
            setAsDefault = true,
        )

        paymentSheetPage.clickPrimaryButton()

        testContext.consumePaymentOptionEventForFlowController()
        testContext.consumeNullPaymentOptionEventForFlowController()
    }

    @Test
    fun setNewPMAsDefault_withSavedPaymentMethods_uncheckSetAsDefault_doesNotSendSetAsDefaultParamInConfirmCall() =
        runProductIntegrationTest(
        apiConfigurationTestType = apiConfigurationTestType,
            networkRule = networkRule,
            composeTestRule = testRules.compose,
            builder = {
                confirmationType.createIntentCallback?.let {
                    createIntentCallback(it)
                }
            },
            integrationType = integrationType,
            resultCallback = ::assertCompleted,
        ) { testContext ->
            val paymentSheetPage = SheetPage(composeTestRule)

            val cards = listOf(
                PaymentMethodFactory.card(last4 = "4242", id = "pm_1"),
                PaymentMethodFactory.card(last4 = "1001", id = "pm_2")
            )

            DefaultPaymentMethodsUtils.enqueueElementsSessionResponse(
                networkRule = networkRule,
                cards = cards,
                isDeferredIntent = confirmationType.isDeferredIntent,
            )

            DefaultPaymentMethodsUtils.launch(
                testContext = testContext,
                composeTestRule = composeTestRule,
                paymentMethodLayout = layoutType.paymentMethodLayout,
                hasSavedPaymentMethods = true,
                isDeferredIntent = confirmationType.isDeferredIntent,
                paymentMethodType = paymentMethodType,
            )

            navigateToFormForLpm()

            paymentMethodType.fillOutFormDetails(composeTestRule = composeTestRule)
            paymentSheetPage.checkSaveForFuture()

            confirmationType.enqueuePaymentIntentConfirmWithExpectedSetAsDefault(
                networkRule = networkRule,
                setAsDefault = false
            )

            paymentSheetPage.clickPrimaryButton()

            testContext.consumePaymentOptionEventForFlowController()
            testContext.consumeNullPaymentOptionEventForFlowController()
        }

    @Test
    fun setNewPMAsDefault_withSavedPaymentMethods_uncheckSaveForFuture_doesNotSendSetAsDefaultParamInConfirmCall() =
        runProductIntegrationTest(
        apiConfigurationTestType = apiConfigurationTestType,
            networkRule = networkRule,
            composeTestRule = testRules.compose,
            builder = {
                confirmationType.createIntentCallback?.let {
                    createIntentCallback(it)
                }
            },
            integrationType = integrationType,
            resultCallback = ::assertCompleted,
        ) { testContext ->
            val paymentSheetPage = SheetPage(composeTestRule)

            val cards = listOf(
                PaymentMethodFactory.card(last4 = "4242", id = "pm_1"),
                PaymentMethodFactory.card(last4 = "1001", id = "pm_2")
            )

            DefaultPaymentMethodsUtils.enqueueElementsSessionResponse(
                networkRule = networkRule,
                cards = cards,
                isDeferredIntent = confirmationType.isDeferredIntent,
            )

            DefaultPaymentMethodsUtils.launch(
                testContext = testContext,
                composeTestRule = composeTestRule,
                paymentMethodLayout = layoutType.paymentMethodLayout,
                hasSavedPaymentMethods = true,
                isDeferredIntent = confirmationType.isDeferredIntent,
                paymentMethodType = paymentMethodType,
            )

            navigateToFormForLpm()

            paymentMethodType.fillOutFormDetails(composeTestRule = composeTestRule)
            paymentSheetPage.checkSaveForFuture()
            paymentSheetPage.checkSetAsDefaultCheckbox()
            paymentSheetPage.checkSaveForFuture()

            confirmationType.enqueuePaymentIntentConfirmWithoutSetAsDefault(
                networkRule = networkRule,
            )

            paymentSheetPage.clickPrimaryButton()

            testContext.consumePaymentOptionEventForFlowController()
            testContext.consumeNullPaymentOptionEventForFlowController()
        }

    @Test
    fun payWithNewPM_savePM_sendsSetAsDefaultInConfirmCall() = runProductIntegrationTest(
        apiConfigurationTestType = apiConfigurationTestType,
        networkRule = networkRule,
        composeTestRule = testRules.compose,
        builder = {
            confirmationType.createIntentCallback?.let {
                createIntentCallback(it)
            }
        },
        integrationType = integrationType,
        resultCallback = ::assertCompleted,
    ) { testContext ->
        val paymentSheetPage = SheetPage(composeTestRule)

        DefaultPaymentMethodsUtils.enqueueElementsSessionResponse(
            networkRule = networkRule,
            isDeferredIntent = confirmationType.isDeferredIntent,
        )

        DefaultPaymentMethodsUtils.launch(
            testContext = testContext,
            composeTestRule = composeTestRule,
            paymentMethodLayout = layoutType.paymentMethodLayout,
            hasSavedPaymentMethods = false,
            isDeferredIntent = confirmationType.isDeferredIntent,
            paymentMethodType = paymentMethodType,
        )

        navigateToFormForLpm()

        paymentMethodType.fillOutFormDetails(composeTestRule = composeTestRule)
        paymentSheetPage.checkSaveForFuture()
        paymentSheetPage.assertNoSetAsDefaultCheckbox()

        confirmationType.enqueuePaymentIntentConfirmWithExpectedSetAsDefault(
            networkRule = networkRule,
            setAsDefault = true,
        )

        paymentSheetPage.clickPrimaryButton()

        testContext.consumePaymentOptionEventForFlowController()
        testContext.consumeNullPaymentOptionEventForFlowController()
    }

    @Test
    fun payWithNewPM_doNotSaveCard_doesNotSetAsDefault() = runProductIntegrationTest(
        apiConfigurationTestType = apiConfigurationTestType,
        networkRule = networkRule,
        composeTestRule = testRules.compose,
        builder = {
            confirmationType.createIntentCallback?.let {
                createIntentCallback(it)
            }
        },
        integrationType = integrationType,
        resultCallback = ::assertCompleted,
    ) { testContext ->
        val paymentSheetPage = SheetPage(composeTestRule)

        DefaultPaymentMethodsUtils.enqueueElementsSessionResponse(
            networkRule = networkRule,
            isDeferredIntent = confirmationType.isDeferredIntent,
        )

        DefaultPaymentMethodsUtils.launch(
            testContext = testContext,
            composeTestRule = composeTestRule,
            paymentMethodLayout = layoutType.paymentMethodLayout,
            hasSavedPaymentMethods = false,
            isDeferredIntent = confirmationType.isDeferredIntent,
            paymentMethodType = paymentMethodType,
        )

        navigateToFormForLpm()

        paymentMethodType.fillOutFormDetails(composeTestRule = composeTestRule)
        paymentSheetPage.checkSaveForFuture()
        paymentSheetPage.checkSaveForFuture()
        paymentSheetPage.assertNoSetAsDefaultCheckbox()

        confirmationType.enqueuePaymentIntentConfirmWithoutSetAsDefault(
            networkRule = networkRule,
        )

        paymentSheetPage.clickPrimaryButton()

        testContext.consumePaymentOptionEventForFlowController()
        testContext.consumeNullPaymentOptionEventForFlowController()
    }

    private fun navigateToFormForLpm() {
        val verticalModePage = VerticalModePage(composeTestRule)
        val formPage = FormPage(composeTestRule)

        verticalModePage.clickNewPaymentMethodButton(paymentMethodType.type.code)
        formPage.waitUntilVisible()
    }

    private suspend fun ProductIntegrationTestRunnerContext.consumePaymentOptionEventForFlowController() {
        consumePaymentOptionEventForFlowController(
            paymentMethodType = paymentMethodType.type.code,
            label = if (paymentMethodType is PaymentMethodType.Card) {
                "4242"
            } else {
                "6789"
            },
        )
    }
}
