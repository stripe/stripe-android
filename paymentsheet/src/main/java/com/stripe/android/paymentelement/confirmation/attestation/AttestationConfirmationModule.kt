package com.stripe.android.paymentelement.confirmation.attestation

import com.stripe.android.attestation.analytics.AttestationAnalyticsModule
import com.stripe.android.link.injection.PaymentsIntegrityModule
import com.stripe.android.paymentelement.bootstrap.AttestationWarmupModule
import com.stripe.android.paymentelement.confirmation.ConfirmationDefinition
import dagger.Binds
import dagger.Module
import dagger.multibindings.IntoSet

@Module(
    includes = [
        PaymentsIntegrityModule::class,
        AttestationAnalyticsModule::class,
        AttestationWarmupModule::class,
    ]
)
internal interface AttestationConfirmationModule {
    @JvmSuppressWildcards
    @Binds
    @IntoSet
    fun bindsAttestationConfirmationDefinition(
        definition: AttestationConfirmationDefinition
    ): ConfirmationDefinition<*, *, *, *>
}
