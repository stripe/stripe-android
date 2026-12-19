package com.stripe.android.link.account

import androidx.annotation.VisibleForTesting
import com.stripe.android.core.BuildConfig
import com.stripe.android.core.Logger
import com.stripe.android.core.exception.StripeException
import com.stripe.android.core.utils.FeatureFlags
import com.stripe.android.link.ConsumerState
import com.stripe.android.link.LinkAccountUpdate
import com.stripe.android.link.LinkAccountUpdate.Value.UpdateReason
import com.stripe.android.link.LinkConfiguration
import com.stripe.android.link.LinkLaunchMode
import com.stripe.android.link.LinkPaymentDetails
import com.stripe.android.link.LinkPaymentMethod
import com.stripe.android.link.NoLinkAccountFoundException
import com.stripe.android.link.analytics.LinkAuthSurface
import com.stripe.android.link.analytics.LinkEventsReporter
import com.stripe.android.link.injection.LinkAccountAnalytics
import com.stripe.android.link.model.AccountStatus
import com.stripe.android.link.model.LinkAccount
import com.stripe.android.link.model.LinkAuthIntentInfo
import com.stripe.android.link.model.toPresentation
import com.stripe.android.link.repositories.LinkRepository
import com.stripe.android.link.ui.inline.SignUpConsentAction
import com.stripe.android.link.ui.inline.UserInput
import com.stripe.android.model.Address
import com.stripe.android.model.ConsumerPaymentDetails
import com.stripe.android.model.ConsumerPaymentDetailsUpdateParams
import com.stripe.android.model.ConsumerSession
import com.stripe.android.model.ConsumerSessionLookup
import com.stripe.android.model.ConsumerSessionRefresh
import com.stripe.android.model.ConsumerShippingAddresses
import com.stripe.android.model.DisplayablePaymentDetails
import com.stripe.android.model.EmailSource
import com.stripe.android.model.LinkAccountSession
import com.stripe.android.model.PaymentMethod
import com.stripe.android.model.PaymentMethodCreateParams
import com.stripe.android.model.SharePaymentDetails
import com.stripe.android.model.VerificationType
import com.stripe.android.payments.core.analytics.ErrorReporter
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import javax.inject.Inject

/**
 * Manages the Link account for the current user, persisting it across app usages.
 */
