package com.stripe.android.crypto.onramp.di

import android.app.Application
import android.content.Context
import androidx.lifecycle.SavedStateHandle
import com.stripe.android.BuildConfig
import com.stripe.android.Stripe
import com.stripe.android.common.di.MobileSessionIdModule
import com.stripe.android.core.ApiConfiguration
import com.stripe.android.core.injection.ENABLE_LOGGING
import com.stripe.android.core.injection.StripeNetworkClientModule
import com.stripe.android.core.networking.StripeNetworkClient
import com.stripe.android.core.utils.RealUserFacingLogger
import com.stripe.android.core.utils.UserFacingLogger
import com.stripe.android.crypto.onramp.DEFAULT_ONRAMP_INSTANCE_KEY
import com.stripe.android.crypto.onramp.OnrampCallbackStore
import com.stripe.android.crypto.onramp.OnrampInteractor
import com.stripe.android.crypto.onramp.analytics.OnrampAnalyticsService
import com.stripe.android.crypto.onramp.analytics.OnrampAnalyticsServiceImpl
import com.stripe.android.crypto.onramp.model.OnrampSessionClientSecretProvider
import com.stripe.android.crypto.onramp.repositories.CryptoApiRepository
import com.stripe.android.crypto.onramp.repositories.CryptoApiRepository.Companion.CRYPTO_ONRAMP_API_VERSION
import com.stripe.android.link.LinkController
import com.stripe.android.networking.RequestSurface
import com.stripe.android.networking.StripeRepository
import com.stripe.android.payments.core.injection.PRODUCT_USAGE
import dagger.Module
import dagger.Provides
import javax.inject.Named
import javax.inject.Provider
import javax.inject.Singleton

@Module(
    includes = [
        MobileSessionIdModule::class,
        StripeNetworkClientModule::class
    ],
    subcomponents = [OnrampPresenterComponent::class]
)
internal class OnrampModule {
    @Provides
    @Named(ENABLE_LOGGING)
    fun provideEnableLogging(): Boolean = BuildConfig.DEBUG

    @Provides
    fun provideAppContext(application: Application): Context = application.applicationContext

    @Provides
    fun provideUserFacingLogger(logger: RealUserFacingLogger): UserFacingLogger = logger

    /**
     * Uses the credentials Onramp was configured with. Resolved through a [Provider] to avoid a
     * dependency cycle with [OnrampInteractor].
     */
    @Provides
    fun provideApiConfiguration(
        interactorProvider: Provider<OnrampInteractor>,
    ): ApiConfiguration.State = interactorProvider.get().apiConfiguration()

    @Provides
    fun provideRequestSurface(): RequestSurface = RequestSurface.CryptoOnramp

    @Provides
    @Named(PRODUCT_USAGE)
    fun provideProductUsageTokens(): Set<String> = setOf("CryptoOnramp")

    @Provides
    fun provideCryptoApiRepository(
        stripeNetworkClient: StripeNetworkClient,
        stripeRepository: StripeRepository,
        linkController: LinkController,
        apiConfigProvider: Provider<ApiConfiguration.State>,
    ): CryptoApiRepository {
        return CryptoApiRepository(
            stripeNetworkClient = stripeNetworkClient,
            stripeRepository = stripeRepository,
            apiConfigProvider = apiConfigProvider,
            apiVersion = CRYPTO_ONRAMP_API_VERSION,
            linkController = linkController,
            appInfo = Stripe.appInfo
        )
    }

    @Provides
    @Singleton
    fun provideLinkController(
        application: Application,
        savedStateHandle: SavedStateHandle
    ): LinkController {
        return LinkController.create(
            application = application,
            savedStateHandle = savedStateHandle,
            requestSurface = RequestSurface.CryptoOnramp
        )
    }

    @Provides
    fun provideOnrampAnalyticsServiceFactory(
        impl: OnrampAnalyticsServiceImpl.Factory
    ): OnrampAnalyticsService.Factory {
        return impl
    }

    @Provides
    fun provideCheckoutHandler(
        callbackStore: OnrampCallbackStore
    ): OnrampSessionClientSecretProvider {
        return OnrampSessionClientSecretProvider { sessionId ->
            callbackStore.callbacks.onrampSessionClientSecretProvider.getClientSecret(sessionId)
        }
    }

    @Provides
    fun provideOnrampCallbackIdentifier(): String = DEFAULT_ONRAMP_INSTANCE_KEY
}
