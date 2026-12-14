package com.stripe.android.paymentsheet

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.google.common.truth.Truth.assertThat
import com.google.testing.junit.testparameterinjector.TestParameter
import com.google.testing.junit.testparameterinjector.TestParameterInjector
import com.stripe.android.networktesting.NetworkRule
import com.stripe.android.paymentsheet.utils.ApiConfigurationTestType
import com.stripe.android.paymentsheet.utils.ApiConfigurationTestTypeProvider
import com.stripe.android.model.PaymentMethod
import com.stripe.android.networktesting.elementsSession
import com.stripe.android.networktesting.testBodyFromFile
import com.stripe.android.paymentelement.CustomPaymentMethodResult
import com.stripe.android.paymentelement.CustomPaymentMethodResultHandler
import com.stripe.android.paymentelement.EmbeddedContentPage
import com.stripe.android.paymentelement.assertCompleted
import com.stripe.android.paymentelement.runEmbeddedPaymentElementTest
import com.stripe.android.paymentsheet.utils.ProductIntegrationType
import com.stripe.android.paymentsheet.utils.ProductIntegrationTypeProvider
import com.stripe.android.paymentsheet.utils.TestRules
import com.stripe.android.paymentsheet.utils.assertCompleted
import com.stripe.android.paymentsheet.utils.runProductIntegrationTest
import com.stripe.paymentelementtestpages.SheetPage
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(TestParameterInjector::class)
internal class CustomPaymentMethodsTest(
    @TestParameter(valuesProvider = ApiConfigurationTestTypeProvider::class)
    private val apiConfigurationTestType: ApiConfigurationTestType,
) {
    @get:Rule
    val testRules: TestRules = TestRules.create(
        networkRule = NetworkRule(defaultMatcher = apiConfigurationTestType.defaultMatcher),
    )

    private val applicationContext = ApplicationProvider.getApplicationContext<Context>()
    private val composeTestRule = testRules.compose
    private val networkRule = testRules.networkRule

    private val page = SheetPage(composeTestRule)
    private val embeddedContentPage = EmbeddedContentPage(testRules.compose)

    @Test
    fun testSuccessful(
        @TestParameter(valuesProvider = ProductIntegrationTypeProvider::class)
        integrationType: ProductIntegrationType
    ) {
        val customPaymentMethod = PaymentSheet.CustomPaymentMethod(
            id = "cpmt_123",
            subtitle = "Pay now",
            disableBillingDetailCollection = true,
        )

        var calledConfirmCallback = false
        var confirmedCustomPaymentMethod: PaymentSheet.CustomPaymentMethod? = null
        var confirmedBillingDetails: PaymentMethod.BillingDetails? = null

        runProductIntegrationTest(
        apiConfigurationTestType = apiConfigurationTestType,
            networkRule = networkRule,
            composeTestRule = testRules.compose,
            integrationType = integrationType,
            builder = {
                confirmCustomPaymentMethodCallback { customPaymentMethod, billingDetails ->
                    calledConfirmCallback = true
                    confirmedCustomPaymentMethod = customPaymentMethod
                    confirmedBillingDetails = billingDetails

                    CustomPaymentMethodResultHandler.handleCustomPaymentMethodResult(
                        context = applicationContext,
                        customPaymentMethodResult = CustomPaymentMethodResult.completed(),
                    )
                }
            },
            resultCallback = {
                assertThat(calledConfirmCallback).isTrue()
                assertThat(confirmedCustomPaymentMethod).isEqualTo(customPaymentMethod)
                assertThat(confirmedBillingDetails).isEqualTo(PaymentMethod.BillingDetails())

                assertCompleted(it)
            },
        ) { context ->
            networkRule.elementsSession { response ->
                response.testBodyFromFile("elements-sessions-cpms.json")
            }

            context.launch(
                configuration = PaymentSheet.Configuration.Builder(merchantDisplayName = "Merchant, Inc.")
                    .customPaymentMethods(listOf(customPaymentMethod))
                    .paymentMethodLayout(PaymentSheet.PaymentMethodLayout.Horizontal)
                    .paymentMethodOrder(listOf("cpmt_123", "card"))
                    .build()
            )

            page.clickPrimaryButton()

            context.consumePaymentOptionEventForFlowController("cpmt_123", "TestPay")
            context.consumeNullPaymentOptionEventForFlowController()
        }
    }

    @Test
    fun testSuccessfulWithBillingDetailsCollection(
        @TestParameter(valuesProvider = ProductIntegrationTypeProvider::class)
        integrationType: ProductIntegrationType
    ) {
        val customPaymentMethod = PaymentSheet.CustomPaymentMethod(
            id = "cpmt_123",
            subtitle = "Pay now",
            disableBillingDetailCollection = false,
        )

        var calledConfirmCallback = false
        var confirmedCustomPaymentMethod: PaymentSheet.CustomPaymentMethod? = null
        var confirmedBillingDetails: PaymentMethod.BillingDetails? = null

        runProductIntegrationTest(
        apiConfigurationTestType = apiConfigurationTestType,
            networkRule = networkRule,
            composeTestRule = testRules.compose,
            integrationType = integrationType,
            builder = {
                confirmCustomPaymentMethodCallback { customPaymentMethod, billingDetails ->
                    calledConfirmCallback = true
                    confirmedCustomPaymentMethod = customPaymentMethod
                    confirmedBillingDetails = billingDetails

                    CustomPaymentMethodResultHandler.handleCustomPaymentMethodResult(
                        context = applicationContext,
                        customPaymentMethodResult = CustomPaymentMethodResult.completed(),
                    )
                }
            },
            resultCallback = {
                assertThat(calledConfirmCallback).isTrue()
                assertThat(confirmedCustomPaymentMethod).isEqualTo(customPaymentMethod)

                assertThat(confirmedBillingDetails?.name).isEqualTo("John Doe")
                assertThat(confirmedBillingDetails?.email).isEqualTo("email@email.com")

                assertThat(confirmedBillingDetails?.address?.line1).isEqualTo("123 Apple Street")
                assertThat(confirmedBillingDetails?.address?.line2).isEmpty()
                assertThat(confirmedBillingDetails?.address?.city).isEqualTo("South San Francisco")
                assertThat(confirmedBillingDetails?.address?.state).isEqualTo("CA")
                assertThat(confirmedBillingDetails?.address?.postalCode).isEqualTo("12345")
                assertThat(confirmedBillingDetails?.address?.country).isEqualTo("US")

                assertCompleted(it)
            },
        ) { context ->
            networkRule.elementsSession { response ->
                response.testBodyFromFile("elements-sessions-cpms.json")
            }

            context.launch(
                configuration = PaymentSheet.Configuration.Builder(merchantDisplayName = "Merchant, Inc.")
                    .customPaymentMethods(listOf(customPaymentMethod))
                    .billingDetailsCollectionConfiguration(
                        billingDetailsCollectionConfiguration = PaymentSheet.BillingDetailsCollectionConfiguration(
                            name = PaymentSheet.BillingDetailsCollectionConfiguration.CollectionMode.Always,
                            phone = PaymentSheet.BillingDetailsCollectionConfiguration.CollectionMode.Always,
                            email = PaymentSheet.BillingDetailsCollectionConfiguration.CollectionMode.Always,
                            address = PaymentSheet.BillingDetailsCollectionConfiguration.AddressCollectionMode.Full
                        )
                    )
                    .paymentMethodLayout(PaymentSheet.PaymentMethodLayout.Horizontal)
                    .paymentMethodOrder(listOf("cpmt_123", "card"))
                    .build()
            )

            page.fillOutBillingCollectionDetails()

            page.clickPrimaryButton()

            context.consumePaymentOptionEventForFlowController("cpmt_123", "TestPay")
            context.consumeNullPaymentOptionEventForFlowController()
        }
    }

    @Test
    fun testSuccessfulWithBillingDetailsCollectionDisabled(
        @TestParameter(valuesProvider = ProductIntegrationTypeProvider::class)
        integrationType: ProductIntegrationType
    ) {
        val customPaymentMethod = PaymentSheet.CustomPaymentMethod(
            id = "cpmt_123",
            subtitle = "Pay now",
            disableBillingDetailCollection = true,
        )

        var calledConfirmCallback = false
        var confirmedCustomPaymentMethod: PaymentSheet.CustomPaymentMethod? = null
        var confirmedBillingDetails: PaymentMethod.BillingDetails? = null

        runProductIntegrationTest(
        apiConfigurationTestType = apiConfigurationTestType,
            networkRule = networkRule,
            composeTestRule = testRules.compose,
            integrationType = integrationType,
            builder = {
                confirmCustomPaymentMethodCallback { customPaymentMethod, billingDetails ->
                    calledConfirmCallback = true
                    confirmedCustomPaymentMethod = customPaymentMethod
                    confirmedBillingDetails = billingDetails

                    CustomPaymentMethodResultHandler.handleCustomPaymentMethodResult(
                        context = applicationContext,
                        customPaymentMethodResult = CustomPaymentMethodResult.completed(),
                    )
                }
            },
            resultCallback = {
                assertThat(calledConfirmCallback).isTrue()
                assertThat(confirmedCustomPaymentMethod).isEqualTo(customPaymentMethod)
                assertThat(confirmedBillingDetails).isEqualTo(PaymentMethod.BillingDetails())

                assertCompleted(it)
            },
        ) { context ->
            networkRule.elementsSession { response ->
                response.testBodyFromFile("elements-sessions-cpms.json")
            }

            context.launch(
                configuration = PaymentSheet.Configuration.Builder(merchantDisplayName = "Merchant, Inc.")
                    .customPaymentMethods(listOf(customPaymentMethod))
                    .billingDetailsCollectionConfiguration(
                        billingDetailsCollectionConfiguration = PaymentSheet.BillingDetailsCollectionConfiguration(
                            name = PaymentSheet.BillingDetailsCollectionConfiguration.CollectionMode.Always,
                            phone = PaymentSheet.BillingDetailsCollectionConfiguration.CollectionMode.Always,
                            email = PaymentSheet.BillingDetailsCollectionConfiguration.CollectionMode.Always,
                            address = PaymentSheet.BillingDetailsCollectionConfiguration.AddressCollectionMode.Full
                        )
                    )
                    .paymentMethodLayout(PaymentSheet.PaymentMethodLayout.Horizontal)
                    .paymentMethodOrder(listOf("cpmt_123", "card"))
                    .build()
            )

            page.clickPrimaryButton()

            context.consumePaymentOptionEventForFlowController("cpmt_123", "TestPay")
            context.consumeNullPaymentOptionEventForFlowController()
        }
    }

    @Test
    fun testSuccessfulWithEmbedded() {
        val customPaymentMethod = PaymentSheet.CustomPaymentMethod(
            id = "cpmt_123",
            subtitle = "Pay now",
            disableBillingDetailCollection = true,
        )

        var calledConfirmCallback = false
        var confirmedCustomPaymentMethod: PaymentSheet.CustomPaymentMethod? = null
        var confirmedBillingDetails: PaymentMethod.BillingDetails? = null

        runEmbeddedPaymentElementTest(
            networkRule = networkRule,
            apiConfigurationTestType = apiConfigurationTestType,
            builder = {
                confirmCustomPaymentMethodCallback { customPaymentMethod, billingDetails ->
                    calledConfirmCallback = true
                    confirmedCustomPaymentMethod = customPaymentMethod
                    confirmedBillingDetails = billingDetails

                    CustomPaymentMethodResultHandler.handleCustomPaymentMethodResult(
                        context = applicationContext,
                        customPaymentMethodResult = CustomPaymentMethodResult.completed(),
                    )
                }
            },
            createIntentCallback = { _, _ ->
                error("Should not be called!")
            },
            resultCallback = {
                assertThat(calledConfirmCallback).isTrue()
                assertThat(confirmedCustomPaymentMethod).isEqualTo(customPaymentMethod)
                assertThat(confirmedBillingDetails).isEqualTo(PaymentMethod.BillingDetails())

                assertCompleted(it)
            },
        ) { context ->
            networkRule.elementsSession { response ->
                response.testBodyFromFile("elements-sessions-cpms.json")
            }

            context.configure(
                configurationMutator = {
                    customPaymentMethods(listOf(customPaymentMethod))
                    paymentMethodOrder(listOf("cpmt_123", "card"))
                },
            )

            embeddedContentPage.clickOnLpm("cpmt_123")
            embeddedContentPage.assertHasSelectedLpm("cpmt_123")
            context.consumePaymentOptionEvent("cpmt_123", "TestPay")

            context.confirm()
        }
    }
}
