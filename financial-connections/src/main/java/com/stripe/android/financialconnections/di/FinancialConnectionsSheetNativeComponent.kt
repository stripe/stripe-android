package com.stripe.android.financialconnections.di

import android.app.Application
import androidx.lifecycle.SavedStateHandle
import com.stripe.android.financialconnections.FinancialConnectionsSheetConfiguration
import com.stripe.android.financialconnections.features.accountpicker.AccountPickerViewModel
import com.stripe.android.financialconnections.features.accountupdate.AccountUpdateRequiredViewModel
import com.stripe.android.financialconnections.features.attachpayment.AttachPaymentViewModel
import com.stripe.android.financialconnections.features.consent.ConsentViewModel
import com.stripe.android.financialconnections.features.error.ErrorViewModel
import com.stripe.android.financialconnections.features.exit.ExitViewModel
import com.stripe.android.financialconnections.features.genericerror.GenericErrorViewModel
import com.stripe.android.financialconnections.features.institutionpicker.InstitutionPickerViewModel
import com.stripe.android.financialconnections.features.linkaccountpicker.LinkAccountPickerViewModel
import com.stripe.android.financialconnections.features.manualentry.ManualEntryViewModel
import com.stripe.android.financialconnections.features.manualentry.instantmicrodeposits.ManualEntryAmountsVerificationViewModel
import com.stripe.android.financialconnections.features.manualentry.instantmicrodeposits.ManualEntryFailedViewModel
import com.stripe.android.financialconnections.features.manualentry.instantmicrodeposits.ManualEntryHavingTroubleViewModel
import com.stripe.android.financialconnections.features.manualentry.instantmicrodeposits.ManualEntrySendingMicrodepositViewModel
import com.stripe.android.financialconnections.features.manualentrysuccess.ManualEntrySuccessViewModel
import com.stripe.android.financialconnections.features.networkinglinkloginwarmup.NetworkingLinkLoginWarmupViewModel
import com.stripe.android.financialconnections.features.networkinglinksignup.NetworkingLinkSignupViewModel
import com.stripe.android.financialconnections.features.networkinglinkverification.NetworkingLinkVerificationViewModel
import com.stripe.android.financialconnections.features.networkingsavetolinkverification.NetworkingSaveToLinkVerificationViewModel
import com.stripe.android.financialconnections.features.notice.NoticeSheetViewModel
import com.stripe.android.financialconnections.features.partnerauth.PartnerAuthViewModel
import com.stripe.android.financialconnections.features.reset.ResetViewModel
import com.stripe.android.financialconnections.features.streamlinedconsent.IDConsentContentViewModel
import com.stripe.android.financialconnections.features.streamlinedconsent.StreamlinedConsentViewModel
import com.stripe.android.financialconnections.features.success.SuccessViewModel
import com.stripe.android.financialconnections.model.SynchronizeSessionResponse
import com.stripe.android.financialconnections.presentation.FinancialConnectionsSheetNativeState
import com.stripe.android.financialconnections.presentation.FinancialConnectionsSheetNativeViewModel
import com.stripe.android.financialconnections.ui.FinancialConnectionsSheetNativeActivity
import dagger.BindsInstance
import dagger.Component
import javax.inject.Named

@ActivityRetainedScope
@Component(
    dependencies = [FinancialConnectionsSingletonSharedComponent::class],
    modules = [
        FinancialConnectionsSheetNativeModule::class,
        FinancialConnectionsSheetSharedModule::class
    ]
)
internal interface FinancialConnectionsSheetNativeComponent {
    fun inject(financialConnectionsSheetNativeActivity: FinancialConnectionsSheetNativeActivity)

    val viewModel: FinancialConnectionsSheetNativeViewModel

    val consentViewModelFactory: ConsentViewModel.Factory
    val idConsentContentViewModelFactory: IDConsentContentViewModel.Factory
    val streamlinedConsentViewModelFactory: StreamlinedConsentViewModel.Factory
    val institutionPickerViewModelFactory: InstitutionPickerViewModel.Factory
    val accountPickerViewModelFactory: AccountPickerViewModel.Factory
    val manualEntryViewModelFactory: ManualEntryViewModel.Factory
    val manualEntrySuccessViewModelFactory: ManualEntrySuccessViewModel.Factory
    val manualEntrySendingMicrodepositViewModelFactory: ManualEntrySendingMicrodepositViewModel.Factory
    val manualEntryAmountsVerificationViewModelFactory: ManualEntryAmountsVerificationViewModel.Factory
    val manualEntryHavingTroubleViewModelFactory: ManualEntryHavingTroubleViewModel.Factory
    val manualEntryFailedViewModelFactory: ManualEntryFailedViewModel.Factory
    val partnerAuthViewModelFactory: PartnerAuthViewModel.Factory
    val successViewModelFactory: SuccessViewModel.Factory
    val attachPaymentViewModelFactory: AttachPaymentViewModel.Factory
    val resetViewModelFactory: ResetViewModel.Factory
    val errorViewModelFactory: ErrorViewModel.Factory
    val genericErrorViewModelFactory: GenericErrorViewModel.Factory
    val exitViewModelFactory: ExitViewModel.Factory
    val noticeSheetViewModelFactory: NoticeSheetViewModel.Factory
    val networkingLinkSignupViewModelFactory: NetworkingLinkSignupViewModel.Factory
    val networkingLinkLoginWarmupViewModelFactory: NetworkingLinkLoginWarmupViewModel.Factory
    val networkingLinkVerificationViewModelFactory: NetworkingLinkVerificationViewModel.Factory
    val networkingSaveToLinkVerificationViewModelFactory: NetworkingSaveToLinkVerificationViewModel.Factory
    val linkAccountPickerViewModelFactory: LinkAccountPickerViewModel.Factory
    val accountUpdateRequiredViewModelFactory: AccountUpdateRequiredViewModel.Factory

    @Component.Factory
    interface Factory {
        fun build(
            @BindsInstance @Named(INITIAL_SYNC_RESPONSE) initialSyncResponse: SynchronizeSessionResponse?,
            @BindsInstance savedStateHandle: SavedStateHandle,
            @BindsInstance application: Application,
            @BindsInstance initialState: FinancialConnectionsSheetNativeState,
            @BindsInstance configuration: FinancialConnectionsSheetConfiguration,
            sharedComponent: FinancialConnectionsSingletonSharedComponent,
        ): FinancialConnectionsSheetNativeComponent
    }
}