@SuppressWarnings("TooManyFunctions", "LargeClass")
internal class DefaultLinkAccountManager @Inject constructor(
    private val linkAccountHolder: LinkAccountHolder,
    private val config: LinkConfiguration,
    private val linkRepository: LinkRepository,
    @LinkAccountAnalytics private val linkEventsReporter: LinkEventsReporter,
    private val errorReporter: ErrorReporter,
    private val linkLaunchMode: LinkLaunchMode?,
    private val linkAuth: LinkAuth,
) : LinkAccountManager {

    override val linkAccountInfo: StateFlow<LinkAccountUpdate.Value>
        get() = linkAccountHolder.linkAccountInfo

    private val _consumerState: MutableStateFlow<ConsumerState?> = MutableStateFlow(null)
    override val consumerState: StateFlow<ConsumerState?> = _consumerState.asStateFlow()

    override var cachedShippingAddresses: ConsumerShippingAddresses? = null

    /**
     * The email and source of the last email lookup that started a session, used to recover session
     * credentials during verification.
     */
    private var lookupEmail: String? = null
    private var lookupEmailSource: EmailSource? = null

    private val _suggestedEmail: MutableStateFlow<String?> = MutableStateFlow(null)
    override val suggestedEmail: StateFlow<String?> = _suggestedEmail.asStateFlow()

    override val accountStatus: Flow<AccountStatus> =
        linkAccountHolder.linkAccountInfo
            .map {
                val canLookupCustomerEmail =
                    (
                        // Don't lookup by the configured email if the user already logged out of that
                        // account *unless* the user isn't able to change emails.
                        it.lastUpdateReason != UpdateReason.LoggedOut ||
                            !config.allowUserEmailEdits
                    ) &&
                        // Don't look up account status if Link will not be displayed.
                        config.shouldDisplay
                getAccountStatus(
                    linkAccount = it.account,
                    canLookupCustomerEmail = canLookupCustomerEmail,
                )
            }

    override suspend fun createLinkAccountSession(): Result<LinkAccountSession> {
        return runCatching {
            val linkAccount = requireNotNull(linkAccountHolder.linkAccountInfo.value.account)
            linkRepository.createLinkAccountSession(
                consumerSessionClientSecret = linkAccount.clientSecret,
                intentToken = config.stripeIntent.clientSecret ?: config.elementsSessionId,
                linkMode = config.linkMode,
                apiConfiguration = config.apiConfiguration,
            ).getOrThrow()
        }
    }

    override suspend fun signInWithUserInput(
        userInput: UserInput
    ): Result<LinkAccount> =
        when (userInput) {
            is UserInput.SignIn -> lookupByEmail(
                email = userInput.email,
                emailSource = EmailSource.USER_ACTION,
                startSession = true,
                customerId = config.customerIdForEceDefaultValues
            ).mapCatching {
                requireNotNull(it) { "Error fetching user account" }
            }
            is UserInput.SignUp -> signUpIfValidSessionState(
                email = userInput.email,
                country = userInput.country,
                countryInferringMethod = userInput.countryInferringMethod,
                phone = userInput.phone,
                name = userInput.name,
                consentAction = userInput.consentAction,
            )
        }

    override suspend fun logOut(): Result<ConsumerSession> {
        return runCatching {
            requireNotNull(linkAccountHolder.linkAccountInfo.value.account)
        }.mapCatching { account ->
            logOut(account).getOrThrow()
        }
    }

    override suspend fun logOut(linkAccount: LinkAccount): Result<ConsumerSession> {
        return runCatching {
            linkRepository.logOut(
                consumerSessionClientSecret = linkAccount.clientSecret,
                consumerAccountPublishableKey = linkAccount.consumerPublishableKey,
                apiConfiguration = config.apiConfiguration,
            ).getOrThrow()
        }.onSuccess {
            errorReporter.report(ErrorReporter.SuccessEvent.LINK_LOG_OUT_SUCCESS)
            Logger.getInstance(BuildConfig.DEBUG).debug("Logged out of Link successfully")
        }.onFailure { error ->
            errorReporter.report(
                ErrorReporter.ExpectedErrorEvent.LINK_LOG_OUT_FAILURE,
                StripeException.create(error)
            )
            Logger.getInstance(BuildConfig.DEBUG).warning("Failed to log out of Link: $error")
        }
    }

    /**
     * Attempts sign up if session is in valid state for sign up
     */
    private suspend fun signUpIfValidSessionState(
        email: String,
        phone: String?,
        country: String?,
        countryInferringMethod: String,
        name: String?,
        consentAction: SignUpConsentAction
    ): Result<LinkAccount> {
        val currentAccount = linkAccountHolder.linkAccountInfo.value.account
        val currentEmail = currentAccount?.email ?: config.customerInfo.email

        return when (val status = getAccountStatus(currentAccount, canLookupCustomerEmail = true)) {
            is AccountStatus.Verified -> {
                linkEventsReporter.onInvalidSessionState(LinkEventsReporter.SessionState.Verified)

                Result.failure(
                    AlreadyLoggedInLinkException(
                        email = currentEmail,
                        accountStatus = status
                    )
                )
            }
            is AccountStatus.NeedsVerification,
            AccountStatus.VerificationStarted -> {
                linkEventsReporter.onInvalidSessionState(LinkEventsReporter.SessionState.RequiresVerification)

                Result.failure(
                    AlreadyLoggedInLinkException(
                        email = currentEmail,
                        accountStatus = status
                    )
                )
            }
            AccountStatus.SignedOut,
            is AccountStatus.Error -> {
                signUp(
                    email = email,
                    phoneNumber = phone,
                    country = country,
                    countryInferringMethod = countryInferringMethod,
                    name = name,
                    consentAction = consentAction
                ).onSuccess {
                    linkEventsReporter.onSignupCompleted(true)
                }.onFailure { error ->
                    linkEventsReporter.onSignupFailure(true, error)
                }
            }
        }
    }

    override suspend fun createPaymentMethod(linkPaymentMethod: LinkPaymentMethod): Result<PaymentMethod> {
        return runCatching {
            requireNotNull(linkAccountHolder.linkAccountInfo.value.account)
        }.mapCatching { account ->
            linkRepository.createPaymentMethod(
                consumerSessionClientSecret = account.clientSecret,
                paymentMethod = linkPaymentMethod,
                clientAttributionMetadata = config.clientAttributionMetadata,
                apiConfiguration = config.apiConfiguration,
            ).getOrThrow()
        }
    }

    override suspend fun createCardPaymentDetails(
        paymentMethodCreateParams: PaymentMethodCreateParams
    ): Result<LinkPaymentDetails.New> {
        val linkAccountValue = linkAccountHolder.linkAccountInfo.value.account
        return if (linkAccountValue != null) {
            linkAccountValue.let { account ->
                linkRepository.createCardPaymentDetails(
                    paymentMethodCreateParams = paymentMethodCreateParams,
                    userEmail = account.email,
                    stripeIntent = config.stripeIntent,
                    consumerSessionClientSecret = account.clientSecret,
                    clientAttributionMetadata = config.clientAttributionMetadata,
                    apiConfiguration = config.apiConfiguration,
                ).onSuccess {
                    errorReporter.report(ErrorReporter.SuccessEvent.LINK_CREATE_CARD_SUCCESS)
                }
            }
        } else {
            errorReporter.report(ErrorReporter.UnexpectedErrorEvent.LINK_ATTACH_CARD_WITH_NULL_ACCOUNT)
            Result.failure(
                IllegalStateException("A non-null Link account is needed to create payment details")
            )
        }
    }

    override suspend fun createPaymentDetailsFromPaymentMethod(
        customerEphemeralKey: String,
        paymentMethod: PaymentMethod
    ): Result<LinkPaymentDetails.Saved> {
        val linkAccountValue = linkAccountHolder.linkAccountInfo.value.account
        return linkAccountValue?.let { account ->
            linkRepository.createPaymentDetailsFromPaymentMethod(
                paymentMethod = paymentMethod,
                userEmail = account.email,
                stripeIntent = config.stripeIntent,
                consumerSessionClientSecret = account.clientSecret,
                clientAttributionMetadata = config.clientAttributionMetadata,
                customerEphemeralKey = customerEphemeralKey,
                apiConfiguration = config.apiConfiguration,
            ).onSuccess {
                errorReporter.report(ErrorReporter.SuccessEvent.LINK_CREATE_CARD_SUCCESS)
            }
        } ?: run {
            errorReporter.report(ErrorReporter.UnexpectedErrorEvent.LINK_ATTACH_CARD_WITH_NULL_ACCOUNT)
            Result.failure(
                exception = IllegalStateException("A non-null Link account is needed to create payment details")
            )
        }
    }

    override suspend fun shareCardPaymentDetails(
        cardPaymentDetails: LinkPaymentDetails.New
    ): Result<LinkPaymentDetails.Passthrough> {
        return runCatching {
            requireNotNull(linkAccountHolder.linkAccountInfo.value.account)
        }.mapCatching { account ->
            val paymentDetails = cardPaymentDetails.paymentDetails
            val paymentMethodCreateParams = cardPaymentDetails.originalParams
            linkRepository.shareCardPaymentDetails(
                id = paymentDetails.id,
                consumerSessionClientSecret = account.clientSecret,
                paymentMethodCreateParams = paymentMethodCreateParams,
                clientAttributionMetadata = config.clientAttributionMetadata,
                apiConfiguration = config.apiConfiguration,
            ).getOrThrow()
        }
    }

    override suspend fun createBankAccountPaymentDetails(
        bankAccountId: String
    ): Result<ConsumerPaymentDetails.PaymentDetails> {
        val linkAccount = linkAccountHolder.linkAccountInfo.value.account
        return if (linkAccount != null) {
            linkRepository.createBankAccountPaymentDetails(
                bankAccountId = bankAccountId,
                userEmail = linkAccount.email,
                consumerSessionClientSecret = linkAccount.clientSecret,
                clientAttributionMetadata = config.clientAttributionMetadata,
                apiConfiguration = config.apiConfiguration,
            )
        } else {
            errorReporter.report(ErrorReporter.UnexpectedErrorEvent.LINK_ATTACH_BANK_ACCOUNT_WITH_NULL_ACCOUNT)
            Result.failure(
                IllegalStateException("A non-null Link account is needed to create payment details")
            )
        }
    }

    override suspend fun sharePaymentDetails(
        paymentDetailsId: String,
        expectedPaymentMethodType: String?,
        billingPhone: String?,
        billingName: String?,
        billingAddress: Address?,
        cvc: String?,
        allowRedisplay: String?,
        apiKey: String?
    ): Result<SharePaymentDetails> {
        return runCatching {
            requireNotNull(linkAccountHolder.linkAccountInfo.value.account)
        }.mapCatching { account ->
            linkRepository.sharePaymentDetails(
                paymentDetailsId = paymentDetailsId,
                consumerSessionClientSecret = account.clientSecret,
                expectedPaymentMethodType = expectedPaymentMethodType,
                billingPhone = billingPhone,
                billingName = billingName,
                billingAddress = billingAddress,
                cvc = cvc,
                allowRedisplay = allowRedisplay,
                apiKey = apiKey,
                clientAttributionMetadata = config.clientAttributionMetadata,
                apiConfiguration = config.apiConfiguration,
            ).getOrThrow()
        }
    }

    private suspend fun setAccount(
        consumerSession: ConsumerSession,
        publishableKey: String? = null,
        displayablePaymentDetails: DisplayablePaymentDetails? = null,
        linkAuthIntentInfo: LinkAuthIntentInfo? = null,
    ): LinkAccount {
        val currentAccount = linkAccountHolder.linkAccountInfo.value.account
        val isSameUser = currentAccount?.email == consumerSession.emailAddress
        val newConsumerPublishableKey = publishableKey
            ?: currentAccount?.consumerPublishableKey?.takeIf { isSameUser }
        val newPaymentDetails = displayablePaymentDetails
            ?: currentAccount?.displayablePaymentDetails?.takeIf { isSameUser }
        val newLaiInfo = linkAuthIntentInfo
            ?: currentAccount?.linkAuthIntentInfo?.takeIf { isSameUser }

        val isSameSession = consumerSession.clientSecret.isNotBlank() &&
            currentAccount?.clientSecret == consumerSession.clientSecret
        val sessionWithKey = if (isSameUser && isSameSession && consumerSession.linkSessionKey.isNullOrBlank()) {
            consumerSession.copy(linkSessionKey = currentAccount.linkSessionKey)
        } else {
            consumerSession
        }
        // Auth settings are only returned by some endpoints, so keep the last known value.
        val newSession = if (sessionWithKey.emailOtpRequiresAdditionalInfo == null && isSameUser) {
            sessionWithKey.copy(emailOtpRequiresAdditionalInfo = currentAccount.emailOtpRequiresAdditionalInfo)
        } else {
            sessionWithKey
        }
        val newAccount = LinkAccount(
            consumerSession = newSession,
            consumerPublishableKey = newConsumerPublishableKey,
            displayablePaymentDetails = newPaymentDetails,
            linkAuthIntentInfo = newLaiInfo,
        )
        withContext(Dispatchers.Main.immediate) {
            linkAccountHolder.set(LinkAccountUpdate.Value(newAccount))
        }
        return newAccount
    }

    @VisibleForTesting
    internal suspend fun setLinkAccountFromLookupResult(
        lookup: ConsumerSessionLookup,
        startSession: Boolean,
        linkAuthIntentId: String?,
    ): LinkAccount? {
        _suggestedEmail.value = lookup.suggestedEmail
        val linkAuthIntentInfo = linkAuthIntentId?.let {
            LinkAuthIntentInfo(
                linkAuthIntentId = it,
                consentPresentation = lookup.consentUi?.toPresentation(),
            )
        }
        return lookup.consumerSession?.let { consumerSession ->
            if (startSession) {
                setAccount(
                    consumerSession = consumerSession,
                    publishableKey = lookup.publishableKey,
                    displayablePaymentDetails = lookup.displayablePaymentDetails,
                    linkAuthIntentInfo = linkAuthIntentInfo,
                )
            } else {
                LinkAccount(
                    consumerSession = consumerSession,
                    consumerPublishableKey = lookup.publishableKey,
                    displayablePaymentDetails = lookup.displayablePaymentDetails,
                    linkAuthIntentInfo = linkAuthIntentInfo,
                )
            }
        }
    }

    override suspend fun startVerification(
        type: VerificationType,
        accountPhoneNumber: String?,
        isResend: Boolean,
        analyticsSurface: LinkAuthSurface?,
    ): Result<LinkAccount> {
        val linkAccount = linkAccountHolder.linkAccountInfo.value.account
            ?: return Result.failure(NoLinkAccountFoundException())
        linkEventsReporter.on2FAStart(verificationType = type.value, surface = analyticsSurface)
        return linkRepository.startVerification(
            consumerSessionClientSecret = linkAccount.clientSecret,
            type = type,
            accountPhoneNumber = accountPhoneNumber,
            emailAddress = lookupEmailFor(linkAccount),
            isResendSmsCode = isResend,
            apiConfiguration = config.apiConfiguration,
        )
            .onFailure {
                linkEventsReporter.on2FAStartFailure(verificationType = type.value, surface = analyticsSurface)
            }.map { consumerSession ->
                setAccount(consumerSession = consumerSession)
            }
    }

    override suspend fun confirmVerification(
        code: String,
        type: VerificationType,
        consentGranted: Boolean?,
        analyticsSurface: LinkAuthSurface?,
    ): Result<LinkAccount> {
        val linkAccount = linkAccountHolder.linkAccountInfo.value.account
            ?: return Result.failure(NoLinkAccountFoundException())
        return linkRepository.confirmVerification(
            verificationCode = code,
            consumerSessionClientSecret = linkAccount.clientSecret,
            type = type,
            consentGranted = consentGranted,
            apiConfiguration = config.apiConfiguration,
        )
            .onSuccess {
                linkEventsReporter.on2FAComplete(verificationType = type.value, surface = analyticsSurface)
            }.onFailure {
                linkEventsReporter.on2FAFailure(verificationType = type.value, surface = analyticsSurface)
            }.map { consumerSession ->
                setAccount(consumerSession = consumerSession)
            }
    }

    override suspend fun recoverSession(): Result<LinkAccount> {
        val currentAccount = linkAccountHolder.linkAccountInfo.value.account
            ?: return Result.failure(NoLinkAccountFoundException())
        val linkAuthIntentId = currentAccount.linkAuthIntentInfo?.linkAuthIntentId
        // Only repeat a lookup that identifies the current account, so recovery never switches accounts.
        val email = lookupEmailFor(currentAccount)
        if (linkAuthIntentId == null && email == null) {
            return Result.failure(NoLinkAccountFoundException())
        }
        return linkAuth.lookup(
            email = email.takeIf { linkAuthIntentId == null },
            emailSource = lookupEmailSource.takeIf { linkAuthIntentId == null },
            sessionId = config.elementsSessionId,
            customerId = null,
            linkAuthIntentId = linkAuthIntentId,
            supportedVerificationTypes = supportedVerificationTypes,
            linkAuthTokenClientSecret = null,
        ).mapCatching { consumerSessionLookup ->
            val recoveredEmail = consumerSessionLookup.consumerSession?.emailAddress
            if (!currentAccount.email.equals(recoveredEmail, ignoreCase = true)) {
                throw NoLinkAccountFoundException()
            }
            requireNotNull(
                setLinkAccountFromLookupResult(
                    lookup = consumerSessionLookup,
                    startSession = true,
                    linkAuthIntentId = linkAuthIntentId,
                )
            )
        }
    }

    /**
     * The last lookup email, only if it identifies [account].
     */
    private fun lookupEmailFor(account: LinkAccount): String? =
        lookupEmail?.takeIf { it.equals(account.email, ignoreCase = true) }

    override suspend fun postConsentUpdate(consentGranted: Boolean): Result<Unit> {
        val linkAccount = linkAccountHolder.linkAccountInfo.value.account
            ?: return Result.failure(NoLinkAccountFoundException())

        return linkRepository.postConsentUpdate(
            consumerSessionClientSecret = linkAccount.clientSecret,
            consentGranted = consentGranted,
            apiConfiguration = config.apiConfiguration,
        )
    }

    override suspend fun listPaymentDetails(paymentMethodTypes: Set<String>): Result<ConsumerPaymentDetails> {
        val linkAccount = linkAccountHolder.linkAccountInfo.value.account
            ?: return Result.failure(NoLinkAccountFoundException())
        return linkRepository.listPaymentDetails(
            paymentMethodTypes = paymentMethodTypes,
            consumerSessionClientSecret = linkAccount.clientSecret,
            apiConfiguration = config.apiConfiguration,
        ).onSuccess { paymentDetailsList ->
            _consumerState.value = _consumerState.value
                ?.withPaymentDetailsResponse(paymentDetailsList)
                ?: ConsumerState.fromResponse(paymentDetailsList)
        }
    }

    override suspend fun listShippingAddresses(): Result<ConsumerShippingAddresses> {
        val linkAccount = linkAccountHolder.linkAccountInfo.value.account
            ?: return Result.failure(NoLinkAccountFoundException())
        return linkRepository.listShippingAddresses(
            consumerSessionClientSecret = linkAccount.clientSecret,
            apiConfiguration = config.apiConfiguration,
        )
    }

    override suspend fun deletePaymentDetails(paymentDetailsId: String): Result<Unit> {
        val linkAccount = linkAccountHolder.linkAccountInfo.value.account
            ?: return Result.failure(NoLinkAccountFoundException())
        return linkRepository.deletePaymentDetails(
            paymentDetailsId = paymentDetailsId,
            consumerSessionClientSecret = linkAccount.clientSecret,
            apiConfiguration = config.apiConfiguration,
        )
    }

    override suspend fun updatePaymentDetails(
        updateParams: ConsumerPaymentDetailsUpdateParams,
        phone: String?
    ): Result<ConsumerPaymentDetails> {
        val linkAccount = linkAccountHolder.linkAccountInfo.value.account
            ?: return Result.failure(NoLinkAccountFoundException())
        return linkRepository.updatePaymentDetails(
            updateParams = updateParams,
            consumerSessionClientSecret = linkAccount.clientSecret,
            apiConfiguration = config.apiConfiguration,
        ).map { updatedPaymentDetails ->
            updatedPaymentDetails.also {
                _consumerState.value = _consumerState.value?.withUpdatedPaymentDetail(
                    updatedPayment = it.paymentDetails.first(),
                    billingPhone = phone
                )
            }
        }
    }

    override suspend fun updatePhoneNumber(phoneNumber: String): Result<LinkAccount> {
        val linkAccount = linkAccountHolder.linkAccountInfo.value.account
            ?: return Result.failure(NoLinkAccountFoundException())
        return linkRepository.updatePhoneNumber(
            consumerSessionClientSecret = linkAccount.clientSecret,
            phoneNumber = phoneNumber,
            apiConfiguration = config.apiConfiguration,
        ).map { consumerSession ->
            setAccount(consumerSession = consumerSession)
        }
    }

    override suspend fun signUp(
        email: String,
        phoneNumber: String?,
        country: String?,
        countryInferringMethod: String,
        name: String?,
        consentAction: SignUpConsentAction
    ): Result<LinkAccount> {
        return linkAuth.signup(
            email = email,
            phoneNumber = phoneNumber,
            country = country,
            countryInferringMethod = countryInferringMethod,
            name = name,
            consentAction = consentAction
        ).mapCatching { consumerSessionSignUp ->
            setAccount(
                consumerSession = consumerSessionSignUp.consumerSession,
                publishableKey = consumerSessionSignUp.publishableKey,
            )
        }
    }

    private suspend fun lookupAccount(
        linkAccount: LinkAccount?,
        email: String?,
    ): Result<LinkAccount?>? {
        return when (val linkLaunchMode = this.linkLaunchMode) {
            null,
            is LinkLaunchMode.Authentication,
            is LinkLaunchMode.Confirmation,
            is LinkLaunchMode.Full,
            is LinkLaunchMode.PaymentMethodSelection -> {
                linkAccount
                    // If we already have an account, return it.
                    ?.let { Result.success(it) }
                    ?: run {
                        email?.let {
                            lookupByEmail(
                                email = it,
                                startSession = true,
                                emailSource = EmailSource.CUSTOMER_OBJECT,
                                customerId = config.customerIdForEceDefaultValues
                            )
                        }
                    }
            }
            is LinkLaunchMode.Authorization -> {
                val linkAuthIntentId = linkLaunchMode.linkAuthIntentId
                linkAccount
                    // If we already have an account for the LAI, return it.
                    ?.takeIf { it.linkAuthIntentInfo?.linkAuthIntentId == linkAuthIntentId }
                    ?.let { Result.success(it) }
                    ?: lookupByLinkAuthIntent(
                        linkAuthIntentId = linkAuthIntentId,
                        customerId = config.customerIdForEceDefaultValues
                    )
            }
        }
    }

    private suspend fun getAccountStatus(
        linkAccount: LinkAccount?,
        canLookupCustomerEmail: Boolean
    ): AccountStatus {
        val email = config.customerInfo.email?.takeIf { canLookupCustomerEmail }
        val linkAccountResult = lookupAccount(
            linkAccount = linkAccount,
            email = email
        )
        return linkAccountResult
            ?.map { it?.accountStatus }
            ?.getOrElse { error -> AccountStatus.Error(error) }
            ?: AccountStatus.SignedOut
    }

    override suspend fun lookupByEmail(
        email: String,
        emailSource: EmailSource,
        startSession: Boolean,
        customerId: String?
    ): Result<LinkAccount?> {
        if (startSession) {
            lookupEmail = email
            lookupEmailSource = emailSource
        }
        return linkAuth.lookup(
            email = email,
            emailSource = emailSource,
            sessionId = config.elementsSessionId,
            customerId = customerId,
            linkAuthIntentId = null,
            supportedVerificationTypes = supportedVerificationTypes.takeIf { startSession },
            linkAuthTokenClientSecret = null,
        ).onFailure { error ->
            linkEventsReporter.onAccountLookupFailure(error)
        }.onSuccess {
            linkEventsReporter.onAccountLookupComplete()
        }.map { consumerSessionLookup ->
            setLinkAccountFromLookupResult(
                lookup = consumerSessionLookup,
                startSession = startSession,
                linkAuthIntentId = null,
            )
        }
    }

    override suspend fun lookupByLinkAuthIntent(
        linkAuthIntentId: String?,
        customerId: String?
    ): Result<LinkAccount?> {
        return linkAuth.lookup(
            linkAuthIntentId = linkAuthIntentId,
            sessionId = config.elementsSessionId,
            customerId = customerId,
            email = null,
            emailSource = null,
            supportedVerificationTypes = supportedVerificationTypes,
            linkAuthTokenClientSecret = null,
        ).onFailure { error ->
            linkEventsReporter.onAccountLookupFailure(error)
        }.onSuccess {
            linkEventsReporter.onAccountLookupComplete()
        }.map { consumerSessionLookup ->
            setLinkAccountFromLookupResult(
                lookup = consumerSessionLookup,
                startSession = true,
                linkAuthIntentId = linkAuthIntentId,
            )
        }
    }

    override suspend fun lookupByLinkAuthTokenClientSecret(linkAuthTokenClientSecret: String): Result<LinkAccount?> {
        return linkAuth.lookup(
            linkAuthTokenClientSecret = linkAuthTokenClientSecret,
            sessionId = config.elementsSessionId,
            email = null,
            emailSource = null,
            supportedVerificationTypes = supportedVerificationTypes,
            linkAuthIntentId = null,
            customerId = null
        ).onFailure { error ->
            linkEventsReporter.onAccountLookupFailure(error)
        }.onSuccess {
            linkEventsReporter.onAccountLookupComplete()
        }.map { consumerSessionLookup ->
            setLinkAccountFromLookupResult(
                lookup = consumerSessionLookup,
                startSession = true,
                linkAuthIntentId = null,
            )
        }
    }

    override suspend fun refreshConsumer(): Result<ConsumerSessionRefresh> {
        val linkAccount = linkAccountHolder.linkAccountInfo.value.account
            ?: return Result.failure(NoLinkAccountFoundException())
        return linkAuth.refreshConsumer(
            consumerSessionClientSecret = linkAccount.clientSecret,
            supportedVerificationTypes = supportedVerificationTypes,
        )
            .onFailure { error ->
                linkEventsReporter.onAccountRefreshFailure(error)
            }.onSuccess {
                setAccount(consumerSession = it.consumerSession)
            }
    }

    private val supportedVerificationTypes: List<String>
        get() = if (FeatureFlags.forceLinkWebAuth.isEnabled) {
            listOf("__fake__")
        } else {
            LinkAuthCapabilities.supportedVerificationTypes(config.enableMfaAuthFlow).map { it.value }
        }
}
