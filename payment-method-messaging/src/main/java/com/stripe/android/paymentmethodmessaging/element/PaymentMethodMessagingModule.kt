package com.stripe.android.paymentmethodmessaging.element

import android.app.Application
import android.content.Context
import com.stripe.android.BuildConfig
import com.stripe.android.core.injection.ENABLE_LOGGING
import com.stripe.android.core.injection.ViewModelScope
import com.stripe.android.core.networking.LegacyAnalyticsRequestFactory
import com.stripe.android.core.utils.DefaultDurationProvider
import com.stripe.android.core.utils.DurationProvider
import com.stripe.android.networking.PaymentAnalyticsRequestFactory
import com.stripe.android.paymentmethodmessaging.element.analytics.DefaultPaymentMethodMessagingEventReporter
import com.stripe.android.paymentmethodmessaging.element.analytics.PaymentMethodMessagingEventReporter
import com.stripe.android.payments.core.analytics.ErrorReporter
import com.stripe.android.payments.core.analytics.RealErrorReporter
import com.stripe.android.payments.core.injection.ApiConfigurationFromPaymentConfigurationModule
import com.stripe.android.payments.core.injection.ApiRequestOptionsModule
import com.stripe.android.payments.core.injection.PRODUCT_USAGE
import com.stripe.android.uicore.image.DefaultStripeImageLoader
import com.stripe.android.uicore.image.StripeImageLoader
import com.stripe.android.uicore.isSystemDarkTheme
import dagger.Binds
import dagger.Module
import dagger.Provides
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import javax.inject.Named

@Module(
    includes = [
        ApiConfigurationFromPaymentConfigurationModule::class,
        ApiRequestOptionsModule::class,
    ]
)
internal interface PaymentMethodMessagingModule {

    @Binds
    fun providesPaymentMethodMessagingCoordinator(
        impl: DefaultPaymentMethodMessagingCoordinator
    ): PaymentMethodMessagingCoordinator

    @Binds
    fun providesPaymentMethodMessagingEventReporter(
        impl: DefaultPaymentMethodMessagingEventReporter
    ): PaymentMethodMessagingEventReporter

    @Binds
    fun bindsPaymentAnalyticsRequestFactory(
        paymentAnalyticsRequestFactory: PaymentAnalyticsRequestFactory
    ): LegacyAnalyticsRequestFactory

    @Binds
    fun bindsErrorReporter(errorReporter: RealErrorReporter): ErrorReporter

    companion object {
        @Provides
        fun providesAppContext(application: Application): Context = application

        @Provides
        @Named(PRODUCT_USAGE)
        fun providesProductUsage(): Set<String> = emptySet()

        @Provides
        @Named(ENABLE_LOGGING)
        fun providesEnableLogging(): Boolean = BuildConfig.DEBUG

        @Provides
        fun providesStripeImageLoader(
            application: Application
        ): StripeImageLoader = DefaultStripeImageLoader(application)

        @Provides
        fun providesIsDarkTheme(
            application: Application
        ): () -> Boolean {
            return application::isSystemDarkTheme
        }

        @Provides
        fun provideDurationProvider(): DurationProvider {
            return DefaultDurationProvider.instance
        }

        @Provides
        @ViewModelScope
        fun provideViewModelScope(): CoroutineScope {
            return CoroutineScope(SupervisorJob() + Dispatchers.Main)
        }
    }
}
