package com.stripe.android.paymentsheet

import com.stripe.android.link.LinkConfiguration
import com.stripe.android.link.LinkConfigurationCoordinator
import com.stripe.android.link.attestation.LinkAttestationCheck
import com.stripe.android.link.model.LinkAccount
import com.stripe.android.model.PaymentMethod
import com.stripe.android.paymentsheet.state.LinkState
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.DelicateCoroutinesApi
import kotlinx.coroutines.GlobalScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
internal class LinkHandler @Inject constructor(
    val linkConfigurationCoordinator: LinkConfigurationCoordinator,
) {
    private val _isLinkEnabled = MutableStateFlow<Boolean?>(null)
    val isLinkEnabled: StateFlow<Boolean?> = _isLinkEnabled

    private val _linkConfiguration = MutableStateFlow<LinkConfiguration?>(null)
    val linkConfiguration: StateFlow<LinkConfiguration?> = _linkConfiguration.asStateFlow()

    fun setupLink(state: LinkState?) {
        _isLinkEnabled.value = state != null

        if (state == null) return

        _linkConfiguration.value = state.configuration

        // trigger component creation on Link handler setup so that it gets
        // cached in the coordinator.
        linkConfigurationCoordinator.getComponent(state.configuration)
    }

    suspend fun setupLinkWithEagerLaunch(
        state: LinkState?,
        customerPaymentMethods: List<PaymentMethod>,
    ): Boolean {
        setupLink(state)

        val configuration = state?.configuration ?: return false
        val linkGate = linkConfigurationCoordinator.linkGate(configuration)
        if (linkGate.suppress2faModal) return false

        if (customerPaymentMethods.isNotEmpty()) {
            // Allow the user to check out in a single click if they already have
            // saved payment methods.
            return false
        }

        return when (state.loginState) {
            LinkState.LoginState.LoggedIn,
            LinkState.LoginState.NeedsVerification -> {
                attestationCheckPassed(configuration)
            }
            LinkState.LoginState.NeedsWebVerification,
            LinkState.LoginState.LoggedOut -> {
                false
            }
        }
    }

    private suspend fun attestationCheckPassed(configuration: LinkConfiguration): Boolean {
        val linkAttestationCheck = linkConfigurationCoordinator
            .linkAttestationCheck(configuration)
            .invoke()
        return when (linkAttestationCheck) {
            is LinkAttestationCheck.Result.AccountError,
            is LinkAttestationCheck.Result.AttestationFailed,
            is LinkAttestationCheck.Result.Error -> {
                false
            }
            LinkAttestationCheck.Result.Successful -> {
                true
            }
        }
    }

    @OptIn(DelicateCoroutinesApi::class)
    fun logOut() {
        val configuration = linkConfiguration.value ?: return

        GlobalScope.launch {
            // This usage is intentional. We want the request to be sent without regard for the UI lifecycle.
            linkConfigurationCoordinator.logOut(configuration = configuration)
        }
    }

    /**
     * Makes a best-effort request to log out of [linkAccount] with the [configuration] it was loaded with.
     *
     * Unlike [logOut], which logs out whatever account is held when the request runs, this targets an account that
     * was already discarded locally, so it still works after the held state is cleared or reconfigured.
     *
     * This returns without waiting for the request and doesn't read or change any held Link account state.
     */
    @OptIn(DelicateCoroutinesApi::class)
    fun logOutDiscardedAccount(configuration: LinkConfiguration, linkAccount: LinkAccount) {
        val linkAccountManager = linkConfigurationCoordinator.getComponent(configuration).linkAccountManager

        // Detached from the UI lifecycle, like logOut() above. Starting undispatched issues the request for the
        // captured account right away; the repository moves to a background dispatcher before any network work.
        // Failures are reported by the account manager.
        GlobalScope.launch(start = CoroutineStart.UNDISPATCHED) {
            linkAccountManager.logOut(linkAccount)
        }
    }
}
