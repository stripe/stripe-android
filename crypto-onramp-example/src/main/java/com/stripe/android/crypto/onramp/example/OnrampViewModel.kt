package com.stripe.android.crypto.onramp.example

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.createSavedStateHandle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.CreationExtras
import com.github.kittinunf.fuel.core.FuelError
import com.github.kittinunf.result.Result
import com.stripe.android.core.utils.requireApplication
import com.stripe.android.crypto.onramp.OnrampCoordinator
import com.stripe.android.crypto.onramp.example.model.AuthorizeEvent
import com.stripe.android.crypto.onramp.example.model.CheckoutEvent
import com.stripe.android.crypto.onramp.example.model.IdentifierInputEntry
import com.stripe.android.crypto.onramp.example.model.KEY_UI_STATE
import com.stripe.android.crypto.onramp.example.model.KycResidence
import com.stripe.android.crypto.onramp.example.model.OnrampUiState
import com.stripe.android.crypto.onramp.example.model.OnrampUserData
import com.stripe.android.crypto.onramp.example.model.Screen
import com.stripe.android.crypto.onramp.example.model.SourceCurrency
import com.stripe.android.crypto.onramp.example.network.CustomerWallet
import com.stripe.android.crypto.onramp.example.network.OnrampSessionResponse
import com.stripe.android.crypto.onramp.example.network.SettlementSpeed
import com.stripe.android.crypto.onramp.example.network.TestBackendRepository
import com.stripe.android.crypto.onramp.example.network.backendError
import com.stripe.android.crypto.onramp.example.network.displayMessage
import com.stripe.android.crypto.onramp.example.store.OnrampUserDataStore
import com.stripe.android.crypto.onramp.model.CryptoNetwork
import com.stripe.android.crypto.onramp.model.KycInfo
import com.stripe.android.crypto.onramp.model.LinkUserInfo
import com.stripe.android.crypto.onramp.model.OnrampAttachKycInfoResult
import com.stripe.android.crypto.onramp.model.OnrampAuthorizeResult
import com.stripe.android.crypto.onramp.model.OnrampCallbacks
import com.stripe.android.crypto.onramp.model.OnrampCheckoutResult
import com.stripe.android.crypto.onramp.model.OnrampCollectPaymentMethodResult
import com.stripe.android.crypto.onramp.model.OnrampConfigurationResult
import com.stripe.android.crypto.onramp.model.OnrampCreateCryptoPaymentTokenResult
import com.stripe.android.crypto.onramp.model.OnrampDeleteWalletAddressResult
import com.stripe.android.crypto.onramp.model.OnrampGetWalletOwnershipChallengeResult
import com.stripe.android.crypto.onramp.model.OnrampHasLinkAccountResult
import com.stripe.android.crypto.onramp.model.OnrampKycResult
import com.stripe.android.crypto.onramp.model.OnrampLogOutResult
import com.stripe.android.crypto.onramp.model.OnrampPartnerTermsResult
import com.stripe.android.crypto.onramp.model.OnrampRegisterLinkUserResult
import com.stripe.android.crypto.onramp.model.OnrampRegisterWalletAddressResult
import com.stripe.android.crypto.onramp.model.OnrampRetrieveMissingIdentifiersResult
import com.stripe.android.crypto.onramp.model.OnrampSubmitIdentifiersResult
import com.stripe.android.crypto.onramp.model.OnrampSubmitWalletOwnershipSignatureResult
import com.stripe.android.crypto.onramp.model.OnrampTokenAuthenticationResult
import com.stripe.android.crypto.onramp.model.OnrampUpdatePhoneNumberResult
import com.stripe.android.crypto.onramp.model.OnrampUserAttestationResult
import com.stripe.android.crypto.onramp.model.OnrampVerifyIdentityResult
import com.stripe.android.crypto.onramp.model.OnrampVerifyKycInfoResult
import com.stripe.android.crypto.onramp.model.PaymentMethodDisplayData
import com.stripe.android.crypto.onramp.model.SamsungPayAvailabilityResult
import com.stripe.android.crypto.onramp.model.compliance.ComplianceIdentifier
import com.stripe.android.crypto.onramp.model.compliance.ComplianceIdentifierAlternativeGroup
import com.stripe.android.crypto.onramp.model.compliance.ComplianceIdentifierRequirement
import com.stripe.android.crypto.onramp.model.compliance.ComplianceIdentifierRequirements
import com.stripe.android.crypto.onramp.model.compliance.ComplianceIdentifierType
import com.stripe.android.crypto.onramp.model.compliance.SubmitIdentifiersResult
import com.stripe.android.link.utils.isLinkAuthorizationError
import com.stripe.android.paymentsheet.PaymentSheet
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

internal data class OnrampAlert(
    val title: String,
    val message: String,
)

