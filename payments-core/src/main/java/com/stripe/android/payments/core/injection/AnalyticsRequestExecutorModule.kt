package com.stripe.android.payments.core.injection

import androidx.annotation.RestrictTo
import com.stripe.android.core.networking.AnalyticsRequestExecutor
import com.stripe.android.core.networking.DefaultAnalyticsRequestExecutor
import dagger.Binds
import dagger.Module

/**
 * A [Module] to provide [AnalyticsRequestExecutor], backed by [AnalyticsRequestBackgroundEnqueuerModule].
 * [android.content.Context] needs to be provided elsewhere to use this module.
 */
@RestrictTo(RestrictTo.Scope.LIBRARY_GROUP)
@Module(includes = [AnalyticsRequestBackgroundEnqueuerModule::class])
abstract class AnalyticsRequestExecutorModule {
    @Binds
    internal abstract fun bindsAnalyticsRequestExecutor(
        default: DefaultAnalyticsRequestExecutor
    ): AnalyticsRequestExecutor
}
