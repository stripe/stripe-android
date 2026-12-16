package com.stripe.android.paymentelement.embedded.sheet

import androidx.activity.result.ActivityResultCaller
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.createSavedStateHandle
import androidx.lifecycle.viewmodel.CreationExtras
import com.stripe.android.core.injection.ViewModelScope
import com.stripe.android.core.utils.requireApplication
import com.stripe.android.paymentelement.embedded.EmbeddedActivityArgs
import com.stripe.android.paymentelement.embedded.SheetSource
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
        private val loadedSource: SheetSource.Loaded,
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
                paymentMethodMetadata = loadedSource.metadata,
                statusBarColor = args.statusBarColor,
                configuration = loadedSource.configuration,
                productUsage = args.productUsage,
                paymentElementCallbackIdentifier = args.paymentElementCallbackIdentifier,
                application = extras.requireApplication(),
                savedStateHandle = savedStateHandle,
                promotions = { loadedSource.initialState.promotions },
                launchMode = args.launchMode,
                sheetAction = args.sheetAction,
                sheetBehavior = args.sheetBehavior,
                viewModelScope = customViewModelScope,
            )

            if (savedStateHandle.get<Boolean>(INITIALIZED_KEY) != true) {
                component.customerStateHolder.setCustomerState(loadedSource.initialState.customerState)
                component.linkAccountHolder.set(loadedSource.initialState.linkAccountInfo)
                component.selectionHolder.setPreviousNewSelections(loadedSource.initialState.previousNewSelections)
                component.selectionHolder.setSelection(loadedSource.initialState.selection)
                savedStateHandle[INITIALIZED_KEY] = true
            }

            return component.viewModel as T
        }
    }

    private companion object {
        const val INITIALIZED_KEY = "embedded_sheet_initialized"
    }
}
