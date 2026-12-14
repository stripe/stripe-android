package com.stripe.android.paymentelement.nfcscan

import androidx.compose.ui.test.junit4.ComposeTestRule
import com.google.common.truth.Truth.assertThat
import com.stripe.android.paymentelement.EmbeddedContentPage
import com.stripe.android.paymentelement.EmbeddedPaymentElement
import com.stripe.android.paymentelement.EmbeddedPaymentElementTestRunnerContext
import com.stripe.android.paymentsheet.PaymentSheet
import com.stripe.android.paymentsheet.PaymentSheet.BillingDetailsCollectionConfiguration
import com.stripe.android.paymentsheet.PaymentSheet.BillingDetailsCollectionConfiguration.CollectionMode
import com.stripe.android.paymentsheet.PaymentSheet.PaymentMethodLayout
import com.stripe.android.paymentsheet.PaymentSheet as StripePaymentSheet
import com.stripe.android.paymentsheet.utils.FlowControllerTestRunnerContext
import com.stripe.android.paymentsheet.utils.PaymentSheetTestRunnerContext
import com.stripe.paymentelementtestpages.FormPage
import com.stripe.paymentelementtestpages.SheetPage

internal sealed class NfcScanningIntegrationTestRunnerContext(
    protected val composeTestRule: ComposeTestRule,
) {
    protected val intentConfiguration = StripePaymentSheet.IntentConfiguration(
        mode = StripePaymentSheet.IntentConfiguration.Mode.Payment(
            amount = 5099,
            currency = "usd",
            captureMethod = StripePaymentSheet.IntentConfiguration.CaptureMethod.Automatic,
        )
    )

    protected val customerConfig = StripePaymentSheet.CustomerConfiguration.createWithCustomerSession(
        id = "cus_12345",
        clientSecret = "cuss_654321",
    )

    abstract suspend fun launchFlow(nameCollectionMode: CollectionMode)

    abstract fun openCardForm()

    abstract fun clickPrimaryButton()

    abstract suspend fun completeCheckout(cardLastFour: String)

    sealed class Sheet(
        composeTestRule: ComposeTestRule,
    ) : NfcScanningIntegrationTestRunnerContext(composeTestRule) {
        protected fun configuration(nameCollectionMode: CollectionMode) =
            StripePaymentSheet.Configuration.Builder(
                merchantDisplayName = "Merchant, Inc.",
            )
                .paymentMethodLayout(PaymentMethodLayout.Vertical)
                .customer(customerConfig)
                .billingDetailsCollectionConfiguration(
                    BillingDetailsCollectionConfiguration(name = nameCollectionMode)
                )
                .build()

        protected val paymentSheetPage = SheetPage(composeTestRule)

        final override fun openCardForm() {
            paymentSheetPage.waitForCardForm()
        }

        final override fun clickPrimaryButton() {
            paymentSheetPage.clickPrimaryButton()
        }

        class PaymentSheet(
            composeTestRule: ComposeTestRule,
            private val context: PaymentSheetTestRunnerContext,
        ) : Sheet(composeTestRule) {
            override suspend fun launchFlow(nameCollectionMode: CollectionMode) {
                context.presentPaymentSheet {
                    presentWithIntentConfiguration(
                        intentConfiguration = intentConfiguration,
                        configuration = context.apiConfigurationTestType.applyTo(
                            configuration(nameCollectionMode)
                        ),
                    )
                }
            }

            override suspend fun completeCheckout(cardLastFour: String) {
                // Payment Sheet completes after the primary button is clicked.
            }
        }

        class FlowController(
            composeTestRule: ComposeTestRule,
            private val context: FlowControllerTestRunnerContext,
        ) : Sheet(composeTestRule) {
            override suspend fun launchFlow(nameCollectionMode: CollectionMode) {
                context.configureFlowController {
                    configureWithIntentConfiguration(
                        intentConfiguration = intentConfiguration,
                        configuration = context.apiConfigurationTestType.applyTo(
                            configuration(nameCollectionMode)
                        ),
                        callback = { success, error ->
                            assertThat(success).isTrue()
                            assertThat(error).isNull()
                            presentPaymentOptions()
                        },
                    )
                }
            }

            override suspend fun completeCheckout(cardLastFour: String) {
                context.consumePaymentOptionEventForFlowController(
                    paymentMethodType = "card",
                    label = cardLastFour,
                )
                context.consumeNullPaymentOptionEventForFlowController()
            }
        }
    }

    class Embedded(
        composeTestRule: ComposeTestRule,
        private val context: EmbeddedPaymentElementTestRunnerContext,
    ) : NfcScanningIntegrationTestRunnerContext(composeTestRule) {
        private val embeddedContentPage = EmbeddedContentPage(composeTestRule)
        private val sheetPage = SheetPage(composeTestRule)
        private val formPage = FormPage(composeTestRule)

        override suspend fun launchFlow(nameCollectionMode: CollectionMode) {
            context.configure(
                intentConfiguration = PaymentSheet.IntentConfiguration(
                    mode = PaymentSheet.IntentConfiguration.Mode.Payment(
                        amount = 5099,
                        currency = "usd",
                        captureMethod = PaymentSheet.IntentConfiguration.CaptureMethod.Automatic,
                    )
                ),
                configurationMutator = {
                    customer(customerConfig)
                    formSheetAction(EmbeddedPaymentElement.FormSheetAction.Continue)
                    billingDetailsCollectionConfiguration(
                        BillingDetailsCollectionConfiguration(name = nameCollectionMode)
                    )
                }
            )
        }

        override fun openCardForm() {
            embeddedContentPage.clickOnLpm("card")
            formPage.waitUntilVisible()
        }

        override fun clickPrimaryButton() {
            sheetPage.clickPrimaryButton()
            formPage.waitUntilMissing()
        }

        override suspend fun completeCheckout(cardLastFour: String) {
            context.consumePaymentOptionEvent(
                paymentMethodType = "card",
                label = cardLastFour,
            )
            context.confirm()
            assertThat(context.paymentOptionTurbine.awaitItem()).isNull()
        }
    }
}
