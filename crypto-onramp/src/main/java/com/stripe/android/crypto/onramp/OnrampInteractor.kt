package com.stripe.android.crypto.onramp

import android.app.Application
import android.content.Context
import android.os.Parcelable
import androidx.core.content.ContextCompat
import androidx.lifecycle.SavedStateHandle
import com.stripe.android.R
import com.stripe.android.core.ApiConfiguration
import com.stripe.android.core.utils.flatMapCatching
import com.stripe.android.crypto.onramp.CheckoutState.Status
import com.stripe.android.crypto.onramp.analytics.OnrampAnalyticsEvent
import com.stripe.android.crypto.onramp.analytics.OnrampAnalyticsEvent.ErrorOccurred.Operation
import com.stripe.android.crypto.onramp.analytics.OnrampAnalyticsService
import com.stripe.android.crypto.onramp.exception.LinkAccountNotVerifiedException
import com.stripe.android.crypto.onramp.exception.MissingConsumerSecretException
import com.stripe.android.crypto.onramp.exception.MissingCryptoCustomerException
import com.stripe.android.crypto.onramp.exception.MissingKycFileIdException
import com.stripe.android.crypto.onramp.exception.MissingLinkSessionKeyException
import com.stripe.android.crypto.onramp.exception.MissingPaymentMethodException
import com.stripe.android.crypto.onramp.exception.OnrampErrorLogger
import com.stripe.android.crypto.onramp.exception.OnrampNotConfiguredException
import com.stripe.android.crypto.onramp.exception.PaymentFailedException
import com.stripe.android.crypto.onramp.exception.PlatformPayAccountChangedException
import com.stripe.android.crypto.onramp.exception.SamsungPayException
import com.stripe.android.crypto.onramp.exception.SamsungPayException.Reason
import com.stripe.android.crypto.onramp.exception.StripeCryptoOnrampError
import com.stripe.android.crypto.onramp.exception.UnexpectedException
import com.stripe.android.crypto.onramp.exception.createDiagnosticContext
import com.stripe.android.crypto.onramp.exception.toCryptoOnrampError
import com.stripe.android.crypto.onramp.model.CryptoNetwork
import com.stripe.android.crypto.onramp.model.KycCollectionSubmissionRequest
import com.stripe.android.crypto.onramp.model.KycDocumentSubmissionRequest
import com.stripe.android.crypto.onramp.model.KycInfo
import com.stripe.android.crypto.onramp.model.KycQuestionnaireAnswerRequest
import com.stripe.android.crypto.onramp.model.KycQuestionnaireSubmissionRequest
import com.stripe.android.crypto.onramp.model.KycRequirementSubmissionRequest
import com.stripe.android.crypto.onramp.model.KycRequirements
import com.stripe.android.crypto.onramp.model.KycSubmission
import com.stripe.android.crypto.onramp.model.LinkUserInfo
import com.stripe.android.crypto.onramp.model.OnrampAttachKycInfoResult
import com.stripe.android.crypto.onramp.model.OnrampAuthorizeResult
import com.stripe.android.crypto.onramp.model.OnrampCheckoutResult
import com.stripe.android.crypto.onramp.model.OnrampCollectPaymentMethodResult
import com.stripe.android.crypto.onramp.model.OnrampConfiguration
import com.stripe.android.crypto.onramp.model.OnrampConfigurationResult
import com.stripe.android.crypto.onramp.model.OnrampCreateCryptoPaymentTokenResult
import com.stripe.android.crypto.onramp.model.OnrampDeleteWalletAddressResult
import com.stripe.android.crypto.onramp.model.OnrampGetWalletOwnershipChallengeResult
import com.stripe.android.crypto.onramp.model.OnrampHasLinkAccountResult
import com.stripe.android.crypto.onramp.model.OnrampLogOutResult
import com.stripe.android.crypto.onramp.model.OnrampPartnerTermsResult
import com.stripe.android.crypto.onramp.model.OnrampRegisterLinkUserResult
import com.stripe.android.crypto.onramp.model.OnrampRegisterWalletAddressResult
import com.stripe.android.crypto.onramp.model.OnrampRetrieveMissingIdentifiersResult
import com.stripe.android.crypto.onramp.model.OnrampSessionClientSecretProvider
import com.stripe.android.crypto.onramp.model.OnrampStartKycVerificationResult
import com.stripe.android.crypto.onramp.model.OnrampStartPartnerTermsResult
import com.stripe.android.crypto.onramp.model.OnrampStartUserAttestationResult
import com.stripe.android.crypto.onramp.model.OnrampStartVerificationResult
import com.stripe.android.crypto.onramp.model.OnrampSubmitIdentifiersResult
import com.stripe.android.crypto.onramp.model.OnrampSubmitWalletOwnershipSignatureResult
import com.stripe.android.crypto.onramp.model.OnrampTokenAuthenticationResult
import com.stripe.android.crypto.onramp.model.OnrampUpdatePhoneNumberResult
import com.stripe.android.crypto.onramp.model.OnrampUserAttestationResult
import com.stripe.android.crypto.onramp.model.OnrampVerifyIdentityResult
import com.stripe.android.crypto.onramp.model.OnrampVerifyKycInfoResult
import com.stripe.android.crypto.onramp.model.PartnerDeclarationType
import com.stripe.android.crypto.onramp.model.PartnerTerms
import com.stripe.android.crypto.onramp.model.PaymentMethodDisplayData
import com.stripe.android.crypto.onramp.model.PaymentMethodType
import com.stripe.android.crypto.onramp.model.SamsungPayAvailabilityResult
import com.stripe.android.crypto.onramp.model.compliance.ComplianceIdentifier
import com.stripe.android.crypto.onramp.model.platformPayKycInfo
import com.stripe.android.crypto.onramp.repositories.CryptoApiRepository
import com.stripe.android.crypto.onramp.samsungpay.SamsungPayResult
import com.stripe.android.crypto.onramp.samsungpay.SamsungPaySdkException
import com.stripe.android.crypto.onramp.samsungpay.SamsungPayStatus
import com.stripe.android.crypto.onramp.ui.KycRefreshScreenAction
import com.stripe.android.crypto.onramp.ui.VerifyKycActivityResult
import com.stripe.android.googlepaylauncher.GooglePayPaymentMethodLauncher
import com.stripe.android.identity.IdentityVerificationSheet
import com.stripe.android.link.LinkController
import com.stripe.android.link.ui.wallet.paymentOptionLabel
import com.stripe.android.model.CardFunding
import com.stripe.android.model.PaymentIntent
import com.stripe.android.model.PaymentMethod
import com.stripe.android.model.StripeIntent
import com.stripe.android.paymentsheet.PaymentSheet
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.flow.updateAndGet
import kotlinx.parcelize.Parcelize
import java.io.File
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton
import com.stripe.android.crypto.onramp.R as OnrampR
import com.stripe.android.paymentsheet.R as PaymentSheetR

