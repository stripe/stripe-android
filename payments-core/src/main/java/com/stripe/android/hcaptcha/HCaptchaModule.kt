package com.stripe.android.hcaptcha

import androidx.annotation.RestrictTo
import com.stripe.android.core.networking.AnalyticsRequestExecutor
import com.stripe.android.core.networking.LegacyAnalyticsRequestFactory
import com.stripe.android.core.utils.DurationProvider
import com.stripe.android.hcaptcha.analytics.CaptchaEventsReporter
import com.stripe.android.hcaptcha.analytics.DefaultCaptchaEventsReporter
import com.stripe.android.payments.core.analytics.ErrorReporter
import dagger.Module
import dagger.Provides

@RestrictTo(RestrictTo.Scope.LIBRARY_GROUP)
@Module
object HCaptchaModule {
    @Provides
    internal fun provideStorage(): HCaptchaCacheStorage = DefaultHCaptchaCacheStorage

    @Provides
    internal fun provideHCaptchaProvider(): HCaptchaProvider {
        return DefaultHCaptchaProvider()
    }

    @Provides
    internal fun provideWebViewStarter(): WebViewStarter {
        return DefaultWebViewStarter
    }

    @Provides
    internal fun provideHCaptchaService(
        hCaptchaProvider: HCaptchaProvider,
        captchaEventsReporter: CaptchaEventsReporter,
        webViewStarter: WebViewStarter,
        storage: HCaptchaCacheStorage
    ): HCaptchaService {
        return DefaultHCaptchaService(
            hCaptchaProvider = hCaptchaProvider,
            captchaEventsReporter = captchaEventsReporter,
            webViewStarter = webViewStarter,
            storage = storage
        )
    }

    @Provides
    internal fun provideChallengeEventsReporter(
        analyticsRequestExecutor: AnalyticsRequestExecutor,
        analyticsRequestFactory: LegacyAnalyticsRequestFactory,
        durationProvider: DurationProvider,
        errorReporter: ErrorReporter
    ): CaptchaEventsReporter {
        return DefaultCaptchaEventsReporter(
            analyticsRequestExecutor,
            analyticsRequestFactory,
            durationProvider,
            errorReporter
        )
    }
}
