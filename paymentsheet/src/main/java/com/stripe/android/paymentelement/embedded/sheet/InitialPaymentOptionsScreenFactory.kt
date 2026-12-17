package com.stripe.android.paymentelement.embedded.sheet

import androidx.annotation.VisibleForTesting
import androidx.lifecycle.SavedStateHandle
import com.stripe.android.core.injection.ViewModelScope
import com.stripe.android.link.account.LinkAccountHolder
import com.stripe.android.lpmfoundations.paymentmethod.PaymentMethodMetadata
import com.stripe.android.lpmfoundations.paymentmethod.PaymentMethodOrientation
import com.stripe.android.lpmfoundations.paymentmethod.PaymentMethodsResolver
import com.stripe.android.lpmfoundations.paymentmethod.displayNameForCode
import com.stripe.android.lpmfoundations.paymentmethod.paymentMethodOrientation
import com.stripe.android.paymentelement.embedded.EmbeddedFormHelperFactory
import com.stripe.android.paymentelement.embedded.EmbeddedLaunchMode
import com.stripe.android.paymentelement.embedded.EmbeddedSelectionHolder
import com.stripe.android.paymentelement.embedded.SheetAttempt
import com.stripe.android.paymentelement.embedded.form.OnClickOverrideDelegate
import com.stripe.android.paymentelement.embedded.linkinline.EmbeddedLinkInlineList
import com.stripe.android.paymentelement.embedded.manage.EmbeddedManageScreenInteractorFactory
import com.stripe.android.paymentelement.embedded.manage.EmbeddedUpdateScreenInteractorFactory
import com.stripe.android.paymentsheet.CustomerStateHolder
import com.stripe.android.paymentsheet.DisplayableSavedPaymentMethod
import com.stripe.android.paymentsheet.FormHelper
import com.stripe.android.paymentsheet.FormHelper.FormType
import com.stripe.android.paymentsheet.PaymentOptionsItem
import com.stripe.android.paymentsheet.SavedPaymentMethodMutator
import com.stripe.android.paymentsheet.analytics.EventReporter
import com.stripe.android.paymentsheet.model.MandateText
import com.stripe.android.paymentsheet.model.PaymentSelection
import com.stripe.android.paymentsheet.model.mandateTextFromPaymentMethodMetadata
import com.stripe.android.paymentsheet.model.paymentMethodType
import com.stripe.android.paymentsheet.repositories.PaymentMethodMessagePromotionsHelper
import com.stripe.android.paymentsheet.state.SavedPaymentMethodSelectionState
import com.stripe.android.paymentsheet.state.WalletLocation
import com.stripe.android.paymentsheet.ui.DefaultSelectSavedPaymentMethodsInteractor
import com.stripe.android.paymentsheet.ui.SelectSavedPaymentMethodsInteractor
import com.stripe.android.paymentsheet.utils.childScope
import com.stripe.android.paymentsheet.verticalmode.DefaultPaymentMethodVerticalLayoutInteractor
import com.stripe.android.paymentsheet.verticalmode.ImmediateVerticalPaymentSelectionHandler
import com.stripe.android.paymentsheet.verticalmode.PaymentMethodIncentiveInteractor
import com.stripe.android.paymentsheet.verticalmode.PaymentMethodVerticalLayoutInteractor
import com.stripe.android.uicore.utils.combineAsStateFlow
import com.stripe.android.uicore.utils.mapAsStateFlow
import com.stripe.android.uicore.utils.stateFlowOf
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.stateIn
import javax.inject.Inject
import javax.inject.Provider

