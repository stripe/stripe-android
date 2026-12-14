package com.stripe.android.paymentelement.embedded.content

import androidx.lifecycle.SavedStateHandle
import com.stripe.android.core.injection.ViewModelScope
import com.stripe.android.link.account.LinkAccountHolder
import com.stripe.android.lpmfoundations.paymentmethod.PaymentMethodMetadata
import com.stripe.android.paymentelement.EmbeddedPaymentElement
import com.stripe.android.paymentelement.confirmation.ConfirmationHandler
import com.stripe.android.paymentelement.embedded.EmbeddedFormHelperFactory
import com.stripe.android.paymentelement.embedded.EmbeddedSelectionHolder
import com.stripe.android.paymentelement.embedded.linkinline.EmbeddedLinkInlineList
import com.stripe.android.paymentsheet.CustomerStateHolder
import com.stripe.android.paymentsheet.FormHelper.FormType
import com.stripe.android.paymentsheet.analytics.EventReporter
import com.stripe.android.paymentsheet.featuredinstitutions.FeaturedInstitutionsHelper
import com.stripe.android.paymentsheet.repositories.PaymentMethodMessagePromotionsHelper
import com.stripe.android.paymentsheet.state.SavedPaymentMethodSelectionState
import com.stripe.android.paymentsheet.state.WalletsState
import com.stripe.android.paymentsheet.utils.childScope
import com.stripe.android.paymentsheet.verticalmode.DefaultPaymentMethodVerticalLayoutInteractor
import com.stripe.android.paymentsheet.verticalmode.PaymentMethodIncentiveInteractor
import com.stripe.android.paymentsheet.verticalmode.PaymentMethodVerticalLayoutInteractor
import com.stripe.android.paymentsheet.verticalmode.VerticalPaymentSelectionHandler
import com.stripe.android.uicore.utils.combineAsStateFlow
import com.stripe.android.uicore.utils.stateFlowOf
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.StateFlow
import javax.inject.Inject

internal fun interface EmbeddedPaymentMethodVerticalLayoutInteractorFactory {
    fun create(
        paymentMethodMetadata: PaymentMethodMetadata,
        configuration: EmbeddedPaymentElement.Configuration,
        walletsState: StateFlow<WalletsState?>,
        isImmediateAction: Boolean,
        embeddedViewDisplaysMandateText: Boolean,
    ): PaymentMethodVerticalLayoutInteractor
}

