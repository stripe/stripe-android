package com.stripe.android.financialconnections.model

import FinancialConnectionsGenericInfoScreen
import FinancialConnectionsGenericInfoScreen.Header

/**
 * Minimal server-driven screens for the instant microdeposit verification panes, for tests.
 */
internal object InstantMicrodepositTestScreens {
    val sending = screen(id = "manual_entry_sending_microdeposit_content", title = "Sending deposits")
    val amountsVerification = screen(id = "manual_entry_verify_amounts_content", title = "Verify your bank account")
    val deferredVerification = screen(id = "manual_entry_failed_content", title = "Verify your bank account later")
    val sendingFailure = screen(id = "manual_entry_failed_content", title = "Instant deposit failed")

    private fun screen(id: String, title: String) = FinancialConnectionsGenericInfoScreen(
        id = id,
        header = Header(title = title),
    )
}
