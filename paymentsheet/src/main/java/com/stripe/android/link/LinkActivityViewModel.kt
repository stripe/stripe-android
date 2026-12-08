package com.stripe.android.link

import android.app.Application
import androidx.activity.result.ActivityResultCaller
import androidx.annotation.VisibleForTesting
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.createSavedStateHandle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import androidx.navigation.NavBackStackEntry
import androidx.navigation.compose.NavHost
import com.stripe.android.link.LinkAccountUpdate.Value.UpdateReason.LoggedOut
import com.stripe.android.link.LinkAccountUpdate.Value.UpdateReason.PaymentConfirmed
import com.stripe.android.link.LinkActivity.Companion.getArgs
import com.stripe.android.link.account.LinkAccountHolder
import com.stripe.android.link.account.LinkAccountManager
import com.stripe.android.link.account.linkAccountUpdate
import com.stripe.android.link.attestation.LinkAttestationCheck
import com.stripe.android.link.confirmation.LinkConfirmationHandler
import com.stripe.android.link.injection.DaggerNativeLinkComponent
import com.stripe.android.link.injection.LINK_EXPRESS_MODE
import com.stripe.android.link.injection.NativeLinkComponent
import com.stripe.android.link.injection.NativeLinkScope
import com.stripe.android.link.model.AccountStatus
import com.stripe.android.link.model.ConsentPresentation
import com.stripe.android.link.model.LinkAccount
import com.stripe.android.link.ui.LinkAppBarState
import com.stripe.android.link.ui.signup.SignUpViewModel
import com.stripe.android.link.ui.wallet.AddPaymentMethodOption
import com.stripe.android.link.ui.wallet.AddPaymentMethodOptions
import com.stripe.android.link.utils.LINK_DEFAULT_ANIMATION_DELAY_MILLIS
import com.stripe.android.lpmfoundations.paymentmethod.PaymentMethodMetadata
import com.stripe.android.model.ConsumerSessionRefresh
import com.stripe.android.model.LinkAuthIntent
import com.stripe.android.paymentelement.confirmation.ConfirmationHandler
import com.stripe.android.paymentsheet.analytics.EventReporter
import com.stripe.android.uicore.navigation.NavBackStackEntryUpdate
import com.stripe.android.uicore.navigation.NavigationManager
import com.stripe.android.uicore.navigation.PopUpToBehavior
import com.stripe.android.uicore.utils.combineAsStateFlow
import kotlinx.coroutines.DelicateCoroutinesApi
import kotlinx.coroutines.GlobalScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject
import javax.inject.Named
import com.stripe.android.link.confirmation.Result as LinkConfirmationResult

