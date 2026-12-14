package com.stripe.android.paymentsheet.ui

import com.stripe.android.link.TestFactory
import com.stripe.android.lpmfoundations.paymentmethod.PaymentMethodMetadata
import com.stripe.android.lpmfoundations.paymentmethod.PaymentMethodMetadataFactory
import com.stripe.android.lpmfoundations.paymentmethod.PaymentMethodUIResolver
import com.stripe.android.lpmfoundations.paymentmethod.PaymentMethodsResolver
import com.stripe.android.lpmfoundations.paymentmethod.UiDefinitionFactory
import com.stripe.android.model.PaymentMethodCode
import com.stripe.android.model.PaymentMethodCreateParams
import com.stripe.android.model.PaymentMethodExtraParams
import com.stripe.android.paymentsheet.ViewActionRecorder
import com.stripe.android.paymentsheet.forms.FormArgumentsFactory
import com.stripe.android.paymentsheet.state.LinkState
import com.stripe.android.uicore.utils.stateFlowOf
import com.stripe.android.utils.NullCardAccountRangeRepositoryFactory
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.StateFlow
import org.mockito.kotlin.mock

internal class FakeAddPaymentMethodInteractor(
    initialState: AddPaymentMethodInteractor.State,
    private val viewActionRecorder: ViewActionRecorder<AddPaymentMethodInteractor.ViewAction> = ViewActionRecorder(),
) : AddPaymentMethodInteractor {
    override val state: StateFlow<AddPaymentMethodInteractor.State> = stateFlowOf(initialState)

    override fun handleViewAction(viewAction: AddPaymentMethodInteractor.ViewAction) {
        viewActionRecorder.record(viewAction)
    }

    override fun close() {
        // Do nothing.
    }

    companion object {
        fun createState(
            metadata: PaymentMethodMetadata = PaymentMethodMetadataFactory.create(
                linkState = LinkState(
                    configuration = TestFactory.LINK_CONFIGURATION_WITH_INSTANT_DEBITS_ONBOARDING,
                    loginState = LinkState.LoginState.LoggedOut,
                    signupMode = null,
                ),
                isInstantDebitsOnboardingEnabled = true,
            ),
            paymentMethodCode: PaymentMethodCode = PaymentMethodsResolver.create(metadata).supportedTypes.first(),
            isValidating: Boolean = false,
            previousPaymentMethodCreateParams: PaymentMethodCreateParams? = null,
            previousPaymentMethodExtraParams: PaymentMethodExtraParams? = null,
            coroutineScope: CoroutineScope = CoroutineScope(Dispatchers.Unconfined),
        ): AddPaymentMethodInteractor.State {
            val formArguments = FormArgumentsFactory.create(
                paymentMethodCode = paymentMethodCode,
                metadata = metadata,
            )
            val uiDefinitionArgumentsFactory = UiDefinitionFactory.Arguments.Factory.Default(
                coroutineScope = coroutineScope,
                cardAccountRangeRepositoryFactory = NullCardAccountRangeRepositoryFactory,
                linkConfigurationCoordinator = null,
                onLinkInlineSignupStateChanged = { throw AssertionError("Not expected") },
                autocompleteAddressInteractorFactory = null,
                linkInlineHandler = null,
                paymentMethodCreateParams = previousPaymentMethodCreateParams,
                paymentMethodExtraParams = previousPaymentMethodExtraParams,
            )

            return AddPaymentMethodInteractor.State(
                selectedPaymentMethodCode = paymentMethodCode,
                supportedPaymentMethods = PaymentMethodUIResolver(metadata).sortedSupportedPaymentMethods(),
                arguments = formArguments,
                formElements = PaymentMethodUIResolver(metadata).formElementsForCode(
                    code = paymentMethodCode,
                    uiDefinitionFactoryArgumentsFactory = uiDefinitionArgumentsFactory,
                ) ?: emptyList(),
                paymentSelection = null,
                processing = false,
                usBankAccountFormArguments = mock(),
                validating = isValidating,
                incentive = null,
            )
        }
    }
}
