package com.stripe.android.payments

import android.content.Context
import com.stripe.android.PaymentController
import com.stripe.android.PaymentIntentResult
import com.stripe.android.SetupIntentResult
import com.stripe.android.StripeIntentResult
import com.stripe.android.StripeIntentResult.Outcome.Companion.CANCELED
import com.stripe.android.StripeIntentResult.Outcome.Companion.SUCCEEDED
import com.stripe.android.core.ApiConfiguration
import com.stripe.android.core.Logger
import com.stripe.android.core.exception.APIConnectionException
import com.stripe.android.core.injection.IOContext
import com.stripe.android.core.networking.ApiRequest
import com.stripe.android.core.networking.withRequestCredentials
import com.stripe.android.model.PaymentIntent
import com.stripe.android.model.PaymentMethod
import com.stripe.android.model.SetupIntent
import com.stripe.android.model.StripeIntent
import com.stripe.android.model.shouldRefresh
import com.stripe.android.networking.StripeRepository
import com.stripe.android.polling.PollingAnalyticsEventReporter
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import javax.inject.Inject
import javax.inject.Provider
import javax.inject.Singleton
import kotlin.coroutines.CoroutineContext

/**
 * Class responsible for processing the result of a [PaymentController] confirm operation.
 */
internal sealed class PaymentFlowResultProcessor<T : StripeIntent, out S : StripeIntentResult<T>>(
    context: Context,
    private val apiConfigProvider: Provider<ApiConfiguration.State>,
    protected val stripeRepository: StripeRepository,
    private val logger: Logger,
    private val workContext: CoroutineContext,
    private val pollingAnalyticsEventReporter: PollingAnalyticsEventReporter,
    private val clock: Clock,
) {
    private val failureMessageFactory = PaymentFlowFailureMessageFactory(context)

    suspend fun processResult(
        unvalidatedResult: PaymentFlowResult.Unvalidated
    ): Result<S> = withContext(workContext) {
        val result = runCatching { unvalidatedResult.validate() }.getOrElse {
            return@withContext Result.failure(it)
        }

        val apiConfiguration = apiConfigProvider.get()
        val requestOptions = apiConfiguration.withRequestCredentials(
            apiKey = apiConfiguration.publishableKey,
            stripeAccount = result.stripeAccountId,
            idempotencyKey = null,
        )

        val requestId = unvalidatedResult.exception?.requestId

        val (initialRetrieveIntentStartTime, initialResult) = retrieveInitialStripeIntent(
            clientSecret = result.clientSecret,
            requestOptions = requestOptions,
        )

        initialResult.mapCatching { stripeIntent ->
            when {
                stripeIntent.status == StripeIntent.Status.Succeeded ||
                    stripeIntent.status == StripeIntent.Status.RequiresCapture ||
                    isOrchestrationPayment(stripeIntent, result) -> {
                    createStripeIntentResult(
                        stripeIntent,
                        SUCCEEDED,
                        failureMessageFactory.create(
                            intent = stripeIntent,
                            requestId = requestId,
                            outcome = result.flowOutcome
                        )
                    )
                }
                shouldRefreshOrPollIntent(
                    stripeIntent = stripeIntent,
                    flowOutcome = result.flowOutcome,
                    canCancelSource = result.canCancelSource
                ) -> {
                    val intent = if (shouldCallRefreshIntent(stripeIntent)) {
                        refreshStripeIntent(
                            clientSecret = result.clientSecret,
                            requestOptions = requestOptions,
                            expandFields = EXPAND_PAYMENT_METHOD
                        ).getOrThrow()
                    } else {
                        pollStripeIntentUntilTerminalState(
                            originalIntent = stripeIntent,
                            clientSecret = result.clientSecret,
                            requestOptions = requestOptions,
                            initialRetrieveIntentStartTime = initialRetrieveIntentStartTime
                        ).getOrThrow()
                    }

                    val flowOutcome = determineFlowOutcome(intent, result.flowOutcome)
                    createStripeIntentResult(
                        intent,
                        flowOutcome,
                        failureMessageFactory.create(
                            intent = intent,
                            requestId = requestId,
                            outcome = result.flowOutcome
                        )
                    )
                }
                shouldCancelIntentSource(stripeIntent, result.canCancelSource) -> {
                    val sourceId = result.sourceId.orEmpty()
                    logger.debug(
                        "Canceling source '$sourceId' for '${stripeIntent.javaClass.simpleName}'"
                    )

                    // When the NextActionData is Use3DS2 and has non-null threeDs2IntentId and
                    // publishableKey, they should be used when calling `source_cancel`
                    val threeDS2Data =
                        stripeIntent.nextActionData as? StripeIntent.NextActionData.SdkData.Use3DS2

                    val intent = cancelStripeIntentSource(
                        stripeIntentId = threeDS2Data?.threeDS2IntentId ?: stripeIntent.id.orEmpty(),
                        requestOptions = threeDS2Data?.publishableKey?.let {
                            apiConfiguration.withRequestCredentials(it, null, null)
                        } ?: requestOptions,
                        sourceId = sourceId
                    ).getOrThrow()

                    createStripeIntentResult(
                        intent,
                        result.flowOutcome,
                        failureMessageFactory.create(
                            intent = intent,
                            requestId = requestId,
                            outcome = result.flowOutcome
                        )
                    )
                }
                else -> {
                    createStripeIntentResult(
                        stripeIntent,
                        result.flowOutcome,
                        failureMessageFactory.create(
                            intent = stripeIntent,
                            requestId = requestId,
                            outcome = result.flowOutcome
                        )
                    )
                }
            }
        }
    }

    private fun isOrchestrationPayment(
        stripeIntent: StripeIntent,
        result: PaymentFlowResult.Validated
    ): Boolean = stripeIntent.status == StripeIntent.Status.Processing &&
        stripeIntent.paymentMethod?.type == PaymentMethod.Type.Card &&
        result.flowOutcome != CANCELED

    private fun shouldCancelIntentSource(
        stripeIntent: StripeIntent,
        shouldCancelSource: Boolean
    ): Boolean {
        // It is very important to check `requiresAction()` because we can't always tell what
        // action the customer took during payment authentication (e.g. when using Custom Tabs).
        // We don't want to cancel if required actions have been resolved and the payment is ready
        // for capture.
        return shouldCancelSource && stripeIntent.requiresAction()
    }

    private fun shouldRefreshOrPollIntent(
        stripeIntent: StripeIntent,
        @StripeIntentResult.Outcome flowOutcome: Int,
        canCancelSource: Boolean
    ): Boolean {
        // An explicit WebView dismissal must cancel the source instead of polling. Unlike Custom
        // Tabs, the in-app WebView can distinguish user cancellation from an ambiguous return.
        if (flowOutcome == CANCELED && shouldCancelIntentSource(stripeIntent, canCancelSource)) {
            return false
        }

        // For some payment methods, after user confirmation(resulting in flowOutCome == SUCCEEDED),
        // there is a delay when Stripe backend transfers its state out of "requires_action".
        // For a PaymentIntent with such payment method, we will need to poll the refresh endpoint
        // until the PaymentIntent reaches a deterministic state.
        val succeededMaybeRefresh = flowOutcome == SUCCEEDED && stripeIntent.shouldRefresh()

        // For 3DS flow, if the transaction is still unexpectedly processing, refresh the
        // PaymentIntent. This could happen if, for example, a payment is approved in a WebView,
        // user closes the sheet, and the approval races with this fetch
        val cancelledMaybeRefresh = flowOutcome == CANCELED &&
            stripeIntent.status == StripeIntent.Status.Processing &&
            stripeIntent.paymentMethod?.type == PaymentMethod.Type.Card

        // For similar reasons, the transaction could be unexpectedly stuck in `requires_action` for
        // a UseStripeSDK next_action. If so, refresh the PaymentIntent.
        val actionNotProcessedMaybeRefresh = flowOutcome == CANCELED &&
            stripeIntent.status == StripeIntent.Status.RequiresAction &&
            stripeIntent.paymentMethod?.type == PaymentMethod.Type.Card &&
            stripeIntent.nextActionType == StripeIntent.NextActionType.UseStripeSdk

        // For some payment method types, the intent status can still be `requires_action` by the time the user
        // gets back to the merchant app. We poll until it's succeeded.
        val shouldRefresh = stripeIntent.requiresAction() &&
            stripeIntent.paymentMethod?.type?.afterRedirectAction?.shouldRefreshOrRetrieve == true

        return succeededMaybeRefresh || cancelledMaybeRefresh || actionNotProcessedMaybeRefresh || shouldRefresh
    }

    private fun determineFlowOutcome(intent: StripeIntent, originalFlowOutcome: Int): Int {
        return when (intent.status) {
            StripeIntent.Status.Succeeded,
            StripeIntent.Status.RequiresCapture -> SUCCEEDED
            else -> originalFlowOutcome
        }
    }

    /**
     * https://livegrep.corp.stripe.com/view/stripe-internal/pay-server/lib/payment_flows/private/commands/refresh_payment_intent.rb#L23
     * The refresh endpoint will safely send the intent data if it isn't in requires_action,
     * but if it is in requires_action it will try to refresh and fail as refresh is only
     * implemented on wechat_pay and upi
     */
    private fun shouldCallRefreshIntent(stripeIntent: StripeIntent): Boolean {
        return stripeIntent.paymentMethod?.type?.afterRedirectAction is PaymentMethod.AfterRedirectAction.Refresh
    }

    /**
     * The connection can take a few seconds to come back when the customer returns from a browser or a bank app. The
     * payment may have succeeded by then, so retry connection errors for a short time before reporting a failure.
     *
     * The retry period doesn't use [clock], because the device can correct its time when it reconnects.
     *
     * @return the time in milliseconds that the last request was made, and its result.
     */
    private suspend fun retrieveInitialStripeIntent(
        clientSecret: String,
        requestOptions: ApiRequest.Options,
    ): Pair<Long, Result<T>> = coroutineScope {
        val retryPeriod = launch { delay(CONNECTION_ERROR_RETRY_DURATION) }

        var startTime = clock.currentTimeMillis()
        var result = retrieveStripeIntent(clientSecret, requestOptions, EXPAND_PAYMENT_METHOD)

        while (result.exceptionOrNull() is APIConnectionException && retryPeriod.isActive) {
            delay(POLLING_DELAY)
            startTime = clock.currentTimeMillis()
            result = retrieveStripeIntent(clientSecret, requestOptions, EXPAND_PAYMENT_METHOD)
        }

        retryPeriod.cancel()
        startTime to result
    }

    protected abstract suspend fun retrieveStripeIntent(
        clientSecret: String,
        requestOptions: ApiRequest.Options,
        expandFields: List<String>
    ): Result<T>

    protected abstract suspend fun refreshStripeIntent(
        clientSecret: String,
        requestOptions: ApiRequest.Options,
        expandFields: List<String>
    ): Result<T>

    /**
     * Keeps polling retrieve endpoint for this [StripeIntent] until its status is no longer
     * "requires_action".
     *
     * @param clientSecret for the intent
     * @param requestOptions options for [ApiRequest]
     * @param initialRetrieveIntentStartTime time in milliseconds that the initial retrieveStripeIntent call was made.
     *
     * @return a [StripeIntent] object with a deterministic state.
     */
    private suspend fun pollStripeIntentUntilTerminalState(
        originalIntent: StripeIntent,
        clientSecret: String,
        requestOptions: ApiRequest.Options,
        initialRetrieveIntentStartTime: Long
    ): Result<T> {
        var timeOfLastRequest = initialRetrieveIntentStartTime
        var stripeIntentResult: Result<T>? = null
        var lastObservedStatus: StripeIntent.Status? = null

        suspend fun retrieveAndTrackStatus(): Result<T> {
            val result = retrieveStripeIntent(clientSecret, requestOptions, EXPAND_PAYMENT_METHOD)
            lastObservedStatus = result.getOrNull()?.status ?: lastObservedStatus
            return result
        }

        val timeRemaining = getPollingDurationForPaymentMethod(originalIntent) -
            (clock.currentTimeMillis() - initialRetrieveIntentStartTime)

        withTimeoutOrNull(timeRemaining) {
            stripeIntentResult = retrieveAndTrackStatus()
            while (shouldRetry(stripeIntentResult)) {
                // We want to delay a maximum of 1s between requests, including the time the request took.
                // e.g. if the previous request took 250ms, the delay will be 750ms
                delay(POLLING_DELAY - (clock.currentTimeMillis() - timeOfLastRequest))
                timeOfLastRequest = clock.currentTimeMillis()
                stripeIntentResult = retrieveAndTrackStatus()
            }
        }

        // Retrieve final time if intent not in terminal state OR result is null which is possible if the initial
        // request took longer than the polling duration for the payment method. Ensures we always call retrieve
        // at least once after the polling duration
        if (shouldRetry(stripeIntentResult) || stripeIntentResult == null) {
            stripeIntentResult = retrieveAndTrackStatus()

            if (shouldRetry(stripeIntentResult)) {
                pollingAnalyticsEventReporter.onPollingTimedOut(
                    paymentMethodType = originalIntent.paymentMethod?.type?.code ?: "unknown",
                    lastKnownStatus = lastObservedStatus?.name,
                    timeLimitSeconds = getPollingDurationForPaymentMethod(originalIntent) / 1000,
                )
            }
        }

        return stripeIntentResult as Result<T>
    }

    private fun getPollingDurationForPaymentMethod(stripeIntent: StripeIntent): Long {
        return stripeIntent.paymentMethod?.type?.afterRedirectAction?.pollingDuration ?: MAX_POLLING_DURATION
    }

    /**
     * Cancels the source of this intent so that the payment method attached to it is cleared,
     * transferring the intent's status from requires_action to requires_payment_method.
     */
    protected abstract suspend fun cancelStripeIntentSource(
        stripeIntentId: String,
        requestOptions: ApiRequest.Options,
        sourceId: String
    ): Result<T>

    protected abstract fun createStripeIntentResult(
        stripeIntent: T,
        @StripeIntentResult.Outcome outcomeFromFlow: Int,
        failureMessage: String?
    ): S

    private fun shouldRetry(stripeIntentResult: Result<StripeIntent>?): Boolean {
        val stripeIntent = stripeIntentResult?.getOrNull() ?: return true
        val requiresAction = stripeIntent.requiresAction()
        val isCardPaymentProcessing = stripeIntent.status == StripeIntent.Status.Processing &&
            stripeIntent.paymentMethod?.type == PaymentMethod.Type.Card
        return requiresAction || isCardPaymentProcessing
    }

    internal companion object {
        val EXPAND_PAYMENT_METHOD = listOf("payment_method")
        const val MAX_POLLING_DURATION = 15000L
        const val REDUCED_POLLING_DURATION = 5000L
        const val POLLING_DELAY = 1000L
        const val CONNECTION_ERROR_RETRY_DURATION = 10000L
    }
}

