package com.stripe.android.paymentelement.bootstrap

import dagger.Binds
import dagger.Module
import dagger.multibindings.IntoSet

@Module
internal interface ServerPaymentMethodIconPrefetchModule {
    @Binds
    @IntoSet
    fun bindsServerPaymentMethodIconPrefetcher(prefetcher: ServerPaymentMethodIconPrefetcher): Bootstrappable
}
