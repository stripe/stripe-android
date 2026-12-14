@file:OptIn(CheckoutSessionPreview::class)

package com.stripe.android.checkout.injection

import android.app.Application
import android.content.Context
import android.content.res.Resources
import androidx.lifecycle.SavedStateHandle
import com.stripe.android.cards.CardAccountRangeRepository
import com.stripe.android.cards.DefaultCardAccountRangeRepositoryFactory
import com.stripe.android.checkout.CheckoutAnalyticsPerformer
import com.stripe.android.checkout.CheckoutConfirmationFinalizer
import com.stripe.android.checkout.CheckoutConfirmationResultReporter
import com.stripe.android.checkout.CheckoutElementsController
import com.stripe.android.checkout.CheckoutElementsControllerSavedState
import com.stripe.android.checkout.CheckoutElementsControllerStateHolder
import com.stripe.android.checkout.CheckoutLoadingEventReporter
import com.stripe.android.checkout.CheckoutOperationCoordinator
import com.stripe.android.checkout.CheckoutPaymentOptionDisplayDataFactory
import com.stripe.android.checkout.CheckoutPaymentSelectionHandler
import com.stripe.android.checkout.CheckoutSelectionChooser
import com.stripe.android.checkout.CheckoutSessionPreview
import com.stripe.android.checkout.CheckoutSessionRefresher
import com.stripe.android.checkout.DefaultCheckoutConfirmationFinalizer
import com.stripe.android.checkout.DefaultCheckoutPaymentOptionDisplayDataFactory
import com.stripe.android.checkout.DefaultCheckoutSessionRefresher
import com.stripe.android.common.di.ElementsSessionClientParamsModule
import com.stripe.android.common.nfcscan.NfcScanningAvailabilityModule
import com.stripe.android.common.taptoadd.TapToAddConnectionModule
import com.stripe.android.core.injection.CoreCommonModule
import com.stripe.android.core.injection.CoroutineContextModule
import com.stripe.android.core.injection.ViewModelScope
import com.stripe.android.core.networking.LegacyAnalyticsRequestFactory
import com.stripe.android.core.utils.DefaultDurationProvider
import com.stripe.android.core.utils.DurationProvider
import com.stripe.android.core.utils.RealUserFacingLogger
import com.stripe.android.core.utils.UserFacingLogger
import com.stripe.android.elements.PaymentElement
import com.stripe.android.elements.ece.AvailableExpressButtonTypesFactory
import com.stripe.android.elements.ece.DefaultAvailableExpressButtonTypesFactory
import com.stripe.android.googlepaylauncher.injection.GooglePayLauncherModule
import com.stripe.android.link.account.LinkAccountHolder
import com.stripe.android.link.injection.PaymentsIntegrityModule
import com.stripe.android.lpmfoundations.paymentmethod.PaymentMethodMetadata
import com.stripe.android.networking.PaymentAnalyticsRequestFactory
import com.stripe.android.networking.PaymentElementRequestSurfaceModule
import com.stripe.android.paymentelement.AnalyticEventCallback
import com.stripe.android.paymentelement.ExperimentalAnalyticEventCallbackApi
import com.stripe.android.paymentelement.callbacks.PaymentElementCallbackIdentifier
import com.stripe.android.paymentelement.callbacks.PaymentElementCallbackReferences
import com.stripe.android.paymentelement.confirmation.ALLOWS_MANUAL_CONFIRMATION
import com.stripe.android.paymentelement.confirmation.ConfirmationHandler
import com.stripe.android.paymentelement.confirmation.injection.ExtendedPaymentElementConfirmationModule
import com.stripe.android.paymentelement.confirmation.sepa.SepaMandateConfirmationModule
import com.stripe.android.paymentelement.embedded.DefaultEmbeddedRowSelectionImmediateActionHandler
import com.stripe.android.paymentelement.embedded.EmbeddedLinkExtrasModule
import com.stripe.android.paymentelement.embedded.EmbeddedRowSelectionImmediateActionHandler
import com.stripe.android.paymentelement.embedded.EmbeddedSelectionHolder
import com.stripe.android.paymentelement.embedded.InternalRowSelectionCallback
import com.stripe.android.paymentelement.embedded.content.EmbeddedHostProcessing
import com.stripe.android.paymentelement.embedded.content.EmbeddedSelectionChooser
import com.stripe.android.paymentelement.embedded.content.SheetStateHolder
import com.stripe.android.paymentelement.embedded.linkinline.NoEmbeddedLinkInlineVerificationGateModule
import com.stripe.android.payments.core.analytics.ErrorReporter
import com.stripe.android.payments.core.analytics.RealErrorReporter
import com.stripe.android.payments.core.injection.ApiConfigurationFromPaymentConfigurationModule
import com.stripe.android.payments.core.injection.ApiRequestOptionsModule
import com.stripe.android.payments.core.injection.StripeRepositoryModule
import com.stripe.android.paymentsheet.CustomerStateHolder
import com.stripe.android.paymentsheet.DefaultCustomerStateHolder
import com.stripe.android.paymentsheet.DefaultPrefsRepository
import com.stripe.android.paymentsheet.PaymentOptionCardArtModule
import com.stripe.android.paymentsheet.PrefsRepository
import com.stripe.android.paymentsheet.analytics.DefaultEventReporter
import com.stripe.android.paymentsheet.analytics.EventReporter
import com.stripe.android.paymentsheet.analytics.LoadingEventReporter
import com.stripe.android.paymentsheet.featuredinstitutions.NoOpFeaturedInstitutionsHelperModule
import com.stripe.android.paymentsheet.injection.ApiConfigurationResolverModule
import com.stripe.android.paymentsheet.injection.LinkHoldbackExposureModule
import com.stripe.android.paymentsheet.injection.PaymentMethodMessagePromotionsExperimentHandlerModule
import com.stripe.android.paymentsheet.injection.PreselectLinkExperimentModule
import com.stripe.android.paymentsheet.injection.StripeBalanceModule
import com.stripe.android.paymentsheet.repositories.CustomerApiRepository
import com.stripe.android.paymentsheet.repositories.CustomerRepository
import com.stripe.android.paymentsheet.repositories.DefaultSavedPaymentMethodRepository
import com.stripe.android.paymentsheet.repositories.ElementsSessionRepository
import com.stripe.android.paymentsheet.repositories.NoOpPaymentMethodMessagingPromotionHelperModule
import com.stripe.android.paymentsheet.repositories.RealElementsSessionRepository
import com.stripe.android.paymentsheet.repositories.SavedPaymentMethodRepository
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
import com.stripe.android.paymentsheet.verticalmode.VerticalPaymentSelectionHandler
import com.stripe.android.uicore.utils.mapAsStateFlow
import dagger.Binds
import dagger.BindsInstance
import dagger.Component
import dagger.Module
import dagger.Provides
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.StateFlow
import javax.inject.Named
import javax.inject.Singleton

