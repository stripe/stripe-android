package com.stripe.android.checkout

import androidx.activity.result.ActivityResultCaller
import androidx.activity.result.ActivityResultLauncher
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.lifecycleScope
import com.stripe.android.checkout.injection.CheckoutElementsPresenterScope
import com.stripe.android.common.model.asCommonConfiguration
import com.stripe.android.core.Logger
import com.stripe.android.core.injection.ViewModelScope
import com.stripe.android.link.account.LinkAccountHolder
import com.stripe.android.lpmfoundations.paymentmethod.PaymentMethodMetadata
import com.stripe.android.model.PaymentMethodMessagePromotion
import com.stripe.android.paymentelement.EmbeddedPaymentElement
import com.stripe.android.paymentelement.callbacks.PaymentElementCallbackIdentifier
import com.stripe.android.paymentelement.embedded.EmbeddedActivityArgs
import com.stripe.android.paymentelement.embedded.EmbeddedActivityResult
import com.stripe.android.paymentelement.embedded.EmbeddedLaunchMode
import com.stripe.android.paymentelement.embedded.EmbeddedRowSelectionImmediateActionHandler
import com.stripe.android.paymentelement.embedded.SheetAction
import com.stripe.android.paymentelement.embedded.SheetAnalyticsPolicy
import com.stripe.android.paymentelement.embedded.SheetAnalyticsSession
import com.stripe.android.paymentelement.embedded.SheetBehavior
import com.stripe.android.paymentelement.embedded.SheetConfirmationPolicy
import com.stripe.android.paymentelement.embedded.SheetInitialState
import com.stripe.android.paymentelement.embedded.SheetSource
import com.stripe.android.paymentelement.embedded.SheetSyncedState
import com.stripe.android.paymentelement.embedded.content.EmbeddedContentHelperStateHolder
import com.stripe.android.paymentelement.embedded.content.EmbeddedSheetLauncher
import com.stripe.android.paymentelement.embedded.content.SheetStateHolder
import com.stripe.android.paymentelement.embedded.linkAccountInfoOrNull
import com.stripe.android.paymentelement.embedded.sheet.EmbeddedSheetContract
import com.stripe.android.payments.core.analytics.ErrorReporter
import com.stripe.android.payments.core.injection.PRODUCT_USAGE
import com.stripe.android.payments.core.injection.STATUS_BAR_COLOR
import com.stripe.android.paymentsheet.CustomerStateHolder
import com.stripe.android.paymentsheet.model.PaymentSelection
import com.stripe.android.paymentsheet.model.paymentMethodType
import com.stripe.android.paymentsheet.repositories.CheckoutSessionResponse
import com.stripe.android.paymentsheet.repositories.PaymentMethodMessagePromotionsHelper
import com.stripe.android.paymentsheet.state.CustomerState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import javax.inject.Inject
import javax.inject.Named
import javax.inject.Singleton

@Singleton
internal class CheckoutSheetLauncherState @Inject constructor(
    private val savedStateHandle: SavedStateHandle,
) {
    var isAwaitingPaymentOptionsReady: Boolean
        get() = savedStateHandle.get<Boolean>(AWAITING_PAYMENT_OPTIONS_READY_KEY) == true
        set(value) {
            savedStateHandle[AWAITING_PAYMENT_OPTIONS_READY_KEY] = value
        }

    private companion object {
        const val AWAITING_PAYMENT_OPTIONS_READY_KEY =
            "CheckoutSheetLauncherState_AWAITING_PAYMENT_OPTIONS_READY"
    }
}

