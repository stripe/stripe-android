package com.stripe.android.payments.bankaccount.ui

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.createSavedStateHandle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.CreationExtras
import com.stripe.android.core.ApiConfiguration
import com.stripe.android.core.Logger
import com.stripe.android.core.utils.requireApplication
import com.stripe.android.financialconnections.ElementsSessionContext
import com.stripe.android.financialconnections.FinancialConnectionsSheetResult
import com.stripe.android.financialconnections.launcher.FinancialConnectionsSheetInstantDebitsResult
import com.stripe.android.financialconnections.model.FinancialConnectionsSession
import com.stripe.android.model.PaymentMethod
import com.stripe.android.model.StripeIntent
import com.stripe.android.model.VerificationMethodParam
import com.stripe.android.model.parsers.PaymentMethodJsonParser
import com.stripe.android.payments.bankaccount.CollectBankAccountConfiguration
import com.stripe.android.payments.bankaccount.CollectBankAccountConfiguration.InstantDebits
import com.stripe.android.payments.bankaccount.CollectBankAccountConfiguration.USBankAccount
import com.stripe.android.payments.bankaccount.CollectBankAccountConfiguration.USBankAccountInternal
import com.stripe.android.payments.bankaccount.di.DaggerCollectBankAccountComponent
import com.stripe.android.payments.bankaccount.domain.AttachFinancialConnectionsSession
import com.stripe.android.payments.bankaccount.domain.CreateFinancialConnectionsSession
import com.stripe.android.payments.bankaccount.domain.RetrieveStripeIntent
import com.stripe.android.payments.bankaccount.navigation.CollectBankAccountContract
import com.stripe.android.payments.bankaccount.navigation.CollectBankAccountResponseInternal
import com.stripe.android.payments.bankaccount.navigation.CollectBankAccountResponseInternal.InstantDebitsData
import com.stripe.android.payments.bankaccount.navigation.CollectBankAccountResponseInternal.USBankAccountData
import com.stripe.android.payments.bankaccount.navigation.CollectBankAccountResultInternal
import com.stripe.android.payments.bankaccount.navigation.CollectBankAccountResultInternal.Cancelled
import com.stripe.android.payments.bankaccount.navigation.CollectBankAccountResultInternal.Completed
import com.stripe.android.payments.bankaccount.navigation.CollectBankAccountResultInternal.Failed
import com.stripe.android.payments.bankaccount.ui.CollectBankAccountViewEffect.OpenConnectionsFlow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.launch
import org.json.JSONObject
import javax.inject.Inject

