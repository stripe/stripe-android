package com.stripe.android.paymentsheet

import com.google.testing.junit.testparameterinjector.TestParameter
import com.google.testing.junit.testparameterinjector.TestParameterInjector
import android.app.Activity
import android.app.Instrumentation
import android.content.Intent
import androidx.test.espresso.intent.Intents.intending
import androidx.test.espresso.intent.matcher.IntentMatchers.hasComponent
import androidx.test.espresso.intent.rule.IntentsRule
import com.stripe.android.paymentsheet.utils.ApiConfigurationTestType
import com.stripe.android.paymentsheet.utils.ApiConfigurationTestTypeProvider
import com.stripe.android.attestation.AttestationActivityContract
import com.stripe.android.attestation.AttestationActivityResult
import com.stripe.android.networktesting.NetworkRule
import com.stripe.android.networktesting.RequestMatchers.bodyPart
import com.stripe.android.networktesting.RequestMatchers.method
import com.stripe.android.networktesting.RequestMatchers.path
import com.stripe.android.networktesting.ResponseReplacement
import com.stripe.android.networktesting.elementsSession
import com.stripe.android.networktesting.testBodyFromFile
import com.stripe.android.paymentsheet.utils.ConfirmationType
import com.stripe.android.paymentsheet.utils.ProductIntegrationTestRunnerContext
import com.stripe.android.paymentsheet.utils.ProductIntegrationType
import com.stripe.android.paymentsheet.utils.TestRules
import com.stripe.android.paymentsheet.utils.assertCompleted
import com.stripe.android.paymentsheet.utils.runProductIntegrationTest
import com.stripe.paymentelementtestpages.SheetPage
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.junit.rules.RuleChain

