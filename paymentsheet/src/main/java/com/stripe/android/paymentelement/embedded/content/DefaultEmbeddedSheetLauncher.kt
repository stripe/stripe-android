package com.stripe.android.paymentelement.embedded.content

import androidx.activity.result.ActivityResultCaller
import androidx.activity.result.ActivityResultLauncher
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import com.stripe.android.common.model.asCommonConfiguration
import com.stripe.android.link.account.LinkAccountHolder
import com.stripe.android.lpmfoundations.paymentmethod.PaymentMethodMetadata
import com.stripe.android.model.PaymentMethodMessagePromotion
import com.stripe.android.paymentelement.EmbeddedPaymentElement
import com.stripe.android.paymentelement.callbacks.PaymentElementCallbackIdentifier
import com.stripe.android.paymentelement.embedded.EmbeddedActivityArgs
import com.stripe.android.paymentelement.embedded.EmbeddedActivityResult
import com.stripe.android.paymentelement.embedded.EmbeddedLaunchMode
import com.stripe.android.paymentelement.embedded.EmbeddedResultCallbackHelper
import com.stripe.android.paymentelement.embedded.EmbeddedRowSelectionImmediateActionHandler
import com.stripe.android.paymentelement.embedded.EmbeddedSelectionHolder
import com.stripe.android.paymentelement.embedded.SheetAction
import com.stripe.android.paymentelement.embedded.SheetAnalyticsPolicy
import com.stripe.android.paymentelement.embedded.SheetAnalyticsSession
import com.stripe.android.paymentelement.embedded.SheetBehavior
import com.stripe.android.paymentelement.embedded.SheetConfirmationPolicy
import com.stripe.android.paymentelement.embedded.SheetInitialState
import com.stripe.android.paymentelement.embedded.SheetSource
import com.stripe.android.paymentelement.embedded.SheetSyncedState
import com.stripe.android.paymentelement.embedded.linkAccountInfoOrNull
import com.stripe.android.paymentelement.embedded.sheet.EmbeddedSheetContract
import com.stripe.android.payments.core.analytics.ErrorReporter
import com.stripe.android.payments.core.injection.PRODUCT_USAGE
import com.stripe.android.payments.core.injection.STATUS_BAR_COLOR
import com.stripe.android.paymentsheet.CustomerStateHolder
import com.stripe.android.paymentsheet.model.PaymentSelection
import com.stripe.android.paymentsheet.model.paymentMethodType
import com.stripe.android.paymentsheet.state.CustomerState
import javax.inject.Inject
import javax.inject.Named

internal interface EmbeddedSheetLauncher {
    fun launchForm(
        code: String,
        paymentMethodMetadata: PaymentMethodMetadata,
        configuration: EmbeddedPaymentElement.Configuration?,
        customerState: CustomerState?,
        promotion: PaymentMethodMessagePromotion?,
    )

    fun launchManage(
        paymentMethodMetadata: PaymentMethodMetadata,
        customerState: CustomerState,
        selection: PaymentSelection?,
        configuration: EmbeddedPaymentElement.Configuration?,
    )

    fun launchPaymentOptions(
        paymentMethodMetadata: PaymentMethodMetadata?,
        customerState: CustomerState?,
        selection: PaymentSelection?,
        configuration: EmbeddedPaymentElement.Configuration?,
    )
}

