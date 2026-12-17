package com.stripe.android.paymentsheet.repositories

import com.stripe.android.lpmfoundations.paymentmethod.PaymentMethodMetadata
import com.stripe.android.model.PaymentMethodCode
import com.stripe.android.model.PaymentMethodMessagePromotion
import dagger.Binds
import dagger.Module
import javax.inject.Inject

internal interface PaymentMethodMessagePromotionsHelper {
    fun getPromotionIfAvailableForCode(
        code: PaymentMethodCode,
        metadata: PaymentMethodMetadata
    ): PaymentMethodMessagePromotion?

    fun getPromotions(): List<PaymentMethodMessagePromotion>?
}

internal class NoOpPromotionsHelper @Inject constructor() : PaymentMethodMessagePromotionsHelper {
    override fun getPromotionIfAvailableForCode(
        code: PaymentMethodCode,
        metadata: PaymentMethodMetadata
    ): PaymentMethodMessagePromotion? {
        return null
    }

    override fun getPromotions(): List<PaymentMethodMessagePromotion>? {
        return null
    }
}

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
