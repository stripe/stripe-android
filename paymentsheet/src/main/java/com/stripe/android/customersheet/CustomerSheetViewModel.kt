package com.stripe.android.customersheet

import android.app.Application
import androidx.activity.result.ActivityResultCaller
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.createSavedStateHandle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.CreationExtras
import com.stripe.android.cards.DefaultCardAccountRangeRepositoryFactory
import com.stripe.android.common.coroutines.Single
import com.stripe.android.common.model.PaymentMethodRemovePermission
import com.stripe.android.common.nfcscan.IsNfcScanningAvailable
import com.stripe.android.core.ApiConfiguration
import com.stripe.android.core.Logger
import com.stripe.android.core.exception.StripeException
import com.stripe.android.core.injection.IOContext
import com.stripe.android.core.injection.ViewModelScope
import com.stripe.android.core.networking.AnalyticsEvent
import com.stripe.android.core.networking.DefaultAnalyticsRequestExecutor
import com.stripe.android.core.strings.ResolvableString
import com.stripe.android.core.strings.orEmpty
import com.stripe.android.core.strings.resolvableString
import com.stripe.android.core.utils.UserFacingLogger
import com.stripe.android.core.utils.requireApplication
import com.stripe.android.customersheet.analytics.CustomerSheetEventReporter
import com.stripe.android.customersheet.data.CustomerSheetDataResult
import com.stripe.android.customersheet.data.CustomerSheetPaymentMethodDataSource
import com.stripe.android.customersheet.data.CustomerSheetSavedSelectionDataSource
import com.stripe.android.customersheet.data.failureOrNull
import com.stripe.android.customersheet.data.onFailure
import com.stripe.android.customersheet.data.onSuccess
import com.stripe.android.customersheet.injection.CustomerSheetViewModelScope
import com.stripe.android.customersheet.injection.DaggerCustomerSheetViewModelComponent
import com.stripe.android.customersheet.util.CustomerSheetHacks
import com.stripe.android.customersheet.util.isUnverifiedUSBankAccount
import com.stripe.android.customersheet.util.sortPaymentMethods
import com.stripe.android.lpmfoundations.SupportedPaymentMethod
import com.stripe.android.lpmfoundations.paymentmethod.IntegrationMetadata
import com.stripe.android.lpmfoundations.paymentmethod.PaymentMethodMetadata
import com.stripe.android.lpmfoundations.paymentmethod.PaymentMethodUIResolver
import com.stripe.android.lpmfoundations.paymentmethod.PaymentSheetCardBrandFilter
import com.stripe.android.lpmfoundations.paymentmethod.UiDefinitionFactory
import com.stripe.android.lpmfoundations.paymentmethod.displayNameForCode
import com.stripe.android.model.CardBrand
import com.stripe.android.model.PaymentMethod
import com.stripe.android.model.PaymentMethod.Type.USBankAccount
import com.stripe.android.model.PaymentMethodCode
import com.stripe.android.model.PaymentMethodCreateParams
import com.stripe.android.model.PaymentMethodUpdateParams
import com.stripe.android.model.StripeIntent
import com.stripe.android.model.VerificationMethodParam
import com.stripe.android.networking.StripeRepository
import com.stripe.android.paymentelement.bootstrap.Bootstrappable
import com.stripe.android.paymentelement.confirmation.ConfirmationHandler
import com.stripe.android.paymentelement.confirmation.PaymentMethodConfirmationOption
import com.stripe.android.payments.bankaccount.CollectBankAccountLauncher
import com.stripe.android.payments.core.analytics.ErrorReporter
import com.stripe.android.payments.core.injection.PRODUCT_USAGE
import com.stripe.android.payments.financialconnections.GetFinancialConnectionsAvailability
import com.stripe.android.paymentsheet.CardUpdateParams
import com.stripe.android.paymentsheet.DisplayableSavedPaymentMethod
import com.stripe.android.paymentsheet.PaymentSheet
import com.stripe.android.paymentsheet.R
import com.stripe.android.paymentsheet.analytics.hasCardArt
import com.stripe.android.paymentsheet.forms.FormArgumentsFactory
import com.stripe.android.paymentsheet.forms.FormFieldValues
import com.stripe.android.paymentsheet.model.PaymentSelection
import com.stripe.android.paymentsheet.model.SavedSelection
import com.stripe.android.paymentsheet.model.toSavedSelection
import com.stripe.android.paymentsheet.parseAppearance
import com.stripe.android.paymentsheet.paymentdatacollection.ach.USBankAccountFormArguments
import com.stripe.android.paymentsheet.ui.DefaultUpdatePaymentMethodInteractor
import com.stripe.android.paymentsheet.ui.PaymentMethodRemovalDelayMillis
import com.stripe.android.paymentsheet.ui.PrimaryButton
import com.stripe.android.paymentsheet.ui.PrimaryButtonIcon
import com.stripe.android.paymentsheet.ui.transformToPaymentMethodCreateParams
import com.stripe.android.paymentsheet.ui.transformToPaymentSelection
import com.stripe.android.ui.core.cardscan.CardScanEvent
import com.stripe.android.ui.core.cbc.CardBrandChoiceEligibility
import com.stripe.android.ui.core.elements.AutomaticallyLaunchedCardScanFormDataHelper
import com.stripe.android.ui.core.elements.FORM_ELEMENT_SET_DEFAULT_MATCHES_SAVE_FOR_FUTURE_DEFAULT_VALUE
import com.stripe.android.uicore.utils.combineAsStateFlow
import com.stripe.android.uicore.utils.mapAsStateFlow
import com.stripe.android.uicore.utils.stateFlowOf
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import javax.inject.Inject
import javax.inject.Named
import javax.inject.Provider
import kotlin.coroutines.CoroutineContext
import com.stripe.android.ui.core.R as UiCoreR

