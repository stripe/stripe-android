package com.stripe.android.paymentsheet.verticalmode

import androidx.compose.ui.layout.LayoutCoordinates
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.viewModelScope
import com.stripe.android.core.strings.ResolvableString
import com.stripe.android.core.strings.resolvableString
import com.stripe.android.link.LinkAccountUpdate
import com.stripe.android.link.ui.LinkButtonState
import com.stripe.android.link.ui.wallet.paymentOptionLabel
import com.stripe.android.lpmfoundations.paymentmethod.PaymentMethodMetadata
import com.stripe.android.lpmfoundations.paymentmethod.PaymentMethodUIResolver
import com.stripe.android.model.CardBrand
import com.stripe.android.model.LinkBrand
import com.stripe.android.model.PaymentMethod
import com.stripe.android.model.PaymentMethodCode
import com.stripe.android.paymentelement.embedded.linkinline.EmbeddedLinkInlineCardState
import com.stripe.android.paymentelement.embedded.linkinline.EmbeddedLinkInlineCardUi
import com.stripe.android.paymentelement.embedded.linkinline.EmbeddedLinkInlineList
import com.stripe.android.paymentsheet.BaseSheetFormHelperFactory
import com.stripe.android.paymentsheet.CustomerStateHolder
import com.stripe.android.paymentsheet.DisplayableSavedPaymentMethod
import com.stripe.android.paymentsheet.FormHelper.FormType
import com.stripe.android.paymentsheet.LinkInlineHandler
import com.stripe.android.paymentsheet.R
import com.stripe.android.paymentsheet.analytics.code
import com.stripe.android.paymentsheet.featuredinstitutions.FeaturedInstitutions
import com.stripe.android.paymentsheet.forms.FormArgumentsFactory
import com.stripe.android.paymentsheet.forms.FormFieldValues
import com.stripe.android.paymentsheet.isModifiable
import com.stripe.android.paymentsheet.model.PaymentMethodIcons
import com.stripe.android.paymentsheet.model.PaymentMethodIncentive
import com.stripe.android.paymentsheet.model.PaymentSelection
import com.stripe.android.paymentsheet.model.mandateTextFromPaymentMethodMetadata
import com.stripe.android.paymentsheet.navigation.PaymentSheetScreen
import com.stripe.android.paymentsheet.repositories.PaymentMethodMessagePromotionsHelper
import com.stripe.android.paymentsheet.repositories.PromotionSupportedPaymentMethods
import com.stripe.android.paymentsheet.state.SavedPaymentMethodSelectionState
import com.stripe.android.paymentsheet.state.WalletLocation
import com.stripe.android.paymentsheet.state.WalletsState
import com.stripe.android.paymentsheet.utils.childScope
import com.stripe.android.paymentsheet.verticalmode.PaymentMethodVerticalLayoutInteractor.ViewAction
import com.stripe.android.paymentsheet.viewmodels.BaseSheetViewModel
import com.stripe.android.uicore.utils.combineAsStateFlow
import com.stripe.android.uicore.utils.mapAsStateFlow
import com.stripe.android.uicore.utils.stateFlowOf
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.launch
import kotlin.coroutines.CoroutineContext
import com.stripe.android.R as PaymentsCoreR

internal interface PaymentMethodVerticalLayoutInteractor {
    val state: StateFlow<State>

    val showsWalletsHeader: StateFlow<Boolean>

    fun handleViewAction(viewAction: ViewAction)

    fun close()

    data class State(
        val displayablePaymentMethods: List<DisplayablePaymentMethod>,
        val isProcessing: Boolean,
        val selection: Selection?,
        val displayedSavedPaymentMethod: DisplayableSavedPaymentMethod?,
        val savedPaymentMethodSelectionState: SavedPaymentMethodSelectionState,
        val availableSavedPaymentMethodAction: SavedPaymentMethodAction,
        val mandate: ResolvableString?,
        val linkBrand: LinkBrand,
        /**
         * The inline Link verification card shown in place of the Link row, or null.
         */
        val linkInlineCard: LinkInlineCard?,
    )

    /**
     * The inline Link verification card and where it sits in the list.
     */
    data class LinkInlineCard(
        val ui: EmbeddedLinkInlineCardUi,
        /**
         * The index of the Link row the card replaces in [State.displayablePaymentMethods].
         */
        val index: Int,
        /**
         * Whether the card is the first item in the list, with no saved payment method above it.
         */
        val isFirst: Boolean,
        /**
         * Whether the card is the last item in the list.
         */
        val isLast: Boolean,
    ) {
        companion object {
            /**
             * Null when the list has no Link row for the card to replace.
             */
            fun create(
                ui: EmbeddedLinkInlineCardUi,
                displayablePaymentMethods: List<DisplayablePaymentMethod>,
                displayedSavedPaymentMethod: DisplayableSavedPaymentMethod?,
            ): LinkInlineCard? {
                val index = displayablePaymentMethods.indexOfFirst { it.code == PaymentMethod.Type.Link.code }
                if (index < 0) {
                    return null
                }
                return LinkInlineCard(
                    ui = ui,
                    index = index,
                    isFirst = index == 0 && displayedSavedPaymentMethod == null,
                    isLast = index == displayablePaymentMethods.lastIndex,
                )
            }
        }
    }

