package com.stripe.android.paymentsheet.flowcontroller

import android.app.Activity
import android.content.Context
import android.os.Bundle
import android.os.Parcelable
import androidx.activity.result.ActivityResultCaller
import androidx.activity.result.ActivityResultLauncher
import androidx.activity.result.ActivityResultRegistryOwner
import androidx.annotation.VisibleForTesting
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.core.app.ActivityOptionsCompat
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStoreOwner
import androidx.lifecycle.lifecycleScope
import com.stripe.android.common.configuration.ConfigurationDefaults
import com.stripe.android.common.exception.stripeErrorMessage
import com.stripe.android.common.model.asCommonConfiguration
import com.stripe.android.core.exception.StripeException
import com.stripe.android.core.injection.ENABLE_LOGGING
import com.stripe.android.core.utils.FeatureFlags
import com.stripe.android.link.LinkAccountUpdate
import com.stripe.android.link.LinkActivityResult
import com.stripe.android.link.LinkActivityResult.Canceled.Reason
import com.stripe.android.link.LinkPaymentLauncher
import com.stripe.android.link.LinkPaymentMethod
import com.stripe.android.link.LinkPaymentMethodSelectionLauncher
import com.stripe.android.link.LinkPaymentMethodSelectionOutcome
import com.stripe.android.link.account.LinkAccountHolder
import com.stripe.android.link.account.updateLinkAccount
import com.stripe.android.link.effectiveLinkBrand
import com.stripe.android.link.handleLinkPaymentMethodSelectionResult
import com.stripe.android.link.model.AccountStatus
import com.stripe.android.link.model.toLoginState
import com.stripe.android.link.utils.determineFallbackPaymentSelectionAfterLinkLogout
import com.stripe.android.lpmfoundations.paymentmethod.PaymentMethodMetadata
import com.stripe.android.model.LinkBrand
import com.stripe.android.paymentelement.WalletButtonsPreview
import com.stripe.android.paymentelement.WalletButtonsViewClickHandler
import com.stripe.android.paymentelement.callbacks.PaymentElementCallbackIdentifier
import com.stripe.android.paymentelement.callbacks.PaymentElementCallbackReferences
import com.stripe.android.paymentelement.confirmation.ConfirmationHandler
import com.stripe.android.paymentelement.confirmation.intent.DeferredIntentConfirmationType
import com.stripe.android.paymentelement.confirmation.intent.DeferredIntentConfirmationTypeKey
import com.stripe.android.paymentelement.confirmation.toConfirmationOption
import com.stripe.android.paymentelement.embedded.EmbeddedActivityArgs
import com.stripe.android.paymentelement.embedded.EmbeddedActivityResult
import com.stripe.android.paymentelement.embedded.EmbeddedLaunchMode
import com.stripe.android.paymentelement.embedded.SheetAction
import com.stripe.android.paymentelement.embedded.SheetAnalyticsPolicy
import com.stripe.android.paymentelement.embedded.SheetAnalyticsSession
import com.stripe.android.paymentelement.embedded.SheetBehavior
import com.stripe.android.paymentelement.embedded.SheetConfirmationPolicy
import com.stripe.android.paymentelement.embedded.SheetInitialState
import com.stripe.android.paymentelement.embedded.SheetSource
import com.stripe.android.paymentelement.embedded.linkAccountInfoOrNull
import com.stripe.android.paymentelement.embedded.sheet.EmbeddedSheetContract
import com.stripe.android.payments.core.analytics.ErrorReporter
import com.stripe.android.payments.core.injection.PRODUCT_USAGE
import com.stripe.android.payments.paymentlauncher.PaymentResult
import com.stripe.android.paymentsheet.InitializedViaCompose
import com.stripe.android.paymentsheet.LinkHandler
import com.stripe.android.paymentsheet.PaymentOptionContract
import com.stripe.android.paymentsheet.PaymentOptionResult
import com.stripe.android.paymentsheet.PaymentOptionResultCallback
import com.stripe.android.paymentsheet.PaymentOptionsActivityResult
import com.stripe.android.paymentsheet.PaymentOptionsResultFactory.rebindSavedPaymentMethod
import com.stripe.android.paymentsheet.PaymentOptionsResultFactory.withLinkDetails
import com.stripe.android.paymentsheet.PaymentSheet
import com.stripe.android.paymentsheet.PaymentSheetResult
import com.stripe.android.paymentsheet.PaymentSheetResultCallback
import com.stripe.android.paymentsheet.addresselement.AddressDetails
import com.stripe.android.paymentsheet.analytics.EventReporter
import com.stripe.android.paymentsheet.analytics.PaymentSheetConfirmationError
import com.stripe.android.paymentsheet.analytics.persistBillingAnalytics
import com.stripe.android.paymentsheet.analytics.reportBillingAddressCompleted
import com.stripe.android.paymentsheet.featuredinstitutions.FeaturedInstitutionsHelper
import com.stripe.android.paymentsheet.model.PaymentOption
import com.stripe.android.paymentsheet.model.PaymentOptionFactory
import com.stripe.android.paymentsheet.model.PaymentSelection
import com.stripe.android.paymentsheet.model.PaymentSelection.Link
import com.stripe.android.paymentsheet.model.isLink
import com.stripe.android.paymentsheet.state.CustomerState
import com.stripe.android.paymentsheet.state.LinkDisabledState
import com.stripe.android.paymentsheet.state.LinkState
import com.stripe.android.paymentsheet.state.PaymentElementLoader
import com.stripe.android.paymentsheet.state.PaymentSheetState
import com.stripe.android.paymentsheet.utils.reportPaymentResult
import com.stripe.android.uicore.utils.AnimationConstants
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import kotlinx.parcelize.Parcelize
import javax.inject.Inject
import javax.inject.Named