@Suppress("TooManyFunctions", "LargeClass")
internal class OnrampViewModel(
    application: Application,
    private val savedStateHandle: SavedStateHandle
) : AndroidViewModel(application) {

    internal val callbacks = OnrampCallbacks()
        .verifyIdentityCallback(callback = ::onVerifyIdentityResult)
        .verifyKycCallback(callback = ::onVerifyKycResult)
        .kycCallback(callback = ::onKycResult)
        .checkoutCallback(callback = ::onCheckoutResult)
        .collectPaymentCallback(callback = ::onCollectPaymentResult)
        .authorizeCallback(callback = ::onAuthorizeResult)
        .onrampSessionClientSecretProvider(callback = ::checkoutWithBackend)
        .googlePayIsReadyCallback(callback = ::googlePayIsReady)
        .samsungPayIsReadyCallback { isReady, result -> samsungPayIsReady(isReady, result) }
        .userAttestationCallback(callback = ::onUserAttestationResult)
        .termsAndConditionsCallback { onPartnerTermsResult("Terms and conditions", it) }
        .termsOfServiceCallback { onPartnerTermsResult("Terms of service", it) }

    val onrampCoordinator: OnrampCoordinator =
        OnrampCoordinator.Builder().build(getApplication(), savedStateHandle, callbacks)

    private val testBackendRepository = TestBackendRepository()
    private val userDataStore = OnrampUserDataStore(getApplication<Application>().applicationContext)

    // Read once at creation, before the UI state starts being saved, so it reflects only state
    // restored from a previous instance.
    private val savedUiState: OnrampUiState? = savedStateHandle[KEY_UI_STATE]

    private val _uiState = MutableStateFlow(
        savedUiState ?: OnrampUiState(
            walletEmail = null,
            walletPhone = null,
            walletCountry = null,
            walletFullName = null,
            walletRawPhone = null,
            kycResidence = KycResidence.UnitedStates,
        )
    )
    val uiState: StateFlow<OnrampUiState> = _uiState.asStateFlow()

    private val _message = MutableStateFlow<String?>(null)
    val message: StateFlow<String?> = _message.asStateFlow()

    private val _initializationFailureAlert = MutableStateFlow<OnrampAlert?>(null)
    val initializationFailureAlert: StateFlow<OnrampAlert?> =
        _initializationFailureAlert.asStateFlow()

    // Whether Onramp has been configured with the backend's publishable key. The Activity waits
    // for this before creating the presenter, which reads the configuration when it's created.
    private val _onrampConfigured = MutableStateFlow(false)
    val onrampConfigured: StateFlow<Boolean> = _onrampConfigured.asStateFlow()

    private val _checkoutEvent = MutableStateFlow<CheckoutEvent?>(null)
    val checkoutEvent: StateFlow<CheckoutEvent?> = _checkoutEvent.asStateFlow()

    private val _authorizeEvent = MutableStateFlow<AuthorizeEvent?>(null)
    val authorizeEvent: StateFlow<AuthorizeEvent?> = _authorizeEvent.asStateFlow()

    private val _updateAddressEvent = MutableStateFlow(false)
    val updateAddressEvent: StateFlow<Boolean> = _updateAddressEvent.asStateFlow()

    private var initializationJob: Job? = null

    init {
        initialize()

        viewModelScope.launch {
            _uiState.collect { state ->
                savedStateHandle[KEY_UI_STATE] = state
            }
        }
    }

    /**
     * Retries initialization after loading the backend configuration or configuring Onramp failed.
     */
    fun retryInitialization() {
        _initializationFailureAlert.value = null
        initialize()
    }

    private fun initialize() {
        if (_onrampConfigured.value || initializationJob?.isActive == true) return

        initializationJob = viewModelScope.launch {
            // Stay on the loading screen until Onramp is configured, so sign-in can't start without it.
            if (!configureOnramp()) return@launch

            if (savedUiState == null) {
                // Seamless sign-in needs a stored session and Link SSO enabled for the backend.
                val savedUser = userDataStore.load()?.takeIf { _uiState.value.linkSsoEnabled }
                _uiState.update { currentState ->
                    savedUser?.let {
                        currentState.copy(
                            email = it.email,
                            sessionToken = it.sessionToken,
                            cryptoCustomerId = it.cryptoCustomerId,
                            screen = Screen.SeamlessSignIn
                        )
                    } ?: currentState.copy(screen = Screen.LoginSignup)
                }
            }
        }
    }

    /**
     * Configures Onramp with the backend's publishable key. Returns whether it succeeded.
     */
    private suspend fun configureOnramp(): Boolean {
        val configuration = when (val result = testBackendRepository.fetchConfiguration()) {
            is Result.Success -> result.value
            is Result.Failure -> {
                _initializationFailureAlert.value = OnrampAlert(
                    title = "Failed to load the backend configuration",
                    message = result.error.displayMessage
                )
                return false
            }
        }

        _uiState.update { it.copy(linkSsoEnabled = configuration.linkSsoEnabled) }

        val configurationResult = onrampCoordinator.configure(
            OnrampConfigurationFactory.create(publishableKey = configuration.publishableKey)
        )
        return when (configurationResult) {
            is OnrampConfigurationResult.Completed -> {
                _onrampConfigured.value = true
                true
            }
            is OnrampConfigurationResult.Failed -> {
                _initializationFailureAlert.value = OnrampAlert(
                    title = "Failed to initialize CryptoOnrampCoordinator",
                    message = configurationResult.error.message ?: "Unknown error"
                )
                false
            }
        }
    }

    fun continueWithEmail(email: String) {
        checkIfLinkUser(email)
    }

    fun seamlessSignInContinue() = viewModelScope.launch {
        val sessionToken = _uiState.value.sessionToken
        if (sessionToken == null) {
            userDataStore.clear()
            resetToLoginSignup(message = "No session found, please sign in again")
            return@launch
        }

        when (val result = testBackendRepository.createLinkAuthToken(sessionToken)) {
            is Result.Success -> {
                val authResult = onrampCoordinator.authenticateUserWithToken(
                    result.value.linkAuthTokenClientSecret
                )

                when (authResult) {
                    is OnrampTokenAuthenticationResult.Completed -> {
                        _message.value = "Seamless sign-in successful!"
                        _uiState.update {
                            it.copy(
                                screen = Screen.AuthenticatedOperations,
                                loadingMessage = null
                            )
                        }
                    }
                    is OnrampTokenAuthenticationResult.Failed -> {
                        userDataStore.clear()
                        resetToLoginSignup(
                            message = "Seamless sign-in failed: ${authResult.error.message}"
                        )
                    }
                }
            }
            is Result.Failure -> {
                userDataStore.clear()
                resetToLoginSignup(message = "Seamless sign-in failed: ${result.error.displayMessage}")
            }
        }
    }

    private fun checkIfLinkUser(email: String) = viewModelScope.launch {
        val trimmedEmail = validateEmail(email) ?: return@launch

        _uiState.update {
            it.copy(
                screen = Screen.Loading,
                email = trimmedEmail,
                loadingMessage = "Checking user..."
            )
        }

        when (val result = onrampCoordinator.hasLinkAccount(trimmedEmail)) {
            is OnrampHasLinkAccountResult.Completed -> {
                if (result.hasLinkAccount) {
                    _message.value = "User exists in Link. Please authenticate"
                    _uiState.update {
                        it.copy(
                            screen = Screen.Authentication,
                            loadingMessage = null
                        )
                    }
                } else {
                    _message.value = "User does not exist in Link. Please register"
                    _uiState.update {
                        it.copy(
                            screen = Screen.Registration,
                            loadingMessage = null
                        )
                    }
                }
            }
            is OnrampHasLinkAccountResult.Failed -> {
                resetToLoginSignup(message = "Lookup failed: ${result.error.message}")
            }
        }
    }

    fun onBackToLoginSignup() {
        val googlePayIsReady = _uiState.value.googlePayIsReady
        val samsungPayIsReady = _uiState.value.samsungPayIsReady
        val linkSsoEnabled = _uiState.value.linkSsoEnabled
        val savedUser = userDataStore.load()?.takeIf { linkSsoEnabled }

        _uiState.value = savedUser?.let {
            OnrampUiState(
                walletEmail = null,
                walletPhone = null,
                walletCountry = null,
                walletFullName = null,
                walletRawPhone = null,
                email = it.email,
                sessionToken = it.sessionToken,
                cryptoCustomerId = it.cryptoCustomerId,
                linkSsoEnabled = linkSsoEnabled,
                screen = Screen.SeamlessSignIn,
                googlePayIsReady = googlePayIsReady,
                samsungPayIsReady = samsungPayIsReady,
                kycResidence = KycResidence.UnitedStates,
            )
        } ?: OnrampUiState(
            walletEmail = null,
            walletPhone = null,
            walletCountry = null,
            walletFullName = null,
            walletRawPhone = null,
            linkSsoEnabled = linkSsoEnabled,
            screen = Screen.LoginSignup,
            googlePayIsReady = googlePayIsReady,
            samsungPayIsReady = samsungPayIsReady,
            kycResidence = KycResidence.UnitedStates,
        )
    }

    fun clearMessage() {
        _message.value = null
    }

    fun onVerifyIdentityResult(result: OnrampVerifyIdentityResult) {
        when (result) {
            is OnrampVerifyIdentityResult.Completed -> {
                _message.value = "Identity Verification completed"
                _uiState.update {
                    it.copy(
                        screen = Screen.AuthenticatedOperations,
                        loadingMessage = null
                    )
                }
            }
            is OnrampVerifyIdentityResult.Cancelled -> {
                _message.value = "Identity Verification cancelled, please try again"
                _uiState.update { it.copy(loadingMessage = null) }
            }
            is OnrampVerifyIdentityResult.Failed -> {
                resetToLoginSignup(
                    message = "Identity Verification failed: ${result.error.message}"
                )
            }
        }
    }

    fun onUserAttestationResult(result: OnrampUserAttestationResult) {
        when (result) {
            is OnrampUserAttestationResult.Confirmed -> {
                _message.value = "User Attestation Confirmed"
            }
            is OnrampUserAttestationResult.Failed -> {
                _message.value = "User Attestation failed: ${result.error.message}"
            }
            is OnrampUserAttestationResult.Cancelled -> {
                _message.value = "User Attestation cancelled, please try again"
            }
        }
    }

    private fun onPartnerTermsResult(
        label: String,
        result: OnrampPartnerTermsResult,
    ) {
        _message.value = when (result) {
            is OnrampPartnerTermsResult.Accepted -> "$label accepted"
            is OnrampPartnerTermsResult.NotRequired -> "$label not required"
            is OnrampPartnerTermsResult.Cancelled -> "$label cancelled"
            is OnrampPartnerTermsResult.Failed -> "$label failed: ${result.error.message}"
        }
    }

    fun onVerifyKycResult(result: OnrampVerifyKycInfoResult) {
        when (result) {
            is OnrampVerifyKycInfoResult.Confirmed -> {
                _message.value = "KYC Verification Completed"
            }
            is OnrampVerifyKycInfoResult.UpdateAddress -> {
                _updateAddressEvent.value = true
                _message.value = "KYC Verification Requires Address Update"
            }
            is OnrampVerifyKycInfoResult.Cancelled -> {
                _message.value = "KYC Verification Cancelled"
            }
            is OnrampVerifyKycInfoResult.Failed -> {
                _message.value = "KYC Verification Failed: ${result.error.message}"
            }
        }
    }

    fun onKycResult(result: OnrampKycResult) {
        _message.value = when (result) {
            is OnrampKycResult.NotRequired -> "KYC Not Required"
            is OnrampKycResult.PendingVerification -> "KYC Pending Verification"
            is OnrampKycResult.Submitted -> "KYC Submitted"
            is OnrampKycResult.Cancelled -> "KYC Cancelled"
            is OnrampKycResult.Failed -> "KYC Failed: ${result.error.message}"
        }
    }

    fun clearUpdateAddressEvent() {
        _updateAddressEvent.value = false
    }

    fun onCollectPaymentResult(result: OnrampCollectPaymentMethodResult) {
        when (result) {
            is OnrampCollectPaymentMethodResult.Completed -> {
                _message.value = "Payment selection completed"
                _uiState.update {
                    it.copy(
                        walletEmail = result.kycInfo?.email,
                        walletPhone = result.kycInfo?.phone,
                        walletCountry = result.kycInfo?.address?.country,
                        walletFullName = listOfNotNull(result.kycInfo?.firstName, result.kycInfo?.lastName)
                            .filter { it.isNotBlank() }
                            .joinToString(" ")
                            .takeIf { it.isNotEmpty() },
                        walletRawPhone = result.kycInfo?.rawPhone,
                        selectedPaymentData = result.displayData,
                        kycFirstName = result.kycInfo?.firstName ?: it.kycFirstName,
                        kycLastName = result.kycInfo?.lastName ?: it.kycLastName,
                        kycBirthCountry = result.kycInfo?.birthCountry?.value ?: it.kycBirthCountry,
                        kycBirthCity = result.kycInfo?.birthCity ?: it.kycBirthCity,
                        kycNationalities = result.kycInfo?.nationalities
                            ?.takeIf { nationalities -> nationalities.isNotEmpty() }
                            ?.joinToString(", ") { nationality -> nationality.value }
                            ?: it.kycNationalities,
                        kycAddress = result.kycInfo?.address ?: it.kycAddress,
                        loadingMessage = null
                    )
                }
            }
            is OnrampCollectPaymentMethodResult.Cancelled -> {
                _message.value = "Payment selection cancelled, please try again"
                _uiState.update { it.copy(loadingMessage = null) }
            }
            is OnrampCollectPaymentMethodResult.Failed -> {
                handleError(result.error) {
                    _message.value = "Payment selection failed: ${result.error.message}"
                    _uiState.update {
                        it.copy(
                            loadingMessage = null
                        )
                    }
                }
            }
        }
    }

    fun onAuthorizeResult(result: OnrampAuthorizeResult) {
        when (result) {
            is OnrampAuthorizeResult.Consented -> {
                val flowToken = _uiState.value.linkAuthFlowToken
                if (flowToken == null) {
                    // The SDK reauthorized an intent that the backend session was already created for.
                    onAuthorizationCompleted()
                } else {
                    viewModelScope.launch {
                        completeAuthorization(flowToken = flowToken, cryptoCustomerId = result.customerId)
                    }
                }
            }
            is OnrampAuthorizeResult.Denied -> {
                _message.value = "Authorization denied by user."
            }
            is OnrampAuthorizeResult.Canceled -> {
                _message.value = "Authorization cancelled by user."
            }
            is OnrampAuthorizeResult.Failed -> {
                _message.value = "Authorization failed: ${result.error.message}"
            }
        }
    }

    fun onCheckoutResult(result: OnrampCheckoutResult) {
        when (result) {
            is OnrampCheckoutResult.Completed -> {
                _message.value = "Checkout completed successfully!"
                _uiState.update {
                    it.copy(
                        screen = Screen.AuthenticatedOperations,
                        loadingMessage = null
                    )
                }
            }
            is OnrampCheckoutResult.Canceled -> {
                _message.value = "Checkout was canceled by the user"
                _uiState.update {
                    it.copy(
                        screen = Screen.AuthenticatedOperations,
                        loadingMessage = null
                    )
                }
            }
            is OnrampCheckoutResult.Failed -> {
                // The backend session expired during checkout, so the app has already returned to sign-in.
                if (_uiState.value.sessionToken == null) return

                val walletOwnershipSession = _uiState.value.onrampSession
                    ?.takeIf { it.requiresWalletOwnershipVerification }
                val walletAddress = walletOwnershipSession?.transactionDetails?.walletAddress
                val walletNetwork = walletOwnershipSession
                    ?.transactionDetails
                    ?.destinationNetwork
                    ?.toCryptoNetwork()

                _message.value = when {
                    walletOwnershipSession != null -> {
                        "Checkout requires wallet ownership verification for ${walletAddress.orEmpty()}"
                    }
                    else -> "Checkout failed: ${result.error.message}"
                }
                _uiState.update {
                    it.copy(
                        screen = Screen.AuthenticatedOperations,
                        loadingMessage = null,
                        walletAddress = walletAddress ?: it.walletAddress,
                        network = walletNetwork ?: it.network,
                        walletOwnershipVerified = if (walletOwnershipSession != null) {
                            false
                        } else {
                            it.walletOwnershipVerified
                        }
                    )
                }
            }
        }
    }

    suspend fun checkoutWithBackend(sessionId: String): String {
        _uiState.update {
            it.copy(loadingMessage = "Calling test backend checkout...")
        }

        val sessionToken = _uiState.value.sessionToken
            ?: throw IllegalStateException("No backend session available")

        return when (val result = testBackendRepository.checkout(sessionId, sessionToken)) {
            is Result.Success -> {
                _uiState.update { it.copy(onrampSession = result.value) }
                result.value.clientSecret
            }
            is Result.Failure -> {
                clearSessionIfExpired(result.error)
                throw IllegalStateException("Backend checkout failed: ${result.error.displayMessage}")
            }
        }
    }

    fun registerNewLinkUser(userInfo: LinkUserInfo) {
        viewModelScope.launch {
            when (val result = onrampCoordinator.registerLinkUser(userInfo)) {
                is OnrampRegisterLinkUserResult.Completed -> {
                    _message.value = "Registration successful"
                    _uiState.update {
                        it.copy(
                            screen = Screen.Authentication,
                            email = userInfo.email,
                            loadingMessage = null
                        )
                    }
                }
                is OnrampRegisterLinkUserResult.Failed -> {
                    resetToLoginSignup(message = "Registration failed: ${result.error.message}")
                }
            }
        }
    }

    fun registerWalletAddress(walletAddress: String, network: CryptoNetwork) {
        viewModelScope.launch {
            val trimmedWalletAddress = walletAddress.trim()
            if (trimmedWalletAddress.isBlank()) {
                _message.value = "Please enter a wallet address"
                return@launch
            }

            _uiState.update {
                it.copy(
                    screen = Screen.Loading,
                    loadingMessage = "Registering wallet address..."
                )
            }

            when (val result = onrampCoordinator.registerWalletAddress(trimmedWalletAddress, network)) {
                is OnrampRegisterWalletAddressResult.Completed -> {
                    _message.value = "Wallet address registered successfully!"
                    _uiState.update {
                        it.copy(
                            screen = Screen.AuthenticatedOperations,
                            walletAddress = trimmedWalletAddress,
                            network = network,
                            walletOwnershipChallengeId = null,
                            walletOwnershipChallengeMessage = null,
                            walletOwnershipChallengeExpiresAt = null,
                            walletOwnershipSignatureInput = "",
                            walletOwnershipVerified = null,
                            loadingMessage = null
                        )
                    }
                }
                is OnrampRegisterWalletAddressResult.Failed -> handleError(result.error) {
                    _message.value = "Failed to register wallet address: ${result.error.message}"
                    _uiState.update {
                        it.copy(
                            screen = Screen.AuthenticatedOperations,
                            loadingMessage = null
                        )
                    }
                }
            }
        }
    }

    fun refreshWallets() {
        val currentState = _uiState.value
        if (currentState.isWalletsLoading) return

        val sessionToken = currentState.sessionToken
        val cryptoCustomerId = currentState.cryptoCustomerId
        if (sessionToken.isNullOrBlank() || cryptoCustomerId.isNullOrBlank()) {
            _message.value = "No backend session found. Please sign in again."
            return
        }

        _uiState.update { it.copy(isWalletsLoading = true) }

        viewModelScope.launch {
            when (val result = testBackendRepository.fetchCustomerWallets(cryptoCustomerId, sessionToken)) {
                is Result.Success -> {
                    _uiState.update {
                        it.copy(
                            wallets = result.value.data,
                            isWalletsLoading = false
                        )
                    }
                }
                is Result.Failure -> {
                    _message.value = "Failed to fetch wallets: ${result.error.displayMessage}"
                    _uiState.update { it.copy(isWalletsLoading = false) }
                    clearSessionIfExpired(result.error)
				}
			}
		}
	}
	
    fun getWalletOwnershipChallenge(walletAddress: String, network: CryptoNetwork) {
        viewModelScope.launch {
            val trimmedWalletAddress = walletAddress.trim()
            if (trimmedWalletAddress.isBlank()) {
                _message.value = "Please enter a wallet address"
                return@launch
            }

            _uiState.update {
                it.copy(
                    screen = Screen.Loading,
                    walletOwnershipChallengeId = null,
                    walletOwnershipChallengeMessage = null,
                    walletOwnershipChallengeExpiresAt = null,
                    walletOwnershipSignatureInput = "",
                    walletOwnershipVerified = null,
                    loadingMessage = "Getting wallet ownership challenge..."
                )
            }

            when (val result = onrampCoordinator.getWalletOwnershipChallenge(trimmedWalletAddress, network)) {
                is OnrampGetWalletOwnershipChallengeResult.Completed -> {
                    val challenge = result.challenge
                    _message.value = "Wallet ownership challenge created"
                    _uiState.update {
                        it.copy(
                            screen = Screen.AuthenticatedOperations,
                            walletAddress = challenge.walletAddress,
                            network = challenge.network,
                            walletOwnershipChallengeId = challenge.challengeId,
                            walletOwnershipChallengeMessage = challenge.message,
                            walletOwnershipChallengeExpiresAt = challenge.expiresAt,
                            walletOwnershipSignatureInput = TEST_MODE_WALLET_OWNERSHIP_SIGNATURE,
                            loadingMessage = null
                        )
                    }
                }
                is OnrampGetWalletOwnershipChallengeResult.Failed -> handleError(result.error) {
                    _message.value = "Failed to get wallet ownership challenge: ${result.error.message}"
                    _uiState.update {
                        it.copy(
                            screen = Screen.AuthenticatedOperations,
                            loadingMessage = null
                        )
                    }
                }
            }
        }
    }

    fun deleteWallet(wallet: CustomerWallet) {
        if (_uiState.value.isWalletsLoading) return

        _uiState.update { it.copy(isWalletsLoading = true) }

        viewModelScope.launch {
            when (val result = onrampCoordinator.deleteWalletAddress(wallet.id)) {
                is OnrampDeleteWalletAddressResult.Completed -> {
                    _message.value = "Wallet deleted successfully!"
                    _uiState.update { currentState ->
                        val deletedCurrentWallet = currentState.walletAddress == wallet.walletAddress &&
                            currentState.network?.value == wallet.network
                        currentState.copy(
                            wallets = currentState.wallets.filterNot { it.id == wallet.id },
                            walletAddress = currentState.walletAddress.takeUnless { deletedCurrentWallet },
                            network = currentState.network.takeUnless { deletedCurrentWallet },
                            isWalletsLoading = false
                        )
                    }
                }
                is OnrampDeleteWalletAddressResult.Failed -> {
                    _uiState.update { it.copy(isWalletsLoading = false) }
                    handleError(result.error) {
                        _message.value = "Failed to delete wallet: ${result.error.message}"
                    }
				}
			}
		}
	}
	
    fun submitWalletOwnershipSignature(signature: String) {
        viewModelScope.launch {
            val challengeId = _uiState.value.walletOwnershipChallengeId
            if (challengeId.isNullOrBlank()) {
                _message.value = "Please get a wallet ownership challenge first"
                return@launch
            }

            val trimmedSignature = signature.trim()
            if (trimmedSignature.isBlank()) {
                _message.value = "Please enter a wallet ownership signature"
                return@launch
            }

            submitWalletOwnershipSignatureInternal(
                challengeId = challengeId,
                signature = trimmedSignature
            )
        }
    }

    fun updateWalletOwnershipSignatureInput(signature: String) {
        _uiState.update { it.copy(walletOwnershipSignatureInput = signature) }
    }

    private suspend fun submitWalletOwnershipSignatureInternal(
        challengeId: String,
        signature: String
    ) {
        _uiState.update {
            it.copy(
                screen = Screen.Loading,
                loadingMessage = "Submitting wallet ownership signature..."
            )
        }

        when (val result = onrampCoordinator.submitWalletOwnershipSignature(challengeId, signature)) {
            is OnrampSubmitWalletOwnershipSignatureResult.Completed -> {
                val wallet = result.consumerWallet
                _message.value = "Wallet ownership verification submitted"
                _uiState.update {
                    it.copy(
                        screen = Screen.AuthenticatedOperations,
                        walletAddress = wallet.walletAddress,
                        network = wallet.network,
                        walletOwnershipVerified = wallet.verifiedOwnership,
                        loadingMessage = null
                    )
                }
            }
            is OnrampSubmitWalletOwnershipSignatureResult.Failed -> handleError(result.error) {
                _message.value = "Failed to submit wallet ownership signature: ${result.error.message}"
                _uiState.update {
                    it.copy(
                        screen = Screen.AuthenticatedOperations,
                        walletOwnershipVerified = false,
                        loadingMessage = null
                    )
                }
            }
        }
    }

    fun collectKycInfo(kycInfo: KycInfo) {
        _uiState.update {
            it.copy(
                screen = Screen.Loading,
                loadingMessage = "Collecting KYC info..."
            )
        }

        viewModelScope.launch {
            when (val result = onrampCoordinator.attachKycInfo(kycInfo)) {
                is OnrampAttachKycInfoResult.Completed -> {
                    _message.value = "KYC Collection successful"
                    _uiState.update {
                        it.copy(
                            screen = Screen.AuthenticatedOperations,
                            loadingMessage = null
                        )
                    }
                }
                is OnrampAttachKycInfoResult.Failed -> handleError(result.error) {
                    _message.value = "KYC Collection failed: ${result.error.message}"
                    _uiState.update {
                        it.copy(
                            screen = Screen.AuthenticatedOperations,
                            loadingMessage = null
                        )
                    }
                }
            }
        }
    }

    fun retrieveMissingIdentifiers() {
        _uiState.update {
            it.copy(
                screen = Screen.Loading,
                loadingMessage = "Retrieving missing identifiers..."
            )
        }

        viewModelScope.launch {
            when (val result = onrampCoordinator.retrieveMissingIdentifiers()) {
                is OnrampRetrieveMissingIdentifiersResult.Completed -> {
                    _message.value = "Missing identifiers retrieved"
                    _uiState.update {
                        it.copy(
                            screen = Screen.AuthenticatedOperations,
                            loadingMessage = null,
                            missingIdentifiersSummary =
                                formatIdentifierRequirements(result.requirements)
                        )
                    }
                }
                is OnrampRetrieveMissingIdentifiersResult.Failed -> handleError(result.error) {
                    _message.value = "Failed to retrieve missing identifiers: ${result.error.message}"
                    _uiState.update {
                        it.copy(
                            screen = Screen.AuthenticatedOperations,
                            loadingMessage = null
                        )
                    }
                }
            }
        }
    }

    fun submitIdentifiers() {
        val identifiers = buildIdentifiersRequest(_uiState.value) ?: return

        _uiState.update {
            it.copy(
                screen = Screen.Loading,
                loadingMessage = "Submitting identifiers..."
            )
        }

        viewModelScope.launch {
            when (val result = onrampCoordinator.submitIdentifiers(identifiers)) {
                is OnrampSubmitIdentifiersResult.Completed -> {
                    _message.value = "Identifiers submitted"
                    _uiState.update {
                        it.copy(
                            screen = Screen.AuthenticatedOperations,
                            loadingMessage = null,
                            submitIdentifiersSummary =
                                formatSubmitIdentifiersResult(result.result)
                        )
                    }
                }
                is OnrampSubmitIdentifiersResult.Failed -> handleError(result.error) {
                    _message.value = "Submit identifiers failed: ${result.error.message}"
                    _uiState.update {
                        it.copy(
                            screen = Screen.AuthenticatedOperations,
                            loadingMessage = null
                        )
                    }
                }
            }
        }
    }

    fun updatePhoneNumber(phoneNumber: String) {
        val trimmedPhoneNumber = phoneNumber.trim()
        if (trimmedPhoneNumber.isBlank()) {
            _message.value = "Please enter a phone number"
            return
        }

        viewModelScope.launch {
            val currentScreen = _uiState.value.screen
            _uiState.update {
                it.copy(
                    screen = Screen.Loading,
                    loadingMessage = "Updating phone number..."
                )
            }

            when (val result = onrampCoordinator.updatePhoneNumber(trimmedPhoneNumber)) {
                is OnrampUpdatePhoneNumberResult.Completed -> {
                    _message.value = "Phone number updated successfully!"
                    _uiState.update {
                        it.copy(
                            screen = currentScreen,
                            loadingMessage = null
                        )
                    }
                }
                is OnrampUpdatePhoneNumberResult.Failed -> handleError(result.error) {
                    _message.value = "Failed to update phone number: ${result.error.message}"
                    _uiState.update {
                        it.copy(
                            screen = currentScreen,
                            loadingMessage = null
                        )
                    }
                }
            }
        }
    }

    fun createCryptoPaymentToken() {
        _uiState.update {
            it.copy(
                screen = Screen.Loading,
                loadingMessage = "Creating crypto payment token..."
            )
        }

        viewModelScope.launch {
            when (val result = onrampCoordinator.createCryptoPaymentToken()) {
                is OnrampCreateCryptoPaymentTokenResult.Completed -> {
                    _message.value = "Created crypto payment token: ${result.cryptoPaymentToken}"
                    _uiState.update {
                        it.copy(
                            screen = Screen.AuthenticatedOperations,
                            cryptoPaymentToken = result.cryptoPaymentToken,
                            loadingMessage = null
                        )
                    }
                }
                is OnrampCreateCryptoPaymentTokenResult.Failed -> handleError(result.error) {
                    _message.value =
                        "Failed to create crypto payment token: ${result.error.message}"
                    _uiState.update {
                        it.copy(
                            screen = Screen.AuthenticatedOperations,
                            loadingMessage = null
                        )
                    }
                }
            }
        }
    }

    fun createSession() {
        val currentState = _uiState.value
        if (!validateOnrampSessionParams(currentState)) return

        val selectedPaymentType = currentState.selectedPaymentData?.type
        val settlementSpeed = when (selectedPaymentType) {
            PaymentMethodDisplayData.Type.BankAccount -> currentState.settlementSpeed
            PaymentMethodDisplayData.Type.Card,
            PaymentMethodDisplayData.Type.GooglePay,
            PaymentMethodDisplayData.Type.SamsungPay,
            null -> SettlementSpeed.INSTANT
        }

        val paymentToken = requireNotNull(currentState.cryptoPaymentToken)
        val walletAddress = requireNotNull(currentState.walletAddress)
        val sessionToken = requireNotNull(currentState.sessionToken)
        val cryptoCustomerId = requireNotNull(currentState.cryptoCustomerId)
        val destinationNetwork = currentState.network?.value ?: DEFAULT_DESTINATION_NETWORK

        _uiState.update {
            it.copy(
                screen = Screen.Loading,
                loadingMessage = "Creating session..."
            )
        }

        viewModelScope.launch {
            when (
                val result = testBackendRepository.createOnrampSession(
                    cryptoCustomerId = cryptoCustomerId,
                    paymentToken = paymentToken,
                    walletAddress = walletAddress,
                    sessionToken = sessionToken,
                    destinationNetwork = destinationNetwork,
                    sourceCurrency = currentState.sourceCurrency.value,
                    settlementSpeed = settlementSpeed
                )
            ) {
                is Result.Success -> {
                    handleSessionCreated(result.value)
                }
                is Result.Failure -> {
                    _message.value =
                        "Failed to create onramp session: ${result.error.displayMessage}"
                    _uiState.update {
                        it.copy(
                            screen = Screen.AuthenticatedOperations,
                            loadingMessage = null
                        )
                    }
                    clearSessionIfExpired(result.error)
                }
            }
        }
    }

    private fun handleSessionCreated(session: OnrampSessionResponse) {
        val requiresWalletOwnershipVerification =
            session.requiresWalletOwnershipVerification
        _message.value = if (requiresWalletOwnershipVerification) {
            "Onramp session requires wallet ownership verification before checkout"
        } else {
            "Onramp session created successfully! Session ID: ${session.id}"
        }
        _uiState.update {
            it.copy(
                onrampSession = session,
                screen = Screen.AuthenticatedOperations,
                walletOwnershipVerified = if (requiresWalletOwnershipVerification) {
                    false
                } else {
                    it.walletOwnershipVerified
                },
                loadingMessage = null
            )
        }
    }

    fun performCheckout() {
        val currentState = _uiState.value
        val onrampSession = currentState.onrampSession
            ?: run {
                _message.value = "No onramp session available. Please create a session first."
                return
            }

        if (currentState.cryptoPaymentToken == null) {
            _message.value = "No crypto payment token available. Please create a payment token first."
            return
        }

        val sessionForCheckout = onrampSession.copy(
            transactionDetails = onrampSession.transactionDetails.copy(lastError = null)
        )
        _uiState.update {
            it.copy(
                screen = Screen.Loading,
                onrampSession = sessionForCheckout,
                loadingMessage = "Performing checkout..."
            )
        }

        _checkoutEvent.value = CheckoutEvent(sessionId = onrampSession.id)
    }

    fun updateSettlementSpeed(settlementSpeed: SettlementSpeed) {
        _uiState.update { it.copy(settlementSpeed = settlementSpeed) }
    }

    fun updateSourceCurrency(sourceCurrency: SourceCurrency) {
        _uiState.update { it.copy(sourceCurrency = sourceCurrency) }
    }

    fun updateKycFirstName(value: String) {
        _uiState.update { it.copy(kycFirstName = value) }
    }

    fun updateKycLastName(value: String) {
        _uiState.update { it.copy(kycLastName = value) }
    }

    fun updateKycBirthCountry(value: String) {
        _uiState.update { it.copy(kycBirthCountry = value) }
    }

    fun updateKycBirthCity(value: String) {
        _uiState.update { it.copy(kycBirthCity = value) }
    }

    fun updateKycNationalities(value: String) {
        _uiState.update { it.copy(kycNationalities = value) }
    }

    fun updateKycResidence(residence: KycResidence) {
        _uiState.update { currentState ->
            currentState.copy(
                kycResidence = residence,
                sourceCurrency = residence.localCurrency,
                kycBirthCountry = if (residence.followsEuFlow) currentState.kycBirthCountry else "",
                kycBirthCity = if (residence.followsEuFlow) currentState.kycBirthCity else "",
                kycNationalities = if (residence.followsEuFlow) currentState.kycNationalities else "",
                kycAddress = currentState.kycAddress.replacingCountry(residence.countryCode.orEmpty()),
            )
        }
    }

    fun updateKycAddress(address: PaymentSheet.Address) {
        _uiState.update { it.copy(kycAddress = address) }
    }

    fun updateIdentifierValue(index: Int, value: String) {
        _uiState.update { state ->
            state.copy(
                identifierInputs = state.identifierInputs.replaceAt(index) { entry ->
                    entry.copy(value = value)
                }
            )
        }
    }

    fun updateIdentifierType(index: Int, value: String) {
        _uiState.update { state ->
            state.copy(
                identifierInputs = state.identifierInputs.replaceAt(index) { entry ->
                    entry.copy(type = value)
                }
            )
        }
    }

    fun addIdentifierInput() {
        _uiState.update { state ->
            state.copy(identifierInputs = state.identifierInputs + IdentifierInputEntry())
        }
    }

    fun removeIdentifierInput(index: Int) {
        _uiState.update { state ->
            state.copy(identifierInputs = state.identifierInputs.removeEntryAt(index))
        }
    }

    fun clearCheckoutEvent() {
        _checkoutEvent.value = null
    }

    suspend fun createLinkAuthIntent(): String? {
        return when (val result = testBackendRepository.createAuthIntent(_uiState.value.email)) {
            is Result.Success -> {
                _uiState.update {
                    it.copy(
                        linkAuthIntentId = result.value.authIntentId,
                        linkAuthFlowToken = result.value.flowToken
                    )
                }
                _message.value = "Auth intent created successfully"
                result.value.authIntentId
            }
            is Result.Failure -> {
                _message.value = "Failed to create auth intent: ${result.error.displayMessage}"
                null
            }
        }
    }

    /**
     * Exchanges the auth intent's flow token for a backend session once the user has consented.
     */
    private suspend fun completeAuthorization(flowToken: String, cryptoCustomerId: String) {
        _uiState.update { it.copy(screen = Screen.Loading, loadingMessage = "Completing authorization...") }

        when (val result = testBackendRepository.completeAuthIntent(flowToken, cryptoCustomerId)) {
            is Result.Success -> {
                val userData = OnrampUserData(
                    email = _uiState.value.email,
                    cryptoCustomerId = cryptoCustomerId,
                    sessionToken = result.value.sessionToken
                )
                userDataStore.save(userData)
                _uiState.update {
                    it.copy(
                        sessionToken = userData.sessionToken,
                        cryptoCustomerId = userData.cryptoCustomerId,
                        linkAuthFlowToken = null
                    )
                }
                onAuthorizationCompleted()
            }
            is Result.Failure -> {
                _message.value = "Failed to complete authorization: ${result.error.displayMessage}"
                _uiState.update {
                    it.copy(
                        screen = Screen.Authentication,
                        linkAuthIntentId = null,
                        linkAuthFlowToken = null,
                        loadingMessage = null
                    )
                }
            }
        }
    }

    private fun onAuthorizationCompleted() {
        _message.value = "Authorization successful! User consented to scopes."
        _uiState.update { currentState ->
            currentState.copy(
                screen = Screen.AuthenticatedOperations,
                linkAuthIntentId = null,
                consentedLinkAuthIntentIds =
                    currentState.consentedLinkAuthIntentIds +
                        listOfNotNull(currentState.linkAuthIntentId),
                loadingMessage = null
            )
        }
    }

    /**
     * Drops the backend session and returns to sign-in if [error] means it can no longer be used.
     */
    private fun clearSessionIfExpired(error: FuelError) {
        val backendError = error.backendError ?: return
        if (!backendError.requiresLinkAuthorization) return

        userDataStore.clear()
        resetToLoginSignup(message = "${backendError.message} Please sign in with Link again.")
    }

    fun logOut() {
        viewModelScope.launch {
            _uiState.update {
                it.copy(
                    screen = Screen.Loading,
                    loadingMessage = "Logging out..."
                )
            }

            when (val result = onrampCoordinator.logOut()) {
                is OnrampLogOutResult.Completed -> {
                    _message.value = "Successfully logged out"
                    userDataStore.clear()
                    resetToLoginSignup()
                }
                is OnrampLogOutResult.Failed -> {
                    _message.value = "Logout failed: ${result.error.message}"
                    _uiState.update {
                        it.copy(
                            screen = Screen.AuthenticatedOperations,
                            loadingMessage = null
                        )
                    }
                }
            }
        }
    }

    fun clearAuthorizeEvent() {
        _authorizeEvent.value = null
    }

    private fun validateOnrampSessionParams(currentState: OnrampUiState): Boolean {
        val missingItems = mutableListOf<String>()

        if (currentState.walletAddress.isNullOrBlank()) {
            missingItems.add("wallet address registration")
        }
        if (currentState.selectedPaymentData == null) {
            missingItems.add("payment method selection")
        }
        if (currentState.cryptoPaymentToken.isNullOrBlank()) {
            missingItems.add("crypto payment token creation")
        }
        if (currentState.sessionToken.isNullOrBlank() || currentState.cryptoCustomerId.isNullOrBlank()) {
            missingItems.add("Link authorization")
        }

        if (missingItems.isEmpty()) {
            return true
        }

        _message.value = when (missingItems.size) {
            1 -> "Please complete ${missingItems[0]} first"
            2 -> "Please complete ${missingItems[0]} and ${missingItems[1]} first"
            else -> {
                "Please complete the following steps first: ${missingItems.joinToString(", ")}"
            }
        }
        return false
    }

    private fun validateEmail(email: String): String? {
        if (email.isBlank()) {
            _message.value = "Please enter an email address"
            return null
        }

        return email.trim()
    }

    private val OnrampSessionResponse.requiresWalletOwnershipVerification: Boolean
        get() = transactionDetails.lastError == WALLET_OWNERSHIP_VERIFICATION_REQUIRED

    private fun String.toCryptoNetwork(): CryptoNetwork? {
        return CryptoNetwork.entries.firstOrNull { it.value == this }
    }

    private fun handleError(error: Throwable, onNonAuthError: () -> Unit = {}) {
        if (!error.isLinkAuthorizationError()) {
            onNonAuthError()
            return
        }

        _message.value = "Session expired. Reauthorizing..."
        _uiState.update {
            it.copy(
                screen = Screen.Authentication,
                loadingMessage = null
            )
        }

        val linkAuthIntentId = _uiState.value.consentedLinkAuthIntentIds.firstOrNull()
        if (linkAuthIntentId != null) {
            _authorizeEvent.value = AuthorizeEvent(linkAuthIntentId)
        } else {
            _message.value = "Session expired. Please reauthenticate."
        }
    }

    private fun googlePayIsReady(isReady: Boolean) {
        _uiState.update { it.copy(googlePayIsReady = isReady) }
    }

    private fun samsungPayIsReady(
        isReady: Boolean,
        @Suppress("UNUSED_PARAMETER") result: SamsungPayAvailabilityResult,
    ) {
        _uiState.update { it.copy(samsungPayIsReady = isReady) }
    }

    private fun buildIdentifiersRequest(state: OnrampUiState): List<ComplianceIdentifier>? {
        val identifiers = mutableListOf<ComplianceIdentifier>()

        state.identifierInputs.forEachIndexed { index, entry ->
            val (identifier, error) = buildIdentifier(
                label = "Identifier ${index + 1}",
                value = entry.value,
                type = entry.type
            )
            if (error != null) {
                _message.value = error
                return null
            }
            identifier?.let(identifiers::add)
        }

        if (identifiers.isEmpty()) {
            _message.value = "Enter at least one identifier"
            return null
        }

        return identifiers
    }

    private fun buildIdentifier(
        label: String,
        value: String,
        type: String
    ): Pair<ComplianceIdentifier?, String?> {
        val trimmedValue = value.trim()
        val trimmedType = type.trim()

        if (trimmedValue.isEmpty() && trimmedType.isEmpty()) {
            return null to null
        }

        if (trimmedType.isEmpty() || trimmedValue.isEmpty()) {
            return null to "$label requires both type and value"
        }

        return ComplianceIdentifier()
            .type(ComplianceIdentifierType.fromValue(trimmedType))
            .value(trimmedValue) to null
    }

    private fun formatIdentifierRequirements(
        requirements: ComplianceIdentifierRequirements
    ): String {
        return buildString {
            append("CARF TIN required: ${requirements.carfTinRequired}")
            append("\n")
            append("Identifiers: ")
            append(formatIdentifierRequirements(requirements.identifiers))
            append("\nAlternatives: ")
            append(formatAlternativeGroups(requirements.alternatives))
        }
    }

    private fun formatSubmitIdentifiersResult(result: SubmitIdentifiersResult): String {
        return buildString {
            append("Completed: ${result.completed}")
            append("\nCARF TIN required: ${result.carfTinRequired}")
            append("\nIdentifiers: ")
            append(formatIdentifierRequirements(result.identifiers))
            append("\nAlternatives: ")
            append(formatAlternativeGroups(result.alternatives))
            append("\nInvalid identifiers: ")
            append(result.invalidIdentifiers.map { it.value }.joinToStringOrNone())
        }
    }

    private fun formatIdentifierRequirements(
        identifierRequirements: List<ComplianceIdentifierRequirement>
    ): String {
        return identifierRequirements
            .takeIf { it.isNotEmpty() }
            ?.joinToString(separator = "\n") { requirement ->
                "${requirement.regulation.value}: ${requirement.type.value}"
            }
            ?: "None"
    }

    private fun formatAlternativeGroups(
        alternativeGroups: List<ComplianceIdentifierAlternativeGroup>
    ): String {
        return alternativeGroups
            .takeIf { it.isNotEmpty() }
            ?.joinToString(separator = "\n") { alternativeGroup ->
                "${alternativeGroup.originalMissingIdentifiers.joinToValueString()} -> " +
                    alternativeGroup.alternativeMissingIdentifiers.joinToValueString()
            }
            ?: "None"
    }

    private fun resetToLoginSignup(message: String? = null) {
        if (message != null) {
            _message.value = message
        }

        _uiState.update { currentState ->
            OnrampUiState(
                walletEmail = null,
                walletPhone = null,
                walletCountry = null,
                walletFullName = null,
                walletRawPhone = null,
                linkSsoEnabled = currentState.linkSsoEnabled,
                screen = Screen.LoginSignup,
                googlePayIsReady = currentState.googlePayIsReady,
                samsungPayIsReady = currentState.samsungPayIsReady,
                kycResidence = KycResidence.UnitedStates,
            )
        }
    }

    class Factory : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(
            modelClass: Class<T>,
            extras: CreationExtras
        ): T {
            val application = extras.requireApplication()
            return OnrampViewModel(application, extras.createSavedStateHandle()) as T
        }
    }
}

