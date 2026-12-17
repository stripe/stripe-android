package com.stripe.android.paymentelement.bootstrap

import dagger.Binds
import dagger.Module
import dagger.multibindings.IntoSet

@Module
internal interface PassiveChallengeWarmupModule {
    @Binds
    @IntoSet
    fun bindsPassiveChallengeWarmup(warmup: PassiveChallengeWarmup): Bootstrappable
}
