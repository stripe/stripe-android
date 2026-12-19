package com.stripe.android.paymentsheet.paymentdatacollection.ach

import com.google.common.truth.Truth.assertThat
import com.google.testing.junit.testparameterinjector.TestParameter
import com.google.testing.junit.testparameterinjector.TestParameterInjector
import com.stripe.android.lpmfoundations.paymentmethod.PaymentMethodMetadataFactory
import com.stripe.android.model.LinkMode
import com.stripe.android.model.PaymentMethod
import com.stripe.android.paymentsheet.PaymentSheet
import com.stripe.android.paymentsheet.ui.PrimaryButtonIcon
import com.stripe.android.paymentsheet.verticalmode.BankFormInteractor
import com.stripe.android.paymentsheet.verticalmode.PaymentMethodIncentiveInteractor
import com.stripe.android.uicore.utils.stateFlowOf
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(TestParameterInjector::class)
internal class EmbeddedBankFormArgumentsTest {
    @Test
    fun `bank terms use the selected payment method preference`(
        @TestParameter(value = ["USBankAccount", "Link"]) selectedType: PaymentMethod.Type,
        @TestParameter linkMode: LinkMode,
        @TestParameter bankPreference: PaymentSheet.TermsDisplay,
        @TestParameter linkPreference: PaymentSheet.TermsDisplay,
    ) {
        val metadata = PaymentMethodMetadataFactory.create(
            linkMode = linkMode,
            termsDisplay = mapOf(
                PaymentMethod.Type.USBankAccount to bankPreference,
                PaymentMethod.Type.Link to linkPreference,
            ),
        )

        val arguments = USBankAccountFormArguments.createForEmbedded(
            paymentMethodMetadata = metadata,
            selectedPaymentMethodCode = selectedType.code,
            hostedSurface = "test_surface",
            isCompleteFlow = false,
            primaryButtonIcon = stateFlowOf(PrimaryButtonIcon.None),
            draftPaymentSelection = null,
            bankFormInteractor = BankFormInteractor(
                onBankAccountReset = {},
                updateSelection = {},
                paymentMethodIncentiveInteractor = PaymentMethodIncentiveInteractor(incentive = null),
            ),
            hasSavedPaymentMethods = false,
            autocompleteAddressInteractorFactory = null,
            onMandateTextChanged = { _, _ -> },
            onAnalyticsEvent = {},
            onUpdatePrimaryButtonUIState = {},
            onError = {},
            onFormCompleted = {},
        )

        assertThat(arguments.termsDisplay).isEqualTo(
            if (selectedType == PaymentMethod.Type.USBankAccount) bankPreference else linkPreference
        )
    }
}