internal class InitialPaymentOptionsScreenFactory @Inject constructor(
    private val savedStateHandle: SavedStateHandle,
    private val launchMode: EmbeddedLaunchMode,
    private val paymentMethodMetadata: PaymentMethodMetadata,
    private val customerStateHolder: CustomerStateHolder,
    private val selectionHolder: EmbeddedSelectionHolder,
    private val eventReporter: EventReporter,
    private val embeddedNavigatorProvider: Provider<EmbeddedNavigator>,
    private val embeddedFormHelperFactory: EmbeddedFormHelperFactory,
    @ViewModelScope private val viewModelScope: CoroutineScope,
    private val manageInteractorFactory: EmbeddedManageScreenInteractorFactory,
    private val updateScreenInteractorFactory: EmbeddedUpdateScreenInteractorFactory,
    private val paymentMethodMessagePromotionsHelper: PaymentMethodMessagePromotionsHelper,
    private val sheetActivityStateHolder: SheetActivityStateHolder,
    private val formScreenFactory: EmbeddedFormScreenFactory,
    private val addPaymentMethodInteractorFactory: EmbeddedAddPaymentMethodInteractorFactory,
    private val sheetSubmitter: SheetSubmitter,
    private val savedRowTapHandler: SavedRowTapHandler,
    private val onClickOverrideDelegate: OnClickOverrideDelegate,
    private val savedPaymentMethodMutator: SavedPaymentMethodMutator,
    private val walletsInteractor: PaymentOptionsWalletsInteractor,
    private val linkAccountHolder: LinkAccountHolder,
) {
    fun createInitialScreen(allowDirectForm: Boolean = true): List<EmbeddedNavigator.Screen> {
        return when (paymentMethodMetadata.paymentMethodOrientation()) {
            PaymentMethodOrientation.Vertical -> createVerticalInitialScreens(allowDirectForm)
            PaymentMethodOrientation.Horizontal -> createHorizontalInitialScreens()
        }
    }

    private fun createVerticalInitialScreens(allowDirectForm: Boolean): List<EmbeddedNavigator.Screen> {
        val canOpenDirectForm = launchMode is EmbeddedLaunchMode.PaymentOptions ||
            selectionHolder.selection.value == null
        if (allowDirectForm && walletsInteractor.canShowDirectForm && canOpenDirectForm) {
            val paymentMethodCode = PaymentMethodsResolver.create(paymentMethodMetadata).supportedTypes.single()
            return listOf(formScreenFactory.createFormScreen(paymentMethodCode))
        }

        val coroutineScope = viewModelScope.childScope(Dispatchers.Default)
        val formHelperScope = coroutineScope.childScope(Dispatchers.Main)
        val formHelper = createFormHelper(formHelperScope)
        val paymentOptionsScreen = EmbeddedNavigator.Screen.VerticalPaymentOptions(
            interactor = createInteractor(formHelper, coroutineScope),
            sheetActivityState = sheetActivityStateHolder.state,
            onContinueClick = ::onContinueClick,
            onPrimaryButtonDisabledClick = sheetActivityStateHolder::onPrimaryButtonDisabledClick,
            onProcessingCompleted = ::onProcessingCompleted,
        )
        return buildList {
            add(paymentOptionsScreen)
            // When a new payment method requiring a form is already selected, open directly on that
            // form with the payment options list underneath, so back returns to the list.
            val selection = selectionHolder.selection.value
            if (selection is PaymentSelection.New &&
                formHelper.formTypeForCode(selection.paymentMethodType) == FormType.UserInteractionRequired
            ) {
                add(formScreenFactory.createFormScreen(selection.paymentMethodType))
            }
        }
    }

    private fun createHorizontalInitialScreens(): List<EmbeddedNavigator.Screen> {
        val hasSavedPaymentMethods = customerStateHolder.paymentMethods.value.isNotEmpty()
        if (!hasSavedPaymentMethods &&
            (!paymentMethodMetadata.isGooglePayReady || walletsInteractor.showsGooglePayInHeader)
        ) {
            return listOf(createHorizontalScreen())
        }

        return buildList {
            add(createHorizontalSavedPaymentMethodsScreen())
            when (selectionHolder.selection.value) {
                is PaymentSelection.New,
                is PaymentSelection.CustomPaymentMethod,
                is PaymentSelection.ExternalPaymentMethod -> add(createHorizontalScreen())
                else -> Unit
            }
        }
    }

    private fun createHorizontalScreen(): EmbeddedNavigator.Screen {
        return EmbeddedNavigator.Screen.HorizontalPaymentOptions(
            interactor = addPaymentMethodInteractorFactory.create(),
            sheetActivityState = sheetActivityStateHolder.state,
            onContinueClick = ::onContinueClick,
            onPrimaryButtonDisabledClick = sheetActivityStateHolder::onPrimaryButtonDisabledClick,
            onProcessingCompleted = ::onProcessingCompleted,
        )
    }

    private fun createHorizontalSavedPaymentMethodsScreen(): EmbeddedNavigator.Screen {
        return EmbeddedNavigator.Screen.HorizontalSavedPaymentOptions(
            interactor = createSavedPaymentMethodsInteractor(),
            sheetActivityState = sheetActivityStateHolder.state,
            mandateText = selectionHolder.selection.mapAsStateFlow(::savedPaymentMethodsMandateText),
            isContinueButtonVisible = selectionHolder.selection.mapAsStateFlow { selection ->
                sheetActivityStateHolder.isPrimaryButtonVisible(selection)
            },
            onContinueClick = ::onContinueClick,
            onPrimaryButtonDisabledClick = sheetActivityStateHolder::onPrimaryButtonDisabledClick,
            onProcessingCompleted = ::onProcessingCompleted,
        )
    }

    private fun savedPaymentMethodsMandateText(selection: PaymentSelection?): MandateText? {
        val savedSelection = selection as? PaymentSelection.Saved ?: return null
        val text = savedSelection.mandateTextFromPaymentMethodMetadata(paymentMethodMetadata) ?: return null
        return MandateText(
            text = text,
            showAbovePrimaryButton = savedSelection.showMandateAbovePrimaryButton,
        )
    }

    private fun createSavedPaymentMethodsInteractor(): SelectSavedPaymentMethodsInteractor {
        val linkAccount = linkAccountHolder.linkAccountInfo.value.account
        return DefaultSelectSavedPaymentMethodsInteractor(
            paymentOptionsItems = combineAsStateFlow(
                savedPaymentMethodMutator.paymentOptionsItems,
                walletsInteractor.walletsState,
            ) { items, walletsState ->
                items.filter { item ->
                    when (item) {
                        is PaymentOptionsItem.GooglePay -> walletsState?.googlePay(WalletLocation.INLINE) != null
                        is PaymentOptionsItem.Link -> walletsState?.link(WalletLocation.INLINE) != null
                        else -> true
                    }
                }
            },
            editing = savedPaymentMethodMutator.editing,
            canEdit = savedPaymentMethodMutator.canEdit,
            canRemove = customerStateHolder.canRemove,
            toggleEdit = savedPaymentMethodMutator::toggleEditing,
            isProcessing = sheetActivityStateHolder.state.mapAsStateFlow { it.isProcessing },
            isCurrentScreen = isCurrentScreen<EmbeddedNavigator.Screen.HorizontalSavedPaymentOptions>(),
            currentSelection = selectionHolder.selection,
            mostRecentlySelectedSavedPaymentMethod = customerStateHolder.mostRecentlySelectedSavedPaymentMethod,
            onAddCardPressed = {
                embeddedNavigatorProvider.get().performAction(
                    EmbeddedNavigator.Action.GoToScreen(
                        createHorizontalScreen()
                    )
                )
            },
            onUpdatePaymentMethod = ::navigateToUpdateScreen,
            updateSelection = ::onSavedPaymentMethodsSelectionUpdated,
            linkBrand = paymentMethodMetadata.effectiveLinkBrand(linkAccount),
        )
    }

    private fun onSavedPaymentMethodsSelectionUpdated(selection: PaymentSelection?, isUserInput: Boolean) {
        savedRowTapHandler.select(selection, isUserInput)
    }

    @VisibleForTesting(otherwise = VisibleForTesting.PRIVATE)
    internal fun onContinueClick() {
        val onClickOverride = onClickOverrideDelegate.onClickOverride
        if (onClickOverride != null) {
            onClickOverride()
            return
        }
        sheetSubmitter.submit(selectionHolder.selection.value, SheetAttempt.Origin.PrimaryButton)
    }

    @VisibleForTesting(otherwise = VisibleForTesting.PRIVATE)
    internal fun onProcessingCompleted() {
        sheetActivityStateHolder.setResult(
            successfulConfirmationResult(
                embeddedSelectionHolder = selectionHolder,
                customerStateHolder = customerStateHolder,
                linkAccountHolder = linkAccountHolder,
                launchMode = launchMode,
            )
        )
    }

    private fun createFormHelper(coroutineScope: CoroutineScope): FormHelper {
        return embeddedFormHelperFactory.createForVerticalLayout(
            coroutineScope = coroutineScope,
            paymentMethodMetadata = paymentMethodMetadata,
            eventReporter = eventReporter,
            selectionUpdater = { selectionHolder.setSelection(it) },
            paymentMethodMessagePromotionsHelper = paymentMethodMessagePromotionsHelper,
        )
    }

    @Suppress("LongMethod")
    private fun createInteractor(
        formHelper: FormHelper,
        coroutineScope: CoroutineScope,
    ): PaymentMethodVerticalLayoutInteractor {
        return DefaultPaymentMethodVerticalLayoutInteractor(
            savedStateHandle = savedStateHandle,
            paymentMethodMetadata = paymentMethodMetadata,
            processing = sheetActivityStateHolder.state.mapAsStateFlow { it.isProcessing },
            savedPaymentMethodSelectionState = stateFlowOf(SavedPaymentMethodSelectionState.Idle),
            temporarySelection = stateFlowOf(null),
            selection = selectionHolder.selection,
            paymentMethodIncentiveInteractor = PaymentMethodIncentiveInteractor(
                incentive = paymentMethodMetadata.paymentMethodIncentive,
            ),
            formTypeForCode = { code -> formHelper.formTypeForCode(code) },
            onFormFieldValuesChanged = formHelper::onFormFieldValuesChanged,
            transitionToManageScreen = ::navigateToManageScreen,
            transitionToFormScreen = { code ->
                val formScreen = formScreenFactory.createFormScreen(code)
                embeddedNavigatorProvider.get().performAction(EmbeddedNavigator.Action.GoToScreen(formScreen))
            },
            paymentMethods = customerStateHolder.paymentMethods,
            mostRecentlySelectedSavedPaymentMethod = customerStateHolder.mostRecentlySelectedSavedPaymentMethod,
            canRemove = customerStateHolder.canRemove,
            canUpdateCardExpiryAndBillingDetails = customerStateHolder.canUpdateCardExpiryAndBillingDetails,
            canChangeCbc = customerStateHolder.canChangeCbc,
            walletsState = walletsInteractor.walletsState,
            updateSelection = { updatedSelection ->
                selectionHolder.setSelection(updatedSelection)
            },
            verticalPaymentSelectionHandler = ImmediateVerticalPaymentSelectionHandler(
                updateSelection = { selection, _ -> selectionHolder.setSelection(selection) },
                completionAction = null,
            ),
            isCurrentScreen = isCurrentScreen<EmbeddedNavigator.Screen.VerticalPaymentOptions>(),
            reportPaymentMethodTypeSelected = eventReporter::onSelectPaymentMethod,
            reportFormShown = eventReporter::onPaymentMethodFormShown,
            onUpdatePaymentMethod = { savedPaymentMethod ->
                navigateToUpdateScreen(savedPaymentMethod)
            },
            shouldUpdateVerticalModeSelection = { paymentMethodCode ->
                shouldUpdateSelection(formHelper, paymentMethodCode)
            },
            displaysMandatesInFormScreen = false,
            onInitiallyDisplayedPaymentMethodVisibilitySnapshot = { visiblePaymentMethods, hiddenPaymentMethods ->
                eventReporter.onInitiallyDisplayedPaymentMethodVisibilitySnapshot(
                    visiblePaymentMethods = visiblePaymentMethods,
                    hiddenPaymentMethods = hiddenPaymentMethods,
                    walletsState = null,
                    isVerticalLayout = true,
                )
            },
            // Embedded renders mandate text through its own path, not the mandate-above-button handler.
            updateMandateText = null,
            coroutineScope = coroutineScope,
            paymentMethodMessagePromotionsHelper = paymentMethodMessagePromotionsHelper,
            featuredInstitutions = null,
            linkAccount = linkAccountHolder.linkAccountInfo,
            linkInlineList = EmbeddedLinkInlineList.Disabled,
        )
    }

    // The navigator is built from this initial screen (see EmbeddedActivityModule.provideEmbeddedNavigator), so
    // embeddedNavigatorProvider.get() can't be called synchronously here without recursing into the @Singleton
    // mid-construction. flow { } defers the get() until first collection, by which point the navigator exists.
    // Keep the screen inactive until then so its interactor doesn't overwrite the restored selection.
    private inline fun <reified T : EmbeddedNavigator.Screen> isCurrentScreen(): StateFlow<Boolean> = flow {
        emitAll(embeddedNavigatorProvider.get().screen)
    }.onEach { screen ->
        if (screen is EmbeddedNavigator.Screen.VerticalPaymentOptions && savedPaymentMethodMutator.editing.value) {
            savedPaymentMethodMutator.toggleEditing()
        }
    }.map { screen ->
        screen is T
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.Eagerly,
        initialValue = false,
    )

    private fun navigateToManageScreen() {
        val paymentMethods = customerStateHolder.customer.value?.paymentMethods
        val screen = if (paymentMethods?.size == 1) {
            val paymentMethod = paymentMethods.first()
            val displayName = paymentMethodMetadata.displayNameForCode(paymentMethod.type?.code)
            val displayableSavedPaymentMethod = DisplayableSavedPaymentMethod.create(
                displayName = displayName,
                paymentMethod = paymentMethod,
            )
            EmbeddedNavigator.Screen.ManageUpdate(
                interactor = updateScreenInteractorFactory.createUpdateScreenInteractor(
                    displayableSavedPaymentMethod = displayableSavedPaymentMethod
                )
            )
        } else {
            EmbeddedNavigator.Screen.ManageAll(
                interactor = manageInteractorFactory.createManageScreenInteractor()
            )
        }
        embeddedNavigatorProvider.get().performAction(EmbeddedNavigator.Action.GoToScreen(screen))
    }

    private fun navigateToUpdateScreen(savedPaymentMethod: DisplayableSavedPaymentMethod) {
        val screen = EmbeddedNavigator.Screen.ManageUpdate(
            interactor = updateScreenInteractorFactory.createUpdateScreenInteractor(
                displayableSavedPaymentMethod = savedPaymentMethod
            )
        )
        embeddedNavigatorProvider.get().performAction(EmbeddedNavigator.Action.GoToScreen(screen))
    }

    private fun shouldUpdateSelection(formHelper: FormHelper, paymentMethodCode: String?): Boolean {
        // Don't fold a selection that requires a form into the vertical list's remembered selection.
        // The form writes its in-progress selection to the shared holder, so tracking it here would
        // pollute the list's selection and defeat the restore-on-return behavior that reasserts the
        // list's selection when it becomes the current screen again (backing out of the form).
        val requiresFormScreen = paymentMethodCode != null &&
            formHelper.formTypeForCode(paymentMethodCode) == FormType.UserInteractionRequired
        return !requiresFormScreen
    }
}
