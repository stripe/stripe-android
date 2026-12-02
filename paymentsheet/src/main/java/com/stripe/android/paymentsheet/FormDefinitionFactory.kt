package com.stripe.android.paymentsheet

import androidx.lifecycle.viewModelScope
import com.stripe.android.cards.CardAccountRangeRepository
import com.stripe.android.common.nfcscan.IsNfcScanningAvailable
import com.stripe.android.common.taptoadd.TapToAddHelper
import com.stripe.android.link.LinkConfigurationCoordinator
import com.stripe.android.lpmfoundations.paymentmethod.PaymentMethodMetadata
import com.stripe.android.lpmfoundations.paymentmethod.PaymentMethodUIResolver
import com.stripe.android.lpmfoundations.paymentmethod.UiDefinitionFactory
import com.stripe.android.model.PaymentMethodCode
import com.stripe.android.model.PaymentMethodCreateParams
import com.stripe.android.payments.core.analytics.ErrorReporter
import com.stripe.android.paymentsheet.forms.FormArgumentsFactory
import com.stripe.android.paymentsheet.forms.FormFieldValues
import com.stripe.android.paymentsheet.model.PaymentSelection
import com.stripe.android.paymentsheet.paymentdatacollection.FormArguments
import com.stripe.android.paymentsheet.repositories.PaymentMethodMessagePromotionsHelper
import com.stripe.android.paymentsheet.ui.transformToPaymentMethodCreateParams
import com.stripe.android.paymentsheet.viewmodels.BaseSheetViewModel
import com.stripe.android.ui.core.elements.AutomaticallyLaunchedCardScanFormDataHelper
import com.stripe.android.uicore.elements.AutocompleteAddressInteractor
import com.stripe.android.uicore.elements.FormElement
import kotlinx.coroutines.CoroutineScope

internal interface FormDefinitionFactory {
    fun formElementsForCode(code: PaymentMethodCode): List<FormElement>

    fun createFormArguments(paymentMethodCode: PaymentMethodCode): FormArguments

    fun getPaymentMethodParams(
        formValues: FormFieldValues?,
        selectedPaymentMethodCode: PaymentMethodCode,
    ): PaymentMethodCreateParams?

    fun formTypeForCode(paymentMethodCode: PaymentMethodCode): FormHelper.FormType
}