@Singleton
@Component(
    modules = [
        CheckoutElementsControllerModule::class,
        CheckoutModule::class,
        ExtendedPaymentElementConfirmationModule::class,
        SepaMandateConfirmationModule::class,
        CoreCommonModule::class,
        CoroutineContextModule::class,
        ElementsSessionClientParamsModule::class,
        StripeRepositoryModule::class,
        CheckoutGooglePayModule::class,
        GooglePayLauncherModule::class,
        TapToAddConnectionStarterModule::class,
        TapToAddConnectionModule::class,
        PaymentsIntegrityModule::class,
        PaymentElementRequestSurfaceModule::class,
        EmbeddedLinkExtrasModule::class,
        LinkHoldbackExposureModule::class,
        NoOpPaymentMethodMessagingPromotionHelperModule::class,
        NoOpFeaturedInstitutionsHelperModule::class,
        PaymentMethodMessagePromotionsExperimentHandlerModule::class,
        PreselectLinkExperimentModule::class,
        NoEmbeddedLinkInlineVerificationGateModule::class,
        NfcScanningAvailabilityModule::class,
        PaymentOptionCardArtModule::class,
        ApiConfigurationFromPaymentConfigurationModule::class,
        ApiRequestOptionsModule::class,
        ApiConfigurationResolverModule::class,
        StripeBalanceModule::class,
    ],
)
internal interface CheckoutElementsControllerComponent {
    val checkoutElementsController: CheckoutElementsController
    val stateHolder: CheckoutElementsControllerStateHolder
    val customerStateHolder: CustomerStateHolder
    val sheetStateHolder: SheetStateHolder

