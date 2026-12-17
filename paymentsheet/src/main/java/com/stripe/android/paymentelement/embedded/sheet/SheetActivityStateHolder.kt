package com.stripe.android.paymentelement.embedded.sheet

import com.stripe.android.common.analytics.experiment.PrimaryButtonExperiment
import com.stripe.android.common.model.CommonConfiguration
import com.stripe.android.common.taptoadd.TapToAddHelper
import com.stripe.android.common.taptoadd.TapToAddNextStep
import com.stripe.android.core.injection.ViewModelScope
import com.stripe.android.core.strings.ResolvableString
import com.stripe.android.link.LinkConfigurationCoordinator
import com.stripe.android.link.account.LinkAccountHolder
import com.stripe.android.lpmfoundations.paymentmethod.PaymentMethodMetadata
import com.stripe.android.model.PaymentIntent
import com.stripe.android.model.StripeIntent
import com.stripe.android.paymentelement.confirmation.ConfirmationHandler
import com.stripe.android.paymentelement.embedded.EmbeddedActivityResult
import com.stripe.android.paymentelement.embedded.EmbeddedLaunchMode
import com.stripe.android.paymentelement.embedded.EmbeddedSelectionHolder
import com.stripe.android.paymentelement.embedded.SheetAction
import com.stripe.android.paymentelement.embedded.SheetAttempt
import com.stripe.android.paymentelement.embedded.SheetAttemptHolder
import com.stripe.android.paymentelement.embedded.SheetBehavior
import com.stripe.android.paymentelement.embedded.SheetSyncedState
import com.stripe.android.paymentelement.embedded.form.OnClickOverrideDelegate
import com.stripe.android.paymentsheet.CustomerStateHolder
import com.stripe.android.paymentsheet.analytics.EventReporter
import com.stripe.android.paymentsheet.model.PaymentSelection
import com.stripe.android.paymentsheet.model.amount
import com.stripe.android.paymentsheet.model.currency
import com.stripe.android.paymentsheet.model.isLink
import com.stripe.android.paymentsheet.ui.PrimaryButton
import com.stripe.android.paymentsheet.ui.PrimaryButtonIcon
import com.stripe.android.paymentsheet.ui.PrimaryButtonProcessingState
import com.stripe.android.paymentsheet.utils.buyButtonLabel
import com.stripe.android.paymentsheet.utils.continueButtonLabel
import com.stripe.android.paymentsheet.utils.reportPaymentResult
import com.stripe.android.ui.core.Amount
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.DelicateCoroutinesApi
import kotlinx.coroutines.GlobalScope
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject
import javax.inject.Provider
import javax.inject.Singleton

internal interface SheetActivityStateHolder {
    val state: StateFlow<State>
    val result: SharedFlow<EmbeddedActivityResult>
    val validationRequested: SharedFlow<Unit>
    fun updateMandate(mandateText: ResolvableString?)
    fun updatePrimaryButton(callback: (PrimaryButton.UIState?) -> PrimaryButton.UIState?)
    fun updateError(error: ResolvableString?)
    fun updateProcessing(isProcessing: Boolean)
    fun isPrimaryButtonVisible(selection: PaymentSelection?): Boolean
    fun onPrimaryButtonDisabledClick()

    fun setResult(result: EmbeddedActivityResult)

    data class State(
        val primaryButtonLabel: ResolvableString,
        val isEnabled: Boolean,
        val canClickWhileDisabled: Boolean = true,
        val processingState: PrimaryButtonProcessingState,
        val isProcessing: Boolean,
        val primaryButtonIcon: PrimaryButtonIcon,
        val error: ResolvableString? = null,
        val mandateText: ResolvableString? = null,
    )
}

