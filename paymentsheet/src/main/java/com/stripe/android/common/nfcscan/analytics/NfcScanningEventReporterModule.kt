package com.stripe.android.common.nfcscan.analytics

import com.stripe.android.core.Logger
import com.stripe.android.core.injection.ENABLE_LOGGING
import com.stripe.android.core.networking.LegacyAnalyticsRequestFactory
import com.stripe.android.core.utils.DefaultDurationProvider
import com.stripe.android.core.utils.DurationProvider
import com.stripe.android.lpmfoundations.paymentmethod.IntegrationMetadata
import com.stripe.android.lpmfoundations.paymentmethod.PaymentMethodMetadata
import com.stripe.android.networking.PaymentAnalyticsRequestFactory
import com.stripe.android.payments.core.injection.AnalyticsRequestExecutorModule
import com.stripe.android.payments.core.injection.PRODUCT_USAGE
import com.stripe.android.paymentsheet.BuildConfig
import dagger.Binds
import dagger.Module
import dagger.Provides
import javax.inject.Named

@Module(includes = [AnalyticsRequestExecutorModule::class])
internal interface NfcScanningEventReporterModule {
    @Binds
    fun bindsNfcScanningEventReporter(
        reporter: DefaultNfcScanningEventReporter,
    ): NfcScanningEventReporter

    @Binds
    fun bindsAnalyticsRequestFactory(
        factory: PaymentAnalyticsRequestFactory
    ): LegacyAnalyticsRequestFactory

    companion object {
        @EventPrefix
        @Provides
        fun providesEventPrefix(paymentMethodMetadata: PaymentMethodMetadata): String {
            return when (paymentMethodMetadata.integrationMetadata) {
                is IntegrationMetadata.CustomerSheet -> "cs_"
                else -> "mc_"
            }
        }

        @Provides
        fun provideDurationProvider(): DurationProvider {
            return DefaultDurationProvider.instance
        }

        @Provides
        @Named(ENABLE_LOGGING)
        fun providesEnableLogging(): Boolean = BuildConfig.DEBUG

        @Provides
        @Named(PRODUCT_USAGE)
        fun providesProductUsage(): Set<String> = emptySet()

        @Provides
        fun provideLogger(@Named(ENABLE_LOGGING) enabled: Boolean) =
            Logger.getInstance(enabled)
    }
}
