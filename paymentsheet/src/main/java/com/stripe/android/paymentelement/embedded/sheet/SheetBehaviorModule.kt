package com.stripe.android.paymentelement.embedded.sheet

import com.stripe.android.paymentelement.confirmation.ALLOWS_MANUAL_CONFIRMATION
import com.stripe.android.paymentelement.embedded.SheetBehavior
import com.stripe.android.paymentsheet.analytics.EventReporter
import dagger.Binds
import dagger.Module
import dagger.Provides
import javax.inject.Named

@Module
internal interface SheetBehaviorModule {
    @Binds
    fun bindSheetSubmitter(submitter: DefaultSheetSubmitter): SheetSubmitter

    companion object {
        @Provides
        fun provideEventReporterMode(behavior: SheetBehavior): EventReporter.Mode = behavior.analytics.session.mode

        @Provides
        @Named(ALLOWS_MANUAL_CONFIRMATION)
        fun provideAllowsManualConfirmation(behavior: SheetBehavior): Boolean =
            behavior.confirmation.allowsManualConfirmation
    }
}
