package com.stripe.android.financialconnections.model

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
internal data class ShareNetworkedAccountsResponse(
    @SerialName("next_pane") val nextPane: FinancialConnectionsSessionManifest.Pane? = null,
    @SerialName("display_text") val display: ShareNetworkedAccountsDisplay? = null
)

@Serializable
internal data class ShareNetworkedAccountsDisplay(
    @SerialName("text")
    val text: TextUpdate? = null,
    // Instant microdeposit verification content is returned at the top level of `display_text`.
    @SerialName("manual_entry_sending_microdeposit_pane")
    val manualEntrySendingMicrodepositPane: GenericScreenPane? = null,
    @SerialName("manual_entry_amounts_verification_pane")
    val manualEntryAmountsVerificationPane: GenericScreenPane? = null,
    @SerialName("manual_entry_failed_pane")
    val manualEntryFailedPane: GenericScreenPane? = null,
) {
    fun instantMicrodepositText(): TextUpdate = TextUpdate(
        manualEntrySendingMicrodepositPane = manualEntrySendingMicrodepositPane,
        manualEntryAmountsVerificationPane = manualEntryAmountsVerificationPane,
        manualEntryFailedPane = manualEntryFailedPane,
    )
}
