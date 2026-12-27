package com.stripe.android.paymentsheet

import androidx.activity.result.ActivityResultCaller
import androidx.annotation.VisibleForTesting
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.createSavedStateHandle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.CreationExtras
import com.stripe.android.DefaultCardBrandFilter
import com.stripe.android.DefaultCardFundingFilter
import com.stripe.android.analytics.SessionSavedStateHandler
import com.stripe.android.cards.CardAccountRangeRepository
import com.stripe.android.common.analytics.experiment.PrimaryButtonExperiment
import com.stripe.android.common.exception.stripeErrorMessage
import com.stripe.android.common.model.asCommonConfiguration
import com.stripe.android.common.nfcscan.IsNfcScanningAvailable
import com.stripe.android.common.taptoadd.TapToAddHelper
import com.stripe.android.common.taptoadd.TapToAddMode
import com.stripe.android.common.taptoadd.TapToAddNextStep
import com.stripe.android.core.Logger
import com.stripe.android.core.exception.StripeException
import com.stripe.android.core.injection.IOContext
import com.stripe.android.core.injection.ViewModelScope
import com.stripe.android.core.strings.ResolvableString
import com.stripe.android.core.utils.requireApplication
import com.stripe.android.googlepaylauncher.GooglePayEnvironment
import com.stripe.android.googlepaylauncher.GooglePayPaymentMethodLauncher
import com.stripe.android.link.LinkExpressMode
import com.stripe.android.link.account.LinkAccountHolder
import com.stripe.android.lpmfoundations.paymentmethod.PaymentMethodMetadata
import com.stripe.android.lpmfoundations.paymentmethod.PaymentMethodOrientation
import com.stripe.android.lpmfoundations.paymentmethod.PaymentMethodsResolver
import com.stripe.android.lpmfoundations.paymentmethod.WalletType
import com.stripe.android.lpmfoundations.paymentmethod.paymentMethodOrientation
import com.stripe.android.model.LinkBrand
import com.stripe.android.model.PaymentMethodOptionsParams
import com.stripe.android.model.SetupIntent
import com.stripe.android.paymentelement.bootstrap.Bootstrappable
import com.stripe.android.paymentelement.confirmation.ConfirmationHandler
import com.stripe.android.paymentelement.confirmation.gpay.GooglePayConfirmationOption
import com.stripe.android.paymentelement.confirmation.intent.DeferredIntentConfirmationType
import com.stripe.android.paymentelement.confirmation.intent.DeferredIntentConfirmationTypeKey
import com.stripe.android.paymentelement.confirmation.link.LinkConfirmationOption
import com.stripe.android.paymentelement.confirmation.toConfirmationOption
import com.stripe.android.payments.core.analytics.ErrorReporter
import com.stripe.android.paymentsheet.addresselement.StripeAutocompleteRepository
import com.stripe.android.paymentsheet.addresselement.analytics.AddressLauncherEventReporter
import com.stripe.android.paymentsheet.analytics.EventReporter
import com.stripe.android.paymentsheet.analytics.PaymentSheetConfirmationError
import com.stripe.android.paymentsheet.analytics.persistBillingAnalytics
import com.stripe.android.paymentsheet.analytics.reportBillingAddressCompleted
import com.stripe.android.paymentsheet.cvcrecollection.CvcRecollectionHandler
import com.stripe.android.paymentsheet.featuredinstitutions.FeaturedInstitutionsHelper
import com.stripe.android.paymentsheet.injection.DaggerPaymentSheetLauncherComponent
import com.stripe.android.paymentsheet.model.PaymentSelection
import com.stripe.android.paymentsheet.model.PaymentSheetViewState
import com.stripe.android.paymentsheet.model.isLink
import com.stripe.android.paymentsheet.navigation.PaymentSheetScreen
import com.stripe.android.paymentsheet.paymentdatacollection.cvcrecollection.Args
import com.stripe.android.paymentsheet.paymentdatacollection.cvcrecollection.CvcCompletionState
import com.stripe.android.paymentsheet.paymentdatacollection.cvcrecollection.CvcRecollectionInteractor
import com.stripe.android.paymentsheet.repositories.SavedPaymentMethodRepository
import com.stripe.android.paymentsheet.state.PaymentElementLoader
import com.stripe.android.paymentsheet.state.PaymentSheetState
import com.stripe.android.paymentsheet.state.WalletsProcessingState
import com.stripe.android.paymentsheet.state.WalletsState
import com.stripe.android.paymentsheet.ui.DefaultAddPaymentMethodInteractor
import com.stripe.android.paymentsheet.ui.DefaultSelectSavedPaymentMethodsInteractor
import com.stripe.android.paymentsheet.utils.asGooglePayButtonType
import com.stripe.android.paymentsheet.utils.toConfirmationError
import com.stripe.android.paymentsheet.verticalmode.VerticalModeInitialScreenFactory
import com.stripe.android.paymentsheet.viewmodels.BaseSheetViewModel
import com.stripe.android.paymentsheet.viewmodels.PrimaryButtonUiStateMapper
import com.stripe.android.uicore.utils.combineAsStateFlow
import com.stripe.android.uicore.utils.mapAsStateFlow
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.coroutines.CoroutineContext

