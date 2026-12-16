package com.stripe.android.paymentelement.bootstrap

import dagger.Binds
import dagger.Module
import dagger.Provides
import dagger.multibindings.IntoSet
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.DelicateCoroutinesApi
import kotlinx.coroutines.GlobalScope

@Module
internal interface ServerPaymentMethodIconPrefetchModule {
    @Binds
    @IntoSet
    fun bindsServerPaymentMethodIconPrefetcher(prefetcher: ServerPaymentMethodIconPrefetcher): Bootstrappable

    companion object {
        @OptIn(DelicateCoroutinesApi::class)
        @Provides
        @ServerPaymentMethodIconPrefetchScope
        fun providesCoroutineScope(): CoroutineScope = GlobalScope
    }
}