@Suppress("LargeClass", "TooManyFunctions")
@Singleton
internal class OnrampInteractor @Inject constructor(
    private val application: Application,
    private val linkController: LinkController,
    private val cryptoApiRepository: CryptoApiRepository,
    private val analyticsServiceFactory: OnrampAnalyticsService.Factory,
    private val errorLogger: OnrampErrorLogger,
    private val checkoutHandler: OnrampSessionClientSecretProvider,
    private val savedStateHandle: SavedStateHandle
) {
    private val _state = MutableStateFlow(OnrampState())
    val state: StateFlow<OnrampState> = _state.asStateFlow()

    // Retain results while no presenter is observing, including across activity recreation.
    private val checkoutResultChannel = Channel<OnrampCheckoutResult>(Channel.UNLIMITED)
    val checkoutResults = checkoutResultChannel.receiveAsFlow()

    private var analyticsService: OnrampAnalyticsService? = null

    private fun mapError(
        operation: Operation,
        error: Throwable,
    ): Throwable {
        return error.toCryptoOnrampError(
            context = application,
            operation = operation,
            publishableKey = state.value.configurationState?.publishableKey,
            additionalSdkVersions = state.value.configurationState?.additionalSdkVersions.orEmpty(),
        )
    }

    private fun trackError(
        operation: Operation,
        error: Throwable,
    ) {
        errorLogger.log(operation, error)
        analyticsService?.track(
            OnrampAnalyticsEvent.ErrorOccurred(
                operation = operation,
                error = error,
            )
        )
    }

    /**
     * The credentials Onramp makes requests with, scoped to the configured publishable key so that
     * configuring Onramp leaves the app-wide [com.stripe.android.PaymentConfiguration] untouched.
     * Throws if Onramp hasn't been configured.
     */
    fun apiConfiguration(): ApiConfiguration.State {
        val publishableKey = state.value.configurationState?.publishableKey
            ?: savedStateHandle.get<String>(KEY_PUBLISHABLE_KEY)
            ?: throw OnrampNotConfiguredException(
                userMessage = application.getString(OnrampR.string.stripe_onramp_default_api_error_user_message),
            )
        return ApiConfiguration.State(
            publishableKey = publishableKey,
            stripeAccountId = null,
        )
    }

    suspend fun configure(configurationState: OnrampConfiguration.State): OnrampConfigurationResult {
        savedStateHandle[KEY_PUBLISHABLE_KEY] = configurationState.publishableKey
        _state.update { currentState ->
            OnrampState(
                configurationState = configurationState,
                cryptoCustomerId = configurationState.cryptoCustomerId ?: currentState.cryptoCustomerId,
                collectingPaymentMethodType = currentState.collectingPaymentMethodType,
                checkoutState = currentState.checkoutState,
                platformKeyCache = currentState.platformKeyCache,
                selectedPaymentSource = currentState.selectedPaymentSource,
                sessionToken = currentState.sessionToken,
            )
        }

        val linkResult = linkController.configure(
            LinkController.Configuration(
                merchantDisplayName = configurationState.merchantDisplayName,
                publishableKey = configurationState.publishableKey,
            )
                .allowLogout(false)
                .allowUserEmailEdits(false)
                .appearance(configurationState.appearance)
                .cardBrandAcceptance(configurationState.linkCardBrandAcceptance)
        )

        return if (linkResult.isSuccess) {
            OnrampConfigurationResult.Completed(success = true)
        } else {
            val error = mapError(Operation.Configure, linkResult.exceptionOrNull() ?: Exception("Unknown error"))
            trackError(Operation.Configure, error)
            OnrampConfigurationResult.Failed(error)
        }
    }

    suspend fun authenticateUserWithToken(linkAuthTokenClientSecret: String): OnrampTokenAuthenticationResult {
        val operation = Operation.AuthenticateUserWithAuthToken
        val sessionToken = _state.value.sessionToken
        return when (
            val result = linkController.authenticateWithToken(linkAuthTokenClientSecret)
        ) {
            is LinkController.AuthenticateWithTokenResult.Success -> {
                if (_state.value.sessionToken !== sessionToken) {
                    val error = mapError(operation, SessionChangedException())
                    trackError(operation, error)
                    return OnrampTokenAuthenticationResult.Failed(error)
                }
                val secret = consumerSessionClientSecret()
                if (secret != null) {
                    cryptoApiRepository.createCryptoCustomer(consumerSessionClientSecret = secret)
                        .fold(
                            onSuccess = { customerResponse ->
                                val updated = updateForSession(sessionToken) {
                                    it.copy(cryptoCustomerId = customerResponse.id)
                                }
                                if (!updated) {
                                    val error = mapError(operation, SessionChangedException())
                                    trackError(operation, error)
                                    return OnrampTokenAuthenticationResult.Failed(error)
                                }

                                analyticsService?.track(
                                    OnrampAnalyticsEvent.LinkUserAuthenticationWithTokenCompleted
                                )

                                OnrampTokenAuthenticationResult.Completed()
                            },
                            onFailure = { error ->
                                val mappedError = mapError(operation, error)
                                trackError(operation, mappedError)
                                OnrampTokenAuthenticationResult.Failed(mappedError)
                            }
                        )
                } else {
                    val error = mapError(operation, MissingConsumerSecretException())
                    trackError(operation, error)
                    OnrampTokenAuthenticationResult.Failed(error)
                }
            }
            is LinkController.AuthenticateWithTokenResult.Failed -> {
                val error = mapError(operation, result.error)
                trackError(operation, error)
                OnrampTokenAuthenticationResult.Failed(error)
            }
        }
    }

    suspend fun hasLinkAccount(email: String): OnrampHasLinkAccountResult {
        return when (val result = linkController.lookupConsumer(email)) {
            is LinkController.LookupConsumerResult.Success -> {
                analyticsService?.track(
                    OnrampAnalyticsEvent.LinkAccountLookupCompleted(
                        hasLinkAccount = result.isConsumer
                    )
                )
                OnrampHasLinkAccountResult.Completed(
                    hasLinkAccount = result.isConsumer
                )
            }
            is LinkController.LookupConsumerResult.Failed -> {
                val error = mapError(Operation.HasLinkAccount, result.error)
                trackError(Operation.HasLinkAccount, error)
                OnrampHasLinkAccountResult.Failed(
                    error = error
                )
            }
        }
    }

    suspend fun registerLinkUser(info: LinkUserInfo): OnrampRegisterLinkUserResult {
        val sessionToken = _state.value.sessionToken
        val result = linkController.registerConsumer(
            email = info.email,
            phone = info.phone,
            country = info.country,
            name = info.fullName,
        )

        return when (result) {
            is LinkController.RegisterConsumerResult.Success -> {
                if (_state.value.sessionToken !== sessionToken) {
                    val error = mapError(Operation.RegisterLinkUser, SessionChangedException())
                    trackError(Operation.RegisterLinkUser, error)
                    return OnrampRegisterLinkUserResult.Failed(error)
                }
                val secret = consumerSessionClientSecret()
                if (secret != null) {
                    cryptoApiRepository.createCryptoCustomer(secret).fold(
                        onSuccess = { customerResponse ->
                            if (!updateForSession(sessionToken) { it.copy(cryptoCustomerId = customerResponse.id) }) {
                                val error = mapError(Operation.RegisterLinkUser, SessionChangedException())
                                trackError(Operation.RegisterLinkUser, error)
                                return OnrampRegisterLinkUserResult.Failed(error)
                            }
                            analyticsService?.track(OnrampAnalyticsEvent.LinkRegistrationCompleted)
                            OnrampRegisterLinkUserResult.Completed(customerResponse.id)
                        },
                        onFailure = { error ->
                            val mappedError = mapError(Operation.RegisterLinkUser, error)
                            trackError(Operation.RegisterLinkUser, mappedError)
                            OnrampRegisterLinkUserResult.Failed(mappedError)
                        }
                    )
                } else {
                    val error = mapError(
                        operation = Operation.RegisterLinkUser,
                        error = MissingConsumerSecretException(),
                    )
                    trackError(Operation.RegisterLinkUser, error)
                    OnrampRegisterLinkUserResult.Failed(error)
                }
            }
            is LinkController.RegisterConsumerResult.Failed -> {
                val error = mapError(Operation.RegisterLinkUser, result.error)
                trackError(Operation.RegisterLinkUser, error)
                OnrampRegisterLinkUserResult.Failed(
                    error = error
                )
            }
        }
    }

    suspend fun updatePhoneNumber(phoneNumber: String): OnrampUpdatePhoneNumberResult {
        return when (val result = linkController.updatePhoneNumber(phoneNumber)) {
            is LinkController.UpdatePhoneNumberResult.Success -> {
                analyticsService?.track(OnrampAnalyticsEvent.LinkPhoneNumberUpdated)
                OnrampUpdatePhoneNumberResult.Completed()
            }
            is LinkController.UpdatePhoneNumberResult.Failed -> {
                val error = mapError(Operation.UpdatePhoneNumber, result.error)
                trackError(Operation.UpdatePhoneNumber, error)
                OnrampUpdatePhoneNumberResult.Failed(
                    error = error
                )
            }
        }
    }

    suspend fun registerWalletAddress(
        walletAddress: String,
        network: CryptoNetwork
    ): OnrampRegisterWalletAddressResult {
        val secret = consumerSessionClientSecret()
        return if (secret != null) {
            val result = cryptoApiRepository.setWalletAddress(walletAddress, network, secret)
            result.fold(
                onSuccess = {
                    analyticsService?.track(OnrampAnalyticsEvent.WalletRegistered(network))
                    OnrampRegisterWalletAddressResult.Completed()
                },
                onFailure = { error ->
                    val mappedError = mapError(Operation.RegisterWalletAddress, error)
                    trackError(Operation.RegisterWalletAddress, mappedError)
                    OnrampRegisterWalletAddressResult.Failed(mappedError)
                }
            )
        } else {
            val error = mapError(
                operation = Operation.RegisterWalletAddress,
                error = MissingConsumerSecretException(),
            )
            trackError(Operation.RegisterWalletAddress, error)
            OnrampRegisterWalletAddressResult.Failed(error)
        }
    }

    suspend fun deleteWalletAddress(walletId: String): OnrampDeleteWalletAddressResult {
        val secret = consumerSessionClientSecret()
        return if (secret != null) {
            cryptoApiRepository.deleteWalletAddress(walletId, secret).fold(
                onSuccess = {
                    analyticsService?.track(OnrampAnalyticsEvent.WalletDeleted)
                    OnrampDeleteWalletAddressResult.Completed()
                },
                onFailure = { error ->
                    val mappedError = mapError(Operation.DeleteWalletAddress, error)
                    trackError(Operation.DeleteWalletAddress, mappedError)
                    OnrampDeleteWalletAddressResult.Failed(mappedError)
                }
            )
        } else {
            val error = mapError(
                operation = Operation.DeleteWalletAddress,
                error = MissingConsumerSecretException(),
            )
            trackError(Operation.DeleteWalletAddress, error)
            OnrampDeleteWalletAddressResult.Failed(error)
        }
    }

    suspend fun getWalletOwnershipChallenge(
        walletAddress: String,
        network: CryptoNetwork
    ): OnrampGetWalletOwnershipChallengeResult {
        val secret = consumerSessionClientSecret()
        return if (secret != null) {
            val result = cryptoApiRepository.getWalletOwnershipChallenge(
                walletAddress = walletAddress,
                network = network,
                consumerSessionClientSecret = secret
            )
            result.fold(
                onSuccess = { challenge ->
                    analyticsService?.track(OnrampAnalyticsEvent.WalletOwnershipChallengeRetrieved(network))
                    OnrampGetWalletOwnershipChallengeResult.Completed(challenge)
                },
                onFailure = { error ->
                    val mappedError = mapError(Operation.GetWalletOwnershipChallenge, error)
                    trackError(Operation.GetWalletOwnershipChallenge, mappedError)
                    OnrampGetWalletOwnershipChallengeResult.Failed(mappedError)
                }
            )
        } else {
            val error = mapError(
                operation = Operation.GetWalletOwnershipChallenge,
                error = MissingConsumerSecretException(),
            )
            trackError(Operation.GetWalletOwnershipChallenge, error)
            OnrampGetWalletOwnershipChallengeResult.Failed(error)
        }
    }

    suspend fun submitWalletOwnershipSignature(
        challengeId: String,
        signature: String
    ): OnrampSubmitWalletOwnershipSignatureResult {
        val secret = consumerSessionClientSecret()
        return if (secret != null) {
            val result = cryptoApiRepository.submitWalletOwnershipSignature(
                challengeId = challengeId,
                signature = signature,
                consumerSessionClientSecret = secret
            )
            result.fold(
                onSuccess = { consumerWallet ->
                    analyticsService?.track(OnrampAnalyticsEvent.WalletOwnershipVerified(consumerWallet.network))
                    OnrampSubmitWalletOwnershipSignatureResult.Completed(consumerWallet)
                },
                onFailure = { error ->
                    val mappedError = mapError(Operation.SubmitWalletOwnershipSignature, error)
                    trackError(Operation.SubmitWalletOwnershipSignature, mappedError)
                    OnrampSubmitWalletOwnershipSignatureResult.Failed(mappedError)
                }
            )
        } else {
            val error = mapError(
                operation = Operation.SubmitWalletOwnershipSignature,
                error = MissingConsumerSecretException(),
            )
            trackError(Operation.SubmitWalletOwnershipSignature, error)
            OnrampSubmitWalletOwnershipSignatureResult.Failed(error)
        }
    }

    suspend fun attachKycInfo(kycInfo: KycInfo): OnrampAttachKycInfoResult {
        val secret = consumerSessionClientSecret()
        if (secret == null) {
            val error = mapError(
                operation = Operation.AttachKycInfo,
                error = MissingConsumerSecretException(),
            )
            trackError(Operation.AttachKycInfo, error)
            return OnrampAttachKycInfoResult.Failed(error)
        }

        return cryptoApiRepository.collectKycData(kycInfo, secret)
            .fold(
                onSuccess = {
                    analyticsService?.track(OnrampAnalyticsEvent.KycInfoSubmitted)
                    OnrampAttachKycInfoResult.Completed()
                },
                onFailure = { error ->
                    val mappedError = mapError(Operation.AttachKycInfo, error)
                    trackError(Operation.AttachKycInfo, mappedError)
                    OnrampAttachKycInfoResult.Failed(mappedError)
                }
            )
    }

    fun onKycFlowStarted() {
        analyticsService?.track(OnrampAnalyticsEvent.KycRequirementFulfillmentStarted)
    }

    fun onKycFlowCompleted() {
        analyticsService?.track(OnrampAnalyticsEvent.KycRequirementFulfillmentCompleted)
    }

    suspend fun retrieveKycRequirements(): Result<KycRequirements> {
        val storedLinkAccount = _state.value.linkControllerState?.internalLinkAccount
        val linkAccount = storedLinkAccount?.takeIf { it.consumerSessionClientSecret != null }
            ?: linkController.state(application).value.internalLinkAccount
        val secret = linkAccount?.consumerSessionClientSecret
        if (secret == null) {
            val error = mapError(
                operation = Operation.RetrieveKycRequirements,
                error = MissingConsumerSecretException(),
            )
            trackError(Operation.RetrieveKycRequirements, error)
            return Result.failure(error)
        }

        if (linkAccount.sessionState != LinkController.SessionState.LoggedIn) {
            val error = mapError(
                operation = Operation.RetrieveKycRequirements,
                error = LinkAccountNotVerifiedException(),
            )
            trackError(Operation.RetrieveKycRequirements, error)
            return Result.failure(error)
        }

        return cryptoApiRepository.retrieveKycRequirements(
            consumerSessionClientSecret = secret,
        ).fold(
            onSuccess = { response ->
                Result.success(response.requirements.toKycRequirements())
            },
            onFailure = { error ->
                val mappedError = mapError(Operation.RetrieveKycRequirements, error)
                trackError(Operation.RetrieveKycRequirements, mappedError)
                Result.failure(mappedError)
            }
        )
    }

    suspend fun fulfillKycRequirements(
        submission: KycSubmission,
    ): Result<Unit> {
        val storedLinkAccount = _state.value.linkControllerState?.internalLinkAccount
        val linkAccount = storedLinkAccount?.takeIf { !it.linkSessionKey.isNullOrBlank() }
            ?: linkController.state(application).value.internalLinkAccount
        val linkSessionKey = linkAccount?.linkSessionKey?.takeIf { it.isNotBlank() }
            ?: return fulfillKycRequirementsFailure(MissingLinkSessionKeyException())

        if (linkAccount.sessionState != LinkController.SessionState.LoggedIn) {
            return fulfillKycRequirementsFailure(LinkAccountNotVerifiedException())
        }

        val requirements = submission.requirements.mapValues { (_, requirement) ->
            val documents = requirement.documents.map { document ->
                KycDocumentSubmissionRequest(
                    documentSubtype = document.documentSubtype,
                    fileIds = document.uploadedFileIds,
                )
            }

            val collectionRequirements = requirement.questionnaire?.let { questionnaire ->
                KycCollectionSubmissionRequest(
                    questionnaire = KycQuestionnaireSubmissionRequest(
                        answers = questionnaire.answers.map { answer ->
                            KycQuestionnaireAnswerRequest(
                                questionId = answer.questionId,
                                value = answer.value,
                            )
                        }
                    )
                )
            }

            KycRequirementSubmissionRequest(
                requestedBy = requirement.requestedBy,
                documents = documents,
                collectionRequirements = collectionRequirements,
            )
        }

        return cryptoApiRepository.fulfillKycRequirements(
            requirements = requirements,
            linkSessionKey = linkSessionKey,
        ).fold(
            onSuccess = { response -> Result.success(response) },
            onFailure = { error -> fulfillKycRequirementsFailure(error) },
        )
    }

    suspend fun uploadKycDocument(file: File): Result<String> {
        val account = _state.value.linkControllerState?.internalLinkAccount
            ?.takeIf { !it.linkSessionKey.isNullOrBlank() }
            ?: linkController.state(application).value.internalLinkAccount
        val key = account?.linkSessionKey?.takeIf { it.isNotBlank() }
            ?: return fulfillKycRequirementsFailure(MissingLinkSessionKeyException())
        if (account.sessionState != LinkController.SessionState.LoggedIn) {
            return fulfillKycRequirementsFailure(LinkAccountNotVerifiedException())
        }
        return cryptoApiRepository.uploadKycDocument(file, key).fold(
            onSuccess = { uploaded ->
                uploaded.id?.takeIf { it.isNotBlank() }?.let { Result.success(it) }
                    ?: fulfillKycRequirementsFailure(MissingKycFileIdException())
            },
            onFailure = { fulfillKycRequirementsFailure(it) },
        )
    }

    private fun <T> fulfillKycRequirementsFailure(error: Throwable): Result<T> {
        val mappedError = mapError(Operation.FulfillKycRequirements, error)
        trackError(Operation.FulfillKycRequirements, mappedError)
        return Result.failure(mappedError)
    }

    suspend fun retrieveMissingIdentifiers(): OnrampRetrieveMissingIdentifiersResult {
        val secret = consumerSessionClientSecret()
        if (secret == null) {
            val error = mapError(
                operation = Operation.RetrieveMissingIdentifiers,
                error = MissingConsumerSecretException(),
            )
            trackError(Operation.RetrieveMissingIdentifiers, error)
            return OnrampRetrieveMissingIdentifiersResult.Failed(error)
        }

        return cryptoApiRepository.retrieveMissingIdentifiers(secret)
            .fold(
                onSuccess = { requirements ->
                    analyticsService?.track(OnrampAnalyticsEvent.MissingIdentifiersRetrieved)
                    OnrampRetrieveMissingIdentifiersResult.Completed(requirements)
                },
                onFailure = { error ->
                    val mappedError = mapError(Operation.RetrieveMissingIdentifiers, error)
                    trackError(Operation.RetrieveMissingIdentifiers, mappedError)
                    OnrampRetrieveMissingIdentifiersResult.Failed(mappedError)
                }
            )
    }

    suspend fun submitIdentifiers(identifiers: List<ComplianceIdentifier>): OnrampSubmitIdentifiersResult {
        val secret = consumerSessionClientSecret()
        if (secret == null) {
            val error = mapError(
                operation = Operation.SubmitIdentifiers,
                error = MissingConsumerSecretException(),
            )
            trackError(Operation.SubmitIdentifiers, error)
            return OnrampSubmitIdentifiersResult.Failed(error)
        }

        return cryptoApiRepository.submitIdentifiers(identifiers, secret)
            .fold(
                onSuccess = { result ->
                    analyticsService?.track(OnrampAnalyticsEvent.IdentifiersSubmitted(result.completed))
                    OnrampSubmitIdentifiersResult.Completed(result)
                },
                onFailure = { error ->
                    val mappedError = mapError(Operation.SubmitIdentifiers, error)
                    trackError(Operation.SubmitIdentifiers, mappedError)
                    OnrampSubmitIdentifiersResult.Failed(mappedError)
                }
            )
    }

    suspend fun startUserAttestation(): OnrampStartUserAttestationResult {
        val secret = authenticatedConsumerSessionClientSecret()
        if (secret == null) {
            val error = mapError(
                operation = Operation.PresentUserAttestation,
                error = authenticatedLinkSessionError(),
            )
            trackError(Operation.PresentUserAttestation, error)
            return OnrampStartUserAttestationResult.Failed(error)
        }

        return cryptoApiRepository.retrieveUserAttestation(secret)
            .fold(
                onSuccess = { attestation ->
                    analyticsService?.track(OnrampAnalyticsEvent.UserAttestationStarted)
                    OnrampStartUserAttestationResult.Completed(
                        attestation = attestation,
                        appearance = state.value.configurationState?.appearance
                    )
                },
                onFailure = { error ->
                    val mappedError = mapError(Operation.PresentUserAttestation, error)
                    trackError(Operation.PresentUserAttestation, mappedError)
                    OnrampStartUserAttestationResult.Failed(mappedError)
                }
            )
    }

    suspend fun startPartnerTerms(
        declarationType: PartnerDeclarationType,
    ): OnrampStartPartnerTermsResult {
        analyticsService?.track(declarationType.startedEvent)
        val operation = declarationType.operation

        val secret = authenticatedConsumerSessionClientSecret()
        if (secret == null) {
            val error = mapError(
                operation = operation,
                error = authenticatedLinkSessionError(),
            )
            trackError(operation, error)
            return OnrampStartPartnerTermsResult.Failed(error)
        }

        return cryptoApiRepository.retrievePartnerTerms(
            consumerSessionClientSecret = secret,
            declarationType = declarationType,
        ).fold(
            onSuccess = { terms ->
                when (terms) {
                    PartnerTerms.NotRequired ->
                        OnrampStartPartnerTermsResult.NotRequired
                    is PartnerTerms.Required -> OnrampStartPartnerTermsResult.PresentationRequired(
                        terms = terms,
                        appearance = state.value.configurationState?.appearance,
                    )
                }
            },
            onFailure = { error ->
                val mappedError = mapError(operation, error)
                trackError(operation, mappedError)
                OnrampStartPartnerTermsResult.Failed(mappedError)
            }
        )
    }

    suspend fun startIdentityVerification(): OnrampStartVerificationResult {
        val secret = consumerSessionClientSecret()
        if (secret == null) {
            val error = mapError(
                operation = Operation.VerifyIdentity,
                error = MissingConsumerSecretException(),
            )
            trackError(Operation.VerifyIdentity, error)
            return OnrampStartVerificationResult.Failed(error)
        }

        return cryptoApiRepository.startIdentityVerification(secret)
            .fold(
                onSuccess = { result ->
                    analyticsService?.track(OnrampAnalyticsEvent.IdentityVerificationStarted)
                    OnrampStartVerificationResult.Completed(result)
                },
                onFailure = { error ->
                    val mappedError = mapError(Operation.VerifyIdentity, error)
                    trackError(Operation.VerifyIdentity, mappedError)
                    OnrampStartVerificationResult.Failed(mappedError)
                }
            )
    }

    suspend fun startKycVerification(updatedAddress: PaymentSheet.Address?): OnrampStartKycVerificationResult {
        val secret = consumerSessionClientSecret()

        if (secret == null) {
            val error = mapError(
                operation = Operation.VerifyKyc,
                error = MissingConsumerSecretException(),
            )
            trackError(Operation.VerifyKyc, error)
            return OnrampStartKycVerificationResult.Failed(error)
        }

        return cryptoApiRepository.retrieveKycInfo(secret)
            .fold(
                onSuccess = { result ->
                    val kycInfo = result.copy(
                        address = updatedAddress ?: result.address
                    )

                    analyticsService?.track(OnrampAnalyticsEvent.KycVerificationStarted)

                    OnrampStartKycVerificationResult.Completed(
                        response = kycInfo,
                        appearance = state.value.configurationState?.appearance
                    )
                },
                onFailure = { error ->
                    val mappedError = mapError(Operation.VerifyKyc, error)
                    trackError(Operation.VerifyKyc, mappedError)
                    OnrampStartKycVerificationResult.Failed(mappedError)
                }
            )
    }

    @Suppress("LongMethod")
    suspend fun createCryptoPaymentToken(): OnrampCreateCryptoPaymentTokenResult {
        val state = _state.value
        val cryptoCustomerId = state.cryptoCustomerId
        if (cryptoCustomerId == null) {
            val error = mapError(
                operation = Operation.CreateCryptoPaymentToken,
                error = MissingCryptoCustomerException(),
            )
            trackError(Operation.CreateCryptoPaymentToken, error)
            return OnrampCreateCryptoPaymentTokenResult.Failed(error)
        }

        // Get the platform publishable key
        // KYC can change the account even when the customer ID has not changed.
        // Keep routing consistent if configuration changes while either request is in flight.
        return getPlatformKey(state, forceRefresh = state.selectedPaymentSource is SelectedPaymentSource.Wallet)
            // Create a PaymentMethod + Crypto PaymentToken
            .flatMapCatching { platformPublishableKey ->
                val selected = state.selectedPaymentSource
                    ?: throw IllegalStateException("No selected payment source")

                validateWalletAccount(selected, platformPublishableKey)

                val paymentMethodId = when (selected) {
                    SelectedPaymentSource.Link -> {
                        when (
                            val result = linkController.createPaymentMethodForOnramp(apiKey = platformPublishableKey)
                        ) {
                            is LinkController.CreatePaymentMethodResult.Success -> {
                                result.paymentMethod.id
                            }
                            is LinkController.CreatePaymentMethodResult.Failed -> {
                                throw result.error
                            }
                        }
                    }
                    is SelectedPaymentSource.GooglePay -> selected.paymentMethodId
                    is SelectedPaymentSource.SamsungPay -> selected.paymentMethodId
                }

                cryptoApiRepository.createPaymentToken(
                    cryptoCustomerId = cryptoCustomerId,
                    paymentMethod = paymentMethodId,
                    countryHint = state.configurationState?.countryHint,
                )
            }
            .fold(
                onSuccess = { cryptoPaymentToken ->
                    analyticsService?.track(
                        OnrampAnalyticsEvent.CryptoPaymentTokenCreated(
                            paymentMethodType = _state.value.collectingPaymentMethodType
                        )
                    )
                    OnrampCreateCryptoPaymentTokenResult.Completed(cryptoPaymentToken.id)
                },
                onFailure = { error ->
                    val mappedError = mapError(Operation.CreateCryptoPaymentToken, error)
                    trackError(Operation.CreateCryptoPaymentToken, mappedError)
                    OnrampCreateCryptoPaymentTokenResult.Failed(mappedError)
                }
            )
    }

    private fun validateWalletAccount(selected: SelectedPaymentSource, platformPublishableKey: String) {
        // A missing collection key cannot establish account ownership. Never replace it with the current key.
        if (selected is SelectedPaymentSource.Wallet && selected.platformPublishableKey != platformPublishableKey) {
            throw PlatformPayAccountChangedException(
                application.getString(OnrampR.string.stripe_onramp_platform_pay_account_changed)
            )
        }
    }

    suspend fun logOut(): OnrampLogOutResult {
        return when (val result = linkController.logOut()) {
            is LinkController.LogOutResult.Success -> synchronized(_state) {
                savedStateHandle.remove<String>(KEY_GOOGLE_PAY_PLATFORM_KEY)
                clearPendingCheckout()
                clearLaunchedNextAction()
                _state.update {
                    it.copy(
                        cryptoCustomerId = null,
                        platformKeyCache = null,
                        selectedPaymentSource = null,
                        checkoutState = null,
                        sessionToken = Any(),
                    )
                }
                analyticsService?.track(OnrampAnalyticsEvent.LinkLogout)
                OnrampLogOutResult.Completed()
            }
            is LinkController.LogOutResult.Failed -> {
                val error = mapError(Operation.LogOut, result.error)
                trackError(Operation.LogOut, error)
                OnrampLogOutResult.Failed(error)
            }
        }
    }

    private inline fun updateForSession(sessionToken: Any, transform: (OnrampState) -> OnrampState): Boolean {
        val updated = _state.updateAndGet { current ->
            if (current.sessionToken === sessionToken) transform(current) else current
        }
        return updated.sessionToken === sessionToken
    }

    suspend fun handleAuthorizeResult(
        result: LinkController.AuthorizeResult
    ): OnrampAuthorizeResult = when (result) {
        is LinkController.AuthorizeResult.Consented -> {
            val sessionToken = _state.value.sessionToken
            val secret = consumerSessionClientSecret()
            if (secret != null) {
                cryptoApiRepository.createCryptoCustomer(secret).fold(
                    onSuccess = { customerResponse ->
                        val updated = updateForSession(sessionToken) {
                            it.copy(cryptoCustomerId = customerResponse.id)
                        }
                        if (!updated) {
                            OnrampAuthorizeResult.Canceled()
                        } else {
                            analyticsService?.track(OnrampAnalyticsEvent.LinkAuthorizationCompleted(consented = true))
                            OnrampAuthorizeResult.Consented(customerResponse.id)
                        }
                    },
                    onFailure = { error ->
                        if (_state.value.sessionToken !== sessionToken) {
                            OnrampAuthorizeResult.Canceled()
                        } else {
                            val mappedError = mapError(Operation.Authorize, error)
                            trackError(Operation.Authorize, mappedError)
                            OnrampAuthorizeResult.Failed(mappedError)
                        }
                    }
                )
            } else {
                val error = mapError(
                    operation = Operation.Authorize,
                    error = MissingConsumerSecretException(),
                )
                trackError(Operation.Authorize, error)
                OnrampAuthorizeResult.Failed(error)
            }
        }
        is LinkController.AuthorizeResult.Denied -> {
            analyticsService?.track(OnrampAnalyticsEvent.LinkAuthorizationCompleted(consented = false))
            OnrampAuthorizeResult.Denied()
        }
        is LinkController.AuthorizeResult.Canceled ->
            OnrampAuthorizeResult.Canceled()
        is LinkController.AuthorizeResult.Failed -> {
            val error = mapError(Operation.Authorize, result.error)
            trackError(Operation.Authorize, error)
            OnrampAuthorizeResult.Failed(error)
        }
    }

    fun handleIdentityVerificationResult(
        result: IdentityVerificationSheet.VerificationFlowResult
    ): OnrampVerifyIdentityResult = when (result) {
        is IdentityVerificationSheet.VerificationFlowResult.Completed -> {
            analyticsService?.track(OnrampAnalyticsEvent.IdentityVerificationCompleted)
            OnrampVerifyIdentityResult.Completed()
        }
        is IdentityVerificationSheet.VerificationFlowResult.Failed -> {
            val error = mapError(Operation.VerifyIdentity, result.throwable)
            trackError(Operation.VerifyIdentity, error)
            OnrampVerifyIdentityResult.Failed(error)
        }
        is IdentityVerificationSheet.VerificationFlowResult.Canceled ->
            OnrampVerifyIdentityResult.Cancelled()
    }

    fun handlePresentPaymentMethodsResult(
        result: LinkController.PresentPaymentMethodsResult,
        context: Context,
    ): OnrampCollectPaymentMethodResult = when (result) {
        is LinkController.PresentPaymentMethodsResult.Success -> {
            analyticsService?.track(
                OnrampAnalyticsEvent.CollectPaymentMethodCompleted(
                    paymentMethodType = _state.value.collectingPaymentMethodType
                )
            )
            linkController.state(context).value.selectedPaymentMethodPreview?.let {
                _state.update { state ->
                    state.copy(selectedPaymentSource = SelectedPaymentSource.Link)
                }

                OnrampCollectPaymentMethodResult.Completed(
                    displayData = PaymentMethodDisplayData(
                        imageLoader = it.imageLoader,
                        label = it.label,
                        sublabel = it.sublabel,
                        type = it.type.toDisplayType(),
                        cardFunding = it.cardFunding,
                    ),
                    kycInfo = null,
                )
            } ?: run {
                collectPaymentMethodFailure(MissingPaymentMethodException())
            }
        }
        is LinkController.PresentPaymentMethodsResult.Failed -> collectPaymentMethodFailure(result.error)
        is LinkController.PresentPaymentMethodsResult.Canceled ->
            OnrampCollectPaymentMethodResult.Cancelled()
    }

    fun onGooglePayPresented(platformPublishableKey: String) {
        savedStateHandle[KEY_GOOGLE_PAY_PLATFORM_KEY] = platformPublishableKey
    }

    fun handleGooglePayPaymentResult(
        result: GooglePayPaymentMethodLauncher.Result
    ): OnrampCollectPaymentMethodResult {
        val platformPublishableKey = savedStateHandle.remove<String>(KEY_GOOGLE_PAY_PLATFORM_KEY)
        return when (result) {
            is GooglePayPaymentMethodLauncher.Result.Completed -> {
                val kycInfo = result.paymentMethod.platformPayKycInfo()
                handleGooglePayPaymentMethod(result.paymentMethod, platformPublishableKey) { displayData ->
                    OnrampCollectPaymentMethodResult.Completed(
                        displayData = displayData,
                        kycInfo = kycInfo,
                    )
                }
            }
            is GooglePayPaymentMethodLauncher.Result.Failed -> collectPaymentMethodFailure(result.error)
            is GooglePayPaymentMethodLauncher.Result.Canceled -> OnrampCollectPaymentMethodResult.Cancelled()
        }
    }

    internal fun collectPaymentMethodFailure(error: Throwable): OnrampCollectPaymentMethodResult.Failed {
        val mappedError = mapError(Operation.CollectPaymentMethod, error)
        trackError(Operation.CollectPaymentMethod, mappedError)
        return OnrampCollectPaymentMethodResult.Failed(mappedError)
    }

    suspend fun handleSamsungPayPaymentResult(
        result: SamsungPayResult,
        platformPublishableKey: String?,
    ): OnrampCollectPaymentMethodResult = when (result) {
        is SamsungPayResult.Completed -> {
            if (platformPublishableKey == null) {
                samsungPayFailureResult(
                    error = IllegalStateException(
                        "Samsung Pay completed without an onramp platform publishable key.",
                    ),
                    fallbackReason = Reason.PlatformKeyUnavailable,
                )
            } else {
                cryptoApiRepository.createSamsungPayPaymentMethod(
                    paymentCredential = result.paymentCredential,
                    platformPublishableKey = platformPublishableKey,
                ).fold(
                    onSuccess = { paymentMethod ->
                        handleSamsungPayPaymentMethod(paymentMethod, platformPublishableKey) { displayData ->
                            OnrampCollectPaymentMethodResult.Completed(
                                displayData = displayData,
                                kycInfo = result.kycInfo ?: paymentMethod.platformPayKycInfo(),
                            )
                        }
                    },
                    onFailure = { failure ->
                        samsungPayFailureResult(
                            error = failure,
                            fallbackReason = Reason.CredentialsFailed,
                        )
                    },
                )
            }
        }
        is SamsungPayResult.Failed -> {
            samsungPayFailureResult(
                error = result.error,
                fallbackReason = Reason.OperationFailed,
            )
        }
        SamsungPayResult.Canceled -> OnrampCollectPaymentMethodResult.Cancelled()
    }

    fun handleSamsungPayPlatformKeyFailure(error: Throwable): OnrampCollectPaymentMethodResult {
        return samsungPayFailureResult(
            error = error,
            fallbackReason = Reason.PlatformKeyUnavailable,
        )
    }

    fun handleSamsungPayAvailability(status: SamsungPayStatus): SamsungPayAvailabilityResult {
        return when (status) {
            SamsungPayStatus.Ready -> SamsungPayAvailabilityResult.Available()
            SamsungPayStatus.NotSupported -> unavailableSamsungPay(Reason.NotSupported, null, null)
            SamsungPayStatus.TemporarilyUnavailable -> {
                unavailableSamsungPay(Reason.TemporarilyUnavailable, null, null)
            }
            is SamsungPayStatus.NotReady -> when (val reason = status.reason) {
                SamsungPayStatus.NotReady.Reason.NeedsUserSetup -> {
                    unavailableSamsungPay(Reason.SetupRequired, null, null)
                }
                SamsungPayStatus.NotReady.Reason.NeedsAppUpdate -> {
                    unavailableSamsungPay(Reason.AppUpdateRequired, null, null)
                }
                is SamsungPayStatus.NotReady.Reason.Other -> {
                    unavailableSamsungPay(Reason.NotReady, null, reason.code)
                }
            }
            is SamsungPayStatus.Failed -> {
                val internalError = status.error as? SamsungPaySdkException
                unavailableSamsungPay(
                    reason = internalError?.reason ?: Reason.OperationFailed,
                    underlyingError = status.error,
                    samsungPayErrorCode = internalError?.errorCode,
                )
            }
        }
    }

    private fun unavailableSamsungPay(
        reason: Reason,
        underlyingError: Throwable?,
        samsungPayErrorCode: Int?,
    ): SamsungPayAvailabilityResult.Unavailable {
        return SamsungPayAvailabilityResult.Unavailable(
            createSamsungPayException(
                reason = reason,
                underlyingError = underlyingError,
                samsungPayErrorCode = samsungPayErrorCode,
            ),
        )
    }

    private fun samsungPayFailureResult(
        error: Throwable,
        fallbackReason: Reason,
    ): OnrampCollectPaymentMethodResult.Failed {
        val mappedError = mapSamsungPayError(error, fallbackReason)
        trackError(Operation.CollectPaymentMethod, mappedError)
        return OnrampCollectPaymentMethodResult.Failed(mappedError)
    }

    private fun mapSamsungPayError(
        error: Throwable,
        fallbackReason: Reason,
    ): Throwable {
        val mappedError = mapError(Operation.CollectPaymentMethod, error)
        if (mappedError is StripeCryptoOnrampError && mappedError !is UnexpectedException) {
            return mappedError
        }

        val underlyingError = (mappedError as? UnexpectedException)?.underlyingError ?: mappedError
        val internalError = underlyingError as? SamsungPaySdkException
        return createSamsungPayException(
            reason = internalError?.reason ?: fallbackReason,
            underlyingError = underlyingError,
            samsungPayErrorCode = internalError?.errorCode,
        )
    }

    private fun createSamsungPayException(
        reason: Reason,
        underlyingError: Throwable?,
        samsungPayErrorCode: Int?,
    ): SamsungPayException {
        val configuration = state.value.configurationState
        return SamsungPayException(
            reason = reason,
            samsungPayErrorCode = samsungPayErrorCode,
            underlyingError = underlyingError,
            userMessage = application.getString(OnrampR.string.stripe_onramp_samsung_pay_error_user_message),
            diagnosticContext = createDiagnosticContext(
                context = application,
                operation = Operation.CollectPaymentMethod,
                publishableKey = configuration?.publishableKey,
                additionalSdkVersions = configuration?.additionalSdkVersions.orEmpty(),
            ),
            developerSummary = underlyingError?.message
                ?: "Samsung Pay is unavailable (${reason.code}).",
        )
    }

    private fun handleGooglePayPaymentMethod(
        paymentMethod: PaymentMethod,
        platformPublishableKey: String?,
        buildResult: (PaymentMethodDisplayData) -> OnrampCollectPaymentMethodResult,
    ): OnrampCollectPaymentMethodResult {
        analyticsService?.track(
            OnrampAnalyticsEvent.CollectPaymentMethodCompleted(
                paymentMethodType = PaymentMethodType.GooglePay
            )
        )

        _state.update { state ->
            state.copy(
                selectedPaymentSource = SelectedPaymentSource.GooglePay(
                    paymentMethodId = paymentMethod.id,
                    platformPublishableKey = platformPublishableKey,
                )
            )
        }

        return buildResult(googlePayDisplayData(paymentMethod))
    }

    private fun handleSamsungPayPaymentMethod(
        paymentMethod: PaymentMethod,
        platformPublishableKey: String,
        buildResult: (PaymentMethodDisplayData) -> OnrampCollectPaymentMethodResult,
    ): OnrampCollectPaymentMethodResult {
        analyticsService?.track(
            OnrampAnalyticsEvent.CollectPaymentMethodCompleted(
                paymentMethodType = PaymentMethodType.SamsungPay,
            ),
        )

        _state.update { state ->
            state.copy(
                selectedPaymentSource = SelectedPaymentSource.SamsungPay(
                    paymentMethodId = paymentMethod.id,
                    platformPublishableKey = platformPublishableKey,
                ),
            )
        }

        return buildResult(samsungPayDisplayData(paymentMethod))
    }

    private fun googlePayDisplayData(paymentMethod: PaymentMethod): PaymentMethodDisplayData {
        return PaymentMethodDisplayData(
            imageLoader = {
                ContextCompat.getDrawable(
                    application,
                    R.drawable.stripe_google_pay_mark
                )!!
            },
            label = "Google Pay",
            sublabel = paymentMethod.card?.paymentOptionLabel()?.resolve(application),
            type = PaymentMethodDisplayData.Type.GooglePay,
            cardFunding = paymentMethod.card?.let { CardFunding.fromCode(it.funding) },
        )
    }

    private fun samsungPayDisplayData(paymentMethod: PaymentMethod): PaymentMethodDisplayData {
        return PaymentMethodDisplayData(
            imageLoader = {
                ContextCompat.getDrawable(
                    application,
                    PaymentSheetR.drawable.stripe_ic_paymentsheet_card_unknown_day,
                )!!
            },
            label = "Samsung Pay",
            sublabel = paymentMethod.card?.paymentOptionLabel()?.resolve(application),
            type = PaymentMethodDisplayData.Type.SamsungPay,
            cardFunding = paymentMethod.card?.let { CardFunding.fromCode(it.funding) },
        )
    }

    suspend fun handleVerifyKycResult(
        result: VerifyKycActivityResult,
    ): OnrampVerifyKycInfoResult = when (val action = result.action) {
        is KycRefreshScreenAction.Cancelled -> {
            OnrampVerifyKycInfoResult.Cancelled()
        }
        is KycRefreshScreenAction.Edit -> {
            OnrampVerifyKycInfoResult.UpdateAddress()
        }
        is KycRefreshScreenAction.Confirm -> {
            val secret = consumerSessionClientSecret()

            if (secret != null) {
                val refreshResult = cryptoApiRepository.refreshKycData(
                    kycInfo = action.info,
                    consumerSessionClientSecret = secret
                )

                refreshResult.fold(
                    onSuccess = {
                        analyticsService?.track(OnrampAnalyticsEvent.KycVerificationCompleted)

                        OnrampVerifyKycInfoResult.Confirmed()
                    },
                    onFailure = {
                        val error = mapError(
                            operation = Operation.VerifyKyc,
                            error = refreshResult.exceptionOrNull() ?: Exception("Unknown error"),
                        )
                        trackError(Operation.VerifyKyc, error)
                        OnrampVerifyKycInfoResult.Failed(error)
                    }
                )
            } else {
                val error = mapError(
                    operation = Operation.VerifyKyc,
                    error = MissingConsumerSecretException(),
                )
                trackError(Operation.VerifyKyc, error)
                OnrampVerifyKycInfoResult.Failed(error)
            }
        }
    }

    suspend fun confirmUserAttestation(): OnrampUserAttestationResult {
        val secret = authenticatedConsumerSessionClientSecret()
        return if (secret == null) {
            val error = mapError(
                operation = Operation.PresentUserAttestation,
                error = authenticatedLinkSessionError(),
            )
            trackError(Operation.PresentUserAttestation, error)
            OnrampUserAttestationResult.Failed(error)
        } else {
            cryptoApiRepository.confirmUserAttestation(secret).fold(
                onSuccess = {
                    analyticsService?.track(OnrampAnalyticsEvent.UserAttestationCompleted)
                    OnrampUserAttestationResult.Confirmed()
                },
                onFailure = { error ->
                    val mappedError = mapError(Operation.PresentUserAttestation, error)
                    trackError(Operation.PresentUserAttestation, mappedError)
                    OnrampUserAttestationResult.Failed(mappedError)
                }
            )
        }
    }

    suspend fun confirmPartnerTerms(
        declarationId: String,
        declarationType: PartnerDeclarationType,
    ): OnrampPartnerTermsResult {
        val operation = declarationType.operation
        val secret = authenticatedConsumerSessionClientSecret()
        return if (secret == null) {
            val error = mapError(
                operation = operation,
                error = authenticatedLinkSessionError(),
            )
            trackError(operation, error)
            OnrampPartnerTermsResult.Failed(error)
        } else {
            cryptoApiRepository.confirmPartnerTerms(
                secret,
                declarationId,
            ).fold(
                onSuccess = {
                    analyticsService?.track(declarationType.completedEvent)
                    OnrampPartnerTermsResult.Accepted()
                },
                onFailure = { error ->
                    val mappedError = mapError(operation, error)
                    trackError(operation, mappedError)
                    OnrampPartnerTermsResult.Failed(mappedError)
                }
            )
        }
    }

    private fun consumerSessionClientSecret(): String? =
        _state.value.linkControllerState?.internalLinkAccount?.consumerSessionClientSecret
            ?: linkController.state(application).value.internalLinkAccount?.consumerSessionClientSecret

    private fun authenticatedConsumerSessionClientSecret(): String? {
        val linkState = _state.value.linkControllerState ?: linkController.state(application).value
        return if (linkState.isConsumerVerified == true) {
            linkState.internalLinkAccount?.consumerSessionClientSecret
        } else {
            null
        }
    }

    private fun authenticatedLinkSessionError(): Throwable {
        val linkState = _state.value.linkControllerState ?: linkController.state(application).value
        return if (linkState.isConsumerVerified == false) {
            LinkAccountNotVerifiedException()
        } else {
            MissingConsumerSecretException()
        }
    }

    fun onLinkControllerState(linkState: LinkController.State) {
        if (analyticsService?.elementsSessionId != linkState.elementsSessionId) {
            analyticsService = linkState.elementsSessionId
                ?.let { analyticsServiceFactory.create(it) }
            analyticsService?.track(OnrampAnalyticsEvent.SessionCreated)
        }
        _state.value = _state.value.copy(linkControllerState = linkState)
    }

    fun trackAnalyticsEvent(event: OnrampAnalyticsEvent) {
        analyticsService?.track(event)
    }

    fun onAuthorize() {
        analyticsService?.track(OnrampAnalyticsEvent.LinkAuthorizationStarted)
    }

    fun onCollectPaymentMethod(type: PaymentMethodType) {
        _state.update { it.copy(collectingPaymentMethodType = type) }
        analyticsService?.track(
            OnrampAnalyticsEvent.CollectPaymentMethodStarted(type)
        )
    }

    fun onHandleNextActionError(error: Throwable) {
        val mappedError = mapError(Operation.PerformCheckout, error)
        trackError(Operation.PerformCheckout, mappedError)

        clearLaunchedNextAction()
        completeCheckout(OnrampCheckoutResult.Failed(mappedError))
    }

    fun onHandleNextActionCanceled() {
        clearLaunchedNextAction()
        completeCheckout(OnrampCheckoutResult.Canceled())
    }

    /**
     * Starts the checkout flow for a crypto onramp session. The checkout state will be emitted
     * through the state StateFlow. The coordinator should observe the checkoutState and react accordingly.
     *
     * @param onrampSessionId The onramp session identifier.
     */
    suspend fun startCheckout(onrampSessionId: String) {
        if (_state.value.checkoutState?.status?.inProgress == true) return

        clearLaunchedNextAction()
        savePendingCheckout(onrampSessionId)

        _state.update {
            it.copy(checkoutState = CheckoutState(Status.Processing(onrampSessionId)))
        }
        analyticsService?.track(
            OnrampAnalyticsEvent.CheckoutStarted(
                onrampSessionId = onrampSessionId,
                paymentMethodType = _state.value.collectingPaymentMethodType
            )
        )
        performCheckoutInternal(onrampSessionId, isContinuation = false)
    }

    /**
     * Continues the checkout flow after PaymentLauncher completes a next action.
     * Reads the session ID from in-memory state, or falls back to SavedStateHandle
     * if the process was killed and restored.
     */
    suspend fun continueCheckout() {
        val onrampSessionId = resolveOnrampSessionId()
        if (onrampSessionId == null) {
            clearLaunchedNextAction()
            completeCheckout(createAndTrackPaymentFailedCheckoutResult())
            return
        }

        _state.update {
            it.copy(checkoutState = CheckoutState(Status.Processing(onrampSessionId)))
        }
        performCheckoutInternal(onrampSessionId, isContinuation = true)
    }

    /**
     * Resolves the onramp session ID from in-memory state, falling back to
     * SavedStateHandle for process death recovery.
     */
    private fun resolveOnrampSessionId(): String? {
        when (val status = _state.value.checkoutState?.status) {
            is Status.Completed -> return null // Completed sessions should not be continued
            is Status.Processing -> return status.onrampSessionId
            is Status.RequiresNextAction -> return status.onrampSessionId
            null -> {
                val pending = savedStateHandle.get<PendingCheckout>(KEY_PENDING_CHECKOUT) ?: return null
                if (_state.value.cryptoCustomerId == null && pending.cryptoCustomerId != null) {
                    _state.update { it.copy(cryptoCustomerId = pending.cryptoCustomerId) }
                }
                return pending.onrampSessionId
            }
        }
    }

    /**
     * Internal method that performs the actual checkout logic and updates the state accordingly.
     */
    @Suppress("LongMethod")
    private suspend fun performCheckoutInternal(
        onrampSessionId: String,
        isContinuation: Boolean,
    ) {
        val sessionToken = _state.value.sessionToken
        val platformKeyResult = if (_state.value.cryptoCustomerId == null) {
            Result.failure(MissingCryptoCustomerException())
        } else {
            getOrFetchPlatformKey()
        }
        val checkoutStatus = platformKeyResult
            .flatMapCatching { platformApiKey ->
                if (_state.value.sessionToken !== sessionToken) return
                retrievePaymentIntent(
                    onrampSessionId = onrampSessionId,
                    onrampSessionClientSecret = checkoutHandler.getClientSecret(onrampSessionId),
                    platformApiKey = platformApiKey
                ).map { platformApiKey to it }
            }
            .fold(
                onSuccess = { (platformApiKey, paymentIntent) ->
                    if (_state.value.sessionToken !== sessionToken) return
                    // If there is a checkout result, we're done. Otherwise, signal that next action is needed,
                    // which is handled by PaymentLauncher in the presenter.
                    paymentIntent.toCheckoutResult()
                        ?.let { checkoutResult ->
                            analyticsService?.track(
                                OnrampAnalyticsEvent.CheckoutCompleted(
                                    onrampSessionId = onrampSessionId,
                                    paymentMethodType = _state.value.collectingPaymentMethodType,
                                    requiredAction = isContinuation
                                )
                            )
                            Status.Completed(checkoutResult)
                        }
                        ?: Status.RequiresNextAction(
                            platformKey = platformApiKey,
                            onrampSessionId = onrampSessionId,
                            paymentIntent = paymentIntent
                        )
                },
                onFailure = { error ->
                    if (_state.value.sessionToken !== sessionToken) return
                    val mappedError = mapError(Operation.PerformCheckout, error)
                    trackError(Operation.PerformCheckout, mappedError)
                    Status.Completed(OnrampCheckoutResult.Failed(mappedError))
                }
            )

        if (checkoutStatus is Status.Completed) {
            completeCheckout(checkoutStatus.result, sessionToken)
        } else {
            updateForSession(sessionToken) { it.copy(checkoutState = CheckoutState(checkoutStatus)) }
        }
    }

    private fun completeCheckout(result: OnrampCheckoutResult, sessionToken: Any = _state.value.sessionToken) {
        synchronized(_state) {
            if (!updateForSession(sessionToken) { it.copy(checkoutState = CheckoutState(Status.Completed(result))) }) {
                return
            }
            clearPendingCheckout()
            checkoutResultChannel.trySend(result).getOrThrow()
        }
    }

    fun markNextActionLaunched(status: Status.RequiresNextAction): Boolean {
        val deduplicationKey = status.nextActionLaunchDeduplicationKey()
        val previousDeduplicationKey = savedStateHandle.get<String>(KEY_LAUNCHED_NEXT_ACTION)

        return if (previousDeduplicationKey == deduplicationKey) {
            false
        } else {
            savedStateHandle[KEY_LAUNCHED_NEXT_ACTION] = deduplicationKey
            true
        }
    }

    private fun savePendingCheckout(onrampSessionId: String) {
        savedStateHandle[KEY_PENDING_CHECKOUT] = PendingCheckout(
            onrampSessionId = onrampSessionId,
            cryptoCustomerId = _state.value.cryptoCustomerId,
        )
    }

    internal fun clearPendingCheckout() {
        savedStateHandle.remove<PendingCheckout>(KEY_PENDING_CHECKOUT)
    }

    private fun clearLaunchedNextAction() {
        savedStateHandle.remove<String>(KEY_LAUNCHED_NEXT_ACTION)
    }

    /**
     * Performs checkout and retrieves the resulting PaymentIntent.
     *
     * @param onrampSessionId The onramp session identifier.
     * @param onrampSessionClientSecret The onramp session client secret.
     * @param platformApiKey The platform API key.
     * @return The PaymentIntent after checkout.
     */
    private suspend fun retrievePaymentIntent(
        onrampSessionId: String,
        onrampSessionClientSecret: String,
        platformApiKey: String
    ): Result<PaymentIntent> {
        // Get the onramp session to extract the payment_intent_client_secret
        return cryptoApiRepository.getOnrampSession(
            sessionId = onrampSessionId,
            sessionClientSecret = onrampSessionClientSecret
        )
            // Retrieve and return the PaymentIntent using the special publishable key
            .flatMapCatching { onrampSession ->
                cryptoApiRepository.retrievePaymentIntent(
                    clientSecret = onrampSession.paymentIntentClientSecret,
                    publishableKey = platformApiKey
                )
            }
    }

    /**
     * Maps a PaymentIntent status to a CheckoutResult, or returns null if more handling is needed.
     */
    private fun PaymentIntent.toCheckoutResult(): OnrampCheckoutResult? {
        return when (status) {
            StripeIntent.Status.Succeeded, StripeIntent.Status.RequiresCapture -> {
                OnrampCheckoutResult.Completed()
            }
            StripeIntent.Status.Processing -> {
                if (paymentMethod?.type == PaymentMethod.Type.USBankAccount) {
                    OnrampCheckoutResult.Completed()
                } else {
                    createAndTrackPaymentFailedCheckoutResult()
                }
            }
            StripeIntent.Status.RequiresPaymentMethod -> createAndTrackPaymentFailedCheckoutResult()
            StripeIntent.Status.RequiresAction -> null // More handling needed
            else -> createAndTrackPaymentFailedCheckoutResult()
        }
    }

    private fun createAndTrackPaymentFailedCheckoutResult(): OnrampCheckoutResult.Failed {
        val error = mapError(
            operation = Operation.PerformCheckout,
            error = PaymentFailedException(),
        )
        trackError(Operation.PerformCheckout, error)
        return OnrampCheckoutResult.Failed(error)
    }

    private fun Status.RequiresNextAction.nextActionLaunchDeduplicationKey(): String {
        return deduplicationKey(
            onrampSessionId,
            paymentIntent.id ?: paymentIntent.clientSecret,
            paymentIntent.nextActionData?.launchDeduplicationKeyComponent() ?: paymentIntent.nextActionType?.code
        )
    }

    private fun StripeIntent.NextActionData.launchDeduplicationKeyComponent(): String {
        return UUID.nameUUIDFromBytes("${javaClass.name}:$this".toByteArray()).toString()
    }

    private fun deduplicationKey(vararg parts: String?): String {
        return parts.filterNotNull().joinToString("|")
    }

    /**
     * Gets the platform publishable key from state, or fetches it if not available.
     * Returns null if fetch fails or key is null.
     */
    internal suspend fun getOrFetchPlatformKey(): Result<String> = getPlatformKey(_state.value, forceRefresh = false)

    private suspend fun getPlatformKey(state: OnrampState, forceRefresh: Boolean): Result<String> {
        // Wallet collection can run before Link authentication, so this is the one request path
        // that isn't already gated by state that only exists after configure.
        runCatching { apiConfiguration() }.onFailure { return Result.failure(it) }
        val cryptoCustomerId = state.cryptoCustomerId
        val countryHint = state.configurationState?.countryHint
        val merchantPublishableKey = state.configurationState?.publishableKey
        val cachedKey = state.platformKeyCache

        // Check if we have a valid cached key for the current customer
        val cacheMatches = cachedKey?.matches(cryptoCustomerId, countryHint, merchantPublishableKey) == true
        if (!forceRefresh && cachedKey != null && cacheMatches) {
            return Result.success(cachedKey.publishableKey)
        }

        // Fetch platform settings if not available or customer changed
        return cryptoApiRepository.getPlatformSettings(
            cryptoCustomerId = cryptoCustomerId,
            countryHint = countryHint
        )
            .map { it.publishableKey }
            .onSuccess { platformPublishableKey ->
                // Cache the key with the current consumer session
                updateForSession(state.sessionToken) {
                    it.copy(
                        platformKeyCache = PlatformKeyCache(
                            publishableKey = platformPublishableKey,
                            cryptoCustomerId = cryptoCustomerId,
                            countryHint = countryHint,
                            merchantPublishableKey = merchantPublishableKey,
                        )
                    )
                }
            }
    }
}

