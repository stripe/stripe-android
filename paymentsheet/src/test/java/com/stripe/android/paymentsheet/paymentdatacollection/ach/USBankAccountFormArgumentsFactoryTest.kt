package com.stripe.android.paymentsheet.paymentdatacollection.ach

import com.google.common.truth.Truth.assertThat
import com.google.testing.junit.testparameterinjector.TestParameter
import com.google.testing.junit.testparameterinjector.TestParameterInjector
import com.stripe.android.lpmfoundations.paymentmethod.IntegrationMetadata
import com.stripe.android.lpmfoundations.paymentmethod.PaymentMethodMetadata
import com.stripe.android.lpmfoundations.paymentmethod.PaymentMethodMetadataFactory
import com.stripe.android.model.PaymentIntentFixtures
import com.stripe.android.model.PaymentMethod
import com.stripe.android.model.PaymentMethodFixtures
import com.stripe.android.model.VerificationMethodParam
import com.stripe.android.paymentelement.AppearanceAPIAdditionsPreview
import com.stripe.android.paymentsheet.PaymentSheet
import com.stripe.android.paymentsheet.addresselement.TestAutocompleteAddressInteractor
import com.stripe.android.paymentsheet.model.PaymentMethodIncentive
import com.stripe.android.paymentsheet.repositories.CheckoutSessionResponseFactory
import com.stripe.android.paymentsheet.ui.PrimaryButtonIcon
import com.stripe.android.uicore.utils.stateFlowOf
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(TestParameterInjector::class)
internal class USBankAccountFormArgumentsFactoryTest {

    @OptIn(AppearanceAPIAdditionsPreview::class)
    @Test
    fun `create combines metadata and host arguments`(@TestParameter themeMode: PaymentSheet.ThemeMode) {
        val incentive = PaymentMethodIncentive(
            identifier = "link_instant_debits",
            displayText = "$5",
        )
        val metadata = PaymentMethodMetadataFactory.create(
            paymentMethodIncentive = incentive,
            onBehalfOf = "acct_123",
            sellerBusinessName = "Rocket Rides",
            forceSetupFutureUseBehaviorAndNewMandate = true,
            appearance = PaymentSheet.Appearance(themeMode = themeMode),
        )
        val draftPaymentSelection = PaymentMethodFixtures.CARD_PAYMENT_SELECTION
        val autocompleteAddressInteractorFactory = TestAutocompleteAddressInteractor.noOpFactory()

        val arguments = USBankAccountFormArgumentsFactory.create(
            paymentMethodMetadata = metadata,
            selectedPaymentMethodCode = PaymentMethod.Type.Link.code,
            hostedSurface = "test_surface",
            integrationInputs = USBankAccountFormArgumentsFactory.IntegrationInputs(
                isCompleteFlow = true,
                primaryButtonIcon = stateFlowOf(PrimaryButtonIcon.None),
                shippingDetails = null,
                draftPaymentSelection = draftPaymentSelection,
                autocompleteAddressInteractorFactory = autocompleteAddressInteractorFactory,
                setAsDefaultMatchesSaveForFutureUse = true,
                termsDisplay = PaymentSheet.TermsDisplay.NEVER,
                onAnalyticsEvent = {},
                onMandateTextChanged = { _, _ -> },
                onBankAccountReset = {},
                onLinkedBankAccountChanged = {},
                onUpdatePrimaryButtonUIState = { it },
                onUpdatePrimaryButtonState = {},
                onError = {},
                onFormCompleted = {},
            ),
        )

        assertThat(arguments.hostedSurface).isEqualTo("test_surface")
        assertThat(arguments.themeMode).isEqualTo(themeMode)
        assertThat(arguments.instantDebits).isTrue()
        assertThat(arguments.showCheckbox).isFalse()
        assertThat(arguments.isCompleteFlow).isTrue()
        assertThat(arguments.primaryButtonIcon.value).isEqualTo(PrimaryButtonIcon.None)
        assertThat(arguments.isPaymentFlow).isTrue()
        assertThat(arguments.stripeIntentId).isEqualTo(metadata.stripeIntent.id)
        assertThat(arguments.clientSecret).isEqualTo(metadata.stripeIntent.clientSecret)
        assertThat(arguments.draftPaymentSelection).isSameInstanceAs(draftPaymentSelection)
        assertThat(arguments.autocompleteAddressInteractorFactory)
            .isSameInstanceAs(autocompleteAddressInteractorFactory)
        assertThat(arguments.incentive).isSameInstanceAs(incentive)
        assertThat(arguments.setAsDefaultMatchesSaveForFutureUse).isTrue()
        assertThat(arguments.termsDisplay).isEqualTo(PaymentSheet.TermsDisplay.NEVER)
        assertThat(arguments.onBehalfOf).isEqualTo("acct_123")
        assertThat(arguments.sellerBusinessName).isEqualTo("Rocket Rides")
        assertThat(arguments.forceSetupFutureUseBehavior).isTrue()
    }