internal class DefaultFormDefinitionFactory(
    private val coroutineScope: CoroutineScope,
    private val linkInlineHandler: LinkInlineHandler,
    private val cardAccountRangeRepositoryFactory: CardAccountRangeRepository.Factory,
    private val paymentMethodMetadata: PaymentMethodMetadata,
    private val newPaymentSelectionProvider: (PaymentMethodCode) -> NewPaymentOptionSelection?,
    private val linkConfigurationCoordinator: LinkConfigurationCoordinator?,
    private val setAsDefaultMatchesSaveForFutureUse: Boolean,
    private val autocompleteAddressInteractorFactory: AutocompleteAddressInteractor.Factory?,
    private val isLinkUI: Boolean,
    private val automaticallyLaunchedCardScanFormDataHelper: AutomaticallyLaunchedCardScanFormDataHelper?,
    private val tapToAddHelper: TapToAddHelper?,
    private val paymentMethodMessagePromotionsHelper: PaymentMethodMessagePromotionsHelper?,
    private val isNfcScanningAvailable: IsNfcScanningAvailable?,
    private val errorReporter: ErrorReporter?,
) : FormDefinitionFactory {
    private val uiResolver = PaymentMethodUIResolver(paymentMethodMetadata)
    private val formTypes = mutableMapOf<String, FormHelper.FormType>()

    override fun formElementsForCode(code: PaymentMethodCode): List<FormElement> {
        return synchronized(formTypes) {
            createFormElements(code).also { elements ->
                formTypes[code] = uiResolver.formTypeForCode(code) { elements }
            }
        }
    }

    private fun createFormElements(code: PaymentMethodCode): List<FormElement> {
        return uiResolver.formElementsForCode(
            code = code,
            uiDefinitionFactoryArgumentsFactory = createArgumentsFactory(code),
        ) ?: emptyList()
    }

    override fun createFormArguments(paymentMethodCode: PaymentMethodCode): FormArguments {
        return FormArgumentsFactory.create(
            paymentMethodCode = paymentMethodCode,
            metadata = paymentMethodMetadata,
        )
    }

    override fun getPaymentMethodParams(
        formValues: FormFieldValues?,
        selectedPaymentMethodCode: PaymentMethodCode,
    ): PaymentMethodCreateParams? {
        return formValues?.transformToPaymentMethodCreateParams(
            paymentMethodCode = selectedPaymentMethodCode,
            paymentMethodMetadata = paymentMethodMetadata,
        )
    }

    override fun formTypeForCode(paymentMethodCode: PaymentMethodCode): FormHelper.FormType {
        return synchronized(formTypes) {
            formTypes.getOrPut(paymentMethodCode) {
                uiResolver.formTypeForCode(paymentMethodCode) {
                    createFormElements(paymentMethodCode)
                }
            }
        }
    }

    private fun createArgumentsFactory(code: PaymentMethodCode): UiDefinitionFactory.Arguments.Factory {
        val currentSelection = newPaymentSelectionProvider(code)?.takeIf { it.getType() == code }

        return UiDefinitionFactory.Arguments.Factory.Default(
            coroutineScope = coroutineScope,
            cardAccountRangeRepositoryFactory = cardAccountRangeRepositoryFactory,
            linkConfigurationCoordinator = linkConfigurationCoordinator,
            linkInlineHandler = linkInlineHandler,
            onLinkInlineSignupStateChanged = linkInlineHandler::onStateUpdated,
            paymentMethodCreateParams = currentSelection?.getPaymentMethodCreateParams(),
            paymentMethodOptionsParams = currentSelection?.getPaymentMethodOptionParams(),
            paymentMethodExtraParams = currentSelection?.getPaymentMethodExtraParams(),
            initialLinkUserInput = when (val selection = currentSelection?.paymentSelection) {
                is PaymentSelection.New.Card -> selection.linkInput
                else -> null
            },
            previousLinkSignupCheckboxSelection = when (val selection = currentSelection?.paymentSelection) {
                is PaymentSelection.New.Card -> selection.linkInput != null
                else -> null
            },
            setAsDefaultMatchesSaveForFutureUse = setAsDefaultMatchesSaveForFutureUse,
            autocompleteAddressInteractorFactory = autocompleteAddressInteractorFactory,
            isLinkUI = isLinkUI,
            automaticallyLaunchedCardScanFormDataHelper = automaticallyLaunchedCardScanFormDataHelper,
            tapToAddHelper = tapToAddHelper,
            paymentMethodMessagingPromotionsHelper = paymentMethodMessagePromotionsHelper,
            isNfcScanningAvailable = isNfcScanningAvailable,
            errorReporter = errorReporter,
        )
    }

    companion object {
        fun create(
            viewModel: BaseSheetViewModel,
            paymentMethodMetadata: PaymentMethodMetadata,
        ): FormDefinitionFactory {
            val formFactory = PaymentMethodFormFactory(
                linkConfigurationCoordinator = viewModel.linkHandler.linkConfigurationCoordinator,
                cardAccountRangeRepositoryFactory = viewModel.cardAccountRangeRepositoryFactory,
                savedStateHandle = viewModel.savedStateHandle,
                isNfcScanningAvailable = viewModel.isNfcScanningAvailable,
                errorReporter = viewModel.errorReporter,
            )
            return formFactory.createFormDefinitionFactory(
                PaymentMethodFormFactory.FormDefinitionArguments(
                    coroutineScope = viewModel.viewModelScope,
                    linkInlineHandler = LinkInlineHandler.create(),
                    paymentMethodMetadata = paymentMethodMetadata,
                    newPaymentSelectionProvider = { viewModel.newPaymentSelection },
                    setAsDefaultMatchesSaveForFutureUse = viewModel.customerStateHolder.paymentMethods.value.isEmpty(),
                    automaticallyLaunchedCardScanFormDataHelper = null,
                    tapToAddHelper = viewModel.tapToAddHelper,
                    paymentMethodMessagePromotionsHelper = null,
                    autocompleteAddressInteractorFactory = viewModel.autocompleteAddressInteractorFactory,
                )
            )
        }
    }
}
