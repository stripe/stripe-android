package com.stripe.android.paymentelement.bootstrap

import dagger.Binds
import dagger.Module
import dagger.Provides
import dagger.multibindings.IntoSet
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.DelicateCoroutinesApi
import kotlinx.coroutines.GlobalScope

@Module
internal interface AttestationWarmupModule {
    @Binds
    @IntoSet
    fun bindsAttestationWarmup(warmup: AttestationWarmup): Bootstrappable

    companion object {
        @OptIn(DelicateCoroutinesApi::class)
        @Provides
        @AttestationWarmupScope
        fun providesCoroutineScope(): CoroutineScope = GlobalScope
    }
}