private const val KEY_GOOGLE_PAY_PLATFORM_KEY = "onramp_google_pay_platform_key"
private const val KEY_PUBLISHABLE_KEY = "onramp_publishable_key"

private const val KEY_PENDING_CHECKOUT = "onramp_pending_checkout"
private const val KEY_LAUNCHED_NEXT_ACTION = "onramp_launched_next_action"

private val PartnerDeclarationType.operation: Operation
    get() = when (this) {
        PartnerDeclarationType.TransactionTerms -> Operation.PresentTermsAndConditionsIfNeeded
        PartnerDeclarationType.TermsOfService -> Operation.PresentTermsOfServiceIfNeeded
    }

private val PartnerDeclarationType.startedEvent: OnrampAnalyticsEvent
    get() = when (this) {
        PartnerDeclarationType.TransactionTerms -> OnrampAnalyticsEvent.TermsAndConditionsStarted
        PartnerDeclarationType.TermsOfService -> OnrampAnalyticsEvent.TermsOfServiceStarted
    }

private val PartnerDeclarationType.completedEvent: OnrampAnalyticsEvent
    get() = when (this) {
        PartnerDeclarationType.TransactionTerms -> OnrampAnalyticsEvent.TermsAndConditionsCompleted
        PartnerDeclarationType.TermsOfService -> OnrampAnalyticsEvent.TermsOfServiceCompleted
    }

