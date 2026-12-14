package com.stripe.android.attestation.analytics

import com.stripe.android.core.networking.AnalyticsRequestExecutor
import com.stripe.android.core.networking.LegacyAnalyticsRequestFactory
import com.stripe.android.core.utils.DurationProvider
import com.stripe.android.link.injection.PaymentsIntegrityModule
import com.stripe.android.payments.core.injection.StripeRepositoryModule
import dagger.Module
import dagger.Provides

@Module(
    includes = [
        StripeRepositoryModule::class,
        PaymentsIntegrityModule::class
    ],
)
internal object AttestationAnalyticsModule {

    @Provides
    internal fun provideAttestationAnalyticsEventsReporter(
        analyticsRequestExecutor: AnalyticsRequestExecutor,
        analyticsRequestFactory: LegacyAnalyticsRequestFactory,
        durationProvider: DurationProvider,
    ): AttestationAnalyticsEventsReporter {
        return DefaultAttestationAnalyticsEventsReporter(
            analyticsRequestExecutor,
            analyticsRequestFactory,
            durationProvider,
        )
    }
}