@OptIn(CheckoutSessionPreview::class)
@CheckoutElementsPresenterScope
internal class CheckoutSheetLauncher @Inject constructor(
    activityResultCaller: ActivityResultCaller,
    private val lifecycleOwner: LifecycleOwner,
    private val selectionHolder: CheckoutElementsControllerStateHolder,
    private val customerStateHolder: CustomerStateHolder,
    private val linkAccountHolder: LinkAccountHolder,
    private val sheetStateHolder: SheetStateHolder,
    private val errorReporter: ErrorReporter,
    private val sessionRefresher: CheckoutSessionRefresher,
    private val operationCoordinator: CheckoutOperationCoordinator,
    private val launcherState: CheckoutSheetLauncherState,
    private val embeddedContentState: StateFlow<EmbeddedContentHelperStateHolder.State?>,
    private val logger: Logger,
    @ViewModelScope private val coroutineScope: CoroutineScope,
    @Named(PRODUCT_USAGE) private val productUsage: Set<String>,
    @Named(STATUS_BAR_COLOR) private val statusBarColor: Int?,
    @PaymentElementCallbackIdentifier private val paymentElementCallbackIdentifier: String,
    private val rowSelectionImmediateActionHandler: EmbeddedRowSelectionImmediateActionHandler,
    private val paymentMethodMessagePromotionsHelper: PaymentMethodMessagePromotionsHelper,
) : EmbeddedSheetLauncher {

    init {
        lifecycleOwner.lifecycle.addObserver(
            object : DefaultLifecycleObserver {
                override fun onDestroy(owner: LifecycleOwner) {
                    activityLauncher.unregister()
                    super.onDestroy(owner)
                }
            }
        )
    }

    private val sheetBehavior = SheetBehavior(
        analytics = SheetAnalyticsPolicy(
            session = SheetAnalyticsSession.HostOwned,
        ),
        confirmation = SheetConfirmationPolicy(
            allowsManualConfirmation = true,
            logOutLinkOnSuccess = false,
        ),
    )

    private val activityLauncher: ActivityResultLauncher<EmbeddedActivityArgs> =
        activityResultCaller.registerForActivityResult(EmbeddedSheetContract) { result ->
            result.linkAccountInfoOrNull?.let(linkAccountHolder::set)
            launcherState.isAwaitingPaymentOptionsReady = false
            sheetStateHolder.sheetIsOpen = false
            if (result.launchMode is EmbeddedLaunchMode.Form) {
                selectionHolder.setTemporarySelection(null)
            }
            handleResult(result)
        }

    init {
        resumePendingReadyLaunch()
    }

    private fun handleResult(result: EmbeddedActivityResult) {
        when (result) {
            is EmbeddedActivityResult.SelectionReturned -> {
                if (result.launchMode is EmbeddedLaunchMode.PaymentOptions) {
                    (result.selection as? PaymentSelection.Saved)?.let { selection ->
                        selectionHolder.state?.mandateState?.acknowledgeSepaMandate(selection.paymentMethod)
                    }
                }
                applySelection(result.selection, result.synced)
                if (result.launchMode is EmbeddedLaunchMode.Form) {
                    result.selection?.let { rowSelectionImmediateActionHandler.invoke() }
                }
                refreshCheckoutSession(result.checkoutSessionResponse)
            }
            is EmbeddedActivityResult.Confirmed -> applySelection(null, result.synced)
            is EmbeddedActivityResult.ManageClosed -> {
                applySelection(result.selection, result.synced)
                if (result.shouldInvokeSelectionCallback && result.selection is PaymentSelection.Saved) {
                    rowSelectionImmediateActionHandler.invoke()
                }
                refreshCheckoutSession(result.checkoutSessionResponse)
            }
            is EmbeddedActivityResult.Cancelled -> {
                when (result.launchMode) {
                    is EmbeddedLaunchMode.Form -> applyCustomerState(result.synced.customerState)
                    is EmbeddedLaunchMode.PaymentOptions -> {
                        applyCustomerState(result.synced.customerState)
                        reconcileSavedSelection()
                    }
                    is EmbeddedLaunchMode.Manage -> Unit
                }
            }
            is EmbeddedActivityResult.Error -> Unit
        }
    }

    private fun applySelection(selection: PaymentSelection?, synced: SheetSyncedState) {
        applyCustomerState(synced.customerState)
        selectionHolder.setPreviousNewSelections(synced.previousNewSelections)
        selectionHolder.setSelection(selection)
    }

    private fun refreshCheckoutSession(response: CheckoutSessionResponse?) {
        response ?: return
        coroutineScope.launch {
            operationCoordinator.runMutation {
                runCatching { sessionRefresher.refresh(response) }
            }.onFailure {
                logger.error("Failed to refresh the checkout session after the sheet closed.", it)
            }
        }
    }

    private fun applyCustomerState(customerState: CustomerState?) {
        customerState?.let { customerStateHolder.setCustomerState(it) }
    }

    private fun reconcileSavedSelection() {
        val currentSelection = selectionHolder.selection.value as? PaymentSelection.Saved ?: return
        val updatedPaymentMethod = customerStateHolder.paymentMethods.value.firstOrNull {
            it.id == currentSelection.paymentMethod.id
        }
        if (updatedPaymentMethod == null) {
            selectionHolder.setSelection(null)
        } else if (updatedPaymentMethod != currentSelection.paymentMethod) {
            selectionHolder.setSelection(currentSelection.copy(paymentMethod = updatedPaymentMethod))
        }
    }

    override fun launchForm(
        code: String,
        paymentMethodMetadata: PaymentMethodMetadata,
        configuration: EmbeddedPaymentElement.Configuration?,
        customerState: CustomerState?,
        promotion: PaymentMethodMessagePromotion?,
    ) {
        val launchConfiguration = getLaunchConfiguration(configuration) ?: return
        sheetStateHolder.sheetIsOpen = true
        selectionHolder.setTemporarySelection(code)
        val currentSelection = (selectionHolder.selection.value as? PaymentSelection.New?)
            .takeIf { it?.paymentMethodType == code }
            ?: selectionHolder.getPreviousNewSelection(code)
        val args = EmbeddedActivityArgs(
            sheetAction = SheetAction.Continue,
            sheetBehavior = sheetBehavior,
            productUsage = productUsage,
            paymentElementCallbackIdentifier = paymentElementCallbackIdentifier,
            statusBarColor = statusBarColor,
            launchMode = EmbeddedLaunchMode.Form(
                selectedPaymentMethodCode = code,
            ),
            source = SheetSource.Loaded(
                metadata = paymentMethodMetadata,
                configuration = launchConfiguration.asCommonConfiguration(),
                initialState = SheetInitialState(
                    selection = currentSelection,
                    previousNewSelections = selectionHolder.previousNewSelections,
                    customerState = customerState,
                    linkAccountInfo = linkAccountHolder.linkAccountInfo.value,
                    promotions = listOfNotNull(promotion),
                ),
            ),
        )
        activityLauncher.launch(args)
    }

    override fun launchManage(
        paymentMethodMetadata: PaymentMethodMetadata,
        customerState: CustomerState,
        selection: PaymentSelection?,
        configuration: EmbeddedPaymentElement.Configuration?,
    ) {
        val launchConfiguration = getLaunchConfiguration(configuration) ?: return
        sheetStateHolder.sheetIsOpen = true
        val args = EmbeddedActivityArgs(
            sheetAction = SheetAction.Continue,
            sheetBehavior = sheetBehavior,
            productUsage = productUsage,
            paymentElementCallbackIdentifier = paymentElementCallbackIdentifier,
            statusBarColor = statusBarColor,
            launchMode = EmbeddedLaunchMode.Manage,
            source = SheetSource.Loaded(
                metadata = paymentMethodMetadata,
                configuration = launchConfiguration.asCommonConfiguration(),
                initialState = SheetInitialState(
                    selection = selection,
                    previousNewSelections = selectionHolder.previousNewSelections,
                    customerState = customerState,
                    linkAccountInfo = linkAccountHolder.linkAccountInfo.value,
                    promotions = emptyList(),
                ),
            ),
        )
        activityLauncher.launch(args)
    }

    override fun launchPaymentOptions(
        paymentMethodMetadata: PaymentMethodMetadata?,
        customerState: CustomerState?,
        selection: PaymentSelection?,
        configuration: EmbeddedPaymentElement.Configuration?,
    ) {
        if (!lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.CREATED)) return
        if (sheetStateHolder.sheetIsOpen) return
        val initialState = createInitialState(selection, customerState)
        val source = when (val status = operationCoordinator.status.value) {
            CheckoutOperationCoordinator.Status.Idle -> {
                if (paymentMethodMetadata == null || configuration == null) {
                    SheetSource.Failed
                } else {
                    SheetSource.Loaded(
                        metadata = paymentMethodMetadata,
                        configuration = configuration.asCommonConfiguration(),
                        initialState = initialState,
                    )
                }
            }
            CheckoutOperationCoordinator.Status.Updating -> {
                configuration?.let {
                    SheetSource.HostLoading(it.appearance, initialState)
                } ?: SheetSource.Failed
            }
            is CheckoutOperationCoordinator.Status.Configuring -> {
                status.configuration.paymentElementConfiguration?.appearance?.asPaymentSheet()?.let {
                    SheetSource.HostLoading(it, initialState)
                } ?: SheetSource.Failed
            }
        }
        sheetStateHolder.sheetIsOpen = true
        val initialArgs = createPaymentOptionsArgs(
            source = source,
        )
        launcherState.isAwaitingPaymentOptionsReady =
            initialArgs.source is SheetSource.HostLoading
        activityLauncher.launch(initialArgs)

        resumePendingReadyLaunch()
    }

    private fun getLaunchConfiguration(
        configuration: EmbeddedPaymentElement.Configuration?,
    ): EmbeddedPaymentElement.Configuration? {
        if (!lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.CREATED)) return null
        if (configuration == null) {
            errorReporter.report(
                ErrorReporter.UnexpectedErrorEvent.EMBEDDED_SHEET_LAUNCHER_EMBEDDED_STATE_IS_NULL
            )
            return null
        }
        if (sheetStateHolder.sheetIsOpen) return null
        return configuration
    }

    private fun resumePendingReadyLaunch() {
        if (!launcherState.isAwaitingPaymentOptionsReady) return

        lifecycleOwner.lifecycleScope.launch {
            operationCoordinator.status.first { it == CheckoutOperationCoordinator.Status.Idle }
            if (!sheetStateHolder.sheetIsOpen) {
                launcherState.isAwaitingPaymentOptionsReady = false
                return@launch
            }

            val refreshedState = embeddedContentState.value
            activityLauncher.launch(
                createPaymentOptionsArgs(
                    source = if (refreshedState == null) {
                        SheetSource.Failed
                    } else {
                        SheetSource.Loaded(
                            metadata = refreshedState.paymentMethodMetadata,
                            configuration = refreshedState.configuration.asCommonConfiguration(),
                            initialState = createInitialState(
                                selection = selectionHolder.selection.value,
                                customerState = customerStateHolder.customer.value,
                            ),
                        )
                    },
                )
            )
            launcherState.isAwaitingPaymentOptionsReady = false
        }
    }

    private fun createInitialState(
        selection: PaymentSelection?,
        customerState: CustomerState?,
    ): SheetInitialState {
        return SheetInitialState(
            selection = selection,
            previousNewSelections = selectionHolder.previousNewSelections,
            customerState = customerState,
            linkAccountInfo = linkAccountHolder.linkAccountInfo.value,
            promotions = paymentMethodMessagePromotionsHelper.getPromotions().orEmpty(),
        )
    }

    private fun createPaymentOptionsArgs(
        source: SheetSource,
    ): EmbeddedActivityArgs {
        return EmbeddedActivityArgs(
            sheetAction = SheetAction.Continue,
            sheetBehavior = sheetBehavior,
            productUsage = productUsage,
            paymentElementCallbackIdentifier = paymentElementCallbackIdentifier,
            statusBarColor = statusBarColor,
            launchMode = EmbeddedLaunchMode.PaymentOptions,
            source = source,
        )
    }
}
