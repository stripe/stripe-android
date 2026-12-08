package com.stripe.android.financialconnections.domain

import com.stripe.android.financialconnections.FinancialConnectionsSheetConfiguration
import com.stripe.android.financialconnections.model.ClientUpdateResponse
import com.stripe.android.financialconnections.repository.FinancialConnectionsAccountsRepository
import javax.inject.Inject

internal class VerifyMicrodeposit @Inject constructor(
    private val repository: FinancialConnectionsAccountsRepository,
    private val configuration: FinancialConnectionsSheetConfiguration,
) {

    /**
     * @param amounts the two microdeposit amounts, in cents.
     */
    suspend operator fun invoke(amounts: List<Int>): ClientUpdateResponse {
        return repository.postVerifyMicrodeposit(
            clientSecret = configuration.financialConnectionsSessionClientSecret,
            amounts = amounts,
        )
    }
}
