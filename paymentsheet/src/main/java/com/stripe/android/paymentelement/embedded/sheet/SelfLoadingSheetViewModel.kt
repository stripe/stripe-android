package com.stripe.android.paymentelement.embedded.sheet

import android.os.Bundle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.createSavedStateHandle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.CreationExtras
import com.stripe.android.core.injection.IOContext
import com.stripe.android.core.injection.ViewModelScope
import com.stripe.android.core.utils.requireApplication
import com.stripe.android.link.account.LinkAccountHolder
import com.stripe.android.paymentelement.embedded.EmbeddedActivityArgs
import com.stripe.android.paymentelement.embedded.SheetInitialState
import com.stripe.android.paymentelement.embedded.SheetSource
import com.stripe.android.paymentsheet.analytics.EventReporter
import com.stripe.android.paymentsheet.model.PaymentSelection
import com.stripe.android.paymentsheet.repositories.PaymentMethodMessagePromotionsHelper
import com.stripe.android.paymentsheet.state.PaymentElementLoader
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import javax.inject.Inject
import kotlin.coroutines.CoroutineContext

internal class SelfLoadingSheetViewModel @Inject constructor(
    private val source: SheetSource.SelfLoading,
    private val paymentElementLoader: PaymentElementLoader,
    private val linkAccountHolder: LinkAccountHolder,
    private val paymentMethodMessagePromotionsHelper: PaymentMethodMessagePromotionsHelper,
    private val eventReporter: EventReporter,
    @ViewModelScope private val customViewModelScope: CoroutineScope,
    @IOContext private val workContext: CoroutineContext,
) : ViewModel() {
    private val _state = MutableStateFlow<State>(State.Loading)
    val state: StateFlow<State> = _state.asStateFlow()

    init {
        viewModelScope.launch {
            _state.value = load()
        }
    }

    fun onUserCancelled() {
        eventReporter.onDismiss()
    }

    private suspend fun load(): State {
        val result = withContext(workContext) {
            paymentElementLoader.load(
                initializationMode = source.initializationMode,
                integrationConfiguration = PaymentElementLoader.Configuration.PaymentSheet(source.configuration),
                metadata = PaymentElementLoader.Metadata(
                    initializedViaCompose = source.initializedViaCompose,
                ),
            )
        }
        return result.fold(
            onSuccess = { loaderState ->
                loaderState.validationError?.let { State.Failed(it) } ?: State.Loaded(
                    SheetSource.Loaded(
                        metadata = loaderState.paymentMethodMetadata,
                        configuration = loaderState.config,
                        initialState = SheetInitialState(
                            selection = loaderState.paymentSelection.takeUnless { it.isWallet() },
                            previousNewSelections = Bundle(),
                            customerState = loaderState.customer,
                            linkAccountInfo = linkAccountHolder.linkAccountInfo.value,
                            promotions = paymentMethodMessagePromotionsHelper.getPromotions().orEmpty(),
                        ),
                    )
                )
            },
            onFailure = { State.Failed(it) },
        )
    }

    // The loaded sheet owns everything it needs, so nothing started while loading has to outlive the hand-off.
    fun onLoadedSourceHandedOff() {
        customViewModelScope.cancel()
    }

    override fun onCleared() {
        customViewModelScope.cancel()
    }

    sealed interface State {
        data object Loading : State

        data class Loaded(val source: SheetSource.Loaded) : State

        data class Failed(val error: Throwable) : State
    }

    class Factory(
        private val argsSupplier: () -> EmbeddedActivityArgs,
        private val source: SheetSource.SelfLoading,
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>, extras: CreationExtras): T {
            val args = argsSupplier()
            return DaggerSelfLoadingSheetComponent.factory().build(
                source = source,
                productUsage = args.productUsage,
                paymentElementCallbackIdentifier = args.paymentElementCallbackIdentifier,
                statusBarColor = args.statusBarColor,
                sheetBehavior = args.sheetBehavior,
                application = extras.requireApplication(),
                savedStateHandle = extras.createSavedStateHandle(),
                viewModelScope = CoroutineScope(SupervisorJob() + Dispatchers.Main),
            ).viewModel as T
        }
    }
}

// PaymentSheet shows wallets as buttons, so a wallet is never the initial row selection.
private fun PaymentSelection?.isWallet(): Boolean {
    return this is PaymentSelection.GooglePay || this is PaymentSelection.Link
}