@RunWith(TestParameterInjector::class)
internal class ConfirmWithAttestationTest(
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

    private val networkRule = testRules.networkRule

    @Test
    fun newPaymentMethod_withAttestationEnabled_includesAndroidVerificationObjectInConfirmRequest() =
        runProductIntegrationTest(
        apiConfigurationTestType = apiConfigurationTestType,
            networkRule = networkRule,
            composeTestRule = testRules.compose,
            integrationType = ProductIntegrationType.PaymentSheet,
            resultCallback = ::assertCompleted,
        ) { testContext ->
            setupNewPaymentMethodTest(testContext)
        }

    @Test
    fun paymentMethodCreation_withAttestationEnabled_includesAndroidVerificationObjectInCreateRequest() =
        runProductIntegrationTest(
        apiConfigurationTestType = apiConfigurationTestType,
            networkRule = networkRule,
            composeTestRule = testRules.compose,
            integrationType = ProductIntegrationType.PaymentSheet,
            resultCallback = ::assertCompleted,
            builder = {
                ConfirmationType.DeferredClientSideConfirmation.createIntentCallback?.let {
                    createIntentCallback(it)
                }
            }
        ) { testContext ->
            setupPaymentMethodCreateWithDeferredTest(testContext)
        }

    private fun setupNewPaymentMethodTest(testContext: ProductIntegrationTestRunnerContext) {
        enqueueElementsSessionWithAttestation(networkRule)

        intendedActivityResult(AttestationActivityResult.Success(ATTESTATION_TOKEN))

        testContext.launch()

        val paymentSheetPage = createPaymentSheetPage()
        paymentSheetPage.fillOutCardDetails()

        enqueuePaymentIntentConfirmWithAttestation(NEW_PM_ATTESTATION_TOKEN_PATH)
        paymentSheetPage.clickPrimaryButton()
    }

    private fun createPaymentSheetPage() = SheetPage(testRules.compose)

    private fun setupPaymentMethodCreateWithDeferredTest(testContext: ProductIntegrationTestRunnerContext) {
        enqueueElementsSessionWithAttestation(networkRule, isDeferredIntent = true)

        intendedActivityResult(AttestationActivityResult.Success(ATTESTATION_TOKEN))

        testContext.launch(isDeferredIntent = true)

        navigateToFormForLpm()

        enqueuePaymentMethodCreateWithAttestation()
        enqueueDeferredIntentRequests()

        createPaymentSheetPage().clickPrimaryButton()
    }

    private fun navigateToFormForLpm() {
        val verticalModePage = createPaymentSheetPage()
        verticalModePage.waitUntilVisible()
        verticalModePage.fillOutCardDetails()
    }

    private fun enqueueElementsSessionWithAttestation(
        networkRule: NetworkRule,
        isDeferredIntent: Boolean = false
    ) {
        enqueueElementsSessionWithAttestationEnabled(
            networkRule = networkRule,
            baseFile = if (isDeferredIntent) {
                DEFERRED_INTENT_ELEMENTS_SESSION_FILE
            } else {
                STANDARD_ELEMENTS_SESSION_FILE
            },
            additionalReplacements = EMPTY_PAYMENT_METHODS_REPLACEMENTS
        )
    }

    private fun enqueueElementsSessionWithAttestationEnabled(
        networkRule: NetworkRule,
        baseFile: String,
        additionalReplacements: List<ResponseReplacement>
    ) {
        val attestationReplacement = ResponseReplacement(
            "\"unactivated_payment_method_types\": []",
            "\"unactivated_payment_method_types\": [],\n" +
                "  \"flags\": {\n" +
                "    \"elements_mobile_attest_on_intent_confirmation\": true\n" +
                "  }"
        )

        networkRule.elementsSession { response ->
            response.testBodyFromFile(
                baseFile,
                replacements = additionalReplacements + attestationReplacement
            )
        }
    }

    private fun enqueuePaymentIntentConfirmWithAttestation(tokenPath: String) {
        networkRule.enqueue(
            method("POST"),
            path(PAYMENT_INTENT_CONFIRM_PATH),
            bodyPart(tokenPath, ATTESTATION_TOKEN),
        ) { response ->
            response.testBodyFromFile(PAYMENT_INTENT_CONFIRM_FILE)
        }
    }

    private fun enqueuePaymentMethodCreateWithAttestation() {
        networkRule.enqueue(
            method("POST"),
            path("/v1/payment_methods"),
            bodyPart(SAVED_PM_ATTESTATION_TOKEN_PATH, ATTESTATION_TOKEN),
        ) { response ->
            response.testBodyFromFile(PAYMENT_METHOD_CREATE_FILE)
        }
    }

    private fun enqueueDeferredIntentRequests() {
        networkRule.enqueue(
            method("GET"),
            path(PAYMENT_INTENT_GET_PATH),
        ) { response ->
            response.testBodyFromFile(PAYMENT_INTENT_GET_FILE)
        }

        networkRule.enqueue(
            method("POST"),
            path(PAYMENT_INTENT_CONFIRM_PATH),
        ) { response ->
            response.testBodyFromFile(PAYMENT_INTENT_CONFIRM_FILE)
        }
    }

    private fun intendedActivityResult(result: AttestationActivityResult) {
        intending(hasComponent(ATTESTATION_ACTIVITY_NAME)).respondWith(
            Instrumentation.ActivityResult(
                Activity.RESULT_OK,
                Intent().putExtra(AttestationActivityContract.EXTRA_RESULT, result)
            )
        )
    }

    companion object {
        private const val ATTESTATION_ACTIVITY_NAME = "com.stripe.android.attestation.AttestationActivity"
        private const val ATTESTATION_TOKEN = "attestation_token_123"
        private const val NEW_PM_ATTESTATION_TOKEN_PATH =
            "payment_method_data[radar_options][android_verification_object][android_verification_token]"
        private const val SAVED_PM_ATTESTATION_TOKEN_PATH =
            "radar_options[android_verification_object][android_verification_token]"

        private const val STANDARD_ELEMENTS_SESSION_FILE = "elements-sessions-with_pi_and_default_pms_enabled.json"
        private const val DEFERRED_INTENT_ELEMENTS_SESSION_FILE =
            "elements-sessions-deferred_intent_and_default_pms_enabled.json"
        private const val PAYMENT_INTENT_CONFIRM_FILE = "payment-intent-confirm.json"
        private const val PAYMENT_METHOD_CREATE_FILE = "payment-methods-create.json"
        private const val PAYMENT_INTENT_GET_FILE = "payment-intent-get-requires_payment_method.json"

        private const val PAYMENT_INTENT_CONFIRM_PATH = "/v1/payment_intents/pi_example/confirm"
        private const val PAYMENT_INTENT_GET_PATH = "/v1/payment_intents/pi_example"

        private val EMPTY_PAYMENT_METHODS_REPLACEMENTS = listOf(
            ResponseReplacement("DEFAULT_PAYMENT_METHOD_HERE", "null"),
            ResponseReplacement("[PAYMENT_METHODS_HERE]", "[]")
        )
    }
}
