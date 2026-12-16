package com.stripe.android.paymentelement.embedded.sheet

import android.app.Application
import android.content.Context
import androidx.lifecycle.SavedStateHandle
import com.stripe.android.common.di.ElementsSessionClientParamsModule
import com.stripe.android.core.injection.ViewModelScope
import com.stripe.android.core.utils.RealUserFacingLogger
import com.stripe.android.core.utils.UserFacingLogger
import com.stripe.android.googlepaylauncher.injection.GooglePayLauncherModule
import com.stripe.android.link.account.LinkAccountHolder
import com.stripe.android.lpmfoundations.paymentmethod.PaymentMethodMetadata
import com.stripe.android.paymentelement.callbacks.PaymentElementCallbackIdentifier
import com.stripe.android.paymentelement.confirmation.gpay.GooglePayPaymentDataUpdateNoOpModule
import com.stripe.android.paymentelement.confirmation.injection.ExtendedPaymentElementConfirmationModule
import com.stripe.android.paymentelement.embedded.EmbeddedCommonModule
import com.stripe.android.paymentelement.embedded.EmbeddedLinkExtrasModule
import com.stripe.android.paymentelement.embedded.SheetBehavior
import com.stripe.android.paymentelement.embedded.SheetSource
import com.stripe.android.paymentelement.embedded.linkinline.NoEmbeddedLinkInlineVerificationGateModule
import com.stripe.android.payments.core.injection.ApiRequestOptionsModule
import com.stripe.android.payments.core.injection.PRODUCT_USAGE
import com.stripe.android.payments.core.injection.STATUS_BAR_COLOR
import com.stripe.android.paymentsheet.DefaultPrefsRepository
import com.stripe.android.paymentsheet.PrefsRepository
import com.stripe.android.paymentsheet.featuredinstitutions.FeaturedInstitutionsHelperModule
import com.stripe.android.paymentsheet.injection.ApiConfigurationResolverModule
import com.stripe.android.paymentsheet.injection.LinkHoldbackExposureModule
import com.stripe.android.paymentsheet.injection.PaymentMethodMessagePromotionsExperimentHandlerModule
import com.stripe.android.paymentsheet.injection.PreselectLinkExperimentModule
import com.stripe.android.paymentsheet.injection.StripeBalanceModule
import com.stripe.android.paymentsheet.repositories.ElementsSessionRepository
import com.stripe.android.paymentsheet.repositories.PaymentMethodMessagePromotionsHelperModule
import com.stripe.android.paymentsheet.repositories.RealElementsSessionRepository
import com.stripe.android.paymentsheet.state.CreateLinkState
import com.stripe.android.paymentsheet.state.DefaultAnalyticsMetadataFactory
import com.stripe.android.paymentsheet.state.DefaultCreateLinkState
import com.stripe.android.paymentsheet.state.DefaultElementsSessionLoader
import com.stripe.android.paymentsheet.state.DefaultLinkAccountStatusProvider
import com.stripe.android.paymentsheet.state.DefaultPaymentElementLoader
import com.stripe.android.paymentsheet.state.DefaultPaymentMethodFilter
import com.stripe.android.paymentsheet.state.DefaultRetrieveCustomerEmail
import com.stripe.android.paymentsheet.state.DefaultTapToAddAvailabilityFactory
import com.stripe.android.paymentsheet.state.ElementsSessionLoader
import com.stripe.android.paymentsheet.state.LinkAccountStatusProvider
import com.stripe.android.paymentsheet.state.PaymentElementLoader
import com.stripe.android.paymentsheet.state.PaymentMethodFilter
import com.stripe.android.paymentsheet.state.RetrieveCustomerEmail
import com.stripe.android.paymentsheet.state.TapToAddAvailabilityFactory
import com.stripe.android.paymentsheet.state.TapToAddConnectionStarterModule
import com.stripe.android.uicore.image.DefaultStripeImageLoader
import com.stripe.android.uicore.image.StripeImageLoader
import dagger.Binds
import dagger.BindsInstance
import dagger.Component
import dagger.Module
import dagger.Provides
import kotlinx.coroutines.CoroutineScope
import javax.inject.Named
import javax.inject.Singleton

