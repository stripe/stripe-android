package com.stripe.android.financialconnections.domain

import com.stripe.android.financialconnections.FinancialConnectionsSheetConfiguration
import com.stripe.android.financialconnections.model.ClientUpdateResponse
import com.stripe.android.financialconnections.repository.FinancialConnectionsAccountsRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import javax.inject.Inject
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds

/**
 * Polls the delivery status of the instant (RTP) microdeposits sent to the attached bank account.
 *
 * Each poll result is emitted, including failed requests, so callers can consume the server-driven content
 * returned on every response. Polling stops once the backend reports a delivery failure
 * (signaled by the presence of the failed pane content), or after [MAX_ATTEMPTS] attempts.
 */
internal class PollMicrodepositStatus(
    private val repository: FinancialConnectionsAccountsRepository,
    private val configuration: FinancialConnectionsSheetConfiguration,
    private val pollInterval: Duration,
) {

    @Inject
    constructor(
        repository: FinancialConnectionsAccountsRepository,
        configuration: FinancialConnectionsSheetConfiguration,
    ) : this(
        repository = repository,
        configuration = configuration,
        pollInterval = POLL_INTERVAL,
    )

    @Suppress("TooGenericExceptionCaught")
    operator fun invoke(): Flow<Result<ClientUpdateResponse>> = flow {
        repeat(MAX_ATTEMPTS) { attempt ->
            if (attempt > 0) {
                delay(pollInterval)
            }

            val result = try {
                Result.success(
                    repository.getMicrodepositStatus(
                        clientSecret = configuration.financialConnectionsSessionClientSecret,
                    )
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                // Polling failures are reported to the caller rather than ending polling (or crashing).
                Result.failure(e)
            }

            emit(result)

            if (result.getOrNull()?.isDeliveryFailure() == true) {
                return@flow
            }
        }
    }

    internal companion object {
        const val MAX_ATTEMPTS = 60
        val POLL_INTERVAL = 10.seconds
    }
}

internal fun ClientUpdateResponse.isDeliveryFailure(): Boolean {
    return text?.manualEntryFailedPane != null
}
