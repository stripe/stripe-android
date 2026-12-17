package com.stripe.android.paymentsheet.repositories

import dagger.Binds
import dagger.Module
import javax.inject.Inject

internal interface PaymentMethodMessagePromotionsHelper

internal class NoOpPromotionsHelper @Inject constructor() : PaymentMethodMessagePromotionsHelper

@Module
internal interface PaymentMethodMessagePromotionsHelperModule {
    @Binds
    fun bindsPromotionsHelper(
        impl: NoOpPromotionsHelper
    ): PaymentMethodMessagePromotionsHelper
}

@Module
internal interface NoOpPaymentMethodMessagingPromotionHelperModule {
    @Binds
    fun bindsPromotionsHelper(impl: NoOpPromotionsHelper): PaymentMethodMessagePromotionsHelper
}
