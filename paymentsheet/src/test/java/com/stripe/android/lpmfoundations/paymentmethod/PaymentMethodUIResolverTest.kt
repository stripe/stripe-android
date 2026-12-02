package com.stripe.android.lpmfoundations.paymentmethod

import com.google.common.truth.Truth.assertThat
import com.stripe.android.model.PaymentIntentFixtures
import com.stripe.android.model.PaymentMethodFixtures
import com.stripe.android.paymentsheet.FormHelper
import com.stripe.android.paymentsheet.PaymentSheet
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
internal class PaymentMethodUIResolverTest {
    @Test
    fun `configured external method produces no UI when unavailable`() {
        val spec = PaymentMethodFixtures.PAYPAL_EXTERNAL_PAYMENT_METHOD_SPEC
        val metadata = PaymentMethodMetadataFactory.create(externalPaymentMethodSpecs = listOf(spec))
        val availability = LocalPaymentMethodsResolver(PaymentMethodMetadataFactory.create())
        val ui = PaymentMethodUIResolver(metadata, availability)

        assertThat(ui.supportedPaymentMethodForCode(spec.type)).isNull()
        assertThat(ui.formHeaderInformationForCode(spec.type, customerHasSavedPaymentMethods = false)).isNull()
        assertThat(ui.formElementsForCode(spec.type, TestUiDefinitionFactoryArgumentsFactory.create())).isNull()
    }

    @Test
    fun `unknown code is empty without constructing form elements`() {
        val metadata = PaymentMethodMetadataFactory.create()

        val uiResolver = PaymentMethodUIResolver(metadata)
        assertThat(uiResolver.formTypeForCode("unknown") { error("Unknown code has no form") })
            .isEqualTo(FormHelper.FormType.Empty)
    }

    @Test
    fun `unavailable US bank account requires interaction without constructing form elements`() {
        val metadata = PaymentMethodMetadataFactory.create(
            stripeIntent = PaymentIntentFixtures.PI_REQUIRES_PAYMENT_METHOD.copy(paymentMethodTypes = listOf("card")),
        )

        val uiResolver = PaymentMethodUIResolver(metadata)
        assertThat(uiResolver.supportedPaymentMethodForCode("us_bank_account")).isNull()
        assertThat(uiResolver.formTypeForCode("us_bank_account") { error("Form should not be constructed") })
            .isEqualTo(FormHelper.FormType.UserInteractionRequired)
    }

    @Test
    fun `unavailable Link requires interaction without constructing form elements`() {
        val metadata = PaymentMethodMetadataFactory.create(
            stripeIntent = PaymentIntentFixtures.PI_REQUIRES_PAYMENT_METHOD.copy(paymentMethodTypes = listOf("card")),
        )

        val uiResolver = PaymentMethodUIResolver(metadata)
        assertThat(uiResolver.supportedPaymentMethodForCode("link")).isNull()
        assertThat(uiResolver.formTypeForCode("link") { error("Form should not be constructed") })
            .isEqualTo(FormHelper.FormType.UserInteractionRequired)
    }

    @Test
    fun `external payment method is empty without billing fields`() {
        val method = PaymentMethodFixtures.PAYPAL_EXTERNAL_PAYMENT_METHOD_SPEC
        val metadata = PaymentMethodMetadataFactory.create(
            externalPaymentMethodSpecs = listOf(method),
        )

        val uiResolver = PaymentMethodUIResolver(metadata)
        val formType = uiResolver.formTypeForCode(method.type) {
            uiResolver.formElementsForCode(method.type, TestUiDefinitionFactoryArgumentsFactory.create()).orEmpty()
        }

        assertThat(formType).isEqualTo(FormHelper.FormType.Empty)
    }

    @Test
    fun `external payment method requires interaction when billing is required`() {
        val method = PaymentMethodFixtures.PAYPAL_EXTERNAL_PAYMENT_METHOD_SPEC
        val metadata = PaymentMethodMetadataFactory.create(
            externalPaymentMethodSpecs = listOf(method),
            billingDetailsCollectionConfiguration = PaymentSheet.BillingDetailsCollectionConfiguration(
                name = PaymentSheet.BillingDetailsCollectionConfiguration.CollectionMode.Always,
            ),
        )

        val uiResolver = PaymentMethodUIResolver(metadata)
        val formType = uiResolver.formTypeForCode(method.type) {
            uiResolver.formElementsForCode(method.type, TestUiDefinitionFactoryArgumentsFactory.create()).orEmpty()
        }

        assertThat(formType).isEqualTo(FormHelper.FormType.UserInteractionRequired)
    }

    @Test
    fun `custom payment method is empty without billing fields`() {
        val method = PaymentMethodFixtures.PAYPAL_CUSTOM_PAYMENT_METHOD
        val metadata = PaymentMethodMetadataFactory.create(
            displayableCustomPaymentMethods = listOf(method),
        )

        val uiResolver = PaymentMethodUIResolver(metadata)
        val formType = uiResolver.formTypeForCode(method.id) {
            uiResolver.formElementsForCode(method.id, TestUiDefinitionFactoryArgumentsFactory.create()).orEmpty()
        }

        assertThat(formType).isEqualTo(FormHelper.FormType.Empty)
    }

    @Test
    fun `custom payment method requires interaction when billing is required`() {
        val method = PaymentMethodFixtures.PAYPAL_CUSTOM_PAYMENT_METHOD.copy(
            doesNotCollectBillingDetails = false,
        )
        val metadata = PaymentMethodMetadataFactory.create(
            displayableCustomPaymentMethods = listOf(method),
            billingDetailsCollectionConfiguration = PaymentSheet.BillingDetailsCollectionConfiguration(
                name = PaymentSheet.BillingDetailsCollectionConfiguration.CollectionMode.Always,
            ),
        )

        val uiResolver = PaymentMethodUIResolver(metadata)
        val formType = uiResolver.formTypeForCode(method.id) {
            uiResolver.formElementsForCode(method.id, TestUiDefinitionFactoryArgumentsFactory.create()).orEmpty()
        }

        assertThat(formType).isEqualTo(FormHelper.FormType.UserInteractionRequired)
    }
}
