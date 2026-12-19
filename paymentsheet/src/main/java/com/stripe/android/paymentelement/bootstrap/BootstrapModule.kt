package com.stripe.android.paymentelement.bootstrap

import dagger.Module
import dagger.Provides
import dagger.multibindings.Multibinds

@Module
internal interface BootstrapModule {
    @Multibinds
    fun bootstrappables(): Set<@JvmSuppressWildcards Bootstrappable>

    companion object {
        @Provides
        fun providesBootstrappable(
            bootstrappables: Set<@JvmSuppressWildcards Bootstrappable>,
        ): Bootstrappable {
            return CompoundBootstrappable(bootstrappables.toList())
        }
    }
}
