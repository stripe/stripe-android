package com.stripe.android.payments.core.injection

import android.content.Context
import androidx.annotation.RestrictTo
import com.stripe.android.DefaultFraudDetectionDataRepository
import com.stripe.android.core.ApiConfiguration
import com.stripe.android.core.Logger
import com.stripe.android.core.frauddetection.FraudDetectionDataRepository
import com.stripe.android.core.injection.IOContext
import com.stripe.android.networking.StripeApiRepository
import com.stripe.android.networking.StripeRepository
import dagger.Binds
import dagger.Module
import dagger.Provides
import javax.inject.Provider
import javax.inject.Singleton
import kotlin.coroutines.CoroutineContext

/**
 * A [Module] to provide [StripeRepository] and its corresponding dependencies.
 * [Context], [Logger], [ApiConfiguration.State], [PRODUCT_USAGE] and [IOContext] need to be
 * provided elsewhere to use this module.
 */
@RestrictTo(RestrictTo.Scope.LIBRARY_GROUP)
@Module(includes = [AnalyticsRequestExecutorModule::class])
abstract class StripeRepositoryModule {
    @Binds
    internal abstract fun bindsStripeRepository(
        stripeApiRepository: StripeApiRepository
    ): StripeRepository

    internal companion object {
        @Provides
        @Singleton
        fun providesFraudDetectionDataRepository(
            context: Context,
            apiConfigurationProvider: Provider<ApiConfiguration.State>,
            @IOContext workContext: CoroutineContext,
        ): FraudDetectionDataRepository = DefaultFraudDetectionDataRepository(
            context = context,
            apiConfigurationProvider = apiConfigurationProvider,
            workContext = workContext,
        )
    }
}