private const val DEFAULT_DESTINATION_NETWORK = "ethereum"
private const val WALLET_OWNERSHIP_VERIFICATION_REQUIRED = "wallet_ownership_verification_required"

// This constant signature is accepted in test mode. Live mode requires signing the challenge
// message with the wallet.
private const val TEST_MODE_WALLET_OWNERSHIP_SIGNATURE = "abcd"

private fun List<String>.joinToStringOrNone(): String {
    return takeIf { it.isNotEmpty() }?.joinToString(", ") ?: "None"
}

private fun List<ComplianceIdentifierType>.joinToValueString(): String {
    return map { it.value }.joinToStringOrNone()
}

private fun List<IdentifierInputEntry>.replaceAt(
    index: Int,
    transform: (IdentifierInputEntry) -> IdentifierInputEntry
): List<IdentifierInputEntry> {
    if (index !in indices) return this

    return mapIndexed { currentIndex, entry ->
        if (currentIndex == index) {
            transform(entry)
        } else {
            entry
        }
    }
}

private fun List<IdentifierInputEntry>.removeEntryAt(index: Int): List<IdentifierInputEntry> {
    if (index !in indices) return this
    return filterIndexed { currentIndex, _ -> currentIndex != index }
}

private fun PaymentSheet.Address.replacingCountry(country: String): PaymentSheet.Address {
    return PaymentSheet.Address(
        city = city,
        country = country,
        line1 = line1,
        line2 = line2,
        postalCode = postalCode,
        state = state,
    )
}
