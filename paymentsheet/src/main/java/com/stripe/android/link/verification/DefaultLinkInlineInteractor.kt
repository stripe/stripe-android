package com.stripe.android.link.verification

import androidx.lifecycle.SavedStateHandle
import com.stripe.android.core.Logger
import com.stripe.android.link.LinkConfiguration
import com.stripe.android.link.LinkConfigurationCoordinator
import com.stripe.android.link.LinkExpressMode
import com.stripe.android.link.LinkLaunchMode
import com.stripe.android.link.LinkPaymentLauncher
import com.stripe.android.link.account.LinkAccountManager
import com.stripe.android.link.analytics.LinkEventsReporter
import com.stripe.android.link.effectiveLinkBrand
import com.stripe.android.link.model.AccountStatus
import com.stripe.android.link.model.LinkAccount
import com.stripe.android.link.ui.verification.VerificationViewState
import com.stripe.android.link.ui.wallet.toDefaultPaymentUI
import com.stripe.android.link.utils.errorMessage
import com.stripe.android.link.verification.VerificationState.Render2FA
import com.stripe.android.lpmfoundations.paymentmethod.PaymentMethodMetadata
import com.stripe.android.model.ConsumerSession.VerificationFactor.FactorType
import com.stripe.android.model.VerificationType
import com.stripe.android.paymentsheet.flowcontroller.DefaultFlowController.Companion.WALLETS_BUTTON_LINK_LAUNCHER
import com.stripe.android.uicore.elements.OTPElementFactory
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject
import javax.inject.Named
import javax.inject.Singleton

/**
 * Default implementation of [LinkInlineInteractor] that handles 2FA verification.
 */