    @Test
    fun `create uses the Checkout Session's server-provided verification method`() {
        val arguments = createUSBankAccountArguments(
            checkoutSessionMetadata(
                paymentMethodOptionsJsonString = """{"us_bank_account":{"verification_method":"instant"}}""",
            )
        )

        assertThat(arguments.verificationMethod).isEqualTo(VerificationMethodParam.Instant)
    }

    @Test
    fun `create omits the verification method when the Checkout Session doesn't provide one`() {
        val arguments = createUSBankAccountArguments(
            checkoutSessionMetadata(paymentMethodOptionsJsonString = null)
        )

        // No client-side default, so the server applies its own.
        assertThat(arguments.verificationMethod).isNull()
    }

    @Test
    fun `create uses automatic for a true deferred intent`() {
        val metadata = PaymentMethodMetadataFactory.create(
            stripeIntent = PaymentIntentFixtures.PI_REQUIRES_PAYMENT_METHOD.copy(clientSecret = null),
        )
        // Precondition: this is a true deferred intent rather than a Checkout Session.
        assertThat(metadata.integrationMetadata).isInstanceOf(IntegrationMetadata.DeferredIntent::class.java)

        val arguments = createUSBankAccountArguments(metadata)

        assertThat(arguments.verificationMethod).isEqualTo(VerificationMethodParam.Automatic)
    }

    /**
     * Metadata for a paid Checkout Session, whose deferred intent carries the session's
     * payment_method_options as parsed from its server response.
     */
    private fun checkoutSessionMetadata(paymentMethodOptionsJsonString: String?): PaymentMethodMetadata {
        return PaymentMethodMetadataFactory.create(
            stripeIntent = PaymentIntentFixtures.PI_REQUIRES_PAYMENT_METHOD.copy(
                clientSecret = null,
                paymentMethodOptionsJsonString = paymentMethodOptionsJsonString,
            ),
            integrationMetadata = IntegrationMetadata.CheckoutSession(
                instancesKey = "test_key",
                checkoutSessionResponse = CheckoutSessionResponseFactory.create(),
                collectedEmail = null,
            ),
        )
    }

    private fun createUSBankAccountArguments(metadata: PaymentMethodMetadata): USBankAccountFormArguments {
        return USBankAccountFormArgumentsFactory.create(
            paymentMethodMetadata = metadata,
            selectedPaymentMethodCode = PaymentMethod.Type.USBankAccount.code,
            hostedSurface = "test_surface",
            integrationInputs = USBankAccountFormArgumentsFactory.IntegrationInputs(
                isCompleteFlow = true,
                primaryButtonIcon = stateFlowOf(PrimaryButtonIcon.None),
                shippingDetails = null,
                draftPaymentSelection = null,
                autocompleteAddressInteractorFactory = null,
                setAsDefaultMatchesSaveForFutureUse = false,
                termsDisplay = PaymentSheet.TermsDisplay.AUTOMATIC,
                onAnalyticsEvent = {},
                onMandateTextChanged = { _, _ -> },
                onBankAccountReset = {},
                onLinkedBankAccountChanged = {},
                onUpdatePrimaryButtonUIState = { it },
                onUpdatePrimaryButtonState = {},
                onError = {},
                onFormCompleted = {},
            ),
        )
    }
}
