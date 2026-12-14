package com.stripe.android.financialconnections.domain

import com.stripe.android.financialconnections.FinancialConnectionsSheetConfiguration
import com.stripe.android.financialconnections.model.ClientUpdateResponse
import com.stripe.android.financialconnections.repository.FinancialConnectionsAccountsRepository
import javax.inject.Inject

internal class DetachPaymentAccount @Inject constructor(
    private val repository: FinancialConnectionsAccountsRepository,
    private val configuration: FinancialConnectionsSheetConfiguration,
) {

    suspend operator fun invoke(): ClientUpdateResponse {
        return repository.postDetachPaymentAccount(
            clientSecret = configuration.financialConnectionsSessionClientSecret,
        )
    }
}