    @Component.Factory
    interface Factory {
        fun create(
            @BindsInstance application: Application,
            @BindsInstance @PaymentElementCallbackIdentifier paymentElementCallbackIdentifier: String,
            @BindsInstance resultCallback: CheckoutElementsController.ResultCallback,
            @BindsInstance rowSelectionBehavior: PaymentElement.RowSelectionBehavior,
            @BindsInstance checkoutElementsControllerSavedState: CheckoutElementsControllerSavedState,
        ): CheckoutElementsControllerComponent
    }
}

@Suppress("TooManyFunctions")
@Module(subcomponents = [CheckoutElementsPresenterSubcomponent::class])
internal interface CheckoutElementsControllerModule {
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
    fun bindRetrieveCustomerEmail(impl: DefaultRetrieveCustomerEmail): RetrieveCustomerEmail

    @Binds
    fun bindsUserFacingLogger(impl: RealUserFacingLogger): UserFacingLogger

    @Binds
    fun bindsLinkAccountStatusProvider(impl: DefaultLinkAccountStatusProvider): LinkAccountStatusProvider

    @Binds
    fun bindsCardAccountRangeRepositoryFactory(
        factory: DefaultCardAccountRangeRepositoryFactory
    ): CardAccountRangeRepository.Factory

    @Binds
    fun bindsPrefsRepositoryFactory(factory: DefaultPrefsRepository.Factory): PrefsRepository.Factory

    @Binds
    @Singleton
    fun bindsEventReporter(eventReporter: DefaultEventReporter): EventReporter

    @Binds
    @Singleton
    fun bindsLoadingReporter(eventReporter: CheckoutLoadingEventReporter): LoadingEventReporter

    @Binds
    fun bindsErrorReporter(errorReporter: RealErrorReporter): ErrorReporter

    @Binds
    fun bindsCustomerRepository(repository: CustomerApiRepository): CustomerRepository

    @Binds
    fun bindsSavedPaymentMethodRepository(
        repository: DefaultSavedPaymentMethodRepository,
    ): SavedPaymentMethodRepository

    @Binds
    fun bindsPaymentAnalyticsRequestFactory(
        factory: PaymentAnalyticsRequestFactory
    ): LegacyAnalyticsRequestFactory

    @Binds
    fun bindsEmbeddedSelectionChooser(impl: CheckoutSelectionChooser): EmbeddedSelectionChooser

    @Binds
    fun bindsEmbeddedSelectionHolder(impl: CheckoutElementsControllerStateHolder): EmbeddedSelectionHolder

    @Binds
    fun bindsEmbeddedRowSelectionImmediateActionHandler(
        handler: DefaultEmbeddedRowSelectionImmediateActionHandler,
    ): EmbeddedRowSelectionImmediateActionHandler

    @Binds
    fun bindsVerticalPaymentSelectionHandler(
        handler: CheckoutPaymentSelectionHandler,
    ): VerticalPaymentSelectionHandler

    @Binds
    fun bindsCheckoutPaymentOptionDisplayDataFactory(
        impl: DefaultCheckoutPaymentOptionDisplayDataFactory
    ): CheckoutPaymentOptionDisplayDataFactory

    @Binds
    fun bindsAvailableExpressButtonTypesFactory(
        impl: DefaultAvailableExpressButtonTypesFactory
    ): AvailableExpressButtonTypesFactory

    @Binds
    fun bindsCheckoutSessionRefresher(impl: DefaultCheckoutSessionRefresher): CheckoutSessionRefresher

    @Binds
    fun bindsCheckoutConfirmationFinalizer(impl: DefaultCheckoutConfirmationFinalizer): CheckoutConfirmationFinalizer

    @Binds
    fun bindsCheckoutConfirmationResultReporter(
        impl: CheckoutAnalyticsPerformer
    ): CheckoutConfirmationResultReporter

