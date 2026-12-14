package com.stripe.android.financialconnections.networking

import app.cash.turbine.Turbine
import com.stripe.android.financialconnections.model.ClientUpdateResponse

/**
 * Fake accounts repository for the instant microdeposit verification endpoints.
 */
internal class FakeInstantMicrodepositAccountsRepository(
    var microdepositStatusResults: MutableList<Result<ClientUpdateResponse>> = mutableListOf(),
    var verifyMicrodepositResult: Result<ClientUpdateResponse>? = null,
    var detachPaymentAccountResult: Result<ClientUpdateResponse>? = null,
) : AbsFinancialConnectionsAccountsRepository() {

    val microdepositStatusCalls = Turbine<MicrodepositStatusCall>()
    val verifyMicrodepositCalls = Turbine<VerifyMicrodepositCall>()
    val detachPaymentAccountCalls = Turbine<DetachPaymentAccountCall>()

    override suspend fun getMicrodepositStatus(clientSecret: String): ClientUpdateResponse {
        microdepositStatusCalls.add(MicrodepositStatusCall(clientSecret))
        val result = microdepositStatusResults.removeFirstOrNull()
            ?: error("No microdeposit status result configured")
        return result.getOrThrow()
    }

    override suspend fun postVerifyMicrodeposit(
        clientSecret: String,
        amounts: List<Int>,
    ): ClientUpdateResponse {
        verifyMicrodepositCalls.add(VerifyMicrodepositCall(clientSecret, amounts))
        return requireNotNull(verifyMicrodepositResult) { "No verify result configured" }.getOrThrow()
    }

    override suspend fun postDetachPaymentAccount(clientSecret: String): ClientUpdateResponse {
        detachPaymentAccountCalls.add(DetachPaymentAccountCall(clientSecret))
        return requireNotNull(detachPaymentAccountResult) { "No detach result configured" }.getOrThrow()
    }

    fun ensureAllEventsConsumed() {
        microdepositStatusCalls.ensureAllEventsConsumed()
        verifyMicrodepositCalls.ensureAllEventsConsumed()
        detachPaymentAccountCalls.ensureAllEventsConsumed()
    }

    data class MicrodepositStatusCall(val clientSecret: String)
    data class VerifyMicrodepositCall(val clientSecret: String, val amounts: List<Int>)
    data class DetachPaymentAccountCall(val clientSecret: String)
}
