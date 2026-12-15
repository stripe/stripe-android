package com.stripe.android.paymentelement.embedded.content

import android.app.Application
import android.content.Context
import android.content.res.Resources
import androidx.lifecycle.SavedStateHandle
import com.stripe.android.cards.CardAccountRangeRepository
import com.stripe.android.cards.DefaultCardAccountRangeRepositoryFactory
import com.stripe.android.common.di.ElementsSessionClientParamsModule
import com.stripe.android.core.injection.ViewModelScope
import com.stripe.android.core.utils.RealUserFacingLogger
import com.stripe.android.core.utils.UserFacingLogger
import com.stripe.android.googlepaylauncher.injection.GooglePayLauncherModule
import com.stripe.android.link.account.LinkAccountHolder
import com.stripe.android.link.injection.PaymentsIntegrityModule
import com.stripe.android.lpmfoundations.paymentmethod.PaymentMethodMetadata
import com.stripe.android.paymentelement.bootstrap.Bootstrappable
import com.stripe.android.paymentelement.callbacks.PaymentElementCallbackIdentifier
import com.stripe.android.paymentelement.callbacks.PaymentElementCallbackReferences
import com.stripe.android.paymentelement.confirmation.ALLOWS_MANUAL_CONFIRMATION
import com.stripe.android.paymentelement.confirmation.ConfirmationHandler
import com.stripe.android.paymentelement.confirmation.gpay.GooglePayPaymentDataUpdateNoOpModule
import com.stripe.android.paymentelement.confirmation.injection.ExtendedPaymentElementConfirmationModule
import com.stripe.android.paymentelement.embedded.DefaultEmbeddedRowSelectionImmediateActionHandler
import com.stripe.android.paymentelement.embedded.EmbeddedCommonModule
import com.stripe.android.paymentelement.embedded.EmbeddedLinkExtrasModule
import com.stripe.android.paymentelement.embedded.EmbeddedRowSelectionImmediateActionHandler
import com.stripe.android.paymentelement.embedded.EmbeddedSelectionHolder
import com.stripe.android.paymentelement.embedded.InternalRowSelectionCallback
import com.stripe.android.paymentelement.embedded.linkinline.NoEmbeddedLinkInlineVerificationGateModule
import com.stripe.android.payments.core.injection.ApiRequestOptionsModule
import com.stripe.android.payments.core.injection.PRODUCT_USAGE
import com.stripe.android.payments.core.injection.STATUS_BAR_COLOR
import com.stripe.android.paymentsheet.DefaultPrefsRepository
import com.stripe.android.paymentsheet.PrefsRepository
import com.stripe.android.paymentsheet.analytics.EventReporter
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
import com.stripe.android.paymentsheet.state.SavedPaymentMethodSelectionState
import com.stripe.android.paymentsheet.state.TapToAddAvailabilityFactory
import com.stripe.android.paymentsheet.state.TapToAddConnectionStarterModule
import com.stripe.android.paymentsheet.verticalmode.ImmediateVerticalPaymentSelectionHandler
import com.stripe.android.paymentsheet.verticalmode.VerticalPaymentSelectionHandler
import com.stripe.android.uicore.image.DefaultStripeImageLoader
import com.stripe.android.uicore.image.StripeImageLoader
import com.stripe.android.uicore.utils.mapAsStateFlow
import com.stripe.android.uicore.utils.stateFlowOf
import dagger.Binds
import dagger.BindsInstance
import dagger.Component
import dagger.Module
import dagger.Provides
import dagger.multibindings.IntoSet
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.StateFlow
import javax.inject.Named
import javax.inject.Singleton

