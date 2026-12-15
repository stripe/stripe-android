package com.stripe.android.paymentelement.bootstrap

import dagger.Binds
import dagger.Module
import dagger.Provides
import dagger.multibindings.IntoSet
import dagger.multibindings.Multibinds

@Module
internal interface BootstrapModule {
    @Multibinds
    fun bootstrappables(): Set<@JvmSuppressWildcards Bootstrappable>

    @Binds
    @IntoSet
    fun bindsServerPaymentMethodIconPrefetcher(prefetcher: ServerPaymentMethodIconPrefetcher): Bootstrappable

    companion object {
        @Provides
        fun providesBootstrappable(
            bootstrappables: Set<@JvmSuppressWildcards Bootstrappable>,
        ): Bootstrappable {
            return CompoundBootstrappable(bootstrappables.toList())
        }
    }
}
