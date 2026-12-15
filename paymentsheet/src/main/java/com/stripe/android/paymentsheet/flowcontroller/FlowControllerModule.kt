package com.stripe.android.paymentsheet.flowcontroller

import android.app.Application
import android.content.Context
import android.content.res.Resources
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.viewModelScope
import com.stripe.android.link.LinkActivityContract
import com.stripe.android.link.LinkPaymentLauncher
import com.stripe.android.link.LinkPaymentMethodSelectionLauncher
import com.stripe.android.link.account.LinkAccountHolder
import com.stripe.android.link.account.LinkStore
import com.stripe.android.link.gate.LinkGate
import com.stripe.android.link.injection.LinkAnalyticsComponent
import com.stripe.android.lpmfoundations.paymentmethod.PaymentMethodMetadata
import com.stripe.android.paymentelement.bootstrap.Bootstrappable
import com.stripe.android.paymentelement.callbacks.PaymentElementCallbackIdentifier
import com.stripe.android.paymentelement.confirmation.ALLOWS_MANUAL_CONFIRMATION
import com.stripe.android.paymentelement.confirmation.ConfirmationHandler
import com.stripe.android.payments.core.injection.PRODUCT_USAGE
import com.stripe.android.paymentsheet.analytics.EventReporter
import com.stripe.android.paymentsheet.flowcontroller.DefaultFlowController.Companion.FLOW_CONTROLLER_LINK_LAUNCHER
import com.stripe.android.paymentsheet.flowcontroller.DefaultFlowController.Companion.WALLETS_BUTTON_LINK_LAUNCHER
import com.stripe.android.paymentsheet.model.DefaultPaymentOptionFactory
import com.stripe.android.paymentsheet.model.PaymentOptionFactory
import com.stripe.android.paymentsheet.ui.DefaultWalletButtonsInteractor
import com.stripe.android.paymentsheet.ui.WalletButtonsContent
import com.stripe.android.uicore.image.DefaultStripeImageLoader
import com.stripe.android.uicore.image.StripeImageLoader
import dagger.Binds
import dagger.Module
import dagger.Provides
import dagger.multibindings.IntoSet
import kotlinx.coroutines.CoroutineScope
import javax.inject.Named
import javax.inject.Singleton

@Module(
    includes = [
        FlowControllerModule.Bindings::class,
    ]
)
internal object FlowControllerModule {
    @Provides
    @Singleton
    fun providesAppContext(application: Application): Context = application.applicationContext

    @Provides
    @Singleton
    fun provideResources(context: Context): Resources = context.resources

    @Provides
    @Singleton
    fun provideEventReporterMode(): EventReporter.Mode = EventReporter.Mode.Custom

    @Provides
    @Singleton
    @Named(FLOW_CONTROLLER_LINK_LAUNCHER)
    fun provideFlowControllerLinkLauncher(
        linkAnalyticsComponentFactory: LinkAnalyticsComponent.Factory,
        linkActivityContract: LinkActivityContract,
        @PaymentElementCallbackIdentifier identifier: String,
        linkStore: LinkStore,
    ) = LinkPaymentLauncher(
        linkAnalyticsComponentFactory,
        identifier,
        linkActivityContract,
        linkStore,
    )

    @Provides
    @Singleton
    @Named(WALLETS_BUTTON_LINK_LAUNCHER)
    fun provideWalletsButtonLinkLauncher(
        linkAnalyticsComponentFactory: LinkAnalyticsComponent.Factory,
        linkActivityContract: LinkActivityContract,
        @PaymentElementCallbackIdentifier identifier: String,
        linkStore: LinkStore,
    ) = LinkPaymentLauncher(
        linkAnalyticsComponentFactory,
        identifier,
        linkActivityContract,
        linkStore,
    )

    @Provides
    @Singleton
    fun provideLinkPaymentMethodSelectionLauncher(
        @Named(FLOW_CONTROLLER_LINK_LAUNCHER) launcher: LinkPaymentLauncher,
        linkGateFactory: LinkGate.Factory,
        linkAccountHolder: LinkAccountHolder,
        viewModel: FlowControllerViewModel,
    ): LinkPaymentMethodSelectionLauncher {
        return LinkPaymentMethodSelectionLauncher(
            launcher = launcher,
            linkGateFactory = linkGateFactory,
            linkAccountHolder = linkAccountHolder,
            statusBarColor = viewModel.statusBarColor,
        )
    }

    @Provides
    @Singleton
    @Named(PRODUCT_USAGE)
    fun provideProductUsageTokens() = setOf("PaymentSheet.FlowController")

    @Provides
    @Singleton
    fun provideViewModelScope(viewModel: FlowControllerViewModel): CoroutineScope {
        return viewModel.viewModelScope
    }

    @Provides
    @Singleton
    fun providesSavedStateHandle(
        viewModel: FlowControllerViewModel,
    ): SavedStateHandle {
        return viewModel.handle
    }

    @Provides
    @Singleton
    fun providesConfirmationHandler(
        confirmationHandlerFactory: ConfirmationHandler.Factory,
        viewModel: FlowControllerViewModel,
    ): ConfirmationHandler {
        return confirmationHandlerFactory.create(viewModel.viewModelScope)
    }

    @Provides
    @Singleton
    fun providesWalletButtonsContent(
        viewModel: FlowControllerViewModel,
        @Named(WALLETS_BUTTON_LINK_LAUNCHER) walletsButtonLinkLauncher: LinkPaymentLauncher,
    ): WalletButtonsContent {
        return WalletButtonsContent(
            interactor = DefaultWalletButtonsInteractor.create(viewModel, walletsButtonLinkLauncher)
        )
    }

    @Provides
    @Singleton
    fun provideStripeImageLoader(context: Context): StripeImageLoader {
        return DefaultStripeImageLoader(context)
    }

    @Provides
    @Singleton
    @Named(ALLOWS_MANUAL_CONFIRMATION)
    fun provideAllowsManualConfirmation() = true

    @Provides
    fun providePaymentMethodMetadata(viewModel: FlowControllerViewModel): PaymentMethodMetadata? {
        return viewModel.state?.paymentSheetState?.paymentMethodMetadata
    }

    @Module
    interface Bindings {
        @Binds
        fun bindsPaymentOptionFactory(factory: DefaultPaymentOptionFactory): PaymentOptionFactory

        @Binds
        @Singleton
        fun bindsFlowControllerConfirmationHandler(
            handler: DefaultFlowControllerConfirmationHandler
        ): FlowControllerConfirmationHandler

        @Binds
        @IntoSet
        fun bindsFlowControllerConfirmationHandlerBootstrappable(
            handler: FlowControllerConfirmationHandler
        ): Bootstrappable
    }
}