@Singleton
@Component(
    modules = [
        ApiRequestOptionsModule::class,
        EmbeddedPaymentElementViewModelModule::class,
        GooglePayPaymentDataUpdateNoOpModule::class,
        GooglePayLauncherModule::class,
        ExtendedPaymentElementConfirmationModule::class,
        TapToAddConnectionStarterModule::class,
        EmbeddedCommonModule::class,
        ElementsSessionClientParamsModule::class,
        EmbeddedLinkExtrasModule::class,
        PaymentsIntegrityModule::class,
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
internal interface EmbeddedPaymentElementViewModelComponent {
    val viewModel: EmbeddedPaymentElementViewModel

    @Component.Factory
    interface Factory {
        fun build(
            @BindsInstance savedStateHandle: SavedStateHandle,
            @BindsInstance application: Application,
            @BindsInstance @PaymentElementCallbackIdentifier
            paymentElementCallbackIdentifier: String,
            @BindsInstance
            @Named(STATUS_BAR_COLOR)
            statusBarColor: Int?,
        ): EmbeddedPaymentElementViewModelComponent
    }
}

@Module(
    subcomponents = [
        EmbeddedPaymentElementSubcomponent::class,
    ],
)
internal interface EmbeddedPaymentElementViewModelModule {
    @Binds
    fun bindsEmbeddedStateHelper(
        stateHelper: DefaultEmbeddedStateHelper
    ): EmbeddedStateHelper

    @Binds
    fun bindsPaymentOptionDisplayDataHolder(
        paymentOptionDisplayDataHolder: DefaultPaymentOptionDisplayDataHolder
    ): PaymentOptionDisplayDataHolder

    @Binds
    fun bindConfigurationCoordinator(
        configurationCoordinator: DefaultEmbeddedConfigurationCoordinator
    ): EmbeddedConfigurationCoordinator

    @Binds
    fun bindsCardAccountRangeRepositoryFactory(
        defaultCardAccountRangeRepositoryFactory: DefaultCardAccountRangeRepositoryFactory
    ): CardAccountRangeRepository.Factory

    @Binds
    fun bindsConfigurationHandler(
        handler: DefaultEmbeddedConfigurationHandler
    ): EmbeddedConfigurationHandler

    @Binds
    fun bindsLinkHelper(helper: DefaultEmbeddedLinkHelper): EmbeddedLinkHelper

    @Binds
    fun bindsWalletsHelper(helper: DefaultEmbeddedWalletsHelper): EmbeddedWalletsHelper

    @Binds
    fun bindsElementsSessionRepository(impl: RealElementsSessionRepository): ElementsSessionRepository

    @Binds
    fun bindPaymentElementLoader(loader: DefaultPaymentElementLoader): PaymentElementLoader

    @Binds
    fun bindsElementsSessionLoader(impl: DefaultElementsSessionLoader): ElementsSessionLoader

    @Binds
    fun bindsTapToAddAvailabilityFactory(
        impl: DefaultTapToAddAvailabilityFactory
    ): TapToAddAvailabilityFactory

    @Binds
    fun bindsPaymentMethodFilter(impl: DefaultPaymentMethodFilter): PaymentMethodFilter

    @Binds
    fun bindAnalyticsMetadataFactory(
        implementation: DefaultAnalyticsMetadataFactory
    ): DefaultPaymentElementLoader.AnalyticsMetadataFactory

    @Binds
    fun bindsCreateLinkState(
        impl: DefaultCreateLinkState,
    ): CreateLinkState

    @Binds
    fun bindRetrieveCustomerEmail(
        retrieveCustomerEmail: DefaultRetrieveCustomerEmail
    ): RetrieveCustomerEmail

    @Binds
    fun bindSelectionChooser(chooser: DefaultEmbeddedSelectionChooser): EmbeddedSelectionChooser

    @Binds
    fun bindsUserFacingLogger(impl: RealUserFacingLogger): UserFacingLogger

    @Binds
    fun bindsLinkAccountStatusProvider(
        impl: DefaultLinkAccountStatusProvider,
    ): LinkAccountStatusProvider

    @Binds
    fun bindsEmbeddedContentHelper(helper: DefaultEmbeddedContentHelper): EmbeddedContentHelper

    @Binds
    fun bindsEmbeddedPaymentOptionsPresenter(
        presenter: DefaultEmbeddedPaymentOptionsPresenter,
    ): EmbeddedPaymentOptionsPresenter

    @Binds
    fun bindsEmbeddedContentHelperStateHolder(
        stateHolder: DefaultEmbeddedContentHelperStateHolder
    ): EmbeddedContentHelperStateHolder

    @Binds
    fun bindsEmbeddedPaymentMethodVerticalLayoutInteractorFactory(
        factory: DefaultEmbeddedPaymentMethodVerticalLayoutInteractorFactory
    ): EmbeddedPaymentMethodVerticalLayoutInteractorFactory

    @Binds
    fun bindsEmbeddedRowSelectionImmediateActionHandler(
        handler: DefaultEmbeddedRowSelectionImmediateActionHandler
    ): EmbeddedRowSelectionImmediateActionHandler

    @Binds
    fun bindsPrefsRepositoryFactory(
        factory: DefaultPrefsRepository.Factory
    ): PrefsRepository.Factory

    @Suppress("TooManyFunctions")
    companion object {
        @Provides
        fun provideEventReporterMode(): EventReporter.Mode = EventReporter.Mode.Embedded

        @Provides
        @Named(ALLOWS_MANUAL_CONFIRMATION)
        fun provideAllowsManualConfirmation(): Boolean = true

        @Provides
        fun provideVerticalPaymentSelectionHandler(
            selectionHolder: EmbeddedSelectionHolder,
            immediateActionHandler: EmbeddedRowSelectionImmediateActionHandler,
        ): VerticalPaymentSelectionHandler {
            return ImmediateVerticalPaymentSelectionHandler(
                updateSelection = { selection, _ -> selectionHolder.setSelection(selection) },
                completionAction = immediateActionHandler::invoke,
            )
        }

        @Provides
        @Named(PRODUCT_USAGE)
        fun provideProductUsageTokens(): Set<String> = setOf("EmbeddedPaymentElement")

        @Provides
        fun providesContext(application: Application): Context {
            return application
        }

        @Provides
        fun providePaymentMethodMetadataValue(
            confirmationStateHolder: EmbeddedConfirmationStateHolder,
        ): PaymentMethodMetadata? {
            return confirmationStateHolder.state?.paymentMethodMetadata
        }

        @Provides
        @Singleton
        fun providesLinkAccountHolder(savedStateHandle: SavedStateHandle): LinkAccountHolder {
            return LinkAccountHolder(savedStateHandle)
        }

        @Provides
        fun provideResources(context: Context): Resources {
            return context.resources
        }

        @Provides
        @Singleton
        fun provideStripeImageLoader(context: Context): StripeImageLoader {
            return DefaultStripeImageLoader(context)
        }

        @Provides
        @Singleton
        @ViewModelScope
        fun provideViewModelScope(): CoroutineScope {
            return CoroutineScope(SupervisorJob() + Dispatchers.Main)
        }

        @Provides
        @Singleton
        fun provideConfirmationHandler(
            confirmationHandlerFactory: ConfirmationHandler.Factory,
            @ViewModelScope coroutineScope: CoroutineScope,
        ): ConfirmationHandler {
            return confirmationHandlerFactory.create(coroutineScope)
        }

        @Provides
        @IntoSet
        fun provideConfirmationHandlerBootstrappable(confirmationHandler: ConfirmationHandler): Bootstrappable {
            return confirmationHandler
        }

        @Provides
        fun providePaymentMethodMetadata(
            confirmationStateHolder: EmbeddedConfirmationStateHolder
        ): StateFlow<PaymentMethodMetadata?> {
            return confirmationStateHolder.stateFlow.mapAsStateFlow {
                it?.paymentMethodMetadata
            }
        }

        @Provides
        fun provideEmbeddedContentState(
            stateHolder: EmbeddedContentHelperStateHolder,
        ): StateFlow<EmbeddedContentHelperStateHolder.State?> {
            return stateHolder.state
        }

        @Provides
        @EmbeddedHostProcessing
        fun provideHostProcessing(): StateFlow<Boolean> = stateFlowOf(false)

        @Provides
        fun provideSavedPaymentMethodSelectionState(): StateFlow<SavedPaymentMethodSelectionState> {
            return stateFlowOf(SavedPaymentMethodSelectionState.Idle)
        }

        @Provides
        fun providesConfirmationStateSupplier(
            confirmationStateHolder: EmbeddedConfirmationStateHolder,
        ): () -> EmbeddedConfirmationStateHolder.State? {
            return { confirmationStateHolder.state }
        }

        @Provides
        fun providesInternalRowSelectionCallback(
            @PaymentElementCallbackIdentifier paymentElementCallbackIdentifier: String,
        ): InternalRowSelectionCallback? {
            return PaymentElementCallbackReferences[paymentElementCallbackIdentifier]?.rowSelectionCallback
        }
    }
}
