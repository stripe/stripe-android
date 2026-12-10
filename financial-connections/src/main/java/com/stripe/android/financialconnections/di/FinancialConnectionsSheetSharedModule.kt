package com.stripe.android.financialconnections.di

import android.app.Application
import android.content.Context
import androidx.core.os.LocaleListCompat
import com.stripe.android.core.ApiConfiguration
import com.stripe.android.core.ApiVersion
import com.stripe.android.core.Logger
import com.stripe.android.core.frauddetection.FraudDetectionDataRepository
import com.stripe.android.core.injection.ENABLE_LOGGING
import com.stripe.android.core.injection.IOContext
import com.stripe.android.core.injection.StripeNetworkClientModule
import com.stripe.android.core.injection.UIContext
import com.stripe.android.core.networking.AnalyticsRequestBackgroundEnqueuer
import com.stripe.android.core.networking.AnalyticsRequestExecutor
import com.stripe.android.core.networking.AnalyticsRequestStorage
import com.stripe.android.core.networking.ApiRequest
import com.stripe.android.core.networking.DefaultAnalyticsRequestExecutor
import com.stripe.android.core.networking.LegacyAnalyticsRequestFactory
import com.stripe.android.core.networking.NetworkTypeDetector
import com.stripe.android.core.networking.RealAnalyticsRequestBackgroundEnqueuer
import com.stripe.android.core.networking.RealAnalyticsRequestStorage
import com.stripe.android.core.networking.toRequestOptions
import com.stripe.android.core.utils.ContextUtils.packageInfo
import com.stripe.android.core.utils.IsWorkManagerAvailable
import com.stripe.android.core.utils.RealIsWorkManagerAvailable
import com.stripe.android.financialconnections.FinancialConnectionsSheetConfiguration
import com.stripe.android.financialconnections.analytics.DefaultFinancialConnectionsAnalyticsEventSender
import com.stripe.android.financialconnections.analytics.DefaultFinancialConnectionsEventReporter
import com.stripe.android.financialconnections.analytics.FinancialConnectionsAnalyticsEventSender
import com.stripe.android.financialconnections.analytics.FinancialConnectionsAnalyticsTracker
import com.stripe.android.financialconnections.analytics.FinancialConnectionsAnalyticsTrackerImpl
import com.stripe.android.financialconnections.analytics.FinancialConnectionsEventContext
import com.stripe.android.financialconnections.analytics.FinancialConnectionsEventEmitter
import com.stripe.android.financialconnections.analytics.FinancialConnectionsEventReporter
import com.stripe.android.financialconnections.domain.GetOrFetchSync
import com.stripe.android.financialconnections.domain.IsLinkWithStripe
import com.stripe.android.financialconnections.domain.IsNetworkingRelinkSession
import com.stripe.android.financialconnections.domain.RealIsLinkWithStripe
import com.stripe.android.financialconnections.domain.RealIsNetworkingRelinkSession
import com.stripe.android.financialconnections.features.common.enableWorkManager
import com.stripe.android.financialconnections.repository.ConsumerSessionProvider
import com.stripe.android.financialconnections.repository.ConsumerSessionRepository
import com.stripe.android.financialconnections.repository.FinancialConnectionsRepository
import com.stripe.android.financialconnections.repository.FinancialConnectionsRepositoryImpl
import com.stripe.android.financialconnections.repository.RealConsumerSessionRepository
import com.stripe.android.financialconnections.utils.DefaultFraudDetectionDataRepository
import dagger.Binds
import dagger.Module
import dagger.Provides
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.serialization.json.Json
import java.util.Locale
import javax.inject.Named
import javax.inject.Provider
import kotlin.coroutines.CoroutineContext

/**
 * Dependencies shared between activities should live here.
 *
 * Components that depend on user-provided configuration should be here so that they can be
 * recovered after a process kill. The typical component recreation flow would be:
 *
 * 1. user-provided config field is saved on[android.app.Activity.onSaveInstanceState]
 * 2. field is recovered in [android.app.Activity.onRestoreInstanceState]
 * 3. field is passed as a bound instance to the component using this module.
 * 4. component gets recreated.
 *
 * Each activity implementing this module should be responsible for recovering from process kills
 * saving and restoring user-provided configuration dependencies.
 */
@Module(
    includes = [FinancialConnectionsSheetConfigurationModule::class, StripeNetworkClientModule::class]
)
internal interface FinancialConnectionsSheetSharedModule {

    @Binds
    @ActivityRetainedScope
    fun bindsAnalyticsRequestStorage(impl: RealAnalyticsRequestStorage): AnalyticsRequestStorage

    @Binds
    @ActivityRetainedScope
    fun bindsConsumerSessionRepository(impl: RealConsumerSessionRepository): ConsumerSessionRepository

    @Binds
    @ActivityRetainedScope
    fun bindsConsumerSessionProvider(impl: RealConsumerSessionRepository): ConsumerSessionProvider

    @Binds
    @ActivityRetainedScope
    fun bindsAnalyticsRequestExecutor(impl: DefaultAnalyticsRequestExecutor): AnalyticsRequestExecutor