@SuppressWarnings("TooManyFunctions")
@NativeLinkScope
internal class LinkActivityViewModel @Inject constructor(
    val activityRetainedComponent: NativeLinkComponent,
    confirmationHandlerFactory: ConfirmationHandler.Factory,
    linkConfirmationHandlerFactory: LinkConfirmationHandler.Factory,
    private val linkAccountManager: LinkAccountManager,
    private val linkAccountHolder: LinkAccountHolder,
    val eventReporter: EventReporter,
    val linkConfiguration: LinkConfiguration,
    private val paymentMethodMetadata: PaymentMethodMetadata,
    private val linkAttestationCheck: LinkAttestationCheck,
    val savedStateHandle: SavedStateHandle,
    @Named(LINK_EXPRESS_MODE) private val linkExpressMode: LinkExpressMode,
    private val navigationManager: NavigationManager,
    val linkLaunchMode: LinkLaunchMode,
    private val addPaymentMethodOptionsFactory: AddPaymentMethodOptions.Factory,
    private val linkTotalUpdater: LinkTotalUpdater,
) : ViewModel(), DefaultLifecycleObserver {
    val confirmationHandler = confirmationHandlerFactory.create(viewModelScope)
    val linkConfirmationHandler = linkConfirmationHandlerFactory.create(confirmationHandler)

    private val _linkAppBarState = MutableStateFlow(
        LinkAppBarState.initial(linkConfiguration.effectiveLinkBrand(linkAccount))
    )
    private val screenBackHandler = MutableStateFlow<(() -> Unit)?>(null)

    val linkAppBarState: StateFlow<LinkAppBarState> = combineAsStateFlow(
        _linkAppBarState,
        screenBackHandler,
    ) { appBarState, screenBackHandler ->
        if (screenBackHandler != null) appBarState.copy(canNavigateBack = true) else appBarState
    }

    init {
        viewModelScope.launch {
            linkAccountManager.linkAccountInfo.collect { accountUpdate ->
                val linkBrand = linkConfiguration.effectiveLinkBrand(accountUpdate.account)
                _linkAppBarState.update { it.copy(linkBrand = linkBrand) }
            }
        }
    }

    // Enable replay because the result can be emitted during `onCreate` while observation occurs
    // in the Compose UI, which is invoked after `onCreate`.
    private val _result = MutableSharedFlow<LinkActivityResult>(replay = 1, extraBufferCapacity = 1)
    val result: SharedFlow<LinkActivityResult> = _result.asSharedFlow()

    val navigationFlow = navigationManager.navigationFlow

    private val _linkScreenState = MutableStateFlow<ScreenState>(ScreenState.FullScreen(LinkScreen.Loading))
    val linkScreenState: StateFlow<ScreenState> = _linkScreenState

    val linkAccount: LinkAccount?
        get() = linkAccountManager.linkAccountInfo.value.account

    var launchWebFlow: ((LinkConfiguration, PaymentMethodMetadata) -> Unit)? = null

    val canDismissSheet: Boolean
        get() = activityRetainedComponent.dismissalCoordinator.canDismiss

    fun handleViewAction(action: LinkAction) {
        when (action) {
            LinkAction.BackPressed -> handleBackPressed()
            LinkAction.LogoutClicked -> handleLogoutClicked()
        }
    }

    fun onVerificationSucceeded(refresh: ConsumerSessionRefresh?) {
        viewModelScope.launch {
            updateScreenState(
                withAnimationDelay = false,
                consumerSessionRefresh = refresh
            )
        }
    }

    fun onDismissVerificationClicked() {
        dismissWithResult(
            LinkActivityResult.Canceled(
                linkAccountUpdate = linkAccountManager.linkAccountUpdate
            )
        )
    }

    fun handleWebActivityResult(result: LinkActivityResult) {
        dismissWithResult(result)
    }

    fun verifyDuringSignUp() {
        viewModelScope.launch {
            updateScreenState(withAnimationDelay = false, clearStack = true)
        }
    }

    fun dismissSheet() {
        if (canDismissSheet) {
            dismissWithResult(
                LinkActivityResult.Canceled(
                    linkAccountUpdate = linkAccountManager.linkAccountUpdate
                )
            )
        }
    }

    fun onContentCanScrollBackwardChanged(canScrollBackward: Boolean) {
        _linkAppBarState.update {
            it.copy(isElevated = canScrollBackward)
        }
    }

    @OptIn(DelicateCoroutinesApi::class)
    private fun handleLogoutClicked() {
        val shouldDismiss = when (linkLaunchMode) {
            is LinkLaunchMode.Authentication,
            is LinkLaunchMode.Authorization,
            is LinkLaunchMode.Confirmation,
            is LinkLaunchMode.Full -> true
            is LinkLaunchMode.PaymentMethodSelection -> linkLaunchMode.canContinueWithoutLink
        }

        GlobalScope.launch {
            linkAccountManager.logOut()
        }
        if (shouldDismiss) {
            dismissWithResult(
                LinkActivityResult.Canceled(
                    reason = LinkActivityResult.Canceled.Reason.LoggedOut,
                    linkAccountUpdate = LinkAccountUpdate.Value(null, LoggedOut)
                )
            )
        } else {
            savedStateHandle[SignUpViewModel.USE_LINK_CONFIGURATION_CUSTOMER_INFO] = false
            navigate(LinkScreen.SignUp, clearStack = true)
            viewModelScope.launch {
                // Wait for the Wallet exit animation to finish. Clearing earlier triggers NoLinkAccountFoundException
                // from the Wallet composable's null-check while it's still in composition.
                delay(LINK_DEFAULT_ANIMATION_DELAY_MILLIS)
                linkAccountHolder.set(LinkAccountUpdate.Value(null, LoggedOut))
            }
        }
    }

    fun onNavEntryChanged(entry: NavBackStackEntryUpdate) {
        val currentEntry: NavBackStackEntry = entry.currentBackStackEntry ?: return
        val previousEntry = entry.previousBackStackEntry?.destination?.route
        _linkAppBarState.update {
            LinkAppBarState.create(
                currentEntry = currentEntry,
                previousEntryRoute = previousEntry,
                consumerIsSigningUp = linkAccount?.completedSignup == true,
                linkBrand = linkConfiguration.effectiveLinkBrand(linkAccount),
            )
        }
    }

    fun moveToWeb(error: Throwable) {
        when (linkLaunchMode) {
            // Authentication flows with existing accounts -> dismiss with an error.
            is LinkLaunchMode.Authentication -> dismissWithResult(
                LinkActivityResult.Failed(
                    error = error,
                    linkAccountUpdate = LinkAccountUpdate.None
                )
            )
            is LinkLaunchMode.Authorization -> dismissWithResult(
                LinkActivityResult.Failed(
                    error = IllegalStateException("Authorization mode is not supported in web"),
                    linkAccountUpdate = LinkAccountUpdate.None
                )
            )
            // Payment selection flows -> dismiss selecting Link with no selected payment method.
            is LinkLaunchMode.PaymentMethodSelection -> dismissWithResult(
                LinkActivityResult.Completed(
                    linkAccountUpdate = LinkAccountUpdate.None,
                    selectedPayment = null,
                    shippingAddress = null
                )
            )
            // Flows that end up in confirmation -> we can launch the web flow.
            is LinkLaunchMode.Confirmation,
            is LinkLaunchMode.Full -> if (paymentMethodMetadata.requiresBillingAddressForAutomaticTax) {
                // Web Link can't update its total while it's open, so it can't support a total that depends on
                // the billing address.
                dismissWithResult(
                    LinkActivityResult.Failed(
                        error = IllegalStateException(
                            "Native Link failed, and web Link doesn't support a total that depends on the " +
                                "billing address."
                        ),
                        linkAccountUpdate = LinkAccountUpdate.None
                    )
                )
            } else {
                launchWebFlow?.let { launcher ->
                    navigate(LinkScreen.Loading, clearStack = true)
                    launcher.invoke(linkConfiguration, paymentMethodMetadata)
                }
            }
        }
    }

    /**
     * [NavHost] handles back presses except for when backstack is empty, where it delegates
     * to the container activity. [onBackPressed] will be triggered on these empty backstack cases.
     */
    fun handleBackPressed() {
        dismissWithResult(
            LinkActivityResult.Canceled(
                linkAccountUpdate = linkAccountManager.linkAccountUpdate
            )
        )
    }

    fun registerForActivityResult(
        activityResultCaller: ActivityResultCaller,
        lifecycleOwner: LifecycleOwner,
    ) {
        confirmationHandler.register(activityResultCaller, lifecycleOwner)
    }

    fun navigate(screen: LinkScreen, clearStack: Boolean, launchSingleTop: Boolean = false) {
        navigationManager.tryNavigateTo(
            screen.route,
            isSingleTop = launchSingleTop,
            // If clearing the stack, pop to the start destination.
            popUpTo = if (clearStack) PopUpToBehavior.Start else null
        )
    }

    /**
     * Lets the current screen handle app bar back presses to navigate between its own internal steps.
     * Pass null once the screen can no longer go back.
     */
    fun setScreenBackHandler(handler: (() -> Unit)?) {
        screenBackHandler.value = handler
    }

    fun goBack() {
        screenBackHandler.value?.let {
            it()
            return
        }
        if (canDismissSheet) {
            navigationManager.tryNavigateBack()
        }
    }

    fun changeEmail() {
        savedStateHandle[SignUpViewModel.USE_LINK_CONFIGURATION_CUSTOMER_INFO] = false
        linkAccount?.let { linkAccount ->
            viewModelScope.launch {
                linkAccountManager.logOut(linkAccount)
            }
        }
        if (linkScreenState.value is ScreenState.VerificationDialog) {
            clearAccountAfterChangeEmail(loggedOut = false)
            _linkScreenState.value = ScreenState.FullScreen(initialDestination = LinkScreen.SignUp)
        } else {
            clearAccountAfterChangeEmail(loggedOut = true)
            navigate(LinkScreen.SignUp, clearStack = true)
        }
    }

    private fun clearAccountAfterChangeEmail(loggedOut: Boolean) {
        linkAccountHolder.set(
            LinkAccountUpdate.Value(
                account = null,
                lastUpdateReason = if (loggedOut) LoggedOut else null,
            )
        )
    }

    fun unregisterActivity() {
        launchWebFlow = null
    }

    override fun onCreate(owner: LifecycleOwner) {
        super.onCreate(owner)
        viewModelScope.launch {
            when (linkLaunchMode) {
                is LinkLaunchMode.Full,
                is LinkLaunchMode.PaymentMethodSelection,
                is LinkLaunchMode.Authentication,
                is LinkLaunchMode.Authorization ->
                    loadLink()
                is LinkLaunchMode.Confirmation ->
                    confirmLinkPayment(linkLaunchMode.selectedPayment)
            }
        }
    }

    private suspend fun loadLink() {
        val attestationCheckResult = linkAttestationCheck.invoke()
        when (attestationCheckResult) {
            is LinkAttestationCheck.Result.AttestationFailed -> {
                when (linkExpressMode) {
                    LinkExpressMode.DISABLED,
                    LinkExpressMode.ENABLED -> moveToWeb(attestationCheckResult.error)
                    LinkExpressMode.ENABLED_NO_WEB_FALLBACK -> updateScreenState(withAnimationDelay = true)
                }
            }
            LinkAttestationCheck.Result.Successful -> {
                updateScreenState(withAnimationDelay = true)
            }
            is LinkAttestationCheck.Result.Error,
            is LinkAttestationCheck.Result.AccountError -> {
                handleAccountError()
            }
        }
    }

    /**
     * Attempts to confirm payment eagerly if the Link flow was launched in confirmation mode.
     */
    private suspend fun confirmLinkPayment(selectedPayment: LinkPaymentMethod) = runCatching {
        require(selectedPayment.readyForConfirmation()) { "LinkPaymentMethod must be ready for confirmation" }
        val linkAccount = requireNotNull(linkAccount) { "LinkAccount must not be null for confirmation" }
        when (selectedPayment) {
            is LinkPaymentMethod.ConsumerPaymentDetails -> linkConfirmationHandler.confirm(
                paymentDetails = selectedPayment.details,
                cvc = selectedPayment.collectedCvc,
                billingPhone = selectedPayment.billingPhone,
                linkAccount = linkAccount,
            )
            is LinkPaymentMethod.LinkPaymentDetails -> linkConfirmationHandler.confirm(
                paymentDetails = selectedPayment.linkPaymentDetails,
                cvc = selectedPayment.collectedCvc,
                billingPhone = selectedPayment.billingPhone,
                linkAccount = linkAccount,
            )
        }
    }.onSuccess { confirmResult ->
        dismissWithResult(
            when (confirmResult) {
                LinkConfirmationResult.Canceled -> LinkActivityResult.Canceled(
                    reason = LinkActivityResult.Canceled.Reason.BackPressed,
                    linkAccountUpdate = LinkAccountUpdate.None
                )
                is LinkConfirmationResult.Failed -> LinkActivityResult.Failed(
                    IllegalStateException("Failed to confirm Link payment: ${confirmResult.message}"),
                    linkAccountUpdate = LinkAccountUpdate.None
                )
                is LinkConfirmationResult.Succeeded -> LinkActivityResult.Completed(
                    linkAccountUpdate = LinkAccountUpdate.Value(null, PaymentConfirmed),
                    intent = confirmResult.intent,
                    checkoutSessionResponse = confirmResult.checkoutSessionResponse,
                )
            }
        )
    }.onFailure { error ->
        dismissWithResult(
            LinkActivityResult.Failed(
                error,
                linkAccountUpdate = LinkAccountUpdate.None
            )
        )
    }

    @Suppress("CyclomaticComplexMethod")
    private suspend fun updateScreenState(
        withAnimationDelay: Boolean,
        consumerSessionRefresh: ConsumerSessionRefresh? = null,
        clearStack: Boolean = false,
    ) {
        val accountStatus = linkAccountManager.accountStatus.first()

        // Get linkAccount after getting `accountStatus` because account may be updated.
        val linkAccount = this.linkAccount

        val authorizing = linkLaunchMode is LinkLaunchMode.Authorization
        val cannotChangeEmails =
            !linkConfiguration.allowUserEmailEdits
        val authenticatingExistingAccount =
            (linkLaunchMode as? LinkLaunchMode.Authentication)?.existingOnly == true

        val screenState = when (accountStatus) {
            is AccountStatus.Error,
            AccountStatus.SignedOut -> {
                // Bail if the flow doesn't support the user entering an email.
                if (cannotChangeEmails || authenticatingExistingAccount || authorizing) {
                    val error = (accountStatus as? AccountStatus.Error)?.error
                    dismissWithResult(
                        LinkActivityResult.Failed(
                            error = error ?: NoLinkAccountFoundException(),
                            linkAccountUpdate = LinkAccountUpdate.None
                        )
                    )
                    return
                }
                ScreenState.FullScreen(LinkScreen.SignUp)
            }
            is AccountStatus.NeedsVerification -> {
                getVerificationScreenState(linkAccount)
            }
            AccountStatus.VerificationStarted -> {
                getVerificationScreenState(linkAccount)
            }
            is AccountStatus.Verified -> {
                getScreenStateWhenVerified(
                    accountStatus = accountStatus,
                    linkAccount = linkAccount!!,
                    consumerSessionRefresh = consumerSessionRefresh,
                ) ?: return
            }
        }

        if (screenState is ScreenState.FullScreen && withAnimationDelay) {
            // We add a tiny delay, which gives the loading screen a chance to fully inflate.
            // Otherwise, we get a weird scaling animation when we display the first non-loading screen.
            delay(LINK_DEFAULT_ANIMATION_DELAY_MILLIS)
        }
        if (clearStack && screenState is ScreenState.FullScreen) {
            navigate(screenState.initialDestination, clearStack = true)
            // We don't update linkScreenState or it'll double nav.
        } else {
            _linkScreenState.value = screenState
        }
    }

    /**
     * Determine the screen state when the account is verified.
     * Returns null if the flow has been dismissed and no action is required.
     */
    private fun getScreenStateWhenVerified(
        accountStatus: AccountStatus.Verified,
        linkAccount: LinkAccount,
        consumerSessionRefresh: ConsumerSessionRefresh?,
    ): ScreenState? {
        return when (linkLaunchMode) {
            is LinkLaunchMode.Authentication -> {
                if (accountStatus.meetsMinimumAuthenticationLevel) {
                    dismissWithResult(LinkActivityResult.Completed(linkAccountManager.linkAccountUpdate))
                    return null
                }
                // Handle edge case where status is "verified" but don't have a verified SMS session.
                // This can happen after registering a new user without verifying their phone number.
                ScreenState.VerificationDialog(linkAccount)
            }
            is LinkLaunchMode.Authorization -> {
                if (consumerSessionRefresh == null) {
                    // Prompting for consent _after verification_ is only supported for full screen consent.
                    if (accountStatus.consentPresentation !is ConsentPresentation.FullScreen) {
                        dismissWithResult(LinkActivityResult.Completed(linkAccountManager.linkAccountUpdate))
                        return null
                    }
                    ScreenState.FullScreen(LinkScreen.OAuthConsent)
                } else {
                    getScreenStateForAuthorizationAfterRefresh(
                        accountStatus = accountStatus,
                        refresh = consumerSessionRefresh
                    ) ?: return null
                }
            }
            is LinkLaunchMode.Confirmation,
            is LinkLaunchMode.Full,
            is LinkLaunchMode.PaymentMethodSelection -> {
                val linkScreen =
                    if (linkAccount.completedSignup && linkLaunchMode.selectedPayment() == null) {
                        // We just completed signup, but haven't added a payment method yet.
                        when (addPaymentMethodOptionsFactory.create(linkAccount).default) {
                            is AddPaymentMethodOption.Bank -> LinkScreen.Wallet
                            // Default to previous behavior, even though this could be better.
                            else -> LinkScreen.PaymentMethod
                        }
                    } else {
                        // We have a verified account or we're relaunching after signing up
                        // and adding a payment then show the wallet.
                        linkConfiguration.walletScreen(linkAccount, linkLaunchMode)
                    }
                ScreenState.FullScreen(linkScreen)
            }
        }
    }

    /**
     * Determine the screen state after refreshing the consumer session in Authorization mode.
     * Returns null if the flow should be dismissed.
     */
    @VisibleForTesting
    internal fun getScreenStateForAuthorizationAfterRefresh(
        accountStatus: AccountStatus.Verified,
        refresh: ConsumerSessionRefresh,
    ): ScreenState? {
        return when (val status = refresh.linkAuthIntent?.status) {
            LinkAuthIntent.Status.Consented -> {
                dismissWithResult(
                    LinkActivityResult.Completed(
                        linkAccountUpdate = linkAccountManager.linkAccountUpdate,
                        authorizationConsentGranted = true
                    )
                )
                null
            }
            LinkAuthIntent.Status.Rejected -> {
                dismissWithResult(
                    LinkActivityResult.Completed(
                        linkAccountUpdate = linkAccountManager.linkAccountUpdate,
                        authorizationConsentGranted = false
                    )
                )
                null
            }
            LinkAuthIntent.Status.Created,
            LinkAuthIntent.Status.Expired -> {
                dismissWithResult(
                    LinkActivityResult.Failed(
                        linkAccountUpdate = linkAccountManager.linkAccountUpdate,
                        error = IllegalStateException(
                            "Unexpected LAI status when account is verified: ${status.name}"
                        )
                    )
                )
                null
            }
            // Assume 'authenticated' when LAI is unavailable because we might not support web consent,
            // in which case we assume consent wasn't granted.
            null, LinkAuthIntent.Status.Authenticated -> {
                // Prompting for consent _after verification_ is only supported for full screen consent.
                if (accountStatus.consentPresentation !is ConsentPresentation.FullScreen) {
                    dismissWithResult(LinkActivityResult.Completed(linkAccountManager.linkAccountUpdate))
                    null
                } else {
                    ScreenState.FullScreen(LinkScreen.OAuthConsent)
                }
            }
        }
    }

    private fun getVerificationScreenState(linkAccount: LinkAccount?): ScreenState {
        return if (linkAccount != null && linkExpressMode != LinkExpressMode.DISABLED) {
            ScreenState.VerificationDialog(linkAccount)
        } else {
            ScreenState.FullScreen(LinkScreen.Verification)
        }
    }

    private suspend fun handleAccountError() {
        linkAccountManager.logOut()
        linkAccountHolder.set(LinkAccountUpdate.Value(account = null, lastUpdateReason = LoggedOut))
        updateScreenState(withAnimationDelay = true)
    }

    private fun dismissWithResult(result: LinkActivityResult) {
        viewModelScope.launch {
            // Let total updates finish first, so the session the caller loads next reflects them.
            linkTotalUpdater.awaitIdle()
            _result.emit(result)
        }
    }

    companion object {
        fun factory(savedStateHandle: SavedStateHandle? = null): ViewModelProvider.Factory = viewModelFactory {
            initializer {
                val handle: SavedStateHandle = savedStateHandle ?: createSavedStateHandle()
                val app = this[APPLICATION_KEY] as Application
                val args: NativeLinkArgs = getArgs(handle) ?: throw NoArgsException()
                DaggerNativeLinkComponent
                    .factory()
                    .create(
                        configuration = args.configuration,
                        paymentMethodMetadata = args.paymentMethodMetadata,
                        paymentElementCallbackIdentifier = args.paymentElementCallbackIdentifier,
                        context = app,
                        savedStateHandle = handle,
                        application = app,
                        linkExpressMode = args.linkExpressMode,
                        linkLaunchMode = args.launchMode,
                        linkAccountUpdate = args.linkAccountInfo,
                        requestSurface = args.requestSurface,
                        statusBarColor = args.statusBarColor,
                    )
                    .viewModel
            }
        }
    }
}

internal sealed interface ScreenState {
    data class VerificationDialog(val linkAccount: LinkAccount) : ScreenState
    data class FullScreen(val initialDestination: LinkScreen) : ScreenState
}

internal class NoArgsException : IllegalArgumentException("NativeLinkArgs not found")