@Suppress("LargeClass")
@OptIn(WalletButtonsPreview::class)
@FlowControllerScope
internal class DefaultFlowController @Inject internal constructor(
    private val viewModelScope: CoroutineScope,
    private val lifecycleOwner: LifecycleOwner,
    private val paymentOptionFactory: PaymentOptionFactory,
    private val paymentOptionResultCallback: PaymentOptionResultCallback,
    private val paymentResultCallback: PaymentSheetResultCallback,
    activityResultCaller: ActivityResultCaller,
    activityResultRegistryOwner: ActivityResultRegistryOwner,
    // Properties provided through injection
    private val context: Context,
    private val eventReporter: EventReporter,
    private val viewModel: FlowControllerViewModel,
    private val confirmationHandler: FlowControllerConfirmationHandler,
    private val linkPaymentMethodSelectionLauncher: LinkPaymentMethodSelectionLauncher,
    private val linkHandler: LinkHandler,
    private val linkAccountHolder: LinkAccountHolder,
    @Named(FLOW_CONTROLLER_LINK_LAUNCHER) private val flowControllerLinkLauncher: LinkPaymentLauncher,
    @Named(WALLETS_BUTTON_LINK_LAUNCHER) private val walletsButtonLinkLauncher: LinkPaymentLauncher,
    @Named(ENABLE_LOGGING) private val enableLogging: Boolean,
    @Named(PRODUCT_USAGE) private val productUsage: Set<String>,
    private val configurationHandler: FlowControllerConfigurationHandler,
    private val errorReporter: ErrorReporter,
    @InitializedViaCompose private val initializedViaCompose: Boolean,
    @PaymentElementCallbackIdentifier private val paymentElementCallbackIdentifier: String,
    private val featuredInstitutionsHelper: FeaturedInstitutionsHelper,
) : PaymentSheet.FlowController {
    private val paymentOptionActivityLauncher: ActivityResultLauncher<PaymentOptionContract.Args>

    private val sheetActivityLauncher: ActivityResultLauncher<EmbeddedActivityArgs>

    /**
     * [FlowControllerComponent] is hold to inject into [Activity]s and created
     * after [DefaultFlowController].
     */
    lateinit var flowControllerComponent: FlowControllerComponent

    override var shippingDetails: AddressDetails?
        get() = viewModel.state?.config?.shippingDetails
        set(value) {
            val state = viewModel.state
            if (state != null) {
                viewModel.state = state.copy(
                    config = state.config.newBuilder()
                        .shippingDetails(value)
                        .build()
                )
            }
        }

    init {
        confirmationHandler.register(activityResultCaller, lifecycleOwner)

        paymentOptionActivityLauncher = activityResultCaller.registerForActivityResult(
            PaymentOptionContract(),
            ::onPaymentOptionResult
        )

        sheetActivityLauncher = activityResultCaller.registerForActivityResult(
            EmbeddedSheetContract,
            ::onSheetActivityResult
        )

        flowControllerLinkLauncher.register(
            key = FLOW_CONTROLLER_LINK_LAUNCHER,
            activityResultRegistry = activityResultRegistryOwner.activityResultRegistry,
            callback = ::onLinkResultFromFlowController
        )

        walletsButtonLinkLauncher.register(
            key = WALLETS_BUTTON_LINK_LAUNCHER,
            activityResultRegistry = activityResultRegistryOwner.activityResultRegistry,
            callback = ::onLinkResultFromWalletsButton
        )

        lifecycleOwner.lifecycle.addObserver(
            object : DefaultLifecycleObserver {
                override fun onDestroy(owner: LifecycleOwner) {
                    paymentOptionActivityLauncher.unregister()
                    sheetActivityLauncher.unregister()
                    walletsButtonLinkLauncher.unregister()
                    flowControllerLinkLauncher.unregister()
                    PaymentElementCallbackReferences.remove(paymentElementCallbackIdentifier)
                }
            }
        )

        lifecycleOwner.lifecycleScope.launch {
            confirmationHandler.state.collect { state ->
                when (state) {
                    is ConfirmationHandler.State.Idle,
                    is ConfirmationHandler.State.Confirming -> Unit
                    is ConfirmationHandler.State.Complete -> onIntentResult(state.result)
                }
            }
        }
    }

    @Composable
    override fun WalletButtons() {
        viewModel.flowControllerStateComponent.walletButtonsContent.Content(
            remember {
                WalletButtonsViewClickHandler { false }
            }
        )
    }

    @Composable
    override fun WalletButtons(clickHandler: WalletButtonsViewClickHandler) {
        viewModel.flowControllerStateComponent.walletButtonsContent.Content(clickHandler)
    }

    override fun configureWithPaymentIntent(
        paymentIntentClientSecret: String,
        configuration: PaymentSheet.Configuration?,
        callback: PaymentSheet.FlowController.ConfigCallback
    ) {
        configure(
            mode = PaymentElementLoader.InitializationMode.PaymentIntent(paymentIntentClientSecret),
            configuration = configuration ?: PaymentSheet.Configuration.default(context),
            callback = callback,
        )
    }

    override fun configureWithSetupIntent(
        setupIntentClientSecret: String,
        configuration: PaymentSheet.Configuration?,
        callback: PaymentSheet.FlowController.ConfigCallback
    ) {
        configure(
            mode = PaymentElementLoader.InitializationMode.SetupIntent(setupIntentClientSecret),
            configuration = configuration ?: PaymentSheet.Configuration.default(context),
            callback = callback,
        )
    }

    override fun configureWithIntentConfiguration(
        intentConfiguration: PaymentSheet.IntentConfiguration,
        configuration: PaymentSheet.Configuration?,
        callback: PaymentSheet.FlowController.ConfigCallback
    ) {
        configure(
            mode = PaymentElementLoader.InitializationMode.DeferredIntent(intentConfiguration.build()),
            configuration = configuration ?: PaymentSheet.Configuration.default(context),
            callback = callback,
        )
    }

    private fun configure(
        mode: PaymentElementLoader.InitializationMode,
        configuration: PaymentSheet.Configuration,
        callback: PaymentSheet.FlowController.ConfigCallback
    ) {
        configurationHandler.configure(
            scope = viewModelScope,
            initializationMode = mode,
            configuration = configuration,
            callback = callback,
            initializedViaCompose = initializedViaCompose,
        )
    }

    override fun getPaymentOption(): PaymentOption? {
        return viewModel.paymentSelection?.let {
            val linkBrand = viewModel.state?.paymentSheetState?.paymentMethodMetadata?.effectiveLinkBrand(
                linkAccountHolder.linkAccountInfo.value.account
            )
            createPaymentOption(it, linkBrand)
        }
    }

    private fun createPaymentOption(
        selection: PaymentSelection,
        linkBrand: LinkBrand?,
    ): PaymentOption {
        return paymentOptionFactory.create(
            selection = selection,
            linkBrand = linkBrand,
            appearance = viewModel.state?.config?.appearance ?: ConfigurationDefaults.appearance,
        )
    }

    private fun withCurrentState(block: (State) -> Unit) {
        val state = viewModel.state
        if (state == null) {
            paymentResultCallback.onPaymentSheetResult(
                PaymentSheetResult.Failed(
                    IllegalStateException(
                        "FlowController must be successfully initialized " +
                            "using configureWithPaymentIntent(), configureWithSetupIntent() or " +
                            "configureWithIntentConfiguration() before calling presentPaymentOptions()."
                    )
                )
            )
        } else if (!configurationHandler.isConfigured) {
            paymentResultCallback.onPaymentSheetResult(
                PaymentSheetResult.Failed(
                    IllegalStateException(
                        "FlowController is not configured, or has a configuration update in flight."
                    )
                )
            )
        } else {
            block(state)
        }
    }

    override fun presentPaymentOptions() {
        withCurrentState { state ->
            val linkConfiguration = state.paymentSheetState.linkConfiguration
            val paymentSelection = viewModel.paymentSelection

            val didPresentLink = linkPaymentMethodSelectionLauncher.launchIfEligible(
                selection = paymentSelection,
                configuration = linkConfiguration,
                paymentMethodMetadata = state.paymentSheetState.paymentMethodMetadata,
                hasUserDeclinedVerification = viewModel.state?.declinedLink2FA == true,
            )

            if (!didPresentLink) {
                showPaymentOptionList(state, paymentSelection)
            }
        }
    }

    private fun showPaymentOptionList(
        state: State,
        paymentSelection: PaymentSelection?
    ) {
        val options = ActivityOptionsCompat.makeCustomAnimation(
            viewModel.getApplication(),
            AnimationConstants.FADE_IN,
            AnimationConstants.FADE_OUT,
        )

        try {
            if (FeatureFlags.paymentSheetUsesSheetActivity.isEnabled) {
                sheetActivityLauncher.launch(createSheetActivityArgs(state, paymentSelection), options)
            } else {
                paymentOptionActivityLauncher.launch(createPaymentOptionArgs(state, paymentSelection), options)
            }
        } catch (e: IllegalStateException) {
            val message = "The host activity is not in a valid state (${lifecycleOwner.lifecycle.currentState})."
            paymentResultCallback.onPaymentSheetResult(PaymentSheetResult.Failed(IllegalStateException(message, e)))
        }
    }

    private fun createPaymentOptionArgs(state: State, paymentSelection: PaymentSelection?): PaymentOptionContract.Args {
        return PaymentOptionContract.Args(
            state = state.paymentSheetState.copy(paymentSelection = paymentSelection),
            configuration = state.config,
            enableLogging = enableLogging,
            productUsage = productUsage,
            linkAccountInfo = linkAccountHolder.linkAccountInfo.value,
            walletButtonsRendered = viewModel.walletButtonsRendered,
            paymentElementCallbackIdentifier = paymentElementCallbackIdentifier,
            featuredInstitutions = featuredInstitutionsHelper.featuredInstitutions?.publishedInstitutions,
        )
    }

    private fun createSheetActivityArgs(state: State, paymentSelection: PaymentSelection?): EmbeddedActivityArgs {
        return EmbeddedActivityArgs(
            productUsage = productUsage,
            paymentElementCallbackIdentifier = paymentElementCallbackIdentifier,
            statusBarColor = viewModel.statusBarColor,
            sheetAction = SheetAction.Continue,
            launchMode = EmbeddedLaunchMode.PaymentOptions,
            sheetBehavior = SheetBehavior(
                analytics = SheetAnalyticsPolicy(SheetAnalyticsSession.CustomHostOwned),
                confirmation = SheetConfirmationPolicy(
                    allowsManualConfirmation = false,
                    logOutLinkOnSuccess = false,
                ),
            ),
            source = SheetSource.Loaded(
                metadata = state.paymentSheetState.paymentMethodMetadata,
                configuration = state.config.asCommonConfiguration(),
                initialState = SheetInitialState(
                    selection = paymentSelection,
                    previousNewSelections = viewModel.previousNewSelections,
                    customerState = state.paymentSheetState.customer,
                    linkAccountInfo = linkAccountHolder.linkAccountInfo.value,
                ),
            ),
        )
    }

    fun onLinkResultFromFlowController(result: LinkActivityResult) {
        val state = viewModel.state ?: return
        handleLinkPaymentMethodSelectionResult(
            result = result,
            selection = viewModel.paymentSelection,
            customerState = state.paymentSheetState.customer,
            paymentMethodMetadata = state.paymentSheetState.paymentMethodMetadata,
            currentLinkAccountInfo = linkAccountHolder.linkAccountInfo.value,
        ).forEach(::applyLinkPaymentMethodSelectionOutcome)
    }

    private fun applyLinkPaymentMethodSelectionOutcome(outcome: LinkPaymentMethodSelectionOutcome) {
        when (outcome) {
            LinkPaymentMethodSelectionOutcome.Dismiss -> onPaymentSelection(canceled = true)
            LinkPaymentMethodSelectionOutcome.ShowPaymentOptions -> withCurrentState {
                showPaymentOptionList(it, viewModel.paymentSelection)
            }
            LinkPaymentMethodSelectionOutcome.SuppressFutureEagerPresentation -> {
                viewModel.updateState { it?.copy(declinedLink2FA = true) }
            }
            is LinkPaymentMethodSelectionOutcome.UpdatedLinkMetadata -> {
                linkAccountHolder.set(outcome.linkAccountInfo)
                viewModel.updateState {
                    it?.copyPaymentSheetState(metadata = outcome.paymentMethodMetadata)
                }
            }
            is LinkPaymentMethodSelectionOutcome.UpdateSelection -> {
                updatePaymentSelectionFromLinkResult(outcome.selection, outcome.isCanceled)
                if (outcome.showPaymentOptions) {
                    withCurrentState { showPaymentOptionList(it, viewModel.paymentSelection) }
                }
            }
        }
    }

    private fun updatePaymentSelectionFromLinkResult(
        selection: PaymentSelection?,
        isCanceled: Boolean,
    ) {
        viewModel.paymentSelection = selection
        val paymentOption = selection?.let {
            val linkBrand = viewModel.state?.linkConfiguration
                ?.effectiveLinkBrand(linkAccountHolder.linkAccountInfo.value.account)
            createPaymentOption(it, linkBrand)
        }
        paymentOptionResultCallback.onPaymentOptionResult(
            PaymentOptionResult(paymentOption = paymentOption, didCancel = isCanceled)
        )
    }

    fun onLinkResultFromWalletsButton(result: LinkActivityResult) {
        result.linkAccountUpdate?.updateLinkAccount()
        viewModel.flowControllerStateComponent.linkInlineInteractor.onLinkResult()
        when (result) {
            is LinkActivityResult.PaymentMethodObtained,
            is LinkActivityResult.Failed -> Unit
            is LinkActivityResult.Canceled -> when (result.reason) {
                // User pressed back in Link
                Reason.BackPressed -> Unit
                // User logged out of Link -> clear the Link payment selection
                Reason.LoggedOut -> updateLinkPaymentSelection(null, canceled = true)
                // User pressed "Pay another way" in Link -> show the payment option list
                Reason.PayAnotherWay -> withCurrentState {
                    showPaymentOptionList(it, viewModel.paymentSelection)
                }
            }
            is LinkActivityResult.Completed -> {
                // Should always have Link configuration here.
                val linkConfiguration = viewModel.state?.linkConfiguration
                    ?: return
                val effectiveBrand =
                    linkConfiguration.effectiveLinkBrand(linkAccountHolder.linkAccountInfo.value.account)
                val selection = Link(
                    brand = effectiveBrand,
                    selectedPayment = result.selectedPayment,
                )
                viewModel.paymentSelection = selection
                paymentOptionResultCallback.onPaymentOptionResult(
                    PaymentOptionResult(
                        paymentOption = createPaymentOption(selection, effectiveBrand),
                        didCancel = false,
                    )
                )
            }
        }
    }

    /**
     * Updates the Link account state in FlowController after receiving a [LinkAccountUpdate]
     *
     * - Calls [LinkAccountHolder.set] to update the Link account state
     * - Updates the Link account state in the [PaymentSheetState] with the latest [AccountStatus]
     */
    private fun LinkAccountUpdate.updateLinkAccount() {
        updateLinkAccount(linkAccountHolder)
        when (this) {
            is LinkAccountUpdate.Value -> {
                val currentState = viewModel.state ?: return
                val metadata = currentState.paymentSheetState.paymentMethodMetadata
                val accountStatus = account?.accountStatus ?: AccountStatus.SignedOut
                val linkStateResult = when (val result = metadata.linkStateResult) {
                    is LinkState -> result.copy(loginState = accountStatus.toLoginState())
                    is LinkDisabledState, null -> result
                }
                val updatedMetadata = metadata.copy(linkStateResult = linkStateResult)
                viewModel.state = currentState.copyPaymentSheetState(metadata = updatedMetadata)
            }
            LinkAccountUpdate.None -> Unit
        }
    }

    /**
     * If the current payment selection is Link and Link details changed, update the payment selection accordingly.
     */
    private fun updateLinkPaymentSelection(
        linkPaymentMethod: LinkPaymentMethod?,
        canceled: Boolean,
    ) {
        val paymentSelection = viewModel.paymentSelection
        if (paymentSelection is Link) {
            val newSelection = if (linkPaymentMethod != null) {
                // User updated their Link PM - update the Link selection
                paymentSelection.copy(
                    selectedPayment = linkPaymentMethod
                )
            } else {
                // User logged out - determine best fallback payment method,
                // or clear selection if there is no fallback
                viewModel.state?.paymentSheetState?.let {
                    determineFallbackPaymentSelectionAfterLinkLogout(
                        customerState = it.customer,
                        paymentMethodMetadata = it.paymentMethodMetadata,
                    )
                }
            }
            viewModel.paymentSelection = newSelection
            val paymentOption = newSelection?.let {
                val linkBrand = viewModel.state?.linkConfiguration
                    ?.effectiveLinkBrand(linkAccountHolder.linkAccountInfo.value.account)
                createPaymentOption(it, linkBrand)
            }
            val result = PaymentOptionResult(
                paymentOption = paymentOption,
                didCancel = canceled,
            )
            paymentOptionResultCallback.onPaymentOptionResult(result)
        }
    }

    override fun confirm() {
        val state = viewModel.state

        if (state == null) {
            val error = IllegalStateException(
                "FlowController must be successfully initialized " +
                    "using configureWithPaymentIntent(), configureWithSetupIntent() or " +
                    "configureWithIntentConfiguration() before calling confirm()."
            )
            onPaymentResult(PaymentResult.Failed(error))
            return
        }

        if (!configurationHandler.isConfigured) {
            val error = IllegalStateException(
                "FlowController.confirm() can only be called if the most recent call " +
                    "to configureWithPaymentIntent(), configureWithSetupIntent() or " +
                    "configureWithIntentConfiguration() has completed successfully."
            )
            onPaymentResult(PaymentResult.Failed(error))
            return
        }

        confirmPaymentSelection(
            paymentSelection = viewModel.paymentSelection,
            state = state.paymentSheetState,
        )
    }

    @VisibleForTesting
    fun confirmPaymentSelection(
        paymentSelection: PaymentSelection?,
        state: PaymentSheetState.Full,
    ) {
        viewModel.handle.persistBillingAnalytics(paymentSelection, viewModel.autocompleteFilledAddress)
        viewModelScope.launch {
            val confirmationOption = paymentSelection?.toConfirmationOption(
                configuration = state.config,
                linkConfiguration = state.linkConfiguration,
                cardFundingFilter = state.paymentMethodMetadata.cardFundingFilter,
            )

            confirmationOption?.let { option ->
                confirmationHandler.start(
                    arguments = ConfirmationHandler.Args(
                        confirmationOption = option,
                        paymentMethodMetadata = state.paymentMethodMetadata,
                        statusBarColor = viewModel.statusBarColor,
                    )
                )
            } ?: run {
                val message = paymentSelection?.let {
                    "Cannot confirm using a ${it::class.qualifiedName} payment selection!"
                } ?: "Cannot confirm without a payment selection!"

                val exception = IllegalStateException(message)

                paymentSelection?.let {
                    val event = ErrorReporter.UnexpectedErrorEvent.FLOW_CONTROLLER_INVALID_PAYMENT_SELECTION_ON_CHECKOUT
                    errorReporter.report(event, StripeException.create(exception))
                }

                onIntentResult(
                    ConfirmationHandler.Result.Failed(
                        cause = exception,
                        message = exception.stripeErrorMessage(),
                        type = ConfirmationHandler.Result.Failed.ErrorType.Internal,
                    )
                )
            }
        }
    }

    @JvmSynthetic
    internal fun onPaymentOptionResult(
        result: PaymentOptionsActivityResult?
    ) {
        // update the current Link account state if the selected Link payment method includes an account update.
        result?.linkAccountInfo?.let { linkAccountHolder.set(it) }
        result?.paymentMethods?.let {
            val currentState = viewModel.state
            viewModel.state = currentState?.copyPaymentSheetState(
                customer = currentState.paymentSheetState.customer?.copy(paymentMethods = it)
            )
        }
        when (result) {
            is PaymentOptionsActivityResult.Succeeded -> {
                viewModel.paymentSelection = result.paymentSelection.also { it.hasAcknowledgedSepaMandate = true }
                viewModel.autocompleteFilledAddress = result.autocompleteFilledAddress
                onPaymentSelection(canceled = false)
            }
            null,
            is PaymentOptionsActivityResult.Canceled -> {
                viewModel.paymentSelection = result?.paymentSelection
                onPaymentSelection(canceled = true)
            }
        }
    }

    private fun onSheetActivityResult(result: EmbeddedActivityResult) {
        result.linkAccountInfoOrNull?.let(linkAccountHolder::set)
        when (result) {
            is EmbeddedActivityResult.SelectionReturned -> {
                viewModel.state = viewModel.state?.copyPaymentSheetState(customer = result.synced.customerState)
                viewModel.previousNewSelections = result.synced.previousNewSelections
                viewModel.autocompleteFilledAddress = result.autocompleteFilledAddress
                viewModel.paymentSelection = result.selection?.withLinkDetails(
                    initialPaymentSelection = viewModel.paymentSelection,
                    linkAccountInfo = result.synced.linkAccountInfo,
                )?.also { it.hasAcknowledgedSepaMandate = true }
                onPaymentSelection(canceled = false)
            }
            is EmbeddedActivityResult.Cancelled -> {
                viewModel.state = viewModel.state?.copyPaymentSheetState(customer = result.synced.customerState)
                viewModel.previousNewSelections = result.synced.previousNewSelections
                viewModel.paymentSelection = viewModel.paymentSelection?.withLinkDetails(
                    initialPaymentSelection = viewModel.paymentSelection,
                    linkAccountInfo = result.synced.linkAccountInfo,
                )?.rebindSavedPaymentMethod(result.synced.customerState?.paymentMethods.orEmpty())
                onPaymentSelection(canceled = true)
            }
            is EmbeddedActivityResult.Error,
            is EmbeddedActivityResult.Confirmed,
            is EmbeddedActivityResult.ManageClosed -> onPaymentSelection(canceled = true)
        }
    }

    private fun onPaymentSelection(canceled: Boolean) {
        val paymentSelection = viewModel.paymentSelection
        val linkAccount = linkAccountHolder.linkAccountInfo.value.account
        val paymentOption = paymentSelection?.let {
            val linkBrand = viewModel.state?.linkConfiguration?.effectiveLinkBrand(linkAccount)
            createPaymentOption(it, linkBrand)
        }

        paymentOptionResultCallback.onPaymentOptionResult(
            PaymentOptionResult(
                paymentOption = paymentOption,
                didCancel = canceled,
            )
        )
    }

    private fun onIntentResult(result: ConfirmationHandler.Result) {
        when (result) {
            is ConfirmationHandler.Result.Succeeded -> {
                viewModel.paymentSelection?.let { paymentSelection ->
                    eventReporter.onPaymentSuccess(
                        paymentSelection = paymentSelection,
                        deferredIntentConfirmationType = result.metadata[DeferredIntentConfirmationTypeKey],
                        intentId = result.intent.id,
                    )
                    viewModel.handle.reportBillingAddressCompleted(paymentSelection, eventReporter)
                }

                onPaymentResult(
                    paymentResult = PaymentResult.Completed,
                    deferredIntentConfirmationType = result.metadata[DeferredIntentConfirmationTypeKey],
                    shouldLog = false,
                    shouldResetOnCompleted = result.completedFullPaymentFlow,
                    intentId = result.intent.id,
                )
            }
            is ConfirmationHandler.Result.Failed -> {
                eventReporter.reportPaymentResult(result, viewModel.paymentSelection)

                onPaymentResult(
                    paymentResult = PaymentResult.Failed(result.cause),
                    deferredIntentConfirmationType = null,
                    shouldLog = false,
                )
            }
            is ConfirmationHandler.Result.Canceled -> {
                handleCancellation(result)
            }
        }
    }

    private fun handleCancellation(canceled: ConfirmationHandler.Result.Canceled) {
        when (canceled.action) {
            ConfirmationHandler.Result.Canceled.Action.InformCancellation -> {
                onPaymentResult(
                    paymentResult = PaymentResult.Canceled,
                    deferredIntentConfirmationType = null,
                    shouldLog = false,
                )
            }
            ConfirmationHandler.Result.Canceled.Action.ModifyPaymentDetails -> presentPaymentOptions()
            ConfirmationHandler.Result.Canceled.Action.None -> Unit
        }
    }

    internal fun onPaymentResult(
        paymentResult: PaymentResult,
        deferredIntentConfirmationType: DeferredIntentConfirmationType? = null,
        shouldLog: Boolean = true,
        shouldResetOnCompleted: Boolean = true,
        intentId: String? = null,
    ) {
        if (shouldLog) {
            logPaymentResult(paymentResult, deferredIntentConfirmationType, intentId)
        }

        val selection = viewModel.paymentSelection

        if (shouldLogOutFromLink(paymentResult, selection)) {
            linkHandler.logOut()
        }

        if (paymentResult is PaymentResult.Completed && shouldResetOnCompleted) {
            viewModel.previousNewSelections = Bundle()
            viewModel.paymentSelection = null
            viewModel.autocompleteFilledAddress = null
            viewModel.state = null
            viewModel.previousConfigureRequest = null
            paymentOptionResultCallback.onPaymentOptionResult(PaymentOptionResult(null, false))
        }

        viewModelScope.launch {
            paymentResultCallback.onPaymentSheetResult(
                paymentResult.convertToPaymentSheetResult()
            )
        }
    }

    private fun shouldLogOutFromLink(
        paymentResult: PaymentResult,
        selection: PaymentSelection?
    ): Boolean {
        val verifiedMerchant = viewModel.state?.linkConfiguration?.useAttestationEndpointsForLink == true
        return paymentResult is PaymentResult.Completed && selection != null &&
            selection.isLink &&
            // Only log out non-verified merchants.
            verifiedMerchant.not()
    }

    private fun logPaymentResult(
        paymentResult: PaymentResult?,
        deferredIntentConfirmationType: DeferredIntentConfirmationType?,
        intentId: String?,
    ) {
        when (paymentResult) {
            is PaymentResult.Completed -> {
                viewModel.paymentSelection?.let { paymentSelection ->
                    eventReporter.onPaymentSuccess(
                        paymentSelection = paymentSelection,
                        deferredIntentConfirmationType = deferredIntentConfirmationType,
                        intentId = intentId,
                    )
                    viewModel.handle.reportBillingAddressCompleted(paymentSelection, eventReporter)
                }
            }
            is PaymentResult.Failed -> {
                viewModel.paymentSelection?.let { paymentSelection ->
                    eventReporter.onPaymentFailure(
                        paymentSelection = paymentSelection,
                        error = PaymentSheetConfirmationError(cause = paymentResult.throwable),
                    )
                }
            }
            else -> {
                // Nothing to do here
            }
        }
    }

    private fun PaymentResult.convertToPaymentSheetResult() = when (this) {
        is PaymentResult.Completed -> PaymentSheetResult.Completed()
        is PaymentResult.Canceled -> PaymentSheetResult.Canceled()
        is PaymentResult.Failed -> PaymentSheetResult.Failed(throwable)
    }

    @Parcelize
    data class Args(
        val clientSecret: String,
        val config: PaymentSheet.Configuration?
    ) : Parcelable

    @Parcelize
    data class State(
        val paymentSheetState: PaymentSheetState.Full,
        val config: PaymentSheet.Configuration,
        val declinedLink2FA: Boolean = false
    ) : Parcelable {
        fun copyPaymentSheetState(
            paymentSelection: PaymentSelection? = paymentSheetState.paymentSelection,
            customer: CustomerState? = paymentSheetState.customer,
            metadata: PaymentMethodMetadata = paymentSheetState.paymentMethodMetadata
        ): State = copy(
            paymentSheetState = paymentSheetState.copy(
                paymentSelection = paymentSelection,
                customer = customer,
                paymentMethodMetadata = metadata
            )
        )

        val linkConfiguration
            get() = paymentSheetState.paymentMethodMetadata.linkState?.configuration
    }

    companion object {
        internal const val FLOW_CONTROLLER_LINK_LAUNCHER = "LinkPaymentLauncher_DefaultFlowController"
        internal const val WALLETS_BUTTON_LINK_LAUNCHER = "LinkPaymentLauncher_WalletsButton"

        fun getInstance(
            viewModelStoreOwner: ViewModelStoreOwner,
            lifecycleOwner: LifecycleOwner,
            activityResultCaller: ActivityResultCaller,
            statusBarColor: () -> Int?,
            paymentOptionResultCallback: PaymentOptionResultCallback,
            paymentResultCallback: PaymentSheetResultCallback,
            paymentElementCallbackIdentifier: String,
            initializedViaCompose: Boolean,
            activityResultRegistryOwner: ActivityResultRegistryOwner,
        ): PaymentSheet.FlowController {
            val flowControllerViewModel = ViewModelProvider(
                owner = viewModelStoreOwner,
                factory = FlowControllerViewModel.Factory(statusBarColor(), paymentElementCallbackIdentifier),
            ).get(
                key = "FlowControllerViewModel(instance = $paymentElementCallbackIdentifier)",
                modelClass = FlowControllerViewModel::class.java
            )

            val flowControllerStateComponent = flowControllerViewModel.flowControllerStateComponent

            val flowControllerComponent: FlowControllerComponent =
                flowControllerStateComponent.flowControllerComponentFactory
                    .create(
                        lifecycleOwner = lifecycleOwner,
                        activityResultCaller = activityResultCaller,
                        activityResultRegistryOwner = activityResultRegistryOwner,
                        paymentOptionResultCallback = paymentOptionResultCallback,
                        paymentResultCallback = paymentResultCallback,
                        initializedViaCompose = initializedViaCompose,
                    )
            val flowController = flowControllerComponent.flowController
            flowController.flowControllerComponent = flowControllerComponent
            return flowController
        }
    }
}