@Suppress("ConstructorParameterNaming", "LongParameterList")
internal class CollectBankAccountViewModel @Inject constructor(
    // bound instances
    private val args: CollectBankAccountContract.Args,
    private val _viewEffect: MutableSharedFlow<CollectBankAccountViewEffect>,
    // injected instances
    private val apiConfiguration: ApiConfiguration.State,
    private val createFinancialConnectionsSession: CreateFinancialConnectionsSession,
    private val attachFinancialConnectionsSession: AttachFinancialConnectionsSession,
    private val retrieveStripeIntent: RetrieveStripeIntent,
    private val savedStateHandle: SavedStateHandle,
    private val logger: Logger
) : ViewModel() {

    private var hasLaunched: Boolean
        get() = savedStateHandle.get<Boolean>(KEY_HAS_LAUNCHED) == true
        set(value) = savedStateHandle.set(KEY_HAS_LAUNCHED, value)

    val viewEffect: SharedFlow<CollectBankAccountViewEffect> = _viewEffect

    init {
        if (hasLaunched.not()) {
            viewModelScope.launch {
                createFinancialConnectionsSession()
            }
        }
    }

    private suspend fun createFinancialConnectionsSession() {
        when (args) {
            is CollectBankAccountContract.Args.ForDeferredPaymentIntent -> {
                val elementsSessionContext = args.configuration.retrieveElementsSessionContext()
                createFinancialConnectionsSession.forDeferredIntent(
                    apiConfiguration = apiConfiguration,
                    hostedSurface = args.hostedSurface,
                    elementsSessionId = args.elementsSessionId,
                    customerId = args.customerId,
                    onBehalfOf = args.onBehalfOf,
                    linkMode = elementsSessionContext?.linkMode,
                    verificationMethod = args.configuration.retrieveDeferredVerificationMethod(),
                    amount = args.amount,
                    currency = args.currency,
                    product = args.product,
                )
            }

            is CollectBankAccountContract.Args.ForDeferredSetupIntent -> {
                val elementsSessionContext = args.configuration.retrieveElementsSessionContext()
                createFinancialConnectionsSession.forDeferredIntent(
                    apiConfiguration = apiConfiguration,
                    hostedSurface = args.hostedSurface,
                    elementsSessionId = args.elementsSessionId,
                    customerId = args.customerId,
                    onBehalfOf = args.onBehalfOf,
                    linkMode = elementsSessionContext?.linkMode,
                    verificationMethod = args.configuration.retrieveDeferredVerificationMethod(),
                    amount = null,
                    currency = null,
                    product = args.product,
                )
            }

            is CollectBankAccountContract.Args.ForPaymentIntent ->
                createFinancialConnectionsSession.forPaymentIntent(
                    apiConfiguration = apiConfiguration,
                    hostedSurface = args.hostedSurface,
                    clientSecret = args.clientSecret,
                    configuration = args.configuration
                )

            is CollectBankAccountContract.Args.ForSetupIntent ->
                createFinancialConnectionsSession.forSetupIntent(
                    apiConfiguration = apiConfiguration,
                    hostedSurface = args.hostedSurface,
                    clientSecret = args.clientSecret,
                    configuration = args.configuration
                )
        }
            .mapCatching { requireNotNull(it.clientSecret) }
            .onSuccess { financialConnectionsSessionSecret: String ->
                logger.debug("Bank account session created! $financialConnectionsSessionSecret.")
                hasLaunched = true

                val elementsSessionContext = args.configuration.retrieveElementsSessionContext()
                _viewEffect.emit(
                    OpenConnectionsFlow(
                        financialConnectionsSessionSecret = financialConnectionsSessionSecret,
                        apiConfiguration = apiConfiguration,
                        elementsSessionContext = elementsSessionContext,
                        preCollectedConsent = args.preCollectedConsent.takeIf {
                            args.hostedSurface == null && args.configuration !is InstantDebits
                        },
                        themeMode = args.themeMode,
                    )
                )
            }
            .onFailure { finishWithError(it) }
    }

    fun onConnectionsForACHResult(result: FinancialConnectionsSheetResult) {
        hasLaunched = false
        viewModelScope.launch {
            when (result) {
                is FinancialConnectionsSheetResult.Canceled -> finishWithResult(Cancelled)

                is FinancialConnectionsSheetResult.Failed -> finishWithError(result.error)

                is FinancialConnectionsSheetResult.Completed -> when {
                    args.attachToIntent -> attachSessionToIntent(result.financialConnectionsSession)
                    else -> finishWithSession(result.financialConnectionsSession)
                }
            }
        }
    }

    fun onConnectionsForInstantDebitsResult(result: FinancialConnectionsSheetInstantDebitsResult) {
        hasLaunched = false
        viewModelScope.launch {
            when (result) {
                is FinancialConnectionsSheetInstantDebitsResult.Canceled -> {
                    finishWithResult(Cancelled)
                }
                is FinancialConnectionsSheetInstantDebitsResult.Failed -> {
                    finishWithError(result.error)
                }
                is FinancialConnectionsSheetInstantDebitsResult.Completed -> {
                    finishWithPaymentMethodId(result)
                }
            }
        }
    }

    private suspend fun finishWithResult(result: CollectBankAccountResultInternal) {
        _viewEffect.emit(CollectBankAccountViewEffect.FinishWithResult(result))
    }

    private fun finishWithSession(
        financialConnectionsSession: FinancialConnectionsSession
    ) {
        finishWithRefreshedIntent { intent ->
            CollectBankAccountResponseInternal(
                intent = intent,
                usBankAccountData = USBankAccountData(
                    financialConnectionsSession
                ),
                instantDebitsData = null,
            )
        }
    }

    private fun finishWithPaymentMethodId(
        result: FinancialConnectionsSheetInstantDebitsResult.Completed,
    ) {
        finishWithRefreshedIntent { intent ->
            val paymentMethod = result.encodedPaymentMethod.parsePaymentMethod()

            CollectBankAccountResponseInternal(
                intent = intent,
                usBankAccountData = null,
                instantDebitsData = paymentMethod?.let {
                    InstantDebitsData(
                        paymentMethod = it,
                        last4 = result.last4,
                        bankName = result.bankName,
                        eligibleForIncentive = result.eligibleForIncentive,
                    )
                },
            )
        }
    }

    private fun String.parsePaymentMethod(): PaymentMethod? = try {
        val json = JSONObject(this)
        val paymentMethod = PaymentMethodJsonParser().parse(json)
        paymentMethod
    } catch (e: Exception) {
        logger.error("Failed to parse PaymentMethod", e)
        null
    }

    private fun finishWithRefreshedIntent(
        action: (StripeIntent?) -> CollectBankAccountResponseInternal,
    ) {
        viewModelScope.launch {
            val clientSecret = args.clientSecret

            val retrieveIntentResult = if (clientSecret == null) {
                // client secret is null for deferred intents.
                Result.success(null)
            } else {
                retrieveStripeIntent(
                    apiConfiguration,
                    clientSecret
                )
            }

            retrieveIntentResult.onFailure {
                finishWithError(it)
            }.onSuccess { intent ->
                val response = action(intent)
                finishWithResult(Completed(response))
            }
        }
    }

    private fun attachSessionToIntent(financialConnectionsSession: FinancialConnectionsSession) {
        viewModelScope.launch {
            when (args) {
                is CollectBankAccountContract.Args.ForDeferredPaymentIntent,
                is CollectBankAccountContract.Args.ForDeferredSetupIntent ->
                    error("Attach requires client secret")

                is CollectBankAccountContract.Args.ForPaymentIntent ->
                    attachFinancialConnectionsSession.forPaymentIntent(
                        apiConfiguration = apiConfiguration,
                        clientSecret = args.clientSecret,
                        linkedAccountSessionId = financialConnectionsSession.id
                    )

                is CollectBankAccountContract.Args.ForSetupIntent ->
                    attachFinancialConnectionsSession.forSetupIntent(
                        apiConfiguration = apiConfiguration,
                        clientSecret = args.clientSecret,
                        linkedAccountSessionId = financialConnectionsSession.id
                    )
            }
                .mapCatching { stripeIntent ->
                    Completed(
                        CollectBankAccountResponseInternal(
                            intent = stripeIntent,
                            usBankAccountData = USBankAccountData(financialConnectionsSession),
                            instantDebitsData = null
                        )
                    )
                }
                .onSuccess { result: Completed ->
                    logger.debug("Bank account session attached to intent!!")
                    finishWithResult(result)
                }
                .onFailure { finishWithError(it) }
        }
    }

    private suspend fun finishWithError(throwable: Throwable) {
        logger.error("Error", Exception(throwable))
        finishWithResult(Failed(throwable))
    }

    class Factory(
        private val argsSupplier: () -> CollectBankAccountContract.Args,
    ) : ViewModelProvider.Factory {

        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>, extras: CreationExtras): T {
            val application = extras.requireApplication()
            val savedStateHandle = extras.createSavedStateHandle()

            return DaggerCollectBankAccountComponent.factory()
                .create(
                    application = application,
                    viewEffect = MutableSharedFlow(),
                    savedStateHandle = savedStateHandle,
                    configuration = argsSupplier(),
                )
                .viewModel as T
        }
    }

    companion object {
        private const val KEY_HAS_LAUNCHED = "key_has_launched"
    }
}

private fun CollectBankAccountConfiguration.retrieveElementsSessionContext(): ElementsSessionContext? {
    return when (this) {
        is InstantDebits -> elementsSessionContext
        is USBankAccountInternal -> elementsSessionContext
        is USBankAccount -> null
    }
}

/**
 * The verification method to send when creating a Financial Connections session for a deferred
 * intent. The US bank account configuration's value is forwarded unchanged, including null, which
 * leaves the choice to the server. The other configurations send automatic.
 */
private fun CollectBankAccountConfiguration.retrieveDeferredVerificationMethod(): VerificationMethodParam? {
    return when (this) {
        is USBankAccountInternal -> verificationMethod
        is InstantDebits,
        is USBankAccount -> VerificationMethodParam.Automatic
    }
}