    sealed interface Selection {
        val isSaved: Boolean
            get() = this == Saved

        object Saved : Selection
        data class New(
            val code: PaymentMethodCode,
            val changeDetails: ResolvableString? = null,
            val canBeChanged: Boolean = false,
        ) : Selection
    }

    sealed interface ViewAction {
        data object TransitionToManageSavedPaymentMethods : ViewAction
        data class OnManageOneSavedPaymentMethod(val savedPaymentMethod: DisplayableSavedPaymentMethod) : ViewAction
        data class PaymentMethodSelected(val selectedPaymentMethodCode: String) : ViewAction
        data class SavedPaymentMethodSelected(val savedPaymentMethod: PaymentMethod) : ViewAction
        data class UpdatePaymentMethodVisibility(val itemCode: String, val coordinates: LayoutCoordinates) : ViewAction
        data object CancelPaymentMethodVisibilityTracking : ViewAction

        /**
         * Interactions with the inline Link verification card.
         */
        sealed interface LinkInlineCardAction : ViewAction {
            data object CodeTapped : LinkInlineCardAction
            data object Close : LinkInlineCardAction
            data object SwitchAccount : LinkInlineCardAction
            data class ActionTapped(val action: EmbeddedLinkInlineCardState.Action) : LinkInlineCardAction
        }
    }

    enum class SavedPaymentMethodAction {
        NONE,
        MANAGE_ONE,
        MANAGE_ALL,
    }
}