/**
 * Processes the result of a [PaymentIntent] confirmation.
 */
@Singleton
internal class PaymentIntentFlowResultProcessor @Inject constructor(
    context: Context,
    apiConfigProvider: Provider<ApiConfiguration.State>,
    stripeRepository: StripeRepository,
    logger: Logger,
    @IOContext workContext: CoroutineContext,
    pollingAnalyticsEventReporter: PollingAnalyticsEventReporter,
    clock: Clock,
) : PaymentFlowResultProcessor<PaymentIntent, PaymentIntentResult>(
    context,
    apiConfigProvider,
    stripeRepository,
    logger,
    workContext,
    pollingAnalyticsEventReporter,
    clock,
) {
    override suspend fun retrieveStripeIntent(
        clientSecret: String,
        requestOptions: ApiRequest.Options,
        expandFields: List<String>
    ): Result<PaymentIntent> {
        return stripeRepository.retrievePaymentIntent(
            clientSecret,
            requestOptions,
            expandFields,
        )
    }

    override suspend fun refreshStripeIntent(
        clientSecret: String,
        requestOptions: ApiRequest.Options,
        expandFields: List<String>
    ): Result<PaymentIntent> {
        return stripeRepository.refreshPaymentIntent(
            clientSecret,
            requestOptions,
        )
    }

    override suspend fun cancelStripeIntentSource(
        stripeIntentId: String,
        requestOptions: ApiRequest.Options,
        sourceId: String
    ): Result<PaymentIntent> {
        return stripeRepository.cancelPaymentIntentSource(
            paymentIntentId = stripeIntentId,
            sourceId = sourceId,
            options = requestOptions,
        )
    }

    override fun createStripeIntentResult(
        stripeIntent: PaymentIntent,
        outcomeFromFlow: Int,
        failureMessage: String?
    ): PaymentIntentResult =
        PaymentIntentResult(
            stripeIntent,
            outcomeFromFlow,
            failureMessage
        )
}