    companion object {
        @Provides
        fun provideSavedStateHandle(
            checkoutElementsControllerSavedState: CheckoutElementsControllerSavedState,
        ): SavedStateHandle {
            return checkoutElementsControllerSavedState.handle
        }

        @Provides
        @Singleton
        fun providesLinkAccountHolder(savedStateHandle: SavedStateHandle): LinkAccountHolder {
            return LinkAccountHolder(savedStateHandle)
        }

        @Provides
        @Singleton
        @ViewModelScope
        fun provideViewModelScope(): CoroutineScope {
            return CoroutineScope(SupervisorJob() + Dispatchers.Main)
        }

        @Provides
        fun provideDurationProvider(): DurationProvider {
            return DefaultDurationProvider.instance
        }

        @Provides
        fun provideResources(context: Context): Resources {
            return context.resources
        }

        @Provides
        @AppName
        fun provideAppName(application: Application): String {
            return application.applicationInfo.loadLabel(application.packageManager).toString()
        }

        @Provides
        fun providesInternalRowSelectionCallback(
            rowSelectionBehavior: PaymentElement.RowSelectionBehavior,
        ): InternalRowSelectionCallback? {
            return PaymentElement.RowSelectionBehavior.getImmediateAction(rowSelectionBehavior)
        }

        @Provides
        @Singleton
        @Named(ALLOWS_MANUAL_CONFIRMATION)
        fun provideAllowsManualConfirmation(): Boolean = true

        @Provides
        fun provideEventReporterMode(): EventReporter.Mode {
            return EventReporter.Mode.Embedded
        }

        @Provides
        fun providePaymentMethodMetadata(
            stateHolder: CheckoutElementsControllerStateHolder,
        ): PaymentMethodMetadata? {
            return stateHolder.state?.paymentMethodMetadata
        }

        @OptIn(ExperimentalAnalyticEventCallbackApi::class)
        @Provides
        fun providesAnalyticEventCallback(
            @PaymentElementCallbackIdentifier paymentElementCallbackIdentifier: String,
        ): AnalyticEventCallback? {
            return PaymentElementCallbackReferences[paymentElementCallbackIdentifier]?.analyticEventCallback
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
        @Singleton
        fun provideCustomerStateHolder(
            savedStateHandle: SavedStateHandle,
            selectionHolder: EmbeddedSelectionHolder,
            paymentMethodMetadataFlow: StateFlow<PaymentMethodMetadata?>,
        ): CustomerStateHolder {
            val customerMetadata = paymentMethodMetadataFlow.mapAsStateFlow {
                it?.customerMetadata
            }
            return DefaultCustomerStateHolder(
                savedStateHandle = savedStateHandle,
                selection = selectionHolder.selection,
                customerMetadata = customerMetadata,
                paymentMethodMetadataFlow = paymentMethodMetadataFlow,
            )
        }

        @Provides
        fun providePaymentMethodMetadataFlow(
            stateHolder: CheckoutElementsControllerStateHolder,
        ): StateFlow<PaymentMethodMetadata?> {
            return stateHolder.stateFlow.mapAsStateFlow { it?.paymentMethodMetadata }
        }

        @Provides
        @CheckoutIsUpdating
        fun provideIsUpdating(
            operationCoordinator: CheckoutOperationCoordinator,
        ): StateFlow<Boolean> {
            return operationCoordinator.status.mapAsStateFlow {
                it != CheckoutOperationCoordinator.Status.Idle
            }
        }

        @Provides
        @EmbeddedHostProcessing
        fun provideHostProcessing(
            operationCoordinator: CheckoutOperationCoordinator,
        ): StateFlow<Boolean> {
            return operationCoordinator.status.mapAsStateFlow {
                it != CheckoutOperationCoordinator.Status.Idle
            }
        }

        @Provides
        fun provideSavedPaymentMethodSelectionState(
            stateHolder: CheckoutElementsControllerStateHolder,
        ): StateFlow<SavedPaymentMethodSelectionState> {
            return stateHolder.stateFlow.mapAsStateFlow {
                it?.savedPaymentMethodSelectionState ?: SavedPaymentMethodSelectionState.Idle
            }
        }
    }
}