@Singleton
internal class DefaultLinkInlineInteractor @Inject constructor(
    private val coroutineScope: CoroutineScope,
    private val linkConfigurationCoordinator: LinkConfigurationCoordinator,
    @Named(WALLETS_BUTTON_LINK_LAUNCHER) private val linkLauncher: LinkPaymentLauncher,
    private val logger: Logger,
    private val savedStateHandle: SavedStateHandle,
    private val linkEventsReporter: LinkEventsReporter
) : LinkInlineInteractor {

    override val otpElement = OTPElementFactory.create()

    override val state: StateFlow<LinkInlineState> = savedStateHandle.getStateFlow(
        key = LINK_EMBEDDED_STATE_KEY,
        initialValue = LinkInlineState(
            verificationState = VerificationState.Loading,
        )
    )

    /**
     * Sets up Link verification domain logic (should be called once when initializing)
     */
    override fun setup(paymentMethodMetadata: PaymentMethodMetadata) {
        val linkConfiguration = paymentMethodMetadata.linkState?.configuration
        if (linkConfiguration == null) {
            // If there is no Link account manager, we don't need to handle verification.
            updateState { it.copy(verificationState = VerificationState.RenderButton) }
            return
        }

        if (linkConfigurationCoordinator.linkGate(linkConfiguration).useInlineOtpInWalletButtons.not()) {
            // If the feature flag is disabled, do not start Link verification.
            updateState { it.copy(verificationState = VerificationState.RenderButton) }
            return
        }

        val linkAccountManager = linkConfigurationCoordinator
            .getComponent(linkConfiguration).linkAccountManager
        val linkAccount = linkAccountManager.linkAccountInfo.value.account
        if (linkAccount == null || linkAccount.accountStatus !is AccountStatus.NeedsVerification) {
            // If there is no Link account or verification is not needed, don't start verification.
            updateState { it.copy(verificationState = VerificationState.RenderButton) }
            return
        }
        if (!linkAccount.canStartSmsVerification) {
            // Inline 2FA only supports SMS, so let Link handle accounts that need another factor.
            updateState { it.copy(verificationState = VerificationState.RenderButton) }
            return
        }
        updateState {
            it.copy(
                verificationState = linkAccount.initial2FAState(
                    linkConfiguration = linkConfiguration,
                    paymentMethodMetadata = paymentMethodMetadata,
                )
            )
        }
        observeOtp(linkAccountManager)
        startVerification()
    }

    fun observeOtp(linkAccountManager: LinkAccountManager) {
        // Setup OTP completion handling using shared OTP element
        coroutineScope.launch {
            otpElement.otpCompleteFlow.collect { code ->
                val verificationState = state.value.verificationState
                if (verificationState is Render2FA && verificationState.viewState.isProcessing.not()) {
                    // Update to processing state
                    update2FAState { viewState ->
                        viewState.copy(
                            isProcessing = true,
                            errorMessage = null
                        )
                    }
                    // confirm verification
                    val result = linkAccountManager.confirmVerification(
                        code = code,
                        type = VerificationType.SMS,
                        consentGranted = null,
                        analyticsSurface = null,
                    )
                    onConfirmationResult(verificationState, result)
                }
            }
        }
    }

    fun onConfirmationResult(
        verificationState: Render2FA,
        result: Result<LinkAccount>
    ) {
        result
            .onSuccess {
                val accountManager = verificationState.linkAccountManager()
                linkLauncher.present(
                    configuration = verificationState.linkConfiguration,
                    paymentMethodMetadata = verificationState.paymentMethodMetadata,
                    linkAccountInfo = accountManager.linkAccountInfo.value,
                    launchMode = LinkLaunchMode.PaymentMethodSelection(null),
                    linkExpressMode = LinkExpressMode.ENABLED,
                    // Selection-only launch; Link returns a selection here and never confirms, so
                    // there is no auth surface to color.
                    statusBarColor = null,
                )
                // No UI changes - keep the 2FA until we get a result from the Link payment selection flow.
            }.onFailure { error ->
                update2FAState { viewState ->
                    viewState.copy(
                        isProcessing = false,
                        errorMessage = error.errorMessage
                    )
                }
            }
    }

    private val LinkAccount.canStartSmsVerification: Boolean
        get() = usableVerificationFactor(FactorType.Sms) != null

    private fun LinkAccount.initial2FAState(
        linkConfiguration: LinkConfiguration,
        paymentMethodMetadata: PaymentMethodMetadata,
    ) = Render2FA(
        linkConfiguration = linkConfiguration,
        paymentMethodMetadata = paymentMethodMetadata,
        viewState = VerificationViewState(
            isTestMode = !linkConfiguration.stripeIntent.isLiveMode,
            authFlow = null,
            email = email,
            redactedPhoneNumber = redactedPhoneNumber,
            isProcessing = false,
            isSendingNewCode = false,
            didSendNewCode = false,
            isDialog = true,
            requestFocus = false,
            errorMessage = null,
            defaultPayment = displayablePaymentDetails?.toDefaultPaymentUI(
                linkConfiguration.enableDisplayableDefaultValuesInEce
            ),
            allowLogout = true,
            linkBrand = linkConfiguration.effectiveLinkBrand(this@initial2FAState),
        )
    )

    private fun updateState(block: (LinkInlineState) -> LinkInlineState) {
        val currentState = state.value
        savedStateHandle[LINK_EMBEDDED_STATE_KEY] = block(currentState)
    }

    private fun update2FAState(
        block: (VerificationViewState) -> VerificationViewState,
    ) {
        val currentState = state.value.verificationState
        if (currentState is Render2FA) {
            val newState = currentState.copy(viewState = block(currentState.viewState))
            updateState { it.copy(verificationState = newState) }
        } else {
            logger.error(
                "Expected Render2FA state but found ${currentState::class.simpleName}. Resetting to RenderButton."
            )
            updateState { it.copy(verificationState = VerificationState.RenderButton) }
        }
    }

    private fun Render2FA.linkAccountManager(): LinkAccountManager {
        return linkConfigurationCoordinator.getComponent(linkConfiguration).linkAccountManager
    }

    fun onLinkResult() {
        // Regardless of the Link result, the user completed verification,
        // so we can reset the verification state to RenderButton.
        updateState { it.copy(verificationState = VerificationState.RenderButton) }
    }

    override fun resendCode() {
        linkEventsReporter.on2FAResendCode(verificationType = "SMS", surface = null)
        otpElement.controller.reset()
        update2FAState { viewState ->
            viewState.copy(
                isSendingNewCode = true,
                errorMessage = null
            )
        }
        startVerification(isResend = true)
    }

    override fun didShowCodeSentNotification() {
        update2FAState { viewState ->
            viewState.copy(didSendNewCode = false)
        }
    }

    private fun startVerification(isResend: Boolean = false) {
        update2FAState { viewState ->
            viewState.copy(errorMessage = null)
        }

        coroutineScope.launch {
            val currentState = state.value.verificationState
            if (currentState is Render2FA) {
                val linkAccountManager = currentState.linkAccountManager()
                val result = linkAccountManager.startVerification(
                    type = VerificationType.SMS,
                    accountPhoneNumber = null,
                    isResend = isResend,
                    analyticsSurface = null,
                )
                val error = result.exceptionOrNull()

                update2FAState { viewState ->
                    viewState.copy(
                        isSendingNewCode = false,
                        didSendNewCode = viewState.isSendingNewCode && error == null,
                        errorMessage = error?.errorMessage,
                    )
                }
            }
        }
    }

    companion object {
        private const val LINK_EMBEDDED_STATE_KEY = "LINK_EMBEDDED_STATE_KEY"
    }
}
