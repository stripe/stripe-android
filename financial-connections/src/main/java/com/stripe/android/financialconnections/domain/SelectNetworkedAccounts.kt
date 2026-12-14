package com.stripe.android.financialconnections.domain

import com.stripe.android.financialconnections.FinancialConnectionsSheetConfiguration
import com.stripe.android.financialconnections.model.FinancialConnectionsSessionManifest.Pane
import com.stripe.android.financialconnections.model.ShareNetworkedAccountsResponse
import com.stripe.android.financialconnections.repository.FinancialConnectionsAccountsRepository
import com.stripe.android.financialconnections.repository.InstantMicrodepositContentRepository
import com.stripe.android.financialconnections.repository.SuccessContentRepository
import com.stripe.android.financialconnections.ui.TextResource
import javax.inject.Inject

internal class SelectNetworkedAccounts @Inject constructor(
    private val configuration: FinancialConnectionsSheetConfiguration,
    private val successContentRepository: SuccessContentRepository,
    private val instantMicrodepositContentRepository: InstantMicrodepositContentRepository,
    private val repository: FinancialConnectionsAccountsRepository
) {

    suspend operator fun invoke(
        consumerSessionClientSecret: String,
        selectedAccountIds: Set<String>,
        consentAcquired: Boolean?
    ): ShareNetworkedAccountsResponse {
        return repository.postShareNetworkedAccounts(
            clientSecret = configuration.financialConnectionsSessionClientSecret,
            consumerSessionClientSecret = consumerSessionClientSecret,
            selectedAccountIds = selectedAccountIds,
            consentAcquired = consentAcquired
        ).also { response ->
            response.display?.text?.successPane?.let { successPane ->
                successContentRepository.set(
                    heading = TextResource.Text(successPane.caption),
                    message = TextResource.Text(successPane.subCaption)
                )
            }
            if (response.nextPane == Pane.MANUAL_ENTRY_SENDING_MICRODEPOSIT_PANE) {
                instantMicrodepositContentRepository.start(
                    entryPane = Pane.LINK_ACCOUNT_PICKER,
                    text = response.display?.instantMicrodepositText(),
                )
            }
        }
    }
}