@EmbeddedPaymentElementScope
internal class DefaultEmbeddedSheetLauncher @Inject constructor(
    activityResultCaller: ActivityResultCaller,
    lifecycleOwner: LifecycleOwner,
    private val selectionHolder: EmbeddedSelectionHolder,
    private val rowSelectionImmediateActionHandler: EmbeddedRowSelectionImmediateActionHandler,
    private val customerStateHolder: CustomerStateHolder,
    private val linkAccountHolder: LinkAccountHolder,
    private val sheetStateHolder: SheetStateHolder,
    private val errorReporter: ErrorReporter,
    @Named(PRODUCT_USAGE) private val productUsage: Set<String>,
    @Named(STATUS_BAR_COLOR) private val statusBarColor: Int?,
    @PaymentElementCallbackIdentifier private val paymentElementCallbackIdentifier: String,
    private val embeddedResultCallbackHelper: EmbeddedResultCallbackHelper,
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
            sheetStateHolder.sheetIsOpen = false
            if (result.launchMode is EmbeddedLaunchMode.Form) {
                selectionHolder.setTemporarySelection(null)
            }
            handleResult(result)
        }

    private fun handleResult(result: EmbeddedActivityResult) {
        when (result) {
            is EmbeddedActivityResult.SelectionReturned -> {
                applySelection(result.selection, result.synced)
                if (result.launchMode is EmbeddedLaunchMode.Form) {
                    result.selection?.let { rowSelectionImmediateActionHandler.invoke() }
                }
            }
            is EmbeddedActivityResult.Confirmed -> {
                applySelection(null, result.synced)
                if (result.launchMode !is EmbeddedLaunchMode.Manage) {
                    embeddedResultCallbackHelper.setResult(EmbeddedPaymentElement.Result.Completed())
                }
            }
            is EmbeddedActivityResult.ManageClosed -> {
                applySelection(result.selection, result.synced)
                if (result.shouldInvokeSelectionCallback && result.selection is PaymentSelection.Saved) {
                    rowSelectionImmediateActionHandler.invoke()
                }
            }
            is EmbeddedActivityResult.Cancelled -> {
                when (result.launchMode) {
                    is EmbeddedLaunchMode.Form -> {
                        applyCustomerState(result.synced.customerState)
                        embeddedResultCallbackHelper.setResult(EmbeddedPaymentElement.Result.Canceled())
                    }
                    is EmbeddedLaunchMode.PaymentOptions -> {
                        applyCustomerState(result.synced.customerState)
                        clearStaleSelection()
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

    private fun applyCustomerState(customerState: CustomerState?) {
        customerState?.let { customerStateHolder.setCustomerState(it) }
    }

    private fun clearStaleSelection() {
        val currentSelection = selectionHolder.selection.value
        if (currentSelection is PaymentSelection.Saved) {
            val paymentMethodId = currentSelection.paymentMethod.id
            val stillExists = customerStateHolder.paymentMethods.value.any { it.id == paymentMethodId }
            if (!stillExists) {
                selectionHolder.setSelection(null)
            }
        }
    }

    override fun launchForm(
        code: String,
        paymentMethodMetadata: PaymentMethodMetadata,
        configuration: EmbeddedPaymentElement.Configuration?,
        customerState: CustomerState?,
        promotion: PaymentMethodMessagePromotion?,
    ) {
        if (configuration == null) {
            errorReporter.report(
                ErrorReporter.UnexpectedErrorEvent.EMBEDDED_SHEET_LAUNCHER_EMBEDDED_STATE_IS_NULL
            )
            return
        }
        if (sheetStateHolder.sheetIsOpen) return
        sheetStateHolder.sheetIsOpen = true
        selectionHolder.setTemporarySelection(code)
        val currentSelection = (selectionHolder.selection.value as? PaymentSelection.New?)
            .takeIf { it?.paymentMethodType == code }
            ?: selectionHolder.getPreviousNewSelection(code)
        val args = EmbeddedActivityArgs(
            sheetAction = when (configuration.formSheetAction) {
                EmbeddedPaymentElement.FormSheetAction.Confirm -> SheetAction.Confirm
                EmbeddedPaymentElement.FormSheetAction.Continue -> SheetAction.Continue
            },
            sheetBehavior = sheetBehavior,
            productUsage = productUsage,
            paymentElementCallbackIdentifier = paymentElementCallbackIdentifier,
            statusBarColor = statusBarColor,
            launchMode = EmbeddedLaunchMode.Form(
                selectedPaymentMethodCode = code,
            ),
            source = SheetSource.Loaded(
                metadata = paymentMethodMetadata,
                configuration = configuration.asCommonConfiguration(),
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
        if (configuration == null) {
            errorReporter.report(
                ErrorReporter.UnexpectedErrorEvent.EMBEDDED_SHEET_LAUNCHER_EMBEDDED_STATE_IS_NULL
            )
            return
        }
        if (sheetStateHolder.sheetIsOpen) return
        sheetStateHolder.sheetIsOpen = true
        val args = EmbeddedActivityArgs(
            sheetAction = when (configuration.formSheetAction) {
                EmbeddedPaymentElement.FormSheetAction.Confirm -> SheetAction.Confirm
                EmbeddedPaymentElement.FormSheetAction.Continue -> SheetAction.Continue
            },
            sheetBehavior = sheetBehavior,
            productUsage = productUsage,
            paymentElementCallbackIdentifier = paymentElementCallbackIdentifier,
            statusBarColor = statusBarColor,
            launchMode = EmbeddedLaunchMode.Manage,
            source = SheetSource.Loaded(
                metadata = paymentMethodMetadata,
                configuration = configuration.asCommonConfiguration(),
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
        if (configuration == null || paymentMethodMetadata == null) {
            errorReporter.report(
                ErrorReporter.UnexpectedErrorEvent.EMBEDDED_SHEET_LAUNCHER_EMBEDDED_STATE_IS_NULL
            )
            return
        }
        if (sheetStateHolder.sheetIsOpen) return
        sheetStateHolder.sheetIsOpen = true
        val args = EmbeddedActivityArgs(
            sheetAction = SheetAction.Continue,
            sheetBehavior = sheetBehavior,
            productUsage = productUsage,
            paymentElementCallbackIdentifier = paymentElementCallbackIdentifier,
            statusBarColor = statusBarColor,
            launchMode = EmbeddedLaunchMode.PaymentOptions,
            source = SheetSource.Loaded(
                metadata = paymentMethodMetadata,
                configuration = configuration.asCommonConfiguration(),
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
}
