package com.stripe.android.paymentsheet.verticalmode

import com.stripe.android.lpmfoundations.paymentmethod.PaymentMethodMetadata
import com.stripe.android.lpmfoundations.paymentmethod.PaymentMethodsResolver
import com.stripe.android.paymentsheet.CustomerStateHolder
import com.stripe.android.paymentsheet.DefaultFormDefinitionFactory
import com.stripe.android.paymentsheet.FormHelper
import com.stripe.android.paymentsheet.featuredinstitutions.FeaturedInstitutionsHelper
import com.stripe.android.paymentsheet.model.PaymentSelection
import com.stripe.android.paymentsheet.navigation.PaymentSheetScreen
import com.stripe.android.paymentsheet.repositories.PaymentMethodMessagePromotionsHelper
import com.stripe.android.paymentsheet.viewmodels.BaseSheetViewModel

internal object VerticalModeInitialScreenFactory {
    fun create(
        viewModel: BaseSheetViewModel,
        paymentMethodMetadata: PaymentMethodMetadata,
        customerStateHolder: CustomerStateHolder,
        paymentMethodMessagePromotionsHelper: PaymentMethodMessagePromotionsHelper?,
        featuredInstitutionsHelper: FeaturedInstitutionsHelper?,
    ): List<PaymentSheetScreen> {
        val supportedPaymentMethodTypes = PaymentMethodsResolver.create(paymentMethodMetadata).supportedTypes
        val bankFormInteractor = BankFormInteractor.create(viewModel)

        if (supportedPaymentMethodTypes.size == 1 && customerStateHolder.paymentMethods.value.isEmpty()) {
            paymentMethodMessagePromotionsHelper?.reportPromotionDisplayed(
                supportedPaymentMethodTypes.first(),
                paymentMethodMetadata
            )
            return listOf(
                PaymentSheetScreen.VerticalModeForm(
                    interactor = DefaultVerticalModeFormInteractor.create(
                        selectedPaymentMethodCode = supportedPaymentMethodTypes.first(),
                        viewModel = viewModel,
                        paymentMethodMetadata = paymentMethodMetadata,
                        customerStateHolder = customerStateHolder,
                        bankFormInteractor = bankFormInteractor,
                        paymentMethodMessagePromotionsHelper = paymentMethodMessagePromotionsHelper
                    ),
                    showsWalletHeader = viewModel.walletsState.value?.walletsInHeader == true,
                )
            )
        }

        return buildList {
            val interactor = DefaultPaymentMethodVerticalLayoutInteractor.create(
                viewModel = viewModel,
                paymentMethodMetadata = paymentMethodMetadata,
                customerStateHolder = customerStateHolder,
                bankFormInteractor = bankFormInteractor,
                paymentMethodMessagePromotionsHelper = paymentMethodMessagePromotionsHelper,
                featuredInstitutions = featuredInstitutionsHelper?.featuredInstitutions,
            )
            val verticalModeScreen = PaymentSheetScreen.VerticalMode(interactor = interactor)
            add(verticalModeScreen)

            (viewModel.selection.value as? PaymentSelection.New?)?.let { newPaymentSelection ->
                val paymentMethodCode = newPaymentSelection.paymentMethodCreateParams.typeCode

                val formType = DefaultFormDefinitionFactory.create(
                    viewModel = viewModel,
                    paymentMethodMetadata = paymentMethodMetadata
                ).formTypeForCode(paymentMethodCode)

                if (formType == FormHelper.FormType.UserInteractionRequired) {
                    add(
                        PaymentSheetScreen.VerticalModeForm(
                            interactor = DefaultVerticalModeFormInteractor.create(
                                selectedPaymentMethodCode = paymentMethodCode,
                                viewModel = viewModel,
                                paymentMethodMetadata = paymentMethodMetadata,
                                customerStateHolder = customerStateHolder,
                                bankFormInteractor = bankFormInteractor,
                                paymentMethodMessagePromotionsHelper = paymentMethodMessagePromotionsHelper
                            ),
                        )
                    )
                }
            }
        }
    }
}