@Singleton
@Component(
    modules = [
        SelfLoadingSheetModule::class,
        SheetBehaviorModule::class,
        ApiRequestOptionsModule::class,
        EmbeddedCommonModule::class,
        ElementsSessionClientParamsModule::class,
        ExtendedPaymentElementConfirmationModule::class,
        GooglePayPaymentDataUpdateNoOpModule::class,
        GooglePayLauncherModule::class,
        EmbeddedLinkExtrasModule::class,
        TapToAddConnectionStarterModule::class,
        LinkHoldbackExposureModule::class,
        PaymentMethodMessagePromotionsHelperModule::class,
        FeaturedInstitutionsHelperModule::class,
        PaymentMethodMessagePromotionsExperimentHandlerModule::class,
        PreselectLinkExperimentModule::class,
        NoEmbeddedLinkInlineVerificationGateModule::class,
        ApiConfigurationResolverModule::class,
        StripeBalanceModule::class,
    ],
)
internal interface SelfLoadingSheetComponent {
    val viewModel: SelfLoadingSheetViewModel

    @Component.Factory
    interface Factory {
        fun build(
            @BindsInstance source: SheetSource.SelfLoading,
            @BindsInstance
            @Named(PRODUCT_USAGE)
            productUsage: Set<String>,
            @BindsInstance
            @PaymentElementCallbackIdentifier
            paymentElementCallbackIdentifier: String,
            @BindsInstance
            @Named(STATUS_BAR_COLOR)
            statusBarColor: Int?,
            @BindsInstance sheetBehavior: SheetBehavior,
            @BindsInstance application: Application,
            @BindsInstance savedStateHandle: SavedStateHandle,
            @BindsInstance
            @ViewModelScope
            viewModelScope: CoroutineScope,
        ): SelfLoadingSheetComponent
    }
}

@Module
internal interface SelfLoadingSheetModule {
    @Binds
    fun bindPaymentElementLoader(loader: DefaultPaymentElementLoader): PaymentElementLoader

    @Binds
    fun bindsElementsSessionRepository(impl: RealElementsSessionRepository): ElementsSessionRepository

    @Binds
    fun bindsElementsSessionLoader(impl: DefaultElementsSessionLoader): ElementsSessionLoader

    @Binds
    fun bindsTapToAddAvailabilityFactory(impl: DefaultTapToAddAvailabilityFactory): TapToAddAvailabilityFactory

    @Binds
    fun bindsPaymentMethodFilter(impl: DefaultPaymentMethodFilter): PaymentMethodFilter

    @Binds
    fun bindAnalyticsMetadataFactory(
        implementation: DefaultAnalyticsMetadataFactory
    ): DefaultPaymentElementLoader.AnalyticsMetadataFactory

    @Binds
    fun bindsCreateLinkState(impl: DefaultCreateLinkState): CreateLinkState

    @Binds
    fun bindRetrieveCustomerEmail(retrieveCustomerEmail: DefaultRetrieveCustomerEmail): RetrieveCustomerEmail

    @Binds
    fun bindsUserFacingLogger(impl: RealUserFacingLogger): UserFacingLogger

    @Binds
    fun bindsLinkAccountStatusProvider(impl: DefaultLinkAccountStatusProvider): LinkAccountStatusProvider

    @Binds
    fun bindsPrefsRepositoryFactory(factory: DefaultPrefsRepository.Factory): PrefsRepository.Factory

    companion object {
        @Provides
        fun providesContext(application: Application): Context = application

        @Provides
        @Singleton
        fun providesLinkAccountHolder(savedStateHandle: SavedStateHandle): LinkAccountHolder {
            return LinkAccountHolder(savedStateHandle)
        }

        @Provides
        @Singleton
        fun provideStripeImageLoader(context: Context): StripeImageLoader {
            return DefaultStripeImageLoader(context)
        }

        // Nothing is loaded until the loader returns, so analytics have no metadata to attach yet.
        @Provides
        fun providePaymentMethodMetadata(): PaymentMethodMetadata? = null
    }
}