@Singleton
internal class DefaultSheetActivityStateHolder @Inject constructor(
    private val paymentMethodMetadata: PaymentMethodMetadata,
    private val selectionHolder: EmbeddedSelectionHolder,
    private val configuration: CommonConfiguration,
    private val sheetAction: SheetAction,
    private val sheetBehavior: SheetBehavior,
    private val linkConfigurationCoordinator: LinkConfigurationCoordinator,
    private val sheetAttemptHolder: SheetAttemptHolder,
    private val onClickDelegate: OnClickOverrideDelegate,
    private val eventReporter: EventReporter,
    private val primaryButtonExperiment: PrimaryButtonExperiment,
    @param:ViewModelScope private val coroutineScope: CoroutineScope,
    private val confirmationHandler: ConfirmationHandler,
    private val tapToAddHelper: TapToAddHelper,
    private val customerStateHolder: CustomerStateHolder,
    private val linkAccountHolder: LinkAccountHolder,
    private val launchMode: EmbeddedLaunchMode,
    private val embeddedNavigatorProvider: Provider<EmbeddedNavigator>,
    private val initialPaymentOptionsScreenFactoryProvider: Provider<InitialPaymentOptionsScreenFactory>,
    private val savedPaymentMethodConfirmScreenFactoryProvider: Provider<SavedPaymentMethodConfirmScreenFactory>,
) : SheetActivityStateHolder {
    private val _state = MutableStateFlow(
        SheetActivityStateHolder.State(
            primaryButtonLabel = primaryButtonLabel(paymentMethodMetadata.stripeIntent, configuration),
            isEnabled = false,
            processingState = PrimaryButtonProcessingState.Idle(null),
            isProcessing = false,
            primaryButtonIcon = if (sheetAction == SheetAction.Confirm) {
                primaryButtonExperiment.getIcon(
                    metadata = paymentMethodMetadata,
                )
            } else {
                PrimaryButtonIcon.None
            },
        )
    )
    override val state: StateFlow<SheetActivityStateHolder.State> = _state

    private val _result = MutableSharedFlow<EmbeddedActivityResult>()
    override val result: SharedFlow<EmbeddedActivityResult> = _result

    private val _validationRequested = MutableSharedFlow<Unit>()
    override val validationRequested: SharedFlow<Unit> = _validationRequested

    private var usBankAccountFormPrimaryButtonUiState: PrimaryButton.UIState? = null

    init {
        coroutineScope.launch {
            tapToAddHelper.nextStep.collect { result ->
                val activityResult = when (result) {
                    is TapToAddNextStep.ConfirmSavedPaymentMethod -> {
                        val screen = savedPaymentMethodConfirmScreenFactoryProvider.get().create(
                            selection = result.paymentSelection,
                        )
                        if (resetsPaymentOptionsAfterTapToAdd) {
                            resetPaymentOptions(listOf(screen))
                        } else {
                            embeddedNavigatorProvider.get().performAction(
                                EmbeddedNavigator.Action.ReplaceCurrentScreen(screen)
                            )
                        }
                        null
                    }
                    is TapToAddNextStep.ShowSavedPaymentMethods -> {
                        if (resetsPaymentOptionsAfterTapToAdd) {
                            resetPaymentOptions(emptyList())
                            null
                        } else {
                            EmbeddedActivityResult.SelectionReturned(
                                selection = result.paymentSelection,
                                synced = SheetSyncedState(
                                    customerState = customerStateHolder.customer.value,
                                    linkAccountInfo = linkAccountHolder.linkAccountInfo.value,
                                    previousNewSelections = selectionHolder.previousNewSelections,
                                ),
                                checkoutSessionResponse = null,
                                launchMode = launchMode,
                            )
                        }
                    }
                    TapToAddNextStep.Complete -> EmbeddedActivityResult.Confirmed(
                        synced = SheetSyncedState(
                            customerState = customerStateHolder.customer.value,
                            linkAccountInfo = linkAccountHolder.linkAccountInfo.value,
                            previousNewSelections = selectionHolder.previousNewSelections,
                        ),
                        launchMode = launchMode,
                    )
                    is TapToAddNextStep.Continue -> {
                        customerStateHolder.addPaymentMethod(result.paymentSelection.paymentMethod)
                        EmbeddedActivityResult.SelectionReturned(
                            selection = result.paymentSelection,
                            synced = SheetSyncedState(
                                customerState = customerStateHolder.customer.value,
                                linkAccountInfo = linkAccountHolder.linkAccountInfo.value,
                                previousNewSelections = selectionHolder.previousNewSelections,
                            ),
                            checkoutSessionResponse = null,
                            launchMode = launchMode,
                        )
                    }
                }
                activityResult?.let(::setResult)
            }
        }

        coroutineScope.launch {
            confirmationHandler.state.collectLatest { confirmationState ->
                val attempt = sheetAttemptHolder.attempt
                _state.update {
                    it.updateWithConfirmationState(confirmationState)
                }
                if (confirmationState is ConfirmationHandler.State.Complete) {
                    onConfirmationComplete(confirmationState, attempt)
                }
            }
        }

        var previousSelection = selectionHolder.selection.value
        coroutineScope.launch {
            selectionHolder.selection.collectLatest { selection ->
                val selectionChanged = previousSelection != selection
                previousSelection = selection
                _state.update { currentState ->
                    currentState.copy(
                        isEnabled = usBankAccountFormPrimaryButtonUiState?.enabled
                            ?: (selection != null && !currentState.isProcessing),
                        error = currentState.error.takeUnless { selectionChanged },
                    )
                }
            }
        }
    }

    private val resetsPaymentOptionsAfterTapToAdd: Boolean
        get() = launchMode == EmbeddedLaunchMode.PaymentOptions && sheetAction == SheetAction.Confirm

    private fun resetPaymentOptions(additionalScreens: List<EmbeddedNavigator.Screen>) {
        val screens = initialPaymentOptionsScreenFactoryProvider.get().createInitialScreen(allowDirectForm = false)
        embeddedNavigatorProvider.get().resetTo(screens + additionalScreens)
    }

    override fun setResult(result: EmbeddedActivityResult) {
        coroutineScope.launch {
            _result.emit(result)
        }
    }

    override fun updateMandate(mandateText: ResolvableString?) {
        _state.update {
            it.copy(
                mandateText = mandateText
            )
        }
    }

    override fun updateError(error: ResolvableString?) {
        _state.update {
            it.copy(
                error = error
            )
        }
    }

    override fun updateProcessing(isProcessing: Boolean) {
        _state.update {
            if (isProcessing) {
                it.copy(
                    isProcessing = true,
                    processingState = PrimaryButtonProcessingState.Processing,
                    isEnabled = false,
                    error = null,
                )
            } else {
                it.copy(
                    isProcessing = false,
                    processingState = PrimaryButtonProcessingState.Idle(null),
                    isEnabled = selectionHolder.selection.value != null,
                )
            }
        }
    }

    override fun isPrimaryButtonVisible(selection: PaymentSelection?): Boolean {
        return sheetAction == SheetAction.Confirm || selection?.requiresConfirmation == true
    }

    override fun onPrimaryButtonDisabledClick() {
        if (_state.value.isProcessing) return
        val primaryButtonUiState = usBankAccountFormPrimaryButtonUiState
        if (primaryButtonUiState != null) {
            if (primaryButtonUiState.canClickWhileDisabled) {
                primaryButtonUiState.onDisabledClick()
            }
        } else {
            coroutineScope.launch {
                _validationRequested.emit(Unit)
            }
        }
    }

    override fun updatePrimaryButton(callback: (PrimaryButton.UIState?) -> PrimaryButton.UIState?) {
        val newUiState = callback(usBankAccountFormPrimaryButtonUiState)
        usBankAccountFormPrimaryButtonUiState = newUiState
        if (newUiState != null) {
            onClickDelegate.set(newUiState.onClick)
            _state.update {
                it.copy(
                    isEnabled = newUiState.enabled,
                    canClickWhileDisabled = newUiState.canClickWhileDisabled,
                    primaryButtonLabel = newUiState.label,
                )
            }
        } else {
            onClickDelegate.clear()
            _state.update {
                it.copy(
                    isEnabled = selectionHolder.selection.value != null,
                    primaryButtonLabel = primaryButtonLabel(paymentMethodMetadata.stripeIntent, configuration),
                    canClickWhileDisabled = true,
                )
            }
        }
    }

    @OptIn(DelicateCoroutinesApi::class)
    private fun onConfirmationComplete(state: ConfirmationHandler.State.Complete, attempt: SheetAttempt?) {
        val selection = attempt?.selection ?: selectionHolder.selection.value
        eventReporter.reportPaymentResult(state.result, selection)
        if (state.result is ConfirmationHandler.Result.Succeeded &&
            sheetBehavior.confirmation.logOutLinkOnSuccess && selection?.isLink == true
        ) {
            val configuration = paymentMethodMetadata.linkState?.configuration ?: return
            // Logout must survive activity completion and ViewModel cancellation.
            GlobalScope.launch {
                runCatching { linkConfigurationCoordinator.logOut(configuration) }
            }
        }
    }

    private fun SheetActivityStateHolder.State.updateWithConfirmationState(
        state: ConfirmationHandler.State
    ): SheetActivityStateHolder.State {
        return when (state) {
            is ConfirmationHandler.State.Complete -> {
                when (state.result) {
                    is ConfirmationHandler.Result.Succeeded -> copy(
                        processingState = PrimaryButtonProcessingState.Completed,
                        isEnabled = false
                    )
                    is ConfirmationHandler.Result.Failed -> copy(
                        processingState = PrimaryButtonProcessingState.Idle(null),
                        isEnabled = selectionHolder.selection.value != null,
                        isProcessing = false,
                        error = state.result.message
                    )
                    is ConfirmationHandler.Result.Canceled -> copy(
                        processingState = PrimaryButtonProcessingState.Idle(null),
                        isEnabled = selectionHolder.selection.value != null,
                        isProcessing = false,
                        error = null
                    )
                }
            }
            is ConfirmationHandler.State.Confirming -> copy(
                processingState = PrimaryButtonProcessingState.Processing,
                isProcessing = true,
                isEnabled = false,
                error = null
            )
            is ConfirmationHandler.State.Idle -> copy(
                isProcessing = false,
                processingState = PrimaryButtonProcessingState.Idle(null),
                isEnabled = selectionHolder.selection.value != null
            )
        }
    }

    private fun primaryButtonLabel(
        stripeIntent: StripeIntent,
        configuration: CommonConfiguration
    ): ResolvableString {
        val amount = amount(stripeIntent.amount, stripeIntent.currency)
        val label = configuration.primaryButtonLabel
        val isForPaymentIntent = stripeIntent is PaymentIntent
        return when (sheetAction) {
            SheetAction.Continue -> continueButtonLabel(label)
            SheetAction.Confirm -> buyButtonLabel(amount, label, isForPaymentIntent)
        }
    }

    private fun amount(amount: Long?, currency: String?): Amount? {
        return if (amount != null && currency != null) Amount(amount, currency) else null
    }
}