    @Binds
    fun bindsIsLinkWithStripe(impl: RealIsLinkWithStripe): IsLinkWithStripe

    @Binds
    fun bindsIsNetworkingRelinkSession(impl: RealIsNetworkingRelinkSession): IsNetworkingRelinkSession

    @Binds
    fun bindsContext(application: Application): Context

    companion object {

        @Provides
        @ActivityRetainedScope
        @IOContext
        fun provideWorkContext(): CoroutineContext = Dispatchers.IO

        @Provides
        @ActivityRetainedScope
        @UIContext
        fun provideUIContext(): CoroutineContext = Dispatchers.Main

        @Provides
        @ActivityRetainedScope
        internal fun provideLogger(@Named(ENABLE_LOGGING) enableLogging: Boolean) =
            Logger.getInstance(enableLogging)

        @Provides
        @ActivityRetainedScope
        internal fun provideLocale() =
            LocaleListCompat.getAdjustedDefault().takeUnless { it.isEmpty }?.get(0)

        @Provides
        @ActivityRetainedScope
        internal fun providesApiOptions(
            apiConfigurationProvider: Provider<ApiConfiguration.State>
        ): ApiRequest.Options {
            val apiConfiguration = apiConfigurationProvider.get()
            return apiConfiguration.toRequestOptions(idempotencyKey = null)
        }

        @Provides
        @ActivityRetainedScope
        internal fun providesJson(): Json = Json {
            coerceInputValues = true
            ignoreUnknownKeys = true
            isLenient = true
            encodeDefaults = true
        }

        @Provides
        @ActivityRetainedScope
        fun providesAnalyticsTracker(
            getOrFetchSync: GetOrFetchSync,
            analyticsSender: FinancialConnectionsAnalyticsEventSender,
            eventEmitter: FinancialConnectionsEventEmitter
        ): FinancialConnectionsAnalyticsTracker = FinancialConnectionsAnalyticsTrackerImpl(
            getOrFetchSync = getOrFetchSync,
            analyticsSender = analyticsSender,
            eventEmitter = eventEmitter
        )

        @Provides
        @ActivityRetainedScope
        fun providesAnalyticsEventSender(
            context: Application,
            locale: Locale?,
            configuration: FinancialConnectionsSheetConfiguration,
            requestExecutor: AnalyticsRequestExecutor
        ): FinancialConnectionsAnalyticsEventSender = DefaultFinancialConnectionsAnalyticsEventSender(
            context = context,
            configuration = configuration,
            locale = locale ?: Locale.getDefault(),
            requestExecutor = requestExecutor
        )

        @Provides
        @ActivityRetainedScope
        fun providesApiRequestFactory(
            apiVersion: ApiVersion
        ): ApiRequest.Factory = ApiRequest.Factory(
            apiVersion = apiVersion.code
        )

        @Provides
        @ActivityRetainedScope
        fun provideConnectionsRepository(
            repository: FinancialConnectionsRepositoryImpl
        ): FinancialConnectionsRepository = repository

        @Provides
        @ActivityRetainedScope
        fun provideEventReporter(
            defaultFinancialConnectionsEventReporter: DefaultFinancialConnectionsEventReporter
        ): FinancialConnectionsEventReporter = defaultFinancialConnectionsEventReporter

        @Provides
        @ActivityRetainedScope
        internal fun providesAnalyticsRequestBackgroundEnqueuer(
            context: Application,
            storage: AnalyticsRequestStorage,
            isWorkManagerAvailable: IsWorkManagerAvailable,
        ): AnalyticsRequestBackgroundEnqueuer = RealAnalyticsRequestBackgroundEnqueuer(
            context = context,
            isWorkManagerAvailable = isWorkManagerAvailable,
            storage = storage,
        )

        @Provides
        @ActivityRetainedScope
        internal fun provideAnalyticsRequestFactory(
            application: Application,
            apiConfigurationProvider: Provider<ApiConfiguration.State>
        ): LegacyAnalyticsRequestFactory {
            return LegacyAnalyticsRequestFactory(
                packageManager = application.packageManager,
                packageName = application.packageName.orEmpty(),
                packageInfo = application.packageInfo,
                publishableKeyProvider = { apiConfigurationProvider.get().publishableKey },
                networkTypeProvider = NetworkTypeDetector(application)::invoke,
            )
        }

        @Provides
        @ActivityRetainedScope
        internal fun providesIsWorkManagerAvailable(
            eventContext: FinancialConnectionsEventContext,
        ): IsWorkManagerAvailable {
            return RealIsWorkManagerAvailable(
                isEnabledForMerchant = { eventContext.manifest?.enableWorkManager() == true },
            )
        }

        @Provides
        @ActivityRetainedScope
        internal fun providesIoDispatcher(): CoroutineDispatcher {
            return Dispatchers.IO
        }

        @Provides
        internal fun provideFraudDetectionDataRepository(
            application: Application,
        ): FraudDetectionDataRepository {
            return DefaultFraudDetectionDataRepository(application)
        }
    }
}
