package com.stripe.android.payments.core.injection

import android.content.Context
import androidx.annotation.RestrictTo
import com.stripe.android.core.networking.AnalyticsRequestBackgroundEnqueuer
import com.stripe.android.core.networking.AnalyticsRequestStorage
import com.stripe.android.core.networking.RealAnalyticsRequestBackgroundEnqueuer
import com.stripe.android.core.networking.RealAnalyticsRequestStorage
import com.stripe.android.core.utils.IsWorkManagerAvailable
import com.stripe.android.core.utils.RealIsWorkManagerAvailable
import dagger.Binds
import dagger.Module
import dagger.Provides

/**
 * A [Module] to provide [AnalyticsRequestBackgroundEnqueuer] and its dependencies.
 * [Context] needs to be provided elsewhere to use this module.
 */
@RestrictTo(RestrictTo.Scope.LIBRARY_GROUP)
@Module
abstract class AnalyticsRequestBackgroundEnqueuerModule {
    @Binds
    internal abstract fun bindsAnalyticsRequestStorage(
        impl: RealAnalyticsRequestStorage
    ): AnalyticsRequestStorage

    internal companion object {
        @Provides
        fun providesIsWorkManagerAvailable(): IsWorkManagerAvailable {
            return RealIsWorkManagerAvailable(
                isEnabledForMerchant = { false },
            )
        }

        @Provides
        fun providesAnalyticsRequestBackgroundEnqueuer(
            context: Context,
            isWorkManagerAvailable: IsWorkManagerAvailable,
            storage: AnalyticsRequestStorage,
        ): AnalyticsRequestBackgroundEnqueuer {
            return RealAnalyticsRequestBackgroundEnqueuer(
                context = context,
                isWorkManagerAvailable = isWorkManagerAvailable,
                storage = storage,
            )
        }
    }
}
