package com.stripe.android.paymentsheet.flowcontroller

import com.stripe.android.core.injection.UIContext
import com.stripe.android.link.account.CustomerResetGeneration
import com.stripe.android.link.account.LinkAccountHolder
import com.stripe.android.link.account.LinkAccountScope
import com.stripe.android.paymentelement.bootstrap.Bootstrappable
import com.stripe.android.paymentsheet.LinkHandler
import com.stripe.android.paymentsheet.PaymentSheet
import com.stripe.android.paymentsheet.model.PaymentSelection
import com.stripe.android.paymentsheet.parseAppearance
import com.stripe.android.paymentsheet.state.PaymentElementLoader
import com.stripe.android.paymentsheet.state.PaymentSheetState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.concurrent.atomic.AtomicReference
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.coroutines.CoroutineContext

@Singleton
internal class FlowControllerConfigurationHandler @Inject constructor(
    private val paymentElementLoader: PaymentElementLoader,
    @UIContext private val uiContext: CoroutineContext,
    private val viewModel: FlowControllerViewModel,
    private val paymentSelectionUpdater: PaymentSelectionUpdater,
    private val linkAccountHolder: LinkAccountHolder,
    private val linkHandler: LinkHandler,
    private val customerResetGeneration: CustomerResetGeneration,
    private val bootstrappable: Bootstrappable,
) {

    private val job: AtomicReference<Job?> = AtomicReference(null)

    private var didLastConfigurationFail: Boolean = false

    /**
     * Set when Link state is discarded so configure calls reload, even with an unchanged request, until a load is
     * committed.
     */
    @Volatile
    private var requiresReload: Boolean = false

    val isConfigured: Boolean
        get() {
            val isConfiguring = job.get()?.let { !it.isCompleted } ?: false
            return !isConfiguring && !didLastConfigurationFail
        }

    fun configure(
        scope: CoroutineScope,
        initializationMode: PaymentElementLoader.InitializationMode,
        configuration: PaymentSheet.Configuration,
        initializedViaCompose: Boolean,
        callback: PaymentSheet.FlowController.ConfigCallback,
    ) {
        val oldJob = job.getAndSet(
            scope.launch {
                configureInternal(
                    initializationMode = initializationMode,
                    configuration = configuration,
                    initializedViaCompose = initializedViaCompose,
                    callback = callback,
                )
            }
        )
        oldJob?.cancel()
    }

    private suspend fun configureInternal(
        initializationMode: PaymentElementLoader.InitializationMode,
        configuration: PaymentSheet.Configuration,
        initializedViaCompose: Boolean,
        callback: PaymentSheet.FlowController.ConfigCallback,
    ) {
        suspend fun onConfigured(error: Throwable? = null) {
            withContext(uiContext) {
                didLastConfigurationFail = error != null
                resetJob()
                callback.onConfigured(success = error == null, error = error)
            }
        }

        configuration.appearance.parseAppearance()

        val resetGeneration = customerResetGeneration.current()

        // Never answer a configure call, even an unchanged one, from Link state cached before a reset.
        discardLinkStateIfCustomerReset(resetGeneration)

        val configureRequest = ConfigureRequest(initializationMode, configuration)
        val canSkip = !requiresReload && viewModel.previousConfigureRequest == configureRequest

        if (canSkip) {
            onConfigured()
            return
        }

        bindLinkStateToCustomer(resetGeneration = resetGeneration, customerId = configuration.customer?.id)

        viewModel.resetSession()

        paymentElementLoader.load(
            initializationMode = initializationMode,
            integrationConfiguration = PaymentElementLoader.Configuration.PaymentSheet(configuration),
            metadata = PaymentElementLoader.Metadata(
                isReloadingAfterProcessDeath = false,
                initializedViaCompose = initializedViaCompose,
            )
        ).fold(
            onSuccess = { state ->
                if (state.validationError != null) {
                    onConfigured(state.validationError)
                } else {
                    requiresReload = false
                    viewModel.previousConfigureRequest = configureRequest
                    onInitSuccess(PaymentSheetState.Full(state), configuration)
                    onConfigured()
                }
            },
            onFailure = { error ->
                onConfigured(error = error)
            }
        )
    }

    /**
     * Discards held Link state if it was cached before the last `PaymentSheet.resetCustomer` call, and logs out of it
     * remotely on a best-effort basis.
     */
    private fun discardLinkStateIfCustomerReset(resetGeneration: String) {
        val scope = linkAccountHolder.scope

        if (scope?.resetGeneration == resetGeneration) {
            return
        }

        val newScope = LinkAccountScope(
            resetGeneration = resetGeneration,
            customerId = viewModel.state?.config?.customer?.id,
        )

        if (scope == null && linkAccountHolder.linkAccountInfo.value.account == null) {
            // Nothing was ever bound or held, so only tag future writes.
            linkAccountHolder.rebind(newScope)
            return
        }

        discardLinkState(newScope = newScope, logOutRemotely = true)
    }

    /**
     * Keeps held Link state only when it belongs to the same identified customer in the same reset generation.
     */
    private fun bindLinkStateToCustomer(resetGeneration: String, customerId: String?) {
        val scope = linkAccountHolder.scope
        if (scope?.isSameCustomer(resetGeneration = resetGeneration, customerId = customerId) == true) {
            return
        }

        // A routine customer change never logs out remotely. Only an explicit reset does.
        discardLinkState(
            newScope = LinkAccountScope(resetGeneration = resetGeneration, customerId = customerId),
            logOutRemotely = false,
        )
    }

    private fun discardLinkState(
        newScope: LinkAccountScope,
        logOutRemotely: Boolean,
    ) {
        // Capture the configuration the account was loaded with before the next load replaces it.
        val linkConfiguration = viewModel.state?.linkConfiguration
        val discardedAccount = linkAccountHolder.rebind(newScope)

        requiresReload = true

        if (viewModel.paymentSelection is PaymentSelection.Link) {
            // The load that follows picks the selection for the current customer.
            viewModel.paymentSelection = null
        }

        // Local state is already discarded, so the remote logout is never awaited.
        if (logOutRemotely && discardedAccount != null && linkConfiguration != null) {
            linkHandler.logOutDiscardedAccount(configuration = linkConfiguration, linkAccount = discardedAccount)
        }
    }

    private suspend fun onInitSuccess(
        state: PaymentSheetState.Full,
        configuration: PaymentSheet.Configuration,
    ) {
        viewModel.paymentSelection = paymentSelectionUpdater(
            selection = viewModel.paymentSelection,
            previousConfig = viewModel.state?.config,
            newState = state,
            newConfig = configuration,
            walletButtonsAlreadyShown = viewModel.walletButtonsRendered,
        )

        withContext(uiContext) {
            viewModel.state = DefaultFlowController.State(paymentSheetState = state, config = configuration)
        }
        bootstrappable.bootstrap(state.paymentMethodMetadata)
    }

    private fun resetJob() {
        job.set(null)
    }

    data class ConfigureRequest(
        val initializationMode: PaymentElementLoader.InitializationMode,
        val configuration: PaymentSheet.Configuration,
    )
}
