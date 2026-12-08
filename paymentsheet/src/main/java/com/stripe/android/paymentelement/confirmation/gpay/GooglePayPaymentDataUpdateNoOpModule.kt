package com.stripe.android.paymentelement.confirmation.gpay

import dagger.Module
import dagger.Provides

@Module
internal class GooglePayPaymentDataUpdateNoOpModule {
    @Provides
    fun providesGooglePayPaymentDataUpdateCallback() = CALLBACK

    private companion object {
        val CALLBACK: GooglePayConfirmationCallback? = null
    }
}
