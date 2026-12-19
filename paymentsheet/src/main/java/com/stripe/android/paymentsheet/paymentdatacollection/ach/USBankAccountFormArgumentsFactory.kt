package com.stripe.android.paymentsheet.paymentdatacollection.ach

import com.stripe.android.core.strings.ResolvableString
import com.stripe.android.lpmfoundations.isSaveForFutureUseValueChangeable
import com.stripe.android.lpmfoundations.paymentmethod.IS_PAYMENT_METHOD_SET_AS_DEFAULT_ENABLED_DEFAULT_VALUE
import com.stripe.android.lpmfoundations.paymentmethod.IntegrationMetadata
import com.stripe.android.lpmfoundations.paymentmethod.PaymentMethodMetadata
import com.stripe.android.model.PaymentIntent
import com.stripe.android.model.PaymentMethod
import com.stripe.android.model.PaymentMethodCode
import com.stripe.android.model.VerificationMethodParam
import com.stripe.android.paymentsheet.PaymentSheet
import com.stripe.android.paymentsheet.addresselement.AddressDetails
import com.stripe.android.paymentsheet.model.PaymentSelection
import com.stripe.android.paymentsheet.ui.PrimaryButton
import com.stripe.android.paymentsheet.ui.PrimaryButtonIcon
import com.stripe.android.uicore.elements.AutocompleteAddressInteractor
import kotlinx.coroutines.flow.StateFlow

internal object USBankAccountFormArgumentsFactory {
    data class IntegrationInputs(
        val isCompleteFlow: Boolean,
        val primaryButtonIcon: StateFlow<PrimaryButtonIcon>,
        val shippingDetails: AddressDetails?,
        val draftPaymentSelection: PaymentSelection?,
        val autocompleteAddressInteractorFactory: AutocompleteAddressInteractor.Factory?,
        val setAsDefaultMatchesSaveForFutureUse: Boolean,
        val termsDisplay: PaymentSheet.TermsDisplay,
        val onAnalyticsEvent: (USBankAccountFormViewModel.AnalyticsEvent) -> Unit,
        val onMandateTextChanged: (mandate: ResolvableString?, showAbove: Boolean) -> Unit,
        val onBankAccountReset: () -> Unit,
        val onLinkedBankAccountChanged: (PaymentSelection.New.USBankAccount?) -> Unit,
        val onUpdatePrimaryButtonUIState: ((PrimaryButton.UIState?) -> PrimaryButton.UIState?) -> Unit,
        val onUpdatePrimaryButtonState: (PrimaryButton.State) -> Unit,
        val onError: (ResolvableString?) -> Unit,
        val onFormCompleted: () -> Unit,
    )

    fun create(
        paymentMethodMetadata: PaymentMethodMetadata,
        selectedPaymentMethodCode: PaymentMethodCode,
        hostedSurface: String,
        integrationInputs: IntegrationInputs,
    ): USBankAccountFormArguments {
        val isSaveForFutureUseValueChangeable = isSaveForFutureUseValueChangeable(
            code = selectedPaymentMethodCode,
            metadata = paymentMethodMetadata,
        )
        val instantDebits = selectedPaymentMethodCode == PaymentMethod.Type.Link.code
        val stripeIntent = paymentMethodMetadata.stripeIntent

        // The verification method to send when collecting for a deferred intent. The server applies
        // the client-sent value directly, so it has to be resolved correctly here.
        val verificationMethod = if (paymentMethodMetadata.integrationMetadata is IntegrationMetadata.CheckoutSession) {
            // A Checkout Session sends exactly the server's value, with no client-side default. When
            // the server omits it, so does the client, and the server applies its own default.
            val usBankAccountOptions = stripeIntent.getPaymentMethodOptions()[PaymentMethod.Type.USBankAccount.code]
            val verificationMethodValue = (usBankAccountOptions as? Map<*, *>)?.get("verification_method") as? String
            VerificationMethodParam.entries.firstOrNull { it.value == verificationMethodValue }
        } else {
            // A true deferred intent has no API for choosing a verification method, so it's always
            // automatic. Intents with a client secret ignore this value.
            VerificationMethodParam.Automatic
        }

        return USBankAccountFormArguments(
            showCheckbox = isSaveForFutureUseValueChangeable && instantDebits.not(),
            hostedSurface = hostedSurface,
            themeMode = paymentMethodMetadata.appearance.themeMode,
            instantDebits = instantDebits,
            requiresBillingAddressForAutomaticTax = paymentMethodMetadata.requiresBillingAddressForAutomaticTax,
            linkMode = paymentMethodMetadata.linkMode,
            onBehalfOf = paymentMethodMetadata.onBehalfOf,
            isCompleteFlow = integrationInputs.isCompleteFlow,
            primaryButtonIcon = integrationInputs.primaryButtonIcon,
            isPaymentFlow = stripeIntent is PaymentIntent,
            stripeIntentId = stripeIntent.id,
            clientSecret = stripeIntent.clientSecret,
            verificationMethod = verificationMethod,
            shippingDetails = integrationInputs.shippingDetails,
            draftPaymentSelection = integrationInputs.draftPaymentSelection,
            autocompleteAddressInteractorFactory = integrationInputs.autocompleteAddressInteractorFactory,
            onAnalyticsEvent = integrationInputs.onAnalyticsEvent,
            onMandateTextChanged = integrationInputs.onMandateTextChanged,
            onBankAccountReset = integrationInputs.onBankAccountReset,
            onLinkedBankAccountChanged = integrationInputs.onLinkedBankAccountChanged,
            onUpdatePrimaryButtonUIState = integrationInputs.onUpdatePrimaryButtonUIState,
            onUpdatePrimaryButtonState = integrationInputs.onUpdatePrimaryButtonState,
            onError = integrationInputs.onError,
            onFormCompleted = integrationInputs.onFormCompleted,
            incentive = paymentMethodMetadata.paymentMethodIncentive,
            setAsDefaultPaymentMethodEnabled =
                paymentMethodMetadata.customerMetadata?.isPaymentMethodSetAsDefaultEnabled
                    ?: IS_PAYMENT_METHOD_SET_AS_DEFAULT_ENABLED_DEFAULT_VALUE,
            financialConnectionsAvailability = paymentMethodMetadata.financialConnectionsAvailability,
            setAsDefaultMatchesSaveForFutureUse = integrationInputs.setAsDefaultMatchesSaveForFutureUse,
            termsDisplay = integrationInputs.termsDisplay,
            sellerBusinessName = paymentMethodMetadata.sellerBusinessName,
            forceSetupFutureUseBehavior = paymentMethodMetadata.forceSetupFutureUseBehaviorAndNewMandate,
            clientAttributionMetadata = paymentMethodMetadata.clientAttributionMetadata,
            apiConfiguration = paymentMethodMetadata.apiConfiguration,
        )
    }
}
