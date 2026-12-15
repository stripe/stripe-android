package com.stripe.android.paymentelement.embedded.sheet

import androidx.activity.result.ActivityResultCaller
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.createSavedStateHandle
import androidx.lifecycle.viewmodel.CreationExtras
import com.stripe.android.core.injection.ViewModelScope
import com.stripe.android.core.utils.requireApplication
import com.stripe.android.paymentelement.embedded.EmbeddedActivityArgs
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.launch
import javax.inject.Inject

internal class EmbeddedSheetViewModel @Inject constructor(
    private val embeddedSheetPresentationFactory: ReadyEmbeddedSheetPresentation.Factory,
    @ViewModelScope private val customViewModelScope: CoroutineScope,
    embeddedNavigator: EmbeddedNavigator,
    sheetActivityStateHolder: SheetActivityStateHolder,
) : ViewModel() {
    init {
        customViewModelScope.launch {
            embeddedNavigator.screen.drop(1).collect { sheetActivityStateHolder.updateError(null) }
        }
    }

    override fun onCleared() {
        customViewModelScope.cancel()
    }

    class Factory(
        private val readyState: EmbeddedActivityArgs.PresentationState.Ready,
        private val argsSupplier: () -> EmbeddedActivityArgs,
    ) : ViewModelProvider.Factory {
        fun createReadyPresentation(
            activity: EmbeddedSheetActivity,
            args: EmbeddedActivityArgs,
            activityResultCaller: ActivityResultCaller,
        ): EmbeddedSheetPresentation {
            val viewModel = ViewModelProvider(activity, this)[EmbeddedSheetViewModel::class.java]
            return viewModel.embeddedSheetPresentationFactory.create(
                activity = activity,
                args = args,
                activityResultCaller = activityResultCaller,
            )
        }

        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>, extras: CreationExtras): T {
            val args = argsSupplier()
            val savedStateHandle = extras.createSavedStateHandle()
            val customViewModelScope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
            val component = DaggerEmbeddedSheetComponent.factory().build(
                paymentMethodMetadata = readyState.paymentMethodMetadata,
                statusBarColor = args.statusBarColor,
                configuration = readyState.configuration,
                productUsage = args.productUsage,
                paymentElementCallbackIdentifier = args.paymentElementCallbackIdentifier,
                application = extras.requireApplication(),
                savedStateHandle = savedStateHandle,
                promotions = args.promotions,
                launchMode = args.launchMode,
                sheetAction = args.sheetAction,
                viewModelScope = customViewModelScope,
            )

            if (savedStateHandle.get<Boolean>(INITIALIZED_KEY) != true) {
                component.customerStateHolder.setCustomerState(args.customerState)
                component.linkAccountHolder.set(args.linkAccountInfo)
                component.selectionHolder.setPreviousNewSelections(args.previousNewSelections)
                component.selectionHolder.setSelection(args.selection)
                savedStateHandle[INITIALIZED_KEY] = true
            }

            return component.viewModel as T
        }
    }

    private companion object {
        const val INITIALIZED_KEY = "embedded_sheet_initialized"
    }
}
