package com.stripe.android.paymentsheet.repositories

import com.stripe.android.lpmfoundations.paymentmethod.PaymentMethodMetadata
import com.stripe.android.model.PaymentMethod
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

    fun getPromotionProvider(
        code: PaymentMethodCode,
        metadata: PaymentMethodMetadata
    ): (() -> PaymentMethodMessagePromotion?)?

    fun reportPromotionDisplayed(
        code: PaymentMethodCode,
        metadata: PaymentMethodMetadata
    )
}

internal class NoOpPromotionsHelper @Inject constructor() : PaymentMethodMessagePromotionsHelper {
    override fun getPromotionIfAvailableForCode(
        code: PaymentMethodCode,
        metadata: PaymentMethodMetadata
    ): PaymentMethodMessagePromotion? {
        return null
    }

    override fun reportPromotionDisplayed(
        code: PaymentMethodCode,
        metadata: PaymentMethodMetadata
    ) {
        // NO-OP
    }

    override fun getPromotions(): List<PaymentMethodMessagePromotion>? {
        return null
    }

    override fun getPromotionProvider(
        code: PaymentMethodCode,
        metadata: PaymentMethodMetadata
    ): (() -> PaymentMethodMessagePromotion?)? {
        return null
    }
}

internal object PromotionSupportedPaymentMethods {
    val supportedPaymentMethods = setOf(
        PaymentMethod.Type.Klarna.code,
        PaymentMethod.Type.Affirm.code,
        PaymentMethod.Type.AfterpayClearpay.code
    )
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