@Parcelize
private data class PendingCheckout(
    val onrampSessionId: String,
    val cryptoCustomerId: String?,
) : Parcelable

internal data class OnrampState(
    val configurationState: OnrampConfiguration.State? = null,
    val linkControllerState: LinkController.State? = null,
    val cryptoCustomerId: String? = null,
    val collectingPaymentMethodType: PaymentMethodType? = null,
    val checkoutState: CheckoutState? = null,
    val platformKeyCache: PlatformKeyCache? = null,
    val selectedPaymentSource: SelectedPaymentSource? = null,
    // Invalidates in-flight authorization requests after successful logout.
    val sessionToken: Any = Any(),
)

internal sealed interface SelectedPaymentSource {
    val analyticsValue: String

    data object Link : SelectedPaymentSource {
        override val analyticsValue: String = "link"
    }

    sealed interface Wallet : SelectedPaymentSource {
        val paymentMethodId: String
        val platformPublishableKey: String?
    }

    data class GooglePay(
        override val paymentMethodId: String,
        override val platformPublishableKey: String?,
    ) : Wallet {
        override val analyticsValue: String = "google_pay"
    }

    data class SamsungPay(
        override val paymentMethodId: String,
        override val platformPublishableKey: String,
    ) : Wallet {
        override val analyticsValue: String = "samsung_pay"
    }
}

internal fun LinkController.PaymentMethodType.toDisplayType(): PaymentMethodDisplayData.Type {
    return when (this) {
        LinkController.PaymentMethodType.Card ->
            PaymentMethodDisplayData.Type.Card

        LinkController.PaymentMethodType.BankAccount ->
            PaymentMethodDisplayData.Type.BankAccount

        LinkController.PaymentMethodType.Generic ->
            PaymentMethodDisplayData.Type.Card
    }
}

private class SessionChangedException : IllegalStateException("The Onramp session ended during the operation")
