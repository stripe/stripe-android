package com.stripe.android.paymentelement.bootstrap

import dagger.Binds
import dagger.Module
import dagger.Provides
import dagger.multibindings.IntoSet
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.DelicateCoroutinesApi
import kotlinx.coroutines.GlobalScope

@Module
internal interface PaymentOptionCardArtPrefetchModule {
    @Binds
    @IntoSet
    fun bindsPaymentOptionCardArtPrefetcher(prefetcher: PaymentOptionCardArtPrefetcher): Bootstrappable

    companion object {
        @OptIn(DelicateCoroutinesApi::class)
        @Provides
        @PaymentOptionCardArtPrefetchScope
        fun providesCoroutineScope(): CoroutineScope = GlobalScope
    }
}