@CustomerSheetViewModelScope
internal class CustomerSheetViewModel(
    application: Application, // TODO (jameswoo) remove application
    private var originalPaymentSelection: PaymentSelection?,
    private val paymentMethodDataSourceProvider: Single<CustomerSheetPaymentMethodDataSource>,
    private val savedSelectionDataSourceProvider: Single<CustomerSheetSavedSelectionDataSource>,
    private val configuration: CustomerSheet.Configuration,
    private val integrationType: CustomerSheetIntegration.Type,
    private val statusBarColor: Int?,
    private val logger: Logger,
    private val eventReporter: CustomerSheetEventReporter,
    private val workContext: CoroutineContext = Dispatchers.IO,
    private val apiConfigurationProvider: Provider<ApiConfiguration.State>,
    private val productUsage: Set<String>,
    private val confirmationHandler: ConfirmationHandler,
    private val bootstrappable: Bootstrappable,
    private val customViewModelScope: CoroutineScope,
    private val customerSheetLoader: CustomerSheetLoader,
    private val isNfcScanningAvailable: IsNfcScanningAvailable,
    private val errorReporter: ErrorReporter,
    private val savedStateHandle: SavedStateHandle,
    internal val userFacingLogger: UserFacingLogger,
) : ViewModel() {

    @Inject
    constructor(
        application: Application,
        originalPaymentSelection: PaymentSelection?,
        configuration: CustomerSheet.Configuration,
        integrationType: CustomerSheetIntegration.Type,
        args: CustomerSheetContract.Args,
        logger: Logger,
        eventReporter: CustomerSheetEventReporter,
        @IOContext workContext: CoroutineContext = Dispatchers.IO,
        apiConfigurationProvider: Provider<ApiConfiguration.State>,
        @Named(PRODUCT_USAGE) productUsage: Set<String>,
        confirmationHandler: ConfirmationHandler,
        bootstrappable: Bootstrappable,
        @ViewModelScope customViewModelScope: CoroutineScope,
        customerSheetLoader: CustomerSheetLoader,
        isNfcScanningAvailable: IsNfcScanningAvailable,
        errorReporter: ErrorReporter,
        savedStateHandle: SavedStateHandle,
        userFacingLogger: UserFacingLogger,
    ) : this(
        application = application,
        originalPaymentSelection = originalPaymentSelection,
        paymentMethodDataSourceProvider = CustomerSheetHacks.paymentMethodDataSource,
        savedSelectionDataSourceProvider = CustomerSheetHacks.savedSelectionDataSource,
        configuration = configuration,
        integrationType = integrationType,
        statusBarColor = args.statusBarColor,
        logger = logger,
        eventReporter = eventReporter,
        workContext = workContext,
        productUsage = productUsage,
        apiConfigurationProvider = apiConfigurationProvider,
        confirmationHandler = confirmationHandler,
        bootstrappable = bootstrappable,
        customViewModelScope = customViewModelScope,
        customerSheetLoader = customerSheetLoader,
        isNfcScanningAvailable = isNfcScanningAvailable,
        errorReporter = errorReporter,
        savedStateHandle = savedStateHandle,
        userFacingLogger = userFacingLogger,
    )

    private val cardAccountRangeRepositoryFactory = DefaultCardAccountRangeRepositoryFactory(
        context = application,
        productUsageTokens = productUsage,
        requestSurface = StripeRepository.DEFAULT_REQUEST_SURFACE,
        analyticsRequestExecutor = DefaultAnalyticsRequestExecutor(),
        apiConfigurationProvider = apiConfigurationProvider,
    )

    private val customerState = MutableStateFlow(
        CustomerState(
            paymentMethods = listOf(),
            configuration = configuration,
            currentSelection = originalPaymentSelection,
            permissions = CustomerPermissions(
                removePaymentMethod = PaymentMethodRemovePermission.None,
                canRemoveLastPaymentMethod = false,
                canUpdateCardExpiryAndBillingDetails = false,
            ),
            metadata = null,
        )
    )

    private val backStack = MutableStateFlow<List<CustomerSheetViewState>>(
        listOf(
            CustomerSheetViewState.Loading
        )
    )
    val viewState: StateFlow<CustomerSheetViewState> = backStack.mapAsStateFlow { it.last() }

    private val _result = MutableStateFlow<InternalCustomerSheetResult?>(null)
    val result: StateFlow<InternalCustomerSheetResult?> = _result

    private val isEditing = MutableStateFlow(false)
    private val selectionConfirmationState = MutableStateFlow(
        SelectionConfirmationState(
            isConfirming = false,
            error = null,
        )
    )
    private val selectPaymentMethodState = combineAsStateFlow(
        customerState,
        selectionConfirmationState,
        isEditing,
    ) { customerState, selectionConfirmationState, editing ->
        val paymentMethods = customerState.paymentMethods
        val paymentMethodMetadata = customerState.metadata
        val paymentSelection = customerState.currentSelection

        val userCanEditAndIsEditing = editing && customerState.canEdit
        val primaryButtonVisible = !userCanEditAndIsEditing && originalPaymentSelection != paymentSelection

        CustomerSheetViewState.SelectPaymentMethod(
            title = configuration.headerTextForSelectionScreen,
            savedPaymentMethods = paymentMethods,
            paymentSelection = paymentSelection,
            canRemovePaymentMethods = customerState.canRemove,
            primaryButtonVisible = primaryButtonVisible,
            showGooglePay = shouldShowGooglePay(paymentMethodMetadata),
            isEditing = userCanEditAndIsEditing,
            isProcessing = selectionConfirmationState.isConfirming,
            errorMessage = selectionConfirmationState.error,
            canEdit = customerState.canEdit,
            mandateText = paymentSelection?.mandateText(
                merchantName = configuration.merchantDisplayName,
                isSetupFlow = false,
            )?.takeIf { primaryButtonVisible }
        )
    }

    private var previouslySelectedPaymentMethod: SupportedPaymentMethod? = null
    private var supportedPaymentMethods = mutableListOf<SupportedPaymentMethod>()
    private val automaticallyLaunchedCardScanFormDataHelper = AutomaticallyLaunchedCardScanFormDataHelper(
        openCardScanAutomaticallyConfig = configuration.opensCardScannerAutomatically,
        hasAutomaticallyLaunchedCardScanInitialValue = false,
        savedStateHandle = savedStateHandle,
    )

    init {
        configuration.appearance.parseAppearance()

        eventReporter.onInit(configuration, integrationType)

        if (viewState.value is CustomerSheetViewState.Loading) {
            viewModelScope.launch(workContext) {
                loadCustomerSheetState()
            }
        }

        viewModelScope.launch {
            selectPaymentMethodState.collectLatest { selectPaymentMethodState ->
                updateViewState<CustomerSheetViewState.SelectPaymentMethod> {
                    selectPaymentMethodState
                }
            }
        }

        viewModelScope.launch {
            customerState.collectLatest { state ->
                if (
                    !state.canShowSavedPaymentMethods &&
                    viewState.value is CustomerSheetViewState.SelectPaymentMethod
                ) {
                    delay(REMOVAL_TRANSITION_DELAY)

                    transitionToAddPaymentMethod(isFirstPaymentMethod = true)

                    selectionConfirmationState.value = SelectionConfirmationState(
                        isConfirming = false,
                        error = null,
                    )
                }
            }
        }

        viewModelScope.launch {
            customerState.collectLatest { state ->
                if (!state.canEdit && isEditing.value) {
                    isEditing.value = false
                }
            }
        }
    }

    fun handleViewAction(viewAction: CustomerSheetViewAction) {
        when (viewAction) {
            is CustomerSheetViewAction.OnDismissed -> onDismissed()
            is CustomerSheetViewAction.OnAddCardPressed -> onAddCardPressed()
            is CustomerSheetViewAction.OnCardNumberInputCompleted -> onCardNumberInputCompleted()
            is CustomerSheetViewAction.OnDisallowedCardBrandEntered -> onDisallowedCardBrandEntered(viewAction.brand)
            is CustomerSheetViewAction.OnAnalyticsEvent -> onAnalyticsEvent(viewAction.event)
            is CustomerSheetViewAction.OnCardScanEvent -> onCardScanEvent(viewAction.event)
            is CustomerSheetViewAction.OnNfcScanButtonShown -> onNfcScanButtonShown()
            is CustomerSheetViewAction.OnBackPressed -> onBackPressed()
            is CustomerSheetViewAction.OnEditPressed -> onEditPressed()
            is CustomerSheetViewAction.OnModifyItem -> onModifyItem(viewAction.paymentMethod)
            is CustomerSheetViewAction.OnItemSelected -> onItemSelected(viewAction.selection)
            is CustomerSheetViewAction.OnPrimaryButtonPressed -> onPrimaryButtonPressed()
            is CustomerSheetViewAction.OnAddPaymentMethodItemChanged ->
                onAddPaymentMethodItemChanged(viewAction.paymentMethod)
            is CustomerSheetViewAction.OnFormFieldValuesCompleted -> {
                onFormFieldValuesCompleted(viewAction.formFieldValues)
            }
            is CustomerSheetViewAction.OnUpdateCustomButtonUIState -> {
                updateCustomButtonUIState(viewAction.callback)
            }
            is CustomerSheetViewAction.OnUpdateMandateText -> {
                updateMandateText(viewAction.mandateText, viewAction.showAbovePrimaryButton)
            }
            is CustomerSheetViewAction.OnBankAccountSelectionChanged -> {
                onCollectUSBankAccountResult(viewAction.paymentSelection)
            }
            is CustomerSheetViewAction.OnFormError -> {
                onFormError(viewAction.error)
            }
            is CustomerSheetViewAction.OnCancelClose -> {
                onCancelCloseForm()
            }
        }
    }

    /**
     * If true, the bottom sheet will be dismissed, otherwise the sheet will stay open
     */
    fun bottomSheetConfirmStateChange(): Boolean {
        val currentViewState = viewState.value
        return if (currentViewState.shouldDisplayDismissConfirmationModal()) {
            updateViewState<CustomerSheetViewState.AddPaymentMethod> {
                it.copy(
                    displayDismissConfirmationModal = true,
                )
            }
            false
        } else {
            true
        }
    }

    fun providePaymentMethodName(code: PaymentMethodCode?): ResolvableString {
        return customerState.value.metadata?.displayNameForCode(code).orEmpty()
    }

    fun registerFromActivity(
        activityResultCaller: ActivityResultCaller,
        lifecycleOwner: LifecycleOwner
    ) {
        confirmationHandler.register(activityResultCaller, lifecycleOwner)
    }

    private suspend fun loadCustomerSheetState() {
        val result = withContext(workContext) {
            customerSheetLoader.load(
                configuration = configuration,
            )
        }

        withContext(viewModelScope.coroutineContext) {
            result.fold(
                onSuccess = { state ->
                    if (state.validationError != null) {
                        _result.update {
                            InternalCustomerSheetResult.Error(state.validationError)
                        }
                    } else {
                        supportedPaymentMethods.clear()
                        supportedPaymentMethods.addAll(state.supportedPaymentMethods)

                        originalPaymentSelection = state.paymentSelection

                        customerState.value = CustomerState(
                            paymentMethods = state.customerPaymentMethods,
                            configuration = configuration,
                            currentSelection = state.paymentSelection,
                            metadata = state.paymentMethodMetadata,
                            permissions = state.customerPermissions,
                        )
                        bootstrappable.bootstrap(state.paymentMethodMetadata)

                        transitionToInitialScreen()
                    }
                },
                onFailure = { cause ->
                    _result.update {
                        InternalCustomerSheetResult.Error(exception = cause)
                    }
                }
            )
        }
    }

    private fun transitionToInitialScreen() {
        val customerState = customerState.value

        if (customerState.canShowSavedPaymentMethods) {
            transition(
                to = selectPaymentMethodState.value,
                reset = true
            )
        } else {
            transitionToAddPaymentMethod(
                isFirstPaymentMethod = true,
            )
        }
    }

    private fun onAddCardPressed() {
        transitionToAddPaymentMethod(isFirstPaymentMethod = false)
    }

    private fun onDismissed() {
        _result.update {
            InternalCustomerSheetResult.Canceled(
                paymentSelection = originalPaymentSelection,
                appearance = configuration.appearance
            )
        }
    }

    private fun onBackPressed() {
        if (backStack.value.size == 1) {
            _result.tryEmit(
                InternalCustomerSheetResult.Canceled(
                    paymentSelection = originalPaymentSelection,
                    appearance = configuration.appearance
                )
            )
        } else {
            backStack.update {
                it.last().eventReporterScreen?.let { screen ->
                    eventReporter.onScreenHidden(screen)
                }

                it.dropLast(1)
            }
        }
    }

    private fun onEditPressed() {
        if (!customerState.value.canEdit) {
            return
        }

        val wasPreviouslyEditing = isEditing.value

        if (wasPreviouslyEditing) {
            eventReporter.onEditCompleted()
        } else {
            eventReporter.onEditTapped()
        }

        isEditing.value = !wasPreviouslyEditing
    }

    private fun onAddPaymentMethodItemChanged(paymentMethod: SupportedPaymentMethod) {
        (viewState.value as? CustomerSheetViewState.AddPaymentMethod)?.let {
            if (it.paymentMethodCode == paymentMethod.code) {
                return
            }
        }

        val customerState = customerState.value
        val paymentMethodMetadata = requireNotNull(customerState.metadata)

        eventReporter.onPaymentMethodSelected(paymentMethod.code)

        previouslySelectedPaymentMethod = paymentMethod

        updateViewState<CustomerSheetViewState.AddPaymentMethod> {
            it.copy(
                paymentMethodCode = paymentMethod.code,
                formArguments = FormArgumentsFactory.create(
                    paymentMethodCode = paymentMethod.code,
                    metadata = paymentMethodMetadata,
                ),
                formElements = PaymentMethodUIResolver(paymentMethodMetadata).formElementsForCode(
                    code = paymentMethod.code,
                    uiDefinitionFactoryArgumentsFactory = UiDefinitionFactory.Arguments.Factory.Default(
                        coroutineScope = viewModelScope,
                        cardAccountRangeRepositoryFactory = cardAccountRangeRepositoryFactory,
                        /*
                         * `CustomerSheet` does not implement `Link` so we don't need a coordinator or callback.
                         */
                        linkConfigurationCoordinator = null,
                        linkInlineHandler = null,
                        onLinkInlineSignupStateChanged = {
                            throw IllegalStateException(
                                "`CustomerSheet` does not implement `Link` and should not " +
                                    "receive `InlineSignUpViewState` updates"
                            )
                        },
                        autocompleteAddressInteractorFactory = null,
                        automaticallyLaunchedCardScanFormDataHelper = automaticallyLaunchedCardScanFormDataHelper,
                        paymentMethodMessagingPromotionsHelper = null,
                        isNfcScanningAvailable = isNfcScanningAvailable,
                    ),
                ) ?: listOf(),
                primaryButtonLabel = if (
                    paymentMethod.code == USBankAccount.code && it.bankAccountSelection == null
                ) {
                    UiCoreR.string.stripe_continue_button_label.resolvableString
                } else {
                    R.string.stripe_paymentsheet_save.resolvableString
                },
                mandateText = it.draftPaymentSelection?.mandateText(
                    merchantName = configuration.merchantDisplayName,
                    isSetupFlow = true,
                ),
                primaryButtonEnabled = it.formFieldValues != null && !it.isProcessing,
            )
        }
    }

    private fun onFormFieldValuesCompleted(formFieldValues: FormFieldValues?) {
        customerState.value.metadata?.let { paymentMethodMetadata ->
            updateViewState<CustomerSheetViewState.AddPaymentMethod> {
                it.copy(
                    formFieldValues = formFieldValues,
                    primaryButtonEnabled = formFieldValues != null && !it.isProcessing,
                    draftPaymentSelection = formFieldValues?.transformToPaymentSelection(
                        paymentMethod = it.supportedPaymentMethods.first { spm -> spm.code == it.paymentMethodCode },
                        paymentMethodMetadata = paymentMethodMetadata
                    )
                )
            }
        }
    }

    private suspend fun removePaymentMethod(paymentMethod: PaymentMethod): CustomerSheetDataResult<PaymentMethod> {
        return awaitPaymentMethodDataSource().detachPaymentMethod(
            paymentMethodId = paymentMethod.id,
        ).onSuccess {
            eventReporter.onRemovePaymentMethodSucceeded()
        }.onFailure { cause, _ ->
            eventReporter.onRemovePaymentMethodFailed()
            logger.error(
                msg = "Failed to detach payment method: $paymentMethod",
                t = cause,
            )
        }
    }

    private suspend fun modifyCardPaymentMethod(
        paymentMethod: PaymentMethod,
        cardUpdateParams: CardUpdateParams
    ): CustomerSheetDataResult<PaymentMethod> {
        return awaitPaymentMethodDataSource().updatePaymentMethod(
            paymentMethodId = paymentMethod.id,
            params = PaymentMethodUpdateParams.createCard(
                networks = cardUpdateParams.cardBrand?.let {
                    PaymentMethodUpdateParams.Card.Networks(
                        preferred = it.code
                    )
                },
                billingDetails = cardUpdateParams.billingDetails,
                expiryMonth = cardUpdateParams.expiryMonth,
                expiryYear = cardUpdateParams.expiryYear,
                productUsageTokens = setOf("CustomerSheet"),
            )
        ).onSuccess { updatedMethod ->
            updatePaymentMethodInState(updatedMethod)

            eventReporter.onUpdatePaymentMethodSucceeded(
                selectedBrand = cardUpdateParams.cardBrand
            )
        }.onFailure { cause, _ ->
            eventReporter.onUpdatePaymentMethodFailed(
                selectedBrand = cardUpdateParams.cardBrand,
                error = cause
            )
        }
    }

    private fun handlePaymentMethodRemovedFromEditScreen(paymentMethod: PaymentMethod) {
        viewModelScope.launch(workContext) {
            delay(PaymentMethodRemovalDelayMillis)
            removePaymentMethodFromState(paymentMethod)
        }
    }

    private fun onModifyItem(paymentMethod: DisplayableSavedPaymentMethod) {
        val customerState = customerState.value

        transition(
            to = CustomerSheetViewState.UpdatePaymentMethod(
                updatePaymentMethodInteractor = DefaultUpdatePaymentMethodInteractor(
                    canRemove = customerState.canRemove,
                    canUpdateCardExpiryAndBillingDetails = customerState.canUpdateCardExpiryAndBillingDetails,
                    canChangeCbc = customerState.cbcEligibility is CardBrandChoiceEligibility.Eligible,
                    displayableSavedPaymentMethod = paymentMethod,
                    addressCollectionMode = configuration.billingDetailsCollectionConfiguration.address,
                    requiresBillingAddressForAutomaticTax = false,
                    allowedBillingCountries =
                    configuration.billingDetailsCollectionConfiguration.allowedBillingCountries,
                    cardBrandFilter = PaymentSheetCardBrandFilter(customerState.configuration.cardBrandAcceptance),
                    removeExecutor = ::removeExecutor,
                    onBrandChoiceSelected = { brand ->
                        eventReporter.onBrandChoiceSelected(
                            source = CustomerSheetEventReporter.CardBrandChoiceEventSource.Edit,
                            selectedBrand = brand
                        )
                    },
                    onUpdateSuccess = {
                        viewModelScope.launch {
                            onBackPressed()
                        }
                    },
                    updatePaymentMethodExecutor = ::updatePaymentMethodExecutor,
                    // This checkbox is never displayed in CustomerSheet.
                    shouldShowSetAsDefaultCheckbox = false,
                    isDefaultPaymentMethod = false,
                    removeMessage = customerState.permissions.removePaymentMethod
                        .removeMessage(configuration.merchantDisplayName),
                    // Should never be called from CustomerSheet, because we don't enable the set as default checkbox.
                    setDefaultPaymentMethodExecutor = {
                        Result.failure(
                            IllegalStateException("Unexpected attempt to update default from CustomerSheet.")
                        )
                    },
                    autocompleteAddressInteractorFactory = null,
                ),
            )
        )
    }

    private suspend fun removeExecutor(paymentMethod: PaymentMethod): Throwable? {
        return removePaymentMethod(paymentMethod = paymentMethod).onSuccess {
            viewModelScope.launch {
                onBackPressed()
                handlePaymentMethodRemovedFromEditScreen(paymentMethod)
            }
        }.failureOrNull()?.cause
    }

    private suspend fun updatePaymentMethodExecutor(
        paymentMethod: PaymentMethod,
        cardUpdateParams: CardUpdateParams
    ): Result<PaymentMethod> {
        return when (val result = modifyCardPaymentMethod(paymentMethod, cardUpdateParams)) {
            is CustomerSheetDataResult.Success -> Result.success(result.value)
            is CustomerSheetDataResult.Failure -> Result.failure(result.cause)
        }
    }

    private suspend fun removePaymentMethodFromState(paymentMethod: PaymentMethod) {
        val currentCustomerState = customerState.value
        val newSavedPaymentMethods = currentCustomerState.paymentMethods.filter { it.id != paymentMethod.id }

        val currentSelection = currentCustomerState.currentSelection
        val originalSelection = originalPaymentSelection

        val didRemoveCurrentSelection = currentSelection is PaymentSelection.Saved &&
            currentSelection.paymentMethod.id == paymentMethod.id

        val didRemoveOriginalSelection = originalSelection is PaymentSelection.Saved &&
            originalSelection.paymentMethod.id == paymentMethod.id

        if (didRemoveOriginalSelection) {
            originalPaymentSelection = null
        }

        withContext(viewModelScope.coroutineContext) {
            customerState.value = currentCustomerState.copy(
                paymentMethods = newSavedPaymentMethods,
                currentSelection = currentSelection.takeUnless {
                    didRemoveCurrentSelection
                } ?: originalPaymentSelection,
            )
        }
    }

    private fun updatePaymentMethodInState(updatedMethod: PaymentMethod) {
        viewModelScope.launch {
            val currentCustomerState = customerState.value

            val newSavedPaymentMethods = currentCustomerState.paymentMethods.map { savedMethod ->
                val savedId = savedMethod.id
                val updatedId = updatedMethod.id

                if (updatedId == savedId) {
                    updatedMethod
                } else {
                    savedMethod
                }
            }

            val originalSelection = originalPaymentSelection
            val currentSelection = currentCustomerState.currentSelection

            originalPaymentSelection = if (
                originalSelection is PaymentSelection.Saved &&
                originalSelection.paymentMethod.id == updatedMethod.id
            ) {
                originalSelection.copy(paymentMethod = updatedMethod)
            } else {
                originalSelection
            }

            val updatedCurrentSelection = if (
                currentSelection is PaymentSelection.Saved &&
                currentSelection.paymentMethod.id == updatedMethod.id
            ) {
                currentSelection.copy(paymentMethod = updatedMethod)
            } else {
                currentSelection
            }

            setCustomerState { state ->
                state.copy(
                    paymentMethods = newSavedPaymentMethods,
                    currentSelection = updatedCurrentSelection,
                )
            }
        }
    }

    private fun onItemSelected(paymentSelection: PaymentSelection?) {
        // TODO (jameswoo) consider clearing the error message onItemSelected, currently the only
        // error source is when the payment methods cannot be loaded
        when (paymentSelection) {
            is PaymentSelection.GooglePay, is PaymentSelection.Saved -> {
                if (isEditing.value) {
                    return
                }

                setCustomerState { state ->
                    state.copy(
                        currentSelection = paymentSelection,
                    )
                }
            }
            else -> error("Unsupported payment selection $paymentSelection")
        }
    }

    private fun onPrimaryButtonPressed() {
        when (val currentViewState = viewState.value) {
            is CustomerSheetViewState.AddPaymentMethod -> {
                if (currentViewState.customPrimaryButtonUiState != null) {
                    currentViewState.customPrimaryButtonUiState.onClick()
                    return
                }

                val metadata = customerState.value.metadata

                if (metadata == null) {
                    errorReporter.report(
                        ErrorReporter.UnexpectedErrorEvent.CUSTOMER_SHEET_METADATA_NULL_ON_CONFIRM
                    )

                    _result.value = InternalCustomerSheetResult.Error(
                        exception = IllegalStateException("No customer metadata available on confirmation!")
                    )

                    return
                }

                val integrationMetadata = metadata.integrationMetadata

                if (integrationMetadata !is IntegrationMetadata.CustomerSheet) {
                    _result.value = InternalCustomerSheetResult.Error(
                        exception = IllegalStateException("Invalid customer metadata available on confirmation!")
                    )

                    return
                }

                updateViewState<CustomerSheetViewState.AddPaymentMethod> {
                    it.copy(
                        isProcessing = true,
                        primaryButtonEnabled = false,
                        enabled = false,
                    )
                }

                val createParams = if (currentViewState.paymentMethodCode == USBankAccount.code) {
                    currentViewState.bankAccountSelection?.paymentMethodCreateParams
                        ?: error("Invalid bankAccountSelection")
                } else {
                    val formFieldValues = currentViewState.formFieldValues ?: error("completeFormValues cannot be null")
                    formFieldValues.transformToPaymentMethodCreateParams(
                        paymentMethodCode = currentViewState.paymentMethodCode,
                        paymentMethodMetadata = requireNotNull(customerState.value.metadata)
                    )
                }

                savePaymentMethod(createParams, metadata, integrationMetadata)
            }
            is CustomerSheetViewState.SelectPaymentMethod -> {
                setSelectionConfirmationState { state ->
                    state.copy(
                        isConfirming = true
                    )
                }
                when (val paymentSelection = currentViewState.paymentSelection) {
                    is PaymentSelection.GooglePay -> selectGooglePay()
                    is PaymentSelection.Saved -> selectSavedPaymentMethod(paymentSelection)
                    null -> selectSavedPaymentMethod(null)
                    else -> error("$paymentSelection is not supported")
                }
            }
            else -> error("${viewState.value} is not supported")
        }
    }

    private fun transitionToAddPaymentMethod(
        isFirstPaymentMethod: Boolean,
    ) {
        val customerState = customerState.value
        val paymentMethodMetadata = requireNotNull(customerState.metadata)

        val paymentMethodCode = previouslySelectedPaymentMethod?.code
            ?: supportedPaymentMethods.first().code

        val formArguments = FormArgumentsFactory.create(
            paymentMethodCode = paymentMethodCode,
            metadata = paymentMethodMetadata,
        )

        val uiResolver = PaymentMethodUIResolver(paymentMethodMetadata)
        val selectedPaymentMethod = previouslySelectedPaymentMethod
            ?: requireNotNull(uiResolver.supportedPaymentMethodForCode(paymentMethodCode))

        val stripeIntent = paymentMethodMetadata.stripeIntent
        automaticallyLaunchedCardScanFormDataHelper.hasAutomaticallyLaunchedCardScan = false
        val formElements = uiResolver.formElementsForCode(
            code = selectedPaymentMethod.code,
            uiDefinitionFactoryArgumentsFactory = UiDefinitionFactory.Arguments.Factory.Default(
                coroutineScope = viewModelScope,
                cardAccountRangeRepositoryFactory = cardAccountRangeRepositoryFactory,
                /*
                 * `CustomerSheet` does not implement `Link` so we don't need a coordinator or callback.
                 */
                linkConfigurationCoordinator = null,
                linkInlineHandler = null,
                onLinkInlineSignupStateChanged = {
                    throw IllegalStateException(
                        "`CustomerSheet` does not implement `Link` and should not " +
                            "receive `InlineSignUpViewState` updates"
                    )
                },
                autocompleteAddressInteractorFactory = null,
                automaticallyLaunchedCardScanFormDataHelper = automaticallyLaunchedCardScanFormDataHelper,
                paymentMethodMessagingPromotionsHelper = null,
                isNfcScanningAvailable = isNfcScanningAvailable,
            )
        ) ?: emptyList()

        transition(
            to = CustomerSheetViewState.AddPaymentMethod(
                paymentMethodCode = paymentMethodCode,
                supportedPaymentMethods = supportedPaymentMethods,
                formFieldValues = null,
                formElements = formElements,
                formArguments = formArguments,
                usBankAccountFormArguments = createDefaultUsBankArguments(
                    stripeIntent,
                    paymentMethodMetadata,
                ),
                draftPaymentSelection = null,
                enabled = true,
                isProcessing = false,
                isFirstPaymentMethod = isFirstPaymentMethod,
                primaryButtonLabel = R.string.stripe_paymentsheet_save.resolvableString,
                primaryButtonEnabled = false,
                customPrimaryButtonUiState = null,
                bankAccountSelection = null,
                errorReporter = errorReporter,
            ),
            reset = isFirstPaymentMethod
        )
    }

    private fun createDefaultUsBankArguments(
        stripeIntent: StripeIntent?,
        paymentMethodMetadata: PaymentMethodMetadata,
    ): USBankAccountFormArguments {
        return USBankAccountFormArguments(
            requiresBillingAddressForAutomaticTax = false,
            instantDebits = false,
            incentive = null,
            linkMode = null,
            showCheckbox = false,
            onBehalfOf = null,
            isCompleteFlow = false,
            primaryButtonIcon = stateFlowOf(PrimaryButtonIcon.None),
            isPaymentFlow = false,
            stripeIntentId = stripeIntent?.id,
            clientSecret = stripeIntent?.clientSecret,
            // Customer Sheet never uses a Checkout Session, so its deferred setups always use automatic.
            // SetupIntents with a client secret ignore this value.
            verificationMethod = VerificationMethodParam.Automatic,
            shippingDetails = null,
            draftPaymentSelection = null,
            onMandateTextChanged = { mandate, showAbove ->
                handleViewAction(CustomerSheetViewAction.OnUpdateMandateText(mandate, showAbove))
            },
            onLinkedBankAccountChanged = {
                handleViewAction(CustomerSheetViewAction.OnBankAccountSelectionChanged(it))
            },
            onUpdatePrimaryButtonUIState = {
                handleViewAction(CustomerSheetViewAction.OnUpdateCustomButtonUIState(it))
            },
            hostedSurface = CollectBankAccountLauncher.HOSTED_SURFACE_CUSTOMER_SHEET,
            themeMode = paymentMethodMetadata.appearance.themeMode,
            onUpdatePrimaryButtonState = { /* no-op, CustomerSheetScreen does not use PrimaryButton.State */ },
            onError = { error ->
                handleViewAction(CustomerSheetViewAction.OnFormError(error))
            },
            onFormCompleted = { /* no-op, CustomerSheetScreen does not send AnalyticEvent */ },
            onAnalyticsEvent = { /* no-op, CustomerSheetScreen does not send AnalyticEvent */ },
            setAsDefaultPaymentMethodEnabled = false,
            financialConnectionsAvailability = GetFinancialConnectionsAvailability(elementsSession = null),
            setAsDefaultMatchesSaveForFutureUse = FORM_ELEMENT_SET_DEFAULT_MATCHES_SAVE_FOR_FUTURE_DEFAULT_VALUE,
            autocompleteAddressInteractorFactory = null,
            termsDisplay = PaymentSheet.TermsDisplay.AUTOMATIC,
            sellerBusinessName = null,
            forceSetupFutureUseBehavior = false,
            clientAttributionMetadata = paymentMethodMetadata.clientAttributionMetadata,
            apiConfiguration = paymentMethodMetadata.apiConfiguration,
        )
    }

    private fun updateCustomButtonUIState(callback: (PrimaryButton.UIState?) -> PrimaryButton.UIState?) {
        updateViewState<CustomerSheetViewState.AddPaymentMethod> {
            val uiState = callback(it.customPrimaryButtonUiState)
            if (uiState != null) {
                it.copy(
                    primaryButtonEnabled = uiState.enabled,
                    customPrimaryButtonUiState = uiState,
                )
            } else {
                val enabled = it.paymentMethodCode == USBankAccount.code || it.formFieldValues != null

                it.copy(
                    primaryButtonEnabled = enabled && !it.isProcessing,
                    customPrimaryButtonUiState = null,
                )
            }
        }
    }

    private fun updateMandateText(mandateText: ResolvableString?, showAbove: Boolean) {
        updateViewState<CustomerSheetViewState.AddPaymentMethod> {
            it.copy(
                mandateText = mandateText,
                showMandateAbovePrimaryButton = showAbove,
            )
        }
    }

    private fun onCollectUSBankAccountResult(
        paymentSelection: PaymentSelection.New.USBankAccount?,
    ) {
        updateViewState<CustomerSheetViewState.AddPaymentMethod> {
            it.copy(
                bankAccountSelection = paymentSelection,
                primaryButtonLabel = if (paymentSelection != null) {
                    R.string.stripe_paymentsheet_save.resolvableString
                } else {
                    UiCoreR.string.stripe_continue_button_label.resolvableString
                },
            )
        }
    }

    private fun onCardNumberInputCompleted() {
        eventReporter.onCardNumberCompleted()
    }

    private fun onAnalyticsEvent(event: AnalyticsEvent) {
        eventReporter.onAnalyticsEvent(event)
    }

    private fun onCardScanEvent(event: CardScanEvent) {
        eventReporter.onCardScanEvent(event)
    }

    private fun onNfcScanButtonShown() {
        eventReporter.onNfcScanButtonShown()
    }

    private fun onDisallowedCardBrandEntered(brand: CardBrand) {
        eventReporter.onDisallowedCardBrandEntered(brand)
    }

    private fun onFormError(error: ResolvableString?) {
        updateViewState<CustomerSheetViewState.AddPaymentMethod> {
            it.copy(
                errorMessage = error
            )
        }
    }

    private fun onCancelCloseForm() {
        updateViewState<CustomerSheetViewState.AddPaymentMethod> {
            it.copy(
                displayDismissConfirmationModal = false,
            )
        }
    }

    private fun setCustomerState(update: (CustomerState) -> CustomerState) {
        customerState.value = update(customerState.value)
    }

    private fun setSelectionConfirmationState(update: (SelectionConfirmationState) -> SelectionConfirmationState) {
        selectionConfirmationState.value = update(selectionConfirmationState.value)
    }

    private fun savePaymentMethod(
        paymentMethodCreateParams: PaymentMethodCreateParams,
        metadata: PaymentMethodMetadata,
        integrationMetadata: IntegrationMetadata.CustomerSheet,
    ) {
        viewModelScope.launch(workContext) {
            confirmationHandler.start(
                arguments = ConfirmationHandler.Args(
                    confirmationOption = PaymentMethodConfirmationOption.New(
                        createParams = paymentMethodCreateParams,
                        optionsParams = null,
                        extraParams = null,
                        shouldSave = true,
                    ),
                    paymentMethodMetadata = metadata,
                    statusBarColor = statusBarColor,
                )
            )

            when (val result = confirmationHandler.awaitResult()) {
                is ConfirmationHandler.Result.Succeeded ->
                    onSavePaymentMethodSuccess(result.intent, integrationMetadata)
                is ConfirmationHandler.Result.Failed -> onSavePaymentMethodFailed(result.message, integrationMetadata)
                is ConfirmationHandler.Result.Canceled,
                null -> onSavePaymentMethodCancel()
            }
        }
    }

    private suspend fun onSavePaymentMethodSuccess(
        intent: StripeIntent,
        integrationMetadata: IntegrationMetadata.CustomerSheet,
    ) {
        val analyticsAttachmentStyle = integrationMetadata.attachmentStyle.toAnalyticsStyle()

        intent.paymentMethod?.let { paymentMethod ->
            if (paymentMethod.isUnverifiedUSBankAccount()) {
                _result.tryEmit(
                    InternalCustomerSheetResult.Selected(
                        paymentSelection = PaymentSelection.Saved(paymentMethod),
                        appearance = configuration.appearance
                    )
                )
            } else {
                eventReporter.onAttachPaymentMethodSucceeded(analyticsAttachmentStyle)
                refreshAndUpdatePaymentMethods(paymentMethod)
            }
        } ?: run {
            eventReporter.onAttachPaymentMethodFailed(analyticsAttachmentStyle)

            withContext(viewModelScope.coroutineContext) {
                updateViewState<CustomerSheetViewState.AddPaymentMethod> {
                    it.copy(
                        enabled = true,
                        isProcessing = false,
                        primaryButtonEnabled = it.formFieldValues != null,
                    )
                }
            }
        }
    }

    private suspend fun onSavePaymentMethodFailed(
        message: ResolvableString?,
        integrationMetadata: IntegrationMetadata.CustomerSheet,
    ) {
        eventReporter.onAttachPaymentMethodFailed(integrationMetadata.attachmentStyle.toAnalyticsStyle())

        withContext(viewModelScope.coroutineContext) {
            updateViewState<CustomerSheetViewState.AddPaymentMethod> {
                it.copy(
                    isProcessing = false,
                    primaryButtonEnabled = it.formFieldValues != null,
                    errorMessage = message,
                )
            }
        }
    }

    private suspend fun onSavePaymentMethodCancel() {
        withContext(viewModelScope.coroutineContext) {
            updateViewState<CustomerSheetViewState.AddPaymentMethod> {
                it.copy(
                    enabled = true,
                    isProcessing = false,
                    primaryButtonEnabled = it.formFieldValues != null,
                )
            }
        }
    }

    private suspend fun refreshAndUpdatePaymentMethods(
        newPaymentMethod: PaymentMethod
    ) {
        withContext(viewModelScope.coroutineContext) {
            awaitPaymentMethodDataSource().retrievePaymentMethods().onSuccess { paymentMethods ->
                errorReporter.report(
                    ErrorReporter.SuccessEvent.CUSTOMER_SHEET_PAYMENT_METHODS_REFRESH_SUCCESS,
                )

                setCustomerState { state ->
                    val selection = paymentMethods.find { paymentMethod ->
                        newPaymentMethod.id == paymentMethod.id
                    }?.let {
                        PaymentSelection.Saved(it)
                    } ?: state.currentSelection
                    val filteredPaymentMethods = paymentMethods.filter { paymentMethod ->
                        paymentMethod.card?.let { card ->
                            PaymentSheetCardBrandFilter(configuration.cardBrandAcceptance).isAccepted(card.brand)
                        } ?: true
                    }
                    state.copy(
                        paymentMethods = sortPaymentMethods(
                            filteredPaymentMethods,
                            selection as? PaymentSelection.Saved
                        ),
                        currentSelection = selection,
                    )
                }

                transition(
                    to = selectPaymentMethodState.value,
                    reset = true,
                )
            }.onFailure { exception, _ ->
                errorReporter.report(
                    ErrorReporter.ExpectedErrorEvent.CUSTOMER_SHEET_PAYMENT_METHODS_REFRESH_FAILURE,
                    StripeException.create(exception),
                )

                onDismissed()
            }
        }
    }

    private fun selectSavedPaymentMethod(savedPaymentSelection: PaymentSelection.Saved?) {
        val syncDefaultEnabled = customerState.value.metadata?.customerMetadata?.isPaymentMethodSetAsDefaultEnabled

        viewModelScope.launch {
            withContext(workContext) {
                awaitSavedSelectionDataSource().setSavedSelection(
                    savedPaymentSelection?.toSavedSelection(),
                    shouldSyncDefault = syncDefaultEnabled == true,
                )
            }.onSuccess {
                confirmPaymentSelection(
                    paymentSelection = savedPaymentSelection,
                    type = savedPaymentSelection?.paymentMethod?.type?.code,
                    syncDefaultEnabled = syncDefaultEnabled,
                )
            }.onFailure { cause, displayMessage ->
                confirmPaymentSelectionError(
                    paymentSelection = savedPaymentSelection,
                    type = savedPaymentSelection?.paymentMethod?.type?.code,
                    cause = cause,
                    displayMessage = displayMessage,
                    syncDefaultEnabled = syncDefaultEnabled,
                )
            }
        }
    }

    private fun selectGooglePay() {
        val syncDefaultEnabled = customerState.value.metadata?.customerMetadata?.isPaymentMethodSetAsDefaultEnabled

        viewModelScope.launch(workContext) {
            awaitSavedSelectionDataSource().setSavedSelection(SavedSelection.GooglePay, shouldSyncDefault = false)
                .onSuccess {
                    confirmPaymentSelection(
                        paymentSelection = PaymentSelection.GooglePay,
                        type = "google_pay",
                        syncDefaultEnabled = syncDefaultEnabled,
                    )
                }.onFailure { cause, displayMessage ->
                    confirmPaymentSelectionError(
                        paymentSelection = PaymentSelection.GooglePay,
                        type = "google_pay",
                        cause = cause,
                        displayMessage = displayMessage,
                        syncDefaultEnabled = syncDefaultEnabled,
                    )
                }
        }
    }

    private fun confirmPaymentSelection(
        paymentSelection: PaymentSelection?,
        type: String?,
        syncDefaultEnabled: Boolean?,
    ) {
        type?.let {
            eventReporter.onConfirmPaymentMethodSucceeded(
                type = type,
                syncDefaultEnabled = syncDefaultEnabled,
                hasCardArt = paymentSelection.hasCardArt(),
            )
        }
        _result.tryEmit(
            InternalCustomerSheetResult.Selected(
                paymentSelection = paymentSelection,
                appearance = configuration.appearance
            )
        )
    }

    private fun confirmPaymentSelectionError(
        paymentSelection: PaymentSelection?,
        type: String?,
        syncDefaultEnabled: Boolean?,
        cause: Throwable,
        displayMessage: String?
    ) {
        type?.let {
            eventReporter.onConfirmPaymentMethodFailed(
                type = type,
                syncDefaultEnabled = syncDefaultEnabled,
                hasCardArt = paymentSelection.hasCardArt(),
            )
        }
        logger.error(
            msg = "Failed to persist payment selection: $paymentSelection",
            t = cause,
        )
        setSelectionConfirmationState { state ->
            state.copy(
                isConfirming = false,
                error = displayMessage,
            )
        }
    }

    private fun transition(to: CustomerSheetViewState, reset: Boolean = false) {
        when (to) {
            is CustomerSheetViewState.AddPaymentMethod ->
                eventReporter.onScreenPresented(CustomerSheetEventReporter.Screen.AddPaymentMethod)
            is CustomerSheetViewState.SelectPaymentMethod ->
                eventReporter.onScreenPresented(CustomerSheetEventReporter.Screen.SelectPaymentMethod)
            is CustomerSheetViewState.UpdatePaymentMethod ->
                eventReporter.onScreenPresented(CustomerSheetEventReporter.Screen.EditPaymentMethod)
            else -> {}
        }

        backStack.update {
            if (reset) listOf(to) else it + to
        }
    }

    private inline fun <reified T : CustomerSheetViewState> updateViewState(transform: (T) -> T) {
        backStack.update { currentBackStack ->
            currentBackStack.map {
                if (it is T) {
                    transform(it)
                } else {
                    it
                }
            }
        }
    }

    private fun IntegrationMetadata.CustomerSheet.AttachmentStyle.toAnalyticsStyle():
        CustomerSheetEventReporter.AddPaymentMethodStyle {
        return when (this) {
            IntegrationMetadata.CustomerSheet.AttachmentStyle.SetupIntent ->
                CustomerSheetEventReporter.AddPaymentMethodStyle.SetupIntent
            IntegrationMetadata.CustomerSheet.AttachmentStyle.CreateAttach ->
                CustomerSheetEventReporter.AddPaymentMethodStyle.CreateAttach
        }
    }

    private suspend fun awaitPaymentMethodDataSource(): CustomerSheetPaymentMethodDataSource {
        return paymentMethodDataSourceProvider.await()
    }

    private suspend fun awaitSavedSelectionDataSource(): CustomerSheetSavedSelectionDataSource {
        return savedSelectionDataSourceProvider.await()
    }

    private val CustomerSheetViewState.eventReporterScreen: CustomerSheetEventReporter.Screen?
        get() = when (this) {
            is CustomerSheetViewState.AddPaymentMethod -> CustomerSheetEventReporter.Screen.AddPaymentMethod
            is CustomerSheetViewState.SelectPaymentMethod -> CustomerSheetEventReporter.Screen.SelectPaymentMethod
            is CustomerSheetViewState.UpdatePaymentMethod -> CustomerSheetEventReporter.Screen.EditPaymentMethod
            else -> null
        }

    private data class CustomerState(
        val paymentMethods: List<PaymentMethod>,
        val currentSelection: PaymentSelection?,
        val metadata: PaymentMethodMetadata?,
        val permissions: CustomerPermissions,
        val configuration: CustomerSheet.Configuration,
    ) {
        val canRemove = when (paymentMethods.size) {
            0 -> false
            1 -> permissions.canRemoveLastPaymentMethod && permissions.canRemovePaymentMethods
            else -> permissions.canRemovePaymentMethods
        }

        val canUpdateCardExpiryAndBillingDetails = permissions.canUpdateCardExpiryAndBillingDetails
        val cbcEligibility = metadata?.cbcEligibility ?: CardBrandChoiceEligibility.Ineligible

        val canEdit = canRemove || paymentMethods.any { method ->
            isModifiable(
                paymentMethod = method,
                canUpdateCardExpiryAndBillingDetails = canUpdateCardExpiryAndBillingDetails,
                canChangeCbc = cbcEligibility is CardBrandChoiceEligibility.Eligible,
            )
        }

        val canShowSavedPaymentMethods = paymentMethods.isNotEmpty() || shouldShowGooglePay(metadata)
    }

    private data class SelectionConfirmationState(
        val isConfirming: Boolean,
        val error: String?,
    )

    override fun onCleared() {
        customViewModelScope.cancel()
        super.onCleared()
    }

    internal companion object {
        const val REMOVAL_TRANSITION_DELAY = 50L

        fun shouldShowGooglePay(paymentMethodMetadata: PaymentMethodMetadata?): Boolean {
            return paymentMethodMetadata?.isGooglePayReady == true &&
                paymentMethodMetadata.customerMetadata?.isPaymentMethodSetAsDefaultEnabled != true
        }
    }

    class Factory(
        private val args: CustomerSheetContract.Args,
    ) : ViewModelProvider.Factory {

        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>, extras: CreationExtras): T {
            val component = DaggerCustomerSheetViewModelComponent.factory()
                .create(
                    application = extras.requireApplication(),
                    configuration = args.configuration,
                    args = args,
                    integrationType = args.integrationType,
                    savedStateHandle = extras.createSavedStateHandle(),
                )

            return component.viewModel as T
        }
    }
}