internal class DefaultPaymentMethodVerticalLayoutInteractor(
    private val savedStateHandle: SavedStateHandle,
    private val paymentMethodMetadata: PaymentMethodMetadata,
    processing: StateFlow<Boolean>,
    savedPaymentMethodSelectionState: StateFlow<SavedPaymentMethodSelectionState>,
    temporarySelection: StateFlow<PaymentMethodCode?>,
    selection: StateFlow<PaymentSelection?>,
    paymentMethodIncentiveInteractor: PaymentMethodIncentiveInteractor,
    private val formTypeForCode: (code: String) -> FormType,
    private val onFormFieldValuesChanged: (formValues: FormFieldValues, selectedPaymentMethodCode: String) -> Unit,
    private val transitionToManageScreen: () -> Unit,
    private val transitionToFormScreen: (selectedPaymentMethodCode: String) -> Unit,
    paymentMethods: StateFlow<List<PaymentMethod>>,
    private val mostRecentlySelectedSavedPaymentMethod: StateFlow<PaymentMethod?>,
    private val canRemove: StateFlow<Boolean>,
    private val walletsState: StateFlow<WalletsState?>,
    private val canUpdateCardExpiryAndBillingDetails: StateFlow<Boolean>,
    private val canChangeCbc: StateFlow<Boolean>,
    private val updateSelection: (PaymentSelection?) -> Unit,
    private val verticalPaymentSelectionHandler: VerticalPaymentSelectionHandler,
    private val isCurrentScreen: StateFlow<Boolean>,
    private val reportPaymentMethodTypeSelected: (PaymentMethodCode) -> Unit,
    private val reportFormShown: (PaymentMethodCode) -> Unit,
    private val onUpdatePaymentMethod: (DisplayableSavedPaymentMethod) -> Unit,
    private val shouldUpdateVerticalModeSelection: (String?) -> Boolean,
    private val displaysMandatesInFormScreen: Boolean,
    private val onInitiallyDisplayedPaymentMethodVisibilitySnapshot: (List<String>, List<String>) -> Unit,
    private val updateMandateText: ((mandateText: ResolvableString?, showAbove: Boolean) -> Unit)?,
    private val linkAccount: StateFlow<LinkAccountUpdate.Value>,
    private val linkInlineList: EmbeddedLinkInlineList,
    private val coroutineScope: CoroutineScope,
    mainDispatcher: CoroutineContext = Dispatchers.Main.immediate,
    private val paymentMethodMessagePromotionsHelper: PaymentMethodMessagePromotionsHelper?,
    private val featuredInstitutions: FeaturedInstitutions?,
) : PaymentMethodVerticalLayoutInteractor {

    companion object {
        private const val EXPANDED_PAYMENT_METHODS_KEY = "expanded_payment_methods"

        fun create(
            viewModel: BaseSheetViewModel,
            paymentMethodMetadata: PaymentMethodMetadata,
            customerStateHolder: CustomerStateHolder,
            bankFormInteractor: BankFormInteractor,
            paymentMethodMessagePromotionsHelper: PaymentMethodMessagePromotionsHelper?,
            featuredInstitutions: FeaturedInstitutions?,
        ): PaymentMethodVerticalLayoutInteractor {
            val coroutineScope = viewModel.viewModelScope.childScope(Dispatchers.Default)
            val formHelperScope = coroutineScope.childScope(Dispatchers.Main)
            val formHelper = BaseSheetFormHelperFactory(viewModel).create(
                coroutineScope = formHelperScope,
                paymentMethodMetadata = paymentMethodMetadata,
                linkInlineHandler = LinkInlineHandler.create(),
                shouldCreateAutomaticallyLaunchedCardScanFormDataHelper = false,
                paymentMethodMessagePromotionsHelper = paymentMethodMessagePromotionsHelper
            )
            val isCurrentScreen = viewModel.navigationHandler.currentScreen.mapAsStateFlow {
                it is PaymentSheetScreen.VerticalMode
            }
            return DefaultPaymentMethodVerticalLayoutInteractor(
                savedStateHandle = viewModel.savedStateHandle,
                paymentMethodMetadata = paymentMethodMetadata,
                processing = viewModel.processing,
                savedPaymentMethodSelectionState = stateFlowOf(SavedPaymentMethodSelectionState.Idle),
                temporarySelection = stateFlowOf(null),
                selection = viewModel.selection,
                paymentMethodIncentiveInteractor = bankFormInteractor.paymentMethodIncentiveInteractor,
                formTypeForCode = { code ->
                    formHelper.formTypeForCode(code)
                },
                onFormFieldValuesChanged = formHelper::onFormFieldValuesChanged,
                transitionToManageScreen = {
                    val interactor = DefaultManageScreenInteractor.create(
                        viewModel = viewModel,
                        paymentMethodMetadata = paymentMethodMetadata,
                        customerStateHolder = customerStateHolder,
                        savedPaymentMethodMutator = viewModel.savedPaymentMethodMutator,
                    )
                    val screen = PaymentSheetScreen.ManageSavedPaymentMethods(interactor = interactor)
                    viewModel.navigationHandler.transitionToWithDelay(screen)
                },
                transitionToFormScreen = { selectedPaymentMethodCode ->
                    val interactor = DefaultVerticalModeFormInteractor.create(
                        selectedPaymentMethodCode = selectedPaymentMethodCode,
                        viewModel = viewModel,
                        paymentMethodMetadata = paymentMethodMetadata,
                        customerStateHolder = customerStateHolder,
                        bankFormInteractor = bankFormInteractor,
                        paymentMethodMessagePromotionsHelper = paymentMethodMessagePromotionsHelper
                    )
                    val screen = PaymentSheetScreen.VerticalModeForm(interactor = interactor)
                    viewModel.navigationHandler.transitionToWithDelay(screen)
                },
                paymentMethods = customerStateHolder.paymentMethods,
                mostRecentlySelectedSavedPaymentMethod = customerStateHolder.mostRecentlySelectedSavedPaymentMethod,
                canRemove = viewModel.customerStateHolder.canRemove,
                onUpdatePaymentMethod = { viewModel.savedPaymentMethodMutator.updatePaymentMethod(it) },
                updateSelection = viewModel::updateSelection,
                verticalPaymentSelectionHandler = ImmediateVerticalPaymentSelectionHandler(
                    updateSelection = { selection, isUserInput ->
                        if (isUserInput) {
                            viewModel.handlePaymentMethodSelected(selection)
                        } else {
                            viewModel.updateSelection(selection)
                        }
                    },
                    completionAction = null,
                ),
                walletsState = viewModel.walletsState,
                canUpdateCardExpiryAndBillingDetails = viewModel.customerStateHolder
                    .canUpdateCardExpiryAndBillingDetails,
                canChangeCbc = viewModel.customerStateHolder.canChangeCbc,
                isCurrentScreen = isCurrentScreen,
                reportPaymentMethodTypeSelected = viewModel.eventReporter::onSelectPaymentMethod,
                reportFormShown = viewModel.eventReporter::onPaymentMethodFormShown,
                shouldUpdateVerticalModeSelection = { paymentMethodCode ->
                    val requiresFormScreen = paymentMethodCode != null &&
                        formHelper.formTypeForCode(paymentMethodCode) == FormType.UserInteractionRequired
                    !requiresFormScreen
                },
                displaysMandatesInFormScreen = false,
                onInitiallyDisplayedPaymentMethodVisibilitySnapshot = { visiblePaymentMethods, hiddenPaymentMethods ->
                    viewModel.eventReporter.onInitiallyDisplayedPaymentMethodVisibilitySnapshot(
                        visiblePaymentMethods = visiblePaymentMethods,
                        hiddenPaymentMethods = hiddenPaymentMethods,
                        walletsState = viewModel.walletsState.value,
                        isVerticalLayout = true,
                    )
                },
                updateMandateText = viewModel.mandateHandler::updateMandateText,
                linkAccount = viewModel.linkAccountHolder.linkAccountInfo,
                linkInlineList = EmbeddedLinkInlineList.Disabled,
                coroutineScope = coroutineScope,
                paymentMethodMessagePromotionsHelper = paymentMethodMessagePromotionsHelper,
                featuredInstitutions = featuredInstitutions,
            )
        }
    }

    private val _verticalModeScreenSelection = MutableStateFlow(selection.value)
    private val verticalModeScreenSelection = _verticalModeScreenSelection

    private val supportedPaymentMethods = PaymentMethodUIResolver(paymentMethodMetadata).sortedSupportedPaymentMethods()

    private val displayedSavedPaymentMethod = combineAsStateFlow(
        paymentMethods,
        mostRecentlySelectedSavedPaymentMethod,
        savedPaymentMethodSelectionState,
    ) { paymentMethods, mostRecentlySelectedSavedPaymentMethod, selectionState ->
        getDisplayedSavedPaymentMethod(
            paymentMethods = paymentMethods,
            paymentMethodMetadata = paymentMethodMetadata,
            mostRecentlySelectedSavedPaymentMethod = mostRecentlySelectedSavedPaymentMethod,
            selectionState = selectionState,
        )
    }

    private val availableSavedPaymentMethodAction = combineAsStateFlow(
        paymentMethods,
        displayedSavedPaymentMethod,
        canRemove,
        canUpdateCardExpiryAndBillingDetails,
        canChangeCbc,
    ) { paymentMethods,
        displayedSavedPaymentMethod,
        canRemove,
        canUpdateCardExpiryAndBillingDetails,
        canChangeCbc ->
        getAvailableSavedPaymentMethodAction(
            paymentMethods = paymentMethods,
            savedPaymentMethod = displayedSavedPaymentMethod,
            canRemove = canRemove,
            canUpdateCardExpiryAndBillingDetails = canUpdateCardExpiryAndBillingDetails,
            canChangeCbc = canChangeCbc,
        )
    }

    private val expandedPaymentMethods = savedStateHandle.getStateFlow(
        EXPANDED_PAYMENT_METHODS_KEY,
        arrayListOf<PaymentMethodCode>(),
    )

    private val displayablePaymentMethods = combineAsStateFlow(
        paymentMethods,
        walletsState,
        paymentMethodIncentiveInteractor.displayedIncentive,
        expandedPaymentMethods,
        linkInlineList.listOptions,
    ) { paymentMethods, walletsState, incentive, expandedPaymentMethods, linkInlineListOptions ->
        getDisplayablePaymentMethods(
            paymentMethods = paymentMethods,
            walletsState = walletsState,
            incentive = incentive,
            expandedPaymentMethods = expandedPaymentMethods,
            placesLinkFirst = linkInlineListOptions.placesLinkFirst,
        )
    }

    private val expectedItemsForVisibilityTracking = combineAsStateFlow(
        paymentMethods,
        walletsState,
        mostRecentlySelectedSavedPaymentMethod,
    ) { paymentMethods, walletsState, mostRecentlySelectedSavedPaymentMethod ->
        getExpectedItemsForVisibilityTracking(
            paymentMethods,
            walletsState,
            mostRecentlySelectedSavedPaymentMethod
        )
    }

    private val linkRow = combineAsStateFlow(
        linkAccount,
        linkInlineList.listOptions,
        linkInlineList.card,
    ) { linkAccount, linkInlineListOptions, linkInlineCard ->
        LinkRow(
            linkBrand = paymentMethodMetadata.effectiveLinkBrand(linkAccount.account),
            linkPickIsChangeable = linkInlineListOptions.linkPickIsChangeable,
            linkInlineCard = linkInlineCard,
        )
    }

    override val state: StateFlow<PaymentMethodVerticalLayoutInteractor.State> = combineAsStateFlow(
        displayablePaymentMethods,
        processing,
        verticalModeScreenSelection,
        displayedSavedPaymentMethod,
        savedPaymentMethodSelectionState,
        availableSavedPaymentMethodAction,
        temporarySelection,
        linkRow,
    ) { displayablePaymentMethods, isProcessing, mostRecentSelection, displayedSavedPaymentMethod,
        savedPaymentMethodSelectionState, action, temporarySelectionCode, linkRow ->
        val temporarySelection = if (temporarySelectionCode != null) {
            val changeDetails = if (temporarySelectionCode == mostRecentSelection?.code()) {
                (mostRecentSelection as? PaymentSelection.New?)?.changeDetails()
            } else {
                null
            }
            PaymentMethodVerticalLayoutInteractor.Selection.New(
                code = temporarySelectionCode,
                changeDetails = changeDetails,
                canBeChanged = temporarySelectionCode == (mostRecentSelection as? PaymentSelection.New?)?.code(),
            )
        } else {
            null
        }
        PaymentMethodVerticalLayoutInteractor.State(
            displayablePaymentMethods = displayablePaymentMethods,
            isProcessing = isProcessing,
            selection = temporarySelection ?: mostRecentSelection?.asVerticalSelection(
                linkPickIsChangeable = linkRow.linkPickIsChangeable,
            ),
            displayedSavedPaymentMethod = displayedSavedPaymentMethod,
            savedPaymentMethodSelectionState = savedPaymentMethodSelectionState,
            availableSavedPaymentMethodAction = action,
            mandate = getMandate(temporarySelectionCode, mostRecentSelection),
            linkBrand = linkRow.linkBrand,
            linkInlineCard = linkRow.linkInlineCard?.let { ui ->
                PaymentMethodVerticalLayoutInteractor.LinkInlineCard.create(
                    ui = ui,
                    displayablePaymentMethods = displayablePaymentMethods,
                    displayedSavedPaymentMethod = displayedSavedPaymentMethod,
                )
            },
        )
    }

    override val showsWalletsHeader: StateFlow<Boolean> = walletsState.mapAsStateFlow { walletsState ->
        walletsState != null && walletsState.walletsInHeader
    }

    init {
        coroutineScope.launch(mainDispatcher) {
            selection.collect { currentSelection ->
                if (currentSelection == null && !isCurrentScreen.value) {
                    return@collect
                }

                val paymentMethodCode = when (currentSelection) {
                    is PaymentSelection.New,
                    is PaymentSelection.ExternalPaymentMethod,
                    is PaymentSelection.CustomPaymentMethod -> currentSelection.code()
                    else -> null
                }

                if (shouldUpdateVerticalModeSelection(paymentMethodCode)) {
                    _verticalModeScreenSelection.value = currentSelection
                }
            }
        }

        coroutineScope.launch(mainDispatcher) {
            // When PaymentSheet opens with no existing selection, a saved PM will be selected by default, but
            // mostRecentlySelectedSavedPaymentMethod may not have been set. So we drop its first value, to ensure that
            // we correctly set the initial selection.
            mostRecentlySelectedSavedPaymentMethod.drop(1).collect { mostRecentlySelectedSavedPaymentMethod ->
                if (
                    mostRecentlySelectedSavedPaymentMethod == null &&
                    verticalModeScreenSelection.value is PaymentSelection.Saved
                ) {
                    _verticalModeScreenSelection.value = null
                }
            }
        }

        coroutineScope.launch(mainDispatcher) {
            isCurrentScreen.collect { isCurrentScreen ->
                if (isCurrentScreen) {
                    updateSelection(verticalModeScreenSelection.value)
                }
            }
        }

        coroutineScope.launch(mainDispatcher) {
            walletsState.collect { currentWalletsState ->
                val currentSelection = verticalModeScreenSelection.value
                if (currentSelection is PaymentSelection.Link) {
                    val newLinkBrand = currentWalletsState?.link(WalletLocation.INLINE)?.linkBrand
                    if (newLinkBrand != null && newLinkBrand != currentSelection.brand) {
                        val updatedSelection = currentSelection.copy(brand = newLinkBrand)
                        _verticalModeScreenSelection.value = updatedSelection
                        updateSelection(updatedSelection)
                    }
                }
            }
        }

        // Only wired up for flows that surface mandate text above the primary button (PaymentSheet and
        // FlowController). Embedded renders mandates through its own path and passes null. Launched on this
        // interactor's scope so both collectors are cancelled by close() when the screen goes away.
        if (updateMandateText != null) {
            coroutineScope.launch(mainDispatcher) {
                state.mapAsStateFlow { it.mandate }.collect { mandate ->
                    updateMandateText(mandate, true)
                }
            }

            coroutineScope.launch(mainDispatcher) {
                isCurrentScreen.filter { it }.collect {
                    updateMandateText(state.value.mandate, true)
                }
            }
        }
    }

    private fun getDisplayablePaymentMethods(
        paymentMethods: List<PaymentMethod>,
        walletsState: WalletsState?,
        incentive: PaymentMethodIncentive?,
        expandedPaymentMethods: List<PaymentMethodCode>,
        placesLinkFirst: Boolean,
    ): List<DisplayablePaymentMethod> {
        val lpms = supportedPaymentMethods.map { supportedPaymentMethod ->
            val paymentMethodIncentive = incentive?.takeIfMatches(supportedPaymentMethod.code)
            supportedPaymentMethod.asDisplayablePaymentMethod(
                customerSavedPaymentMethods = paymentMethods,
                incentive = paymentMethodIncentive,
                promotionProvider = paymentMethodMessagePromotionsHelper?.getPromotionProvider(
                    code = supportedPaymentMethod.code,
                    metadata = paymentMethodMetadata
                ),
                // The incentive promo badge replaces the featured institution icons.
                featuredInstitutions = featuredInstitutions.takeIf {
                    supportedPaymentMethod.code == PaymentMethod.Type.Link.code && paymentMethodIncentive == null
                },
                isExpanded = supportedPaymentMethod.code in expandedPaymentMethods,
            ) {
                handleViewAction(ViewAction.PaymentMethodSelected(supportedPaymentMethod.code))
            }
        }

        val wallets = getInlineWalletDisplayablePaymentMethods(walletsState)

        val displayablePaymentMethods = wallets + lpms
        return if (placesLinkFirst) {
            displayablePaymentMethods.sortedByDescending { it.code == PaymentMethod.Type.Link.code }
        } else {
            displayablePaymentMethods
        }
    }

    private fun getInlineWalletDisplayablePaymentMethods(
        walletsState: WalletsState?,
    ): List<DisplayablePaymentMethod> {
        return walletsState?.wallets(WalletLocation.INLINE)
            ?.map { wallet ->
                when (wallet) {
                    is WalletsState.GooglePay -> createGooglePayDisplayablePaymentMethod()
                    is WalletsState.Link -> createLinkDisplayablePaymentMethod(wallet)
                }
            } ?: emptyList()
    }

    private fun createGooglePayDisplayablePaymentMethod(): DisplayablePaymentMethod {
        return DisplayablePaymentMethod(
            code = "google_pay",
            displayName = PaymentsCoreR.string.stripe_google_pay.resolvableString,
            icons = PaymentMethodIcons(PaymentsCoreR.drawable.stripe_google_pay_mark),
            iconRequiresTinting = false,
            isExpanded = false,
            subtitle = null,
            onClick = {
                verticalPaymentSelectionHandler.select(PaymentSelection.GooglePay, false)
            },
        )
    }

    private fun createLinkDisplayablePaymentMethod(link: WalletsState.Link): DisplayablePaymentMethod {
        val subtitle = when (val state = link.state) {
            is LinkButtonState.Email -> state.email.resolvableString
            is LinkButtonState.DefaultPayment,
            is LinkButtonState.Default ->
                PaymentsCoreR.string.stripe_link_simple_secure_payments.resolvableString
        }
        return DisplayablePaymentMethod(
            code = PaymentMethod.Type.Link.code,
            displayName = link.linkBrand.brandName().resolvableString,
            icons = PaymentMethodIcons(R.drawable.stripe_ic_paymentsheet_link_arrow),
            iconRequiresTinting = false,
            isExpanded = false,
            subtitle = subtitle,
            onClick = {
                verticalPaymentSelectionHandler.select(PaymentSelection.Link(brand = link.linkBrand), false)
            },
        )
    }

    private fun getDisplayedSavedPaymentMethod(
        paymentMethods: List<PaymentMethod>?,
        paymentMethodMetadata: PaymentMethodMetadata,
        mostRecentlySelectedSavedPaymentMethod: PaymentMethod?,
        selectionState: SavedPaymentMethodSelectionState,
    ): DisplayableSavedPaymentMethod? {
        val paymentMethodToDisplay = getPaymentMethodToDisplay(
            paymentMethods = paymentMethods,
            mostRecentlySelectedSavedPaymentMethod = mostRecentlySelectedSavedPaymentMethod,
        )
        return paymentMethodToDisplay?.toDisplayableSavedPaymentMethod(
            paymentMethodMetadata = paymentMethodMetadata,
            defaultPaymentMethodId = null,
            isSelectionPending = selectionState is SavedPaymentMethodSelectionState.Pending,
        )
    }

    private fun getPaymentMethodToDisplay(
        paymentMethods: List<PaymentMethod>?,
        mostRecentlySelectedSavedPaymentMethod: PaymentMethod?,
    ): PaymentMethod? {
        return mostRecentlySelectedSavedPaymentMethod ?: paymentMethods?.firstOrNull()
    }

    private fun getExpectedItemsForVisibilityTracking(
        paymentMethods: List<PaymentMethod>?,
        walletsState: WalletsState?,
        mostRecentlySelectedSavedPaymentMethod: PaymentMethod?,
    ): List<String> {
        val currentSavedPaymentMethodCode = getPaymentMethodToDisplay(
            paymentMethods = paymentMethods,
            mostRecentlySelectedSavedPaymentMethod = mostRecentlySelectedSavedPaymentMethod,
        )?.type
        val currentDisplayablePaymentMethodCodes = supportedPaymentMethods.map {
            it.code
        }

        return buildList {
            if (currentSavedPaymentMethodCode != null) {
                add("saved")
            }
            val inlineWallets = walletsState?.wallets(WalletLocation.INLINE)
            inlineWallets?.forEach { wallet ->
                when (wallet) {
                    is WalletsState.GooglePay -> {
                        add("google_pay")
                    }
                    is WalletsState.Link -> {
                        add(PaymentMethod.Type.Link.code)
                    }
                }
            }
            addAll(currentDisplayablePaymentMethodCodes)
        }
    }

    private fun getAvailableSavedPaymentMethodAction(
        paymentMethods: List<PaymentMethod>?,
        savedPaymentMethod: DisplayableSavedPaymentMethod?,
        canRemove: Boolean,
        canUpdateCardExpiryAndBillingDetails: Boolean,
        canChangeCbc: Boolean,
    ): PaymentMethodVerticalLayoutInteractor.SavedPaymentMethodAction {
        if (paymentMethods == null || savedPaymentMethod == null) {
            return PaymentMethodVerticalLayoutInteractor.SavedPaymentMethodAction.NONE
        }

        return when (paymentMethods.size) {
            0 -> PaymentMethodVerticalLayoutInteractor.SavedPaymentMethodAction.NONE
            1 -> {
                getSavedPaymentMethodActionForOnePaymentMethod(
                    canRemove = canRemove,
                    savedPaymentMethod = savedPaymentMethod,
                    canUpdateCardExpiryAndBillingDetails = canUpdateCardExpiryAndBillingDetails,
                    canChangeCbc = canChangeCbc,
                )
            }
            else ->
                PaymentMethodVerticalLayoutInteractor.SavedPaymentMethodAction.MANAGE_ALL
        }
    }

    private fun getSavedPaymentMethodActionForOnePaymentMethod(
        canRemove: Boolean,
        savedPaymentMethod: DisplayableSavedPaymentMethod?,
        canUpdateCardExpiryAndBillingDetails: Boolean,
        canChangeCbc: Boolean,
    ): PaymentMethodVerticalLayoutInteractor.SavedPaymentMethodAction {
        return if (savedPaymentMethod?.paymentMethod?.isModifiable(
                canUpdateCardExpiryAndBillingDetails = canUpdateCardExpiryAndBillingDetails,
                canChangeCbc = canChangeCbc,
            ) == true || canRemove
        ) {
            PaymentMethodVerticalLayoutInteractor.SavedPaymentMethodAction.MANAGE_ONE
        } else {
            PaymentMethodVerticalLayoutInteractor.SavedPaymentMethodAction.NONE
        }
    }

    override fun handleViewAction(viewAction: ViewAction) {
        when (viewAction) {
            is ViewAction.PaymentMethodSelected -> {
                val paymentMethodCode = viewAction.selectedPaymentMethodCode
                reportPaymentMethodTypeSelected(paymentMethodCode)

                paymentMethodMessagePromotionsHelper?.reportPromotionDisplayed(
                    paymentMethodCode,
                    paymentMethodMetadata
                )
                val shouldTransition = shouldTransitionToFormScreen(paymentMethodCode)
                val shouldExpand = !shouldTransition &&
                    paymentMethodCode in PromotionSupportedPaymentMethods.supportedPaymentMethods
                val expanded = expandedPaymentMethods.value.toSet()
                savedStateHandle[EXPANDED_PAYMENT_METHODS_KEY] = ArrayList(
                    if (shouldExpand) expanded + paymentMethodCode else expanded - paymentMethodCode
                )
                if (shouldTransition) {
                    reportFormShown(paymentMethodCode)
                    transitionToFormScreen(paymentMethodCode)
                } else {
                    updateSelectedPaymentMethod(paymentMethodCode)
                }
            }
            is ViewAction.SavedPaymentMethodSelected -> {
                reportPaymentMethodTypeSelected("saved")
                verticalPaymentSelectionHandler.select(
                    PaymentSelection.Saved(viewAction.savedPaymentMethod),
                    true,
                )
            }
            is ViewAction.TransitionToManageSavedPaymentMethods -> {
                transitionToManageScreen()
            }
            is ViewAction.OnManageOneSavedPaymentMethod -> {
                onUpdatePaymentMethod(viewAction.savedPaymentMethod)
            }
            is ViewAction.UpdatePaymentMethodVisibility -> {
                updatePaymentMethodVisibility(
                    itemCode = viewAction.itemCode,
                    layoutCoordinates = viewAction.coordinates,
                )
            }
            is ViewAction.CancelPaymentMethodVisibilityTracking -> {
                cancelPaymentMethodVisibilityTracking()
            }
            is ViewAction.LinkInlineCardAction -> handleLinkInlineCardAction(viewAction)
        }
    }

    private fun handleLinkInlineCardAction(viewAction: ViewAction.LinkInlineCardAction) {
        when (viewAction) {
            ViewAction.LinkInlineCardAction.CodeTapped -> linkInlineList.onCodeTapped()
            ViewAction.LinkInlineCardAction.Close -> linkInlineList.onClose()
            ViewAction.LinkInlineCardAction.SwitchAccount -> linkInlineList.onSwitchAccount()
            is ViewAction.LinkInlineCardAction.ActionTapped -> linkInlineList.onAction(viewAction.action)
        }
    }

    private val visibilityTracker = PaymentMethodInitialVisibilityTracker(
        expectedItems = expectedItemsForVisibilityTracking.value,
        renderedLpmCallback = { visiblePaymentMethods, hiddenPaymentMethods ->
            onInitiallyDisplayedPaymentMethodVisibilitySnapshot(visiblePaymentMethods, hiddenPaymentMethods)
        },
        coroutineScope = coroutineScope,
    )

    private fun updatePaymentMethodVisibility(itemCode: String, layoutCoordinates: LayoutCoordinates) {
        if (visibilityTracker.getHasDispatched()) {
            return
        }

        visibilityTracker.updateExpectedItems(expectedItemsForVisibilityTracking.value)
        visibilityTracker.updateVisibility(itemCode, layoutCoordinates)
    }

    private fun cancelPaymentMethodVisibilityTracking() {
        visibilityTracker.reset()
    }

    private fun updateSelectedPaymentMethod(selectedPaymentMethodCode: String) {
        val formArguments = FormArgumentsFactory.create(selectedPaymentMethodCode, paymentMethodMetadata)

        onFormFieldValuesChanged(
            formArguments.noUserInteractionFormFieldValues(),
            selectedPaymentMethodCode,
        )
    }

    private fun getMandate(temporarySelectionCode: String?, selection: PaymentSelection?): ResolvableString? {
        val selectionCode = temporarySelectionCode ?: (selection as? PaymentSelection.New)?.code()
        return if (selectionCode != null) {
            if (displaysMandatesInFormScreen) {
                null
            } else {
                (formTypeForCode(selectionCode) as? FormType.MandateOnly)?.mandate
            }
        } else {
            val savedSelection = selection as? PaymentSelection.Saved?
            savedSelection?.mandateTextFromPaymentMethodMetadata(paymentMethodMetadata)
        }
    }

    private fun PaymentSelection.asVerticalSelection(
        linkPickIsChangeable: Boolean,
    ): PaymentMethodVerticalLayoutInteractor.Selection = when (this) {
        is PaymentSelection.Saved -> PaymentMethodVerticalLayoutInteractor.Selection.Saved
        is PaymentSelection.GooglePay -> PaymentMethodVerticalLayoutInteractor.Selection.New("google_pay")
        is PaymentSelection.Link -> {
            // The payment details picked in the Link wallet replace the email until Link is deselected.
            val pick = selectedPayment?.details?.takeIf { linkPickIsChangeable }
            PaymentMethodVerticalLayoutInteractor.Selection.New(
                code = PaymentMethod.Type.Link.code,
                changeDetails = pick?.paymentOptionLabel,
                canBeChanged = pick != null,
            )
        }
        is PaymentSelection.New -> PaymentMethodVerticalLayoutInteractor.Selection.New(
            code = paymentMethodCreateParams.typeCode,
            changeDetails = changeDetails(),
            canBeChanged = formTypeForCode(paymentMethodCreateParams.typeCode) == FormType.UserInteractionRequired,
        )
        is PaymentSelection.ExternalPaymentMethod -> PaymentMethodVerticalLayoutInteractor.Selection.New(type)
        is PaymentSelection.CustomPaymentMethod -> PaymentMethodVerticalLayoutInteractor.Selection.New(id)
    }

    private fun PaymentSelection.New.changeDetails(): ResolvableString? = when (this) {
        is PaymentSelection.New.Card -> {
            val cardBrand = brand.displayName.takeIf { brand != CardBrand.Unknown }
            "${cardBrand?.plus(" ").orEmpty()}···· $last4".resolvableString
        }
        is PaymentSelection.New.USBankAccount -> label.resolvableString
        else -> null
    }

    private fun shouldTransitionToFormScreen(paymentMethodCode: PaymentMethodCode): Boolean {
        val formType = formTypeForCode(paymentMethodCode)
        val displayFormForMandate = displaysMandatesInFormScreen && formType is FormType.MandateOnly
        return formType == FormType.UserInteractionRequired || displayFormForMandate
    }

    override fun close() {
        coroutineScope.cancel()
    }

    private data class LinkRow(
        val linkBrand: LinkBrand,
        val linkPickIsChangeable: Boolean,
        val linkInlineCard: EmbeddedLinkInlineCardUi?,
    )
}