internal class DefaultEmbeddedPaymentMethodVerticalLayoutInteractorFactory @Inject constructor(
    private val savedStateHandle: SavedStateHandle,
    private val eventReporter: EventReporter,
    private val embeddedFormHelperFactory: EmbeddedFormHelperFactory,
    private val confirmationHandler: ConfirmationHandler,
    private val selectionHolder: EmbeddedSelectionHolder,
    private val customerStateHolder: CustomerStateHolder,
    private val paymentMethodMessagePromotionsHelper: PaymentMethodMessagePromotionsHelper,
    private val featuredInstitutionsHelper: FeaturedInstitutionsHelper,
    private val verticalPaymentSelectionHandler: VerticalPaymentSelectionHandler,
    @ViewModelScope private val coroutineScope: CoroutineScope,
    private val sheetStateHolder: SheetStateHolder,
    private val savedPaymentMethodMutatorFactory: EmbeddedContentSavedPaymentMethodMutatorFactory,
    private val linkAccountHolder: LinkAccountHolder,
    @EmbeddedHostProcessing private val hostProcessing: StateFlow<Boolean>,
    private val savedPaymentMethodSelectionState: StateFlow<@JvmSuppressWildcards SavedPaymentMethodSelectionState>,
) : EmbeddedPaymentMethodVerticalLayoutInteractorFactory {

    @Suppress("LongMethod")
    override fun create(
        paymentMethodMetadata: PaymentMethodMetadata,
        configuration: EmbeddedPaymentElement.Configuration,
        walletsState: StateFlow<WalletsState?>,
        isImmediateAction: Boolean,
        embeddedViewDisplaysMandateText: Boolean,
    ): PaymentMethodVerticalLayoutInteractor {
        val interactorScope = coroutineScope.childScope(Dispatchers.Default)
        val formHelperScope = interactorScope.childScope(Dispatchers.Main)
        val paymentMethodIncentiveInteractor = PaymentMethodIncentiveInteractor(
            incentive = paymentMethodMetadata.paymentMethodIncentive,
        )
        val formHelper = embeddedFormHelperFactory.createForVerticalLayout(
            coroutineScope = formHelperScope,
            paymentMethodMetadata = paymentMethodMetadata,
            eventReporter = eventReporter,
            selectionUpdater = {
                selectionHolder.setSelection(it)
                verticalPaymentSelectionHandler.onSelectionComplete()
            },
            paymentMethodMessagePromotionsHelper = paymentMethodMessagePromotionsHelper,
        )
        val savedPaymentMethodMutator = savedPaymentMethodMutatorFactory.create(
            paymentMethodMetadata = paymentMethodMetadata,
            configuration = configuration,
        )

        return DefaultPaymentMethodVerticalLayoutInteractor(
            savedStateHandle = savedStateHandle,
            paymentMethodMetadata = paymentMethodMetadata,
            processing = combineAsStateFlow(
                hostProcessing,
                confirmationHandler.state,
            ) { isHostProcessing, confirmationState ->
                isHostProcessing || confirmationState is ConfirmationHandler.State.Confirming
            },
            savedPaymentMethodSelectionState = savedPaymentMethodSelectionState,
            temporarySelection = selectionHolder.temporarySelection,
            selection = selectionHolder.selection,
            paymentMethodIncentiveInteractor = paymentMethodIncentiveInteractor,
            formTypeForCode = { code ->
                formHelper.formTypeForCode(code)
            },
            onFormFieldValuesChanged = formHelper::onFormFieldValuesChanged,
            transitionToManageScreen = {
                sheetStateHolder.sheetLauncher?.launchManage(
                    paymentMethodMetadata = paymentMethodMetadata,
                    customerState = requireNotNull(customerStateHolder.customer.value),
                    selection = selectionHolder.selection.value,
                    configuration = configuration,
                )
            },
            transitionToFormScreen = { code ->
                sheetStateHolder.sheetLauncher?.launchForm(
                    code = code,
                    paymentMethodMetadata = paymentMethodMetadata,
                    configuration = configuration,
                    customerState = customerStateHolder.customer.value,
                    promotion = paymentMethodMessagePromotionsHelper.getPromotionIfAvailableForCode(
                        code = code,
                        metadata = paymentMethodMetadata
                    )
                )
            },
            paymentMethods = customerStateHolder.paymentMethods,
            mostRecentlySelectedSavedPaymentMethod = customerStateHolder.mostRecentlySelectedSavedPaymentMethod,
            canRemove = customerStateHolder.canRemove,
            canUpdateCardExpiryAndBillingDetails = customerStateHolder.canUpdateCardExpiryAndBillingDetails,
            canChangeCbc = customerStateHolder.canChangeCbc,
            walletsState = walletsState,
            updateSelection = { updatedSelection ->
                selectionHolder.setSelection(updatedSelection)
            },
            verticalPaymentSelectionHandler = verticalPaymentSelectionHandler,
            isCurrentScreen = stateFlowOf(true),
            reportPaymentMethodTypeSelected = eventReporter::onSelectPaymentMethod,
            reportFormShown = eventReporter::onPaymentMethodFormShown,
            onUpdatePaymentMethod = savedPaymentMethodMutator::updatePaymentMethod,
            shouldUpdateVerticalModeSelection = { paymentMethodCode ->
                val isConfirmFlow = configuration.formSheetAction ==
                    EmbeddedPaymentElement.FormSheetAction.Confirm
                if (isConfirmFlow) {
                    val requiresFormScreen = paymentMethodCode != null &&
                        formHelper.formTypeForCode(paymentMethodCode) == FormType.UserInteractionRequired
                    !requiresFormScreen
                } else {
                    true
                }
            },
            displaysMandatesInFormScreen = isImmediateAction && embeddedViewDisplaysMandateText,
            onInitiallyDisplayedPaymentMethodVisibilitySnapshot = { visiblePaymentMethods, hiddenPaymentMethods ->
                eventReporter.onInitiallyDisplayedPaymentMethodVisibilitySnapshot(
                    visiblePaymentMethods = visiblePaymentMethods,
                    hiddenPaymentMethods = hiddenPaymentMethods,
                    walletsState = walletsState.value,
                    isVerticalLayout = true,
                )
            },
            // Embedded renders mandate text through its own path, not the mandate-above-button handler.
            updateMandateText = null,
            linkAccount = linkAccountHolder.linkAccountInfo,
            linkInlineList = EmbeddedLinkInlineList.Disabled,
            coroutineScope = interactorScope,
            paymentMethodMessagePromotionsHelper = paymentMethodMessagePromotionsHelper,
            featuredInstitutions = featuredInstitutionsHelper.featuredInstitutions,
        )
    }
}
