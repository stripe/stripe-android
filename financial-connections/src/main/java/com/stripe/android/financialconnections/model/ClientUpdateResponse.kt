package com.stripe.android.financialconnections.model

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * Generic `ClientUpdate` response returned by several Financial Connections endpoints
 * (e.g. `microdeposit_status`, `verify_microdeposit`, `detach_payment_account`).
 *
 * Unlike [SynchronizeSessionResponse], the `visual` payload is not guaranteed to be populated,
 * so it's intentionally not parsed here.
 */
@Serializable
internal data class ClientUpdateResponse(
    @SerialName("manifest")
    val manifest: FinancialConnectionsSessionManifest,
    @SerialName("text")
    val text: TextUpdate? = null,
)
