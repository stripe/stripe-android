package com.stripe.android.customersheet.injection

import android.app.Application
import androidx.lifecycle.SavedStateHandle
import com.stripe.android.common.di.ElementsSessionClientParamsModule
import com.stripe.android.customersheet.CustomerSheet
import com.stripe.android.customersheet.CustomerSheetContract
import com.stripe.android.customersheet.CustomerSheetIntegration
import com.stripe.android.customersheet.CustomerSheetViewModel
import com.stripe.android.googlepaylauncher.injection.GooglePayLauncherModule
import com.stripe.android.networking.PaymentElementRequestSurfaceModule
import com.stripe.android.paymentelement.bootstrap.BootstrapModule
import com.stripe.android.paymentelement.bootstrap.PaymentOptionCardArtPrefetchModule
import com.stripe.android.paymentelement.confirmation.injection.CustomerSheetConfirmationModule
import com.stripe.android.payments.core.injection.ApiConfigurationFromPaymentConfigurationModule
import com.stripe.android.payments.core.injection.StripeRepositoryModule
import com.stripe.android.paymentsheet.PaymentOptionCardArtModule
import dagger.BindsInstance
import dagger.Component
import javax.inject.Singleton

@CustomerSheetViewModelScope
@Singleton
@Component(
    modules = [
        ElementsSessionClientParamsModule::class,
        CustomerSheetConfirmationModule::class,
        CustomerSheetViewModelModule::class,
        ApiConfigurationFromPaymentConfigurationModule::class,
        StripeRepositoryModule::class,
        PaymentElementRequestSurfaceModule::class,
        GooglePayLauncherModule::class,
        PaymentOptionCardArtModule::class,
        BootstrapModule::class,
        PaymentOptionCardArtPrefetchModule::class,
    ],
)
internal interface CustomerSheetViewModelComponent {
    val viewModel: CustomerSheetViewModel

    @Component.Factory
    interface Factory {
        fun create(
            @BindsInstance
            application: Application,
            @BindsInstance
            configuration: CustomerSheet.Configuration,
            @BindsInstance
            args: CustomerSheetContract.Args,
            @BindsInstance
            integrationType: CustomerSheetIntegration.Type,
            @BindsInstance
            savedStateHandle: SavedStateHandle,
        ): CustomerSheetViewModelComponent
    }
}