/**
 * Processes the result of a [SetupIntent] confirmation.
 */
@Singleton
internal class SetupIntentFlowResultProcessor @Inject constructor(
    context: Context,
    apiConfigProvider: Provider<ApiConfiguration.State>,
    stripeRepository: StripeRepository,
    logger: Logger,
    @IOContext workContext: CoroutineContext,
    pollingAnalyticsEventReporter: PollingAnalyticsEventReporter,
    clock: Clock,
) : PaymentFlowResultProcessor<SetupIntent, SetupIntentResult>(
    context,
    apiConfigProvider,
    stripeRepository,
    logger,
    workContext,
    pollingAnalyticsEventReporter,
    clock,
) {
    override suspend fun retrieveStripeIntent(
        clientSecret: String,
        requestOptions: ApiRequest.Options,
        expandFields: List<String>
    ): Result<SetupIntent> {
        return stripeRepository.retrieveSetupIntent(
            clientSecret,
            requestOptions,
            expandFields
        )
    }

    override suspend fun refreshStripeIntent(
        clientSecret: String,
        requestOptions: ApiRequest.Options,
        expandFields: List<String>
    ): Result<SetupIntent> {
        return stripeRepository.refreshSetupIntent(
            clientSecret,
            requestOptions,
        )
    }

    override suspend fun cancelStripeIntentSource(
        stripeIntentId: String,
        requestOptions: ApiRequest.Options,
        sourceId: String
    ): Result<SetupIntent> {
        return stripeRepository.cancelSetupIntentSource(
            setupIntentId = stripeIntentId,
            sourceId = sourceId,
            options = requestOptions,
        )
    }

    override fun createStripeIntentResult(
        stripeIntent: SetupIntent,
        outcomeFromFlow: Int,
        failureMessage: String?
    ): SetupIntentResult =
        SetupIntentResult(
            stripeIntent,
            outcomeFromFlow,
            failureMessage
        )
}