@Suppress("LargeClass")
@Singleton
internal class PaymentSheetViewModel @Inject internal constructor(
    internal val args: PaymentSheetContract.Args,
    eventReporter: EventReporter,
    private val paymentElementLoader: PaymentElementLoader,
    savedPaymentMethodRepository: SavedPaymentMethodRepository,
    private val logger: Logger,
    @IOContext workContext: CoroutineContext,
    savedStateHandle: SavedStateHandle,
    linkHandler: LinkHandler,
    private val confirmationHandler: ConfirmationHandler,
    cardAccountRangeRepositoryFactory: CardAccountRangeRepository.Factory,
    errorReporter: ErrorReporter,
    internal val cvcRecollectionHandler: CvcRecollectionHandler,
    private val cvcRecollectionInteractorFactory: CvcRecollectionInteractor.Factory,
    tapToAddHelperFactory: TapToAddHelper.Factory,
    override val isNfcScanningAvailable: IsNfcScanningAvailable,
    mode: EventReporter.Mode,
    primaryButtonExperiment: PrimaryButtonExperiment,
    customerStateHolderFactory: CustomerStateHolder.Factory,
    @ViewModelScope customViewModelScope: CoroutineScope,
    private val featuredInstitutionsHelper: FeaturedInstitutionsHelper,
    linkAccountHolder: LinkAccountHolder,
    stripeAutocompleteRepository: StripeAutocompleteRepository,
    addressLauncherEventReporter: AddressLauncherEventReporter,
    private val bootstrappable: Bootstrappable,
) : BaseSheetViewModel(
    config = args.config,
    eventReporter = eventReporter,
    savedPaymentMethodRepository = savedPaymentMethodRepository,
    workContext = workContext,
    savedStateHandle = savedStateHandle,
    linkHandler = linkHandler,
    cardAccountRangeRepositoryFactory = cardAccountRangeRepositoryFactory,
    isCompleteFlow = true,
    mode = mode,
    customerStateHolderFactory = customerStateHolderFactory,
    customViewModelScope = customViewModelScope,
    linkAccountHolder = linkAccountHolder,
    errorReporter = errorReporter,
    stripeAutocompleteRepository = stripeAutocompleteRepository,
    addressLauncherEventReporter = addressLauncherEventReporter,
) {
    private val primaryButtonUiStateMapper = PrimaryButtonUiStateMapper(
        config = config,
        primaryButtonExperiment = primaryButtonExperiment,
        currentScreenFlow = navigationHandler.currentScreen,
        buttonsEnabledFlow = buttonsEnabled,
        paymentMethodMetadataFlow = paymentMethodMetadata,
        selectionFlow = selection,
        customPrimaryButtonUiStateFlow = customPrimaryButtonUiState,
        cvcCompleteFlow = cvcRecollectionCompleteFlow,
        onClick = {
            selection.value?.let { paymentSelection ->
                eventReporter.onPressConfirmButton(paymentSelection)
            }
            checkout()
        },
        onDisabledClick = ::onDisabledClick,
    )

    override val tapToAddHelper = tapToAddHelperFactory.create(
        coroutineScope = viewModelScope,
        tapToAddMode = TapToAddMode.Complete,
        updateSelection = ::updateSelection,
        customerStateHolder = customerStateHolder,
        linkSignupMode = paymentMethodMetadata.mapAsStateFlow { it?.linkState?.signupMode },
        statusBarColor = args.statusBarColor,
    )

    private val _paymentSheetResult = MutableSharedFlow<PaymentSheetResult>(replay = 1)
    internal val paymentSheetResult: SharedFlow<PaymentSheetResult> = _paymentSheetResult

    @VisibleForTesting
    internal val viewState = MutableStateFlow<PaymentSheetViewState?>(null)

    internal var checkoutIdentifier: CheckoutIdentifier = CheckoutIdentifier.SheetBottomBuy

    val buyButtonState: StateFlow<PaymentSheetViewState?> = viewState.mapAsStateFlow { viewState ->
        mapViewStateToCheckoutIdentifier(viewState, CheckoutIdentifier.SheetBottomBuy)
    }

    private var inProgressSelection: PaymentSelection?
        get() = savedStateHandle[IN_PROGRESS_SELECTION]
        set(value) {
            savedStateHandle[IN_PROGRESS_SELECTION] = value
        }

    private val isConfirmingWithLinkExpress: Boolean
        get() = (inProgressSelection as? PaymentSelection.Link)?.linkExpressMode
            ?.let { it != LinkExpressMode.DISABLED }
            ?: false

    override var newPaymentSelection: NewPaymentOptionSelection? = null

    @VisibleForTesting
    internal val googlePayLauncherConfig: GooglePayPaymentMethodLauncher.Config?
        get() = args.googlePayConfig?.let { config ->
            if (config.currencyCode == null && paymentMethodMetadata.value?.stripeIntent is SetupIntent) {
                logger.warning(
                    "GooglePayConfiguration.currencyCode is required in order to use " +
                        "Google Pay when processing a Setup Intent"
                )
                null
            } else {
                GooglePayPaymentMethodLauncher.Config(
                    environment = when (config.environment) {
                        PaymentSheet.GooglePayConfiguration.Environment.Production ->
                            GooglePayEnvironment.Production
                        else ->
                            GooglePayEnvironment.Test
                    },
                    merchantCountryCode = config.countryCode,
                    merchantName = this.config.merchantDisplayName,
                    isEmailRequired = args.config.billingDetailsCollectionConfiguration.collectsEmail,
                    billingAddressConfig = args.config.billingDetailsCollectionConfiguration.toBillingAddressConfig(),
                    additionalEnabledNetworks = args.config.googlePay?.additionalEnabledNetworks ?: emptyList()
                )
            }
        }

    override val primaryButtonUiState = primaryButtonUiStateMapper.forCompleteFlow()

    override val error: StateFlow<ResolvableString?> = buyButtonState.mapAsStateFlow { it?.errorMessage?.message }

    override val walletsState: StateFlow<WalletsState?> = combineAsStateFlow(
        linkHandler.isLinkEnabled,
        linkHandler.linkConfigurationCoordinator.emailFlow,
        linkHandler.linkConfigurationCoordinator.accountFlow,
        buttonsEnabled,
        paymentMethodMetadata,
    ) { isLinkAvailable, linkEmail, account, buttonsEnabled, paymentMethodMetadata ->
        val linkBrand = paymentMethodMetadata?.effectiveLinkBrand(account) ?: LinkBrand.Link
        WalletsState.create(
            isLinkAvailable = isLinkAvailable == true && paymentMethodMetadata?.shouldShowLinkButton == true,
            linkEmail = linkEmail,
            isGooglePayReady = paymentMethodMetadata?.isGooglePayReady == true,
            apiConfiguration = paymentMethodMetadata?.apiConfiguration,
            buttonsEnabled = buttonsEnabled,
            paymentMethodTypes = paymentMethodMetadata?.let(PaymentMethodsResolver::create)?.supportedTypes.orEmpty(),
            googlePayLauncherConfig = googlePayLauncherConfig,
            googlePayButtonType = args.googlePayConfig?.buttonType.asGooglePayButtonType,
            onGooglePayPressed = this::checkoutWithGooglePay,
            onLinkPressed = { checkoutWithLink(linkBrand) },
            isSetupIntent = paymentMethodMetadata?.stripeIntent is SetupIntent,
            walletsAllowedInHeader = WalletType.entries, // PaymentSheet: all wallets in header
            cardFundingFilter = paymentMethodMetadata?.cardFundingFilter ?: DefaultCardFundingFilter,
            cardBrandFilter = paymentMethodMetadata?.cardBrandFilter ?: DefaultCardBrandFilter,
            linkBrand = linkBrand,
        )
    }

    override val walletsProcessingState: StateFlow<WalletsProcessingState?> = viewState.mapAsStateFlow { vs ->
        when (val viewState = mapViewStateToCheckoutIdentifier(vs, CheckoutIdentifier.SheetTopWallet)) {
            null -> null
            is PaymentSheetViewState.Reset -> WalletsProcessingState.Idle(
                error = viewState.errorMessage?.message
            )
            is PaymentSheetViewState.StartProcessing -> {
                if (isConfirmingWithLinkExpress) {
                    // Keep showing the standard loading view to avoid too many UI changes
                    WalletsProcessingState.Idle(error = null)
                } else {
                    WalletsProcessingState.Processing
                }
            }
            is PaymentSheetViewState.FinishProcessing -> WalletsProcessingState.Completed(viewState.onComplete)
        }
    }

    internal val contentVisible: StateFlow<Boolean> = confirmationHandler.state.mapAsStateFlow { it.contentVisible }

    init {
        SessionSavedStateHandler.attachTo(this, savedStateHandle)

        viewModelScope.launch(workContext) {
            loadPaymentSheetState()
        }

        viewModelScope.launch {
            tapToAddHelper.nextStep.collect { result ->
                when (result) {
                    is TapToAddNextStep.ConfirmSavedPaymentMethod -> {
                        val paymentMethodMetadata = paymentMethodMetadata.value ?: return@collect
                        val savedPaymentMethodConfirmScreen = PaymentSheetScreen.SavedPaymentMethodConfirm.create(
                            paymentMethodMetadata = paymentMethodMetadata,
                            initialSelection = result.paymentSelection,
                            viewModel = this@PaymentSheetViewModel,
                        )
                        val newScreens = determineInitialBackStack(
                            paymentMethodMetadata,
                            customerStateHolder,
                        ).plus(savedPaymentMethodConfirmScreen)
                        navigationHandler.resetTo(newScreens)
                    }
                    is TapToAddNextStep.ShowSavedPaymentMethods -> {
                        val paymentMethodMetadata = paymentMethodMetadata.value ?: return@collect
                        navigateToInitialScreens(paymentMethodMetadata)
                    }
                    TapToAddNextStep.Complete -> {
                        _paymentSheetResult.tryEmit(PaymentSheetResult.Completed())
                    }
                    is TapToAddNextStep.Continue -> {
                        errorReporter.report(
                            ErrorReporter.UnexpectedErrorEvent.TAP_TO_ADD_PAYMENT_SHEET_RECEIVED_CONTINUE_RESULT,
                        )
                    }
                }
            }
        }
    }

    private suspend fun loadPaymentSheetState() {
        val result = withContext(workContext) {
            paymentElementLoader.load(
                initializationMode = args.initializationMode,
                integrationConfiguration = PaymentElementLoader.Configuration.PaymentSheet(args.config),
                metadata = PaymentElementLoader.Metadata(
                    isReloadingAfterProcessDeath = confirmationHandler.hasReloadedFromProcessDeath,
                    initializedViaCompose = args.initializedViaCompose,
                )
            )
        }

        result.fold(
            onSuccess = { handlePaymentSheetStateLoaded(PaymentSheetState.Full(it)) },
            onFailure = { handlePaymentSheetStateLoadFailure(it) },
        )
    }

    private fun handlePaymentSheetStateLoadFailure(error: Throwable) {
        setPaymentMethodMetadata(null)
        onFatal(error)
    }

    private suspend fun handlePaymentSheetStateLoaded(state: PaymentSheetState.Full) {
        val pendingResult = confirmationHandler.awaitResult()

        if (pendingResult is ConfirmationHandler.Result.Succeeded) {
            // If we just received a transaction result after process death, we don't error. Instead, we dismiss
            // PaymentSheet and return a `Completed` result to the caller.
            handlePaymentCompleted(
                deferredIntentConfirmationType = pendingResult.metadata[DeferredIntentConfirmationTypeKey],
                finishImmediately = true,
                intentId = pendingResult.intent.id,
            )
        } else if (state.validationError != null) {
            if (confirmationHandler.hasReloadedFromProcessDeath && state.stripeIntent.isConfirmed) {
                // The payment that was in progress before process death went through, but we either didn't receive its
                // result in time or its status couldn't be checked. The loaded intent has the final status, so return
                // `Completed` here as well.
                handlePaymentCompleted(
                    deferredIntentConfirmationType = null,
                    finishImmediately = true,
                    intentId = state.stripeIntent.id,
                )
            } else {
                handlePaymentSheetStateLoadFailure(state.validationError)
            }
        } else {
            initializeWithState(state)
            bootstrappable.bootstrap(state.paymentMethodMetadata)
        }
    }

    private suspend fun initializeWithState(state: PaymentSheetState.Full) {
        withContext(Dispatchers.Main.immediate) {
            val shouldLaunchEagerly = linkHandler.setupLinkWithEagerLaunch(
                state = state.paymentMethodMetadata.linkState,
                customerPaymentMethods = state.customer?.paymentMethods.orEmpty(),
            )
            if (shouldLaunchEagerly) {
                checkoutWithLinkExpress(state.paymentMethodMetadata)
            }

            customerStateHolder.setCustomerState(state.customer)

            when (state.paymentSelection) {
                is PaymentSelection.GooglePay,
                is PaymentSelection.Link -> Unit
                else -> updateSelection(state.paymentSelection)
            }

            setPaymentMethodMetadata(state.paymentMethodMetadata)

            val pendingFailedPaymentResult = confirmationHandler.awaitResult()
                as? ConfirmationHandler.Result.Failed
            val errorMessage = pendingFailedPaymentResult?.cause?.stripeErrorMessage()

            if (!shouldLaunchEagerly) {
                initializeNavigationStateIfNeeded(
                    metadata = state.paymentMethodMetadata,
                    errorMessage = errorMessage,
                )
            }
        }

        viewModelScope.launch {
            confirmationHandler.state.collectLatest { state ->
                when (state) {
                    is ConfirmationHandler.State.Idle -> Unit
                    is ConfirmationHandler.State.Confirming -> {
                        startProcessing(checkoutIdentifier)

                        if (viewState.value !is PaymentSheetViewState.StartProcessing) {
                            startProcessing(checkoutIdentifier)
                        }
                    }
                    is ConfirmationHandler.State.Complete -> {
                        paymentMethodMetadata.value?.let {
                            initializeNavigationStateIfNeeded(metadata = it)
                        }
                        processConfirmationResult(state.result)
                    }
                }
            }
        }
    }

    private fun resetViewState(userErrorMessage: ResolvableString? = null) {
        viewState.value =
            PaymentSheetViewState.Reset(userErrorMessage?.let { PaymentSheetViewState.UserErrorMessage(it) })
        savedStateHandle[SAVE_PROCESSING] = false
    }

    private fun initializeNavigationStateIfNeeded(
        metadata: PaymentMethodMetadata,
        errorMessage: ResolvableString? = null
    ) {
        val currentScreen = navigationHandler.currentScreen.value
        if (currentScreen != PaymentSheetScreen.Loading) {
            // We already initialized the navigation state, so nothing else to do.
            return
        }

        resetViewState(errorMessage)
        navigateToInitialScreens(metadata)
    }

    private fun navigateToInitialScreens(metadata: PaymentMethodMetadata) {
        navigationHandler.resetTo(
            determineInitialBackStack(
                paymentMethodMetadata = metadata,
                customerStateHolder = customerStateHolder,
            )
        )
    }

    private fun startProcessing(checkoutIdentifier: CheckoutIdentifier) {
        this.checkoutIdentifier = checkoutIdentifier
        savedStateHandle[SAVE_PROCESSING] = true
        viewState.value = PaymentSheetViewState.StartProcessing
    }

    fun checkout() {
        val currentSelection = selection.value

        if (currentSelection is PaymentSelection.Saved && shouldLaunchCvcRecollectionScreen(currentSelection)) {
            launchCvcRecollection(currentSelection)
            return
        }
        checkout(currentSelection, CheckoutIdentifier.SheetBottomBuy)
    }

    fun checkoutWithGooglePay() {
        checkout(PaymentSelection.GooglePay, CheckoutIdentifier.SheetTopWallet)
    }

    @VisibleForTesting
    internal fun checkoutWithLink(linkBrand: LinkBrand) {
        checkout(
            PaymentSelection.Link(
                brand = linkBrand,
                linkExpressMode = LinkExpressMode.DISABLED
            ),
            CheckoutIdentifier.SheetTopWallet
        )
    }

    private fun checkoutWithLinkExpress(paymentMethodMetadata: PaymentMethodMetadata) {
        val linkBrand =
            paymentMethodMetadata.effectiveLinkBrand(linkHandler.linkConfigurationCoordinator.accountFlow.value)
        // We don't want to fall back to web on express mode if attestation
        // fails on payment sheet given the OTP shows on launch.
        checkout(
            PaymentSelection.Link(
                brand = linkBrand,
                linkExpressMode = LinkExpressMode.ENABLED_NO_WEB_FALLBACK,
            ),
            CheckoutIdentifier.SheetTopWallet
        )
    }

    private fun checkout(
        paymentSelection: PaymentSelection?,
        identifier: CheckoutIdentifier,
    ) {
        this.checkoutIdentifier = identifier

        confirmPaymentSelection(paymentSelection)
    }

    override fun handlePaymentMethodSelected(selection: PaymentSelection?) {
        if (selection != this.selection.value) {
            updateSelection(selection)
            selection?.let {
                eventReporter.onSelectPaymentOption(selection)
            }
        }
    }

    override fun clearErrorMessages() {
        if (viewState.value is PaymentSheetViewState.Reset) {
            viewState.value = PaymentSheetViewState.Reset(message = null)
        }
    }

    private fun launchCvcRecollection(selection: PaymentSelection.Saved) {
        cvcRecollectionHandler.launch(selection.paymentMethod) { cvcRecollectionData ->
            val interactor = cvcRecollectionInteractorFactory.create(
                args = Args(
                    lastFour = cvcRecollectionData.lastFour ?: "",
                    cardBrand = cvcRecollectionData.brand,
                    cvc = "",
                ),
                processing = processing,
                coroutineScope = viewModelScope,
            )
            viewModelScope.launch {
                interactor.cvcCompletionState.collectLatest(::handleCvcCompletionState)
            }
            navigationHandler.transitionTo(PaymentSheetScreen.CvcRecollection(interactor))
        }
    }

    private fun handleCvcCompletionState(completionState: CvcCompletionState) {
        (selection.value as? PaymentSelection.Saved)?.let {
            val paymentMethodOptionsParams = when (completionState) {
                is CvcCompletionState.Completed -> {
                    PaymentMethodOptionsParams.Card(
                        cvc = completionState.cvc,
                    )
                }
                CvcCompletionState.Incomplete -> {
                    PaymentMethodOptionsParams.Card(
                        cvc = "",
                    )
                }
            }
            updateSelection(
                selection = PaymentSelection.Saved(
                    paymentMethod = it.paymentMethod,
                    paymentMethodOptionsParams = paymentMethodOptionsParams
                )
            )
        }
    }

    /**
     * Used to set up any dependencies that require a reference to the current Activity.
     * Must be called from the Activity's `onCreate`.
     */
    override fun registerFromActivity(
        activityResultCaller: ActivityResultCaller,
        lifecycleOwner: LifecycleOwner,
    ) {
        confirmationHandler.register(activityResultCaller, lifecycleOwner)
    }

    @Suppress("ComplexCondition")
    private fun paymentSelectionWithCvcIfEnabled(paymentSelection: PaymentSelection?): PaymentSelection? {
        if (paymentSelection !is PaymentSelection.Saved) return paymentSelection
        return if (shouldAttachCvc(paymentSelection)) {
            val paymentMethodOptionsParams =
                (paymentSelection.paymentMethodOptionsParams as? PaymentMethodOptionsParams.Card)
                    ?: PaymentMethodOptionsParams.Card()
            val newSelection = paymentSelection.copy(
                paymentMethodOptionsParams = paymentMethodOptionsParams.copy(
                    cvc = cvcControllerFlow.value.fieldValue.value
                )
            )
            updateSelection(newSelection)
            newSelection
        } else {
            paymentSelection
        }
    }

    private fun onDisabledClick() {
        viewModelScope.launch {
            validationRequested.emit(Unit)
        }
    }

    private fun confirmPaymentSelection(paymentSelection: PaymentSelection?) {
        viewModelScope.launch(workContext) {
            val paymentMethodMetadata = awaitPaymentMethodMetadata()

            val confirmationOption = withContext(viewModelScope.coroutineContext) {
                inProgressSelection = paymentSelection
                savedStateHandle.persistBillingAnalytics(paymentSelection, autocompleteFilledAddress)

                paymentSelectionWithCvcIfEnabled(paymentSelection)
                    ?.toConfirmationOption(
                        configuration = config.asCommonConfiguration(),
                        linkConfiguration = linkHandler.linkConfiguration.value,
                        cardFundingFilter = paymentMethodMetadata.cardFundingFilter,
                    )
            }

            confirmationOption?.let { option ->
                confirmationHandler.start(
                    arguments = ConfirmationHandler.Args(
                        confirmationOption = option,
                        paymentMethodMetadata = paymentMethodMetadata,
                        statusBarColor = args.statusBarColor,
                    ),
                )
            } ?: run {
                inProgressSelection = null

                val message = paymentSelection?.let {
                    "Cannot confirm using a ${it::class.qualifiedName} payment selection!"
                } ?: "Cannot confirm without a payment selection!"

                val exception = IllegalStateException(message)

                val event = paymentSelection?.let {
                    ErrorReporter.UnexpectedErrorEvent.PAYMENT_SHEET_INVALID_PAYMENT_SELECTION_ON_CHECKOUT
                } ?: ErrorReporter.UnexpectedErrorEvent.PAYMENT_SHEET_NO_PAYMENT_SELECTION_ON_CHECKOUT

                errorReporter.report(event, StripeException.create(exception))

                withContext(viewModelScope.coroutineContext) {
                    processConfirmationResult(
                        ConfirmationHandler.Result.Failed(
                            cause = exception,
                            message = exception.stripeErrorMessage(),
                            type = ConfirmationHandler.Result.Failed.ErrorType.Internal,
                        )
                    )
                }
            }
        }
    }

    private fun handlePaymentFailed(
        error: PaymentSheetConfirmationError,
        message: ResolvableString
    ) {
        inProgressSelection?.let { paymentSelection ->
            eventReporter.onPaymentFailure(
                paymentSelection = paymentSelection,
                error = error,
            )
        }

        resetViewState(
            userErrorMessage = message
        )
    }

    private fun handlePaymentCompleted(
        deferredIntentConfirmationType: DeferredIntentConfirmationType?,
        finishImmediately: Boolean,
        intentId: String?,
    ) {
        val currentSelection = inProgressSelection
        currentSelection?.let { paymentSelection ->
            eventReporter.onPaymentSuccess(
                paymentSelection = paymentSelection,
                deferredIntentConfirmationType = deferredIntentConfirmationType,
                intentId = intentId,
            )
            savedStateHandle.reportBillingAddressCompleted(paymentSelection, eventReporter)
        }

        // Log out of Link to invalidate the token
        if (currentSelection != null && currentSelection.isLink) {
            linkHandler.logOut()
        }

        inProgressSelection = null

        if (finishImmediately) {
            _paymentSheetResult.tryEmit(PaymentSheetResult.Completed())
        } else {
            viewState.value = PaymentSheetViewState.FinishProcessing {
                _paymentSheetResult.tryEmit(PaymentSheetResult.Completed())
            }
        }
    }

    private fun processConfirmationResult(result: ConfirmationHandler.Result?) {
        when (result) {
            is ConfirmationHandler.Result.Succeeded -> handlePaymentCompleted(
                deferredIntentConfirmationType = result.metadata[DeferredIntentConfirmationTypeKey],
                finishImmediately = false,
                intentId = result.intent.id,
            )
            is ConfirmationHandler.Result.Failed -> processConfirmationFailure(result)
            is ConfirmationHandler.Result.Canceled,
            null -> resetViewState()
        }

        inProgressSelection = null
    }

    private fun processConfirmationFailure(failure: ConfirmationHandler.Result.Failed) {
        when (failure.type) {
            is ConfirmationHandler.Result.Failed.ErrorType.Transaction -> {
                failure.toConfirmationError()?.let { confirmationError ->
                    handlePaymentFailed(
                        error = confirmationError,
                        message = failure.message,
                    )
                }
            }
            ConfirmationHandler.Result.Failed.ErrorType.Fatal -> onFatal(failure.cause)
            ConfirmationHandler.Result.Failed.ErrorType.MerchantIntegration,
            ConfirmationHandler.Result.Failed.ErrorType.Internal -> onError(failure.message)
        }
    }

    private fun onFatal(throwable: Throwable) {
        logger.error("Payment Sheet error", throwable)
        _paymentSheetResult.tryEmit(PaymentSheetResult.Failed(throwable))
    }

    override fun onUserCancel() {
        eventReporter.onDismiss()
        _paymentSheetResult.tryEmit(PaymentSheetResult.Canceled())
    }

    override fun onError(error: ResolvableString?) = resetViewState(error)

    private fun determineInitialBackStack(
        paymentMethodMetadata: PaymentMethodMetadata,
        customerStateHolder: CustomerStateHolder,
    ): List<PaymentSheetScreen> {
        val isSinglePaymentMethodWithoutSavedPaymentMethods =
            PaymentMethodsResolver.create(paymentMethodMetadata).supportedTypes.size == 1 &&
                customerStateHolder.paymentMethods.value.isEmpty()
        if (
            paymentMethodMetadata.paymentMethodOrientation() == PaymentMethodOrientation.Vertical ||
            isSinglePaymentMethodWithoutSavedPaymentMethods
        ) {
            return VerticalModeInitialScreenFactory.create(
                viewModel = this,
                paymentMethodMetadata = paymentMethodMetadata,
                customerStateHolder = customerStateHolder,
                featuredInstitutionsHelper = featuredInstitutionsHelper,
            )
        }
        val hasPaymentMethods = customerStateHolder.paymentMethods.value.isNotEmpty()
        val target = if (hasPaymentMethods) {
            val interactor = DefaultSelectSavedPaymentMethodsInteractor.create(
                viewModel = this,
                paymentMethodMetadata = paymentMethodMetadata,
                customerStateHolder = customerStateHolder,
                savedPaymentMethodMutator = savedPaymentMethodMutator,
            )
            PaymentSheetScreen.SelectSavedPaymentMethods(
                interactor = interactor,
                cvcRecollectionState = getCvcRecollectionState()
            )
        } else {
            val interactor = DefaultAddPaymentMethodInteractor.create(
                viewModel = this,
                paymentMethodMetadata = paymentMethodMetadata,
            )
            PaymentSheetScreen.AddFirstPaymentMethod(interactor = interactor)
        }
        return listOf(target)
    }

    private suspend fun awaitPaymentMethodMetadata(): PaymentMethodMetadata {
        return paymentMethodMetadata.filterNotNull().first()
    }

    internal fun getCvcRecollectionState(): PaymentSheetScreen.SelectSavedPaymentMethods.CvcRecollectionState {
        return if (isCvcRecollectionEnabled()) {
            PaymentSheetScreen.SelectSavedPaymentMethods.CvcRecollectionState.Required(cvcControllerFlow)
        } else {
            PaymentSheetScreen.SelectSavedPaymentMethods.CvcRecollectionState.NotRequired
        }
    }

    private fun mapViewStateToCheckoutIdentifier(
        viewState: PaymentSheetViewState?,
        checkoutIdentifier: CheckoutIdentifier
    ): PaymentSheetViewState? {
        return if (this.checkoutIdentifier != checkoutIdentifier) {
            null
        } else {
            viewState
        }
    }

    internal class Factory(
        private val starterArgsSupplier: () -> PaymentSheetContract.Args,
    ) : ViewModelProvider.Factory {

        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>, extras: CreationExtras): T {
            val application = extras.requireApplication()
            val savedStateHandle = extras.createSavedStateHandle()
            val arguments = starterArgsSupplier()

            val component = DaggerPaymentSheetLauncherComponent.factory()
                .build(
                    application = application,
                    handle = savedStateHandle,
                    starterArgs = arguments,
                )

            return component.viewModel as T
        }
    }

    /**
     * This is the identifier of the caller of the [checkout] function.  It is used in
     * the observables of [viewState] to get state events related to it.
     */
    internal enum class CheckoutIdentifier {
        SheetTopWallet,
        SheetBottomBuy,
        None
    }

    private companion object {
        const val IN_PROGRESS_SELECTION = "IN_PROGRESS_PAYMENT_SELECTION"
    }
}

private val ConfirmationHandler.State.contentVisible: Boolean
    get() = when (this) {
        is ConfirmationHandler.State.Idle,
        is ConfirmationHandler.State.Complete -> {
            true
        }
        is ConfirmationHandler.State.Confirming -> {
            when (option) {
                // Hide the payment sheet for these confirmation flows that render UI
                // on top of the payment sheet to avoid weird visual overlap.
                is GooglePayConfirmationOption -> false
                is LinkConfirmationOption -> option.linkExpressMode != LinkExpressMode.DISABLED
                else -> true
            }
        }
    }
