package com.stripe.android.paymentelement.bootstrap

import com.stripe.android.challenge.passive.warmer.PassiveChallengeWarmer
import com.stripe.android.core.utils.FeatureFlags
import com.stripe.android.lpmfoundations.paymentmethod.PaymentMethodMetadata
import javax.inject.Inject

internal class PassiveChallengeWarmup @Inject constructor(
    private val passiveChallengeWarmer: PassiveChallengeWarmer,
) : Bootstrappable {
    override fun bootstrap(paymentMethodMetadata: PaymentMethodMetadata) {
        if (FeatureFlags.disablePassiveCaptchaWarmup.isEnabled) return
        val passiveCaptchaParams = paymentMethodMetadata.passiveCaptchaParams ?: return
        passiveChallengeWarmer.start(passiveCaptchaParams)
    }
}
