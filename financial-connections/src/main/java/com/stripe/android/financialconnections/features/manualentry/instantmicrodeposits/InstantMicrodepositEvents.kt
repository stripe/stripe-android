package com.stripe.android.financialconnections.features.manualentry.instantmicrodeposits

/**
 * Analytics event names for the instant (RTP) microdeposit verification flow. Kept in sync with web.
 */
internal object InstantMicrodepositEvents {
    const val CONTINUE = "manual_entry.rtp.continue"
    const val AMOUNTS_SUBMIT = "manual_entry.rtp.verification.amounts.submit"
    const val AMOUNTS_FAILED_ATTEMPT = "manual_entry.rtp.verification.amounts.failed_attempt"
    const val AMOUNTS_SUCCESS = "manual_entry.rtp.verification.amounts.success"
    const val AMOUNTS_EXHAUSTED_ATTEMPTS = "manual_entry.rtp.verification.amounts.exhausted_attempts"
    const val HAVING_TROUBLE_LINK_CLICKED = "manual_entry.rtp.verification.having_trouble_link_clicked"
    const val VERIFY_LATER = "manual_entry.rtp.verification.verify_later"
    const val DELIVERY_FAILED = "manual_entry.rtp.verification.delivery_failed"
}
