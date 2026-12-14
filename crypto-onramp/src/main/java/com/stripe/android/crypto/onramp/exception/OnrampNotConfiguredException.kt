package com.stripe.android.crypto.onramp.exception

import com.stripe.android.crypto.onramp.ExperimentalCryptoOnramp

/**
 * An Onramp request was made before Onramp was configured.
 */
@ExperimentalCryptoOnramp
internal class OnrampNotConfiguredException(
    override val userMessage: String,
) : IllegalStateException(userMessage), StripeCryptoOnrampError {
    override val code: String = "onramp_not_configured"
    override val developerMessage: String =
        "Onramp is not configured. Call OnrampCoordinator.configure and wait for it to succeed before making requests."
    override val docUrl: String? = null
    override val underlyingError: Throwable? = null
}
